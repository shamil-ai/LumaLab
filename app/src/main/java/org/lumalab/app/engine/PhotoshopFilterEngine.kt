package org.lumalab.app.engine

import android.graphics.*
import android.os.Build
import android.util.LruCache
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.lumalab.app.LumaLabApplication
import org.lumalab.app.model.GlobalEffects
import org.lumalab.app.model.LiquifyWarpOp
import org.lumalab.app.model.PhotoshopFilterConfig
import org.lumalab.app.model.PhotoshopFilterType
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.*
import kotlin.random.Random

object PhotoshopFilterEngine {

    private val engineScope = CoroutineScope(SupervisorJob() + DeviceTierManager.effectWorkerDispatcher)
    private val previewCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>(DeviceTierManager.effectCacheCapKb) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int =
                (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    private val instantPreviewCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>((DeviceTierManager.effectCacheCapKb / 6).coerceIn(2048, 8192)) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int =
                (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    private val lastReady = ConcurrentHashMap<String, Bitmap>()
    private val pendingKeys = ConcurrentHashMap<String, String>()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val hdJobs = ConcurrentHashMap<String, Job>()

    fun onTrimMemory(level: Int) {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        hdJobs.values.forEach { it.cancel() }
        hdJobs.clear()
        pendingKeys.clear()
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            previewCache.evictAll()
            instantPreviewCache.evictAll()
            lastReady.clear()
        } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            instantPreviewCache.evictAll()
            previewCache.trimToSize(previewCache.maxSize() / 3)
            if (DeviceTierManager.isLowRamTier) lastReady.clear()
        } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            previewCache.trimToSize(previewCache.maxSize() / 2)
        }
    }

    private val _filterRevision = MutableStateFlow(0)
    val filterRevision: StateFlow<Int> = _filterRevision.asStateFlow()

    fun invalidateTarget(targetKey: String) {
        activeJobs.remove(targetKey)?.cancel()
        hdJobs.remove(targetKey)?.cancel()
        pendingKeys.remove(targetKey)
        lastReady.remove(targetKey)
    }

    fun invalidateLayer(layerId: String) {
        if (layerId.isBlank()) return
        invalidateTarget("txt_$layerId")
        invalidateTarget("shp_$layerId")
        invalidateTarget("img_$layerId")
        invalidateTarget("drw_$layerId")
        invalidateTarget("bez_$layerId")
        invalidateTarget("arr_$layerId")
        invalidateTarget("vec_$layerId")
        MetalGlass3DEngine.invalidateLayer(layerId)
        _filterRevision.value = _filterRevision.value + 1
    }

    private class LiveGlassScratch {
        var capacity: Int = 0
        var bgPx: IntArray = IntArray(0)
        var shapePx: IntArray = IntArray(0)
        var outPx: IntArray = IntArray(0)
        fun ensureCapacity(size: Int) {
            if (size > capacity) {
                capacity = size
                bgPx = IntArray(size)
                shapePx = IntArray(size)
                outPx = IntArray(size)
            }
        }
    }

    private val liveGlassScratch = ThreadLocal.withInitial(::LiveGlassScratch)

    private fun isAspectAndScaleCompatible(cached: Bitmap?, src: Bitmap): Boolean {
        if (cached == null || cached.isRecycled || cached.width <= 0 || cached.height <= 0) return false
        if (src.width <= 0 || src.height <= 0) return false
        val cachedAspect = cached.width.toFloat() / cached.height.coerceAtLeast(1)
        val srcAspect = src.width.toFloat() / src.height.coerceAtLeast(1)
        return kotlin.math.abs(cachedAspect - srcAspect) < 0.06f
    }

    fun getOrRequestPreview(
        targetKey: String,
        sourceKey: String,
        sourceBitmap: Bitmap,
        config: PhotoshopFilterConfig,
        maxCapPx: Int = DeviceTierManager.maxEffectEdgePx
    ): Bitmap {
        if (!config.isActive() || sourceBitmap.isRecycled || sourceBitmap.width <= 0 || sourceBitmap.height <= 0) {
            return sourceBitmap
        }
        val coreKey = config.copy(brushMaskEnabled = false, brushMaskPath = null, brushMaskVersion = 0).hashCode()
        val fullKey = "$targetKey|$sourceKey|$coreKey"
        previewCache.get(fullKey)?.takeIf { !it.isRecycled }?.let {
            lastReady[targetKey] = it
            return it
        }
        val fastHit = instantPreviewCache.get(fullKey)?.takeIf { !it.isRecycled }
        if (fastHit != null) {
            lastReady[targetKey] = fastHit
        }
        if (pendingKeys[targetKey] != fullKey) {
            pendingKeys[targetKey] = fullKey
            activeJobs.remove(targetKey)?.cancel()
            hdJobs.remove(targetKey)?.cancel()
            val previewCap = maxCapPx.coerceIn(256, DeviceTierManager.maxEffectEdgePx)
            val hdCap = if (DeviceTierManager.tier == DevicePerformanceTier.HIGH) {
                minOf(previewCap, 1600)
            } else {
                minOf(previewCap, 1280)
            }
            val fastCap = minOf(640, hdCap)
            val swSrc = BitmapUtils.ensureSoftwareArgb8888(sourceBitmap)
            val scaledHd = downscale(swSrc, hdCap)
            val safeCopy = if (scaledHd === sourceBitmap) scaledHd.copy(Bitmap.Config.ARGB_8888, false) else scaledHd
            if (swSrc !== sourceBitmap && swSrc !== scaledHd && swSrc !== safeCopy && !swSrc.isRecycled) {
                swSrc.recycle()
            }
            activeJobs[targetKey] = engineScope.launch(Dispatchers.Default) {
                try {
                    // Stage 1: Instant interactive preview (< 35ms at max 640px, zero Main-Thread block)
                    val fastExisting = instantPreviewCache.get(fullKey)?.takeIf { !it.isRecycled }
                    if (fastExisting == null) {
                        ensureActive()
                        if (pendingKeys[targetKey] != fullKey) return@launch
                        val fastOut = applyFilter(safeCopy, config, maxDim = fastCap)
                        ensureActive()
                        if (pendingKeys[targetKey] == fullKey && !fastOut.isRecycled) {
                            instantPreviewCache.put(fullKey, fastOut)
                            if (hdCap <= 640) {
                                previewCache.put(fullKey, fastOut)
                            }
                            lastReady[targetKey] = fastOut
                            _filterRevision.value = _filterRevision.value + 1
                        } else if (fastOut !== safeCopy && !fastOut.isRecycled) {
                            fastOut.recycle()
                        }
                    }

                    // Stage 2: Debounced HD upgrade (200ms after user stops tapping/sliding)
                    if (hdCap > 640 && isActive && pendingKeys[targetKey] == fullKey) {
                        delay(200)
                        ensureActive()
                        if (pendingKeys[targetKey] != fullKey) return@launch
                        val hdOut = applyFilter(safeCopy, config, maxDim = hdCap)
                        ensureActive()
                        if (pendingKeys[targetKey] == fullKey && !hdOut.isRecycled) {
                            previewCache.put(fullKey, hdOut)
                            lastReady[targetKey] = hdOut
                            _filterRevision.value = _filterRevision.value + 1
                        } else if (hdOut !== safeCopy && !hdOut.isRecycled) {
                            hdOut.recycle()
                        }
                    }
                } finally {
                    if (safeCopy !== sourceBitmap && !safeCopy.isRecycled) safeCopy.recycle()
                    pendingKeys.remove(targetKey, fullKey)
                }
            }
        }
        return fastHit
            ?: lastReady[targetKey]?.takeIf { !it.isRecycled && isAspectAndScaleCompatible(it, sourceBitmap) }
            ?: sourceBitmap
    }

    fun getOrRequestGlassPreview(
        targetKey: String,
        sourceKey: String,
        shapeMaskBmp: Bitmap,
        backdropBmp: Bitmap?,
        config: PhotoshopFilterConfig
    ): Bitmap {
        if (!config.isActive() || shapeMaskBmp.isRecycled || shapeMaskBmp.width <= 0 || shapeMaskBmp.height <= 0) {
            return shapeMaskBmp
        }
        val coreKey = config.copy(brushMaskEnabled = false, brushMaskPath = null, brushMaskVersion = 0).hashCode()
        val fullKey = "glass|$targetKey|$sourceKey|$coreKey"
        previewCache.get(fullKey)?.takeIf { !it.isRecycled }?.let {
            lastReady[targetKey] = it
            return it
        }
        val fastHit = instantPreviewCache.get(fullKey)?.takeIf { !it.isRecycled }
        if (fastHit != null) {
            lastReady[targetKey] = fastHit
        }
        if (pendingKeys[targetKey] != fullKey) {
            pendingKeys[targetKey] = fullKey
            activeJobs.remove(targetKey)?.cancel()
            hdJobs.remove(targetKey)?.cancel()
            val swShapeRaw = BitmapUtils.ensureSoftwareArgb8888(shapeMaskBmp)
            val scaledShape = downscale(swShapeRaw, 960)
            val swShape = if (scaledShape === shapeMaskBmp) scaledShape.copy(Bitmap.Config.ARGB_8888, false) else scaledShape
            if (swShapeRaw !== shapeMaskBmp && swShapeRaw !== scaledShape && swShapeRaw !== swShape && !swShapeRaw.isRecycled) {
                swShapeRaw.recycle()
            }
            val swBackdrop = backdropBmp?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }?.let {
                val b = BitmapUtils.ensureSoftwareArgb8888(it)
                val res = if (b.width != swShape.width || b.height != swShape.height) {
                    Bitmap.createScaledBitmap(b, swShape.width, swShape.height, true)
                } else if (b === it) b.copy(Bitmap.Config.ARGB_8888, false) else b
                if (b !== it && b !== res && !b.isRecycled) b.recycle()
                res
            }
            activeJobs[targetKey] = engineScope.launch(Dispatchers.Default) {
                try {
                    if (instantPreviewCache.get(fullKey) == null) {
                        ensureActive()
                        if (pendingKeys[targetKey] != fullKey) return@launch
                        val fastOut = applyFilter(swShape, config, maxDim = 480, backdropSnapshot = swBackdrop)
                        ensureActive()
                        if (pendingKeys[targetKey] == fullKey && !fastOut.isRecycled) {
                            instantPreviewCache.put(fullKey, fastOut)
                            lastReady[targetKey] = fastOut
                            _filterRevision.value = _filterRevision.value + 1
                        }
                    }
                    delay(200)
                    ensureActive()
                    if (pendingKeys[targetKey] != fullKey) return@launch
                    val out = applyFilter(swShape, config, maxDim = 960, backdropSnapshot = swBackdrop)
                    ensureActive()
                    if (pendingKeys[targetKey] == fullKey && !out.isRecycled) {
                        previewCache.put(fullKey, out)
                        lastReady[targetKey] = out
                        _filterRevision.value = _filterRevision.value + 1
                    }
                } finally {
                    if (swShape !== shapeMaskBmp && !swShape.isRecycled) swShape.recycle()
                    if (swBackdrop != null && swBackdrop !== backdropBmp && !swBackdrop.isRecycled) swBackdrop.recycle()
                    pendingKeys.remove(targetKey, fullKey)
                }
            }
        }
        return fastHit
            ?: lastReady[targetKey]?.takeIf { !it.isRecycled && isAspectAndScaleCompatible(it, shapeMaskBmp) }
            ?: shapeMaskBmp
    }

    fun getOrRequestGlobalPostFx(
        cacheKey: String,
        renderBaseBitmap: () -> Bitmap,
        effects: GlobalEffects
    ): Bitmap? {
        val targetKey = "__global_fx__|$cacheKey"
        val coreKey = effects.copy(filterBrushEnabled = false, filterBrushMaskPath = null, filterBrushMaskVersion = 0).hashCode()
        val fullKey = "gpx|$cacheKey|$coreKey"
        previewCache.get(fullKey)?.takeIf { !it.isRecycled }?.let {
            lastReady[targetKey] = it
            return it
        }
        if (pendingKeys[targetKey] != fullKey) {
            pendingKeys[targetKey] = fullKey
            activeJobs[targetKey]?.cancel()
            activeJobs[targetKey] = engineScope.launch {
                var base: Bitmap? = null
                try {
                    delay(28)
                    if (!isActive || pendingKeys[targetKey] != fullKey) return@launch
                    base = withContext(Dispatchers.Default) { renderBaseBitmap() }
                    val captured = base
                    if (captured == null || captured.isRecycled || captured.width <= 0 || captured.height <= 0) return@launch
                    val out = withContext(Dispatchers.Default) {
                        applyGlobalPostEffects(captured, effects, maxDim = 1080)
                    }
                    if (out !== captured && !captured.isRecycled) captured.recycle()
                    base = null
                    if (isActive && pendingKeys[targetKey] == fullKey && !out.isRecycled) {
                        previewCache.put(fullKey, out)
                        lastReady[targetKey] = out
                        _filterRevision.value = _filterRevision.value + 1
                    }
                } catch (_: Throwable) {
                } finally {
                    base?.let { if (!it.isRecycled) it.recycle() }
                    pendingKeys.remove(targetKey, fullKey)
                }
            }
        }
        return lastReady[targetKey]?.takeIf { !it.isRecycled }
    }

    fun applyFilter(
        source: Bitmap,
        config: PhotoshopFilterConfig,
        maxDim: Int = 2048,
        backdropSnapshot: Bitmap? = null
    ): Bitmap {
        if (!config.isActive() || source.isRecycled || source.width <= 0 || source.height <= 0) return source
        var curMax = maxDim.coerceAtLeast(64)
        for (attempt in 0..1) {
            try {
                return applyFilterInternal(source, config, curMax, backdropSnapshot)
            } catch (_: OutOfMemoryError) {
                onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
                System.gc()
                curMax = (curMax * 0.65f).roundToInt().coerceAtLeast(256)
            }
        }
        return source
    }

    private fun applyFilterInternal(
        source: Bitmap,
        config: PhotoshopFilterConfig,
        maxDim: Int,
        backdropSnapshot: Bitmap?
    ): Bitmap {
        val swSrc = BitmapUtils.ensureSoftwareArgb8888(source)
        val safeSrc = downscale(swSrc, maxDim)
        var working = safeSrc.copy(Bitmap.Config.ARGB_8888, true)
        if (swSrc !== source && swSrc !== safeSrc && !swSrc.isRecycled) swSrc.recycle()
        if (safeSrc !== source && !safeSrc.isRecycled) safeSrc.recycle()

        if (config.liquifyOps.isNotEmpty()) {
            val warped = applyLiquifyOps(working, config.liquifyOps)
            if (warped !== working && !working.isRecycled) working.recycle()
            working = warped
        }

        if (config.material3d.enabled && config.resolvedStack().none { it.filterType == PhotoshopFilterType.MATERIAL_3D }) {
            val matOut = MetalGlass3DEngine.applyMaterial3D(working, backdropSnapshot, config.material3d, config.tintColor, config.tintOpacity)
            if (matOut !== working && !working.isRecycled) working.recycle()
            working = matOut
        }

        for (entry in config.resolvedStack()) {
            val type = entry.filterType
            if (type.category == org.lumalab.app.model.FilterCategory.LIQUIFY) continue
            val entryCfg = config.copy(
                filterType = type,
                param1 = entry.param1,
                param2 = entry.param2,
                param3 = entry.param3,
                param4 = entry.param4,
                angleDeg = entry.angleDeg,
                scaleVal = entry.scaleVal,
                tintColor = entry.tintColor,
                tintOpacity = entry.tintOpacity,
                radialZoom = entry.radialZoom,
                focusWindowMode = entry.focusWindowMode,
                focusWindowX = entry.focusWindowX,
                focusWindowY = entry.focusWindowY,
                focusWindowW = entry.focusWindowW,
                focusWindowH = entry.focusWindowH,
                focusWindowFeather = entry.focusWindowFeather
            )
            var filtered = applySingleFilter(working, type, entryCfg, backdropSnapshot)
            if ((type.category == org.lumalab.app.model.FilterCategory.BLUR ||
                    type.category == org.lumalab.app.model.FilterCategory.BLUR_GALLERY) &&
                entryCfg.focusWindowMode != 0
            ) {
                val windowed = applyBlurFocusWindow(working, filtered, entryCfg)
                if (filtered !== working && !filtered.isRecycled) filtered.recycle()
                filtered = windowed
            }
            if (filtered !== working && !working.isRecycled) working.recycle()
            working = filtered
        }

        return working
    }

    fun applyGlobalPostEffects(source: Bitmap, effects: GlobalEffects, maxDim: Int = 2048): Bitmap {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return source
        val sw = BitmapUtils.ensureSoftwareArgb8888(source)
        val scaled = downscale(sw, maxDim.coerceAtLeast(32))
        var cur = if (scaled === source) scaled.copy(Bitmap.Config.ARGB_8888, true) else scaled
        if (sw !== source && sw !== scaled && sw !== cur && !sw.isRecycled) sw.recycle()
        if (effects.blurEnabled) {
            val cfg = PhotoshopFilterConfig(
                filterType = effects.blurType,
                param1 = effects.blurRadius,
                param2 = if (effects.blurType == PhotoshopFilterType.RADIAL_BLUR) effects.blurCenterX else effects.blurSecondary,
                param3 = effects.blurCenterY,
                angleDeg = effects.blurAngle,
                radialZoom = effects.blurType == PhotoshopFilterType.RADIAL_BLUR && effects.blurRadialZoom
            )
            val b = applySingleFilter(cur, effects.blurType, cfg, null)
            if (b !== cur && !cur.isRecycled) cur.recycle()
            cur = b
        }
        if (effects.glassEnabled) {
            val cfg = PhotoshopFilterConfig(
                filterType = effects.glassType,
                param1 = effects.glassRefraction,
                param2 = effects.glassFrost,
                param3 = effects.glassGloss,
                param4 = effects.glassDispersion,
                tintColor = effects.glassTintColor,
                tintOpacity = effects.glassTintOpacity,
                scaleVal = effects.glassScale,
                angleDeg = effects.glassAngle
            )
            val g = applyGlassLiquidEffect(cur, cur, effects.glassType, cfg)
            if (g !== cur && !cur.isRecycled) cur.recycle()
            cur = g
        }
        if (effects.chromaticEnabled && effects.chromaticShift > 0.5f) {
            val ch = applyChromaticShift(cur, effects.chromaticShift, effects.chromaticAngle)
            if (ch !== cur && !cur.isRecycled) cur.recycle()
            cur = ch
        }
        if (effects.glowEnabled && effects.glowIntensity > 0.5f) {
            val gl = applyGlowFx(cur, effects.glowRadius, effects.glowIntensity)
            if (gl !== cur && !cur.isRecycled) cur.recycle()
            cur = gl
        }
        return cur
    }

    private fun applySingleFilter(
        bmp: Bitmap,
        type: PhotoshopFilterType,
        cfg: PhotoshopFilterConfig,
        backdropSnapshot: Bitmap?
    ): Bitmap {
        val w = bmp.width
        val h = bmp.height
        val f1 = (cfg.param1 / 100f).coerceIn(0f, 1f)
        val f2 = (cfg.param2 / 100f).coerceIn(0f, 1f)
        val radialZoom = cfg.radialZoom

        return when (type) {
            // === 3D METAL & GLASS (14) ===
            PhotoshopFilterType.GOLD_24K_LUXURY,
            PhotoshopFilterType.GOLD_LIQUID_MOLTEN,
            PhotoshopFilterType.GOLD_BEVELED_CINEMA,
            PhotoshopFilterType.GOLD_ROSE,
            PhotoshopFilterType.GOLD_ANTIQUE_BRASS,
            PhotoshopFilterType.CHROME_MIRROR,
            PhotoshopFilterType.SILVER_BRUSHED_STEEL,
            PhotoshopFilterType.SILVER_LIQUID_MERCURY,
            PhotoshopFilterType.SILVER_DARK_TITANIUM,
            PhotoshopFilterType.SILVER_ENGRAVED_STONE,
            PhotoshopFilterType.GLASS_3D_CRYSTAL,
            PhotoshopFilterType.GLASS_3D_HOLO_PRISM,
            PhotoshopFilterType.GLASS_3D_FROSTED_ICE,
            PhotoshopFilterType.GLASS_3D_TINTED_GLOSS,
            PhotoshopFilterType.MATERIAL_3D -> MetalGlass3DEngine.apply(bmp, backdropSnapshot, type, cfg)

            // === GLASS & LIQUID (9) ===
            PhotoshopFilterType.LIQUID_GLASS,
            PhotoshopFilterType.BEVELED_GLASS_CARD,
            PhotoshopFilterType.FROSTED_GLASS,
            PhotoshopFilterType.CLEAR_CRYSTAL_GLASS,
            PhotoshopFilterType.RIBBED_FLUTED_GLASS,
            PhotoshopFilterType.WATER_RIPPLE_GLASS,
            PhotoshopFilterType.LIQUID_MELT_GLASS,
            PhotoshopFilterType.RAINDROP_GLASS,
            PhotoshopFilterType.MOSAIC_FACET_GLASS -> applyGlassLiquidEffect(bmp, backdropSnapshot, type, cfg)

            // === 0. ART / 2D-3D (10) ===
            PhotoshopFilterType.CARTOON -> applyCartoon2D(bmp, f1, f2)
            PhotoshopFilterType.ANIME -> applyAnimeCel(bmp, f1, f2)
            PhotoshopFilterType.FLAT_2D -> applyFlat2D(bmp, f1, f2)
            PhotoshopFilterType.STYLE_3D -> applyStyle3DRelief(bmp, f1, f2)
            PhotoshopFilterType.COMIC -> applyComicPop(bmp, f1, f2)
            PhotoshopFilterType.PENCIL_SKETCH -> blendBitmaps(bmp, applyPencilSketch(bmp, f1), f2)
            PhotoshopFilterType.WATERCOLOR -> blendBitmaps(bmp, applyWatercolor(bmp, f1), f2)
            PhotoshopFilterType.NEON_GLOW -> applyNeonGlow(bmp, f1, f2)
            PhotoshopFilterType.PIXEL_ART -> applyPixelArt(bmp, f1, f2)
            PhotoshopFilterType.DUOTONE -> applyDuotone(bmp, f1, f2)

            // === 1. BLUR (11 with precision radius/distance/angle/center/intensity) ===
            PhotoshopFilterType.AVERAGE -> {
                val k = (f1 * 32f).roundToInt().coerceIn(2, 35) * 2 + 1
                blendBitmaps(bmp, cvBlur(bmp, k, k), f2)
            }
            PhotoshopFilterType.BLUR -> {
                val k = (f1 * 24f).roundToInt().coerceIn(1, 25) * 2 + 1
                blendBitmaps(bmp, cvGaussian(bmp, k, maxOf(1.0, k * 0.28)), f2)
            }
            PhotoshopFilterType.BLUR_MORE -> {
                val k = (f1 * 38f).roundToInt().coerceIn(3, 45) * 2 + 1
                blendBitmaps(bmp, cvGaussian(bmp, k, maxOf(2.0, k * 0.3)), f2)
            }
            PhotoshopFilterType.BOX_BLUR -> {
                val k = (f1 * 36f).roundToInt().coerceIn(1, 45) * 2 + 1
                blendBitmaps(bmp, cvBlur(bmp, k, k), f2)
            }
            PhotoshopFilterType.GAUSSIAN_BLUR -> {
                val rPx = cfg.param1.coerceIn(0f, 100f)
                val k = (rPx * 0.85f).roundToInt().coerceIn(1, 50) * 2 + 1
                val sig = maxOf(0.8, rPx * 0.38)
                blendBitmaps(bmp, cvGaussian(bmp, k, sig), f2)
            }
            PhotoshopFilterType.LENS_BLUR -> applyLensBlur(bmp, f1, f2)
            PhotoshopFilterType.MOTION_BLUR -> applyMotionBlur(bmp, f1, (cfg.angleDeg / 360f).coerceIn(0f, 1f))
            PhotoshopFilterType.RADIAL_BLUR -> applyRadialBlur(bmp, f1, f2, radialZoom, (cfg.param3 / 100f).coerceIn(0f, 1f))
            PhotoshopFilterType.SHAPE_BLUR -> blendBitmaps(bmp, applyShapeBlur(bmp, f1), f2)
            PhotoshopFilterType.SMART_BLUR -> applySmartBlur(bmp, f1, f2)
            PhotoshopFilterType.SURFACE_BLUR -> applySurfaceBlur(bmp, f1, f2)
            PhotoshopFilterType.PEBBLED_GLASS -> applyPebbledGlassBlur(bmp, f1, f2)

            // === 2. BLUR GALLERY (3) ===
            PhotoshopFilterType.FIELD_BLUR -> {
                val k = (f1 * 34f).roundToInt().coerceIn(2, 42) * 2 + 1
                blendBitmaps(bmp, cvGaussian(bmp, k, maxOf(1.5, k * 0.28)), f2)
            }
            PhotoshopFilterType.IRIS_BLUR -> applyIrisBlur(bmp, f1, f2)
            PhotoshopFilterType.TILT_SHIFT -> applyTiltShift(bmp, f1, f2)

            // === COLOR, TONE & OPTICS (12) ===
            PhotoshopFilterType.HUE_FX -> applyColorToneFx(bmp, hueDeg = (f1 - 0.5f) * 360f, mixFrac = f2)
            PhotoshopFilterType.SATURATION_FX -> applyColorToneFx(bmp, sat = (f1 - 0.5f) * 200f, vibrance = (f2 - 0.5f) * 200f)
            PhotoshopFilterType.BRIGHTNESS_FX -> applyColorToneFx(bmp, exposure = (f1 - 0.5f) * 160f, contrast = (f2 - 0.5f) * 200f)
            PhotoshopFilterType.CONTRAST_FX -> applyColorToneFx(bmp, contrast = (f1 - 0.5f) * 200f, exposure = (f2 - 0.5f) * 40f)
            PhotoshopFilterType.EXPOSURE_FX -> applyColorToneFx(bmp, exposure = (f1 - 0.5f) * 200f, highlights = (f2 - 0.5f) * 100f)
            PhotoshopFilterType.HIGHLIGHTS_FX -> applyColorToneFx(bmp, highlights = (f1 - 0.5f) * 200f, shadows = (f2 - 0.5f) * 200f)
            PhotoshopFilterType.SHADOWS_FX -> applyColorToneFx(bmp, shadows = (f1 - 0.5f) * 200f, highlights = (f2 - 0.5f) * 200f)
            PhotoshopFilterType.TEMPERATURE_FX -> applyColorToneFx(bmp, temp = (f1 - 0.5f) * 200f, tint = (f2 - 0.5f) * 200f)
            PhotoshopFilterType.TINT_FX -> applyColorToneFx(bmp, tint = (f1 - 0.5f) * 200f, mixFrac = f2)
            PhotoshopFilterType.CHROMATIC_ABERRATION -> applyChromaticShift(bmp, cfg.param1.coerceIn(0f, 100f), cfg.angleDeg)
            PhotoshopFilterType.GLOW_FX -> applyGlowFx(bmp, cfg.param1.coerceIn(0f, 100f), cfg.param2.coerceIn(0f, 100f))
            PhotoshopFilterType.VIGNETTE_FX -> applyVignetteFx(bmp, f1, f2)

            // === 3. DISTORT (7) ===
            PhotoshopFilterType.PINCH -> applyRemapDistort(bmp, 0, f1, f2)
            PhotoshopFilterType.SPHERIZE -> applyRemapDistort(bmp, 1, f1, f2)
            PhotoshopFilterType.TWIRL -> applyRemapDistort(bmp, 2, f1, f2)
            PhotoshopFilterType.WAVE -> applyRemapDistort(bmp, 3, f1, f2)
            PhotoshopFilterType.RIPPLE -> applyRemapDistort(bmp, 4, f1, f2)
            PhotoshopFilterType.SHEAR -> applyRemapDistort(bmp, 5, f1, f2)
            PhotoshopFilterType.POLAR_COORDS -> applyRemapDistort(bmp, 6, f1, f2)

            // === 4. NOISE (5) ===
            PhotoshopFilterType.ADD_NOISE -> applyAddNoise(bmp, f1, f2)
            PhotoshopFilterType.DESPECKLE -> blendBitmaps(bmp, cvMedian(bmp, 3), f1)
            PhotoshopFilterType.DUST_SCRATCHES -> applyDustAndScratches(bmp, f1, f2)
            PhotoshopFilterType.MEDIAN -> cvMedian(bmp, (f1 * 12f).roundToInt().coerceIn(1, 13) * 2 + 1)
            PhotoshopFilterType.REDUCE_NOISE -> applySmartBlur(bmp, f1, f2.coerceAtLeast(0.25f))

            // === 5. PIXELATE (5) ===
            PhotoshopFilterType.MOSAIC -> blendBitmaps(bmp, applyMosaic(bmp, (f1 * 48f).roundToInt().coerceIn(4, 64)), f2)
            PhotoshopFilterType.CRYSTALLIZE -> blendBitmaps(bmp, applyCrystallize(bmp, (f1 * 42f).roundToInt().coerceIn(8, 56)), f2)
            PhotoshopFilterType.COLOR_HALFTONE -> blendBitmaps(bmp, applyHalftone(bmp, (f1 * 22f).roundToInt().coerceIn(4, 28)), f2)
            PhotoshopFilterType.FACET -> blendBitmaps(bmp, applyFacet(bmp), f1)
            PhotoshopFilterType.POINTILLIZE -> blendBitmaps(bmp, applyPointillize(bmp, (f1 * 32f).roundToInt().coerceIn(6, 40)), f2)

            // === 6. RENDER (5) ===
            PhotoshopFilterType.CLOUDS -> applyClouds(bmp, f1, f2, difference = false)
            PhotoshopFilterType.DIFF_CLOUDS -> applyClouds(bmp, f1, f2, difference = true)
            PhotoshopFilterType.FIBERS -> applyFibers(bmp, f1, f2)
            PhotoshopFilterType.LENS_FLARE -> applyLensFlare(bmp, f1, f2)
            PhotoshopFilterType.LIGHTING_FX -> applyLightingFx(bmp, f1, f2)

            // === 7. SHARPEN (5) ===
            PhotoshopFilterType.SHARPEN -> applyUnsharp(bmp, 0.25f + f1 * 1.4f, (f2 * 6f).roundToInt().coerceIn(1, 7) * 2 + 1)
            PhotoshopFilterType.SHARPEN_EDGES -> blendBitmaps(bmp, applySharpenEdges(bmp, f2), f1)
            PhotoshopFilterType.SHARPEN_MORE -> applyUnsharp(bmp, 0.5f + f1 * 2.1f, (f2 * 7f).roundToInt().coerceIn(1, 9) * 2 + 1)
            PhotoshopFilterType.UNSHARP_MASK -> applyUnsharp(bmp, 0.3f + f1 * 2.4f, (f2 * 10f).roundToInt().coerceIn(1, 12) * 2 + 1)
            PhotoshopFilterType.SMART_SHARPEN -> applyUnsharp(bmp, 0.4f + f1 * 2.2f, (f2 * 8f).roundToInt().coerceIn(1, 9) * 2 + 1)

            // === 8. STYLIZE (7) ===
            PhotoshopFilterType.DIFFUSE -> applyDiffuse(bmp, f1)
            PhotoshopFilterType.EMBOSS_FILTER -> applyStylizeEmboss(bmp, f1, f2)
            PhotoshopFilterType.FIND_EDGES -> blendBitmaps(bmp, applyFindEdges(bmp), f1)
            PhotoshopFilterType.OIL_PAINT -> applyOilPaint(bmp, f1, f2)
            PhotoshopFilterType.SOLARIZE -> applySolarize(bmp, f1)
            PhotoshopFilterType.WIND -> applyWind(bmp, f1)
            PhotoshopFilterType.TILES -> applyTiles(bmp, f1)

            // === 9. LIQUIFY ===
            PhotoshopFilterType.LIQUIFY_PUSH,
            PhotoshopFilterType.LIQUIFY_BLOAT,
            PhotoshopFilterType.LIQUIFY_PUCKER,
            PhotoshopFilterType.LIQUIFY_TWIRL -> bmp.copy(Bitmap.Config.ARGB_8888, true)

            // === 10. OTHER (4) ===
            PhotoshopFilterType.HIGH_PASS -> applyHighPass(bmp, (f1 * 24f).roundToInt().coerceIn(1, 30) * 2 + 1)
            PhotoshopFilterType.MINIMUM -> applyMorphology(bmp, erode = true, (f1 * 10f).roundToInt().coerceIn(1, 12))
            PhotoshopFilterType.MAXIMUM -> applyMorphology(bmp, erode = false, (f1 * 10f).roundToInt().coerceIn(1, 12))
            PhotoshopFilterType.OFFSET_FILTER -> applyOffsetWrap(bmp, (f1 * w).roundToInt(), (f2 * h).roundToInt())
        }
    }

    private fun cvBlur(bmp: Bitmap, kx: Int, ky: Int): Bitmap {
        val kxo = (kx.coerceAtLeast(3) or 1)
        val kyo = (ky.coerceAtLeast(3) or 1)
        val safe = BitmapUtils.ensureSoftwareArgb8888(bmp)
        if (LumaLabApplication.isOpenCvReady) {
            val out = safe.copy(Bitmap.Config.ARGB_8888, true)
            val src = Mat(); val dst = Mat()
            try {
                Utils.bitmapToMat(safe, src)
                Imgproc.blur(src, dst, Size(kxo.toDouble(), kyo.toDouble()), org.opencv.core.Point(-1.0, -1.0), Core.BORDER_REPLICATE)
                Utils.matToBitmap(dst, out)
                return out
            } catch (_: Throwable) {
                if (!out.isRecycled) out.recycle()
            } finally {
                src.release(); dst.release()
            }
        }
        return kotlinSeparableBoxBlur(safe, (kxo / 2).coerceAtLeast(1), (kyo / 2).coerceAtLeast(1))
    }

    private fun cvGaussian(bmp: Bitmap, k: Int, sigma: Double = 0.0): Bitmap {
        val ko = (k.coerceAtLeast(3) or 1)
        val safe = BitmapUtils.ensureSoftwareArgb8888(bmp)
        if (LumaLabApplication.isOpenCvReady) {
            val out = safe.copy(Bitmap.Config.ARGB_8888, true)
            val src = Mat(); val dst = Mat()
            try {
                Utils.bitmapToMat(safe, src)
                val sig = if (sigma > 0.0) sigma else maxOf(1.0, ko * 0.28)
                Imgproc.GaussianBlur(src, dst, Size(ko.toDouble(), ko.toDouble()), sig, sig, Core.BORDER_REPLICATE)
                Utils.matToBitmap(dst, out)
                return out
            } catch (_: Throwable) {
                if (!out.isRecycled) out.recycle()
            } finally {
                src.release(); dst.release()
            }
        }
        val b1 = kotlinSeparableBoxBlur(safe, (ko / 3).coerceAtLeast(1), (ko / 3).coerceAtLeast(1))
        val b2 = kotlinSeparableBoxBlur(b1, (ko / 3).coerceAtLeast(1), (ko / 3).coerceAtLeast(1))
        if (b1 !== safe && !b1.isRecycled) b1.recycle()
        return b2
    }

    private fun kotlinSeparableBoxBlur(bmp: Bitmap, rx: Int, ry: Int): Bitmap {
        val w = bmp.width; val h = bmp.height
        val src = IntArray(w * h); bmp.getPixels(src, 0, w, 0, 0, w, h)
        val horiz = IntArray(w * h)
        val out = IntArray(w * h)
        val divX = rx * 2 + 1
        for (y in 0 until h) {
            val row = y * w
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (dx in -rx..rx) {
                val p = src[row + dx.coerceIn(0, w - 1)]
                sa += (p ushr 24) and 0xFF; sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF
            }
            for (x in 0 until w) {
                horiz[row + x] = ((sa / divX) shl 24) or ((sr / divX) shl 16) or ((sg / divX) shl 8) or (sb / divX)
                val pAdd = src[row + (x + rx + 1).coerceIn(0, w - 1)]
                val pSub = src[row + (x - rx).coerceIn(0, w - 1)]
                sa += ((pAdd ushr 24) and 0xFF) - ((pSub ushr 24) and 0xFF)
                sr += ((pAdd shr 16) and 0xFF) - ((pSub shr 16) and 0xFF)
                sg += ((pAdd shr 8) and 0xFF) - ((pSub shr 8) and 0xFF)
                sb += (pAdd and 0xFF) - (pSub and 0xFF)
            }
        }
        val divY = ry * 2 + 1
        for (x in 0 until w) {
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (dy in -ry..ry) {
                val p = horiz[dy.coerceIn(0, h - 1) * w + x]
                sa += (p ushr 24) and 0xFF; sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF
            }
            for (y in 0 until h) {
                out[y * w + x] = ((sa / divY) shl 24) or ((sr / divY) shl 16) or ((sg / divY) shl 8) or (sb / divY)
                val pAdd = horiz[(y + ry + 1).coerceIn(0, h - 1) * w + x]
                val pSub = horiz[(y - ry).coerceIn(0, h - 1) * w + x]
                sa += ((pAdd ushr 24) and 0xFF) - ((pSub ushr 24) and 0xFF)
                sr += ((pAdd shr 16) and 0xFF) - ((pSub shr 16) and 0xFF)
                sg += ((pAdd shr 8) and 0xFF) - ((pSub shr 8) and 0xFF)
                sb += (pAdd and 0xFF) - (pSub and 0xFF)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun cvMedian(bmp: Bitmap, k: Int): Bitmap {
        val ko = (k.coerceIn(3, 19) or 1)
        val safe = BitmapUtils.ensureSoftwareArgb8888(bmp)
        if (!LumaLabApplication.isOpenCvReady) return kotlinSeparableBoxBlur(safe, ko / 3, ko / 3)
        val out = safe.copy(Bitmap.Config.ARGB_8888, true)
        val src = Mat(); val dst = Mat()
        try {
            Utils.bitmapToMat(safe, src)
            Imgproc.medianBlur(src, dst, ko)
            Utils.matToBitmap(dst, out)
        } catch (_: Throwable) {
            return kotlinSeparableBoxBlur(safe, ko / 3, ko / 3)
        } finally {
            src.release(); dst.release()
        }
        return out
    }

    private fun applyLensBlur(bmp: Bitmap, radiusFrac: Float, brightFrac: Float): Bitmap {
        val k = ((radiusFrac * 18f).roundToInt().coerceIn(2, 20) * 2 + 1) or 1
        val safe = BitmapUtils.ensureSoftwareArgb8888(bmp)
        if (!LumaLabApplication.isOpenCvReady) return cvGaussian(safe, k)
        val out = safe.copy(Bitmap.Config.ARGB_8888, true)
        val src = Mat()
        val dst = Mat()
        val kernel = Mat.zeros(k, k, CvType.CV_32F)
        try {
            val r = k / 2f
            var sum = 0.0
            for (y in 0 until k) {
                for (x in 0 until k) {
                    val d = hypot((x - r).toDouble(), (y - r).toDouble())
                    if (d <= r) {
                        kernel.put(y, x, 1.0)
                        sum += 1.0
                    }
                }
            }
            if (sum > 0) Core.divide(kernel, Scalar(sum), kernel)
            Utils.bitmapToMat(safe, src)
            Imgproc.filter2D(src, dst, -1, kernel, org.opencv.core.Point(-1.0, -1.0), 0.0, Core.BORDER_REPLICATE)
            Utils.matToBitmap(dst, out)

            if (brightFrac > 0.1f) {
                val pixels = IntArray(out.width * out.height)
                out.getPixels(pixels, 0, out.width, 0, 0, out.width, out.height)
                val boost = brightFrac * 0.45f
                for (i in pixels.indices) {
                    val px = pixels[i]
                    val a = (px ushr 24) and 0xFF
                    if (a == 0) continue
                    val rr = (px shr 16) and 0xFF
                    val gg = (px shr 8) and 0xFF
                    val bb = px and 0xFF
                    val lum = (rr * 0.3f + gg * 0.59f + bb * 0.11f)
                    if (lum > 175f) {
                        val mult = 1f + boost * ((lum - 175f) / 80f)
                        pixels[i] = (a shl 24) or
                            ((rr * mult).roundToInt().coerceIn(0, 255) shl 16) or
                            ((gg * mult).roundToInt().coerceIn(0, 255) shl 8) or
                            (bb * mult).roundToInt().coerceIn(0, 255)
                    }
                }
                out.setPixels(pixels, 0, out.width, 0, 0, out.width, out.height)
            }
            return out
        } catch (_: Throwable) {
            if (!out.isRecycled) out.recycle()
            return cvGaussian(safe, k)
        } finally {
            src.release(); dst.release(); kernel.release()
        }
    }

    private fun applyMotionBlur(bmp: Bitmap, distFrac: Float, angleFrac: Float): Bitmap {
        val safe = BitmapUtils.ensureSoftwareArgb8888(bmp)
        val size = (distFrac * 36f).roundToInt().coerceIn(5, 45) or 1
        val angleRad = Math.toRadians((angleFrac * 360f).toDouble())
        val dx = cos(angleRad)
        val dy = sin(angleRad)
        if (LumaLabApplication.isOpenCvReady) {
            val kernel = Mat.zeros(size, size, CvType.CV_32F)
            val cx = size / 2.0
            val cy = size / 2.0
            var count = 0.0
            for (i in -(size / 2)..(size / 2)) {
                val px = (cx + i * dx).roundToInt().coerceIn(0, size - 1)
                val py = (cy + i * dy).roundToInt().coerceIn(0, size - 1)
                kernel.put(py, px, 1.0)
                count += 1.0
            }
            if (count > 0) Core.divide(kernel, Scalar(count), kernel)

            val out = safe.copy(Bitmap.Config.ARGB_8888, true)
            val src = Mat(); val dst = Mat()
            try {
                Utils.bitmapToMat(safe, src)
                Imgproc.filter2D(src, dst, -1, kernel, org.opencv.core.Point(-1.0, -1.0), 0.0, Core.BORDER_REPLICATE)
                Utils.matToBitmap(dst, out)
                return out
            } catch (_: Throwable) {
                if (!out.isRecycled) out.recycle()
            } finally {
                src.release(); dst.release(); kernel.release()
            }
        }
        val w = safe.width; val h = safe.height
        val srcPx = IntArray(w * h); safe.getPixels(srcPx, 0, w, 0, 0, w, h)
        val dstPx = IntArray(w * h)
        val half = size / 2
        val cnt = (half * 2 + 1).coerceAtLeast(1)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sa = 0; var sr = 0; var sg = 0; var sb = 0
                for (i in -half..half) {
                    val sx = (x + i * dx).roundToInt().coerceIn(0, w - 1)
                    val sy = (y + i * dy).roundToInt().coerceIn(0, h - 1)
                    val p = srcPx[sy * w + sx]
                    sa += (p ushr 24) and 0xFF; sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF
                }
                dstPx[y * w + x] = ((sa / cnt) shl 24) or ((sr / cnt) shl 16) or ((sg / cnt) shl 8) or (sb / cnt)
            }
        }
        return Bitmap.createBitmap(dstPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyRadialBlur(
        bmp: Bitmap,
        amountFrac: Float,
        centerXFrac: Float,
        isZoom: Boolean,
        centerYFrac: Float = 0.5f
    ): Bitmap {
        val w = bmp.width
        val h = bmp.height
        val src = IntArray(w * h)
        bmp.getPixels(src, 0, w, 0, 0, w, h)
        val dst = IntArray(w * h)
        val cx = w * centerXFrac.coerceIn(0f, 1f)
        val cy = h * centerYFrac.coerceIn(0f, 1f)
        val samples = 14
        val strength = amountFrac * 0.34f

        for (y in 0 until h) {
            for (x in 0 until w) {
                val dx = x - cx
                val dy = y - cy
                var sumA = 0; var sumR = 0; var sumG = 0; var sumB = 0
                for (s in 0 until samples) {
                    val t = (s - samples / 2f) / samples.toFloat() * strength
                    val sx: Int
                    val sy: Int
                    if (isZoom) {
                        val sc = 1f + t * 1.4f
                        sx = (cx + dx * sc).roundToInt().coerceIn(0, w - 1)
                        sy = (cy + dy * sc).roundToInt().coerceIn(0, h - 1)
                    } else {
                        val ang = t * 1.2f
                        val c = cos(ang); val sn = sin(ang)
                        sx = (cx + dx * c - dy * sn).roundToInt().coerceIn(0, w - 1)
                        sy = (cy + dx * sn + dy * c).roundToInt().coerceIn(0, h - 1)
                    }
                    val p = src[sy * w + sx]
                    sumA += (p ushr 24) and 0xFF
                    sumR += (p shr 16) and 0xFF
                    sumG += (p shr 8) and 0xFF
                    sumB += p and 0xFF
                }
                dst[y * w + x] = ((sumA / samples) shl 24) or
                    ((sumR / samples) shl 16) or
                    ((sumG / samples) shl 8) or
                    (sumB / samples)
            }
        }
        return Bitmap.createBitmap(dst, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyShapeBlur(bmp: Bitmap, radiusFrac: Float): Bitmap {
        val k = (radiusFrac * 30f).roundToInt().coerceIn(7, 35) or 1
        val safe = BitmapUtils.ensureSoftwareArgb8888(bmp)
        if (!LumaLabApplication.isOpenCvReady) return cvGaussian(safe, k)
        val kernel = Mat.zeros(k, k, CvType.CV_32F)
        val c = k / 2
        var sum = 0.0
        for (y in 0 until k) {
            for (x in 0 until k) {
                if (abs(x - c) + abs(y - c) <= c || x == c || y == c) {
                    kernel.put(y, x, 1.0)
                    sum += 1.0
                }
            }
        }
        if (sum > 0) Core.divide(kernel, Scalar(sum), kernel)
        val out = safe.copy(Bitmap.Config.ARGB_8888, true)
        val src = Mat(); val dst = Mat()
        try {
            Utils.bitmapToMat(safe, src)
            Imgproc.filter2D(src, dst, -1, kernel, org.opencv.core.Point(-1.0, -1.0), 0.0, Core.BORDER_REPLICATE)
            Utils.matToBitmap(dst, out)
            return out
        } catch (_: Throwable) {
            if (!out.isRecycled) out.recycle()
            return cvGaussian(safe, k)
        } finally {
            src.release(); dst.release(); kernel.release()
        }
    }

    private fun applySmartBlur(bmp: Bitmap, radFrac: Float, thrFrac: Float): Bitmap {
        val safe = BitmapUtils.ensureSoftwareArgb8888(bmp)
        val fallbackK = ((radFrac * 14f).roundToInt().coerceIn(3, 15) * 2 + 1) or 1
        if (!LumaLabApplication.isOpenCvReady) return cvGaussian(safe, fallbackK)
        val out = safe.copy(Bitmap.Config.ARGB_8888, true)
        val rgba = Mat(); val rgb = Mat(); val filtered = Mat(); val outRgba = Mat()
        try {
            Utils.bitmapToMat(safe, rgba)
            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
            val d = (radFrac * 12f).roundToInt().coerceIn(5, 13)
            val sigma = 20.0 + thrFrac * 120.0
            Imgproc.bilateralFilter(rgb, filtered, d, sigma, sigma)
            val rgbCh = ArrayList<Mat>(3); Core.split(filtered, rgbCh)
            val origCh = ArrayList<Mat>(4); Core.split(rgba, origCh)
            Core.merge(listOf(rgbCh[0], rgbCh[1], rgbCh[2], origCh[3]), outRgba)
            Utils.matToBitmap(outRgba, out)
            rgbCh.forEach { it.release() }
            origCh.forEach { it.release() }
            return out
        } catch (_: Throwable) {
            if (!out.isRecycled) out.recycle()
            return cvGaussian(safe, fallbackK)
        } finally {
            rgba.release(); rgb.release(); filtered.release(); outRgba.release()
        }
    }

    private fun applySurfaceBlur(bmp: Bitmap, radFrac: Float, thrFrac: Float): Bitmap {
        return applySmartBlur(bmp, (radFrac * 1.25f).coerceAtMost(1f), (thrFrac * 1.3f).coerceAtMost(1f))
    }

    private fun applyIrisBlur(bmp: Bitmap, blurFrac: Float, radiusFrac: Float): Bitmap {
        val k = (blurFrac * 28f).roundToInt().coerceIn(3, 35) * 2 + 1
        val safe = BitmapUtils.ensureSoftwareArgb8888(bmp)
        val blurred = cvGaussian(safe, k, maxOf(3.0, k * 0.30))
        val w = safe.width; val h = safe.height
        val sPx = IntArray(w * h); safe.getPixels(sPx, 0, w, 0, 0, w, h)
        val bPx = IntArray(w * h); blurred.getPixels(bPx, 0, w, 0, 0, w, h)
        blurred.recycle()
        val cx = w / 2f; val cy = h / 2f
        val rOuter = (maxOf(w, h) * (0.20f + radiusFrac * 0.50f)).coerceAtLeast(24f)
        val rInner = rOuter * 0.42f
        for (y in 0 until h) {
            val dy = y - cy
            val row = y * w
            for (x in 0 until w) {
                val d = hypot(x - cx, dy)
                val sharpW = when {
                    d <= rInner -> 1f
                    d >= rOuter -> 0f
                    else -> {
                        val t = (d - rInner) / (rOuter - rInner).coerceAtLeast(1f)
                        0.5f * (1f + cos(t * PI.toFloat()))
                    }
                }
                val s = sPx[row + x]; val b = bPx[row + x]
                val sa = (s ushr 24) and 0xFF; val ba = (b ushr 24) and 0xFF
                val a = (ba + (sa - ba) * sharpW).roundToInt().coerceIn(0, 255)
                val rr = (((b shr 16) and 0xFF) + (((s shr 16) and 0xFF) - ((b shr 16) and 0xFF)) * sharpW).roundToInt().coerceIn(0, 255)
                val gg = (((b shr 8) and 0xFF) + (((s shr 8) and 0xFF) - ((b shr 8) and 0xFF)) * sharpW).roundToInt().coerceIn(0, 255)
                val bb = ((b and 0xFF) + ((s and 0xFF) - (b and 0xFF)) * sharpW).roundToInt().coerceIn(0, 255)
                bPx[row + x] = (a shl 24) or (rr shl 16) or (gg shl 8) or bb
            }
        }
        return Bitmap.createBitmap(bPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyTiltShift(bmp: Bitmap, blurFrac: Float, bandFrac: Float): Bitmap {
        val safe = BitmapUtils.ensureSoftwareArgb8888(bmp)
        val k = (blurFrac * 34f).roundToInt().coerceIn(2, 42) * 2 + 1
        val blurred = cvGaussian(safe, k, maxOf(3.0, k * 0.30))
        val w = safe.width; val h = safe.height
        val sPx = IntArray(w * h); safe.getPixels(sPx, 0, w, 0, 0, w, h)
        val bPx = IntArray(w * h); blurred.getPixels(bPx, 0, w, 0, 0, w, h)
        blurred.recycle()
        val cy = h / 2f
        val halfBand = (h * (0.06f + bandFrac * 0.28f)).coerceAtLeast(10f)
        val fade = (h * 0.22f).coerceAtLeast(16f)
        for (y in 0 until h) {
            val dy = abs(y - cy)
            val sharpW = when {
                dy <= halfBand -> 1f
                dy >= halfBand + fade -> 0f
                else -> {
                    val t = (dy - halfBand) / fade
                    0.5f * (1f + cos(t * PI.toFloat()))
                }
            }
            val row = y * w
            for (x in 0 until w) {
                val s = sPx[row + x]; val b = bPx[row + x]
                val sa = (s ushr 24) and 0xFF; val ba = (b ushr 24) and 0xFF
                val a = (ba + (sa - ba) * sharpW).roundToInt().coerceIn(0, 255)
                val rr = (((b shr 16) and 0xFF) + (((s shr 16) and 0xFF) - ((b shr 16) and 0xFF)) * sharpW).roundToInt().coerceIn(0, 255)
                val gg = (((b shr 8) and 0xFF) + (((s shr 8) and 0xFF) - ((b shr 8) and 0xFF)) * sharpW).roundToInt().coerceIn(0, 255)
                val bb = ((b and 0xFF) + ((s and 0xFF) - (b and 0xFF)) * sharpW).roundToInt().coerceIn(0, 255)
                bPx[row + x] = (a shl 24) or (rr shl 16) or (gg shl 8) or bb
            }
        }
        return Bitmap.createBitmap(bPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPebbledGlassBlur(bmp: Bitmap, intensityFrac: Float, grainFrac: Float): Bitmap {
        val safe = BitmapUtils.ensureSoftwareArgb8888(bmp)
        val w = safe.width
        val h = safe.height
        val k = (intensityFrac * 34f).roundToInt().coerceIn(2, 42) * 2 + 1
        val blurred = cvGaussian(safe, k, maxOf(1.6, k * 0.30))
        val bPx = IntArray(w * h)
        blurred.getPixels(bPx, 0, w, 0, 0, w, h)
        blurred.recycle()

        val outPx = IntArray(w * h)
        val cell = (24f - grainFrac * 14f).coerceIn(7f, 26f)
        val amp = (3f + grainFrac * 18f) * (0.35f + intensityFrac * 0.85f)

        for (y in 0 until h) {
            val row = y * w
            val gy = y / cell
            val cy = floor(gy)
            for (x in 0 until w) {
                val gx = x / cell
                val cx = floor(gx)
                // 3x3 cellular Voronoi pebble distance + normal gradient for shower-glass refraction
                var bestD = 999f
                var bestOx = 0f
                var bestOy = 0f
                for (oy in -1..1) {
                    val ny = cy + oy
                    for (ox in -1..1) {
                        val nx = cx + ox
                        val h1 = sin(nx * 127.1f + ny * 311.7f) * 43758.5453f
                        val h2 = sin(nx * 269.5f + ny * 183.3f) * 24634.6345f
                        val px = nx + (h1 - floor(h1))
                        val py = ny + (h2 - floor(h2))
                        val dx = px - gx
                        val dy = py - gy
                        val d = dx * dx + dy * dy
                        if (d < bestD) {
                            bestD = d
                            bestOx = dx
                            bestOy = dy
                        }
                    }
                }
                val sx = (x + bestOx * amp).roundToInt().coerceIn(0, w - 1)
                val sy = (y + bestOy * amp).roundToInt().coerceIn(0, h - 1)
                val c = bPx[sy * w + sx]
                val ridge = (sqrt(bestD) * 1.4f - 0.55f).coerceIn(0f, 1f)
                val glint = (ridge * ridge * 26f * (0.3f + grainFrac)).roundToInt()
                val a = (c ushr 24) and 0xFF
                val r = (((c shr 16) and 0xFF) + glint).coerceIn(0, 255)
                val g = (((c shr 8) and 0xFF) + glint).coerceIn(0, 255)
                val b = ((c and 0xFF) + glint).coerceIn(0, 255)
                outPx[row + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyBlurFocusWindow(sharp: Bitmap, blurred: Bitmap, cfg: PhotoshopFilterConfig): Bitmap {
        val w = sharp.width
        val h = sharp.height
        val sPx = IntArray(w * h)
        val bPx = IntArray(w * h)
        sharp.getPixels(sPx, 0, w, 0, 0, w, h)
        blurred.getPixels(bPx, 0, w, 0, 0, w, h)

        val cx = cfg.focusWindowX.coerceIn(0f, 1f) * w
        val cy = cfg.focusWindowY.coerceIn(0f, 1f) * h
        val hw = (cfg.focusWindowW.coerceIn(0.05f, 1f) * w * 0.5f).coerceAtLeast(8f)
        val hh = (cfg.focusWindowH.coerceIn(0.05f, 1f) * h * 0.5f).coerceAtLeast(8f)
        val feather = ((cfg.focusWindowFeather / 100f).coerceIn(0f, 1f) * minOf(w, h) * 0.16f).coerceAtLeast(2f)
        val isCircle = cfg.focusWindowMode == 2
        val invert = cfg.focusWindowMode == 3
        val cornerR = minOf(hw, hh) * 0.22f

        for (y in 0 until h) {
            val dy = abs(y - cy)
            val row = y * w
            for (x in 0 until w) {
                val dx = abs(x - cx)
                val signedDist = if (isCircle) {
                    val r = minOf(hw, hh)
                    hypot(dx, dy) - r
                } else {
                    val qx = dx - (hw - cornerR)
                    val qy = dy - (hh - cornerR)
                    hypot(maxOf(qx, 0f), maxOf(qy, 0f)) + minOf(maxOf(qx, qy), 0f) - cornerR
                }
                var sharpW = when {
                    signedDist <= -feather -> 1f
                    signedDist >= feather -> 0f
                    else -> {
                        val t = (signedDist + feather) / (2f * feather)
                        0.5f * (1f + cos(t * PI.toFloat()))
                    }
                }
                if (invert) sharpW = 1f - sharpW

                val s = sPx[row + x]
                val b = bPx[row + x]
                val sa = (s ushr 24) and 0xFF
                val ba = (b ushr 24) and 0xFF
                val a = (ba + (sa - ba) * sharpW).roundToInt().coerceIn(0, 255)
                val rr = (((b shr 16) and 0xFF) + (((s shr 16) and 0xFF) - ((b shr 16) and 0xFF)) * sharpW).roundToInt().coerceIn(0, 255)
                val gg = (((b shr 8) and 0xFF) + (((s shr 8) and 0xFF) - ((b shr 8) and 0xFF)) * sharpW).roundToInt().coerceIn(0, 255)
                val bb = ((b and 0xFF) + ((s and 0xFF) - (b and 0xFF)) * sharpW).roundToInt().coerceIn(0, 255)
                bPx[row + x] = (a shl 24) or (rr shl 16) or (gg shl 8) or bb
            }
        }
        return Bitmap.createBitmap(bPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyRemapDistort(bmp: Bitmap, mode: Int, f1: Float, f2: Float): Bitmap {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return bmp.copy(Bitmap.Config.ARGB_8888, true)
        val mapX = FloatArray(w * h)
        val mapY = FloatArray(w * h)
        val cx = w / 2f
        val cy = h / 2f
        val maxR = minOf(cx, cy).coerceAtLeast(1f)
        val effR = (maxR * (0.25f + f2 * 0.95f)).coerceAtLeast(1f)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val dx = x - cx
                val dy = y - cy
                val idx = y * w + x
                when (mode) {
                    0 -> { // Pinch
                        val amt = (f1 - 0.5f) * 1.4f
                        val r = hypot(dx, dy) / effR
                        if (r < 1f && r > 1e-4f) {
                            val factor = r.pow(amt) / r
                            mapX[idx] = cx + dx * factor
                            mapY[idx] = cy + dy * factor
                        } else {
                            mapX[idx] = x.toFloat(); mapY[idx] = y.toFloat()
                        }
                    }
                    1 -> { // Spherize
                        val amt = f1 * 1.5f
                        val r = hypot(dx, dy) / effR
                        if (r < 1f && r > 1e-4f) {
                            val nr = r.pow(1f + amt)
                            val factor = nr / r
                            mapX[idx] = cx + dx * factor
                            mapY[idx] = cy + dy * factor
                        } else {
                            mapX[idx] = x.toFloat(); mapY[idx] = y.toFloat()
                        }
                    }
                    2 -> { // Twirl
                        val angleMax = (f1 - 0.5f) * 6.28f
                        val r = hypot(dx, dy)
                        if (r < effR) {
                            val t = 1f - r / effR
                            val theta = angleMax * t * t
                            val c = cos(theta); val s = sin(theta)
                            mapX[idx] = cx + dx * c - dy * s
                            mapY[idx] = cy + dx * s + dy * c
                        } else {
                            mapX[idx] = x.toFloat(); mapY[idx] = y.toFloat()
                        }
                    }
                    3 -> { // Wave
                        val amp = f1 * 32f
                        val freq = 0.015f + f2 * 0.08f
                        mapX[idx] = x + sin(y * freq) * amp
                        mapY[idx] = y + cos(x * freq) * amp
                    }
                    4 -> { // Ripple
                        val amp = f1 * 24f
                        val freq = 0.04f + f2 * 0.14f
                        val r = hypot(dx, dy)
                        val offset = sin(r * freq) * amp
                        val inv = if (r > 1f) 1f / r else 0f
                        mapX[idx] = x + dx * inv * offset
                        mapY[idx] = y + dy * inv * offset
                    }
                    5 -> { // Shear
                        val amt = (f1 - 0.5f) * w * 0.35f
                        val ny = (y - cy) / h.toFloat()
                        val sx = x + amt * sin(ny * PI.toFloat())
                        mapX[idx] = x * (1f - f2) + sx * f2
                        mapY[idx] = y.toFloat()
                    }
                    else -> { // Polar Coords
                        val nx = x / w.toFloat()
                        val ny = y / h.toFloat()
                        val angle = (nx + f2) * 2f * PI.toFloat()
                        val rad = ny * maxR
                        val px = cx + cos(angle) * rad
                        val py = cy + sin(angle) * rad
                        mapX[idx] = x * (1f - f1) + px * f1
                        mapY[idx] = y * (1f - f1) + py * f1
                    }
                }
            }
        }

        val safe = BitmapUtils.ensureSoftwareArgb8888(bmp)
        if (LumaLabApplication.isOpenCvReady) {
            val out = safe.copy(Bitmap.Config.ARGB_8888, true)
            val src = Mat(); val dst = Mat()
            val mX = Mat(h, w, CvType.CV_32FC1); val mY = Mat(h, w, CvType.CV_32FC1)
            try {
                mX.put(0, 0, mapX); mY.put(0, 0, mapY)
                Utils.bitmapToMat(safe, src)
                Imgproc.remap(src, dst, mX, mY, Imgproc.INTER_LINEAR, Core.BORDER_REPLICATE, Scalar(0.0, 0.0, 0.0, 0.0))
                Utils.matToBitmap(dst, out)
                if (safe !== bmp && !safe.isRecycled) safe.recycle()
                return out
            } catch (_: Throwable) {
                if (!out.isRecycled) out.recycle()
                // Fall back to bilinear Kotlin remap
            } finally {
                src.release(); dst.release(); mX.release(); mY.release()
            }
        }
        val remapped = kotlinBilinearRemap(safe, mapX, mapY)
        if (safe !== bmp && !safe.isRecycled) safe.recycle()
        return remapped
    }

    private fun kotlinBilinearRemap(bmp: Bitmap, mapX: FloatArray, mapY: FloatArray): Bitmap {
        val w = bmp.width; val h = bmp.height
        if (w <= 0 || h <= 0) return bmp.copy(Bitmap.Config.ARGB_8888, true)
        val src = IntArray(w * h); bmp.getPixels(src, 0, w, 0, 0, w, h)
        val dst = IntArray(w * h)
        for (i in dst.indices) {
            val fx = mapX[i].let { if (it.isFinite()) it else (i % w).toFloat() }.coerceIn(0f, (w - 1).toFloat())
            val fy = mapY[i].let { if (it.isFinite()) it else (i / w).toFloat() }.coerceIn(0f, (h - 1).toFloat())
            val x0 = fx.toInt().coerceIn(0, w - 1)
            val y0 = fy.toInt().coerceIn(0, h - 1)
            val x1 = (x0 + 1).coerceAtMost(w - 1)
            val y1 = (y0 + 1).coerceAtMost(h - 1)
            val wx = fx - x0
            val wy = fy - y0
            val c00 = src[y0 * w + x0]; val c10 = src[y0 * w + x1]
            val c01 = src[y1 * w + x0]; val c11 = src[y1 * w + x1]
            val w00 = (1f - wx) * (1f - wy); val w10 = wx * (1f - wy)
            val w01 = (1f - wx) * wy; val w11 = wx * wy
            val a = (((c00 ushr 24) and 0xFF) * w00 + ((c10 ushr 24) and 0xFF) * w10 + ((c01 ushr 24) and 0xFF) * w01 + ((c11 ushr 24) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
            val r = (((c00 shr 16) and 0xFF) * w00 + ((c10 shr 16) and 0xFF) * w10 + ((c01 shr 16) and 0xFF) * w01 + ((c11 shr 16) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
            val g = (((c00 shr 8) and 0xFF) * w00 + ((c10 shr 8) and 0xFF) * w10 + ((c01 shr 8) and 0xFF) * w01 + ((c11 shr 8) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
            val b = ((c00 and 0xFF) * w00 + (c10 and 0xFF) * w10 + (c01 and 0xFF) * w01 + (c11 and 0xFF) * w11).roundToInt().coerceIn(0, 255)
            dst[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(dst, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyLiquifyOps(bmp: Bitmap, ops: List<LiquifyWarpOp>): Bitmap {
        val w = bmp.width
        val h = bmp.height
        val mapX = FloatArray(w * h)
        val mapY = FloatArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                mapX[idx] = x.toFloat()
                mapY[idx] = y.toFloat()
            }
        }
        val minDim = minOf(w, h).toFloat().coerceAtLeast(1f)
        for (op in ops) {
            val cx = op.nx * w
            val cy = op.ny * h
            val rad = (op.radiusNorm * minDim).coerceAtLeast(16f)
            val radSq = rad * rad
            val str = op.strength.coerceIn(0.05f, 1f)
            val x0 = (cx - rad).toInt().coerceIn(0, w - 1)
            val x1 = (cx + rad).toInt().coerceIn(0, w - 1)
            val y0 = (cy - rad).toInt().coerceIn(0, h - 1)
            val y1 = (cy + rad).toInt().coerceIn(0, h - 1)
            for (y in y0..y1) {
                val dy = y - cy
                for (x in x0..x1) {
                    val dx = x - cx
                    val dSq = dx * dx + dy * dy
                    if (dSq >= radSq) continue
                    val falloff = (1f - dSq / radSq).pow(2f)
                    val idx = y * w + x
                    when (op.mode) {
                        0 -> { // Push
                            mapX[idx] -= op.dx * w * falloff * str * 1.4f
                            mapY[idx] -= op.dy * h * falloff * str * 1.4f
                        }
                        1 -> { // Bloat
                            val scale = 1f - 0.35f * str * falloff
                            mapX[idx] = cx + (mapX[idx] - cx) * scale
                            mapY[idx] = cy + (mapY[idx] - cy) * scale
                        }
                        2 -> { // Pucker
                            val scale = 1f + 0.45f * str * falloff
                            mapX[idx] = cx + (mapX[idx] - cx) * scale
                            mapY[idx] = cy + (mapY[idx] - cy) * scale
                        }
                        else -> { // Twirl
                            val ang = 0.6f * str * falloff
                            val c = cos(ang); val s = sin(ang)
                            val ox = mapX[idx] - cx
                            val oy = mapY[idx] - cy
                            mapX[idx] = cx + ox * c - oy * s
                            mapY[idx] = cy + ox * s + oy * c
                        }
                    }
                }
            }
        }
        val safe = BitmapUtils.ensureSoftwareArgb8888(bmp)
        if (LumaLabApplication.isOpenCvReady) {
            val out = safe.copy(Bitmap.Config.ARGB_8888, true)
            val src = Mat(); val dst = Mat()
            val mX = Mat(h, w, CvType.CV_32FC1); val mY = Mat(h, w, CvType.CV_32FC1)
            try {
                mX.put(0, 0, mapX); mY.put(0, 0, mapY)
                Utils.bitmapToMat(safe, src)
                Imgproc.remap(src, dst, mX, mY, Imgproc.INTER_LINEAR, Core.BORDER_REPLICATE)
                Utils.matToBitmap(dst, out)
                return out
            } catch (_: Throwable) {
                if (!out.isRecycled) out.recycle()
            } finally {
                src.release(); dst.release(); mX.release(); mY.release()
            }
        }
        return kotlinBilinearRemap(safe, mapX, mapY)
    }

    private fun applyAddNoise(bmp: Bitmap, amtFrac: Float, sizeFrac: Float = 0.2f): Bitmap {
        if (amtFrac <= 0.005f) return bmp.copy(Bitmap.Config.ARGB_8888, true)
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val amp = (amtFrac * 95f).roundToInt().coerceAtLeast(1)
        val grainBlock = (1 + (sizeFrac * 5f).roundToInt()).coerceIn(1, 6)
        val rng = Random(7711)
        for (by in 0 until h step grainBlock) {
            for (bx in 0 until w step grainBlock) {
                val nr = rng.nextInt(-amp, amp + 1)
                val ng = rng.nextInt(-amp, amp + 1)
                val nb = rng.nextInt(-amp, amp + 1)
                for (y in by until minOf(h, by + grainBlock)) {
                    val row = y * w
                    for (x in bx until minOf(w, bx + grainBlock)) {
                        val c = px[row + x]
                        val a = (c ushr 24) and 0xFF
                        if (a == 0) continue
                        val r = (((c shr 16) and 0xFF) + nr).coerceIn(0, 255)
                        val g = (((c shr 8) and 0xFF) + ng).coerceIn(0, 255)
                        val b = ((c and 0xFF) + nb).coerceIn(0, 255)
                        px[row + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyDustAndScratches(bmp: Bitmap, radFrac: Float, thrFrac: Float): Bitmap {
        val k = (radFrac * 8f).roundToInt().coerceIn(1, 9) * 2 + 1
        val med = cvMedian(bmp, k)
        val w = bmp.width; val h = bmp.height
        val srcPx = IntArray(w * h); bmp.getPixels(srcPx, 0, w, 0, 0, w, h)
        val medPx = IntArray(w * h); med.getPixels(medPx, 0, w, 0, 0, w, h)
        med.recycle()
        val thr = (thrFrac * 90f).roundToInt()
        for (i in srcPx.indices) {
            val s = srcPx[i]; val m = medPx[i]
            val diff = abs(((s shr 16) and 0xFF) - ((m shr 16) and 0xFF)) +
                abs(((s shr 8) and 0xFF) - ((m shr 8) and 0xFF)) +
                abs((s and 0xFF) - (m and 0xFF))
            if (diff > thr * 3) srcPx[i] = m
        }
        return Bitmap.createBitmap(srcPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyMosaic(bmp: Bitmap, cell: Int): Bitmap {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        for (by in 0 until h step cell) {
            for (bx in 0 until w step cell) {
                val xe = minOf(w, bx + cell)
                val ye = minOf(h, by + cell)
                var sa = 0; var sr = 0; var sg = 0; var sb = 0; var cnt = 0
                for (y in by until ye) {
                    val row = y * w
                    for (x in bx until xe) {
                        val c = px[row + x]
                        sa += (c ushr 24) and 0xFF
                        sr += (c shr 16) and 0xFF
                        sg += (c shr 8) and 0xFF
                        sb += c and 0xFF
                        cnt++
                    }
                }
                if (cnt == 0) continue
                val avg = ((sa / cnt) shl 24) or ((sr / cnt) shl 16) or ((sg / cnt) shl 8) or (sb / cnt)
                for (y in by until ye) {
                    val row = y * w
                    for (x in bx until xe) px[row + x] = avg
                }
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyCrystallize(bmp: Bitmap, cell: Int): Bitmap {
        val w = bmp.width; val h = bmp.height
        val src = IntArray(w * h); bmp.getPixels(src, 0, w, 0, 0, w, h)
        val cols = (w / cell) + 2
        val rows = (h / cell) + 2
        val rng = Random(3141)
        val sx = IntArray(cols * rows)
        val sy = IntArray(cols * rows)
        val sc = IntArray(cols * rows)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val id = r * cols + c
                val px = (c * cell + rng.nextInt(cell)).coerceIn(0, w - 1)
                val py = (r * cell + rng.nextInt(cell)).coerceIn(0, h - 1)
                sx[id] = px; sy[id] = py; sc[id] = src[py * w + px]
            }
        }
        val dst = IntArray(w * h)
        for (y in 0 until h) {
            val gr = (y / cell).coerceIn(0, rows - 1)
            for (x in 0 until w) {
                val gc = (x / cell).coerceIn(0, cols - 1)
                var bestD = Int.MAX_VALUE
                var bestCol = src[y * w + x]
                for (dr in -1..1) {
                    val rr = (gr + dr).coerceIn(0, rows - 1)
                    for (dc in -1..1) {
                        val cc = (gc + dc).coerceIn(0, cols - 1)
                        val id = rr * cols + cc
                        val dx = x - sx[id]; val dy = y - sy[id]
                        val d = dx * dx + dy * dy
                        if (d < bestD) { bestD = d; bestCol = sc[id] }
                    }
                }
                dst[y * w + x] = bestCol
            }
        }
        return Bitmap.createBitmap(dst, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyHalftone(bmp: Bitmap, dotSize: Int): Bitmap {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val step = dotSize.coerceAtLeast(4)
        for (y in step / 2 until h step step) {
            for (x in step / 2 until w step step) {
                val col = px[y * w + x]
                val a = (col ushr 24) and 0xFF
                if (a < 20) continue
                val rr = (col shr 16) and 0xFF
                val gg = (col shr 8) and 0xFF
                val bb = col and 0xFF
                val lum = (0.299f * rr + 0.587f * gg + 0.114f * bb) / 255f
                val rad = (step * 0.55f) * (1f - lum * 0.8f)
                paint.color = col
                c.drawCircle(x.toFloat(), y.toFloat(), rad.coerceAtLeast(1f), paint)
            }
        }
        // Preserve original alpha mask
        c.drawBitmap(bmp, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        return out
    }

    private fun applyFacet(bmp: Bitmap): Bitmap {
        val smoothed = applySmartBlur(bmp, 0.7f, 0.8f)
        val w = smoothed.width; val h = smoothed.height
        val px = IntArray(w * h); smoothed.getPixels(px, 0, w, 0, 0, w, h)
        smoothed.recycle()
        for (i in px.indices) {
            val c = px[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) continue
            val r = (((c shr 16) and 0xFF) / 24) * 24
            val g = (((c shr 8) and 0xFF) / 24) * 24
            val b = ((c and 0xFF) / 24) * 24
            px[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPointillize(bmp: Bitmap, cell: Int): Bitmap {
        val w = bmp.width; val h = bmp.height
        val step = cell.coerceAtLeast(3)
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(2026)
        val halfStep = (step / 2).coerceAtLeast(1)
        val jitter = (step / 3).coerceAtLeast(1)
        for (y in halfStep until h step step) {
            for (x in halfStep until w step step) {
                val jx = (x + rng.nextInt(-jitter, jitter + 1)).coerceIn(0, w - 1)
                val jy = (y + rng.nextInt(-jitter, jitter + 1)).coerceIn(0, h - 1)
                val col = px[jy * w + jx]
                if (((col ushr 24) and 0xFF) < 16) continue
                paint.color = (0xFF shl 24) or (col and 0x00FFFFFF)
                c.drawCircle(jx.toFloat(), jy.toFloat(), step * 0.52f, paint)
            }
        }
        c.drawBitmap(bmp, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        return out
    }

    private fun applyClouds(bmp: Bitmap, mixFrac: Float, scaleFrac: Float, difference: Boolean): Bitmap {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
        val cloud = buildCloudNoise(w, h, scaleFrac)
        for (i in px.indices) {
            val c = px[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) continue
            val n = cloud[i]
            val rr = (c shr 16) and 0xFF
            val gg = (c shr 8) and 0xFF
            val bb = c and 0xFF
            val nr: Int; val ng: Int; val nb: Int
            if (difference) {
                nr = abs(rr - n); ng = abs(gg - n); nb = abs(bb - n)
            } else {
                nr = (rr * (1f - mixFrac) + n * mixFrac).roundToInt()
                ng = (gg * (1f - mixFrac) + n * mixFrac).roundToInt()
                nb = (bb * (1f - mixFrac) + n * mixFrac).roundToInt()
            }
            px[i] = (a shl 24) or (nr.coerceIn(0, 255) shl 16) or (ng.coerceIn(0, 255) shl 8) or nb.coerceIn(0, 255)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun buildCloudNoise(w: Int, h: Int, scaleFrac: Float = 0.5f): IntArray {
        val out = IntArray(w * h)
        val rng = Random(9182)
        val gW = (6 + scaleFrac * 26).roundToInt().coerceIn(6, 32)
        val gH = gW
        val waveFreq = 0.02f + scaleFrac * 0.08f
        val grid = FloatArray(gW * gH) { rng.nextFloat() }
        for (y in 0 until h) {
            val fy = (y.toFloat() / h) * (gH - 1)
            val y0 = fy.toInt().coerceIn(0, gH - 2)
            val ty = fy - y0
            for (x in 0 until w) {
                val fx = (x.toFloat() / w) * (gW - 1)
                val x0 = fx.toInt().coerceIn(0, gW - 2)
                val tx = fx - x0
                val v00 = grid[y0 * gW + x0]; val v10 = grid[y0 * gW + x0 + 1]
                val v01 = grid[(y0 + 1) * gW + x0]; val v11 = grid[(y0 + 1) * gW + x0 + 1]
                val v0 = v00 * (1f - tx) + v10 * tx
                val v1 = v01 * (1f - tx) + v11 * tx
                val v = v0 * (1f - ty) + v1 * ty
                val wave = 0.5f + 0.25f * sin(x * waveFreq + y * waveFreq * 0.6f) + 0.25f * v
                out[y * w + x] = (wave * 255f).roundToInt().coerceIn(0, 255)
            }
        }
        return out
    }

    private fun applyFibers(bmp: Bitmap, varFrac: Float, strFrac: Float): Bitmap {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
        val rng = Random(5512)
        val colShift = IntArray(w) { rng.nextInt(-45, 46) }
        val amt = 0.2f + strFrac * 0.7f
        val jitter = (varFrac * 35f).roundToInt()
        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                val c = px[idx]
                val a = (c ushr 24) and 0xFF
                if (a == 0) continue
                val d = ((colShift[x] + if (jitter > 0) rng.nextInt(-jitter, jitter + 1) else 0) * amt).roundToInt()
                val r = (((c shr 16) and 0xFF) + d).coerceIn(0, 255)
                val g = (((c shr 8) and 0xFF) + d).coerceIn(0, 255)
                val b = ((c and 0xFF) + d).coerceIn(0, 255)
                px[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyLensFlare(bmp: Bitmap, brightFrac: Float, posFrac: Float): Bitmap {
        val out = bmp.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val w = out.width.toFloat(); val h = out.height.toFloat()
        val fx = w * (0.15f + posFrac * 0.7f)
        val fy = h * (0.2f + posFrac * 0.45f)
        val maxR = maxOf(w, h) * (0.35f + brightFrac * 0.45f)
        val alphaTop = (160 + brightFrac * 95).roundToInt().coerceIn(0, 255)
        val flarePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                fx, fy, maxR,
                intArrayOf(
                    Color.argb(alphaTop, 255, 255, 240),
                    Color.argb((alphaTop * 0.55f).roundToInt(), 255, 200, 130),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.25f, 1f),
                Shader.TileMode.CLAMP
            )
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
        c.drawCircle(fx, fy, maxR, flarePaint)
        // Secondary bokeh rings along flare axis
        val cx = w / 2f; val cy = h / 2f
        val ringP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            color = Color.argb((70 * brightFrac).roundToInt().coerceIn(10, 120), 120, 200, 255)
        }
        for (step in listOf(0.45f, 0.85f, 1.3f)) {
            val rx = fx + (cx - fx) * step
            val ry = fy + (cy - fy) * step
            c.drawCircle(rx, ry, maxR * (0.06f * step), ringP)
        }
        c.drawBitmap(bmp, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        return out
    }

    private fun applyLightingFx(bmp: Bitmap, intensityFrac: Float, focusFrac: Float): Bitmap {
        val out = bmp.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width; val h = out.height
        val px = IntArray(w * h); out.getPixels(px, 0, w, 0, 0, w, h)
        val cx = w / 2f; val cy = h / 2f
        val maxR = maxOf(cx, cy) * (0.35f + focusFrac * 0.85f)
        val boost = 0.45f + intensityFrac * 0.9f
        for (y in 0 until h) {
            val dy = y - cy
            for (x in 0 until w) {
                val idx = y * w + x
                val c = px[idx]
                val a = (c ushr 24) and 0xFF
                if (a == 0) continue
                val d = hypot(x - cx, dy) / maxR
                val falloff = (1f - d).coerceIn(0.25f, 1f).pow(1.4f) * boost
                val r = (((c shr 16) and 0xFF) * falloff).roundToInt().coerceIn(0, 255)
                val g = (((c shr 8) and 0xFF) * falloff).roundToInt().coerceIn(0, 255)
                val b = ((c and 0xFF) * falloff).roundToInt().coerceIn(0, 255)
                px[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyUnsharp(bmp: Bitmap, amount: Float, k: Int): Bitmap {
        val safe = BitmapUtils.ensureSoftwareArgb8888(bmp)
        val ko = (k.coerceAtLeast(3) or 1)
        if (LumaLabApplication.isOpenCvReady) {
            val out = safe.copy(Bitmap.Config.ARGB_8888, true)
            val rgba = Mat(); val rgb = Mat(); val blur = Mat(); val sharp = Mat(); val outRgba = Mat()
            try {
                Utils.bitmapToMat(out, rgba)
                Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
                Imgproc.GaussianBlur(rgb, blur, Size(ko.toDouble(), ko.toDouble()), 0.0)
                Core.addWeighted(rgb, 1.0 + amount, blur, -amount.toDouble(), 0.0, sharp)
                val sCh = ArrayList<Mat>(3); Core.split(sharp, sCh)
                val oCh = ArrayList<Mat>(4); Core.split(rgba, oCh)
                Core.merge(listOf(sCh[0], sCh[1], sCh[2], oCh[3]), outRgba)
                Utils.matToBitmap(outRgba, out)
                sCh.forEach { it.release() }; oCh.forEach { it.release() }
                if (safe !== bmp && !safe.isRecycled) safe.recycle()
                return out
            } catch (_: Throwable) {
                if (!out.isRecycled) out.recycle()
            } finally {
                rgba.release(); rgb.release(); blur.release(); sharp.release(); outRgba.release()
            }
        }
        val blurBmp = cvGaussian(safe, ko)
        val w = safe.width; val h = safe.height
        val sPx = IntArray(w * h); safe.getPixels(sPx, 0, w, 0, 0, w, h)
        val bPx = IntArray(w * h); blurBmp.getPixels(bPx, 0, w, 0, 0, w, h)
        if (blurBmp !== safe && !blurBmp.isRecycled) blurBmp.recycle()
        for (i in sPx.indices) {
            val s = sPx[i]; val b = bPx[i]
            val a = (s ushr 24) and 0xFF
            if (a == 0) continue
            val r = (((s shr 16) and 0xFF) + (((s shr 16) and 0xFF) - ((b shr 16) and 0xFF)) * amount).roundToInt().coerceIn(0, 255)
            val g = (((s shr 8) and 0xFF) + (((s shr 8) and 0xFF) - ((b shr 8) and 0xFF)) * amount).roundToInt().coerceIn(0, 255)
            val bl = ((s and 0xFF) + ((s and 0xFF) - (b and 0xFF)) * amount).roundToInt().coerceIn(0, 255)
            sPx[i] = (a shl 24) or (r shl 16) or (g shl 8) or bl
        }
        if (safe !== bmp && !safe.isRecycled) safe.recycle()
        return Bitmap.createBitmap(sPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applySharpenEdges(bmp: Bitmap, threshFrac: Float = 0.3f): Bitmap {
        val sharp = applyUnsharp(bmp, 1.35f, 5)
        val edges = applyFindEdges(bmp)
        val w = bmp.width; val h = bmp.height
        val sPx = IntArray(w * h); sharp.getPixels(sPx, 0, w, 0, 0, w, h)
        val bPx = IntArray(w * h); bmp.getPixels(bPx, 0, w, 0, 0, w, h)
        val ePx = IntArray(w * h); edges.getPixels(ePx, 0, w, 0, 0, w, h)
        sharp.recycle(); edges.recycle()
        val cutoff = threshFrac.coerceIn(0f, 0.95f)
        for (i in sPx.indices) {
            val rawEdge = (255 - ((ePx[i] shr 16) and 0xFF)) / 255f
            val edgeStr = if (rawEdge <= cutoff) 0f else ((rawEdge - cutoff) / (1f - cutoff)).coerceIn(0f, 1f)
            val base = bPx[i]; val sh = sPx[i]
            val a = (base ushr 24) and 0xFF
            val r = (((base shr 16) and 0xFF) * (1f - edgeStr) + ((sh shr 16) and 0xFF) * edgeStr).roundToInt()
            val g = (((base shr 8) and 0xFF) * (1f - edgeStr) + ((sh shr 8) and 0xFF) * edgeStr).roundToInt()
            val b = ((base and 0xFF) * (1f - edgeStr) + (sh and 0xFF) * edgeStr).roundToInt()
            sPx[i] = (a shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
        }
        return Bitmap.createBitmap(sPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyDiffuse(bmp: Bitmap, amtFrac: Float): Bitmap {
        val w = bmp.width; val h = bmp.height
        val src = IntArray(w * h); bmp.getPixels(src, 0, w, 0, 0, w, h)
        val dst = IntArray(w * h)
        val rad = (amtFrac * 7f).roundToInt().coerceIn(1, 8)
        val rng = Random(4433)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val sx = (x + rng.nextInt(-rad, rad + 1)).coerceIn(0, w - 1)
                val sy = (y + rng.nextInt(-rad, rad + 1)).coerceIn(0, h - 1)
                dst[y * w + x] = src[sy * w + sx]
            }
        }
        return Bitmap.createBitmap(dst, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyStylizeEmboss(bmp: Bitmap, heightFrac: Float, angleFrac: Float): Bitmap {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)
        val ang = Math.toRadians((angleFrac * 360f).toDouble())
        val lx = cos(ang).toFloat(); val ly = sin(ang).toFloat()
        val gain = 1.2f + heightFrac * 3.5f
        for (y in 0 until h) {
            val ym = (y - 1).coerceAtLeast(0); val yp = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val xm = (x - 1).coerceAtLeast(0); val xp = (x + 1).coerceAtMost(w - 1)
                val c = px[y * w + x]
                val a = (c ushr 24) and 0xFF
                if (a == 0) { out[y * w + x] = 0; continue }
                fun lum(xx: Int, yy: Int): Float {
                    val p = px[yy * w + xx]
                    return 0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)
                }
                val gx = lum(xp, y) - lum(xm, y)
                val gy = lum(x, yp) - lum(x, ym)
                val v = (128f + (gx * lx + gy * ly) * gain).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyFindEdges(bmp: Bitmap): Bitmap {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val ym = (y - 1).coerceAtLeast(0); val yp = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val xm = (x - 1).coerceAtLeast(0); val xp = (x + 1).coerceAtMost(w - 1)
                val a = (px[y * w + x] ushr 24) and 0xFF
                if (a == 0) { out[y * w + x] = 0; continue }
                fun lum(xx: Int, yy: Int): Float {
                    val p = px[yy * w + xx]
                    return 0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)
                }
                val gx = lum(xp, y) - lum(xm, y)
                val gy = lum(x, yp) - lum(x, ym)
                val mag = hypot(gx, gy).roundToInt().coerceIn(0, 255)
                val inv = 255 - mag
                out[y * w + x] = (a shl 24) or (inv shl 16) or (inv shl 8) or inv
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyOilPaint(bmp: Bitmap, styleFrac: Float, detailFrac: Float): Bitmap {
        val smoothed = applySmartBlur(bmp, 0.5f + styleFrac * 0.5f, 0.7f + (1f - detailFrac) * 0.3f)
        val levels = (8 + detailFrac * 18).roundToInt().coerceIn(6, 28)
        val step = 256 / levels
        val w = smoothed.width; val h = smoothed.height
        val px = IntArray(w * h); smoothed.getPixels(px, 0, w, 0, 0, w, h)
        smoothed.recycle()
        for (i in px.indices) {
            val c = px[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) continue
            val r = ((((c shr 16) and 0xFF) / step) * step + step / 2).coerceIn(0, 255)
            val g = ((((c shr 8) and 0xFF) / step) * step + step / 2).coerceIn(0, 255)
            val b = (((c and 0xFF) / step) * step + step / 2).coerceIn(0, 255)
            px[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applySolarize(bmp: Bitmap, thrFrac: Float): Bitmap {
        val thr = (thrFrac * 240f).roundToInt().coerceIn(16, 240)
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val c = px[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) continue
            var r = (c shr 16) and 0xFF; var g = (c shr 8) and 0xFF; var b = c and 0xFF
            if (r > thr) r = 255 - r
            if (g > thr) g = 255 - g
            if (b > thr) b = 255 - b
            px[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyWind(bmp: Bitmap, strFrac: Float): Bitmap {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
        val out = px.copyOf()
        val streak = (strFrac * 28f).roundToInt().coerceIn(4, 34)
        for (y in 0 until h) {
            val row = y * w
            for (x in 1 until w) {
                val c = px[row + x]
                val a = (c ushr 24) and 0xFF
                val prev = out[row + x - 1]
                val pa = (prev ushr 24) and 0xFF
                if ((x * 7 + y * 13) % 5 == 0) continue
                if (pa > a) {
                    val decay = (pa * (streak - 1) / streak).coerceIn(0, 255)
                    out[row + x] = (decay shl 24) or (prev and 0x00FFFFFF)
                } else if (a > 0 && pa > 0) {
                    val lumC = ((c shr 16) and 0xFF) * 3 + ((c shr 8) and 0xFF) * 6 + (c and 0xFF)
                    val lumP = ((prev shr 16) and 0xFF) * 3 + ((prev shr 8) and 0xFF) * 6 + (prev and 0xFF)
                    if (lumP > lumC + 180) {
                        val blend = ((streak - 1).toFloat() / streak.toFloat()).coerceIn(0.4f, 0.94f)
                        val r = ((((c shr 16) and 0xFF) * (1f - blend)) + (((prev shr 16) and 0xFF) * blend)).roundToInt().coerceIn(0, 255)
                        val g = ((((c shr 8) and 0xFF) * (1f - blend)) + (((prev shr 8) and 0xFF) * blend)).roundToInt().coerceIn(0, 255)
                        val b = (((c and 0xFF) * (1f - blend)) + ((prev and 0xFF) * blend)).roundToInt().coerceIn(0, 255)
                        out[row + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyTiles(bmp: Bitmap, countFrac: Float): Bitmap {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
        val tiles = (3 + countFrac * 14f).roundToInt().coerceIn(3, 18)
        val tileW = (w / tiles).coerceAtLeast(8)
        val tileH = (h / tiles).coerceAtLeast(8)
        val rng = Random(8899)
        val out = IntArray(w * h)
        for (ty in 0 until tiles + 1) {
            for (tx in 0 until tiles + 1) {
                val ox = rng.nextInt(-tileW / 5, tileW / 5 + 1)
                val oy = rng.nextInt(-tileH / 5, tileH / 5 + 1)
                val y0 = ty * tileH; val y1 = minOf(h, y0 + tileH)
                val x0 = tx * tileW; val x1 = minOf(w, x0 + tileW)
                for (y in y0 until y1) {
                    val isGroutY = (y == y0)
                    for (x in x0 until x1) {
                        val isGrout = isGroutY || (x == x0)
                        val sx = (x + ox).coerceIn(0, w - 1)
                        val sy = (y + oy).coerceIn(0, h - 1)
                        val c = px[sy * w + sx]
                        out[y * w + x] = if (isGrout && ((c ushr 24) and 0xFF) > 0) ((c and 0xFF000000.toInt()) or 0x181818) else c
                    }
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyHighPass(bmp: Bitmap, k: Int): Bitmap {
        val blurred = cvGaussian(bmp, k)
        val w = bmp.width; val h = bmp.height
        val sPx = IntArray(w * h); bmp.getPixels(sPx, 0, w, 0, 0, w, h)
        val bPx = IntArray(w * h); blurred.getPixels(bPx, 0, w, 0, 0, w, h)
        blurred.recycle()
        for (i in sPx.indices) {
            val s = sPx[i]; val b = bPx[i]
            val a = (s ushr 24) and 0xFF
            if (a == 0) continue
            val rr = (((s shr 16) and 0xFF) - ((b shr 16) and 0xFF) + 128).coerceIn(0, 255)
            val gg = (((s shr 8) and 0xFF) - ((b shr 8) and 0xFF) + 128).coerceIn(0, 255)
            val bb = ((s and 0xFF) - (b and 0xFF) + 128).coerceIn(0, 255)
            sPx[i] = (a shl 24) or (rr shl 16) or (gg shl 8) or bb
        }
        return Bitmap.createBitmap(sPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyMorphology(bmp: Bitmap, erode: Boolean, radius: Int): Bitmap {
        val safe = BitmapUtils.ensureSoftwareArgb8888(bmp)
        val rad = radius.coerceIn(1, 30)
        if (LumaLabApplication.isOpenCvReady) {
            val out = safe.copy(Bitmap.Config.ARGB_8888, true)
            val kDim = (rad * 2 + 1) or 1
            val mat = Mat()
            val k = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(kDim.toDouble(), kDim.toDouble()))
            try {
                Utils.bitmapToMat(out, mat)
                if (erode) Imgproc.erode(mat, mat, k) else Imgproc.dilate(mat, mat, k)
                Utils.matToBitmap(mat, out)
                if (safe !== bmp && !safe.isRecycled) safe.recycle()
                return out
            } catch (_: Throwable) {
                if (!out.isRecycled) out.recycle()
            } finally {
                mat.release(); k.release()
            }
        }
        val w = safe.width; val h = safe.height
        val src = IntArray(w * h); safe.getPixels(src, 0, w, 0, 0, w, h)
        val dst = IntArray(w * h)
        val rStep = rad.coerceAtMost(8)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var bestA = if (erode) 255 else 0
                var bestR = if (erode) 255 else 0
                var bestG = if (erode) 255 else 0
                var bestB = if (erode) 255 else 0
                for (dy in -rStep..rStep) {
                    val yy = (y + dy).coerceIn(0, h - 1)
                    val row = yy * w
                    for (dx in -rStep..rStep) {
                        val xx = (x + dx).coerceIn(0, w - 1)
                        val p = src[row + xx]
                        val a = (p ushr 24) and 0xFF
                        val rr = (p shr 16) and 0xFF; val gg = (p shr 8) and 0xFF; val bb = p and 0xFF
                        if (erode) {
                            if (a < bestA) bestA = a; if (rr < bestR) bestR = rr; if (gg < bestG) bestG = gg; if (bb < bestB) bestB = bb
                        } else {
                            if (a > bestA) bestA = a; if (rr > bestR) bestR = rr; if (gg > bestG) bestG = gg; if (bb > bestB) bestB = bb
                        }
                    }
                }
                dst[y * w + x] = (bestA shl 24) or (bestR shl 16) or (bestG shl 8) or bestB
            }
        }
        if (safe !== bmp && !safe.isRecycled) safe.recycle()
        return Bitmap.createBitmap(dst, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyOffsetWrap(bmp: Bitmap, dx: Int, dy: Int): Bitmap {
        val w = bmp.width; val h = bmp.height
        val src = IntArray(w * h); bmp.getPixels(src, 0, w, 0, 0, w, h)
        val dst = IntArray(w * h)
        for (y in 0 until h) {
            val sy = ((y - dy) % h + h) % h
            for (x in 0 until w) {
                val sx = ((x - dx) % w + w) % w
                dst[y * w + x] = src[sy * w + sx]
            }
        }
        return Bitmap.createBitmap(dst, w, h, Bitmap.Config.ARGB_8888)
    }

    // === ART / 2D-3D / CARTOON / ANIME FILTERS (CV_8UC3 SAFE, ALPHA PRESERVING) ===

    private fun runBilateralBgr(bmp: Bitmap, passes: Int, sigmaColor: Double, sigmaSpace: Double): IntArray {
        val w = bmp.width; val h = bmp.height
        val srcPx = IntArray(w * h); bmp.getPixels(srcPx, 0, w, 0, 0, w, h)
        if (!LumaLabApplication.isOpenCvReady) return srcPx
        val rgba = Mat(); val bgr = Mat(); val tmp = Mat()
        try {
            Utils.bitmapToMat(bmp, rgba)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            repeat(passes.coerceIn(1, 4)) {
                Imgproc.bilateralFilter(bgr, tmp, 7, sigmaColor, sigmaSpace)
                tmp.copyTo(bgr)
            }
            val bytes = ByteArray(w * h * 3)
            bgr.get(0, 0, bytes)
            val out = IntArray(w * h)
            for (i in out.indices) {
                val a = (srcPx[i] ushr 24) and 0xFF
                if (a == 0) { out[i] = 0; continue }
                val p = i * 3
                val b = bytes[p].toInt() and 0xFF
                val g = bytes[p + 1].toInt() and 0xFF
                val r = bytes[p + 2].toInt() and 0xFF
                out[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            return out
        } catch (_: Throwable) {
            return srcPx
        } finally {
            rgba.release(); bgr.release(); tmp.release()
        }
    }

    private fun applyCartoon2D(bmp: Bitmap, detailFrac: Float, edgeFrac: Float): Bitmap {
        val w = bmp.width; val h = bmp.height
        val smoothPx = runBilateralBgr(bmp, passes = 3, sigmaColor = 45.0 + (1f - detailFrac) * 40.0, sigmaSpace = 30.0)
        val levels = (5 + detailFrac * 11f).roundToInt().coerceIn(4, 18)
        val step = 256 / levels
        val edgeThresh = (34f - edgeFrac * 22f).coerceIn(10f, 40f)
        val out = IntArray(w * h)

        for (y in 0 until h) {
            val ym = (y - 1).coerceAtLeast(0); val yp = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val idx = y * w + x
                val c = smoothPx[idx]
                val a = (c ushr 24) and 0xFF
                if (a == 0) { out[idx] = 0; continue }
                val xm = (x - 1).coerceAtLeast(0); val xp = (x + 1).coerceAtMost(w - 1)
                fun lum(p: Int) = 0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)
                val gx = lum(smoothPx[y * w + xp]) - lum(smoothPx[y * w + xm])
                val gy = lum(smoothPx[yp * w + x]) - lum(smoothPx[ym * w + x])
                val edgeMag = hypot(gx, gy)
                val ink = if (edgeFrac > 0.05f && edgeMag > edgeThresh) {
                    (1f - ((edgeMag - edgeThresh) / 36f).coerceIn(0f, 0.92f) * edgeFrac)
                } else 1f
                val r = (((((c shr 16) and 0xFF) / step) * step + step / 2) * ink).roundToInt().coerceIn(0, 255)
                val g = (((((c shr 8) and 0xFF) / step) * step + step / 2) * ink).roundToInt().coerceIn(0, 255)
                val b = ((((c and 0xFF) / step) * step + step / 2) * ink).roundToInt().coerceIn(0, 255)
                out[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyAnimeCel(bmp: Bitmap, vibranceFrac: Float, glowFrac: Float): Bitmap {
        val w = bmp.width; val h = bmp.height
        val smoothPx = runBilateralBgr(bmp, passes = 2, sigmaColor = 50.0, sigmaSpace = 28.0)
        val bloomBmp = if (glowFrac > 0.05f) cvGaussian(bmp, 17, 5.5) else null
        val bloomPx = bloomBmp?.let { b -> IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) } }
        bloomBmp?.takeIf { !it.isRecycled }?.recycle()

        val hsv = FloatArray(3)
        val satBoost = 1.12f + vibranceFrac * 0.55f
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val ym = (y - 1).coerceAtLeast(0); val yp = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val idx = y * w + x
                val c = smoothPx[idx]
                val a = (c ushr 24) and 0xFF
                if (a == 0) { out[idx] = 0; continue }
                // Cel shading quantization (6 soft luminance bands)
                Color.colorToHSV(c, hsv)
                hsv[1] = (hsv[1] * satBoost).coerceIn(0f, 1f)
                hsv[2] = ((hsv[2] * 7f).roundToInt() / 7f).coerceIn(0.05f, 1f)
                var rgb = Color.HSVToColor(a, hsv)

                // Crisp dark anime linework on high gradients
                val xm = (x - 1).coerceAtLeast(0); val xp = (x + 1).coerceAtMost(w - 1)
                fun lum(p: Int) = 0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)
                val edge = hypot(lum(smoothPx[y * w + xp]) - lum(smoothPx[y * w + xm]), lum(smoothPx[yp * w + x]) - lum(smoothPx[ym * w + x]))
                var r = (rgb shr 16) and 0xFF
                var g = (rgb shr 8) and 0xFF
                var b = rgb and 0xFF
                if (edge > 28f) {
                    val ink = (1f - ((edge - 28f) / 48f).coerceIn(0f, 0.78f))
                    r = (r * ink).roundToInt()
                    g = (g * ink).roundToInt()
                    b = (b * ink).roundToInt()
                }
                if (bloomPx != null) {
                    val bc = bloomPx[idx]
                    val br = (bc shr 16) and 0xFF; val bg = (bc shr 8) and 0xFF; val bb = bc and 0xFF
                    val blum = (br + bg + bb) / 3f
                    if (blum > 110f) {
                        val gf = glowFrac * 0.42f
                        r = (r + (255 - r) * (br / 255f) * gf).roundToInt().coerceIn(0, 255)
                        g = (g + (255 - g) * (bg / 255f) * gf).roundToInt().coerceIn(0, 255)
                        b = (b + (255 - b) * (bb / 255f) * gf).roundToInt().coerceIn(0, 255)
                    }
                }
                out[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyFlat2D(bmp: Bitmap, levelsFrac: Float, smoothFrac: Float): Bitmap {
        val w = bmp.width; val h = bmp.height
        val passes = (1 + (smoothFrac * 3f).roundToInt()).coerceIn(1, 4)
        val smoothPx = runBilateralBgr(bmp, passes = passes, sigmaColor = 50.0 + smoothFrac * 45.0, sigmaSpace = 36.0)
        val levels = (3 + levelsFrac * 11f).roundToInt().coerceIn(3, 14)
        val step = 256 / levels
        val out = IntArray(w * h)
        for (i in smoothPx.indices) {
            val c = smoothPx[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) { out[i] = 0; continue }
            val r = ((((c shr 16) and 0xFF) / step) * step + step / 2).coerceIn(0, 255)
            val g = ((((c shr 8) and 0xFF) / step) * step + step / 2).coerceIn(0, 255)
            val b = (((c and 0xFF) / step) * step + step / 2).coerceIn(0, 255)
            out[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyStyle3DRelief(bmp: Bitmap, depthFrac: Float, glossFrac: Float): Bitmap {
        val w = bmp.width; val h = bmp.height
        val blurred = cvGaussian(bmp, 7, 2.0)
        val srcPx = IntArray(w * h); bmp.getPixels(srcPx, 0, w, 0, 0, w, h)
        val blPx = IntArray(w * h); blurred.getPixels(blPx, 0, w, 0, 0, w, h)
        if (blurred !== bmp && !blurred.isRecycled) blurred.recycle()

        val out = IntArray(w * h)
        val depthScale = 0.025f + depthFrac * 0.085f
        // Light vector from top-left (-0.55, -0.65, 0.52) normalized
        val lx = -0.55f; val ly = -0.65f; val lz = 0.52f
        // Halfway vector for Blinn-Phong specular
        val hx = -0.31f; val hy = -0.37f; val hz = 0.875f

        for (y in 0 until h) {
            val ym = (y - 1).coerceAtLeast(0); val yp = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val idx = y * w + x
                val c = srcPx[idx]
                val a = (c ushr 24) and 0xFF
                if (a == 0) { out[idx] = 0; continue }
                val xm = (x - 1).coerceAtLeast(0); val xp = (x + 1).coerceAtMost(w - 1)
                fun heightAt(p: Int): Float {
                    val pa = (p ushr 24) and 0xFF
                    val l = 0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)
                    return l * (pa / 255f)
                }
                val gx = (heightAt(blPx[y * w + xp]) - heightAt(blPx[y * w + xm])) * depthScale
                val gy = (heightAt(blPx[yp * w + x]) - heightAt(blPx[ym * w + x])) * depthScale
                val invLen = 1f / sqrt(gx * gx + gy * gy + 1f)
                val nx = -gx * invLen; val ny = -gy * invLen; val nz = invLen

                val diff = (nx * lx + ny * ly + nz * lz).coerceIn(0.15f, 1.35f)
                val ndh = (nx * hx + ny * hy + nz * hz).coerceIn(0f, 1f)
                val spec = ndh.pow(14f) * glossFrac * 155f
                val ao = (1f - (abs(gx) + abs(gy)).coerceIn(0f, 0.35f) * depthFrac)

                val shade = (0.58f + diff * 0.55f) * ao
                val r = (((c shr 16) and 0xFF) * shade + spec).roundToInt().coerceIn(0, 255)
                val g = (((c shr 8) and 0xFF) * shade + spec).roundToInt().coerceIn(0, 255)
                val b = ((c and 0xFF) * shade + spec).roundToInt().coerceIn(0, 255)
                out[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyComicPop(bmp: Bitmap, dotFrac: Float, inkFrac: Float): Bitmap {
        val dotSpacing = (6 + dotFrac * 16f).roundToInt().coerceIn(5, 22)
        val w = bmp.width; val h = bmp.height
        val smoothPx = runBilateralBgr(bmp, passes = 2, sigmaColor = 55.0, sigmaSpace = 24.0)
        val out = IntArray(w * h)
        val inkThresh = (32f - inkFrac * 20f).coerceIn(10f, 36f)
        for (y in 0 until h) {
            val ym = (y - 1).coerceAtLeast(0); val yp = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val idx = y * w + x
                val c = smoothPx[idx]
                val a = (c ushr 24) and 0xFF
                if (a == 0) { out[idx] = 0; continue }
                val xm = (x - 1).coerceAtLeast(0); val xp = (x + 1).coerceAtMost(w - 1)
                fun lum(p: Int) = 0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)
                val edge = hypot(lum(smoothPx[y * w + xp]) - lum(smoothPx[y * w + xm]), lum(smoothPx[yp * w + x]) - lum(smoothPx[ym * w + x]))
                if (inkFrac > 0.05f && edge > inkThresh) {
                    out[idx] = (a shl 24) or 0x101012
                    continue
                }
                // Quantized pop colors + halftone dot modulation
                var r = ((((c shr 16) and 0xFF) / 51) * 51 + 25).coerceIn(0, 255)
                var g = ((((c shr 8) and 0xFF) / 51) * 51 + 25).coerceIn(0, 255)
                var b = (((c and 0xFF) / 51) * 51 + 25).coerceIn(0, 255)
                val cx = (x / dotSpacing) * dotSpacing + dotSpacing * 0.5f
                val cy = (y / dotSpacing) * dotSpacing + dotSpacing * 0.5f
                val dNorm = hypot(x - cx, y - cy) / (dotSpacing * 0.52f)
                val lumN = lum(c) / 255f
                if (dNorm > (0.35f + lumN * 0.65f)) {
                    r = (r * 0.68f).roundToInt()
                    g = (g * 0.68f).roundToInt()
                    b = (b * 0.68f).roundToInt()
                }
                out[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPencilSketch(bmp: Bitmap, detailFrac: Float): Bitmap {
        val w = bmp.width; val h = bmp.height
        val k = (5 + (1f - detailFrac) * 20f).roundToInt() * 2 + 1
        val blurred = cvGaussian(bmp, k)
        val srcPx = IntArray(w * h); bmp.getPixels(srcPx, 0, w, 0, 0, w, h)
        val blPx = IntArray(w * h); blurred.getPixels(blPx, 0, w, 0, 0, w, h)
        if (blurred !== bmp && !blurred.isRecycled) blurred.recycle()

        val out = IntArray(w * h)
        for (i in srcPx.indices) {
            val c = srcPx[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) { out[i] = 0; continue }
            val bc = blPx[i]
            val lumS = (0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)).roundToInt().coerceIn(0, 255)
            val lumB = (0.299f * ((bc shr 16) and 0xFF) + 0.587f * ((bc shr 8) and 0xFF) + 0.114f * (bc and 0xFF)).roundToInt().coerceIn(0, 255)
            val invB = 255 - lumB
            val dodged = if (invB >= 254) 255 else minOf(255, (lumS * 255) / (255 - invB).coerceAtLeast(1))
            val sketch = ((dodged * 0.88f) + (lumS * 0.12f)).roundToInt().coerceIn(0, 255)
            out[i] = (a shl 24) or (sketch shl 16) or (sketch shl 8) or sketch
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyWatercolor(bmp: Bitmap, strengthFrac: Float): Bitmap {
        val w = bmp.width; val h = bmp.height
        val passes = (2 + (strengthFrac * 2f).roundToInt()).coerceIn(2, 4)
        val smoothPx = runBilateralBgr(bmp, passes = passes, sigmaColor = 55.0 + strengthFrac * 45.0, sigmaSpace = 40.0)
        val out = IntArray(w * h)
        val hsv = FloatArray(3)
        for (y in 0 until h) {
            val ym = (y - 1).coerceAtLeast(0); val yp = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val idx = y * w + x
                val c = smoothPx[idx]
                val a = (c ushr 24) and 0xFF
                if (a == 0) { out[idx] = 0; continue }
                val xm = (x - 1).coerceAtLeast(0); val xp = (x + 1).coerceAtMost(w - 1)
                fun lum(p: Int) = 0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)
                val edge = hypot(lum(smoothPx[y * w + xp]) - lum(smoothPx[y * w + xm]), lum(smoothPx[yp * w + x]) - lum(smoothPx[ym * w + x]))
                // Soft watercolor pigment pooling at brush edges + gentle saturation lift
                Color.colorToHSV(c, hsv)
                hsv[1] = (hsv[1] * (1.05f + strengthFrac * 0.28f)).coerceIn(0f, 1f)
                hsv[2] = (hsv[2] - (edge / 255f) * 0.18f * strengthFrac).coerceIn(0.05f, 1f)
                out[idx] = Color.HSVToColor(a, hsv)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyNeonGlow(bmp: Bitmap, glowFrac: Float, hueFrac: Float): Bitmap {
        val w = bmp.width; val h = bmp.height
        val srcPx = IntArray(w * h); bmp.getPixels(srcPx, 0, w, 0, 0, w, h)
        val edgeBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val edgePx = IntArray(w * h)
        val hueDeg1 = (hueFrac * 360f) % 360f
        val hueDeg2 = (hueDeg1 + 145f) % 360f
        val c1 = Color.HSVToColor(floatArrayOf(hueDeg1, 0.96f, 1f))
        val c2 = Color.HSVToColor(floatArrayOf(hueDeg2, 0.96f, 1f))

        for (y in 0 until h) {
            val ym = (y - 1).coerceAtLeast(0); val yp = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val idx = y * w + x
                val xm = (x - 1).coerceAtLeast(0); val xp = (x + 1).coerceAtMost(w - 1)
                fun sig(p: Int): Float {
                    val pa = (p ushr 24) and 0xFF
                    val l = 0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)
                    return l * 0.7f + pa * 0.3f
                }
                val mag = hypot(sig(srcPx[y * w + xp]) - sig(srcPx[y * w + xm]), sig(srcPx[yp * w + x]) - sig(srcPx[ym * w + x]))
                val intensity = ((mag - 10f) / 70f).coerceIn(0f, 1f)
                if (intensity > 0.05f) {
                    val mix = ((x.toFloat() / w) + (y.toFloat() / h)) * 0.5f
                    val nr = (((c1 shr 16) and 0xFF) * (1f - mix) + ((c2 shr 16) and 0xFF) * mix).roundToInt()
                    val ng = (((c1 shr 8) and 0xFF) * (1f - mix) + ((c2 shr 8) and 0xFF) * mix).roundToInt()
                    val nb = ((c1 and 0xFF) * (1f - mix) + (c2 and 0xFF) * mix).roundToInt()
                    val ea = (intensity * 255f).roundToInt().coerceIn(0, 255)
                    edgePx[idx] = (ea shl 24) or (nr shl 16) or (ng shl 8) or nb
                }
            }
        }
        edgeBmp.setPixels(edgePx, 0, w, 0, 0, w, h)
        val bloomK = (5 + glowFrac * 18f).roundToInt() * 2 + 1
        val bloom = cvGaussian(edgeBmp, bloomK)
        val bloomPx = IntArray(w * h); bloom.getPixels(bloomPx, 0, w, 0, 0, w, h)
        edgeBmp.recycle()
        if (bloom !== edgeBmp && !bloom.isRecycled) bloom.recycle()

        val out = IntArray(w * h)
        val bloomBoost = 0.75f + glowFrac * 1.45f
        for (i in out.indices) {
            val s = srcPx[i]
            val sa = (s ushr 24) and 0xFF
            val ep = edgePx[i]; val ea = (ep ushr 24) and 0xFF
            val bp = bloomPx[i]; val ba = (bp ushr 24) and 0xFF
            val outA = maxOf(sa, minOf(255, (ba * 1.15f).roundToInt()))
            if (outA == 0) { out[i] = 0; continue }
            val sFrac = sa / 255f
            val baseR = ((s shr 16) and 0xFF) * sFrac * 0.22f
            val baseG = ((s shr 8) and 0xFF) * sFrac * 0.22f
            val baseB = (s and 0xFF) * sFrac * 0.22f
            val eFrac = ea / 255f
            val r = (baseR + ((ep shr 16) and 0xFF) * eFrac + ((bp shr 16) and 0xFF) * bloomBoost).roundToInt().coerceIn(0, 255)
            val g = (baseG + ((ep shr 8) and 0xFF) * eFrac + ((bp shr 8) and 0xFF) * bloomBoost).roundToInt().coerceIn(0, 255)
            val b = (baseB + (ep and 0xFF) * eFrac + (bp and 0xFF) * bloomBoost).roundToInt().coerceIn(0, 255)
            out[i] = (outA shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPixelArt(bmp: Bitmap, blockFrac: Float, paletteFrac: Float): Bitmap {
        val w = bmp.width; val h = bmp.height
        val block = (4 + blockFrac * 24f).roundToInt().coerceIn(4, 32)
        val levels = (3 + paletteFrac * 13f).roundToInt().coerceIn(3, 16)
        val step = 256 / levels
        val src = IntArray(w * h); bmp.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)
        var by = 0
        while (by < h) {
            val y1 = minOf(h, by + block)
            var bx = 0
            while (bx < w) {
                val x1 = minOf(w, bx + block)
                var sr = 0; var sg = 0; var sb = 0; var sa = 0; var cnt = 0
                for (yy in by until y1) {
                    for (xx in bx until x1) {
                        val c = src[yy * w + xx]
                        val a = (c ushr 24) and 0xFF
                        sa += a
                        if (a > 0) {
                            sr += (c shr 16) and 0xFF; sg += (c shr 8) and 0xFF; sb += c and 0xFF; cnt++
                        }
                    }
                }
                val tot = (y1 - by) * (x1 - bx)
                val avgA = if (tot > 0) (sa / tot) else 0
                val col = if (avgA < 96 || cnt == 0) 0 else {
                    val r = ((((sr / cnt) / step) * step) + step / 2).coerceIn(0, 255)
                    val g = ((((sg / cnt) / step) * step) + step / 2).coerceIn(0, 255)
                    val b = ((((sb / cnt) / step) * step) + step / 2).coerceIn(0, 255)
                    (255 shl 24) or (r shl 16) or (g shl 8) or b
                }
                for (yy in by until y1) {
                    for (xx in bx until x1) {
                        out[yy * w + xx] = col
                    }
                }
                bx += block
            }
            by += block
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyDuotone(bmp: Bitmap, paletteFrac: Float, intensityFrac: Float): Bitmap {
        val palettes = arrayOf(
            0xFF1E1B4B.toInt() to 0xFF38BDF8.toInt(), // Deep Indigo -> Electric Cyan
            0xFF4C0519.toInt() to 0xFFFBBF24.toInt(), // Crimson -> Gold
            0xFF064E3B.toInt() to 0xFF6EE7B7.toInt(), // Forest -> Mint
            0xFF3B0764.toInt() to 0xFFF472B6.toInt(), // Violet -> Pink
            0xFF0F172A.toInt() to 0xFFFB7185.toInt(), // Midnight -> Coral
            0xFF27272A.toInt() to 0xFFFDE047.toInt()  // Charcoal -> Canary
        )
        val idxP = (paletteFrac * (palettes.size - 1)).roundToInt().coerceIn(0, palettes.lastIndex)
        val (shadowCol, hiCol) = palettes[idxP]
        val sR = (shadowCol shr 16) and 0xFF; val sG = (shadowCol shr 8) and 0xFF; val sB = shadowCol and 0xFF
        val hR = (hiCol shr 16) and 0xFF; val hG = (hiCol shr 8) and 0xFF; val hB = hiCol and 0xFF

        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
        val mixAmt = intensityFrac.coerceIn(0f, 1f)
        for (i in px.indices) {
            val c = px[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) continue
            val r0 = (c shr 16) and 0xFF; val g0 = (c shr 8) and 0xFF; val b0 = c and 0xFF
            val t = ((0.299f * r0 + 0.587f * g0 + 0.114f * b0) / 255f).coerceIn(0f, 1f)
            val dr = sR + (hR - sR) * t
            val dg = sG + (hG - sG) * t
            val db = sB + (hB - sB) * t
            val r = (r0 * (1f - mixAmt) + dr * mixAmt).roundToInt().coerceIn(0, 255)
            val g = (g0 * (1f - mixAmt) + dg * mixAmt).roundToInt().coerceIn(0, 255)
            val b = (b0 * (1f - mixAmt) + db * mixAmt).roundToInt().coerceIn(0, 255)
            px[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    // ==================== GLASS & LIQUID REAL-TIME REFRACTION SUITE ====================

    /**
     * Real-time 60fps Glass & Liquid filter writer for interactive drag/scale/rotate.
     * Reuses thread-local scratch pixel buffers and writes directly into caller-provided `outBitmap`.
     */
    fun applyGlassLiquidLiveFastInto(
        shapeSource: Bitmap,
        backdropSnapshot: Bitmap,
        outBitmap: Bitmap,
        config: PhotoshopFilterConfig
    ) {
        if (backdropSnapshot.isRecycled || shapeSource.isRecycled || outBitmap.isRecycled) return
        val w = shapeSource.width
        val h = shapeSource.height
        if (w < 2 || h < 2 || outBitmap.width < w || outBitmap.height < h || backdropSnapshot.width < w || backdropSnapshot.height < h) return
        if (config.material3d.enabled && config.material3d.material.usesBackdropRefraction()) {
            val rendered = MetalGlass3DEngine.applyMaterial3D(shapeSource, backdropSnapshot, config.material3d, config.tintColor, config.tintOpacity)
            if (!rendered.isRecycled) {
                val c = Canvas(outBitmap)
                outBitmap.eraseColor(Color.TRANSPARENT)
                c.drawBitmap(rendered, null, android.graphics.Rect(0, 0, w, h), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                if (rendered !== shapeSource) rendered.recycle()
            }
            return
        }
        val activeEntry = config.resolvedStack().lastOrNull {
            it.filterType.category == org.lumalab.app.model.FilterCategory.GLASS_LIQUID ||
                it.filterType == PhotoshopFilterType.GLASS_3D_CRYSTAL ||
                it.filterType == PhotoshopFilterType.GLASS_3D_HOLO_PRISM ||
                it.filterType == PhotoshopFilterType.GLASS_3D_FROSTED_ICE ||
                it.filterType == PhotoshopFilterType.GLASS_3D_TINTED_GLOSS
        } ?: return
        val effCfg = config.copy(
            filterType = activeEntry.filterType,
            param1 = activeEntry.param1,
            param2 = activeEntry.param2,
            param3 = activeEntry.param3,
            param4 = activeEntry.param4,
            angleDeg = activeEntry.angleDeg,
            scaleVal = activeEntry.scaleVal,
            tintColor = activeEntry.tintColor,
            tintOpacity = activeEntry.tintOpacity
        )
        if (activeEntry.filterType == PhotoshopFilterType.GLASS_3D_CRYSTAL ||
            activeEntry.filterType == PhotoshopFilterType.GLASS_3D_HOLO_PRISM ||
            activeEntry.filterType == PhotoshopFilterType.GLASS_3D_FROSTED_ICE ||
            activeEntry.filterType == PhotoshopFilterType.GLASS_3D_TINTED_GLOSS
        ) {
            val rendered = MetalGlass3DEngine.apply(shapeSource, backdropSnapshot, activeEntry.filterType, effCfg)
            if (!rendered.isRecycled) {
                val c = Canvas(outBitmap)
                outBitmap.eraseColor(Color.TRANSPARENT)
                c.drawBitmap(rendered, null, android.graphics.Rect(0, 0, w, h), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                if (rendered !== shapeSource) rendered.recycle()
            }
            return
        }
        val frostPx = (effCfg.param2 * (minOf(w, h) / 480f).coerceIn(0.35f, 1f)).coerceIn(0f, 45f)
        val frostedBg = if (frostPx > 1f) {
            val k = (frostPx * 0.55f).roundToInt().coerceIn(1, 18) * 2 + 1
            cvGaussian(backdropSnapshot, k, maxOf(1.0, frostPx * 0.25))
        } else {
            backdropSnapshot
        }
        val scratch = liveGlassScratch.get() ?: LiveGlassScratch().also { liveGlassScratch.set(it) }
        scratch.ensureCapacity(w * h)
        frostedBg.getPixels(scratch.bgPx, 0, w, 0, 0, w, h)
        if (frostedBg !== backdropSnapshot && !frostedBg.isRecycled) frostedBg.recycle()
        shapeSource.getPixels(scratch.shapePx, 0, w, 0, 0, w, h)
        renderGlassPixelsInto(w, h, scratch.bgPx, scratch.shapePx, scratch.outPx, activeEntry.filterType, effCfg)
        outBitmap.setPixels(scratch.outPx, 0, w, 0, 0, w, h)
    }

    private fun applyGlassLiquidEffect(
        shapeSource: Bitmap,
        backdropSnapshot: Bitmap?,
        type: PhotoshopFilterType,
        cfg: PhotoshopFilterConfig
    ): Bitmap {
        if (shapeSource.isRecycled || shapeSource.width < 2 || shapeSource.height < 2) {
            return shapeSource.copy(Bitmap.Config.ARGB_8888, true)
        }
        val w = shapeSource.width
        val h = shapeSource.height
        val frostPx = cfg.param2.coerceIn(0f, 100f)

        // Use real underlying backdrop if provided, otherwise self-refract layer
        val baseBgRaw = if (backdropSnapshot != null && !backdropSnapshot.isRecycled) {
            if (backdropSnapshot.width != w || backdropSnapshot.height != h) {
                Bitmap.createScaledBitmap(backdropSnapshot, w, h, true)
            } else backdropSnapshot.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            shapeSource.copy(Bitmap.Config.ARGB_8888, true)
        }

        // Apply Gaussian frost blur according to frostPx (0..100 px)
        val frostedBg = if (frostPx > 1f) {
            val k = (frostPx * 0.55f).roundToInt().coerceIn(1, 36) * 2 + 1
            cvGaussian(baseBgRaw, k, maxOf(1.0, frostPx * 0.25))
        } else {
            baseBgRaw
        }
        if (frostedBg !== baseBgRaw && !baseBgRaw.isRecycled) baseBgRaw.recycle()

        val scratch = liveGlassScratch.get() ?: LiveGlassScratch()
        scratch.ensureCapacity(w * h)
        frostedBg.getPixels(scratch.bgPx, 0, w, 0, 0, w, h)
        if (!frostedBg.isRecycled) frostedBg.recycle()
        shapeSource.getPixels(scratch.shapePx, 0, w, 0, 0, w, h)

        renderGlassPixelsInto(w, h, scratch.bgPx, scratch.shapePx, scratch.outPx, type, cfg)
        val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBmp.setPixels(scratch.outPx, 0, w, 0, 0, w, h)
        return outBmp
    }

    private fun renderGlassPixelsInto(
        w: Int,
        h: Int,
        bgPx: IntArray,
        shapePx: IntArray,
        outPx: IntArray,
        type: PhotoshopFilterType,
        cfg: PhotoshopFilterConfig
    ) {
        val refr = (cfg.param1 / 100f).coerceIn(0f, 1f)
        val gloss = (cfg.param3 / 100f).coerceIn(0f, 1f)
        val disp = (cfg.param4 / 100f).coerceIn(0f, 1f)
        val tintOp = (cfg.tintOpacity / 100f).coerceIn(0f, 1f)
        val scale = cfg.scaleVal.coerceIn(1f, 100f)
        val radAng = Math.toRadians(cfg.angleDeg.toDouble())
        val cosA = cos(radAng).toFloat()
        val sinA = sin(radAng).toFloat()

        val tintR = (cfg.tintColor shr 16) and 0xFF
        val tintG = (cfg.tintColor shr 8) and 0xFF
        val tintB = cfg.tintColor and 0xFF

        fun sampleBilinear(sx: Float, sy: Float, chShift: Int): Int {
            val x0 = sx.toInt().coerceIn(0, w - 1)
            val y0 = sy.toInt().coerceIn(0, h - 1)
            val x1 = (x0 + 1).coerceIn(0, w - 1)
            val y1 = (y0 + 1).coerceIn(0, h - 1)
            val fx = (sx - x0).coerceIn(0f, 1f)
            val fy = (sy - y0).coerceIn(0f, 1f)
            val p00 = (bgPx[y0 * w + x0] shr chShift) and 0xFF
            val p10 = (bgPx[y0 * w + x1] shr chShift) and 0xFF
            val p01 = (bgPx[y1 * w + x0] shr chShift) and 0xFF
            val p11 = (bgPx[y1 * w + x1] shr chShift) and 0xFF
            val top = p00 + (p10 - p00) * fx
            val bot = p01 + (p11 - p01) * fx
            return (top + (bot - top) * fy).roundToInt().coerceIn(0, 255)
        }

        // Precompute raindrop bubbles deterministically if RAINDROP_GLASS
        val dropCount = if (type == PhotoshopFilterType.RAINDROP_GLASS) (14 + (scale * 0.85f).roundToInt()) else 0
        val dropCx = FloatArray(dropCount)
        val dropCy = FloatArray(dropCount)
        val dropR = FloatArray(dropCount)
        if (dropCount > 0) {
            val rng = Random(9182)
            val baseR = minOf(w, h) * (0.015f + (100f - scale) * 0.00045f)
            for (d in 0 until dropCount) {
                dropCx[d] = rng.nextFloat() * w
                dropCy[d] = rng.nextFloat() * h
                dropR[d] = baseR * (0.55f + rng.nextFloat() * 1.15f)
            }
        }

        val cx = w * 0.5f
        val cy = h * 0.5f
        val grainRng = Random(3141)

        for (y in 0 until h) {
            val ny = (y - cy) / (h * 0.5f).coerceAtLeast(1f)
            for (x in 0 until w) {
                val i = y * w + x
                val maskA = (shapePx[i] ushr 24) and 0xFF
                if (maskA == 0) {
                    outPx[i] = 0
                    continue
                }
                val nx = (x - cx) / (w * 0.5f).coerceAtLeast(1f)
                var dx = 0f
                var dy = 0f
                var specBoost = 0f
                var grainOffset = 0f

                when (type) {
                    PhotoshopFilterType.LIQUID_GLASS -> {
                        val radial = hypot(nx, ny).coerceIn(0f, 1.4f)
                        val edgeFactor = radial.pow(2.4f)
                        val lensAmp = refr * minOf(w, h) * 0.065f
                        dx = -nx * edgeFactor * lensAmp
                        dy = -ny * edgeFactor * lensAmp
                        // Fresnel glossy rim highlight on top-left & bottom-right edges
                        val fresnel = (radial - 0.62f).coerceIn(0f, 1f) * (1f - (nx * cosA + ny * sinA) * 0.35f)
                        specBoost = fresnel * gloss * 145f
                    }
                    PhotoshopFilterType.BEVELED_GLASS_CARD -> {
                        // 3D Beveled Liquid Glass Card: rounded-rect SDF bevel + specular rim + prism edge
                        val rad = (0.18f + (scale / 100f) * 0.32f).coerceIn(0.12f, 0.5f)
                        val qx = abs(nx) - (1f - rad)
                        val qy = abs(ny) - (1f - rad)
                        val sd = hypot(maxOf(qx, 0f), maxOf(qy, 0f)) + minOf(maxOf(qx, qy), 0f) - rad
                        val bevelWidth = 0.22f
                        val rim = (1f - (abs(sd) / bevelWidth).coerceIn(0f, 1f))
                        val bevelAmp = refr * minOf(w, h) * 0.048f * rim
                        dx = -nx * bevelAmp
                        dy = -ny * bevelAmp
                        // Crisp top-left / bottom-right 3D bevel highlight
                        val dirLight = (-nx * 0.6f - ny * 0.8f).coerceIn(-0.4f, 1f)
                        specBoost = (rim * rim) * (0.45f + dirLight * 0.75f) * gloss * 165f
                    }
                    PhotoshopFilterType.FROSTED_GLASS -> {
                        val j = refr * 10f
                        dx = (grainRng.nextFloat() - 0.5f) * j
                        dy = (grainRng.nextFloat() - 0.5f) * j
                        grainOffset = (grainRng.nextFloat() - 0.5f) * 14f
                        val bevel = ((1f - (y.toFloat() / h)).pow(3f)) * 0.7f
                        specBoost = bevel * gloss * 85f
                    }
                    PhotoshopFilterType.CLEAR_CRYSTAL_GLASS -> {
                        val r2 = (nx * nx + ny * ny).coerceIn(0f, 2f)
                        val mag = refr * minOf(w, h) * 0.055f
                        dx = -nx * r2 * mag
                        dy = -ny * r2 * mag
                        val streak = abs((nx * cosA + ny * sinA) - 0.25f)
                        specBoost = exp(-streak * 18f) * gloss * 140f
                    }
                    PhotoshopFilterType.RIBBED_FLUTED_GLASS -> {
                        val freq = (4f + scale * 0.65f)
                        val u = ((x * cosA + y * sinA) / minOf(w, h)) * freq * 2f * Math.PI.toFloat()
                        val fluteShift = sin(u) * refr * (minOf(w, h) * 0.038f)
                        dx = cosA * fluteShift
                        dy = sinA * fluteShift
                        specBoost = cos(u).coerceAtLeast(0f).pow(3f) * gloss * 95f
                    }
                    PhotoshopFilterType.WATER_RIPPLE_GLASS -> {
                        val rx = x * cosA + y * sinA
                        val ry = -x * sinA + y * cosA
                        val freq = (0.025f + scale * 0.0022f)
                        val w1 = sin(rx * freq)
                        val w2 = cos(ry * freq * 0.9f + hypot(nx, ny) * 8f)
                        val amp = refr * minOf(w, h) * 0.042f
                        dx = (w1 + w2 * 0.6f) * amp
                        dy = (cos(rx * freq) - sin(ry * freq)) * amp * 0.75f
                        specBoost = ((w1 * w2 + 1f) * 0.5f).pow(3f) * gloss * 110f
                    }
                    PhotoshopFilterType.LIQUID_MELT_GLASS -> {
                        val f = 0.012f + scale * 0.0014f
                        val m1 = sin(x * f + cos(y * f * 1.3f) * 2.2f)
                        val m2 = cos(y * f - sin(x * f * 1.1f) * 2.0f)
                        val amp = refr * minOf(w, h) * 0.075f
                        dx = m1 * amp
                        dy = m2 * amp
                        specBoost = (abs(m1 - m2) * 0.5f).pow(2f) * gloss * 125f
                    }
                    PhotoshopFilterType.RAINDROP_GLASS -> {
                        var hitDrop = false
                        for (d in 0 until dropCount) {
                            val ddx = x - dropCx[d]
                            val ddy = y - dropCy[d]
                            val r = dropR[d]
                            val d2 = ddx * ddx + ddy * ddy
                            if (d2 < r * r) {
                                val dist = sqrt(d2) / r
                                val dome = sqrt((1f - dist * dist).coerceAtLeast(0f))
                                dx = -ddx * dome * (0.45f + refr * 0.85f)
                                dy = -ddy * dome * (0.45f + refr * 0.85f)
                                val hlDist = hypot(ddx + r * 0.3f, ddy + r * 0.3f)
                                if (hlDist < r * 0.35f) {
                                    specBoost = (1f - hlDist / (r * 0.35f)) * gloss * 185f
                                }
                                hitDrop = true
                                break
                            }
                        }
                        if (!hitDrop) {
                            grainOffset = (grainRng.nextFloat() - 0.5f) * 10f
                        }
                    }
                    PhotoshopFilterType.MOSAIC_FACET_GLASS -> {
                        val cell = (8f + (100f - scale) * 0.7f).coerceIn(6f, 80f)
                        val cxCell = floor(x / cell)
                        val cyCell = floor(y / cell)
                        val hVal = sin(cxCell * 12.9898f + cyCell * 78.233f) * 43758.5453f
                        val fracX = (hVal - floor(hVal)) - 0.5f
                        val hVal2 = cos(cxCell * 39.346f + cyCell * 11.135f) * 24634.6345f
                        val fracY = (hVal2 - floor(hVal2)) - 0.5f
                        val amp = refr * cell * 1.45f
                        dx = fracX * amp
                        dy = fracY * amp
                        val edgeX = minOf(x % cell, cell - (x % cell))
                        val edgeY = minOf(y % cell, cell - (y % cell))
                        if (edgeX < 1.8f || edgeY < 1.8f) {
                            specBoost = gloss * 95f
                        }
                    }
                    else -> Unit
                }

                val dispPx = disp * (2f + hypot(dx, dy) * 0.25f)
                val sx = (x + dx).coerceIn(0f, (w - 1).toFloat())
                val sy = (y + dy).coerceIn(0f, (h - 1).toFloat())

                val rr = sampleBilinear((sx + cosA * dispPx).coerceIn(0f, (w - 1).toFloat()), (sy + sinA * dispPx).coerceIn(0f, (h - 1).toFloat()), 16)
                val gg = sampleBilinear(sx, sy, 8)
                val bb = sampleBilinear((sx - cosA * dispPx).coerceIn(0f, (w - 1).toFloat()), (sy - sinA * dispPx).coerceIn(0f, (h - 1).toFloat()), 0)

                val mr = (rr * (1f - tintOp) + tintR * tintOp + specBoost + grainOffset).roundToInt().coerceIn(0, 255)
                val mg = (gg * (1f - tintOp) + tintG * tintOp + specBoost + grainOffset).roundToInt().coerceIn(0, 255)
                val mb = (bb * (1f - tintOp) + tintB * tintOp + specBoost + grainOffset).roundToInt().coerceIn(0, 255)

                outPx[i] = (maskA shl 24) or (mr shl 16) or (mg shl 8) or mb
            }
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun createLiquidGlassAgslShader(
        srcBitmap: Bitmap,
        mode: Int,
        refraction: Float,
        dispersion: Float,
        gloss: Float,
        scale: Float,
        angleDeg: Float
    ): RuntimeShader? = runCatching {
        val shader = RuntimeShader(
            """
            uniform shader uImage;
            uniform float2 uRes;
            uniform int uMode;
            uniform float uRefr;
            uniform float uDisp;
            uniform float uGloss;
            uniform float uScale;
            uniform float uAngle;
            half4 main(float2 p) {
                float2 uv = (p / max(uRes, float2(1.0))) * 2.0 - 1.0;
                float2 d = float2(0.0);
                float spec = 0.0;
                if (uMode == 0) {
                    float r = length(uv);
                    float e = pow(clamp(r, 0.0, 1.4), 2.4);
                    d = -uv * e * uRefr * min(uRes.x, uRes.y) * 0.06;
                    spec = clamp(r - 0.62, 0.0, 1.0) * uGloss * 0.55;
                } else if (uMode == 1) {
                    float rad = 0.24;
                    float2 q = abs(uv) - (1.0 - rad);
                    float sd = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - rad;
                    float rim = 1.0 - clamp(abs(sd) / 0.22, 0.0, 1.0);
                    d = -uv * rim * uRefr * min(uRes.x, uRes.y) * 0.045;
                    spec = rim * rim * uGloss * 0.62;
                } else {
                    float ca = cos(uAngle);
                    float sa = sin(uAngle);
                    float u = ((p.x * ca + p.y * sa) / max(min(uRes.x, uRes.y), 1.0)) * (4.0 + uScale * 0.65) * 6.28318;
                    float sh = sin(u) * uRefr * min(uRes.x, uRes.y) * 0.036;
                    d = float2(ca * sh, sa * sh);
                    spec = pow(max(cos(u), 0.0), 3.0) * uGloss * 0.38;
                }
                float2 s = clamp(p + d, float2(0.0), uRes - float2(1.0));
                float dp = uDisp * (2.0 + length(d) * 0.25);
                half rC = uImage.eval(clamp(s + float2(dp, 0.0), float2(0.0), uRes - 1.0)).r;
                half gC = uImage.eval(s).g;
                half bC = uImage.eval(clamp(s - float2(dp, 0.0), float2(0.0), uRes - 1.0)).b;
                half aC = uImage.eval(s).a;
                return half4(clamp(half3(rC, gC, bC) + half3(spec), 0.0, 1.0), aC);
            }
            """.trimIndent()
        )
        val bmpShader = BitmapShader(srcBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setInputShader("uImage", bmpShader)
        shader.setFloatUniform("uRes", srcBitmap.width.toFloat(), srcBitmap.height.toFloat())
        shader.setIntUniform("uMode", mode)
        shader.setFloatUniform("uRefr", refraction)
        shader.setFloatUniform("uDisp", dispersion)
        shader.setFloatUniform("uGloss", gloss)
        shader.setFloatUniform("uScale", scale)
        shader.setFloatUniform("uAngle", Math.toRadians(angleDeg.toDouble()).toFloat())
        shader
    }.getOrNull()

    private fun blendBitmaps(base: Bitmap, filtered: Bitmap, mixFrac: Float): Bitmap {
        val m = mixFrac.coerceIn(0f, 1f)
        if (m >= 0.995f) return filtered
        if (m <= 0.005f) {
            if (filtered !== base && !filtered.isRecycled) filtered.recycle()
            return base.copy(Bitmap.Config.ARGB_8888, true)
        }
        val out = base.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (m * 255f).roundToInt().coerceIn(0, 255)
        }
        c.drawBitmap(filtered, null, RectF(0f, 0f, base.width.toFloat(), base.height.toFloat()), p)
        if (filtered !== base && !filtered.isRecycled) filtered.recycle()
        return out
    }

    private fun applyColorToneFx(
        bmp: Bitmap,
        exposure: Float = 0f,
        contrast: Float = 0f,
        highlights: Float = 0f,
        shadows: Float = 0f,
        temp: Float = 0f,
        tint: Float = 0f,
        vibrance: Float = 0f,
        sat: Float = 0f,
        hueDeg: Float = 0f,
        mixFrac: Float = 1f
    ): Bitmap {
        val adj = org.lumalab.app.model.ProAdjustments(
            exposure = exposure,
            contrast = contrast,
            highlights = highlights,
            shadows = shadows,
            temperature = temp,
            tint = tint,
            vibrance = vibrance,
            saturation = sat,
            hue = hueDeg
        )
        val res = ProAdjustmentEngine.applyAdjustments(bmp, adj, maxOf(bmp.width, bmp.height))
        return blendBitmaps(bmp, res, mixFrac)
    }

    private fun applyChromaticShift(bmp: Bitmap, shiftPx: Float, angleDeg: Float): Bitmap {
        val w = bmp.width; val h = bmp.height
        val src = IntArray(w * h); bmp.getPixels(src, 0, w, 0, 0, w, h)
        val dst = IntArray(w * h)
        val rad = Math.toRadians(angleDeg.toDouble())
        val dx = (cos(rad) * shiftPx * 0.45f).roundToInt()
        val dy = (sin(rad) * shiftPx * 0.45f).roundToInt()
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                val a = (src[i] ushr 24) and 0xFF
                if (a == 0) continue
                val rx = (x + dx).coerceIn(0, w - 1)
                val ry = (y + dy).coerceIn(0, h - 1)
                val bx = (x - dx).coerceIn(0, w - 1)
                val by = (y - dy).coerceIn(0, h - 1)
                val r = (src[ry * w + rx] shr 16) and 0xFF
                val g = (src[i] shr 8) and 0xFF
                val b = src[by * w + bx] and 0xFF
                dst[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(dst, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyGlowFx(bmp: Bitmap, radiusPx: Float, intensityPct: Float): Bitmap {
        val k = (radiusPx * 0.6f).roundToInt().coerceIn(2, 42) * 2 + 1
        val blur = cvGaussian(bmp, k, maxOf(2.0, radiusPx * 0.35))
        val out = bmp.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = ((intensityPct / 100f) * 220f).roundToInt().coerceIn(0, 255)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
        c.drawBitmap(blur, 0f, 0f, p)
        if (!blur.isRecycled) blur.recycle()
        return out
    }

    private fun applyVignetteFx(bmp: Bitmap, amountFrac: Float, featherFrac: Float): Bitmap {
        val out = bmp.copy(Bitmap.Config.ARGB_8888, true)
        if (amountFrac <= 0.005f) return out
        val w = out.width.toFloat(); val h = out.height.toFloat()
        val cx = w / 2f; val cy = h / 2f
        val maxR = hypot(cx, cy).coerceAtLeast(1f)
        val featherStart = (0.78f - featherFrac * 0.48f).coerceIn(0.15f, 0.85f)
        val edgeAlpha = (amountFrac * 240f).roundToInt().coerceIn(0, 245)
        val shader = RadialGradient(
            cx, cy, maxR,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(edgeAlpha, 0, 0, 0)),
            floatArrayOf(0f, featherStart, 1f),
            Shader.TileMode.CLAMP
        )
        Canvas(out).drawRect(
            0f,
            0f,
            w,
            h,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.shader = shader
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
        )
        return out
    }

    private fun downscale(bitmap: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (maxSide <= maxDim) return bitmap
        val r = maxDim.toFloat() / maxSide.toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * r).roundToInt().coerceAtLeast(16),
            (bitmap.height * r).roundToInt().coerceAtLeast(16),
            true
        )
    }
}
