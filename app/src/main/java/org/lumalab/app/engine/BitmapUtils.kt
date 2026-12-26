package org.lumalab.app.engine

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.LruCache
import com.caverock.androidsvg.SVG
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.lumalab.app.LumaLabApplication
import org.lumalab.app.model.*
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

object GpuTextureLimits {
    val maxTextureSize: Int by lazy {
        val queried = queryHardwareMaxTextureSize()
        queried.coerceIn(2048, 8192)
    }

    private fun queryHardwareMaxTextureSize(): Int {
        return runCatching {
            val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (dpy == EGL14.EGL_NO_DISPLAY) return@runCatching 4096
            val vers = IntArray(2)
            if (!EGL14.eglInitialize(dpy, vers, 0, vers, 1)) return@runCatching 4096
            val cfgAttr = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val num = IntArray(1)
            EGL14.eglChooseConfig(dpy, cfgAttr, 0, configs, 0, 1, num, 0)
            if (num[0] <= 0 || configs[0] == null) {
                EGL14.eglTerminate(dpy)
                return@runCatching 4096
            }
            val ctx = EGL14.eglCreateContext(dpy, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            val surf = EGL14.eglCreatePbufferSurface(dpy, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            EGL14.eglMakeCurrent(dpy, surf, surf, ctx)
            val max = IntArray(1)
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, max, 0)
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(dpy, surf)
            EGL14.eglDestroyContext(dpy, ctx)
            EGL14.eglTerminate(dpy)
            if (max[0] > 0) max[0] else 4096
        }.getOrDefault(4096)
    }

    /**
     * Splits bitmaps exceeding GL_MAX_TEXTURE_SIZE into hardware-safe tiles so Canvas never crashes.
     */
    fun drawTiledBitmap(
        canvas: android.graphics.Canvas,
        bitmap: Bitmap,
        dst: RectF,
        paint: Paint,
        srcReusable: Rect = Rect(),
        dstReusable: RectF = RectF()
    ) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
        val maxTex = maxTextureSize
        if (bitmap.width <= maxTex && bitmap.height <= maxTex) {
            canvas.drawBitmap(bitmap, null, dst, paint)
            return
        }
        val bw = bitmap.width
        val bh = bitmap.height
        val sxScale = dst.width() / bw.toFloat()
        val syScale = dst.height() / bh.toFloat()
        var y = 0
        while (y < bh) {
            val th = minOf(maxTex, bh - y)
            var x = 0
            while (x < bw) {
                val tw = minOf(maxTex, bw - x)
                srcReusable.set(x, y, x + tw, y + th)
                dstReusable.set(
                    dst.left + x * sxScale,
                    dst.top + y * syScale,
                    dst.left + (x + tw) * sxScale,
                    dst.top + (y + th) * syScale
                )
                canvas.drawBitmap(bitmap, srcReusable, dstReusable, paint)
                x += tw
            }
            y += th
        }
    }
}

object BitmapUtils {
    const val MAX_DISPLAY_PROXY_DIM = 1600
    const val MAX_PREVIEW_DIM = 2048
    const val ASSET_PREFIX = "asset:"

    private val memoryBudget: AdaptiveMemoryBudget by lazy { AdaptiveMemoryBudget.compute() }

    val isLowRamDevice: Boolean get() = DeviceTierManager.isLowRamTier
    val ioDecodeParallelism: Int get() = DeviceTierManager.workerConcurrency
    @OptIn(ExperimentalCoroutinesApi::class)
    val decodeDispatcher: CoroutineDispatcher by lazy { Dispatchers.IO.limitedParallelism(DeviceTierManager.workerConcurrency) }

    private val decodeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pendingDecodes = ConcurrentHashMap<String, Job>()
    private val pendingBoundsLoads = ConcurrentHashMap<String, Job>()
    private val _decodeRevision = MutableStateFlow(0)
    val decodeRevision: StateFlow<Int> = _decodeRevision.asStateFlow()
    private val notifyScheduled = java.util.concurrent.atomic.AtomicBoolean(false)

    data class AdaptiveMemoryBudget(
        val isLowRamDevice: Boolean,
        val maxHeapKb: Int,
        val totalBudgetKb: Int,
        val memoryCacheKb: Int,
        val processedLayerCacheKb: Int,
        val zoomTileCacheKb: Int,
        val thumbnailCacheKb: Int,
        val assetThumbCacheKb: Int,
        val projectThumbCacheKb: Int,
        val pinnedProxyBudgetBytes: Long,
        val decodeParallelism: Int
    ) {
        companion object {
            fun compute(): AdaptiveMemoryBudget {
                val prof = DeviceTierManager.profile
                val maxHeapKb = (prof.maxHeapMb * 1024L).toInt().coerceAtLeast(128 * 1024)
                val isLowRam = prof.tier == DevicePerformanceTier.LOW
                val isHighRam = prof.tier == DevicePerformanceTier.HIGH
                val totalKb = when (prof.tier) {
                    DevicePerformanceTier.LOW -> 64 * 1024
                    DevicePerformanceTier.MID -> 128 * 1024
                    DevicePerformanceTier.HIGH -> 224 * 1024
                }
                return AdaptiveMemoryBudget(
                    isLowRamDevice = isLowRam,
                    maxHeapKb = maxHeapKb,
                    totalBudgetKb = totalKb,
                    memoryCacheKb = prof.bitmapLruCapKb,
                    processedLayerCacheKb = when (prof.tier) {
                        DevicePerformanceTier.LOW -> 16 * 1024
                        DevicePerformanceTier.MID -> 36 * 1024
                        DevicePerformanceTier.HIGH -> 64 * 1024
                    },
                    zoomTileCacheKb = when (prof.tier) {
                        DevicePerformanceTier.LOW -> 8 * 1024
                        DevicePerformanceTier.MID -> 16 * 1024
                        DevicePerformanceTier.HIGH -> 32 * 1024
                    },
                    thumbnailCacheKb = if (isLowRam) 2 * 1024 else 4 * 1024,
                    assetThumbCacheKb = when (prof.tier) {
                        DevicePerformanceTier.LOW -> 4 * 1024
                        DevicePerformanceTier.MID -> 10 * 1024
                        DevicePerformanceTier.HIGH -> 18 * 1024
                    },
                    projectThumbCacheKb = if (isLowRam) 3 * 1024 else 8 * 1024,
                    pinnedProxyBudgetBytes = (prof.bitmapLruCapKb * 1024L),
                    decodeParallelism = prof.workerConcurrency
                )
            }
        }
    }

    val assetThumbCacheSizeKb: Int get() = memoryBudget.assetThumbCacheKb
    val projectThumbCacheSizeKb: Int get() = memoryBudget.projectThumbCacheKb

