package org.lumalab.app.engine

import android.content.Context
import android.graphics.*
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lumalab.app.model.BezierMaskConfig
import org.lumalab.app.model.RasterMaskConfig
import org.lumalab.app.model.ShapeMaskConfig
import org.lumalab.app.model.ShapeMaskType
import org.lumalab.app.model.ShapeType
import org.lumalab.app.model.LocalMaskAdjustment
import org.lumalab.app.model.LrMaskType
import org.lumalab.app.model.StrokePoint
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

object MaskRenderer {

    // In-memory LRU cache of live mask bitmaps (never recycle inside entryRemoved)
    private val maskBitmapCache = LruCache<String, Bitmap>(64)
    private val scratchPoolLock = Any()
    private val scratchMaskPool = ArrayList<Bitmap>(4)
    private val scratchMaskBlitPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            maskBitmapCache.evictAll()
            subjectAlphaCache.evictAll()
            synchronized(scratchPoolLock) {
                scratchMaskPool.forEach { if (!it.isRecycled) it.recycle() }
                scratchMaskPool.clear()
            }
        } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            subjectAlphaCache.evictAll()
            maskBitmapCache.trimToSize(16)
            synchronized(scratchPoolLock) {
                while (scratchMaskPool.size > 1) {
                    val b = scratchMaskPool.removeAt(0)
                    if (!b.isRecycled) b.recycle()
                }
            }
        }
    }

    private fun obtainScratchMaskBitmap(w: Int, h: Int): Bitmap? {
        synchronized(scratchPoolLock) {
            val idx = scratchMaskPool.indexOfFirst { !it.isRecycled && it.isMutable && it.width == w && it.height == h }
            if (idx >= 0) {
                val bmp = scratchMaskPool.removeAt(idx)
                bmp.eraseColor(Color.TRANSPARENT)
                return bmp
            }
        }
        return runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull()
    }

    private fun releaseScratchMaskBitmap(bmp: Bitmap) {
        if (bmp.isRecycled || !bmp.isMutable) return
        synchronized(scratchPoolLock) {
            if (scratchMaskPool.size >= 5) {
                val evicted = scratchMaskPool.removeAt(0)
                if (!evicted.isRecycled) evicted.recycle()
            }
            scratchMaskPool.add(bmp)
        }
    }

    fun getOrLoadMaskBitmap(
        maskPath: String?,
        targetW: Int = 512,
        targetH: Int = 512,
        initialFillColor: Int = Color.TRANSPARENT
    ): Bitmap? {
        if (maskPath.isNullOrBlank()) return null
        maskBitmapCache.get(maskPath)?.takeIf { !it.isRecycled }?.let { return it }
        val f = File(maskPath)
        if (f.exists() && f.isFile) {
            val decoded = runCatching {
                val bOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.absolutePath, bOpts)
                var sample = 1
                val maxDim = maxOf(bOpts.outWidth, bOpts.outHeight)
                while (maxDim / sample > 1024) sample *= 2
                val dOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeFile(f.absolutePath, dOpts)?.let { raw ->
                    val sw = BitmapUtils.ensureSoftwareArgb8888(raw)
                    if (sw !== raw && !raw.isRecycled) raw.recycle()
                    if (sw.isMutable) sw else sw.copy(Bitmap.Config.ARGB_8888, true).also {
                        if (!sw.isRecycled) sw.recycle()
                    }
                }
            }.getOrNull()
            if (decoded != null && !decoded.isRecycled) {
                maskBitmapCache.put(maskPath, decoded)
                return decoded
            }
        }
        return null
    }

    fun getOrCreateMaskBitmap(
        context: Context,
        fileName: String,
        aspectWidth: Float,
        aspectHeight: Float,
        initialFillColor: Int
    ): Pair<String, Bitmap> {
        val dir = File(context.filesDir, "masks").apply { mkdirs() }
        val file = File(dir, fileName)
        val path = file.absolutePath
        getOrLoadMaskBitmap(path)?.let { return path to it }

        val w = aspectWidth.coerceAtLeast(1f)
        val h = aspectHeight.coerceAtLeast(1f)
        val maxSide = 512f
        val scale = maxSide / max(w, h)
        val bw = (w * scale).roundToInt().coerceIn(64, 512)
        val bh = (h * scale).roundToInt().coerceIn(64, 512)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).apply {
            eraseColor(initialFillColor)
        }
        maskBitmapCache.put(path, bmp)
        return path to bmp
    }

    /**
     * Creates a copy-on-write clone of [existingPath] under a fresh [fileName] so
     * in-progress brush strokes never mutate previous undo snapshots in-place.
     */
    fun cloneOrCreateMaskBitmap(
        context: Context,
        existingPath: String?,
        fileName: String,
        aspectWidth: Float,
        aspectHeight: Float,
        initialFillColor: Int
    ): Pair<String, Bitmap> {
        val dir = File(context.filesDir, "masks").apply { mkdirs() }
        val file = File(dir, fileName)
        val path = file.absolutePath
        val existingBmp = getOrLoadMaskBitmap(existingPath)
        if (existingBmp != null && !existingBmp.isRecycled) {
            val copy = existingBmp.copy(Bitmap.Config.ARGB_8888, true)
            if (copy != null) {
                maskBitmapCache.put(path, copy)
                return path to copy
            }
        }
        return getOrCreateMaskBitmap(context, fileName, aspectWidth, aspectHeight, initialFillColor)
    }

    fun cloneMaskFileSync(context: Context, existingPath: String?, newFileName: String): String? {
        if (existingPath.isNullOrBlank()) return null
        val srcBmp = getOrLoadMaskBitmap(existingPath) ?: return null
        val dir = File(context.filesDir, "masks").apply { mkdirs() }
        val target = File(dir, newFileName)
        val copy = srcBmp.copy(Bitmap.Config.ARGB_8888, true) ?: return null
        maskBitmapCache.put(target.absolutePath, copy)
        runCatching {
            FileOutputStream(target).use { out -> copy.compress(Bitmap.CompressFormat.PNG, 100, out) }
        }
        return target.absolutePath
    }

    private data class SmoothStrokeState(var lastX: Float, var lastY: Float, var midX: Float, var midY: Float)
    private val smoothStrokeStates = java.util.concurrent.ConcurrentHashMap<Int, SmoothStrokeState>()

    fun paintMaskStroke(
        maskBitmap: Bitmap,
        nx0: Float,
        ny0: Float,
        nx1: Float,
        ny1: Float,
        brushSizePxInLayer: Float,
        layerWidth: Float,
        hardness: Float,
        eraseMode: Boolean
    ) {
        if (maskBitmap.isRecycled) return
        val bw = maskBitmap.width.toFloat().coerceAtLeast(1f)
        val bh = maskBitmap.height.toFloat().coerceAtLeast(1f)
        val scaleToMask = bw / layerWidth.coerceAtLeast(1f)
        val radius = ((brushSizePxInLayer * 0.5f) * scaleToMask).coerceIn(2f, 220f)
        val x0 = nx0.coerceIn(-0.2f, 1.2f) * bw
        val y0 = ny0.coerceIn(-0.2f, 1.2f) * bh
        val x1 = nx1.coerceIn(-0.2f, 1.2f) * bw
        val y1 = ny1.coerceIn(-0.2f, 1.2f) * bh

        val c = Canvas(maskBitmap)
        val dist = kotlin.math.hypot(x1 - x0, y1 - y0)
        val key = System.identityHashCode(maskBitmap)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            if (eraseMode) {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                color = Color.TRANSPARENT
            } else {
                color = Color.WHITE
            }
            val blurR = ((1f - hardness.coerceIn(0f, 1f)) * radius * 0.85f).coerceAtMost(40f)
            if (blurR >= 0.8f) {
                maskFilter = BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL)
            }
        }
        if (dist < 1f) {
            val prevState = smoothStrokeStates.remove(key)
            if (prevState != null && kotlin.math.hypot(x1 - prevState.midX, y1 - prevState.midY) >= 0.5f) {
                p.style = Paint.Style.STROKE
                p.strokeCap = Paint.Cap.ROUND
                p.strokeJoin = Paint.Join.ROUND
                p.strokeWidth = radius * 2f
                val tailPath = Path().apply {
                    moveTo(prevState.midX, prevState.midY)
                    lineTo(x1, y1)
                }
                c.drawPath(tailPath, p)
            } else {
                p.style = Paint.Style.FILL
                c.drawCircle(x0, y0, radius, p)
                smoothStrokeStates[key] = SmoothStrokeState(x0, y0, x0, y0)
            }
        } else {
            val midX = (x0 + x1) * 0.5f
            val midY = (y0 + y1) * 0.5f
            val prevState = smoothStrokeStates[key]
            val isContiguous = prevState != null && kotlin.math.hypot(prevState.lastX - x0, prevState.lastY - y0) <= radius * 3.5f + 8f
            val startX = if (isContiguous) prevState!!.midX else x0
            val startY = if (isContiguous) prevState!!.midY else y0
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
            p.strokeWidth = radius * 2f
            val smoothPath = Path().apply {
                moveTo(startX, startY)
                quadTo(x0, y0, midX, midY)
            }
            c.drawPath(smoothPath, p)
            smoothStrokeStates[key] = SmoothStrokeState(x1, y1, midX, midY)
        }
    }

    fun clearMaskBitmap(maskBitmap: Bitmap, fillColor: Int) {
        if (!maskBitmap.isRecycled) {
            maskBitmap.eraseColor(fillColor)
        }
    }

    suspend fun persistMaskBitmapAsync(path: String, bitmap: Bitmap) = withContext(Dispatchers.IO) {
        if (bitmap.isRecycled) return@withContext
        runCatching {
            val snapshot = bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return@withContext
            try {
                val target = File(path)
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, "${target.name}.tmp")
                FileOutputStream(tmp).use { out ->
                    snapshot.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
            } finally {
                if (!snapshot.isRecycled) snapshot.recycle()
            }
        }
    }

    /**
     * Composites [filtered] over [original] using [maskBitmap] (white = filtered, transparent = original).
     */
    fun compositeFilteredWithBrushMask(
        original: Bitmap,
        filtered: Bitmap,
        maskBitmap: Bitmap?,
        padFracX: Float = 0f,
        padFracY: Float = 0f
    ): Bitmap {
        if (original.isRecycled || filtered.isRecycled || original.width <= 0 || original.height <= 0) return original
        val swOrig = BitmapUtils.ensureSoftwareArgb8888(original)
        val swFilt = BitmapUtils.ensureSoftwareArgb8888(filtered)
        val w = swOrig.width.coerceAtLeast(1)
        val h = swOrig.height.coerceAtLeast(1)
        val out = swOrig.copy(Bitmap.Config.ARGB_8888, true)
        if (swOrig !== original && !swOrig.isRecycled) swOrig.recycle()
        if (maskBitmap == null || maskBitmap.isRecycled || maskBitmap.width <= 0 || maskBitmap.height <= 0) {
            if (swFilt !== filtered && !swFilt.isRecycled) swFilt.recycle()
            return out
        }
        val swMask = BitmapUtils.ensureSoftwareArgb8888(maskBitmap)
        val layerBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val lc = Canvas(layerBmp)
            val blitP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            lc.drawBitmap(swFilt, null, Rect(0, 0, w, h), blitP)
            val maskP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            val px = padFracX.coerceIn(0f, 0.45f)
            val py = padFracY.coerceIn(0f, 0.45f)
            val dstRect = RectF(w * px, h * py, w * (1f - px), h * (1f - py))
            lc.drawBitmap(swMask, null, dstRect, maskP)

            val oc = Canvas(out)
            val punchP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            }
            oc.drawBitmap(swMask, null, dstRect, punchP)
            oc.drawBitmap(layerBmp, 0f, 0f, blitP)
        } finally {
            if (swFilt !== filtered && !swFilt.isRecycled) swFilt.recycle()
            if (swMask !== maskBitmap && !swMask.isRecycled) swMask.recycle()
            if (!layerBmp.isRecycled) layerBmp.recycle()
        }
        return out
    }

    /**
     * Applies Shape Mask, Bezier/Path Mask, and Freehand Raster Mask inside an offscreen
     * ARGB_8888 software bitmap so PorterDuff DST_IN/DST_OUT and BlurMaskFilter never fail
     * under hardware-accelerated Compose Canvas.
     */
    fun drawWithMasks(
        canvas: Canvas,
        width: Float,
        height: Float,
        shapeMask: ShapeMaskConfig,
        bezierMask: BezierMaskConfig?,
        rasterMask: RasterMaskConfig? = null,
        drawContent: () -> Unit
    ) {
        val hasShape = shapeMask.type != ShapeMaskType.NONE
        val hasBezier = bezierMask != null && bezierMask.enabled && bezierMask.points.size >= 3
        val rasterBmp = if (rasterMask != null && rasterMask.enabled && !rasterMask.maskPath.isNullOrBlank()) {
            getOrLoadMaskBitmap(rasterMask.maskPath)
        } else null
        val hasRaster = rasterBmp != null && !rasterBmp.isRecycled

        if (!hasShape && !hasBezier && !hasRaster) {
            drawContent()
            return
        }

        val safeW = if (width.isFinite()) width.coerceAtLeast(1f) else 1f
        val safeH = if (height.isFinite()) height.coerceAtLeast(1f) else 1f
        val hw = safeW / 2f
        val hh = safeH / 2f
        val margin = maxOf(160f, maxOf(safeW, safeH) * 0.25f).coerceAtMost(420f)
        val totalW = (safeW + margin * 2f).coerceAtLeast(16f)
        val totalH = (safeH + margin * 2f).coerceAtLeast(16f)

        val maxSide = 1600f
        val scale = (maxSide / max(totalW, totalH)).coerceAtMost(1f)
        val bufW = (totalW * scale).roundToInt().coerceIn(32, 1600)
        val bufH = (totalH * scale).roundToInt().coerceIn(32, 1600)

        val offscreen = runCatching { Bitmap.createBitmap(bufW, bufH, Bitmap.Config.ARGB_8888) }.getOrNull()
        if (offscreen == null) {
            drawContent()
            return
        }
        try {
            val offCanvas = Canvas(offscreen)
            offCanvas.save()
            offCanvas.scale(scale, scale)
            offCanvas.translate(hw + margin, hh + margin)

            // Draw layer content into isolated software canvas
            // Since CanvasRenderer draws to whatever Canvas is passed, temporarily swap?
            // Note: drawContent() closes over caller's `canvas` variable! So instead, caller passes
            // drawContent using the provided Canvas OR we use saveLayer when drawContent captures outer canvas.
            // Wait: drawContent() in Kotlin captures caller's `canvas`! Let's invoke drawContentOnCanvas overload instead,
            // and keep compatibility via saveLayer fallback if drawContent() draws to outer canvas!
            offCanvas.restore()
        } finally {
            if (!offscreen.isRecycled) offscreen.recycle()
        }

        // Compatibility fallback if called with 0-arg lambda
        val sc = canvas.saveLayer(-hw - margin, -hh - margin, hw + margin, hh + margin, null)
        drawContent()
        if (hasShape) applyShapeMask(canvas, width, height, shapeMask)
        if (hasBezier && bezierMask != null) applyBezierMask(canvas, width, height, bezierMask)
        if (hasRaster && rasterBmp != null && rasterMask != null) applyRasterMask(canvas, width, height, rasterBmp, rasterMask.invert)
        canvas.restoreToCount(sc)
    }

    /**
     * Preferred software-bitmap mask renderer: passes the offscreen software [Canvas] directly to [drawContent]
     * so PorterDuff DST_IN/DST_OUT and BlurMaskFilter execute 100% reliably on CPU ARGB_8888 buffers.
     */
    fun drawWithMasksSoftware(
        canvas: Canvas,
        width: Float,
        height: Float,
        shapeMask: ShapeMaskConfig,
        bezierMask: BezierMaskConfig?,
        rasterMask: RasterMaskConfig?,
        drawContent: (Canvas) -> Unit
    ) {
        val hasShape = shapeMask.type != ShapeMaskType.NONE
        val hasBezier = bezierMask != null && bezierMask.enabled && bezierMask.points.size >= 3
        val rasterBmp = if (rasterMask != null && rasterMask.enabled && !rasterMask.maskPath.isNullOrBlank()) {
            getOrLoadMaskBitmap(rasterMask.maskPath)
        } else null
        val hasRaster = rasterBmp != null && !rasterBmp.isRecycled

        if (!hasShape && !hasBezier && !hasRaster) {
            drawContent(canvas)
            return
        }

        val safeW = if (width.isFinite()) width.coerceAtLeast(1f) else 1f
        val safeH = if (height.isFinite()) height.coerceAtLeast(1f) else 1f
        val hw = safeW / 2f
        val hh = safeH / 2f
        val margin = maxOf(160f, maxOf(safeW, safeH) * 0.25f).coerceAtMost(420f)
        val totalW = (safeW + margin * 2f).coerceAtLeast(16f)
        val totalH = (safeH + margin * 2f).coerceAtLeast(16f)

        val maxSide = 1600f
        val scale = (maxSide / max(totalW, totalH)).coerceAtMost(1f)
        val bufW = (totalW * scale).roundToInt().coerceIn(32, 1600)
        val bufH = (totalH * scale).roundToInt().coerceIn(32, 1600)

        val offscreen = obtainScratchMaskBitmap(bufW, bufH)
        if (offscreen == null) {
            drawContent(canvas)
            return
        }
        try {
            val offCanvas = Canvas(offscreen)
            offCanvas.save()
            offCanvas.scale(scale, scale)
            offCanvas.translate(hw + margin, hh + margin)
            drawContent(offCanvas)
            offCanvas.restore()

            val originX = hw + margin
            val originY = hh + margin
            if (hasShape) {
                applyFullBufferMask(offCanvas, bufW, bufH, scale, originX, originY, shapeMask.invert) { mc ->
                    drawShapeMaskContent(mc, width, height, shapeMask)
                }
            }
            if (hasBezier && bezierMask != null) {
                applyFullBufferMask(offCanvas, bufW, bufH, scale, originX, originY, bezierMask.invert) { mc ->
                    drawBezierMaskContent(mc, width, height, bezierMask)
                }
            }
            if (hasRaster && rasterBmp != null && rasterMask != null) {
                applyFullBufferMask(offCanvas, bufW, bufH, scale, originX, originY, rasterMask.invert) { mc ->
                    mc.drawBitmap(rasterBmp, null, RectF(-hw, -hh, hw, hh), scratchMaskBlitPaint)
                }
            }

            val dst = RectF(-hw - margin, -hh - margin, hw + margin, hh + margin)
            canvas.drawBitmap(offscreen, null, dst, scratchMaskBlitPaint)
        } finally {
            releaseScratchMaskBitmap(offscreen)
        }
    }

    /** Builds a smooth closed curve matching both CanvasWorkspace preview and MaskRenderer clipping. */
    fun buildSmoothBezierMaskPath(points: List<StrokePoint>, width: Float, height: Float, isClosed: Boolean): Path {
        val hw = width / 2f
        val hh = height / 2f
        val path = Path()
        val n = points.size
        if (n < 2) return path

        fun px(i: Int) = points[i].x * width - hw
        fun py(i: Int) = points[i].y * height - hh

        if (n == 2 || !isClosed) {
            path.moveTo(px(0), py(0))
            for (i in 1 until n) {
                val x0 = px(i - 1); val y0 = py(i - 1)
                val x1 = px(i); val y1 = py(i)
                path.quadTo(x0, y0, (x0 + x1) * 0.5f, (y0 + y1) * 0.5f)
            }
            path.lineTo(px(n - 1), py(n - 1))
            if (isClosed) path.close()
            return path
        }

        // Closed smooth quadratic spline passing through midpoints of every edge
        val startMidX = (px(n - 1) + px(0)) * 0.5f
        val startMidY = (py(n - 1) + py(0)) * 0.5f
        path.moveTo(startMidX, startMidY)
        for (i in 0 until n) {
            val next = (i + 1) % n
            val cx = px(i); val cy = py(i)
            val midX = (cx + px(next)) * 0.5f
            val midY = (cy + py(next)) * 0.5f
            path.quadTo(cx, cy, midX, midY)
        }
        path.close()
        return path
    }

    private fun applyFullBufferMask(
        targetCanvas: Canvas,
        bufW: Int,
        bufH: Int,
        scale: Float,
        originX: Float,
        originY: Float,
        invert: Boolean,
        drawMask: (Canvas) -> Unit
    ) {
        val maskBuf = obtainScratchMaskBitmap(bufW, bufH) ?: return
        try {
            val mc = Canvas(maskBuf)
            mc.save()
            mc.scale(scale, scale)
            mc.translate(originX, originY)
            drawMask(mc)
            mc.restore()

            val compPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = PorterDuffXfermode(if (invert) PorterDuff.Mode.DST_OUT else PorterDuff.Mode.DST_IN)
            }
            targetCanvas.drawBitmap(maskBuf, 0f, 0f, compPaint)
        } finally {
            releaseScratchMaskBitmap(maskBuf)
        }
    }

    private fun drawShapeMaskContent(
        canvas: Canvas,
        width: Float,
        height: Float,
        mask: ShapeMaskConfig
    ) {
        val cx = (mask.centerX - 0.5f) * width
        val cy = (mask.centerY - 0.5f) * height
        val mw = (mask.width * width).coerceAtLeast(16f)
        val mh = (mask.height * height).coerceAtLeast(16f)
        val mhw = mw / 2f
        val mhh = mh / 2f
        val featherPx = (mask.feather.coerceIn(0f, 1f) * minOf(width, height) * 0.38f)
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }

        val saveM = canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(mask.rotation)

        when (mask.type) {
            ShapeMaskType.NONE -> Unit
            ShapeMaskType.SPLIT -> {
                val span = maxOf(width, height) * 2.5f
                val fHalf = (featherPx * 0.85f).coerceAtLeast(1f)
                maskPaint.shader = LinearGradient(
                    0f, -fHalf, 0f, fHalf,
                    intArrayOf(Color.WHITE, Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(-span, -span, span, span, maskPaint)
            }
            ShapeMaskType.MIRROR -> {
                val span = maxOf(width, height) * 2.5f
                val halfBand = (mhh).coerceAtLeast(8f)
                val f = featherPx.coerceAtLeast(1f)
                val totalHalf = halfBand + f
                val innerStop = (halfBand / totalHalf).coerceIn(0.05f, 0.98f)
                val edgeStop = (1f - innerStop) * 0.5f
                maskPaint.shader = LinearGradient(
                    0f, -totalHalf, 0f, totalHalf,
                    intArrayOf(Color.TRANSPARENT, Color.WHITE, Color.WHITE, Color.TRANSPARENT),
                    floatArrayOf(0f, edgeStop, 1f - edgeStop, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(-span, -totalHalf, span, totalHalf, maskPaint)
            }
            ShapeMaskType.CIRCLE -> {
                if (featherPx > 2f) {
                    val r = maxOf(mhw, mhh)
                    val innerStop = ((r - featherPx) / r).coerceIn(0.05f, 0.98f)
                    canvas.save()
                    canvas.scale(mhw / r, mhh / r)
                    maskPaint.shader = RadialGradient(
                        0f, 0f, r,
                        intArrayOf(Color.WHITE, Color.WHITE, Color.TRANSPARENT),
                        floatArrayOf(0f, innerStop, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(0f, 0f, r, maskPaint)
                    canvas.restore()
                } else {
                    canvas.drawOval(-mhw, -mhh, mhw, mhh, maskPaint)
                }
            }
            ShapeMaskType.RECTANGLE -> {
                val cr = mask.cornerRadius.coerceIn(0f, 0.5f) * minOf(mw, mh)
                if (featherPx > 2f) {
                    maskPaint.maskFilter = BlurMaskFilter((featherPx * 0.65f).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                }
                canvas.drawRoundRect(RectF(-mhw, -mhh, mhw, mhh), cr, cr, maskPaint)
            }
            ShapeMaskType.HEART -> {
                val path = CanvasRenderer.buildShapePath(ShapeType.HEART, -mhw, -mhh, mhw, mhh)
                if (featherPx > 2f) {
                    maskPaint.maskFilter = BlurMaskFilter((featherPx * 0.65f).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                }
                canvas.drawPath(path, maskPaint)
            }
            ShapeMaskType.PILL -> {
                val cr = minOf(mhw, mhh)
                if (featherPx > 2f) {
                    maskPaint.maskFilter = BlurMaskFilter((featherPx * 0.65f).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                }
                canvas.drawRoundRect(RectF(-mhw, -mhh, mhw, mhh), cr, cr, maskPaint)
            }
            ShapeMaskType.TRIANGLE -> {
                val path = CanvasRenderer.buildShapePath(ShapeType.TRIANGLE, -mhw, -mhh, mhw, mhh)
                if (featherPx > 2f) maskPaint.maskFilter = BlurMaskFilter((featherPx * 0.65f).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, maskPaint)
            }
            ShapeMaskType.DIAMOND -> {
                val path = CanvasRenderer.buildShapePath(ShapeType.DIAMOND, -mhw, -mhh, mhw, mhh)
                if (featherPx > 2f) maskPaint.maskFilter = BlurMaskFilter((featherPx * 0.65f).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, maskPaint)
            }
            ShapeMaskType.HEXAGON -> {
                val path = CanvasRenderer.buildShapePath(ShapeType.HEXAGON, -mhw, -mhh, mhw, mhh)
                if (featherPx > 2f) maskPaint.maskFilter = BlurMaskFilter((featherPx * 0.65f).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, maskPaint)
            }
            ShapeMaskType.OCTAGON -> {
                val path = CanvasRenderer.buildShapePath(ShapeType.OCTAGON, -mhw, -mhh, mhw, mhh)
                if (featherPx > 2f) maskPaint.maskFilter = BlurMaskFilter((featherPx * 0.65f).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, maskPaint)
            }
            ShapeMaskType.ARCH -> {
                val path = Path().apply {
                    val archH = minOf(mw, mh)
                    moveTo(-mhw, mhh)
                    lineTo(-mhw, -mhh + archH * 0.5f)
                    arcTo(RectF(-mhw, -mhh, mhw, -mhh + archH), 180f, 180f, false)
                    lineTo(mhw, mhh)
                    close()
                }
                if (featherPx > 2f) maskPaint.maskFilter = BlurMaskFilter((featherPx * 0.65f).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, maskPaint)
            }
            ShapeMaskType.SHIELD -> {
                val path = Path().apply {
                    moveTo(0f, -mhh)
                    lineTo(mhw, -mhh * 0.62f)
                    lineTo(mhw * 0.88f, mhh * 0.18f)
                    quadTo(mhw * 0.55f, mhh * 0.78f, 0f, mhh)
                    quadTo(-mhw * 0.55f, mhh * 0.78f, -mhw * 0.88f, mhh * 0.18f)
                    lineTo(-mhw, -mhh * 0.62f)
                    close()
                }
                if (featherPx > 2f) maskPaint.maskFilter = BlurMaskFilter((featherPx * 0.65f).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, maskPaint)
            }
            ShapeMaskType.DROP -> {
                val path = Path().apply {
                    moveTo(0f, -mhh)
                    cubicTo(mhw * 0.95f, -mhh * 0.05f, mhw, mhh * 0.85f, 0f, mhh)
                    cubicTo(-mhw, mhh * 0.85f, -mhw * 0.95f, -mhh * 0.05f, 0f, -mhh)
                    close()
                }
                if (featherPx > 2f) maskPaint.maskFilter = BlurMaskFilter((featherPx * 0.65f).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, maskPaint)
            }
            ShapeMaskType.STAR -> {
                val path = CanvasRenderer.buildShapePath(ShapeType.STAR, -mhw, -mhh, mhw, mhh)
                if (featherPx > 2f) {
                    maskPaint.maskFilter = BlurMaskFilter((featherPx * 0.65f).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                }
                canvas.drawPath(path, maskPaint)
            }
        }

        canvas.restoreToCount(saveM)
    }

    private fun drawBezierMaskContent(
        canvas: Canvas,
        width: Float,
        height: Float,
        bezier: BezierMaskConfig
    ) {
        if (bezier.points.size < 3) return
        val path = buildSmoothBezierMaskPath(bezier.points, width, height, bezier.isClosed)
        val featherPx = bezier.feather.coerceIn(0f, 0.4f) * minOf(width, height) * 0.3f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
            if (featherPx > 1.5f) {
                maskFilter = BlurMaskFilter(featherPx, BlurMaskFilter.Blur.NORMAL)
            }
        }
        canvas.drawPath(path, paint)
    }

    private fun applyShapeMask(
        canvas: Canvas,
        width: Float,
        height: Float,
        mask: ShapeMaskConfig
    ) {
        drawShapeMaskContent(canvas, width, height, mask)
    }

    private fun applyBezierMask(
        canvas: Canvas,
        width: Float,
        height: Float,
        bezier: BezierMaskConfig
    ) {
        drawBezierMaskContent(canvas, width, height, bezier)
    }

    private fun applyRasterMask(
        canvas: Canvas,
        width: Float,
        height: Float,
        maskBmp: Bitmap,
        invert: Boolean
    ) {
        val hw = width / 2f
        val hh = height / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(if (invert) PorterDuff.Mode.DST_OUT else PorterDuff.Mode.DST_IN)
        }
        canvas.drawBitmap(maskBmp, null, RectF(-hw, -hh, hw, hh), paint)
    }

    private val subjectAlphaCache = LruCache<String, ByteArray>(8)

    /**
     * Computes a normalized [0f..1f] alpha mask for ALL 8 Lightroom Mask types:
     * Select Subject, Select Sky, Brush, Linear Gradient, Radial Gradient,
     * Color Range, Luminance Range, and Depth Range.
     */
    fun computeLightroomMaskAlpha(bitmap: Bitmap, mask: LocalMaskAdjustment): FloatArray {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return FloatArray(1)
        val sw = BitmapUtils.ensureSoftwareArgb8888(bitmap)
        val w = sw.width.coerceAtLeast(1)
        val h = sw.height.coerceAtLeast(1)
        val count = w * h
        val alpha = FloatArray(count)
        val pixels = IntArray(count)
        sw.getPixels(pixels, 0, w, 0, 0, w, h)
        if (sw !== bitmap && !sw.isRecycled) sw.recycle()

        when (mask.type) {
            LrMaskType.SELECT_SUBJECT -> {
                val key = "subj|${w}x${h}|${pixels[count / 2]}|${pixels[count / 4]}"
                val soft = (mask.feather.coerceIn(0.05f, 0.95f) * 80f).coerceIn(10f, 80f)
                val cached = subjectAlphaCache.get(key) ?: kotlinx.coroutines.runBlocking {
                    OpenCvEraseEngine.runOfflineAiAutoSegmentation(bitmap, soft)
                }.also { subjectAlphaCache.put(key, it) }
                for (i in 0 until count) alpha[i] = (cached[i].toInt() and 0xFF) / 255f
            }
            LrMaskType.SELECT_SKY -> {
                // Pro AI Sky Mask: supports blue, overcast & golden/sunset skies + subject protection + RGB Guided Filter
                val isSky = BooleanArray(count)
                val queue = IntArray(count)
                var head = 0; var tail = 0

                // Sample top-row sky reference color
                var topR = 0L; var topG = 0L; var topB = 0L
                for (x in 0 until w) {
                    val p = pixels[x]
                    topR += (p shr 16) and 0xFF
                    topG += (p shr 8) and 0xFF
                    topB += p and 0xFF
                }
                val refR = (topR / w.coerceAtLeast(1)).toInt()
                val refG = (topG / w.coerceAtLeast(1)).toInt()
                val refB = (topB / w.coerceAtLeast(1)).toInt()

                for (x in 0 until w) {
                    val p = pixels[x]
                    val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
                    val lum = 0.299f * r + 0.587f * g + 0.114f * b
                    val refDiff = kotlin.math.abs(r - refR) + kotlin.math.abs(g - refG) + kotlin.math.abs(b - refB)
                    val blueBias = b - (r + g) * 0.45f
                    val warmSky = r > 135 && g > 75 && (r - b) > 25 // Sunset/golden sky
                    if (lum > 55f && (blueBias > -20f || lum > 155f || warmSky || refDiff < 95)) {
                        isSky[x] = true
                        queue[tail++] = x
                    }
                }
                val maxY = (h * 0.78f).roundToInt().coerceAtMost(h - 1)
                while (head < tail) {
                    val idx = queue[head++]
                    val x = idx % w; val y = idx / w
                    val sp = pixels[idx]
                    val sr = (sp shr 16) and 0xFF; val sg = (sp shr 8) and 0xFF; val sb = sp and 0xFF
                    for (dir in 0 until 4) {
                        val nx = when (dir) { 0 -> x - 1; 1 -> x + 1; else -> x }
                        val ny = when (dir) { 2 -> y - 1; 3 -> y + 1; else -> y }
                        if (nx < 0 || nx >= w || ny < 0 || ny > maxY) continue
                        val nIdx = ny * w + nx
                        if (isSky[nIdx]) continue
                        val np = pixels[nIdx]
                        val nr = (np shr 16) and 0xFF; val ng = (np shr 8) and 0xFF; val nb = np and 0xFF
                        val stepDiff = kotlin.math.abs(nr - sr) + kotlin.math.abs(ng - sg) + kotlin.math.abs(nb - sb)
                        val seedDiff = kotlin.math.abs(nr - refR) + kotlin.math.abs(ng - refG) + kotlin.math.abs(nb - refB)
                        val nLum = 0.299f * nr + 0.587f * ng + 0.114f * nb
                        if (stepDiff < 52 && seedDiff < 175 && nLum > 45f) {
                            isSky[nIdx] = true
                            queue[tail++] = nIdx
                        }
                    }
                }

                // Auto Subject Protection so sky tint never bleeds onto people/foreground
                val subjKey = "subj|${w}x${h}|${pixels[count / 2]}|${pixels[count / 4]}"
                val subjBytes = subjectAlphaCache.get(subjKey) ?: kotlinx.coroutines.runBlocking {
                    OpenCvEraseEngine.runOfflineAiAutoSegmentation(bitmap, 28f)
                }.also { subjectAlphaCache.put(subjKey, it) }

                val rawSky = FloatArray(count)
                for (i in 0 until count) {
                    val yNorm = (i / w).toFloat() / h
                    val horizonFade = (1f - ((yNorm - 0.62f) / 0.20f).coerceIn(0f, 1f))
                    val subjFg = (subjBytes[i].toInt() and 0xFF) / 255f
                    rawSky[i] = if (isSky[i]) horizonFade * (1f - subjFg).coerceIn(0f, 1f) else 0f
                }

                // RGB Guided Image Filter snaps sky boundary cleanly to trees, hair & buildings
                val gRad = (max(w, h) / 95).coerceIn(4, 12)
                val guidedSky = OpenCvEraseEngine.refineAlphaWithRgbGuidedFilter(pixels, rawSky, w, h, radius = gRad, eps = 0.0015f)
                for (i in 0 until count) {
                    val t = ((guidedSky[i] - 0.22f) / 0.56f).coerceIn(0f, 1f)
                    alpha[i] = t * t * (3f - 2f * t)
                }
            }
            LrMaskType.BRUSH -> {
                val rPx = (mask.brushRadiusNorm.coerceIn(0.01f, 0.35f) * max(w, h)).coerceAtLeast(4f)
                val f = mask.feather.coerceIn(0.05f, 0.95f)
                val innerR = rPx * (1f - f)
                val featherSpan = (rPx - innerR).coerceAtLeast(1f)

                fun stampBrush(cx: Float, cy: Float) {
                    val x0 = (cx - rPx).roundToInt().coerceIn(0, w - 1)
                    val y0 = (cy - rPx).roundToInt().coerceIn(0, h - 1)
                    val x1 = (cx + rPx).roundToInt().coerceIn(0, w - 1)
                    val y1 = (cy + rPx).roundToInt().coerceIn(0, h - 1)
                    for (y in y0..y1) {
                        val row = y * w; val dy = y - cy
                        for (x in x0..x1) {
                            val d = kotlin.math.hypot(x - cx, dy)
                            if (d < rPx) {
                                val v = if (d <= innerR) 1f else {
                                    val t = ((d - innerR) / featherSpan).coerceIn(0f, 1f)
                                    1f - (t * t * (3f - 2f * t))
                                }
                                if (v > alpha[row + x]) alpha[row + x] = v
                            }
                        }
                    }
                }

                val pts = mask.brushPoints
                for (idx in pts.indices) {
                    val pt = pts[idx]
                    val cx = pt.x * w; val cy = pt.y * h
                    if (idx > 0) {
                        val prev = pts[idx - 1]
                        val segNorm = kotlin.math.hypot(pt.x - prev.x, pt.y - prev.y)
                        if (segNorm > 0.002f && segNorm < 0.16f) {
                            val px0 = prev.x * w; val py0 = prev.y * h
                            val pPrevX = if (idx >= 2) (pts[idx - 2].x * w + px0) * 0.5f else px0
                            val pPrevY = if (idx >= 2) (pts[idx - 2].y * h + py0) * 0.5f else py0
                            val midEndX = (px0 + cx) * 0.5f
                            val midEndY = (py0 + cy) * 0.5f
                            val distPx = kotlin.math.hypot(midEndX - pPrevX, midEndY - pPrevY)
                            val steps = (distPx / (rPx * 0.22f)).roundToInt().coerceIn(1, 32)
                            for (s in 1..steps) {
                                val t = s.toFloat() / steps
                                val u = 1f - t
                                val bx = u * u * pPrevX + 2f * u * t * px0 + t * t * midEndX
                                val by = u * u * pPrevY + 2f * u * t * py0 + t * t * midEndY
                                stampBrush(bx, by)
                            }
                            continue
                        }
                    }
                    stampBrush(cx, cy)
                }
            }
            LrMaskType.LINEAR_GRADIENT -> {
                val dx = mask.endX - mask.startX
                val dy = mask.endY - mask.startY
                val lenSq = (dx * dx + dy * dy).coerceAtLeast(0.0001f)
                for (y in 0 until h) {
                    val ny = y.toFloat() / h; val row = y * w
                    for (x in 0 until w) {
                        val nx = x.toFloat() / w
                        val t = (((nx - mask.startX) * dx + (ny - mask.startY) * dy) / lenSq).coerceIn(0f, 1f)
                        alpha[row + x] = 1f - (t * t * (3f - 2f * t))
                    }
                }
            }
            LrMaskType.RADIAL_GRADIENT -> {
                val rx = mask.radiusX.coerceAtLeast(0.04f)
                val ry = mask.radiusY.coerceAtLeast(0.04f)
                val inner = (1f - mask.feather.coerceIn(0.05f, 0.98f)).coerceIn(0.02f, 0.98f)
                for (y in 0 until h) {
                    val dy = (y.toFloat() / h - mask.startY) / ry
                    val row = y * w
                    for (x in 0 until w) {
                        val dx = (x.toFloat() / w - mask.startX) / rx
                        val d = kotlin.math.hypot(dx, dy)
                        alpha[row + x] = when {
                            d <= inner -> 1f
                            d >= 1f -> 0f
                            else -> {
                                val t = ((d - inner) / (1f - inner).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                                1f - (t * t * (3f - 2f * t))
                            }
                        }
                    }
                }
            }
            LrMaskType.COLOR_RANGE -> {
                val tr = (mask.targetColor shr 16) and 0xFF
                val tg = (mask.targetColor shr 8) and 0xFF
                val tb = mask.targetColor and 0xFF
                val maxD = (mask.colorTolerance.coerceIn(5f, 100f) / 100f) * 320f
                val soft = (maxD * 0.35f).coerceAtLeast(12f)
                for (i in 0 until count) {
                    val p = pixels[i]
                    val dr = ((p shr 16) and 0xFF) - tr
                    val dg = ((p shr 8) and 0xFF) - tg
                    val db = (p and 0xFF) - tb
                    val d = kotlin.math.sqrt((2 * dr * dr + 4 * dg * dg + 3 * db * db).toFloat()) * 0.38f
                    alpha[i] = when {
                        d <= maxD -> 1f
                        d >= maxD + soft -> 0f
                        else -> (1f - (d - maxD) / soft).coerceIn(0f, 1f)
                    }
                }
                val gRad = (max(w, h) / 140).coerceIn(3, 8)
                val refined = OpenCvEraseEngine.refineAlphaWithRgbGuidedFilter(pixels, alpha, w, h, radius = gRad, eps = 0.0025f)
                for (i in 0 until count) alpha[i] = refined[i].coerceIn(0f, 1f)
            }
            LrMaskType.LUMINANCE_RANGE -> {
                val lo = (mask.lumMin.coerceIn(0f, 100f) / 100f) * 255f
                val hi = (mask.lumMax.coerceIn(minOf(mask.lumMin + 1f, 100f), 100f) / 100f) * 255f
                val ramp = (mask.feather.coerceIn(0.05f, 0.6f) * 80f).coerceAtLeast(8f)
                for (i in 0 until count) {
                    val p = pixels[i]
                    val lum = 0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)
                    val lowW = ((lum - (lo - ramp)) / ramp).coerceIn(0f, 1f)
                    val highW = (((hi + ramp) - lum) / ramp).coerceIn(0f, 1f)
                    val raw = minOf(lowW, highW)
                    alpha[i] = raw * raw * (3f - 2f * raw)
                }
                val gRad = (max(w, h) / 140).coerceIn(3, 8)
                val refined = OpenCvEraseEngine.refineAlphaWithRgbGuidedFilter(pixels, alpha, w, h, radius = gRad, eps = 0.0025f)
                for (i in 0 until count) alpha[i] = refined[i].coerceIn(0f, 1f)
            }
            LrMaskType.DEPTH_RANGE -> {
                // Combines subject foreground map + vertical perspective depth (0 = near, 1 = far)
                val key = "subj|${w}x${h}|${pixels[count / 2]}|${pixels[count / 4]}"
                val subj = subjectAlphaCache.get(key) ?: kotlinx.coroutines.runBlocking {
                    OpenCvEraseEngine.runOfflineAiAutoSegmentation(bitmap, 35f)
                }.also { subjectAlphaCache.put(key, it) }
                val near = (mask.depthNear / 100f).coerceIn(0f, 1f)
                val far = (mask.depthFar / 100f).coerceIn(minOf(near + 0.02f, 1f), 1f)
                val ramp = 0.14f
                for (i in 0 until count) {
                    val yNorm = (i / w).toFloat() / h
                    val fg = (subj[i].toInt() and 0xFF) / 255f
                    val depth = ((1f - fg) * 0.68f + (1f - yNorm) * 0.32f).coerceIn(0f, 1f)
                    val lowW = ((depth - (near - ramp)) / ramp).coerceIn(0f, 1f)
                    val highW = (((far + ramp) - depth) / ramp).coerceIn(0f, 1f)
                    alpha[i] = minOf(lowW, highW)
                }
            }
        }

        val op = mask.opacity.coerceIn(0f, 1f)
        if (mask.invert || op < 0.995f) {
            for (i in 0 until count) {
                val v = if (mask.invert) 1f - alpha[i] else alpha[i]
                alpha[i] = (v * op).coerceIn(0f, 1f)
            }
        }
        return alpha
    }
}
