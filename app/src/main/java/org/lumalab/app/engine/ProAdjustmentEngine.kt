package org.lumalab.app.engine

import android.graphics.*
import android.util.LruCache
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.lumalab.app.LumaLabApplication
import org.lumalab.app.model.*
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.*
import kotlin.random.Random

object ProAdjustmentEngine {

    private val engineScope = CoroutineScope(SupervisorJob() + DeviceTierManager.effectWorkerDispatcher)
    private val adjustedCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>((DeviceTierManager.effectCacheCapKb / 2).coerceIn(6 * 1024, 28 * 1024)) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int =
                (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    private val eraseColorCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>((DeviceTierManager.effectCacheCapKb / 3).coerceIn(4 * 1024, 20 * 1024)) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int =
                (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    private val basePreviewCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>((DeviceTierManager.effectCacheCapKb / 4).coerceIn(4 * 1024, 16 * 1024)) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int =
                (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    private val basePixelsCache = LruCache<String, Triple<Int, Int, IntArray>>(8)
    private val lastReadyByTarget = ConcurrentHashMap<String, Bitmap>()
    private val lastReadyKeyByTarget = ConcurrentHashMap<String, String>()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val hiResJobs = ConcurrentHashMap<String, Job>()
    private val pendingKeys = ConcurrentHashMap<String, String>()

    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            adjustedCache.evictAll()
            eraseColorCache.evictAll()
            basePreviewCache.evictAll()
            basePixelsCache.evictAll()
            lastReadyByTarget.clear()
        } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            basePixelsCache.evictAll()
            basePreviewCache.evictAll()
            adjustedCache.trimToSize(adjustedCache.maxSize() / 3)
            eraseColorCache.trimToSize(eraseColorCache.maxSize() / 2)
            if (DeviceTierManager.isLowRamTier) lastReadyByTarget.clear()
        } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            adjustedCache.trimToSize(adjustedCache.maxSize() / 2)
            eraseColorCache.trimToSize(eraseColorCache.maxSize() / 2)
        }
    }

    private fun isFastPerPixelOnly(adj: ProAdjustments): Boolean {
        return adj.blurAmount == 0f &&
            adj.texture == 0f &&
            adj.clarity == 0f &&
            adj.sharpening == 0f &&
            adj.noiseReduction == 0f &&
            !adj.removeChromaticAberration &&
            (!adj.enableLensCorrections || adj.lensDistortion == 0f) &&
            adj.localMasks.none { it.enabled && it.hasAdjustments() }
    }

    private fun getOrBuildFastBasePixels(baseKey: String, sourceProvider: () -> Bitmap, fastDim: Int = 280): Triple<Int, Int, IntArray>? {
        basePixelsCache.get(baseKey)?.let { return it }
        val src = sourceProvider()
        if (src.isRecycled || src.width <= 0 || src.height <= 0) return null
        val swSrc = BitmapUtils.ensureSoftwareArgb8888(src)
        val scaled = downscaleProxy(swSrc, fastDim)
        val w = scaled.width
        val h = scaled.height
        val px = IntArray(w * h)
        scaled.getPixels(px, 0, w, 0, 0, w, h)
        if (swSrc !== src && swSrc !== scaled && !swSrc.isRecycled) swSrc.recycle()
        if (scaled !== src && !scaled.isRecycled) scaled.recycle()
        val entry = Triple(w, h, px)
        basePixelsCache.put(baseKey, entry)
        return entry
    }

    private fun renderFastPerPixelFromCachedBase(baseEntry: Triple<Int, Int, IntArray>, adj: ProAdjustments): Bitmap {
        val (w, h, basePx) = baseEntry
        val outPx = basePx.clone()
        applyPixelPipelineInPlace(outPx, w, h, adj)
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private val _previewRevision = MutableStateFlow(0)
    val previewRevision: StateFlow<Int> = _previewRevision.asStateFlow()

    fun getOrRequestLayerPreview(
        layerId: String,
        sourceKey: String,
        sourceBitmap: Bitmap,
        adjustments: ProAdjustments,
        eraseColorEnabled: Boolean,
        eraseColorRules: List<EraseColorRule>
    ): Bitmap {
        if (sourceBitmap.isRecycled || sourceBitmap.width <= 0 || sourceBitmap.height <= 0) {
            return sourceBitmap
        }
        val hasErase = eraseColorEnabled && eraseColorRules.isNotEmpty()
        if (adjustments.isIdentity() && !hasErase) {
            activeJobs.remove(layerId)?.cancel()
            hiResJobs.remove(layerId)?.cancel()
            pendingKeys.remove(layerId)
            return sourceBitmap
        }
        val eraseHash = if (hasErase) eraseColorRules.hashCode() else 0
        val cacheKey = "layer|$sourceKey|${adjustments.hashCode()}|$eraseHash"
        val hiResKey = "hi|$cacheKey"

        adjustedCache.get(hiResKey)?.takeIf { !it.isRecycled }?.let {
            lastReadyByTarget[layerId] = it
            lastReadyKeyByTarget[layerId] = cacheKey
            return it
        }
        adjustedCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let {
            lastReadyByTarget[layerId] = it
            lastReadyKeyByTarget[layerId] = cacheKey
            return it
        }

        // Ultra-fast 60fps synchronous path using cached 480px pixels + debounced 1280px crisp upgrade
        if (isFastPerPixelOnly(adjustments) && !hasErase) {
            activeJobs.remove(layerId)?.cancel()
            pendingKeys[layerId] = cacheKey
            val fastBaseKey = "layerFast480|$sourceKey|${sourceBitmap.width}x${sourceBitmap.height}"
            val baseEntry = getOrBuildFastBasePixels(fastBaseKey, { sourceBitmap }, fastDim = 280)
            if (baseEntry != null) {
                val fastBmp = renderFastPerPixelFromCachedBase(baseEntry, adjustments)
                if (!fastBmp.isRecycled) {
                    adjustedCache.put(cacheKey, fastBmp)
                    lastReadyByTarget[layerId] = fastBmp
                    lastReadyKeyByTarget[layerId] = cacheKey

                    // Schedule crisp 1280px upgrade once slider settles (150ms)
                    if (maxOf(sourceBitmap.width, sourceBitmap.height) > 520) {
                        hiResJobs[layerId]?.cancel()
                        val hiBaseKey = "layerHi1280|$sourceKey|${sourceBitmap.width}x${sourceBitmap.height}"
                        val cachedHiBase = basePreviewCache.get(hiBaseKey)?.takeIf { !it.isRecycled }
                        hiResJobs[layerId] = engineScope.launch {
                            delay(220)
                            if (!isActive || pendingKeys[layerId] != cacheKey) return@launch
                            val hiBase = cachedHiBase ?: run {
                                if (sourceBitmap.isRecycled) return@launch
                                val sw = BitmapUtils.ensureSoftwareArgb8888(sourceBitmap)
                                val sc = downscaleProxy(sw, 1280)
                                val safe = if (sc === sourceBitmap) sc.copy(Bitmap.Config.ARGB_8888, false) else sc
                                if (sw !== sourceBitmap && sw !== safe && !sw.isRecycled) sw.recycle()
                                if (!safe.isRecycled) basePreviewCache.put(hiBaseKey, safe)
                                safe
                            }
                            if (!isActive || hiBase.isRecycled || pendingKeys[layerId] != cacheKey) return@launch
                            val hiOut = applyAdjustments(hiBase, adjustments, maxDim = 1280)
                            if (isActive && pendingKeys[layerId] == cacheKey && !hiOut.isRecycled) {
                                adjustedCache.put(hiResKey, hiOut)
                                lastReadyByTarget[layerId] = hiOut
                                lastReadyKeyByTarget[layerId] = cacheKey
                                _previewRevision.value = _previewRevision.value + 1
                            }
                        }
                    }
                    return fastBmp
                }
            }
        }

        if (pendingKeys[layerId] != cacheKey) {
            pendingKeys[layerId] = cacheKey
            activeJobs[layerId]?.cancel()
            hiResJobs.remove(layerId)?.cancel()
            val hiBaseKey = "layerHi1024|$sourceKey|${sourceBitmap.width}x${sourceBitmap.height}"
            val reusableBase = basePreviewCache.get(hiBaseKey)?.takeIf { !it.isRecycled }
            activeJobs[layerId] = engineScope.launch {
                try {
                    delay(20)
                    if (!isActive || pendingKeys[layerId] != cacheKey) return@launch
                    val srcBase = reusableBase ?: run {
                        if (sourceBitmap.isRecycled) return@launch
                        val swSrc = BitmapUtils.ensureSoftwareArgb8888(sourceBitmap)
                        val scaled = downscaleProxy(swSrc, 1024)
                        val safe = if (scaled === sourceBitmap) scaled.copy(Bitmap.Config.ARGB_8888, false) else scaled
                        if (swSrc !== sourceBitmap && swSrc !== safe && !swSrc.isRecycled) swSrc.recycle()
                        if (!safe.isRecycled) basePreviewCache.put(hiBaseKey, safe)
                        safe
                    }
                    if (!isActive || srcBase.isRecycled || pendingKeys[layerId] != cacheKey) return@launch
                    val processed = withContext(Dispatchers.Default) {
                        applyLayerPipeline(
                            source = srcBase,
                            adj = adjustments,
                            eraseColorEnabled = eraseColorEnabled,
                            eraseColorRules = eraseColorRules,
                            maxDim = 1024
                        )
                    }
                    if (isActive && pendingKeys[layerId] == cacheKey && !processed.isRecycled) {
                        adjustedCache.put(cacheKey, processed)
                        lastReadyByTarget[layerId] = processed
                        lastReadyKeyByTarget[layerId] = cacheKey
                        _previewRevision.value = _previewRevision.value + 1
                    }
                } finally {
                    pendingKeys.remove(layerId, cacheKey)
                }
            }
        }

        return lastReadyByTarget[layerId]?.takeIf { !it.isRecycled } ?: sourceBitmap
    }

    fun getOrRequestGlobalPreview(
        cacheKey: String,
        renderBaseBitmap: () -> Bitmap,
        adjustments: ProAdjustments
    ): Bitmap? {
        val targetKey = "__global__|$cacheKey"
        val fullKey = "global|$cacheKey|${adjustments.hashCode()}"
        val hiResKey = "hi|$fullKey"
        adjustedCache.get(hiResKey)?.takeIf { !it.isRecycled }?.let {
            lastReadyByTarget[targetKey] = it
            lastReadyKeyByTarget[targetKey] = fullKey
            return it
        }
        adjustedCache.get(fullKey)?.takeIf { !it.isRecycled }?.let {
            lastReadyByTarget[targetKey] = it
            lastReadyKeyByTarget[targetKey] = fullKey
            return it
        }

        // Ultra-fast 60fps synchronous path using cached 480px pixels + debounced 1280px crisp upgrade
        if (isFastPerPixelOnly(adjustments)) {
            activeJobs.remove(targetKey)?.cancel()
            pendingKeys[targetKey] = fullKey
            val fastBaseKey = "globalFast480|$cacheKey"
            val baseEntry = getOrBuildFastBasePixels(fastBaseKey, {
                val rendered = renderBaseBitmap()
                val scaled = downscaleProxy(rendered, 480)
                if (rendered !== scaled && !rendered.isRecycled) rendered.recycle()
                scaled
            }, fastDim = 280)
            if (baseEntry != null) {
                val fastBmp = renderFastPerPixelFromCachedBase(baseEntry, adjustments)
                if (!fastBmp.isRecycled) {
                    adjustedCache.put(fullKey, fastBmp)
                    lastReadyByTarget[targetKey] = fastBmp
                    lastReadyKeyByTarget[targetKey] = fullKey

                    hiResJobs[targetKey]?.cancel()
                    hiResJobs[targetKey] = engineScope.launch {
                        delay(220)
                        if (!isActive || pendingKeys[targetKey] != fullKey) return@launch
                        val baseKey = "base|$cacheKey"
                        val hiBase = basePreviewCache.get(baseKey)?.takeIf { !it.isRecycled } ?: run {
                            val rendered = renderBaseBitmap()
                            val scaled = downscaleProxy(rendered, 1280)
                            val safeBase = if (scaled === rendered) scaled.copy(Bitmap.Config.ARGB_8888, false) else scaled
                            if (rendered !== safeBase && !rendered.isRecycled) rendered.recycle()
                            if (!safeBase.isRecycled) basePreviewCache.put(baseKey, safeBase)
                            safeBase
                        }
                        if (!isActive || hiBase.isRecycled || pendingKeys[targetKey] != fullKey) return@launch
                        val hiOut = applyAdjustments(hiBase, adjustments, maxDim = 1280)
                        if (isActive && pendingKeys[targetKey] == fullKey && !hiOut.isRecycled) {
                            adjustedCache.put(hiResKey, hiOut)
                            lastReadyByTarget[targetKey] = hiOut
                            lastReadyKeyByTarget[targetKey] = fullKey
                            _previewRevision.value = _previewRevision.value + 1
                        }
                    }
                    return fastBmp
                }
            }
        }

        if (pendingKeys[targetKey] != fullKey) {
            pendingKeys[targetKey] = fullKey
            activeJobs[targetKey]?.cancel()
            hiResJobs.remove(targetKey)?.cancel()
            activeJobs[targetKey] = engineScope.launch {
                try {
                    delay(20)
                    if (!isActive || pendingKeys[targetKey] != fullKey) return@launch
                    val baseBmp = renderBaseBitmap()
                    val processed = applyAdjustments(baseBmp, adjustments, maxDim = 1024)
                    if (processed !== baseBmp && !baseBmp.isRecycled) baseBmp.recycle()
                    if (isActive && pendingKeys[targetKey] == fullKey && !processed.isRecycled) {
                        adjustedCache.put(fullKey, processed)
                        lastReadyByTarget[targetKey] = processed
                        lastReadyKeyByTarget[targetKey] = fullKey
                        _previewRevision.value = _previewRevision.value + 1
                    }
                } finally {
                    pendingKeys.remove(targetKey, fullKey)
                }
            }
        }
        return lastReadyByTarget[targetKey]?.takeIf { !it.isRecycled }
    }

    fun applyLayerPipeline(
        source: Bitmap,
        adj: ProAdjustments,
        eraseColorEnabled: Boolean,
        eraseColorRules: List<EraseColorRule>,
        maxDim: Int = 2048
    ): Bitmap {
        var current = downscaleProxy(BitmapUtils.ensureSoftwareArgb8888(source), maxDim)
        if (eraseColorEnabled && eraseColorRules.isNotEmpty()) {
            val erased = applyEraseColorRulesSync(current, eraseColorRules)
            if (current !== source && !current.isRecycled) current.recycle()
            current = erased
        }
        if (!adj.isIdentity()) {
            val adjusted = applyAdjustments(current, adj, maxDim)
            if (current !== source && current !== adjusted && !current.isRecycled) current.recycle()
            current = adjusted
        }
        return current
    }

    /**
     * Synchronous, strictly-keyed Erase Color pass (never depends on layer x/y/width/height/scale/rotation).
     * Guarantees instant live preview while dragging tolerance/smoothness and zero flash-back on layer move.
     */
    fun getOrApplyEraseColorSync(
        sourceKey: String,
        sourceBitmap: Bitmap,
        rules: List<EraseColorRule>,
        maxDim: Int = 960,
        isSync: Boolean = false
    ): Bitmap {
        if (rules.isEmpty() || sourceBitmap.isRecycled || sourceBitmap.width <= 0 || sourceBitmap.height <= 0) {
            return sourceBitmap
        }
        val effectiveDim = if (isSync) maxDim.coerceAtLeast(32) else minOf(maxDim.coerceAtLeast(32), 960)
        val cacheKey = "erase|$sourceKey|$effectiveDim|${sourceBitmap.width}x${sourceBitmap.height}|${sourceBitmap.generationId}|${rules.hashCode()}"
        eraseColorCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return it }

        val swSrc = BitmapUtils.ensureSoftwareArgb8888(sourceBitmap)
        val base = downscaleProxy(swSrc, effectiveDim)
        val erased = applyEraseColorRulesSync(base, rules)
        if (swSrc !== sourceBitmap && swSrc !== base && !swSrc.isRecycled) swSrc.recycle()
        if (base !== sourceBitmap && base !== erased && !base.isRecycled) base.recycle()
        if (!erased.isRecycled) {
            eraseColorCache.put(cacheKey, erased)
        }
        return erased
    }

    fun applyEraseColorRulesSync(
        source: Bitmap,
        rules: List<EraseColorRule>
    ): Bitmap {
        if (rules.isEmpty() || source.isRecycled || source.width <= 0 || source.height <= 0) return source
        val swSource = BitmapUtils.ensureSoftwareArgb8888(source)
        val out = swSource.copy(Bitmap.Config.ARGB_8888, true)
        out.setHasAlpha(true)
        if (swSource !== source && !swSource.isRecycled) swSource.recycle()
        val w = out.width
        val h = out.height
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)

        val ruleCount = rules.size
        val tr = IntArray(ruleCount)
        val tg = IntArray(ruleCount)
        val tb = IntArray(ruleCount)
        val threshD = FloatArray(ruleCount)
        val featherD = FloatArray(ruleCount)
        val threshSq = FloatArray(ruleCount)
        val maxCutSq = FloatArray(ruleCount)
        for (k in 0 until ruleCount) {
            val r = rules[k]
            tr[k] = (r.color ushr 16) and 0xFF
            tg[k] = (r.color ushr 8) and 0xFF
            tb[k] = r.color and 0xFF
            val td = (r.tolerance.coerceIn(0f, 70f) / 70f) * 245f
            val fd = r.smoothEdges.coerceIn(0f, 10f) * 14f
            threshD[k] = td
            featherD[k] = fd
            threshSq[k] = td * td
            val mc = td + fd
            maxCutSq[k] = mc * mc
        }

        for (i in pixels.indices) {
            val px = pixels[i]
            val a = (px ushr 24) and 0xFF
            if (a == 0) continue
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF

            var minFactor = 1f
            for (k in 0 until ruleCount) {
                val dr = (r - tr[k]).toFloat()
                val dg = (g - tg[k]).toFloat()
                val db = (b - tb[k]).toFloat()
                val distSq = dr * dr + dg * dg + db * db
                if (distSq <= threshSq[k]) {
                    minFactor = 0f
                    break
                } else if (featherD[k] > 0f && distSq < maxCutSq[k]) {
                    val dist = sqrt(distSq)
                    val f = ((dist - threshD[k]) / featherD[k]).coerceIn(0f, 1f)
                    if (f < minFactor) minFactor = f
                }
            }
            if (minFactor <= 0f) {
                pixels[i] = px and 0x00FFFFFF
            } else if (minFactor < 1f) {
                val newA = (a * minFactor).roundToInt().coerceIn(0, a)
                pixels[i] = (newA shl 24) or (px and 0x00FFFFFF)
            }
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    fun clearCache() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        hiResJobs.values.forEach { it.cancel() }
        hiResJobs.clear()
        adjustedCache.evictAll()
        eraseColorCache.evictAll()
        basePreviewCache.evictAll()
        basePixelsCache.evictAll()
        lastReadyByTarget.clear()
        lastReadyKeyByTarget.clear()
        pendingKeys.clear()
    }

    fun computeAutoAdjustments(sourceBitmap: Bitmap): ProAdjustments {
        val sample = downscaleProxy(sourceBitmap, 160)
        val w = sample.width
        val h = sample.height
        val pixels = IntArray(w * h)
        sample.getPixels(pixels, 0, w, 0, 0, w, h)
        if (sample !== sourceBitmap && !sample.isRecycled) sample.recycle()

        val hist = IntArray(256)
        var sumLum = 0.0
        for (p in pixels) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val luma = (0.299 * r + 0.587 * g + 0.114 * b).roundToInt().coerceIn(0, 255)
            hist[luma]++
            sumLum += luma
        }
        val total = pixels.size.coerceAtLeast(1)
        val meanLuma = (sumLum / total).toFloat()

        var acc = 0
        var p2 = 0
        var p98 = 255
        for (i in 0..255) {
            acc += hist[i]
            if (acc >= total * 0.02 && p2 == 0) p2 = i
            if (acc >= total * 0.98) {
                p98 = i
                break
            }
        }
        val range = (p98 - p2).coerceAtLeast(24)
        val targetExposure = ((128f - meanLuma) * 0.45f).coerceIn(-45f, 45f)
        val targetContrast = ((195f - range) * 0.35f).coerceIn(-25f, 45f)
        val targetShadows = if (p2 < 24) 22f else 0f
        val targetHighlights = if (p98 > 235) -20f else 0f

        return ProAdjustments(
            exposure = targetExposure,
            contrast = targetContrast,
            shadows = targetShadows,
            highlights = targetHighlights,
            vibrance = 16f,
            clarity = 12f
        )
    }

    /**
     * Reusable zero-allocation pixel buffer for interactive slider previewing (especially API < 33).
     */
    class FastPreviewBuffer {
        private var srcPixels: IntArray = IntArray(0)
        private var outPixels: IntArray = IntArray(0)
        private var outBitmap: Bitmap? = null
        private var cachedWidth: Int = 0
        private var cachedHeight: Int = 0
        private var lastSourceRef: Bitmap? = null

        fun renderPreview(source: Bitmap, adj: ProAdjustments): Bitmap {
            if (source.isRecycled || source.width <= 0 || source.height <= 0) return source
            if (adj.isIdentity()) return source

            val w = source.width
            val h = source.height
            val count = w * h
            if (srcPixels.size != count || lastSourceRef !== source || cachedWidth != w || cachedHeight != h) {
                if (srcPixels.size != count) srcPixels = IntArray(count)
                if (outPixels.size != count) outPixels = IntArray(count)
                source.getPixels(srcPixels, 0, w, 0, 0, w, h)
                lastSourceRef = source
                cachedWidth = w
                cachedHeight = h
            }

            var out = outBitmap
            if (out == null || out.isRecycled || out.width != w || out.height != h) {
                out?.takeIf { !it.isRecycled }?.recycle()
                out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                outBitmap = out
            }

            val hasSpatial = LumaLabApplication.isOpenCvReady &&
                (adj.noiseReduction > 0f || adj.blurAmount > 0f || adj.texture != 0f || adj.clarity != 0f || adj.sharpening > 0f)
            if (hasSpatial) {
                out.setPixels(srcPixels, 0, w, 0, 0, w, h)
                applyOpenCvSpatialOps(out, adj)
                out.getPixels(outPixels, 0, w, 0, 0, w, h)
                applyPixelPipelineInPlace(outPixels, w, h, adj)
                out.setPixels(outPixels, 0, w, 0, 0, w, h)
                if (adj.localMasks.any { it.enabled && it.hasAdjustments() }) {
                    applyLocalMasksInPlace(out, adj.localMasks, maxOf(w, h))
                }
                return out
            }

            System.arraycopy(srcPixels, 0, outPixels, 0, count)
            applyPixelPipelineInPlace(outPixels, w, h, adj)
            out.setPixels(outPixels, 0, w, 0, 0, w, h)
            if (adj.localMasks.any { it.enabled && it.hasAdjustments() }) {
                applyLocalMasksInPlace(out, adj.localMasks, maxOf(w, h))
            }
            return out
        }

        fun release() {
            outBitmap?.takeIf { !it.isRecycled }?.recycle()
            outBitmap = null
            lastSourceRef = null
            srcPixels = IntArray(0)
            outPixels = IntArray(0)
        }
    }

    fun applyAdjustments(
        source: Bitmap,
        adj: ProAdjustments,
        maxDim: Int = 2048
    ): Bitmap {
        if (adj.isIdentity()) return source
        val sw = BitmapUtils.ensureSoftwareArgb8888(source)
        val work = downscaleProxy(sw, maxDim)
        if (sw !== source && sw !== work && !sw.isRecycled) sw.recycle()
        val out = work.copy(Bitmap.Config.ARGB_8888, true)
        if (work !== source && !work.isRecycled) work.recycle()

        val w = out.width
        val h = out.height

        // 1. OpenCV Spatial Ops (Noise Reduction, Blur Bokeh, Texture, Clarity, Sharpening)
        if (LumaLabApplication.isOpenCvReady &&
            (adj.noiseReduction > 0f || adj.blurAmount > 0f || adj.texture != 0f || adj.clarity != 0f || adj.sharpening > 0f)
        ) {
            applyOpenCvSpatialOps(out, adj)
        }

        // 2. Per-pixel Tone Curve + Light + Color + HSL + Grading + Profiles + Dehaze (LUT-accelerated)
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)
        applyPixelPipelineInPlace(pixels, w, h, adj)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        if (adj.localMasks.any { it.enabled && it.hasAdjustments() }) {
            applyLocalMasksInPlace(out, adj.localMasks, maxDim)
        }
        return out
    }

    private fun applyLocalMasksInPlace(out: Bitmap, masks: List<LocalMaskAdjustment>, maxDim: Int) {
        val w = out.width; val h = out.height; val count = w * h
        val basePx = IntArray(count)
        val adjPx = IntArray(count)
        for (m in masks) {
            if (!m.enabled || !m.hasAdjustments()) continue
            val localAdj = ProAdjustments(
                exposure = m.exposure,
                contrast = m.contrast,
                highlights = m.highlights,
                shadows = m.shadows,
                temperature = m.temperature,
                tint = m.tint,
                saturation = m.saturation,
                clarity = m.clarity,
                dehaze = m.dehaze,
                sharpening = m.sharpening
            )
            val alpha = MaskRenderer.computeLightroomMaskAlpha(out, m)
            val edited = applyAdjustments(out, localAdj, maxDim)
            out.getPixels(basePx, 0, w, 0, 0, w, h)
            edited.getPixels(adjPx, 0, w, 0, 0, w, h)
            if (edited !== out && !edited.isRecycled) edited.recycle()
            for (i in 0 until count) {
                val f = alpha[i]
                if (f <= 0.002f) continue
                val bp = basePx[i]; val ep = adjPx[i]
                val a = (bp ushr 24) and 0xFF
                val r = (((bp shr 16) and 0xFF) * (1f - f) + ((ep shr 16) and 0xFF) * f).roundToInt().coerceIn(0, 255)
                val g = (((bp shr 8) and 0xFF) * (1f - f) + ((ep shr 8) and 0xFF) * f).roundToInt().coerceIn(0, 255)
                val b = ((bp and 0xFF) * (1f - f) + (ep and 0xFF) * f).roundToInt().coerceIn(0, 255)
                basePx[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            out.setPixels(basePx, 0, w, 0, 0, w, h)
        }
    }

    private fun applyPixelPipelineInPlace(pixels: IntArray, w: Int, h: Int, adj: ProAdjustments) {
        val lumaLut = buildCurveLut(adj.toneCurve.luma)
        val rLut = buildCurveLut(adj.toneCurve.red)
        val gLut = buildCurveLut(adj.toneCurve.green)
        val bLut = buildCurveLut(adj.toneCurve.blue)
        val hasCurve = !adj.toneCurve.isIdentity()

        val ev = adj.exposure / 50.0 + (if (adj.hdrMode) 0.15 else 0.0)
        val expMult = 2.0.pow(ev).toFloat()
        val contrastScale = (1f + adj.contrast / 100f).coerceIn(0.15f, 2.5f)
        val tempNorm = adj.temperature / 100f
        val tintNorm = adj.tint / 100f
        val satMult = if (adj.isBnW) 0f else (1f + adj.saturation / 100f).coerceIn(0f, 2.5f)
        val vibAmt = if (adj.isBnW) 0f else (adj.vibrance / 100f)
        val dehazeAmt = adj.dehaze / 100f
        val hasHsl = adj.hslMix.values.any { !it.isIdentity() }
        val hasGrading = !adj.colorGrading.isIdentity()
        val hueShift = adj.hue

        // Precompute Light Zone (Shadows/Highlights/Whites/Blacks/HDR) as a 256-entry LUT (eliminates pow() inside loop!)
        val hasLightZone = adj.highlights != 0f || adj.shadows != 0f || adj.whites != 0f || adj.blacks != 0f || adj.hdrMode
        val lightGainLut = if (hasLightZone) {
            val hdrShadows = if (adj.hdrMode) 18f else 0f
            val hdrHighs = if (adj.hdrMode) -18f else 0f
            FloatArray(256) { i ->
                val lum = i / 255f
                val shadowW = (1f - lum).pow(2.2f)
                val highW = lum.pow(2.2f)
                val whiteW = ((lum - 0.65f) / 0.35f).coerceIn(0f, 1f)
                val blackW = ((0.35f - lum) / 0.35f).coerceIn(0f, 1f)
                val delta = ((adj.shadows + hdrShadows) * 0.85f * shadowW) +
                    ((adj.highlights + hdrHighs) * 0.85f * highW) +
                    (adj.whites * 0.75f * whiteW) +
                    (adj.blacks * 0.75f * blackW)
                val lumFloor255 = maxOf(lum * 255f, 10.2f)
                ((lumFloor255 + delta) / lumFloor255).coerceIn(0f, 3.5f)
            }
        } else null

        // Precompute Temp/Tint luminance weight LUT (256 entries)
        val hasTempTint = tempNorm != 0f || tintNorm != 0f
        val tempRBase = tempNorm * 68f - tintNorm * 22f
        val tempGBase = tintNorm * 52f
        val tempBBase = -tempNorm * 68f - tintNorm * 22f
        val tempWeightLut = if (hasTempTint) {
            FloatArray(256) { i ->
                val lum = i / 255f
                0.25f + 0.75f * (1f - (lum - 0.5f) * (lum - 0.5f) * 2f).coerceIn(0.2f, 1f)
            }
        } else null

        // Fast 256-entry 1D LUT when only Exposure + Contrast + Dehaze + ToneCurve are active (and no Temp/LightZone/HSL/Grading/Vignette/Grain/Profile)
        val hasContrastDehaze = adj.contrast != 0f || dehazeAmt != 0f
        val cScaleEff = contrastScale * (1f + dehazeAmt * 0.42f)
        val dehazeOff = dehazeAmt * 20f

        // Precompute color grading RGB tints outside pixel loop
        val shTint = precomputeWheelTint(adj.colorGrading.shadows)
        val midTint = precomputeWheelTint(adj.colorGrading.midtones)
        val hiTint = precomputeWheelTint(adj.colorGrading.highlights)
        val glTint = precomputeWheelTint(adj.colorGrading.global)
        val gradeBalance = (adj.colorGrading.balance / 100f) * 0.35f

        // Precompute active HSL bands into flat arrays for zero-allocation hot loop
        val activeBands = adj.hslMix.entries.filter { !it.value.isIdentity() }
        val bandCenters = FloatArray(activeBands.size) { activeBands[it].key.centerHue }
        val bandHues = FloatArray(activeBands.size) { activeBands[it].value.hue * 0.45f }
        val bandSats = FloatArray(activeBands.size) { activeBands[it].value.saturation / 100f }
        val bandLums = FloatArray(activeBands.size) { activeBands[it].value.luminance / 100f * 0.55f }

        val totalVig = adj.vignette + (if (adj.enableLensCorrections) adj.lensVignette else 0f)
        val hasVignette = totalVig != 0f
        val vigStrength = totalVig / 100f
        val vigMid = (adj.vignetteMidpoint / 100f).coerceIn(0.15f, 0.9f)
        val vigFeather = (adj.vignetteFeather / 100f).coerceIn(0.1f, 1f)
        val vigRound = (adj.vignetteRoundness / 100f).coerceIn(0f, 1f)
        val halfW = w / 2f
        val halfH = h / 2f
        val maxDist = hypot(halfW, halfH).coerceAtLeast(1f)
        val hasProfile = adj.profileId != "none" && adj.profileAmount > 0f
        val profAmt = (adj.profileAmount / 100f).coerceIn(0f, 2f)
        val grainAmp = (adj.grain * 0.65f).roundToInt()
        val rng = if (grainAmp > 0) Random(1337) else null
        val hasColorHsv = adj.isBnW || satMult != 1f || vibAmt != 0f || hueShift != 0f || hasHsl

        // Ultra-fast pure 1D-LUT path (no spatial/HSV/temp/lightZone/vignette/grain/profile)
        if (!hasTempTint && !hasLightZone && !hasColorHsv && !hasGrading && !hasProfile && !hasVignette && rng == null) {
            val fastR = IntArray(256)
            val fastG = IntArray(256)
            val fastB = IntArray(256)
            for (i in 0..255) {
                var v = i.toFloat()
                if (adj.exposure != 0f || adj.hdrMode) v *= expMult
                if (hasContrastDehaze) v = (v - 128f) * cScaleEff + 128f - dehazeOff
                val vi = v.roundToInt().coerceIn(0, 255)
                fastR[i] = if (hasCurve) lumaLut[rLut[vi]] else vi
                fastG[i] = if (hasCurve) lumaLut[gLut[vi]] else vi
                fastB[i] = if (hasCurve) lumaLut[bLut[vi]] else vi
            }
            for (idx in pixels.indices) {
                val px = pixels[idx]
                val a = (px ushr 24) and 0xFF
                if (a == 0) continue
                val ri = fastR[(px shr 16) and 0xFF]
                val gi = fastG[(px shr 8) and 0xFF]
                val bi = fastB[px and 0xFF]
                pixels[idx] = (a shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
            return
        }

        for (y in 0 until h) {
            val rowOffset = y * w
            val dy = y - halfH
            for (x in 0 until w) {
                val idx = rowOffset + x
                val px = pixels[idx]
                val a = (px ushr 24) and 0xFF
                if (a == 0) continue

                var r = ((px shr 16) and 0xFF).toFloat()
                var g = ((px shr 8) and 0xFF).toFloat()
                var b = (px and 0xFF).toFloat()

                // Exposure (2^EV)
                if (adj.exposure != 0f || adj.hdrMode) {
                    r *= expMult
                    g *= expMult
                    b *= expMult
                }

                // Temp & Tint (LUT-weighted)
                if (tempWeightLut != null) {
                    val lumIdx = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt().coerceIn(0, 255)
                    val wgt = tempWeightLut[lumIdx]
                    r += tempRBase * wgt
                    g += tempGBase * wgt
                    b += tempBBase * wgt
                }

                // Contrast & Dehaze
                if (hasContrastDehaze) {
                    r = (r - 128f) * cScaleEff + 128f - dehazeOff
                    g = (g - 128f) * cScaleEff + 128f - dehazeOff
                    b = (b - 128f) * cScaleEff + 128f - dehazeOff
                }

                // Selective Highlights / Shadows / Whites / Blacks (256-entry LUT, zero pow)
                if (lightGainLut != null) {
                    val lumIdx = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt().coerceIn(0, 255)
                    val v = lightGainLut[lumIdx]
                    r *= v; g *= v; b *= v
                }

                // Tone Curve LUT
                if (hasCurve) {
                    val ri = r.roundToInt().coerceIn(0, 255)
                    val gi = g.roundToInt().coerceIn(0, 255)
                    val bi = b.roundToInt().coerceIn(0, 255)
                    r = lumaLut[rLut[ri]].toFloat()
                    g = lumaLut[gLut[gi]].toFloat()
                    b = lumaLut[bLut[bi]].toFloat()
                }

                var ri = r.roundToInt().coerceIn(0, 255)
                var gi = g.roundToInt().coerceIn(0, 255)
                var bi = b.roundToInt().coerceIn(0, 255)

                // B&W / Saturation / Vibrance / Hue / 8-Band HSL (inline zero-alloc HSV)
                if (adj.isBnW) {
                    val gray = (0.299f * ri + 0.587f * gi + 0.114f * bi).roundToInt().coerceIn(0, 255)
                    ri = gray; gi = gray; bi = gray
                } else if (satMult != 1f || vibAmt != 0f || hueShift != 0f || hasHsl) {
                    val rf = ri / 255f
                    val gf = gi / 255f
                    val bf = bi / 255f
                    val maxC = maxOf(rf, maxOf(gf, bf))
                    val minC = minOf(rf, minOf(gf, bf))
                    val delta = maxC - minC

                    var hv = 0f
                    if (delta > 0.0001f) {
                        hv = when (maxC) {
                            rf -> 60f * (((gf - bf) / delta) % 6f)
                            gf -> 60f * (((bf - rf) / delta) + 2f)
                            else -> 60f * (((rf - gf) / delta) + 4f)
                        }
                        if (hv < 0f) hv += 360f
                    }
                    var sv = if (maxC > 0.0001f) delta / maxC else 0f
                    var vv = maxC

                    if (hueShift != 0f) {
                        hv = ((hv + hueShift) % 360f + 360f) % 360f
                    }
                    if (vibAmt != 0f) {
                        sv = (sv * (1f + vibAmt * (1f - sv))).coerceIn(0f, 1f)
                    }
                    if (satMult != 1f) {
                        sv = (sv * satMult).coerceIn(0f, 1f)
                    }
                    if (hasHsl && sv > 0.01f) {
                        val hv0 = hv
                        var hueDelta = 0f
                        for (k in bandCenters.indices) {
                            var diff = abs(hv0 - bandCenters[k])
                            if (diff > 180f) diff = 360f - diff
                            val wgt = (1f - diff / 45f).coerceIn(0f, 1f)
                            if (wgt > 0f) {
                                hueDelta += bandHues[k] * wgt
                                sv = (sv * (1f + bandSats[k] * wgt)).coerceIn(0f, 1f)
                                vv = (vv * (1f + bandLums[k] * wgt)).coerceIn(0f, 1f)
                            }
                        }
                        if (hueDelta != 0f) {
                            hv = ((hv0 + hueDelta) % 360f + 360f) % 360f
                        }
                    }

                    val c = vv * sv
                    val hp = hv / 60f
                    val xCol = c * (1f - abs((hp % 2f) - 1f))
                    val m = vv - c
                    var r1 = 0f; var g1 = 0f; var b1 = 0f
                    when {
                        hp < 1f -> { r1 = c; g1 = xCol }
                        hp < 2f -> { r1 = xCol; g1 = c }
                        hp < 3f -> { g1 = c; b1 = xCol }
                        hp < 4f -> { g1 = xCol; b1 = c }
                        hp < 5f -> { r1 = xCol; b1 = c }
                        else -> { r1 = c; b1 = xCol }
                    }
                    ri = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
                    gi = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
                    bi = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
                }

                // Color Grading (Shadows / Midtones / Highlights / Global)
                if (hasGrading) {
                    val lum = ((0.299f * ri + 0.587f * gi + 0.114f * bi) / 255f + gradeBalance).coerceIn(0f, 1f)
                    val sw = (1f - lum * 2f).coerceIn(0f, 1f)
                    val hw = (lum * 2f - 1f).coerceIn(0f, 1f)
                    val mw = (1f - abs(lum - 0.5f) * 2f).coerceIn(0f, 1f)
                    val dr = shTint[0] * sw + midTint[0] * mw + hiTint[0] * hw + glTint[0]
                    val dg = shTint[1] * sw + midTint[1] * mw + hiTint[1] * hw + glTint[1]
                    val db = shTint[2] * sw + midTint[2] * mw + hiTint[2] * hw + glTint[2]
                    ri = (ri + dr).roundToInt().coerceIn(0, 255)
                    gi = (gi + dg).roundToInt().coerceIn(0, 255)
                    bi = (bi + db).roundToInt().coerceIn(0, 255)
                }

                // Creative Color Profiles
                if (hasProfile) {
                    val (pr, pg, pb) = applyProfileToPixel(adj.profileId, ri, gi, bi)
                    val blend = (profAmt * 0.65f).coerceIn(0f, 1f)
                    ri = (ri * (1f - blend) + pr * blend).roundToInt().coerceIn(0, 255)
                    gi = (gi * (1f - blend) + pg * blend).roundToInt().coerceIn(0, 255)
                    bi = (bi * (1f - blend) + pb * blend).roundToInt().coerceIn(0, 255)
                }

                // Vignette
                if (hasVignette) {
                    val nx = abs(x - halfW) / halfW.coerceAtLeast(1f)
                    val ny = abs(dy) / halfH.coerceAtLeast(1f)
                    val radialDist = hypot(x - halfW, dy) / maxDist
                    val rectDist = maxOf(nx, ny)
                    val dist = rectDist * (1f - vigRound) + radialDist * vigRound
                    val t = ((dist - vigMid) / vigFeather).coerceIn(0f, 1f)
                    val factor = 1f + vigStrength * t * t * 0.85f
                    ri = (ri * factor).roundToInt().coerceIn(0, 255)
                    gi = (gi * factor).roundToInt().coerceIn(0, 255)
                    bi = (bi * factor).roundToInt().coerceIn(0, 255)
                }

                // Grain
                if (rng != null) {
                    val n = rng.nextInt(-grainAmp, grainAmp + 1)
                    ri = (ri + n).coerceIn(0, 255)
                    gi = (gi + n).coerceIn(0, 255)
                    bi = (bi + n).coerceIn(0, 255)
                }

                pixels[idx] = (a shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
        }
    }

    private fun precomputeWheelTint(wheel: GradingWheel): FloatArray {
        if (wheel.isIdentity()) return floatArrayOf(0f, 0f, 0f)
        val tintRgb = Color.HSVToColor(floatArrayOf(wheel.hue, 1f, 1f))
        val s = (wheel.saturation / 100f) * 0.45f
        val lumShift = wheel.luminance * 0.45f
        return floatArrayOf(
            (((tintRgb shr 16) and 0xFF) - 128f) * s + lumShift,
            (((tintRgb shr 8) and 0xFF) - 128f) * s + lumShift,
            ((tintRgb and 0xFF) - 128f) * s + lumShift
        )
    }

    private fun applyOpenCvSpatialOps(bitmap: Bitmap, adj: ProAdjustments) {
        val src = Mat()
        val blurred = Mat()
        val original = Mat()
        val rgbaOut = Mat()
        try {
            Utils.bitmapToMat(bitmap, original)
            Imgproc.cvtColor(original, src, Imgproc.COLOR_RGBA2RGB)

            if (adj.noiseReduction > 0f) {
                val denoised = Mat()
                val sigma = (adj.noiseReduction / 100.0) * 45.0 + 5.0
                Imgproc.bilateralFilter(src, denoised, 5, sigma, sigma)
                val alpha = (adj.noiseReduction / 100.0) * 0.75
                Core.addWeighted(src, 1.0 - alpha, denoised, alpha, 0.0, src)
                denoised.release()
            }

            if (adj.texture != 0f) {
                Imgproc.GaussianBlur(src, blurred, Size(5.0, 5.0), 0.0)
                val amount = (adj.texture / 100.0) * 0.75
                Core.addWeighted(src, 1.0 + amount, blurred, -amount, 0.0, src)
            }

            if (adj.clarity != 0f) {
                Imgproc.GaussianBlur(src, blurred, Size(21.0, 21.0), 0.0)
                val amount = (adj.clarity / 100.0) * 0.85
                Core.addWeighted(src, 1.0 + amount, blurred, -amount, 0.0, src)
            }

            if (adj.sharpening > 0f) {
                val k = ((adj.sharpenRadius * 2f).roundToInt() * 2 + 1).coerceIn(3, 9)
                Imgproc.GaussianBlur(src, blurred, Size(k.toDouble(), k.toDouble()), 0.0)
                val amount = (adj.sharpening / 100.0) * (1.2 + adj.sharpenDetail / 100.0 * 0.6)
                Core.addWeighted(src, 1.0 + amount, blurred, -amount, 0.0, src)
            }

            if (adj.blurAmount > 0f) {
                val k = ((adj.blurAmount / 100f * 24f).roundToInt() * 2 + 3).coerceIn(3, 45)
                val bokeh = Mat()
                Imgproc.GaussianBlur(src, bokeh, Size(k.toDouble(), k.toDouble()), 0.0)
                val bw = src.cols()
                val bh = src.rows()
                val fx = adj.blurFocusX.coerceIn(0f, 1f) * bw
                val fy = adj.blurFocusY.coerceIn(0f, 1f) * bh
                val focusR = (adj.blurFocusRange / 100f * maxOf(bw, bh) * 0.7f).coerceAtLeast(16f)
                val sharpBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                val blurBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                val sharpRgba = Mat()
                val blurRgba = Mat()
                val origCh = ArrayList<Mat>(4)
                Core.split(original, origCh)
                val sCh = ArrayList<Mat>(3); Core.split(src, sCh)
                Core.merge(listOf(sCh[0], sCh[1], sCh[2], origCh[3]), sharpRgba)
                Utils.matToBitmap(sharpRgba, sharpBmp)
                val bCh = ArrayList<Mat>(3); Core.split(bokeh, bCh)
                Core.merge(listOf(bCh[0], bCh[1], bCh[2], origCh[3]), blurRgba)
                Utils.matToBitmap(blurRgba, blurBmp)

                val compCanvas = Canvas(blurBmp)
                val maskShader = RadialGradient(
                    fx, fy, focusR,
                    intArrayOf(Color.WHITE, Color.WHITE, Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                val sharpWithMask = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                val mCanvas = Canvas(sharpWithMask)
                mCanvas.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), Paint().apply { shader = maskShader })
                mCanvas.drawBitmap(sharpBmp, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) })
                compCanvas.drawBitmap(sharpWithMask, 0f, 0f, null)

                Utils.bitmapToMat(blurBmp, original)
                Imgproc.cvtColor(original, src, Imgproc.COLOR_RGBA2RGB)

                bokeh.release(); sharpRgba.release(); blurRgba.release()
                origCh.forEach { it.release() }; sCh.forEach { it.release() }; bCh.forEach { it.release() }
                sharpBmp.recycle(); blurBmp.recycle(); sharpWithMask.recycle()
            }

            val srcChannels = ArrayList<Mat>(3)
            val origChannels = ArrayList<Mat>(4)
            Core.split(src, srcChannels)
            Core.split(original, origChannels)
            Core.merge(listOf(srcChannels[0], srcChannels[1], srcChannels[2], origChannels[3]), rgbaOut)
            Utils.matToBitmap(rgbaOut, bitmap)

            srcChannels.forEach { it.release() }
            origChannels.forEach { it.release() }
        } catch (_: Throwable) {
            // Safe fallback
        } finally {
            src.release()
            blurred.release()
            original.release()
            rgbaOut.release()
        }
    }

    /**
     * Fritsch-Carlson monotonic cubic Hermite interpolation strictly clamped in [0f, 1f].
     * Guarantees zero overshoot outside the 4x4 Tone Curve grid box.
     */
    fun buildFritschCarlsonEvaluator(points: List<CurvePoint>): (Float) -> Float {
        val sorted = points.sortedBy { it.x }.map { CurvePoint(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }
        val n = sorted.size
        if (n < 2) return { x -> x.coerceIn(0f, 1f) }
        val xs = FloatArray(n) { sorted[it].x }
        val ys = FloatArray(n) { sorted[it].y }
        val deltas = FloatArray(n - 1)
        val h = FloatArray(n - 1)
        for (i in 0 until n - 1) {
            h[i] = (xs[i + 1] - xs[i]).coerceAtLeast(1e-4f)
            deltas[i] = (ys[i + 1] - ys[i]) / h[i]
        }
        val m = FloatArray(n)
        m[0] = deltas[0]
        m[n - 1] = deltas[n - 2]
        for (i in 1 until n - 1) {
            if (deltas[i - 1] * deltas[i] <= 0f) {
                m[i] = 0f
            } else {
                m[i] = (deltas[i - 1] + deltas[i]) * 0.5f
            }
        }
        for (i in 0 until n - 1) {
            val d = deltas[i]
            if (abs(d) < 1e-5f) {
                m[i] = 0f
                m[i + 1] = 0f
            } else {
                val a = m[i] / d
                val b = m[i + 1] / d
                val sq = a * a + b * b
                if (sq > 9f) {
                    val tau = 3f / sqrt(sq)
                    m[i] = tau * a * d
                    m[i + 1] = tau * b * d
                }
            }
        }
        return { xRaw ->
            val x = xRaw.coerceIn(0f, 1f)
            when {
                x <= xs[0] -> ys[0].coerceIn(0f, 1f)
                x >= xs[n - 1] -> ys[n - 1].coerceIn(0f, 1f)
                else -> {
                    var seg = 0
                    for (i in 0 until n - 1) {
                        if (x >= xs[i] && x <= xs[i + 1]) {
                            seg = i
                            break
                        }
                    }
                    val hi = h[seg]
                    val t = ((x - xs[seg]) / hi).coerceIn(0f, 1f)
                    val t2 = t * t
                    val t3 = t2 * t
                    val h00 = 2f * t3 - 3f * t2 + 1f
                    val h10 = t3 - 2f * t2 + t
                    val h01 = -2f * t3 + 3f * t2
                    val h11 = t3 - t2
                    (h00 * ys[seg] + h10 * hi * m[seg] + h01 * ys[seg + 1] + h11 * hi * m[seg + 1]).coerceIn(0f, 1f)
                }
            }
        }
    }

    fun buildCurveLutPublic(points: List<CurvePoint>): IntArray = buildCurveLut(points)

    private fun buildCurveLut(points: List<CurvePoint>): IntArray {
        val eval = buildFritschCarlsonEvaluator(points)
        return IntArray(256) { i ->
            (eval(i / 255f) * 255f).roundToInt().coerceIn(0, 255)
        }
    }

    private fun applyProfileToPixel(profileId: String, r: Int, g: Int, b: Int): Triple<Float, Float, Float> {
        val rf = r.toFloat(); val gf = g.toFloat(); val bf = b.toFloat()
        val lum = 0.299f * rf + 0.587f * gf + 0.114f * bf
        return when (profileId) {
            "vivid" -> Triple((rf * 1.12f - lum * 0.08f), (gf * 1.08f - lum * 0.04f), (bf * 1.14f - lum * 0.08f))
            "matte" -> Triple(rf * 0.88f + 22f, gf * 0.88f + 20f, bf * 0.86f + 24f)
            "cinema" -> Triple(rf * 0.94f + (lum / 255f) * 14f, gf * 0.98f + 4f, bf * 1.06f + (1f - lum / 255f) * 18f)
            "warm_film" -> Triple(rf * 1.08f + 8f, gf * 1.01f + 2f, bf * 0.86f)
            "cool_noir" -> Triple(lum * 0.92f, lum * 0.98f, lum * 1.10f + 8f)
            "bw_punch" -> {
                val c = ((lum - 128f) * 1.35f + 128f).coerceIn(0f, 255f)
                Triple(c, c, c)
            }
            "emerald" -> Triple(rf * 0.85f, gf * 1.08f + 6f, bf * 0.95f + 4f)
            else -> Triple(rf, gf, bf)
        }
    }

    fun computeRgbHistogram(bitmap: Bitmap?, bins: Int = 64): Array<IntArray> {
        val hist = Array(4) { IntArray(bins) }
        if (bitmap == null || bitmap.isRecycled) return hist
        val sample = downscaleProxy(bitmap, 160)
        val pixels = IntArray(sample.width * sample.height)
        sample.getPixels(pixels, 0, sample.width, 0, 0, sample.width, sample.height)
        if (sample !== bitmap && !sample.isRecycled) sample.recycle()
        val div = 256f / bins
        for (px in pixels) {
            if ((px ushr 24) == 0) continue
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            val l = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt().coerceIn(0, 255)
            hist[0][(l / div).toInt().coerceIn(0, bins - 1)]++
            hist[1][(r / div).toInt().coerceIn(0, bins - 1)]++
            hist[2][(g / div).toInt().coerceIn(0, bins - 1)]++
            hist[3][(b / div).toInt().coerceIn(0, bins - 1)]++
        }
        return hist
    }

    private fun downscaleProxy(bitmap: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (maxSide <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val w = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }
}