    /**
     * Bounded LRU-backed pinned display proxies for the currently open project.
     * Prevents frame-by-frame blinking on active layers while capping total bytes by device RAM tier.
     */
    private val pinnedProjectProxies = object : java.util.LinkedHashMap<String, Bitmap>(32, 0.75f, true) {
        private var currentBytes: Long = 0L

        @Synchronized
        fun getPinned(key: String): Bitmap? = super.get(key)

        @Synchronized
        fun putPinned(key: String, bmp: Bitmap) {
            val prev = super.put(key, bmp)
            if (prev != null && !prev.isRecycled) {
                currentBytes -= prev.allocationByteCount.toLong()
            }
            if (!bmp.isRecycled) {
                currentBytes += bmp.allocationByteCount.toLong()
            }
            val limit = memoryBudget.pinnedProxyBudgetBytes
            val it = entries.iterator()
            while (currentBytes > limit && size > 4 && it.hasNext()) {
                val eldest = it.next()
                if (!eldest.value.isRecycled) {
                    currentBytes -= eldest.value.allocationByteCount.toLong()
                }
                it.remove()
            }
            if (currentBytes < 0L) currentBytes = 0L
        }

        @Synchronized
        fun removePinned(key: String) {
            val removed = super.remove(key)
            if (removed != null && !removed.isRecycled) {
                currentBytes = (currentBytes - removed.allocationByteCount.toLong()).coerceAtLeast(0L)
            }
        }

        @Synchronized
        fun removeByPrefix(prefix: String) {
            val it = entries.iterator()
            while (it.hasNext()) {
                val e = it.next()
                if (e.key.startsWith(prefix)) {
                    if (!e.value.isRecycled) {
                        currentBytes = (currentBytes - e.value.allocationByteCount.toLong()).coerceAtLeast(0L)
                    }
                    it.remove()
                }
            }
        }

        @Synchronized
        fun findBestByPrefix(prefix: String): Bitmap? {
            var best: Bitmap? = null
            var bestDim = 0
            for ((k, bmp) in this) {
                if (k.startsWith(prefix) && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                    val dim = maxOf(bmp.width, bmp.height)
                    if (dim > bestDim) {
                        best = bmp
                        bestDim = dim
                    }
                }
            }
            return best
        }

        @Synchronized
        fun trimToFraction(fraction: Float) {
            val target = (memoryBudget.pinnedProxyBudgetBytes * fraction).toLong().coerceAtLeast(0L)
            val it = entries.iterator()
            while (currentBytes > target && size > 2 && it.hasNext()) {
                val eldest = it.next()
                if (!eldest.value.isRecycled) {
                    currentBytes = (currentBytes - eldest.value.allocationByteCount.toLong()).coerceAtLeast(0L)
                }
                it.remove()
            }
        }

        @Synchronized
        fun clearAll() {
            clear()
            currentBytes = 0L
        }
    }

    /**
     * Tiny 64x64 thumbnail cache for LayerDrawer.
     */
    private val thumbnailCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>(memoryBudget.thumbnailCacheKb) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int {
                return (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    private val memoryCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>(DeviceTierManager.bitmapLruCapKb) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int {
                return (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    private data class ZoomTileEntry(
        val bitmap: Bitmap,
        val normRect: RectF
    )

    private val sourceBoundsCache = ConcurrentHashMap<String, Pair<Int, Int>>()
    private val svgCache = LruCache<String, SVG>(if (memoryBudget.isLowRamDevice) 24 else 64)
    private val pendingSvgLoads = ConcurrentHashMap<String, Job>()
    private val alphaTightBoundsCache = ConcurrentHashMap<String, RectF>()
    private val renderedTightBoundsCache = LruCache<String, RectF>(256)
    private val pendingAlphaScans = ConcurrentHashMap<String, Job>()

    private val zoomTileCache: LruCache<String, ZoomTileEntry> by lazy {
        object : LruCache<String, ZoomTileEntry>(memoryBudget.zoomTileCacheKb) {
            override fun sizeOf(key: String, value: ZoomTileEntry): Int {
                return (value.bitmap.allocationByteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    fun evictZoomTiles() {
        zoomTileCache.evictAll()
    }

    fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            zoomTileCache.evictAll()
            thumbnailCache.evictAll()
            lastValidByPath.clear()
            memoryCache.trimToSize((memoryCache.maxSize() * 0.6f).roundToInt().coerceAtLeast(0))
            processedLayerCache.trimToSize((processedLayerCache.maxSize() * 0.6f).roundToInt().coerceAtLeast(0))
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE) {
            processedLayerCache.evictAll()
            lastValidByPath.clear()
            memoryCache.trimToSize(memoryCache.maxSize() / 4)
            svgCache.trimToSize(8)
            pinnedProjectProxies.trimToFraction(0.5f)
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            processedLayerCache.trimToSize(processedLayerCache.maxSize() / 2)
            memoryCache.trimToSize((memoryCache.maxSize() * 0.65f).roundToInt().coerceAtLeast(0))
            zoomTileCache.trimToSize(zoomTileCache.maxSize() / 2)
        }
    }

    private fun spillDir(): File? = runCatching {
        File(LumaLabApplication.instance.cacheDir, "bitmap_spill").apply { mkdirs() }
    }.getOrNull()

    fun spillBitmapToDisk(key: String, bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        decodeScope.launch {
            runCatching {
                val dir = spillDir() ?: return@runCatching
                val fname = "${key.hashCode().toUInt().toString(16)}.png"
                val out = File(dir, fname)
                if (!out.exists()) {
                    FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        }
    }

    fun loadSpilledBitmap(key: String): Bitmap? = runCatching {
        val dir = spillDir() ?: return null
        val f = File(dir, "${key.hashCode().toUInt().toString(16)}.png")
        if (f.exists() && f.length() > 0L) decodeFileSafe(f.absolutePath, 2048) else null
    }.getOrNull()

    fun getSvgNativeDimensions(svg: SVG): Pair<Int, Int> {
        val vb = runCatching { svg.documentViewBox }.getOrNull()
        val rawW = if (vb != null && vb.width() > 0f) vb.width() else runCatching { svg.documentWidth }.getOrDefault(512f)
        val rawH = if (vb != null && vb.height() > 0f) vb.height() else runCatching { svg.documentHeight }.getOrDefault(512f)
        val w = if (rawW.isFinite() && rawW > 0f) rawW.roundToInt().coerceAtLeast(16) else 512
        val h = if (rawH.isFinite() && rawH > 0f) rawH.roundToInt().coerceAtLeast(16) else 512
        return w to h
    }

    fun getCachedSvg(path: String, allowSyncDecode: Boolean = true): SVG? {
        if (path.isBlank() || !path.endsWith(".svg", ignoreCase = true)) return null
        svgCache.get(path)?.let { return it }
        val isMainThread = Looper.myLooper() == Looper.getMainLooper()
        if (!allowSyncDecode || isMainThread) {
            if (!pendingSvgLoads.containsKey(path)) {
                pendingSvgLoads[path] = decodeScope.launch {
                    try {
                        val loaded = loadSvgSync(path)
                        if (loaded != null) {
                            svgCache.put(path, loaded)
                            sourceBoundsCache[path] = getSvgNativeDimensions(loaded)
                            notifyAsyncUpdate()
                        }
                    } finally {
                        pendingSvgLoads.remove(path)
                    }
                }
            }
            return null
        }
        val loaded = loadSvgSync(path) ?: return null
        svgCache.put(path, loaded)
        sourceBoundsCache[path] = getSvgNativeDimensions(loaded)
        return loaded
    }

    private fun loadSvgSync(path: String): SVG? = runCatching {
        if (path.startsWith(ASSET_PREFIX)) {
            val assets = LumaLabApplication.instance.assets
            val rel = resolveAssetCandidatePath(assets, path.removePrefix(ASSET_PREFIX)) ?: return@runCatching null
            assets.open(rel).use { SVG.getFromInputStream(it) }
        } else {
            val file = File(path)
            if (!file.exists() || !file.isFile) return@runCatching null
            FileInputStream(file).use { SVG.getFromInputStream(it) }
        }
    }.getOrNull()

    private fun renderSvgToBitmap(svg: SVG, maxDim: Int): Bitmap? {
        val (natW, natH) = getSvgNativeDimensions(svg)
        val scale = maxDim.toFloat() / maxOf(natW, natH).coerceAtLeast(1).toFloat()
        val bw = (natW * scale).roundToInt().coerceIn(32, maxDim.coerceAtLeast(32))
        val bh = (natH * scale).roundToInt().coerceIn(32, maxDim.coerceAtLeast(32))
        return runCatching {
            val bmp = safeCreateBitmap(bw, bh)
            val c = android.graphics.Canvas(bmp)
            val vb = runCatching { svg.documentViewBox }.getOrNull()
            if (vb == null || vb.width() <= 0f || vb.height() <= 0f) {
                runCatching { svg.setDocumentViewBox(0f, 0f, natW.toFloat(), natH.toFloat()) }
            }
            svg.setDocumentWidth("100%")
            svg.setDocumentHeight("100%")
            svg.renderToCanvas(c)
            bmp
        }.getOrNull()
    }

    fun getSourceDimensions(path: String): Pair<Int, Int>? {
        if (path.isBlank()) return null
        sourceBoundsCache[path]?.let { return it }
        if (path.endsWith(".svg", ignoreCase = true)) {
            val svg = getCachedSvg(path, allowSyncDecode = Looper.myLooper() != Looper.getMainLooper()) ?: return null
            return getSvgNativeDimensions(svg).also { sourceBoundsCache[path] = it }
        }
        // Never perform synchronous disk/EXIF header decoding on the Main thread.
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (!pendingBoundsLoads.containsKey(path)) {
                pendingBoundsLoads[path] = decodeScope.launch(decodeDispatcher) {
                    try {
                        val loaded = readSourceDimensionsSync(path)
                        if (loaded != null) {
                            sourceBoundsCache[path] = loaded
                            notifyAsyncUpdate()
                        }
                    } finally {
                        pendingBoundsLoads.remove(path)
                    }
                }
            }
            return null
        }
        val dims = readSourceDimensionsSync(path)
        if (dims != null) sourceBoundsCache[path] = dims
        return dims
    }

    private fun readSourceDimensionsSync(path: String): Pair<Int, Int>? {
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (path.startsWith(ASSET_PREFIX)) {
                val assets = LumaLabApplication.instance.assets
                val rel = resolveAssetCandidatePath(assets, path.removePrefix(ASSET_PREFIX)) ?: return@runCatching null
                assets.open(rel).use { BitmapFactory.decodeStream(it, null, opts) }
            } else {
                val file = File(path)
                if (!file.exists() || !file.isFile) return@runCatching null
                FileInputStream(file).use { BitmapFactory.decodeStream(it, null, opts) }
                val orientation = runCatching {
                    FileInputStream(file).use {
                        ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                    }
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
                if (orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
                    orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
                    orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
                    orientation == ExifInterface.ORIENTATION_TRANSVERSE
                ) {
                    return@runCatching if (opts.outHeight > 0 && opts.outWidth > 0) opts.outHeight to opts.outWidth else null
                }
            }
            if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
        }.getOrNull()
    }

    /**
     * Progressive high-resolution BitmapRegionDecoder tile decoding when zoomed into large local images.
     * Always decodes only the visible cropped source region on Dispatchers.Default/IO in ARGB_8888 (premultiplied sRGB).
     */
    fun getOrRequestZoomRegionTile(
        path: String,
        visibleNormRect: RectF,
        targetScreenPxW: Int,
        targetScreenPxH: Int,
        currentDisplayMaxDim: Int = MAX_DISPLAY_PROXY_DIM
    ): Pair<Bitmap, RectF>? {
        if (path.isBlank() || path.startsWith(ASSET_PREFIX)) return null
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        val srcDims = getSourceDimensions(path) ?: return null
        val srcW = srcDims.first
        val srcH = srcDims.second
        if (maxOf(srcW, srcH) <= currentDisplayMaxDim.coerceAtLeast(256)) return null

        val l = (kotlin.math.floor(visibleNormRect.left * 20f) / 20f).coerceIn(0f, 0.95f)
        val t = (kotlin.math.floor(visibleNormRect.top * 20f) / 20f).coerceIn(0f, 0.95f)
        val r = (kotlin.math.ceil(visibleNormRect.right * 20f) / 20f).coerceIn(l + 0.05f, 1f)
        val b = (kotlin.math.ceil(visibleNormRect.bottom * 20f) / 20f).coerceIn(t + 0.05f, 1f)
        val qRect = RectF(l, t, r, b)

        val maxTileCap = DeviceTierManager.maxTileEdgePx
        val reqW = targetScreenPxW.coerceIn(256, maxTileCap)
        val reqH = targetScreenPxH.coerceIn(256, maxTileCap)
        val qMax = quantizeProxyDim(maxOf(reqW, reqH))
        val key = "$path|tile|${(l * 100).roundToInt()},${(t * 100).roundToInt()},${(r * 100).roundToInt()},${(b * 100).roundToInt()}|$qMax"

        zoomTileCache.get(key)?.let { entry ->
            if (!entry.bitmap.isRecycled) return entry.bitmap to entry.normRect
        }

        if (!pendingDecodes.containsKey(key)) {
            pendingDecodes[key] = decodeScope.launch(DeviceTierManager.effectWorkerDispatcher) {
                try {
                    val decoded = decodeRegionSafe(file, qRect, qMax)
                    if (decoded != null && !decoded.isRecycled && decoded.width > 0 && decoded.height > 0) {
                        zoomTileCache.put(key, ZoomTileEntry(decoded, qRect))
                        notifyAsyncUpdate()
                    }
                } finally {
                    pendingDecodes.remove(key)
                }
            }
        }

        // Return best existing tile covering this area while finer tile decodes (prevents flash!)
        val snap = zoomTileCache.snapshot()
        for ((k, entry) in snap) {
            if (k.startsWith("$path|tile|") && !entry.bitmap.isRecycled &&
                entry.normRect.left <= visibleNormRect.left + 0.02f &&
                entry.normRect.top <= visibleNormRect.top + 0.02f &&
                entry.normRect.right >= visibleNormRect.right - 0.02f &&
                entry.normRect.bottom >= visibleNormRect.bottom - 0.02f
            ) {
                return entry.bitmap to entry.normRect
            }
        }
        return null
    }

    private fun mapNormRectToRawExif(normRect: RectF, orientation: Int): RectF {
        return when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> RectF(normRect.top, 1f - normRect.right, normRect.bottom, 1f - normRect.left)
            ExifInterface.ORIENTATION_ROTATE_180 -> RectF(1f - normRect.right, 1f - normRect.bottom, 1f - normRect.left, 1f - normRect.top)
            ExifInterface.ORIENTATION_ROTATE_270 -> RectF(1f - normRect.bottom, normRect.left, 1f - normRect.top, normRect.right)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> RectF(1f - normRect.right, normRect.top, 1f - normRect.left, normRect.bottom)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> RectF(normRect.left, 1f - normRect.bottom, normRect.right, 1f - normRect.top)
            ExifInterface.ORIENTATION_TRANSPOSE -> RectF(normRect.top, normRect.left, normRect.bottom, normRect.right)
            ExifInterface.ORIENTATION_TRANSVERSE -> RectF(1f - normRect.bottom, 1f - normRect.right, 1f - normRect.top, 1f - normRect.left)
            else -> normRect
        }
    }

    private fun decodeRegionSafe(file: File, normRect: RectF, maxTileDim: Int): Bitmap? {
        return runCatching {
            val orientation = runCatching {
                FileInputStream(file).use {
                    ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                }
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            val rawNorm = mapNormRectToRawExif(normRect, orientation)
            @Suppress("DEPRECATION")
            val decoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                BitmapRegionDecoder.newInstance(file.absolutePath)
            } else {
                BitmapRegionDecoder.newInstance(file.absolutePath, false)
            } ?: return@runCatching null
            try {
                val rw = decoder.width.coerceAtLeast(1)
                val rh = decoder.height.coerceAtLeast(1)
                val cropRect = Rect(
                    (rawNorm.left * rw).toInt().coerceIn(0, rw - 1),
                    (rawNorm.top * rh).toInt().coerceIn(0, rh - 1),
                    (rawNorm.right * rw).roundToInt().coerceIn(1, rw),
                    (rawNorm.bottom * rh).roundToInt().coerceIn(1, rh)
                )
                if (cropRect.width() <= 0 || cropRect.height() <= 0) return@runCatching null
                val sampleSize = calculateInSampleSize(cropRect.width(), cropRect.height(), maxTileDim)
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inPremultiplied = true
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
                    }
                    inMutable = false
                }
                val raw = decoder.decodeRegion(cropRect, opts) ?: return@runCatching null
                val oriented = applyExifOrientation(raw, orientation)
                ensureSoftwareArgb8888(downscaleIfNeeded(oriented, maxTileDim))
            } finally {
                decoder.recycle()
            }
        }.getOrNull()
    }

    fun clearPinnedProxies() {
        pinnedProjectProxies.clearAll()
        // Keep the lightweight New Project cover cached across resets so New Project opens in <10ms
        val preservedCover = lastValidByPath[NEW_PROJECT_COVER_PATH]?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        lastValidByPath.clear()
        if (preservedCover != null) {
            lastValidByPath[NEW_PROJECT_COVER_PATH] = preservedCover
        }
    }

    const val NEW_PROJECT_COVER_PATH = "asset:presets/new_project_cover.webp"

    fun quantizeProxyDim(requestedDim: Int): Int {
        return when {
            requestedDim <= 128 -> 128
            requestedDim <= 256 -> 256
            requestedDim <= 384 -> 384
            requestedDim <= 512 -> 512
            requestedDim <= 768 -> 768
            requestedDim <= 1024 -> 1024
            requestedDim <= 1280 -> 1280
            requestedDim <= 1600 -> 1600
            requestedDim <= 2048 -> 2048
            requestedDim <= 2560 -> 2560
            requestedDim <= 3072 -> 3072
            else -> requestedDim.coerceAtMost(4096)
        }
    }

    fun computeLayerProxyDim(layer: ImageLayer, zoomScale: Float = 1f): Int {
        val safeZoom = if (zoomScale.isFinite()) zoomScale.coerceIn(1f, 8f) else 1f
        val raw = maxOf(layer.width * abs(layer.scaleX), layer.height * abs(layer.scaleY)) * safeZoom
        val srcCap = getSourceDimensions(layer.imagePath)?.let { (sw, sh) -> maxOf(sw, sh) } ?: DeviceTierManager.maxWorkingProxyEdgePx
        val workingCap = DeviceTierManager.maxWorkingProxyEdgePx.coerceAtMost(GpuTextureLimits.maxTextureSize.coerceAtMost(4096))
        val hardCap = minOf(workingCap, srcCap.coerceAtLeast(128))
        val target = if (raw.isFinite() && raw > 1f) raw.roundToInt().coerceIn(128, hardCap) else 512
        return quantizeProxyDim(target)
    }

    private val lastValidByPath = ConcurrentHashMap<String, Bitmap>()

    private fun findBestFallbackProxy(path: String): Bitmap? {
        val prefix = "$path@"
        var best = pinnedProjectProxies.findBestByPrefix(prefix)
        var bestDim = best?.let { maxOf(it.width, it.height) } ?: 0
        val snap = memoryCache.snapshot()
        for ((k, bmp) in snap) {
            if (k.startsWith(prefix) && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                val dim = maxOf(bmp.width, bmp.height)
                if (dim > bestDim) {
                    best = bmp
                    bestDim = dim
                }
            }
        }
        return best ?: lastValidByPath[path]?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
            ?: thumbnailCache.get("$path@thumb64")?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
    }

    fun getCachedBitmap(
        path: String,
        maxDim: Int = DeviceTierManager.maxWorkingProxyEdgePx,
        allowSyncDecode: Boolean = true,
        pinForProject: Boolean = maxDim <= DeviceTierManager.maxWorkingProxyEdgePx,
        preferRgb565: Boolean = false
    ): Bitmap? {
        if (path.isBlank()) return null
        val effectiveMax = quantizeProxyDim(maxDim.coerceAtLeast(64))
        val cfgTag = if (preferRgb565) ":565" else ""
        val cacheKey = "$path@$effectiveMax$cfgTag"

        pinnedProjectProxies.getPinned(cacheKey)?.let { pinned ->
            if (!pinned.isRecycled && pinned.width > 0 && pinned.height > 0) return pinned
            pinnedProjectProxies.removePinned(cacheKey)
        }

        val existing = memoryCache.get(cacheKey)
        if (existing != null && !existing.isRecycled && existing.width > 0 && existing.height > 0) {
            if (pinForProject) pinnedProjectProxies.putPinned(cacheKey, existing)
            return existing
        }

        // Never decode files on the Android main UI thread during live Canvas.draw!
        val isMainThread = Looper.myLooper() == Looper.getMainLooper()
        if (!allowSyncDecode || isMainThread) {
            if (!pendingDecodes.containsKey(cacheKey)) {
                pendingDecodes[cacheKey] = decodeScope.launch(decodeDispatcher) {
                    try {
                        val decoded = if (path.startsWith(ASSET_PREFIX)) {
                            decodeAssetSafe(path.removePrefix(ASSET_PREFIX), effectiveMax, preferRgb565)
                        } else {
                            decodeFileSafe(path, effectiveMax, preferRgb565)
                        }
                        if (decoded != null && !decoded.isRecycled && decoded.width > 0 && decoded.height > 0) {
                            lastValidByPath[path] = decoded
                            if (pinForProject) {
                                pinnedProjectProxies.putPinned(cacheKey, decoded)
                            } else {
                                memoryCache.put(cacheKey, decoded)
                            }
                            notifyAsyncUpdate()
                        }
                    } finally {
                        pendingDecodes.remove(cacheKey)
                    }
                }
            }
            return findBestFallbackProxy(path)
        }

        val decoded = if (path.startsWith(ASSET_PREFIX)) {
            decodeAssetSafe(path.removePrefix(ASSET_PREFIX), effectiveMax, preferRgb565)
        } else {
            decodeFileSafe(path, effectiveMax, preferRgb565)
        } ?: return null
        if (!decoded.isRecycled && decoded.width > 0 && decoded.height > 0) {
            lastValidByPath[path] = decoded
            if (pinForProject) {
                pinnedProjectProxies.putPinned(cacheKey, decoded)
            } else {
                memoryCache.put(cacheKey, decoded)
            }
        }
        return decoded
    }

    fun getLayerThumbnail(path: String): Bitmap? {
        if (path.isBlank()) return null
        val key = "$path@thumb64"
        thumbnailCache.get(key)?.let { if (!it.isRecycled) return it }
        if (!pendingDecodes.containsKey(key)) {
            pendingDecodes[key] = decodeScope.launch(decodeDispatcher) {
                try {
                    val decoded = if (path.startsWith(ASSET_PREFIX)) {
                        decodeAssetSafe(path.removePrefix(ASSET_PREFIX), 64)
                    } else {
                        decodeFileSafe(path, 64)
                    }
                    if (decoded != null && !decoded.isRecycled) {
                        thumbnailCache.put(key, decoded)
                        notifyAsyncUpdate()
                    }
                } finally {
                    pendingDecodes.remove(key)
                }
            }
        }
        return null
    }

    suspend fun predecodeProjectLayers(
        layers: List<CanvasLayer>,
        background: CanvasBackground,
        maxParallel: Int = if (DeviceTierManager.isLowRamTier) 4 else 6,
        globalFilterMaskPath: String? = null
    ) = coroutineScope {
        val sem = Semaphore(maxParallel.coerceIn(2, 8))
        val jobs = mutableListOf<Deferred<Boolean>>()

        if (background is CanvasBackground.Image && background.imagePath.isNotBlank()) {
            val bgEdge = minOf(DeviceTierManager.maxEffectEdgePx, DeviceTierManager.maxWorkingProxyEdgePx)
            val isDefaultCover = background.imagePath == NEW_PROJECT_COVER_PATH
            jobs += async(Dispatchers.IO) {
                sem.withPermit {
                    try {
                        getCachedBitmap(
                            path = background.imagePath,
                            maxDim = bgEdge,
                            allowSyncDecode = true,
                            pinForProject = !isDefaultCover,
                            preferRgb565 = true
                        ) != null
                    } catch (_: Throwable) {
                        false
                    }
                }
            }
        }

        if (!globalFilterMaskPath.isNullOrBlank()) {
            jobs += async(Dispatchers.IO) {
                sem.withPermit {
                    try {
                        MaskRenderer.getOrLoadMaskBitmap(globalFilterMaskPath) != null
                    } catch (_: Throwable) {
                        false
                    }
                }
            }
        }

        val seenTextures = HashSet<String>(8)
        val seenMasks = HashSet<String>(8)

        layers.forEach { layer ->
            if (!layer.isVisible) return@forEach
            if (layer is ImageLayer && layer.imagePath.isNotBlank()) {
                val dim = computeLayerProxyDim(layer)
                jobs += async(Dispatchers.IO) {
                    sem.withPermit {
                        try {
                            val bmp = getCachedBitmap(layer.imagePath, dim, allowSyncDecode = true, pinForProject = true)
                            if (bmp != null && !bmp.isRecycled && alphaTightBoundsCache[layer.imagePath] == null) {
                                alphaTightBoundsCache[layer.imagePath] = computeAlphaTightBoundsSync(bmp)
                            }
                            bmp != null
                        } catch (_: Throwable) {
                            false
                        }
                    }
                }
            }

            val texPath = when (layer) {
                is ImageLayer -> layer.texturePath
                is TextLayer -> layer.texturePath
                is ShapeLayer -> layer.texturePath
                is DrawingLayer -> layer.texturePath
                is BezierLayer -> layer.texturePath
                is ArrowLayer -> layer.texturePath
                is VectorLayer -> layer.texturePath
                is GroupLayer -> layer.texturePath
            }
            if (!texPath.isNullOrBlank() && seenTextures.add(texPath)) {
                jobs += async(Dispatchers.IO) {
                    sem.withPermit {
                        try {
                            getCachedBitmap(texPath, 1024, allowSyncDecode = true, pinForProject = true) != null
                        } catch (_: Throwable) {
                            false
                        }
                    }
                }
            }

            val rasterMaskPath = when (layer) {
                is ImageLayer -> layer.rasterMask.takeIf { it.enabled }?.maskPath
                is TextLayer -> layer.rasterMask.takeIf { it.enabled }?.maskPath
                is ShapeLayer -> layer.rasterMask.takeIf { it.enabled }?.maskPath
                is DrawingLayer -> layer.rasterMask.takeIf { it.enabled }?.maskPath
                is BezierLayer -> layer.rasterMask.takeIf { it.enabled }?.maskPath
                is ArrowLayer -> layer.rasterMask.takeIf { it.enabled }?.maskPath
                is VectorLayer -> layer.rasterMask.takeIf { it.enabled }?.maskPath
                is GroupLayer -> null
            }
            if (!rasterMaskPath.isNullOrBlank() && seenMasks.add(rasterMaskPath)) {
                jobs += async(Dispatchers.IO) {
                    sem.withPermit {
                        try {
                            MaskRenderer.getOrLoadMaskBitmap(rasterMaskPath) != null
                        } catch (_: Throwable) {
                            false
                        }
                    }
                }
            }

            val psBrushMask = when (layer) {
                is ImageLayer -> layer.psFilter.takeIf { it.brushMaskEnabled }?.brushMaskPath
                is TextLayer -> layer.psFilter.takeIf { it.brushMaskEnabled }?.brushMaskPath
                is ShapeLayer -> layer.psFilter.takeIf { it.brushMaskEnabled }?.brushMaskPath
                is DrawingLayer -> layer.psFilter.takeIf { it.brushMaskEnabled }?.brushMaskPath
                is BezierLayer -> layer.psFilter.takeIf { it.brushMaskEnabled }?.brushMaskPath
                is ArrowLayer -> layer.psFilter.takeIf { it.brushMaskEnabled }?.brushMaskPath
                is VectorLayer -> layer.psFilter.takeIf { it.brushMaskEnabled }?.brushMaskPath
                is GroupLayer -> layer.psFilter.takeIf { it.brushMaskEnabled }?.brushMaskPath
            }
            if (!psBrushMask.isNullOrBlank() && seenMasks.add(psBrushMask)) {
                jobs += async(Dispatchers.IO) {
                    sem.withPermit {
                        try {
                            MaskRenderer.getOrLoadMaskBitmap(psBrushMask) != null
                        } catch (_: Throwable) {
                            false
                        }
                    }
                }
            }
        }

        if (jobs.isEmpty()) return@coroutineScope
        val results = jobs.awaitAll()
        if (results.any { it }) {
            notifyAsyncUpdate()
        }
    }

    fun collectActiveFontKeys(state: ProjectState): List<String> {
        val keys = LinkedHashSet<String>(8)
        for (layer in state.layers) {
            if (!layer.isVisible) continue
            when (layer) {
                is TextLayer -> {
                    if (layer.fontKey.isNotBlank()) keys.add(layer.fontKey)
                    layer.dropCapFontKey?.takeIf { it.isNotBlank() }?.let { keys.add(it) }
                    for (sp in layer.fontSpans) {
                        if (sp.fontKey.isNotBlank()) keys.add(sp.fontKey)
                    }
                }
                is BezierLayer -> {
                    if (layer.textOnPathEnabled && layer.pathFontKey.isNotBlank()) {
                        keys.add(layer.pathFontKey)
                    }
                }
                else -> Unit
            }
        }
        return keys.toList()
    }

    /**
     * Decodes all canvas-critical bitmaps (background, active layers, textures, masks) AND
     * only the specific fonts used by active text layers in parallel on Dispatchers.IO.
     * Isolated per-asset so corrupt/missing files never crash or stall loading.
     */
    suspend fun predecodeProjectCriticalAssets(
        state: ProjectState,
        maxParallel: Int = if (DeviceTierManager.isLowRamTier) 4 else 6,
        notifyFonts: Boolean = false
    ) = coroutineScope {
        val bitmapJob = async(Dispatchers.IO) {
            runCatching {
                predecodeProjectLayers(
                    layers = state.layers,
                    background = state.background,
                    maxParallel = maxParallel,
                    globalFilterMaskPath = state.globalEffects.filterBrushMaskPath
                )
            }
        }
        val fontKeys = collectActiveFontKeys(state)
        val fontJob = async(Dispatchers.IO) {
            runCatching {
                if (fontKeys.isNotEmpty()) {
                    FontManager.preloadTypefacesParallel(fontKeys, notify = notifyFonts)
                }
            }
        }
        bitmapJob.await()
        fontJob.await()
    }

    fun notifyAsyncUpdate() {
        if (notifyScheduled.compareAndSet(false, true)) {
            decodeScope.launch {
                delay(45L)
                notifyScheduled.set(false)
                _decodeRevision.value = _decodeRevision.value + 1
            }
        }
    }

    fun putCachedBitmap(path: String, bitmap: Bitmap, maxDim: Int = DeviceTierManager.maxWorkingProxyEdgePx) {
        if (!bitmap.isRecycled && (bitmap.config == Bitmap.Config.ARGB_8888 || bitmap.config == Bitmap.Config.RGB_565)) {
            val effectiveMax = quantizeProxyDim(maxDim.coerceAtLeast(64))
            val cfgTag = if (bitmap.config == Bitmap.Config.RGB_565) ":565" else ""
            val key = "$path@$effectiveMax$cfgTag"
            if (effectiveMax <= DeviceTierManager.maxWorkingProxyEdgePx) {
                pinnedProjectProxies.putPinned(key, bitmap)
            } else {
                memoryCache.put(key, bitmap)
            }
        }
    }

    private val processedLayerCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>(memoryBudget.processedLayerCacheKb) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int {
                return (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    fun getProcessedLayer(key: String): Bitmap? {
        val bmp = processedLayerCache.get(key)
        if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) return bmp
        return null
    }

    fun putProcessedLayer(key: String, bitmap: Bitmap) {
        if (!bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0 && bitmap.config == Bitmap.Config.ARGB_8888) {
            processedLayerCache.put(key, bitmap)
        }
    }

    fun evictProcessedLayersFor(layerId: String) {
        if (layerId.isBlank()) return
        val keys = processedLayerCache.snapshot().keys
        for (k in keys) {
            if (k.contains(layerId)) {
                processedLayerCache.remove(k)
            }
        }
        val tightKeys = renderedTightBoundsCache.snapshot().keys
        for (tk in tightKeys) {
            if (tk.contains(layerId)) {
                renderedTightBoundsCache.remove(tk)
            }
        }
    }

    fun evictCache(path: String) {
        val prefix = "$path@"
        pinnedProjectProxies.removeByPrefix(prefix)
        memoryCache.remove("$path@$MAX_PREVIEW_DIM")
        memoryCache.remove("$path@$MAX_DISPLAY_PROXY_DIM")
        lastValidByPath.remove(path)
        alphaTightBoundsCache.remove(path)
    }

    /**
     * Scans [bitmap] row-by-row for visible pixels (alpha > 12) without allocating a full-image IntArray.
     * Downscales internally to <=256px when large so scanning finishes in <1ms.
     * Returns normalized tight bounding box in [0f..1f] coordinates.
     */
    fun computeAlphaTightBoundsSync(bitmap: Bitmap): RectF {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return RectF(0f, 0f, 1f, 1f)
        val sw = ensureSoftwareArgb8888(bitmap)
        val w = sw.width
        val h = sw.height
        val step = (maxOf(w, h) / 256).coerceAtLeast(1)
        val row = IntArray(w)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        var y = 0
        while (y < h) {
            sw.getPixels(row, 0, w, 0, y, w, 1)
            var rowHasOpaque = false
            var rowFirstX = w
            var rowLastX = -1
            var x = 0
            while (x < w) {
                if (((row[x] ushr 24) and 0xFF) > 12) {
                    if (!rowHasOpaque) {
                        rowHasOpaque = true
                        rowFirstX = x
                    }
                    rowLastX = x
                }
                x += step
            }
            if (rowHasOpaque) {
                if (y < minY) minY = y
                maxY = y
                if (rowFirstX < minX) minX = rowFirstX
                if (rowLastX > maxX) maxX = rowLastX
            }
            y += step
        }
        if (sw !== bitmap && !sw.isRecycled) sw.recycle()
        if (maxX < minX || maxY < minY) return RectF(0f, 0f, 1f, 1f)
        return RectF(
            (minX.toFloat() / w).coerceIn(0f, 0.99f),
            (minY.toFloat() / h).coerceIn(0f, 0.99f),
            ((maxX + 1).toFloat() / w).coerceIn(0.01f, 1f),
            ((maxY + 1).toFloat() / h).coerceIn(0.01f, 1f)
        )
    }

    /**
     * Crops empty fully-transparent padding around [bitmap] while preserving 100% full-res ARGB_8888 pixels.
     * Returns null if bitmap has no opaque pixels.
     */
    fun trimTransparentPadding(bitmap: Bitmap, marginPx: Int = 2): Pair<Bitmap, Rect>? {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
        val norm = computeAlphaTightBoundsSync(bitmap)
        val w = bitmap.width
        val h = bitmap.height
        val l = (kotlin.math.floor(norm.left * w).toInt() - marginPx).coerceIn(0, w - 1)
        val t = (kotlin.math.floor(norm.top * h).toInt() - marginPx).coerceIn(0, h - 1)
        val r = (kotlin.math.ceil(norm.right * w).toInt() + marginPx).coerceIn(l + 1, w)
        val b = (kotlin.math.ceil(norm.bottom * h).toInt() + marginPx).coerceIn(t + 1, h)
        val tw = (r - l).coerceAtLeast(1)
        val th = (b - t).coerceAtLeast(1)
        val cropped = runCatching {
            val rawSlice = Bitmap.createBitmap(bitmap, l, t, tw, th)
            val soft = ensureSoftwareArgb8888(rawSlice)
            if (soft !== rawSlice && !rawSlice.isRecycled) rawSlice.recycle()
            soft
        }.getOrNull() ?: return null
        return cropped to Rect(l, t, r, b)
    }

    fun getCachedRenderedTightBounds(renderKey: String): RectF? {
        if (renderKey.isBlank()) return null
        return renderedTightBoundsCache.get(renderKey)?.let { RectF(it) }
    }

    fun putCachedRenderedTightBounds(renderKey: String, bounds: RectF) {
        if (renderKey.isNotBlank()) {
            renderedTightBoundsCache.put(renderKey, RectF(bounds))
        }
    }

    fun computeAndCacheRenderedTightBounds(renderKey: String, bitmap: Bitmap): RectF {
        if (renderKey.isNotBlank()) {
            renderedTightBoundsCache.get(renderKey)?.let { return RectF(it) }
        }
        val bounds = computeAlphaTightBoundsSync(bitmap)
        if (renderKey.isNotBlank()) {
            renderedTightBoundsCache.put(renderKey, RectF(bounds))
        }
        return bounds
    }

    fun putCachedAlphaTightBounds(path: String, bounds: RectF) {
        if (path.isNotBlank()) {
            alphaTightBoundsCache[path] = RectF(bounds)
        }
    }

    fun getCachedAlphaTightBounds(path: String, allowAsync: Boolean = true): RectF? {
        if (path.isBlank()) return null
        alphaTightBoundsCache[path]?.let { return it }

        // Check if any proxy for this path is already decoded in memory to avoid async wait & compute instantaneously
        val existing = pinnedProjectProxies.findBestByPrefix("$path@")
            ?: memoryCache.get("$path@$MAX_PREVIEW_DIM")
            ?: memoryCache.get("$path@$MAX_DISPLAY_PROXY_DIM")
        if (existing != null && !existing.isRecycled && existing.width > 0 && existing.height > 0) {
            val norm = computeAlphaTightBoundsSync(existing)
            alphaTightBoundsCache[path] = norm
            return norm
        }

        if (!allowAsync) return null
        if (pendingAlphaScans.containsKey(path)) return null

        pendingAlphaScans[path] = decodeScope.launch(DeviceTierManager.effectWorkerDispatcher) {
            try {
                val targetBmp = if (path.startsWith(ASSET_PREFIX)) {
                    decodeAssetSafe(path.removePrefix(ASSET_PREFIX), 192)
                } else {
                    decodeFileSafe(path, 192)
                }
                if (targetBmp != null && !targetBmp.isRecycled) {
                    val norm = computeAlphaTightBoundsSync(targetBmp)
                    alphaTightBoundsCache[path] = norm
                    notifyAsyncUpdate()
                }
            } finally {
                pendingAlphaScans.remove(path)
            }
        }
        return null
    }

    fun safeCreateBitmap(width: Int, height: Int): Bitmap {
        val limit = GpuTextureLimits.maxTextureSize.coerceIn(1024, 4096)
        return Bitmap.createBitmap(
            width.coerceIn(1, limit),
            height.coerceIn(1, limit),
            Bitmap.Config.ARGB_8888
        )
    }

    /**
     * Copies the full-resolution source stream to disk (zero full-res Bitmap held in RAM)
     * preserving true format extension (svg/pdf/png/jpg/webp/heic/gif/bmp) so final Export
     * reads 100% original resolution while editing uses only a tier-capped proxy.
     */
    suspend fun importUriOriginalToFile(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        val imagesDir = File(context.filesDir, "images").apply { mkdirs() }
        val cr = context.contentResolver
        val mime = runCatching { cr.getType(uri).orEmpty().lowercase() }.getOrDefault("")
        var displayName = ""
        runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) displayName = c.getString(0).orEmpty()
            }
        }
        val lowName = (displayName.ifBlank { uri.lastPathSegment.orEmpty() }).lowercase()
        val ext = when {
            mime.contains("svg") || lowName.endsWith(".svg") -> "svg"
            mime.contains("pdf") || lowName.endsWith(".pdf") -> "pdf"
            mime.contains("png") || lowName.endsWith(".png") -> "png"
            mime.contains("webp") || lowName.endsWith(".webp") -> "webp"
            mime.contains("gif") || lowName.endsWith(".gif") -> "gif"
            mime.contains("heic") || mime.contains("heif") || lowName.endsWith(".heic") || lowName.endsWith(".heif") -> "heic"
            mime.contains("bmp") || lowName.endsWith(".bmp") -> "bmp"
            mime.contains("jpeg") || mime.contains("jpg") || lowName.endsWith(".jpg") || lowName.endsWith(".jpeg") -> "jpg"
            else -> "img"
        }
        val outFile = File(imagesDir, "img_${UUID.randomUUID()}.$ext")
        try {
            cr.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null
            if (!outFile.exists() || outFile.length() <= 0L) {
                outFile.delete()
                return@withContext null
            }
            if (ext == "img") {
                val sniff = ByteArray(16)
                val n = runCatching { FileInputStream(outFile).use { it.read(sniff) } }.getOrDefault(0)
                val head = if (n > 0) String(sniff, 0, n, Charsets.ISO_8859_1) else ""
                val detected = when {
                    head.startsWith("%PDF") -> "pdf"
                    head.trimStart().startsWith("<svg", true) || head.contains("<svg", true) -> "svg"
                    else -> null
                }
                if (detected != null) {
                    val renamed = File(imagesDir, "${outFile.nameWithoutExtension}.$detected")
                    if (outFile.renameTo(renamed)) return@withContext renamed.absolutePath
                }
            }
            outFile.absolutePath
        } catch (_: Throwable) {
            outFile.delete()
            null
        }
    }

    suspend fun importUriToProjectAsset(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        val outPath = importUriOriginalToFile(context, uri) ?: return@withContext null
        val proxyCap = DeviceTierManager.maxWorkingProxyEdgePx
        val bmp = decodeFileSafe(outPath, proxyCap)
        if (bmp == null) {
            File(outPath).delete()
            return@withContext null
        }
        putCachedBitmap(outPath, bmp, proxyCap)
        putCachedAlphaTightBounds(outPath, computeAlphaTightBoundsSync(bmp))
        outPath
    }

    /**
     * Tier-bounded URI decoder using power-of-2 inSampleSize capped by DeviceTierManager.
     * Prevents OOM crashes on 2GB-4GB RAM devices across gallery/camera/background/sticker imports.
     */
    fun decodeBoundedUri(context: Context, uri: Uri, maxDim: Int = DeviceTierManager.maxWorkingProxyEdgePx): Bitmap? {
        val effectiveMax = maxDim.coerceIn(128, DeviceTierManager.maxWorkingProxyEdgePx)
        val tmpFile = runCatching { File.createTempFile("luma_import_", ".img", context.cacheDir) }.getOrNull()
            ?: return null
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            decodeFileSafe(tmpFile.absolutePath, effectiveMax)
        } catch (_: Throwable) {
            null
        } finally {
            tmpFile.delete()
        }
    }

    suspend fun decodeUriSafe(context: Context, uri: Uri, maxDim: Int = DeviceTierManager.maxWorkingProxyEdgePx): Bitmap? =
        withContext(Dispatchers.IO) {
            decodeBoundedUri(context, uri, maxDim)
        }

    suspend fun saveBitmapAsProjectAsset(context: Context, bitmap: Bitmap): String? = withContext(Dispatchers.IO) {
        val imagesDir = File(context.filesDir, "images").apply { mkdirs() }
        val outFile = File(imagesDir, "merged_${UUID.randomUUID()}.png")
        try {
            val safe = ensureSoftwareArgb8888(bitmap)
            FileOutputStream(outFile).use { out ->
                safe.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val proxyCap = DeviceTierManager.maxWorkingProxyEdgePx
            val proxy = if (maxOf(safe.width, safe.height) > proxyCap) {
                downscaleIfNeeded(safe, proxyCap)
            } else safe
            putCachedBitmap(outFile.absolutePath, proxy, proxyCap)
            putCachedAlphaTightBounds(outFile.absolutePath, computeAlphaTightBoundsSync(proxy))
            if (safe !== bitmap && safe !== proxy && !safe.isRecycled) safe.recycle()
            outFile.absolutePath
        } catch (_: Throwable) {
            outFile.delete()
            null
        }
    }

    private fun resolveAssetCandidatePath(assets: android.content.res.AssetManager, rawRel: String): String? {
        val rel = rawRel.trimStart('/')
        if (rel.isBlank()) return null
        // 1. Direct file open check
        if (runCatching { assets.open(rel).use { true } }.getOrDefault(false)) return rel
        // 2. Compressed asset extension fallback (.png -> .webp / .jpg)
        val stem = rel.substringBeforeLast('.', rel)
        for (ext in listOf("webp", "png", "jpg", "jpeg")) {
            val cand = "$stem.$ext"
            if (cand != rel && runCatching { assets.open(cand).use { true } }.getOrDefault(false)) return cand
        }
        // 3. Directory-style PixelLab asset reference (e.g. "emojis/A1" -> "emojis/A1/1.webp")
        val children = runCatching { assets.list(rel) }.getOrNull()
        if (!children.isNullOrEmpty()) {
            val picked = children.firstOrNull {
                !it.startsWith("thumb", true) && !it.equals("deleted", true) && !it.endsWith(".plab", true)
            } ?: children.firstOrNull { !it.equals("deleted", true) }
            if (picked != null) return "$rel/$picked"
        }
        return null
    }

    fun decodeAssetSafe(assetRelPath: String, maxDim: Int = DeviceTierManager.maxWorkingProxyEdgePx, preferRgb565: Boolean = false): Bitmap? {
        val assets = runCatching { LumaLabApplication.instance.assets }.getOrNull() ?: return null
        val resolvedRel = resolveAssetCandidatePath(assets, assetRelPath) ?: return null
        if (resolvedRel.endsWith(".svg", ignoreCase = true)) {
            val svg = getCachedSvg("$ASSET_PREFIX$resolvedRel", allowSyncDecode = true) ?: return null
            return renderSvgToBitmap(svg, maxDim)
        }
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            assets.open(resolvedRel).use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            val use565 = preferRgb565 && (bounds.outMimeType == "image/jpeg" || !resolvedRel.endsWith(".png", true))
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = if (use565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                inPremultiplied = true
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
                }
                inMutable = false
            }
            val raw = assets.open(resolvedRel).use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null
            val capped = downscaleIfNeeded(raw, maxDim)
            if (use565 && capped.config == Bitmap.Config.RGB_565) capped else ensureSoftwareArgb8888(capped)
        } catch (_: Throwable) {
            null
        }
    }

    fun decodePdfFirstPage(file: File, maxDim: Int): Bitmap? {
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return@runCatching null
                    renderer.openPage(0).use { page ->
                        val pw = page.width.coerceAtLeast(1)
                        val ph = page.height.coerceAtLeast(1)
                        val scale = maxDim.toFloat() / maxOf(pw, ph).toFloat()
                        val outW = (pw * scale).roundToInt().coerceIn(64, maxDim.coerceAtLeast(64))
                        val outH = (ph * scale).roundToInt().coerceIn(64, maxDim.coerceAtLeast(64))
                        val bmp = safeCreateBitmap(outW, outH)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }
            }
        }.getOrNull()
    }

    private fun decodeWithImageDecoderFallback(file: File, maxDim: Int): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            val src = ImageDecoder.createSource(file)
            val decoded = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
                val iw = info.size.width.coerceAtLeast(1)
                val ih = info.size.height.coerceAtLeast(1)
                val maxSide = maxOf(iw, ih)
                if (maxSide > maxDim) {
                    val s = maxDim.toFloat() / maxSide.toFloat()
                    decoder.setTargetSize(
                        (iw * s).roundToInt().coerceAtLeast(1),
                        (ih * s).roundToInt().coerceAtLeast(1)
                    )
                }
            }
            ensureSoftwareArgb8888(downscaleIfNeeded(decoded, maxDim))
        }.getOrNull()
    }

    fun decodeFileSafe(path: String, maxDim: Int = DeviceTierManager.maxWorkingProxyEdgePx, preferRgb565: Boolean = false): Bitmap? {
        val file = File(path)
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        if (path.endsWith(".svg", ignoreCase = true)) {
            val svg = getCachedSvg(path, allowSyncDecode = true) ?: return null
            return renderSvgToBitmap(svg, maxDim)
        }
        if (path.endsWith(".pdf", ignoreCase = true)) {
            return decodePdfFirstPage(file, maxDim)
        }
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            FileInputStream(file).use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return decodeWithImageDecoderFallback(file, maxDim)
            }

            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            val use565 = preferRgb565 && (bounds.outMimeType == "image/jpeg" || !path.endsWith(".png", true))
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = if (use565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                inPremultiplied = true
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
                }
                inMutable = false
            }
            val raw = FileInputStream(file).use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return decodeWithImageDecoderFallback(file, maxDim)

            val orientation = try {
                FileInputStream(file).use {
                    ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }
            } catch (_: Throwable) {
                ExifInterface.ORIENTATION_NORMAL
            }

            val oriented = applyExifOrientation(raw, orientation)
            val capped = downscaleIfNeeded(oriented, maxDim)
            if (use565 && capped.config == Bitmap.Config.RGB_565) capped else ensureSoftwareArgb8888(capped)
        } catch (_: Throwable) {
            decodeWithImageDecoderFallback(file, maxDim)
        }
    }

    fun ensureSoftwareArgb8888(bitmap: Bitmap): Bitmap {
        if (bitmap.isRecycled) return safeCreateBitmap(1, 1)
        if (bitmap.config == Bitmap.Config.ARGB_8888) {
            return bitmap
        }
        val copy = runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
        if (copy != null && !copy.isRecycled) {
            return copy
        }
        val fallback = safeCreateBitmap(bitmap.width, bitmap.height)
        runCatching {
            android.graphics.Canvas(fallback).drawBitmap(bitmap, 0f, 0f, null)
        }
        return fallback
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        var w = width
        var h = height
        while (w > maxDim * 2 || h > maxDim * 2) {
            w /= 2
            h /= 2
            inSampleSize *= 2
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f); matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f); matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return try {
            val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (transformed !== bitmap && !bitmap.isRecycled) bitmap.recycle()
            transformed
        } catch (_: Throwable) {
            bitmap
        }
    }

    private fun downscaleIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return bitmap
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (maxSide <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val targetW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return try {
            val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            if (scaled !== bitmap && !bitmap.isRecycled) bitmap.recycle()
            scaled
        } catch (_: Throwable) {
            bitmap
        }
    }
}
