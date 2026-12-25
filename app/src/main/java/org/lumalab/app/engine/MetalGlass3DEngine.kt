package org.lumalab.app.engine

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.TextPaint
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.lumalab.app.model.Material3DCategory
import org.lumalab.app.model.Material3DConfig
import org.lumalab.app.model.Material3DType
import org.lumalab.app.model.PhotoshopFilterConfig
import org.lumalab.app.model.PhotoshopFilterType
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.*

/**
 * A-to-Z Procedural 3D Material & Texture Studio (71 distinct procedural 3D styles across 10 families).
 *
 * Zero external bitmap bloat: all surfaces (metals, glitter, wood rings, leaf veins, moss,
 * granite/marble, volcanic magma, glass refraction, diamond crystal facets, foil balloons,
 * billowy clouds, plush fur, stitched leather, carbon fiber, neon chrome, paper/concrete)
 * are synthesized mathematically from Euclidean alpha-SDF heightmaps, noise/FBM/Worley cellular fields,
 * 3D block extrusion, contact shadow, and optional API 33+ AGSL GPU sheen finish.
 */
object MetalGlass3DEngine {

    private enum class ProfileKind {
        CHISEL,
        INFLATED_DOME,
        FACETED_CRYSTAL,
        CARVED_ORGANIC,
        SMOOTH_SCULPT
    }

    private data class EnvStop(val pos: Float, val r: Float, val g: Float, val b: Float)

    private fun stop(pos: Float, hex: Int) = EnvStop(
        pos = pos,
        r = ((hex ushr 16) and 0xFF) / 255f,
        g = ((hex ushr 8) and 0xFF) / 255f,
        b = (hex and 0xFF) / 255f
    )

    private val RAMPS: Map<Material3DType, List<EnvStop>> = mapOf(
        Material3DType.GOLD_24K to listOf(
            stop(0.00f, 0x2B1903), stop(0.18f, 0x8A5A12), stop(0.36f, 0xD49B27),
            stop(0.50f, 0xFFE37E), stop(0.64f, 0xFFF6C4), stop(0.78f, 0xC6891B),
            stop(0.90f, 0x5B3706), stop(1.00f, 0xF5CA5C)
        ),
        Material3DType.GOLD_GLITTER to listOf(
            stop(0.00f, 0x422605), stop(0.24f, 0xB87E1A), stop(0.50f, 0xFFD966),
            stop(0.70f, 0xFFF7CE), stop(0.88f, 0xD29622), stop(1.00f, 0xFFEB99)
        ),
        Material3DType.GOLD_ROYAL_BEVEL to listOf(
            stop(0.00f, 0x1A0F02), stop(0.22f, 0x6D450B), stop(0.45f, 0xDFAA34),
            stop(0.52f, 0xFFFFFF), stop(0.60f, 0xF6C958), stop(0.82f, 0x4A2B04),
            stop(1.00f, 0xD8A22C)
        ),
        Material3DType.GOLD_MOLTEN to listOf(
            stop(0.00f, 0x3C1E04), stop(0.20f, 0xB86E10), stop(0.42f, 0xFFBB33),
            stop(0.55f, 0xFFF9D8), stop(0.70f, 0xE6971C), stop(0.86f, 0x6A3A06),
            stop(1.00f, 0xFFD972)
        ),
        Material3DType.ROSE_GOLD to listOf(
            stop(0.00f, 0x3D1819), stop(0.22f, 0x9E5754), stop(0.44f, 0xE8A095),
            stop(0.56f, 0xFFF0EC), stop(0.74f, 0xC9766D), stop(0.90f, 0x66302E),
            stop(1.00f, 0xF0B2A8)
        ),
        Material3DType.ANTIQUE_BRASS to listOf(
            stop(0.00f, 0x20190B), stop(0.25f, 0x685426), stop(0.48f, 0xB6974D),
            stop(0.60f, 0xE8D496), stop(0.78f, 0x826A30), stop(0.92f, 0x3E3112),
            stop(1.00f, 0xC2A358)
        ),
        Material3DType.CHROME_MIRROR to listOf(
            stop(0.00f, 0x131A26), stop(0.20f, 0x4B5C73), stop(0.38f, 0xB6C8DC),
            stop(0.48f, 0xFFFFFF), stop(0.53f, 0x1B2230), stop(0.66f, 0x9FB2C7),
            stop(0.85f, 0xDCE8F4), stop(1.00f, 0x566478)
        ),
        Material3DType.SILVER_BRUSHED to listOf(
            stop(0.00f, 0x2D333B), stop(0.26f, 0x7A838E), stop(0.50f, 0xD2D8DF),
            stop(0.62f, 0xF4F7FA), stop(0.80f, 0x929AA4), stop(1.00f, 0x4C545E)
        ),
        Material3DType.LIQUID_MERCURY to listOf(
            stop(0.00f, 0x0B0E14), stop(0.18f, 0x5A6678), stop(0.36f, 0xFFFFFF),
            stop(0.48f, 0x2A323E), stop(0.64f, 0xDCE5F0), stop(0.82f, 0x141820),
            stop(1.00f, 0xEDF3FA)
        ),
        Material3DType.DARK_TITANIUM to listOf(
            stop(0.00f, 0x111317), stop(0.24f, 0x363C46), stop(0.48f, 0x747E8C),
            stop(0.58f, 0xC6CFD9), stop(0.76f, 0x48505C), stop(0.92f, 0x1D2127),
            stop(1.00f, 0x8A94A3)
        ),
        Material3DType.ENGRAVED_SILVER to listOf(
            stop(0.00f, 0x1E2024), stop(0.22f, 0x5A5F68), stop(0.48f, 0xB9BFC8),
            stop(0.58f, 0xF2F4F7), stop(0.76f, 0x787E88), stop(0.92f, 0x34383F),
            stop(1.00f, 0xC8CDD5)
        ),
        Material3DType.PIANO_BLACK_3D to listOf(
            stop(0.00f, 0x050507), stop(0.35f, 0x121318), stop(0.52f, 0x272A33),
            stop(0.58f, 0xE5E9F0), stop(0.66f, 0x17181E), stop(1.00f, 0x0A0B0F)
        ),
        Material3DType.COPPER_BRONZE to listOf(
            stop(0.00f, 0x2C1108), stop(0.22f, 0x7B351C), stop(0.46f, 0xCE6A43),
            stop(0.58f, 0xFFB899), stop(0.76f, 0x9F4827), stop(1.00f, 0xDB7B52)
        ),
        Material3DType.ESPORTS_RED_CHROME to listOf(
            stop(0.00f, 0x240207), stop(0.22f, 0x8F0B1A), stop(0.45f, 0xE11D38),
            stop(0.54f, 0xFFE4E6), stop(0.66f, 0xB91C1C), stop(0.85f, 0x450A0A),
            stop(1.00f, 0xF43F5E)
        ),
        Material3DType.ESPORTS_BLUE_CHROME to listOf(
            stop(0.00f, 0x03112B), stop(0.22f, 0x0D47A1), stop(0.45f, 0x2563EB),
            stop(0.54f, 0xE0F2FE), stop(0.66f, 0x1D4ED8), stop(0.85f, 0x0B1E45),
            stop(1.00f, 0x38BDF8)
        ),
        Material3DType.NEON_CHROME_PINK_CYAN to listOf(
            stop(0.00f, 0x1A062E), stop(0.26f, 0x9333EA), stop(0.48f, 0xEC4899),
            stop(0.56f, 0xFFFFFF), stop(0.72f, 0x06B6D4), stop(0.90f, 0x22D3EE),
            stop(1.00f, 0xF472B6)
        ),
        Material3DType.TECH_BLUE_METALLIC to listOf(
            stop(0.00f, 0x081326), stop(0.26f, 0x1E3A8A), stop(0.50f, 0x3B82F6),
            stop(0.60f, 0xBAE6FD), stop(0.80f, 0x1D4ED8), stop(1.00f, 0x60A5FA)
        )
    )

    private fun sampleRamp(stops: List<EnvStop>, tRaw: Float): Int {
        val t = tRaw.coerceIn(0f, 1f)
        for (i in 0 until stops.size - 1) {
            val a = stops[i]
            val b = stops[i + 1]
            if (t <= b.pos) {
                val span = (b.pos - a.pos).coerceAtLeast(1e-4f)
                val f = ((t - a.pos) / span).coerceIn(0f, 1f)
                val r = ((a.r + (b.r - a.r) * f) * 255f).roundToInt().coerceIn(0, 255)
                val g = ((a.g + (b.g - a.g) * f) * 255f).roundToInt().coerceIn(0, 255)
                val bl = ((a.b + (b.b - a.b) * f) * 255f).roundToInt().coerceIn(0, 255)
                return (r shl 16) or (g shl 8) or bl
            }
        }
        val last = stops.last()
        return ((last.r * 255f).roundToInt().coerceIn(0, 255) shl 16) or
            ((last.g * 255f).roundToInt().coerceIn(0, 255) shl 8) or
            (last.b * 255f).roundToInt().coerceIn(0, 255)
    }

    fun is3DGlass(type: PhotoshopFilterType): Boolean =
        type == PhotoshopFilterType.GLASS_3D_CRYSTAL ||
            type == PhotoshopFilterType.GLASS_3D_HOLO_PRISM ||
            type == PhotoshopFilterType.GLASS_3D_FROSTED_ICE ||
            type == PhotoshopFilterType.GLASS_3D_TINTED_GLOSS

    private fun Float.finiteOr(default: Float): Float = if (isFinite()) this else default

    // ==================== PROCEDURAL NOISE TOOLKIT (ZERO ALLOCATION) ====================

    private fun hash2i(ix: Int, iy: Int): Float {
        var h = ix * 374761393 + iy * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return ((h and 0x7FFFFFFF) % 10007) / 10007f
    }

    private fun hash2iB(ix: Int, iy: Int): Float {
        var h = ix * 1274126177 + iy * 265443576
        h = (h xor (h ushr 15)) * 668265263
        h = h xor (h ushr 14)
        return ((h and 0x7FFFFFFF) % 10007) / 10007f
    }

    private fun valueNoise2D(x: Float, y: Float): Float {
        val xi = floor(x).toInt()
        val yi = floor(y).toInt()
        val xf = x - xi
        val yf = y - yi
        val u = xf * xf * (3f - 2f * xf)
        val v = yf * yf * (3f - 2f * yf)
        val a = hash2i(xi, yi)
        val b = hash2i(xi + 1, yi)
        val c = hash2i(xi, yi + 1)
        val d = hash2i(xi + 1, yi + 1)
        val top = a + (b - a) * u
        val bot = c + (d - c) * u
        return top + (bot - top) * v
    }

    private fun fbm2D(x: Float, y: Float, octaves: Int = 3): Float {
        var sum = 0f
        var amp = 0.5f
        var fx = x
        var fy = y
        var norm = 0f
        for (o in 0 until octaves) {
            sum += valueNoise2D(fx, fy) * amp
            norm += amp
            fx = fx * 2.03f + 17.3f
            fy = fy * 2.01f - 9.7f
            amp *= 0.5f
        }
        return if (norm > 0f) sum / norm else sum
    }

    /**
     * Fast cellular Worley noise packing:
     * low/mid packed? Returns FloatArray-free edge distance (F2 - F1), cell hash, and center offset via pack.
     * To keep zero GC per pixel, provide separate small helpers!
     */
    private fun worleyEdgeAndHash(x: Float, y: Float): Long {
        val xi = floor(x).toInt()
        val yi = floor(y).toInt()
        var d1 = 999f
        var d2 = 999f
        var bestCell = 0f
        var bestDx = 0f
        var bestDy = 0f
        for (dy in -1..1) {
            val cy = yi + dy
            for (dx in -1..1) {
                val cx = xi + dx
                val px = cx + 0.15f + 0.7f * hash2i(cx, cy)
                val py = cy + 0.15f + 0.7f * hash2iB(cx, cy)
                val vx = px - x
                val vy = py - y
                val dd = vx * vx + vy * vy
                if (dd < d1) {
                    d2 = d1
                    d1 = dd
                    bestCell = hash2i(cx + 31, cy - 17)
                    bestDx = vx
                    bestDy = vy
                } else if (dd < d2) {
                    d2 = dd
                }
            }
        }
        val edge = (sqrt(d2) - sqrt(d1)).coerceIn(0f, 1.5f)
        val eQ = (edge * 1000f).roundToInt().coerceIn(0, 65535)
        val cQ = (bestCell * 255f).roundToInt().coerceIn(0, 255)
        val nxQ = ((bestDx * 0.5f + 0.5f).coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        val nyQ = ((bestDy * 0.5f + 0.5f).coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        return (eQ.toLong() shl 24) or (cQ.toLong() shl 16) or (nxQ.toLong() shl 8) or nyQ.toLong()
    }

    private fun shiftHueRgb(r: Float, g: Float, b: Float, cosH: Float, sinH: Float): Int {
        // Fast YIQ / orthonormal RGB axis rotation around (1,1,1)/sqrt(3)
        val k = 1f / 3f
        val oneMinusCos = 1f - cosH
        val sqrtOneThirdSin = 0.57735027f * sinH
        val nr = r * (cosH + k * oneMinusCos) +
            g * (k * oneMinusCos - sqrtOneThirdSin) +
            b * (k * oneMinusCos + sqrtOneThirdSin)
        val ng = r * (k * oneMinusCos + sqrtOneThirdSin) +
            g * (cosH + k * oneMinusCos) +
            b * (k * oneMinusCos - sqrtOneThirdSin)
        val nb = r * (k * oneMinusCos - sqrtOneThirdSin) +
            g * (k * oneMinusCos + sqrtOneThirdSin) +
            b * (cosH + k * oneMinusCos)
        return (nr.roundToInt().coerceIn(0, 255) shl 16) or
            (ng.roundToInt().coerceIn(0, 255) shl 8) or
            nb.roundToInt().coerceIn(0, 255)
    }

    // ==================== BACKWARD COMPATIBILITY + UNIFIED ENTRYPOINTS ====================

    fun apply(
        source: Bitmap,
        backdropSnapshot: Bitmap?,
        type: PhotoshopFilterType,
        cfg: PhotoshopFilterConfig
    ): Bitmap {
        val matType = type.toMaterial3DType() ?: cfg.material3d.material
        val effMatCfg = if (cfg.material3d.enabled && type == PhotoshopFilterType.MATERIAL_3D) {
            cfg.material3d
        } else {
            Material3DConfig(
                enabled = true,
                material = matType,
                bevelDepth = cfg.param1.finiteOr(matType.defaultBevel),
                extrusionDepth = (cfg.param1.finiteOr(50f) * 0.65f).coerceIn(0f, 120f),
                glossShine = cfg.param2.finiteOr(matType.defaultGloss),
                textureScale = cfg.scaleVal.finiteOr(36f).let { if (it in 1f..100f) (it / 36f * 100f).coerceIn(25f, 300f) else matType.defaultScale },
                surfaceRoughness = cfg.param4.finiteOr(matType.defaultRoughness),
                lightAngle = cfg.angleDeg.finiteOr(45f),
                tintHueShift = if (cfg.tintOpacity > 2f && cfg.tintColor != Color.WHITE) {
                    val hsv = FloatArray(3)
                    Color.colorToHSV(cfg.tintColor, hsv)
                    ((hsv[0] - 45f + 540f) % 360f) - 180f
                } else 0f,
                preserveImageDetail = 22f
            )
        }
        return applyMaterial3D(source, backdropSnapshot, effMatCfg, cfg.tintColor, cfg.tintOpacity)
    }

    private fun profileOf(type: Material3DType): ProfileKind = when (type) {
        Material3DType.GOLD_24K,
        Material3DType.GOLD_GLITTER,
        Material3DType.GOLD_ROYAL_BEVEL,
        Material3DType.ROSE_GOLD,
        Material3DType.ANTIQUE_BRASS,
        Material3DType.CHROME_MIRROR,
        Material3DType.SILVER_BRUSHED,
        Material3DType.DARK_TITANIUM,
        Material3DType.ENGRAVED_SILVER,
        Material3DType.PIANO_BLACK_3D,
        Material3DType.COPPER_BRONZE,
        Material3DType.NEON_CHROME_PINK_CYAN,
        Material3DType.HOLOGRAPHIC_FOIL,
        Material3DType.MARBLE_BLACK_GOLD,
        Material3DType.GOLD_VEIN_ROCK,
        Material3DType.STONE_GRANITE,
        Material3DType.STONE_CLIFF_CARVED,
        Material3DType.ANCIENT_SANDSTONE,
        Material3DType.ESPORTS_RED_CHROME,
        Material3DType.ESPORTS_BLUE_CHROME,
        Material3DType.TECH_BLUE_METALLIC,
        Material3DType.OBSIDIAN_GOLD_RIM,
        Material3DType.PORCELAIN_GOLD_RIM,
        Material3DType.BRUTALIST_CONCRETE,
        Material3DType.TERRACOTTA_BRICK -> ProfileKind.CHISEL

        Material3DType.BALLOON_FOIL_PINK,
        Material3DType.BALLOON_PASTEL_BUBBLE,
        Material3DType.JELLY_GLOSSY_3D,
        Material3DType.SOFT_3D_CLAY,
        Material3DType.GLOSSY_GREEN_BUBBLE,
        Material3DType.WATER_SPLASH_LIQUID,
        Material3DType.HONEY_AMBER,
        Material3DType.GLOSSY_BERRY_FRUIT,
        Material3DType.FLUFFY_SKY_CLOUD -> ProfileKind.INFLATED_DOME

        Material3DType.CRYSTAL_AMETHYST_PURPLE,
        Material3DType.GEM_DIAMOND_FACET,
        Material3DType.GEM_EMERALD,
        Material3DType.GEM_RUBY,
        Material3DType.GLASS_3D_PRISM -> ProfileKind.FACETED_CRYSTAL

        Material3DType.WOOD_NATURAL_OAK,
        Material3DType.WOOD_DARK_WALNUT,
        Material3DType.WOOD_AGED_BARK,
        Material3DType.WOOD_POLISHED_MAHOGANY,
        Material3DType.WOOD_CHARRED,
        Material3DType.WOOD_BAMBOO,
        Material3DType.LEAF_TROPICAL_GREEN,
        Material3DType.MOSS_FOREST_STONE,
        Material3DType.GRASS_TURF,
        Material3DType.MOSSY_RUINS_GLOW,
        Material3DType.VOLCANIC_MAGMA_LAVA,
        Material3DType.BLAZING_FLAME,
        Material3DType.SCORCHED_IRON_EMBERS,
        Material3DType.RUSTED_METAL_BLOCK,
        Material3DType.NEON_MAGMA,
        Material3DType.PLUSH_PURPLE_FUR,
        Material3DType.VELVET_SUEDE,
        Material3DType.STITCHED_LEATHER,
        Material3DType.DENIM_WOVEN,
        Material3DType.KNITTED_WOOL -> ProfileKind.CARVED_ORGANIC

        else -> ProfileKind.SMOOTH_SCULPT
    }

    private val render3dScope = CoroutineScope(SupervisorJob() + DeviceTierManager.effectWorkerDispatcher)
    private val pending3dKeys = ConcurrentHashMap<String, String>()
    private val active3dJobs = ConcurrentHashMap<String, kotlinx.coroutines.Job>()
    private val renderGenerations = ConcurrentHashMap<String, AtomicLong>()

    private val material3dCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>((DeviceTierManager.effectCacheCapKb / 2).coerceIn(6 * 1024, 28 * 1024)) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int =
                (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    private val fast3dCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>((DeviceTierManager.effectCacheCapKb / 6).coerceIn(2048, 6144)) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int =
                (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    private val lastReady3d = ConcurrentHashMap<String, Bitmap>()
    private val lastReadyMaterial = ConcurrentHashMap<String, Material3DType>()
    private val _material3dRevision = MutableStateFlow(0)
    val material3dRevision: StateFlow<Int> = _material3dRevision.asStateFlow()

    private fun genCounterFor(targetKey: String): AtomicLong =
        renderGenerations.computeIfAbsent(targetKey) { AtomicLong(0L) }

    fun invalidateTarget(targetKey: String) {
        genCounterFor(targetKey).incrementAndGet()
        active3dJobs.remove(targetKey)?.cancel()
        pending3dKeys.remove(targetKey)
        lastReady3d.remove(targetKey)
        lastReadyMaterial.remove(targetKey)
    }

    fun invalidateLayer(layerId: String) {
        if (layerId.isBlank()) return
        invalidateTarget("m3d_txt_$layerId")
        invalidateTarget("m3d_shp_$layerId")
        invalidateTarget("m3d_img_$layerId")
        invalidateTarget("m3d_drw_$layerId")
        invalidateTarget("m3d_bez_$layerId")
        invalidateTarget("m3d_arr_$layerId")
        invalidateTarget("m3d_vec_$layerId")
        _material3dRevision.value = _material3dRevision.value + 1
    }

    private fun downscale3d(bmp: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(bmp.width, bmp.height)
        if (maxSide <= maxDim) return bmp
        val r = maxDim.toFloat() / maxSide.toFloat()
        return Bitmap.createScaledBitmap(
            bmp,
            (bmp.width * r).roundToInt().coerceAtLeast(16),
            (bmp.height * r).roundToInt().coerceAtLeast(16),
            true
        )
    }

    /**
     * Keyed ONLY by visual content (text/font/size/color/materialType/bevel/extrusion/gloss/roughness/lightAngle/tint),
     * NEVER by x, y, rotation, scale, or selection state.
     * Renders on Dispatchers.Default at DeviceTierManager.max3dBakeEdgePx (768 LOW / 1100 MID / 1500 HIGH)
     * in <15ms using linear-time Felzenszwalb Euclidean Distance Transform.
     */
    fun getOrRequestMaterial3DPreview(
        targetKey: String,
        visualContentKey: String,
        sourceBitmap: Bitmap,
        backdropSnapshot: Bitmap?,
        cfg: Material3DConfig,
        tintColor: Int = Color.WHITE,
        tintOpacity: Float = 0f
    ): Bitmap {
        if (!cfg.enabled || sourceBitmap.isRecycled || sourceBitmap.width < 2 || sourceBitmap.height < 2) {
            return sourceBitmap
        }
        val hdCap = DeviceTierManager.max3dBakeEdgePx
        val matHash = (
            cfg.material.ordinal * 31 +
                cfg.bevelDepth.roundToInt() * 17 +
                cfg.extrusionDepth.roundToInt() * 13 +
                cfg.glossShine.roundToInt() * 7 +
                cfg.textureScale.roundToInt() * 5 +
                cfg.surfaceRoughness.roundToInt() * 3 +
                cfg.lightAngle.roundToInt() * 11 +
                cfg.tintHueShift.roundToInt() * 19 +
                cfg.preserveImageDetail.roundToInt() * 23 +
                tintColor * 29 +
                tintOpacity.roundToInt() * 37
            )
        val fullKey = "$targetKey|$visualContentKey|$matHash|$hdCap"
        material3dCache.get(fullKey)?.takeIf { !it.isRecycled }?.let {
            lastReady3d[targetKey] = it
            lastReadyMaterial[targetKey] = cfg.material
            return it
        }
        val prevMat = lastReadyMaterial[targetKey]
        if (prevMat != null && prevMat != cfg.material) {
            lastReady3d.remove(targetKey)
            lastReadyMaterial.remove(targetKey)
        }
        val genCounter = genCounterFor(targetKey)
        if (pending3dKeys[targetKey] != fullKey) {
            val jobGen = genCounter.incrementAndGet()
            pending3dKeys[targetKey] = fullKey
            active3dJobs.remove(targetKey)?.cancel()
            val safeCopy = runCatching {
                val sw = BitmapUtils.ensureSoftwareArgb8888(sourceBitmap)
                val scaled = downscale3d(sw, hdCap)
                val copy = if (scaled === sourceBitmap) scaled.copy(Bitmap.Config.ARGB_8888, false) else scaled
                if (sw !== sourceBitmap && sw !== scaled && sw !== copy && !sw.isRecycled) sw.recycle()
                copy
            }.getOrNull()
            if (safeCopy != null) {
                active3dJobs[targetKey] = render3dScope.launch(Dispatchers.Default) {
                    try {
                        ensureActive()
                        if (genCounter.get() != jobGen || pending3dKeys[targetKey] != fullKey) return@launch
                        val hdOut = applyMaterial3D(safeCopy, backdropSnapshot, cfg, tintColor, tintOpacity)
                        ensureActive()
                        if (genCounter.get() == jobGen && pending3dKeys[targetKey] == fullKey && !hdOut.isRecycled) {
                            material3dCache.put(fullKey, hdOut)
                            lastReady3d[targetKey] = hdOut
                            lastReadyMaterial[targetKey] = cfg.material
                            _material3dRevision.value = _material3dRevision.value + 1
                            BitmapUtils.notifyAsyncUpdate()
                        } else if (hdOut !== safeCopy && !hdOut.isRecycled) {
                            hdOut.recycle()
                        }
                    } finally {
                        if (!safeCopy.isRecycled) safeCopy.recycle()
                        pending3dKeys.remove(targetKey, fullKey)
                    }
                }
            } else {
                pending3dKeys.remove(targetKey, fullKey)
            }
        }
        lastReady3d[targetKey]?.takeIf { !it.isRecycled && lastReadyMaterial[targetKey] == cfg.material }?.let {
            return it
        }
        // Never flash raw flat black base text while first frame of new preset renders: provide fast cached 200px 3D preview
        val fastKey = "fast|$fullKey"
        fast3dCache.get(fastKey)?.takeIf { !it.isRecycled }?.let { return it }
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            val fastBmp = runCatching {
                val sw = BitmapUtils.ensureSoftwareArgb8888(sourceBitmap)
                val small = downscale3d(sw, 220)
                val out = applyMaterial3D(small, backdropSnapshot, cfg, tintColor, tintOpacity)
                if (sw !== sourceBitmap && sw !== small && sw !== out && !sw.isRecycled) sw.recycle()
                if (small !== sourceBitmap && small !== out && !small.isRecycled) small.recycle()
                out
            }.getOrNull()
            if (fastBmp != null && !fastBmp.isRecycled) {
                fast3dCache.put(fastKey, fastBmp)
                return fastBmp
            }
        }
        return sourceBitmap
    }

    fun applyMaterial3D(
        source: Bitmap,
        backdropSnapshot: Bitmap?,
        cfg: Material3DConfig,
        tintColorOverride: Int = Color.WHITE,
        tintOpacityOverride: Float = 0f
    ): Bitmap {
        if (source.isRecycled || source.width < 2 || source.height < 2) return source
        return runCatching {
            renderMaterial3DInternal(source, backdropSnapshot, cfg, tintColorOverride, tintOpacityOverride)
        }.getOrElse { source }
    }

    private fun renderMaterial3DInternal(
        source: Bitmap,
        backdropSnapshot: Bitmap?,
        cfg: Material3DConfig,
        tintColorOverride: Int,
        tintOpacityOverride: Float
    ): Bitmap {
        val safeSrc = BitmapUtils.ensureSoftwareArgb8888(source)
        val w = safeSrc.width
        val h = safeSrc.height
        val n = w * h
        val mat = cfg.material

        val bevelFrac = (cfg.bevelDepth.finiteOr(mat.defaultBevel) / 100f).coerceIn(0.05f, 1.8f)
        val extrusionFrac = (cfg.extrusionDepth.finiteOr(mat.defaultExtrusion) / 100f).coerceIn(0f, 1.8f)
        val glossFrac = (cfg.glossShine.finiteOr(mat.defaultGloss) / 100f).coerceIn(0f, 1.6f)
        val roughFrac = (cfg.surfaceRoughness.finiteOr(mat.defaultRoughness) / 100f).coerceIn(0f, 1.6f)
        val scaleFrac = (cfg.textureScale.finiteOr(mat.defaultScale) / 100f).coerceIn(0.12f, 4.0f)
        val detailPreserve = (cfg.preserveImageDetail.finiteOr(35f) / 100f).coerceIn(0f, 1f)
        val hueShiftDeg = cfg.tintHueShift.finiteOr(0f).coerceIn(-360f, 360f)
        val applyHueShift = abs(hueShiftDeg) > 0.8f
        val cosHue = if (applyHueShift) cos(Math.toRadians(hueShiftDeg.toDouble())).toFloat() else 1f
        val sinHue = if (applyHueShift) sin(Math.toRadians(hueShiftDeg.toDouble())).toFloat() else 0f

        val rad = Math.toRadians(cfg.lightAngle.finiteOr(45f).toDouble())
        val lx = cos(rad).toFloat() * 0.74f
        val ly = sin(rad).toFloat() * 0.74f
        val lz = 0.68f
        val lLen = sqrt(lx * lx + ly * ly + lz * lz).coerceAtLeast(1e-4f)
        val nlx = lx / lLen; val nly = ly / lLen; val nlz = lz / lLen

        val srcPx = IntArray(n)
        safeSrc.getPixels(srcPx, 0, w, 0, 0, w, h)
        if (safeSrc !== source && !safeSrc.isRecycled) safeSrc.recycle()

        val alpha = FloatArray(n)
        var hasTransparentEdge = false
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                val a = ((srcPx[i] ushr 24) and 0xFF) / 255f
                alpha[i] = a
                if (a <= 0.18f) {
                    hasTransparentEdge = true
                }
                if (a > 0.01f) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        }
        val bx0 = (minX - 4).coerceAtLeast(0)
        val by0 = (minY - 4).coerceAtLeast(0)
        val bx1 = (maxX + 4).coerceAtMost(w - 1)
        val by1 = (maxY + 4).coerceAtMost(h - 1)

        // Detect flat vs detailed photo/illustration for preserveImageDetail smart blending
        var colorVariance = 0f
        var sampleCnt = 0
        var lumSum = 0f
        var lumSqSum = 0f
        val sampleStep = maxOf(1, n / 400)
        for (idx in 0 until n step sampleStep) {
            if (alpha[idx] > 0.4f) {
                val p = srcPx[idx]
                val lum = (((p ushr 16) and 0xFF) * 0.299f + ((p ushr 8) and 0xFF) * 0.587f + (p and 0xFF) * 0.114f) / 255f
                lumSum += lum
                lumSqSum += lum * lum
                sampleCnt++
            }
        }
        if (sampleCnt > 8) {
            val meanL = lumSum / sampleCnt
            colorVariance = (lumSqSum / sampleCnt - meanL * meanL).coerceAtLeast(0f)
        }
        val imageDetailBlend = if (colorVariance > 0.012f) detailPreserve else detailPreserve * 0.25f

        // Optional organic silhouette displacement for Cloud & Fur before SDF
        val freqBase = (28f / minOf(w, h).coerceAtLeast(16).toFloat()) * (1.25f / scaleFrac.coerceAtLeast(0.25f))
        if (mat == Material3DType.FLUFFY_SKY_CLOUD || mat == Material3DType.PLUSH_PURPLE_FUR || mat == Material3DType.KNITTED_WOOL) {
            val erodedOrPuffed = alpha.copyOf()
            val edgeBandPx = (minOf(w, h) * 0.025f).coerceIn(1.5f, 6f)
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val i = row + x
                    val curA = alpha[i]
                    val nearEdge = (x > 1 && x < w - 2 && y > 1 && y < h - 2) &&
                        ((curA > 0.2f && (alpha[i - 1] < 0.2f || alpha[i + 1] < 0.2f || alpha[i - w] < 0.2f || alpha[i + w] < 0.2f)) ||
                            (curA < 0.2f && (alpha[i - 1] > 0.5f || alpha[i + 1] > 0.5f || alpha[i - w] > 0.5f || alpha[i + w] > 0.5f ||
                                (edgeBandPx >= 2.5f && (alpha[i - 2] > 0.5f || alpha[i + 2] > 0.5f || alpha[i - 2 * w] > 0.5f || alpha[i + 2 * w] > 0.5f)))))
                    if (!nearEdge) continue
                    val dispN = if (mat == Material3DType.FLUFFY_SKY_CLOUD) {
                        fbm2D(x * freqBase * 3.8f, y * freqBase * 3.8f, 3)
                    } else {
                        hash2i((x * 1.4f).toInt(), (y * 1.4f).toInt())
                    }
                    erodedOrPuffed[i] = ((curA * 0.72f + dispN * 0.62f) - 0.16f).coerceIn(0f, 1f)
                }
            }
            System.arraycopy(erodedOrPuffed, 0, alpha, 0, n)
        }

        // 1. Exact O(N) 2-Pass Felzenszwalb Euclidean Distance Transform inside tight bounding box
        val bwBox = (bx1 - bx0 + 1).coerceAtLeast(1)
        val bhBox = (by1 - by0 + 1).coerceAtLeast(1)
        val boxN = bwBox * bhBox
        val dtGrid = FloatArray(boxN)
        val dtInf = 1e9f
        for (by in 0 until bhBox) {
            val y = by0 + by
            val srcRow = y * w
            val dstRow = by * bwBox
            val onEdgeY = !hasTransparentEdge && (y == 0 || y == h - 1)
            for (bx in 0 until bwBox) {
                val x = bx0 + bx
                val a = alpha[srcRow + x]
                val isBorder = onEdgeY || (!hasTransparentEdge && (x == 0 || x == w - 1))
                dtGrid[dstRow + bx] = if (a > 0.48f && !isBorder) dtInf else 0f
            }
        }
        val maxLine = maxOf(bwBox, bhBox)
        val dtF = FloatArray(maxLine)
        val dtD = FloatArray(maxLine)
        val dtV = IntArray(maxLine)
        val dtZ = FloatArray(maxLine + 1)

        // Column pass
        for (bx in 0 until bwBox) {
            for (by in 0 until bhBox) dtF[by] = dtGrid[by * bwBox + bx]
            edt1d(dtF, dtD, dtV, dtZ, bhBox)
            for (by in 0 until bhBox) dtGrid[by * bwBox + bx] = dtD[by]
        }
        // Row pass + sub-pixel edge refinement
        val dist = FloatArray(n)
        var maxInteriorDist = 1f
        for (by in 0 until bhBox) {
            val dstRow = by * bwBox
            System.arraycopy(dtGrid, dstRow, dtF, 0, bwBox)
            edt1d(dtF, dtD, dtV, dtZ, bwBox)
            val row = (by0 + by) * w
            for (bx in 0 until bwBox) {
                val i = row + (bx0 + bx)
                val a = alpha[i]
                var d = sqrt(dtD[bx].coerceAtLeast(0f))
                if (a > 0.02f && a < 0.98f && d > 0f && d < 2f) {
                    d = (d - (1f - a) * 0.7f).coerceAtLeast(0f)
                }
                dist[i] = d
                if (a > 0.48f && d > maxInteriorDist) maxInteriorDist = d
            }
        }

        // 2. Sculpt 3D Heightmap based on Material Family Profile
        val profile = profileOf(mat)
        val baseSpan = minOf(w, h).toFloat()
        val maxBevelPx = when (profile) {
            ProfileKind.CHISEL -> {
                // Scale chisel ridge cleanly to actual glyph stroke half-width so medial ridges meet crisply
                val fullRidgeSpan = maxInteriorDist.coerceAtLeast(3f)
                val userFactor = (0.35f + bevelFrac * 0.65f).coerceIn(0.25f, 1.35f)
                (fullRidgeSpan / userFactor).coerceIn(3f, maxOf(fullRidgeSpan * 1.4f, baseSpan * 0.12f))
            }
            ProfileKind.INFLATED_DOME -> (baseSpan * 0.095f * (0.35f + bevelFrac * 1.15f)).coerceIn(4f, 180f)
            ProfileKind.FACETED_CRYSTAL -> (baseSpan * 0.075f * (0.35f + bevelFrac * 1.15f)).coerceIn(4f, 150f)
            else -> (baseSpan * 0.052f * (0.35f + bevelFrac * 1.15f)).coerceIn(3f, 130f)
        }

        val height = FloatArray(n)
        for (y in by0..by1) {
            val row = y * w
            for (x in bx0..bx1) {
                val i = row + x
                val a = alpha[i]
                if (a <= 0.02f) continue
                val t = (dist[i] / maxBevelPx).coerceIn(0f, 1f)
                val hv = when (profile) {
                    ProfileKind.CHISEL -> t
                    ProfileKind.INFLATED_DOME -> {
                        val dome = sqrt((1f - (1f - t) * (1f - t)).coerceIn(0f, 1f))
                        if (mat == Material3DType.BALLOON_FOIL_PINK && t > 0.72f) {
                            dome + 0.04f * sin(t * 14f)
                        } else dome
                    }
                    ProfileKind.FACETED_CRYSTAL -> (t * 0.85f + (floor(t * 5f) / 5f) * 0.15f)
                    ProfileKind.CARVED_ORGANIC -> {
                        val bump = (fbm2D(x * freqBase * 2.4f, y * freqBase * 2.4f, 2) - 0.5f) * 0.16f * roughFrac
                        (t * t * (3f - 2f * t) + bump * t).coerceIn(0f, 1.15f)
                    }
                    ProfileKind.SMOOTH_SCULPT -> {
                        if (mat == Material3DType.GOLD_MOLTEN || mat == Material3DType.LIQUID_MERCURY || mat == Material3DType.GLASS_3D_CLEAR) {
                            sin(t * (Math.PI.toFloat() * 0.5f))
                        } else {
                            t * t * (3f - 2f * t)
                        }
                    }
                }
                height[i] = hv * a
            }
        }

        // Keep CHISEL & FACETED_CRYSTAL razor-sharp along medial ridges (zero blur flattening!);
        // apply single light 3x3 smooth only to organic/inflated/molten profiles.
        val smoothH = if (profile == ProfileKind.CHISEL || profile == ProfileKind.FACETED_CRYSTAL) {
            height
        } else {
            val outSmooth = FloatArray(n)
            for (y in by0..by1) {
                val ym = (y - 1).coerceAtLeast(0)
                val yp = (y + 1).coerceAtMost(h - 1)
                val rM = ym * w; val rC = y * w; val rP = yp * w
                for (x in bx0..bx1) {
                    val xm = (x - 1).coerceAtLeast(0)
                    val xp = (x + 1).coerceAtMost(w - 1)
                    val sum = height[rM + xm] + height[rM + x] + height[rM + xp] +
                        height[rC + xm] + height[rC + x] * 2f + height[rC + xp] +
                        height[rP + xm] + height[rP + x] + height[rP + xp]
                    outSmooth[rC + x] = sum * 0.1f
                }
            }
            outSmooth
        }

        // 3. Shade Front Surface
        val outPx = IntArray(n)
        val isGlass = mat.usesBackdropRefraction()

        if (isGlass) {
            renderGlassCrystalFamily(
                w, h, srcPx, alpha, dist, smoothH, maxBevelPx, backdropSnapshot,
                mat, bevelFrac, glossFrac, roughFrac, freqBase,
                nlx, nly, nlz, imageDetailBlend, applyHueShift, cosHue, sinHue,
                tintColorOverride, tintOpacityOverride, outPx
            )
        } else {
            renderOpaqueMaterialFamily(
                w, h, bx0, by0, bx1, by1, srcPx, alpha, dist, smoothH, maxBevelPx,
                mat, bevelFrac, glossFrac, roughFrac, scaleFrac, freqBase,
                nlx, nly, nlz, imageDetailBlend, applyHueShift, cosHue, sinHue,
                tintColorOverride, tintOpacityOverride, outPx
            )
        }

        // 4. Fast Raymarched 3D Block Extrusion + Contact Drop Shadow Behind Foreground
        val extDepthPx = (minOf(w, h) * 0.048f * extrusionFrac).roundToInt().coerceIn(0, 72)
        val extDirX = (-nlx * 0.42f).coerceIn(-0.6f, 0.6f)
        val extDirY = 0.88f
        val baseSideCol = sideWallColorFor(mat, applyHueShift, cosHue, sinHue)
        val sideR = (baseSideCol ushr 16) and 0xFF
        val sideG = (baseSideCol ushr 8) and 0xFF
        val sideB = baseSideCol and 0xFF
        val isEmissiveEdge = mat == Material3DType.VOLCANIC_MAGMA_LAVA || mat == Material3DType.NEON_MAGMA ||
            mat == Material3DType.BLAZING_FLAME || mat == Material3DType.ACID_TOXIC_GLOW ||
            mat == Material3DType.NEON_CHROME_PINK_CYAN

        val maxExtDx = ceil(abs(extDirX) * extDepthPx).toInt()
        val maxExtDy = ceil(extDirY * extDepthPx).toInt()
        val ex0 = (bx0 - maxExtDx).coerceAtLeast(0)
        val ey0 = (by0 - 2).coerceAtLeast(0)
        val ex1 = (bx1 + maxExtDx).coerceAtMost(w - 1)
        val ey1 = (by1 + maxExtDy).coerceAtMost(h - 1)

        if (extDepthPx > 0) {
            // Single-pass O(N) directional extrusion sweep along (extDirX, extDirY)
            val invExtDepth = 1f / extDepthPx.coerceAtLeast(1)
            val stepPerRow = 1f / extDirY
            val backDx = extDirX / extDirY
            val extDist = FloatArray(n) { -1f }
            val extAlpha = FloatArray(n)
            for (y in ey0..ey1) {
                val row = y * w
                for (x in ex0..ex1) {
                    val dstI = row + x
                    val aHere = alpha[dstI]
                    if (aHere > 0.25f) {
                        extDist[dstI] = 0f
                        extAlpha[dstI] = aHere
                    } else if (y > ey0) {
                        val sx = x - backDx
                        val x0 = floor(sx).toInt()
                        if (x0 in ex0 until ex1) {
                            val prevRow = (y - 1) * w
                            val d0 = extDist[prevRow + x0]
                            val d1 = extDist[prevRow + x0 + 1]
                            val bestPrev = when {
                                d0 >= 0f && d1 >= 0f -> minOf(d0, d1)
                                d0 >= 0f -> d0
                                d1 >= 0f -> d1
                                else -> -1f
                            }
                            if (bestPrev >= 0f) {
                                val nextD = bestPrev + stepPerRow
                                if (nextD <= extDepthPx) {
                                    extDist[dstI] = nextD
                                    extAlpha[dstI] = if (d0 >= 0f && d1 >= 0f) {
                                        val fx = sx - x0
                                        extAlpha[prevRow + x0] * (1f - fx) + extAlpha[prevRow + x0 + 1] * fx
                                    } else if (d0 >= 0f) {
                                        extAlpha[prevRow + x0]
                                    } else {
                                        extAlpha[prevRow + x0 + 1]
                                    }
                                }
                            }
                        }
                    }
                    val hitStep = extDist[dstI]
                    if (hitStep <= 0f) continue
                    val fg = outPx[dstI]
                    val fgA = (fg ushr 24) and 0xFF
                    if (fgA >= 254) continue
                    val frac = (hitStep * invExtDepth).coerceIn(0f, 1f)
                    val shade = (1f - frac * 0.52f).coerceIn(0.28f, 1f)
                    val rStep = (sideR * shade).roundToInt().coerceIn(0, 255)
                    val gStep = (sideG * shade).roundToInt().coerceIn(0, 255)
                    val bStep = (sideB * shade).roundToInt().coerceIn(0, 255)
                    val bgAInt = (extAlpha[dstI] * 255f).roundToInt().coerceIn(0, 255)
                    if (fgA == 0) {
                        outPx[dstI] = (bgAInt shl 24) or (rStep shl 16) or (gStep shl 8) or bStep
                    } else {
                        val fA = fgA / 255f
                        val bA = (bgAInt / 255f) * (1f - fA)
                        val oA = (fA + bA).coerceIn(0f, 1f)
                        if (oA > 0.001f) {
                            val rr = ((((fg ushr 16) and 0xFF) * fA + rStep * bA) / oA).roundToInt().coerceIn(0, 255)
                            val gg = ((((fg ushr 8) and 0xFF) * fA + gStep * bA) / oA).roundToInt().coerceIn(0, 255)
                            val bb = (((fg and 0xFF) * fA + bStep * bA) / oA).roundToInt().coerceIn(0, 255)
                            outPx[dstI] = ((oA * 255f).roundToInt().coerceIn(0, 255) shl 24) or (rr shl 16) or (gg shl 8) or bb
                        }
                    }
                }
            }
        }

        // Contact Drop Shadow / Emissive Halo behind foreground + extrusion
        val shadowShiftX = (extDirX * extDepthPx - nlx * (2.5f + bevelFrac * 6f)).roundToInt()
        val shadowShiftY = (extDirY * extDepthPx - nly * (2f + bevelFrac * 5f) + 3f).roundToInt()
        val shadowAlphaScale = (0.34f + bevelFrac * 0.24f).coerceIn(0f, 0.72f)
        val glowRgb = if (isEmissiveEdge) sideWallColorFor(mat, applyHueShift, cosHue, sinHue) else 0x050609
        val shR = ((glowRgb ushr 16) and 0xFF).toFloat()
        val shG = ((glowRgb ushr 8) and 0xFF).toFloat()
        val shB = (glowRgb and 0xFF).toFloat()
        val sx0 = (bx0 + shadowShiftX).coerceIn(0, w - 1)
        val sy0 = (by0 + shadowShiftY).coerceIn(0, h - 1)
        val sx1 = (bx1 + shadowShiftX).coerceIn(0, w - 1)
        val sy1 = (by1 + shadowShiftY).coerceIn(0, h - 1)
        for (y in sy0..sy1) {
            val sy = y - shadowShiftY
            if (sy !in by0..by1) continue
            val row = y * w
            val srcRow = sy * w
            for (x in sx0..sx1) {
                val sx = x - shadowShiftX
                if (sx !in bx0..bx1) continue
                val i = row + x
                val fgA = (outPx[i] ushr 24) and 0xFF
                if (fgA >= 250) continue
                val srcShadowA = (alpha[srcRow + sx] * shadowAlphaScale * 255f).roundToInt().coerceIn(0, 215)
                if (srcShadowA <= 2) continue
                if (fgA == 0) {
                    outPx[i] = (srcShadowA shl 24) or (glowRgb and 0x00FFFFFF)
                } else {
                    val fA = fgA / 255f
                    val sA = (srcShadowA / 255f) * (1f - fA)
                    val outA = (fA + sA).coerceIn(0f, 1f)
                    if (outA > 0.001f) {
                        val r = ((((outPx[i] ushr 16) and 0xFF) * fA + shR * sA) / outA).roundToInt().coerceIn(0, 255)
                        val g = ((((outPx[i] ushr 8) and 0xFF) * fA + shG * sA) / outA).roundToInt().coerceIn(0, 255)
                        val b = (((outPx[i] and 0xFF) * fA + shB * sA) / outA).roundToInt().coerceIn(0, 255)
                        outPx[i] = ((outA * 255f).roundToInt().coerceIn(0, 255) shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
        }

        val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBmp.setPixels(outPx, 0, w, 0, 0, w, h)
        return outBmp
    }

    /**
     * Exact linear-time O(N) 1D Squared Euclidean Distance Transform (Felzenszwalb & Huttenlocher).
     * Zero heap allocations inside loops.
     */
    private fun edt1d(f: FloatArray, d: FloatArray, v: IntArray, z: FloatArray, n: Int) {
        if (n <= 0) return
        var k = 0
        v[0] = 0
        z[0] = -1e20f
        z[1] = 1e20f
        for (q in 1 until n) {
            val fq = f[q]
            val q2 = q * q.toFloat()
            var r = v[k]
            var s = ((fq + q2) - (f[r] + r * r.toFloat())) / (2f * (q - r))
            while (s <= z[k]) {
                k--
                r = v[k]
                s = ((fq + q2) - (f[r] + r * r.toFloat())) / (2f * (q - r))
            }
            k++
            v[k] = q
            z[k] = s
            z[k + 1] = 1e20f
        }
        k = 0
        for (q in 0 until n) {
            while (z[k + 1] < q) k++
            val dx = (q - v[k]).toFloat()
            d[q] = f[v[k]] + dx * dx
        }
    }

    private fun sideWallColorFor(mat: Material3DType, shift: Boolean, cosH: Float, sinH: Float): Int {
        val raw = when (mat) {
            Material3DType.GOLD_24K, Material3DType.GOLD_GLITTER, Material3DType.GOLD_ROYAL_BEVEL,
            Material3DType.GOLD_MOLTEN, Material3DType.GOLD_VEIN_ROCK, Material3DType.OBSIDIAN_GOLD_RIM -> 0x6E4909
            Material3DType.ROSE_GOLD -> 0x7A3D3B
            Material3DType.COPPER_BRONZE -> 0x5B2311
            Material3DType.ANTIQUE_BRASS -> 0x4A3C19
            Material3DType.ESPORTS_RED_CHROME -> 0x7A0918
            Material3DType.ESPORTS_BLUE_CHROME, Material3DType.TECH_BLUE_METALLIC -> 0x0B2C6E
            Material3DType.WOOD_NATURAL_OAK, Material3DType.WOOD_BAMBOO -> 0x5C3A1E
            Material3DType.WOOD_DARK_WALNUT, Material3DType.WOOD_AGED_BARK -> 0x2F1B0E
            Material3DType.WOOD_POLISHED_MAHOGANY -> 0x4A1810
            Material3DType.WOOD_CHARRED -> 0x161414
            Material3DType.LEAF_TROPICAL_GREEN, Material3DType.GRASS_TURF -> 0x164A21
            Material3DType.MOSS_FOREST_STONE, Material3DType.MOSSY_RUINS_GLOW -> 0x283629
            Material3DType.FLORAL_PETAL -> 0x8F244D
            Material3DType.HONEY_AMBER -> 0x9C5506
            Material3DType.GLOSSY_BERRY_FRUIT -> 0x630D24
            Material3DType.STONE_GRANITE, Material3DType.STONE_CLIFF_CARVED, Material3DType.BRUTALIST_CONCRETE -> 0x333840
            Material3DType.MARBLE_WHITE_CARRARA, Material3DType.MATTE_WHITE_EMBOSS, Material3DType.PORCELAIN_GOLD_RIM -> 0x949CA6
            Material3DType.MARBLE_BLACK_GOLD, Material3DType.PIANO_BLACK_3D, Material3DType.CARBON_FIBER_3D -> 0x101318
            Material3DType.ANCIENT_SANDSTONE, Material3DType.TERRACOTTA_BRICK -> 0x7C482B
            Material3DType.VOLCANIC_MAGMA_LAVA, Material3DType.BLAZING_FLAME, Material3DType.SCORCHED_IRON_EMBERS -> 0xB8320A
            Material3DType.NEON_MAGMA -> 0xB0179E
            Material3DType.RUSTED_METAL_BLOCK -> 0x4E2514
            Material3DType.BALLOON_FOIL_PINK -> 0xAD1457
            Material3DType.BALLOON_PASTEL_BUBBLE, Material3DType.CHALK_PASTEL_MATTE -> 0x6793C4
            Material3DType.JELLY_GLOSSY_3D -> 0xC23B0A
            Material3DType.SOFT_3D_CLAY -> 0xD16B4A
            Material3DType.CARTOON_COMIC_3D -> 0x12151C
            Material3DType.GLOSSY_GREEN_BUBBLE, Material3DType.ACID_TOXIC_GLOW -> 0x2F9E18
            Material3DType.FLUFFY_SKY_CLOUD -> 0xB6CFE8
            Material3DType.PLUSH_PURPLE_FUR -> 0x4C1D95
            Material3DType.VELVET_SUEDE -> 0x4A0E22
            Material3DType.STITCHED_LEATHER -> 0x422514
            Material3DType.DENIM_WOVEN -> 0x1B3154
            Material3DType.KNITTED_WOOL -> 0x7C2D12
            Material3DType.NEON_CHROME_PINK_CYAN -> 0x9D174D
            Material3DType.HOLOGRAPHIC_FOIL -> 0x4338CA
            Material3DType.CRYSTAL_AMETHYST_PURPLE -> 0x5B21B6
            Material3DType.GEM_EMERALD -> 0x065F46
            Material3DType.GEM_RUBY -> 0x881337
            else -> 0x3D4654
        }
        return if (shift) {
            shiftHueRgb(((raw ushr 16) and 0xFF).toFloat(), ((raw ushr 8) and 0xFF).toFloat(), (raw and 0xFF).toFloat(), cosH, sinH)
        } else raw
    }

    // ==================== PROCEDURAL OPAQUE MATERIALS SHADER ====================

    private fun renderOpaqueMaterialFamily(
        w: Int,
        h: Int,
        bx0: Int,
        by0: Int,
        bx1: Int,
        by1: Int,
        srcPx: IntArray,
        alpha: FloatArray,
        dist: FloatArray,
        smoothH: FloatArray,
        maxBevelPx: Float,
        mat: Material3DType,
        bevelFrac: Float,
        glossFrac: Float,
        roughFrac: Float,
        scaleFrac: Float,
        freqBase: Float,
        nlx: Float,
        nly: Float,
        nlz: Float,
        imageDetailBlend: Float,
        applyHueShift: Boolean,
        cosHue: Float,
        sinHue: Float,
        tintColorOverride: Int,
        tintOpacityOverride: Float,
        outPx: IntArray
    ) {
        val isChisel = profileOf(mat) == ProfileKind.CHISEL
        val normalStrength = if (isChisel) 4.2f + bevelFrac * 5.6f else 3.2f + bevelFrac * 4.5f
        val hx = nlx; val hy = nly; val hz = nlz + 1f
        val hLen = sqrt(hx * hx + hy * hy + hz * hz).coerceAtLeast(1e-4f)
        val nhx = hx / hLen; val nhy = hy / hLen; val nhz = hz / hLen

        val ramp = RAMPS[mat]
        val tintOp = (tintOpacityOverride / 100f).coerceIn(0f, 0.7f)
        val tintR = ((tintColorOverride ushr 16) and 0xFF)
        val tintG = ((tintColorOverride ushr 8) and 0xFF)
        val tintB = (tintColorOverride and 0xFF)

        val fScale = freqBase
        val invW = 1f / w.coerceAtLeast(1)
        val invH = 1f / h.coerceAtLeast(1)

        for (y in by0..by1) {
            val ym = (y - 1).coerceAtLeast(0)
            val yp = (y + 1).coerceAtMost(h - 1)
            val row = y * w
            for (x in bx0..bx1) {
                val i = row + x
                val a = alpha[i]
                if (a <= 0.01f) {
                    outPx[i] = 0
                    continue
                }
                val xm = (x - 1).coerceAtLeast(0)
                val xp = (x + 1).coerceAtMost(w - 1)
                var gx = (smoothH[row + xp] - smoothH[row + xm]) * normalStrength
                var gy = (smoothH[yp * w + x] - smoothH[ym * w + x]) * normalStrength

                val nxNorm = x * invW - 0.5f
                val nyNorm = y * invH - 0.5f
                val uDistFrac = (dist[i] / maxBevelPx).coerceIn(0f, 1f)

                var r = 128f
                var g = 128f
                var b = 128f
                var specPow = 22f + glossFrac * 56f
                var specWeight = 0.35f + glossFrac * 0.65f
                var fresnelWeight = 0.2f + glossFrac * 0.45f
                var emissiveAddR = 0f
                var emissiveAddG = 0f
                var emissiveAddB = 0f

                when {
                    // ---------- 1. METALS & CYBER CHROME ----------
                    ramp != null -> {
                        if (mat == Material3DType.GOLD_MOLTEN || mat == Material3DType.LIQUID_MERCURY) {
                            gx += sin(x * fScale * 2.4f + cos(y * fScale * 2.1f) * 2.0f) * 0.28f * (0.4f + roughFrac)
                            gy += cos(y * fScale * 2.4f - sin(x * fScale * 2.1f) * 2.0f) * 0.28f * (0.4f + roughFrac)
                        } else if (mat == Material3DType.ENGRAVED_SILVER && uDistFrac in 0.68f..1.05f) {
                            gx *= 0.65f; gy *= 0.65f
                        }
                        val nL = sqrt(gx * gx + gy * gy + 1f)
                        val nx = -gx / nL; val ny = -gy / nL; val nz = 1f / nL
                        val diff = (nx * nlx + ny * nly + nz * nlz).coerceIn(-0.2f, 1f)
                        val coordU = (nx * 0.40f + ny * 0.32f + nxNorm * 0.20f * cosHue + nyNorm * 0.20f * sinHue + 0.5f)
                        val envPhase = (coordU + (diff - 0.5f) * 0.42f).coerceIn(0f, 1f)
                        val col = sampleRamp(ramp, envPhase)
                        r = ((col ushr 16) and 0xFF).toFloat()
                        g = ((col ushr 8) and 0xFF).toFloat()
                        b = (col and 0xFF).toFloat()

                        if (mat == Material3DType.SILVER_BRUSHED || mat == Material3DType.ANTIQUE_BRASS) {
                            val brush = (sin((x * 0.25f + y * 1.15f) * (fScale * 22f)) * 0.5f +
                                sin((x * 0.5f + y * 2.3f) * (fScale * 22f)) * 0.5f) * (8f + roughFrac * 14f)
                            r += brush; g += brush * 0.96f; b += brush * 0.88f
                        } else if (mat == Material3DType.GOLD_GLITTER) {
                            val sparkle = hash2i((x * (0.85f + fScale * 8f)).toInt(), (y * (0.85f + fScale * 8f)).toInt())
                            if (sparkle > 0.90f - roughFrac * 0.08f) {
                                val boost = ((sparkle - 0.8f) * 760f).coerceIn(0f, 185f)
                                emissiveAddR += boost; emissiveAddG += boost * 0.92f; emissiveAddB += boost * 0.55f
                            }
                        } else if (mat == Material3DType.PIANO_BLACK_3D) {
                            specPow = 68f + glossFrac * 60f
                            specWeight = 0.7f + glossFrac * 0.9f
                        }
                    }

                    // Porcelain Gold Rim & Obsidian Gold Rim
                    mat == Material3DType.PORCELAIN_GOLD_RIM || mat == Material3DType.OBSIDIAN_GOLD_RIM -> {
                        val onRim = uDistFrac < (0.34f + 0.12f * bevelFrac)
                        if (onRim) {
                            val goldRamp = RAMPS[Material3DType.GOLD_24K]!!
                            val col = sampleRamp(goldRamp, (uDistFrac * 2.2f + nxNorm * 0.3f).coerceIn(0f, 1f))
                            r = ((col ushr 16) and 0xFF).toFloat()
                            g = ((col ushr 8) and 0xFF).toFloat()
                            b = (col and 0xFF).toFloat()
                        } else if (mat == Material3DType.PORCELAIN_GOLD_RIM) {
                            r = 245f; g = 247f; b = 250f
                            specPow = 54f; specWeight = 0.65f + glossFrac * 0.5f
                        } else {
                            val vein = valueNoise2D(x * fScale * 2.5f, y * fScale * 2.5f)
                            r = 16f + vein * 18f; g = 18f + vein * 20f; b = 26f + vein * 28f
                            specPow = 48f; specWeight = 0.6f + glossFrac * 0.5f
                        }
                    }

                    // ---------- 2. WOOD & BARK ----------
                    mat.category == Material3DCategory.WOOD -> {
                        val warp = fbm2D(x * fScale * 2.1f, y * fScale * 0.75f, 3) * 4.5f
                        val ringPhase = sin(y * fScale * 7.5f + x * fScale * 0.8f + warp)
                        val fiber = valueNoise2D(x * fScale * 18f, y * fScale * 2.2f)
                        val grainT = ((ringPhase * 0.5f + 0.5f) * 0.72f + fiber * 0.28f).coerceIn(0f, 1f)
                        gx += (ringPhase * 0.24f) * (0.4f + roughFrac)
                        gy += ((fiber - 0.5f) * 0.35f) * (0.4f + roughFrac)
                        when (mat) {
                            Material3DType.WOOD_NATURAL_OAK -> {
                                r = 132f + grainT * 88f; g = 82f + grainT * 66f; b = 42f + grainT * 40f
                                specWeight = 0.14f + glossFrac * 0.25f
                            }
                            Material3DType.WOOD_DARK_WALNUT -> {
                                r = 46f + grainT * 68f; g = 26f + grainT * 42f; b = 15f + grainT * 26f
                                specWeight = 0.24f + glossFrac * 0.35f
                            }
                            Material3DType.WOOD_AGED_BARK -> {
                                val crack = fbm2D(x * fScale * 6f, y * fScale * 1.4f, 3)
                                gx += (crack - 0.5f) * 1.2f * (0.5f + roughFrac)
                                val lichen = if (crack > 0.76f) 24f else 0f
                                r = 52f + crack * 58f; g = 38f + crack * 44f + lichen; b = 26f + crack * 28f
                                specWeight = 0.08f + glossFrac * 0.12f
                            }
                            Material3DType.WOOD_POLISHED_MAHOGANY -> {
                                r = 74f + grainT * 92f; g = 18f + grainT * 34f; b = 14f + grainT * 22f
                                specPow = 42f + glossFrac * 45f; specWeight = 0.52f + glossFrac * 0.65f
                            }
                            Material3DType.WOOD_CHARRED -> {
                                val emberCracks = if (ringPhase < -0.78f && dist[i] > 2f) 1f else 0f
                                r = 18f + grainT * 26f; g = 17f + grainT * 24f; b = 18f + grainT * 24f
                                emissiveAddR = emberCracks * 150f; emissiveAddG = emberCracks * 48f; emissiveAddB = 0f
                                specWeight = 0.12f + glossFrac * 0.2f
                            }
                            else -> { // WOOD_BAMBOO
                                val nodeDist = abs(((y * fScale * 1.4f) % 1f) - 0.5f)
                                val isNode = nodeDist < 0.045f
                                val streak = valueNoise2D(x * fScale * 26f, y * fScale * 1.8f)
                                val tone = (0.65f + streak * 0.35f) * (if (isNode) 0.68f else 1f)
                                r = 198f * tone; g = 176f * tone; b = 96f * tone
                                if (isNode) gy += 0.45f
                                specWeight = 0.28f + glossFrac * 0.35f
                            }
                        }
                    }

                    // ---------- 3. LEAF & NATURE ----------
                    mat == Material3DType.LEAF_TROPICAL_GREEN -> {
                        val midrib = abs(nyNorm)
                        val veinDiag = abs((nxNorm * 16f - abs(nyNorm) * 14f) % 1f - 0.5f)
                        val isVein = midrib < 0.028f || veinDiag < 0.075f
                        val patch = fbm2D(x * fScale * 3.2f, y * fScale * 3.2f, 2)
                        r = 18f + patch * 44f + (if (isVein) 44f else 0f)
                        g = 96f + patch * 72f + (if (isVein) 52f else 0f)
                        b = 24f + patch * 32f + (if (isVein) 12f else 0f)
                        if (isVein) { gx += 0.25f; gy += 0.25f }
                        specPow = 36f + glossFrac * 45f; specWeight = 0.42f + glossFrac * 0.55f
                    }
                    mat == Material3DType.MOSS_FOREST_STONE || mat == Material3DType.GRASS_TURF -> {
                        val tuft = fbm2D(x * fScale * 7.5f, y * fScale * 7.5f, 3)
                        val strand = hash2i((x * 1.3f).toInt(), (y * 1.3f).toInt())
                        gx += (tuft - 0.5f) * 1.1f * (0.4f + roughFrac)
                        gy += (strand - 0.5f) * 0.9f * (0.4f + roughFrac)
                        if (mat == Material3DType.MOSS_FOREST_STONE && tuft < 0.42f) {
                            // Exposed wet forest stone underneath moss patches
                            val rock = 55f + tuft * 85f
                            r = rock; g = rock + 5f; b = rock + 2f
                        } else {
                            val gShade = (tuft * 0.7f + strand * 0.3f)
                            r = 24f + gShade * 66f; g = 88f + gShade * 124f; b = 18f + gShade * 42f
                        }
                        specWeight = 0.12f + glossFrac * 0.18f
                    }
                    mat == Material3DType.FLORAL_PETAL -> {
                        val silk = fbm2D(x * fScale * 4f, y * fScale * 1.8f, 2)
                        val gradT = ((nyNorm + 0.5f) * 0.6f + uDistFrac * 0.4f).coerceIn(0f, 1f)
                        r = 225f + gradT * 28f - silk * 18f
                        g = 64f + gradT * 88f + silk * 24f
                        b = 118f + gradT * 62f + silk * 18f
                        specWeight = 0.25f + glossFrac * 0.35f
                    }
                    mat == Material3DType.HONEY_AMBER -> {
                        val rich = 0.5f + 0.5f * uDistFrac
                        r = 215f + rich * 40f; g = 118f + rich * 84f; b = 8f + uDistFrac * 34f
                        specPow = 72f + glossFrac * 60f; specWeight = 0.85f + glossFrac * 0.9f
                    }
                    mat == Material3DType.GLOSSY_BERRY_FRUIT -> {
                        val seed = worleyEdgeAndHash(x * fScale * 9f, y * fScale * 9f)
                        val edgeD = ((seed ushr 24) and 0xFFFF) / 1000f
                        val dimple = (1f - edgeD.coerceIn(0f, 1f)) * 0.32f
                        gx += (((seed ushr 8) and 0xFF) / 255f - 0.5f) * (0.4f + roughFrac)
                        gy += ((seed and 0xFF) / 255f - 0.5f) * (0.4f + roughFrac)
                        r = 165f + uDistFrac * 68f - dimple * 65f
                        g = 16f + uDistFrac * 24f
                        b = 46f + uDistFrac * 36f
                        specPow = 66f + glossFrac * 60f; specWeight = 0.78f + glossFrac * 0.85f
                    }

                    // ---------- 4. STONE & MARBLE ----------
                    mat == Material3DType.STONE_GRANITE || mat == Material3DType.STONE_CLIFF_CARVED || mat == Material3DType.ANCIENT_SANDSTONE -> {
                        val worley = worleyEdgeAndHash(x * fScale * 5f, y * fScale * 5f)
                        val crackEdge = (((worley ushr 24) and 0xFFFF) / 1000f)
                        val fbm = fbm2D(x * fScale * 6.5f, y * fScale * 6.5f, 3)
                        val speck = hash2i((x * 1.1f).toInt(), (y * 1.1f).toInt())
                        gx += (fbm - 0.5f) * 1.3f * (0.4f + roughFrac)
                        gy += (speck - 0.5f) * 0.95f * (0.4f + roughFrac)
                        when (mat) {
                            Material3DType.STONE_GRANITE -> {
                                val baseTone = 86f + fbm * 90f + (if (speck > 0.78f) 46f else if (speck < 0.22f) -40f else 0f)
                                r = baseTone; g = baseTone + 2f; b = baseTone + 6f
                            }
                            Material3DType.STONE_CLIFF_CARVED -> {
                                val crackDark = if (crackEdge < 0.08f) 0.58f else 1f
                                val baseTone = (66f + fbm * 74f) * crackDark
                                r = baseTone + 6f; g = baseTone + 2f; b = baseTone - 4f
                            }
                            else -> { // ANCIENT_SANDSTONE
                                val strata = sin(y * fScale * 8f + fbm * 3.5f) * 0.5f + 0.5f
                                r = 178f + strata * 48f; g = 132f + strata * 40f; b = 82f + strata * 32f
                            }
                        }
                        specWeight = 0.10f + glossFrac * 0.22f
                    }
                    mat == Material3DType.MARBLE_WHITE_CARRARA || mat == Material3DType.MARBLE_BLACK_GOLD || mat == Material3DType.GOLD_VEIN_ROCK -> {
                        val turb = fbm2D(x * fScale * 2.8f, y * fScale * 2.8f, 3)
                        val veinRaw = abs(sin((x + y) * fScale * 2.6f + turb * 6.2f))
                        val vein = (1f - veinRaw).coerceIn(0f, 1f).pow(5.5f)
                        when (mat) {
                            Material3DType.MARBLE_WHITE_CARRARA -> {
                                r = 244f - vein * 115f; g = 245f - vein * 110f; b = 248f - vein * 96f
                                specPow = 48f + glossFrac * 50f; specWeight = 0.55f + glossFrac * 0.55f
                            }
                            Material3DType.MARBLE_BLACK_GOLD -> {
                                r = 18f + vein * 222f; g = 20f + vein * 174f; b = 24f + vein * 48f
                                specPow = 58f + glossFrac * 55f; specWeight = 0.65f + glossFrac * 0.65f
                            }
                            else -> { // GOLD_VEIN_ROCK
                                gx += (turb - 0.5f) * (0.5f + roughFrac)
                                r = 24f + turb * 34f + vein * 218f
                                g = 26f + turb * 34f + vein * 168f
                                b = 32f + turb * 38f + vein * 42f
                                emissiveAddR = vein * 45f; emissiveAddG = vein * 30f
                            }
                        }
                    }
                    mat == Material3DType.MOSSY_RUINS_GLOW -> {
                        val worley = worleyEdgeAndHash(x * fScale * 4.5f, y * fScale * 4.5f)
                        val crackEdge = (((worley ushr 24) and 0xFFFF) / 1000f)
                        val moss = fbm2D(x * fScale * 6f, y * fScale * 6f, 2)
                        val runeGlow = (1f - (crackEdge / 0.14f).coerceIn(0f, 1f)).pow(2f)
                        gx += (moss - 0.5f) * (0.5f + roughFrac)
                        r = 44f + moss * 40f; g = 58f + moss * 72f; b = 46f + moss * 32f
                        emissiveAddR = runeGlow * 40f; emissiveAddG = runeGlow * 235f; emissiveAddB = runeGlow * 195f
                    }

                    // ---------- 5. FIRE, LAVA & RUST ----------
                    mat == Material3DType.VOLCANIC_MAGMA_LAVA || mat == Material3DType.SCORCHED_IRON_EMBERS || mat == Material3DType.NEON_MAGMA -> {
                        val worley = worleyEdgeAndHash(x * fScale * 5.2f, y * fScale * 5.2f)
                        val crackEdge = (((worley ushr 24) and 0xFFFF) / 1000f)
                        val cellH = ((worley ushr 16) and 0xFF) / 255f
                        val crustBump = fbm2D(x * fScale * 9f, y * fScale * 9f, 2)
                        gx += (crustBump - 0.5f) * 1.1f * (0.4f + roughFrac)
                        gy += (((worley and 0xFF) / 255f) - 0.5f) * 0.6f
                        val crackWidth = if (mat == Material3DType.SCORCHED_IRON_EMBERS) 0.13f else 0.21f
                        val glow = (1f - (crackEdge / crackWidth).coerceIn(0f, 1f)).pow(1.65f)
                        // Basalt / Iron crust
                        r = 22f + cellH * 24f + crustBump * 16f
                        g = 19f + cellH * 18f + crustBump * 14f
                        b = 21f + cellH * 18f + crustBump * 14f
                        if (mat == Material3DType.NEON_MAGMA) {
                            emissiveAddR = glow * 255f; emissiveAddG = glow * glow * 135f; emissiveAddB = glow * 235f
                        } else {
                            emissiveAddR = glow * 255f; emissiveAddG = glow * glow * 215f; emissiveAddB = (glow * glow * glow) * 110f
                        }
                    }
                    mat == Material3DType.BLAZING_FLAME -> {
                        val flame = fbm2D(x * fScale * 4.2f, y * fScale * 2.2f, 3)
                        val heat = ((1f - nyNorm) * 0.45f + flame * 0.65f).coerceIn(0f, 1f)
                        r = 195f + heat * 60f; g = heat * 215f; b = (heat * heat) * 85f
                        emissiveAddR = heat * 90f; emissiveAddG = heat * heat * 75f
                    }
                    mat == Material3DType.RUSTED_METAL_BLOCK -> {
                        val pit = fbm2D(x * fScale * 8f, y * fScale * 8f, 3)
                        gx += (pit - 0.5f) * 1.4f * (0.5f + roughFrac)
                        if (pit > 0.46f) {
                            r = 138f + pit * 78f; g = 46f + pit * 44f; b = 14f + pit * 22f
                            specWeight = 0.08f
                        } else {
                            r = 72f + pit * 58f; g = 74f + pit * 58f; b = 82f + pit * 60f
                            specWeight = 0.35f + glossFrac * 0.35f
                        }
                    }

                    // ---------- 7. BALLOON, BUBBLE & CLAY ----------
                    mat == Material3DType.BALLOON_FOIL_PINK || mat == Material3DType.BALLOON_PASTEL_BUBBLE ||
                        mat == Material3DType.JELLY_GLOSSY_3D || mat == Material3DType.GLOSSY_GREEN_BUBBLE -> {
                        when (mat) {
                            Material3DType.BALLOON_FOIL_PINK -> {
                                val seam = if (uDistFrac > 0.85f) sin(x * fScale * 3f + y * fScale * 2f) * 0.12f else 0f
                                gx += seam; gy += seam
                                r = 236f + uDistFrac * 19f; g = 62f + uDistFrac * 68f; b = 148f + uDistFrac * 52f
                                specPow = 68f + glossFrac * 65f; specWeight = 0.95f + glossFrac * 1.05f
                                fresnelWeight = 0.55f + glossFrac * 0.5f
                            }
                            Material3DType.BALLOON_PASTEL_BUBBLE -> {
                                val shift = (nxNorm + nyNorm + 1f) * 0.5f
                                r = 138f + shift * 84f; g = 198f + (1f - shift) * 44f; b = 248f
                                specPow = 58f + glossFrac * 50f; specWeight = 0.82f + glossFrac * 0.8f
                                fresnelWeight = 0.65f + glossFrac * 0.45f
                            }
                            Material3DType.JELLY_GLOSSY_3D -> {
                                val innerGlow = uDistFrac.pow(0.75f)
                                r = 248f; g = 86f + innerGlow * 76f; b = 32f + innerGlow * 32f
                                specPow = 82f + glossFrac * 65f; specWeight = 0.98f + glossFrac * 0.95f
                            }
                            else -> { // GLOSSY_GREEN_BUBBLE
                                r = 56f + uDistFrac * 88f; g = 212f + uDistFrac * 42f; b = 76f + uDistFrac * 64f
                                specPow = 76f + glossFrac * 60f; specWeight = 0.95f + glossFrac * 0.9f
                            }
                        }
                    }
                    mat == Material3DType.SOFT_3D_CLAY -> {
                        val clayTex = valueNoise2D(x * fScale * 6f, y * fScale * 6f) * 8f
                        r = 244f - clayTex; g = 144f + uDistFrac * 18f - clayTex; b = 112f + uDistFrac * 18f - clayTex
                        specPow = 12f + glossFrac * 20f; specWeight = 0.14f + glossFrac * 0.25f
                    }
                    mat == Material3DType.CARTOON_COMIC_3D -> {
                        val outline = uDistFrac < 0.22f
                        if (outline) {
                            r = 16f; g = 20f; b = 28f
                            specWeight = 0.08f
                        } else {
                            // Cel-quantized halftone bright comic yellow-orange
                            val halft = if (((x + y) % 8 < 3) && nyNorm > 0.05f) -26f else 0f
                            r = 252f + halft; g = 196f + halft * 0.8f; b = 34f
                            specPow = 26f; specWeight = if (uDistFrac > 0.65f) 0.55f else 0f
                        }
                    }

                    // ---------- 8. CLOUD, FUR, LEATHER & FABRIC ----------
                    mat == Material3DType.FLUFFY_SKY_CLOUD -> {
                        val puff = fbm2D(x * fScale * 3.8f, y * fScale * 3.8f, 3)
                        gx += (puff - 0.5f) * 0.9f * (0.4f + roughFrac)
                        gy += (puff - 0.5f) * 0.9f * (0.4f + roughFrac)
                        val skyBounce = (1f - nyNorm).coerceIn(0f, 1.2f)
                        r = 220f + puff * 35f
                        g = 232f + puff * 23f
                        b = (242f + puff * 13f + (1f - skyBounce) * 8f).coerceIn(0f, 255f)
                        specWeight = 0.08f + glossFrac * 0.14f
                    }
                    mat == Material3DType.PLUSH_PURPLE_FUR -> {
                        val strand = valueNoise2D(x * fScale * 22f, y * fScale * 6.5f)
                        val clump = fbm2D(x * fScale * 6f, y * fScale * 6f, 2)
                        gx += (strand - 0.5f) * 1.3f * (0.4f + roughFrac)
                        gy += (clump - 0.5f) * 1.1f * (0.4f + roughFrac)
                        val tone = 0.68f + strand * 0.36f + clump * 0.22f
                        r = (124f * tone).coerceIn(0f, 255f)
                        g = (52f * tone).coerceIn(0f, 255f)
                        b = (212f * tone).coerceIn(0f, 255f)
                        specWeight = 0.18f + glossFrac * 0.2f; fresnelWeight = 0.45f
                    }
                    mat == Material3DType.VELVET_SUEDE -> {
                        val nap = fbm2D(x * fScale * 11f, y * fScale * 11f, 2)
                        gx += (nap - 0.5f) * 0.55f * (0.3f + roughFrac)
                        r = 128f + nap * 42f; g = 18f + nap * 22f; b = 52f + nap * 34f
                        fresnelWeight = 0.62f; specWeight = 0.12f
                    }
                    mat == Material3DType.STITCHED_LEATHER -> {
                        val cell = worleyEdgeAndHash(x * fScale * 13f, y * fScale * 13f)
                        val peb = (((cell ushr 24) and 0xFFFF) / 1000f).coerceIn(0f, 1f)
                        gx += (((cell ushr 8) and 0xFF) / 255f - 0.5f) * 0.65f * (0.4f + roughFrac)
                        gy += ((cell and 0xFF) / 255f - 0.5f) * 0.65f * (0.4f + roughFrac)
                        val stitchBand = abs(uDistFrac - 0.42f) < 0.055f && ((x + y) % 10 < 5)
                        if (stitchBand) {
                            r = 238f; g = 216f; b = 172f
                        } else {
                            val shade = 0.78f + peb * 0.36f
                            r = 112f * shade; g = 62f * shade; b = 34f * shade
                        }
                        specWeight = 0.26f + glossFrac * 0.34f
                    }
                    mat == Material3DType.DENIM_WOVEN -> {
                        val twill = (((x + y) % 6) < 3)
                        val cross = (((x - y + 4096) % 6) == 0)
                        val thread = valueNoise2D(x * fScale * 16f, y * fScale * 16f)
                        val tone = (if (twill) 1.08f else 0.86f) * (if (cross) 1.12f else 0.96f) * (0.85f + thread * 0.25f)
                        r = (46f * tone).coerceIn(0f, 255f); g = (84f * tone).coerceIn(0f, 255f); b = (146f * tone).coerceIn(0f, 255f)
                        specWeight = 0.10f
                    }
                    mat == Material3DType.KNITTED_WOOL -> {
                        val cellPx = (6f / scaleFrac).coerceIn(4f, 14f)
                        val kx = (x / cellPx)
                        val ky = (y / cellPx)
                        val vRib = abs((kx % 1f) - 0.5f) * 2f
                        val yarnWave = sin((ky + vRib * 0.6f) * Math.PI.toFloat() * 2f) * 0.5f + 0.5f
                        gx += (vRib - 0.5f) * 0.85f * (0.4f + roughFrac)
                        gy += (yarnWave - 0.5f) * 0.85f * (0.4f + roughFrac)
                        val shade = 0.68f + yarnWave * 0.42f
                        r = 212f * shade; g = 88f * shade; b = 46f * shade
                        specWeight = 0.08f
                    }

                    // ---------- 9. CYBER & NEON ----------
                    mat == Material3DType.CARBON_FIBER_3D -> {
                        val tw = 6
                        val tx = (x / tw); val ty = (y / tw)
                        val isWarp = ((tx + ty) and 1) == 0
                        val phase = if (isWarp) ((x % tw).toFloat() / tw) else ((y % tw).toFloat() / tw)
                        val sheen = sin(phase * Math.PI.toFloat())
                        if (isWarp) gx += (phase - 0.5f) * 0.9f else gy += (phase - 0.5f) * 0.9f
                        val tone = 18f + sheen * (52f + glossFrac * 30f)
                        r = tone; g = tone + 2f; b = tone + 7f
                        specPow = 48f; specWeight = 0.62f + glossFrac * 0.6f
                    }
                    mat == Material3DType.HOLOGRAPHIC_FOIL -> {
                        val nL = sqrt(gx * gx + gy * gy + 1f)
                        val phase = ((gx / nL + gy / nL) * 2.5f + (nxNorm * 2.2f + nyNorm * 1.6f)) * Math.PI.toFloat()
                        r = 165f + 88f * sin(phase)
                        g = 165f + 88f * sin(phase + 2.094f)
                        b = 175f + 80f * sin(phase + 4.188f)
                        specPow = 54f + glossFrac * 55f; specWeight = 0.85f + glossFrac * 0.75f
                    }
                    mat == Material3DType.ACID_TOXIC_GLOW -> {
                        val vein = fbm2D(x * fScale * 6f, y * fScale * 6f, 3)
                        val rim = (1f - uDistFrac).pow(2f)
                        r = 24f + vein * 70f; g = 34f + vein * 150f; b = 22f + vein * 30f
                        emissiveAddR = rim * 95f + (if (vein > 0.6f) 80f else 0f)
                        emissiveAddG = rim * 245f + (if (vein > 0.6f) 180f else 0f)
                        emissiveAddB = rim * 30f
                    }

                    // ---------- 10. PAPER, CONCRETE & BRICK ----------
                    mat == Material3DType.MATTE_WHITE_EMBOSS -> {
                        val grain = valueNoise2D(x * fScale * 14f, y * fScale * 14f) * 8f
                        r = 240f + grain; g = 242f + grain; b = 246f + grain
                        specWeight = 0.12f + glossFrac * 0.15f
                    }
                    mat == Material3DType.BRUTALIST_CONCRETE -> {
                        val fbm = fbm2D(x * fScale * 6.5f, y * fScale * 6.5f, 3)
                        val pore = if (hash2i((x * 0.8f).toInt(), (y * 0.8f).toInt()) > 0.92f) -26f else 0f
                        gx += (fbm - 0.5f) * 1.15f * (0.4f + roughFrac)
                        val v = 104f + fbm * 62f + pore
                        r = v; g = v + 2f; b = v + 5f
                        specWeight = 0.08f
                    }
                    mat == Material3DType.TERRACOTTA_BRICK -> {
                        val bw = (42f / scaleFrac).coerceIn(18f, 96f)
                        val bh = (20f / scaleFrac).coerceIn(10f, 48f)
                        val rowIdx = floor(y / bh).toInt()
                        val bx = x + if ((rowIdx and 1) == 1) bw * 0.5f else 0f
                        val mx = abs(((bx / bw) % 1f) - 0.5f) * 2f
                        val my = abs(((y / bh) % 1f) - 0.5f) * 2f
                        val isMortar = mx > 0.90f || my > 0.84f
                        val nTex = fbm2D(x * fScale * 8f, y * fScale * 8f, 2)
                        if (isMortar) {
                            gy += 0.35f; gx += 0.35f
                            r = 186f + nTex * 22f; g = 178f + nTex * 22f; b = 166f + nTex * 20f
                        } else {
                            val bTone = 0.78f + nTex * 0.34f
                            r = 178f * bTone; g = 74f * bTone; b = 46f * bTone
                        }
                        specWeight = 0.12f
                    }
                    else -> { // CHALK_PASTEL_MATTE
                        val chalk = fbm2D(x * fScale * 11f, y * fScale * 11f, 3)
                        gx += (chalk - 0.5f) * 0.75f * (0.3f + roughFrac)
                        r = 198f + chalk * 42f; g = 166f + chalk * 48f; b = 224f + chalk * 30f
                        specWeight = 0.06f
                    }
                }

                // Common PBR-inspired normal lighting + specular + Fresnel rim
                val nLen = sqrt(gx * gx + gy * gy + 1f)
                val nx = -gx / nLen; val ny = -gy / nLen; val nz = 1f / nLen
                val diff = (nx * nlx + ny * nly + nz * nlz).coerceIn(-0.18f, 1f)
                val ndh = (nx * nhx + ny * nhy + nz * nhz).coerceIn(0f, 1f)
                val spec = ndh.pow(specPow) * specWeight
                val fresnel = (1f - nz).coerceIn(0f, 1f).pow(2.2f) * fresnelWeight

                if (ramp == null) {
                    val wrapDiff = 0.62f + diff * 0.52f
                    r *= wrapDiff; g *= wrapDiff; b *= wrapDiff
                } else {
                    val lumBoost = 0.88f + diff * 0.22f
                    r *= lumBoost; g *= lumBoost; b *= lumBoost
                }

                val hi = spec * 175f + fresnel * 92f
                r += hi + emissiveAddR
                g += hi + emissiveAddG
                b += hi + emissiveAddB

                if (applyHueShift) {
                    val shifted = shiftHueRgb(r, g, b, cosHue, sinHue)
                    r = ((shifted ushr 16) and 0xFF).toFloat()
                    g = ((shifted ushr 8) and 0xFF).toFloat()
                    b = (shifted and 0xFF).toFloat()
                }

                // Smart ImageLayer detail preservation (blends original photo/logo albedo & local shading contrast)
                if (imageDetailBlend > 0.02f) {
                    val pOrig = srcPx[i]
                    val or = ((pOrig ushr 16) and 0xFF).toFloat()
                    val og = ((pOrig ushr 8) and 0xFF).toFloat()
                    val ob = (pOrig and 0xFF).toFloat()
                    val oLum = (or * 0.299f + og * 0.587f + ob * 0.114f) / 255f
                    val mod = 0.72f + oLum * 0.45f
                    val matR = r * mod; val matG = g * mod; val matB = b * mod
                    // Overlay / blend original pixels cleanly while keeping 3D highlights on top
                    r = matR * (1f - imageDetailBlend * 0.65f) + (or * (0.65f + diff * 0.45f) + hi * 0.6f) * (imageDetailBlend * 0.65f)
                    g = matG * (1f - imageDetailBlend * 0.65f) + (og * (0.65f + diff * 0.45f) + hi * 0.6f) * (imageDetailBlend * 0.65f)
                    b = matB * (1f - imageDetailBlend * 0.65f) + (ob * (0.65f + diff * 0.45f) + hi * 0.6f) * (imageDetailBlend * 0.65f)
                }

                if (tintOp > 0.02f) {
                    r = r * (1f - tintOp) + tintR * tintOp
                    g = g * (1f - tintOp) + tintG * tintOp
                    b = b * (1f - tintOp) + tintB * tintOp
                }

                val outA = (a * 255f).roundToInt().coerceIn(0, 255)
                outPx[i] = (outA shl 24) or
                    (r.roundToInt().coerceIn(0, 255) shl 16) or
                    (g.roundToInt().coerceIn(0, 255) shl 8) or
                    b.roundToInt().coerceIn(0, 255)
            }
        }
    }

    // ==================== PROCEDURAL GLASS, ICE, WATER & GEM CRYSTAL SHADER ====================

    private fun renderGlassCrystalFamily(
        w: Int,
        h: Int,
        srcPx: IntArray,
        alpha: FloatArray,
        dist: FloatArray,
        smoothH: FloatArray,
        maxBevelPx: Float,
        backdropSnapshot: Bitmap?,
        mat: Material3DType,
        bevelFrac: Float,
        glossFrac: Float,
        roughFrac: Float,
        freqBase: Float,
        nlx: Float,
        nly: Float,
        nlz: Float,
        imageDetailBlend: Float,
        applyHueShift: Boolean,
        cosHue: Float,
        sinHue: Float,
        tintColorOverride: Int,
        tintOpacityOverride: Float,
        outPx: IntArray
    ) {
        val bgPx = IntArray(w * h)
        if (backdropSnapshot != null && !backdropSnapshot.isRecycled) {
            val swBg = BitmapUtils.ensureSoftwareArgb8888(backdropSnapshot)
            val scaledBg = if (swBg.width != w || swBg.height != h) {
                Bitmap.createScaledBitmap(swBg, w, h, true)
            } else swBg
            scaledBg.getPixels(bgPx, 0, w, 0, 0, w, h)
            if (scaledBg !== swBg && !scaledBg.isRecycled) scaledBg.recycle()
            if (swBg !== backdropSnapshot && !swBg.isRecycled) swBg.recycle()
        } else {
            System.arraycopy(srcPx, 0, bgPx, 0, w * h)
        }

        val isHolo = mat == Material3DType.GLASS_3D_PRISM || mat == Material3DType.GEM_DIAMOND_FACET
        val isFrosted = mat == Material3DType.ICE_FROSTED_GLACIER
        val isWater = mat == Material3DType.WATER_SPLASH_LIQUID
        val isGem = mat == Material3DType.CRYSTAL_AMETHYST_PURPLE ||
            mat == Material3DType.GEM_DIAMOND_FACET ||
            mat == Material3DType.GEM_EMERALD ||
            mat == Material3DType.GEM_RUBY

        fun sampleBg(sx: Float, sy: Float, shift: Int): Int {
            val x0 = sx.toInt().coerceIn(0, w - 1)
            val y0 = sy.toInt().coerceIn(0, h - 1)
            val x1 = (x0 + 1).coerceIn(0, w - 1)
            val y1 = (y0 + 1).coerceIn(0, h - 1)
            val fx = (sx - x0).coerceIn(0f, 1f)
            val fy = (sy - y0).coerceIn(0f, 1f)
            val p00 = (bgPx[y0 * w + x0] ushr shift) and 0xFF
            val p10 = (bgPx[y0 * w + x1] ushr shift) and 0xFF
            val p01 = (bgPx[y1 * w + x0] ushr shift) and 0xFF
            val p11 = (bgPx[y1 * w + x1] ushr shift) and 0xFF
            val top = p00 + (p10 - p00) * fx
            val bot = p01 + (p11 - p01) * fx
            return (top + (bot - top) * fy).roundToInt().coerceIn(0, 255)
        }

        val normalStrength = 4.2f + bevelFrac * 5.2f
        val refrMag = minOf(w, h) * 0.048f * (0.4f + bevelFrac * 0.85f)
        val dispPx = (if (isHolo || isGem) 4.2f else 1.6f) * (0.5f + roughFrac * 0.8f)

        val defaultTintHex = when (mat) {
            Material3DType.ICE_FROSTED_GLACIER -> 0xFFBAE6FD.toInt()
            Material3DType.WATER_SPLASH_LIQUID -> 0xFF7DD3FC.toInt()
            Material3DType.CRYSTAL_AMETHYST_PURPLE -> 0xFFA855F7.toInt()
            Material3DType.GEM_DIAMOND_FACET -> 0xFFE0F2FE.toInt()
            Material3DType.GEM_EMERALD -> 0xFF10B981.toInt()
            Material3DType.GEM_RUBY -> 0xFFF43F5E.toInt()
            Material3DType.GLASS_3D_TINTED -> if (tintColorOverride != Color.WHITE) tintColorOverride else 0xFF38BDF8.toInt()
            else -> tintColorOverride
        }
        val tintOp = when {
            isGem -> 0.48f
            mat == Material3DType.GLASS_3D_TINTED -> (tintOpacityOverride / 100f).coerceIn(0.22f, 0.72f)
            isFrosted -> 0.28f
            isWater -> 0.16f
            else -> (tintOpacityOverride / 100f).coerceIn(0f, 0.4f)
        }
        val shiftedTint = if (applyHueShift) {
            shiftHueRgb(((defaultTintHex ushr 16) and 0xFF).toFloat(), ((defaultTintHex ushr 8) and 0xFF).toFloat(), (defaultTintHex and 0xFF).toFloat(), cosHue, sinHue)
        } else defaultTintHex
        val tintR = (shiftedTint ushr 16) and 0xFF
        val tintG = (shiftedTint ushr 8) and 0xFF
        val tintB = shiftedTint and 0xFF

        val hx = nlx; val hy = nly; val hz = nlz + 1f
        val hLen = sqrt(hx * hx + hy * hy + hz * hz).coerceAtLeast(1e-4f)
        val nhx = hx / hLen; val nhy = hy / hLen; val nhz = hz / hLen
        val shininess = 32f + glossFrac * 72f

        for (y in 0 until h) {
            val ym = (y - 1).coerceAtLeast(0)
            val yp = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val i = y * w + x
                val a = alpha[i]
                if (a <= 0.01f) {
                    outPx[i] = 0
                    continue
                }
                val xm = (x - 1).coerceAtLeast(0)
                val xp = (x + 1).coerceAtMost(w - 1)
                var gx = (smoothH[y * w + xp] - smoothH[y * w + xm]) * normalStrength
                var gy = (smoothH[yp * w + x] - smoothH[ym * w + x]) * normalStrength
                var facetFlash = 0f

                if (isGem) {
                    val cell = worleyEdgeAndHash(x * freqBase * 6.5f, y * freqBase * 6.5f)
                    val cxN = ((cell ushr 8) and 0xFF) / 255f - 0.5f
                    val cyN = (cell and 0xFF) / 255f - 0.5f
                    val cHash = ((cell ushr 16) and 0xFF) / 255f
                    gx += cxN * (1.8f + bevelFrac * 1.4f)
                    gy += cyN * (1.8f + bevelFrac * 1.4f)
                    if (cHash > 0.86f && glossFrac > 0.35f) facetFlash = 58f
                } else if (isWater) {
                    gx += sin(x * freqBase * 3.5f + cos(y * freqBase * 3.2f) * 2f) * 0.45f
                    gy += cos(y * freqBase * 3.5f - sin(x * freqBase * 3.2f) * 2f) * 0.45f
                }

                val nLen = sqrt(gx * gx + gy * gy + 1f)
                val nx = -gx / nLen; val ny = -gy / nLen; val nz = 1f / nLen
                val sx = (x + nx * refrMag).coerceIn(0f, (w - 1).toFloat())
                val sy = (y + ny * refrMag).coerceIn(0f, (h - 1).toFloat())

                var rr: Float
                var gg: Float
                var bb: Float
                if (isFrosted) {
                    val j = 2.5f + bevelFrac * 3.5f
                    rr = (sampleBg(sx - j, sy, 16) + sampleBg(sx + j, sy, 16) + sampleBg(sx, sy - j, 16) + sampleBg(sx, sy + j, 16) + sampleBg(sx, sy, 16)) / 5f
                    gg = (sampleBg(sx - j, sy, 8) + sampleBg(sx + j, sy, 8) + sampleBg(sx, sy - j, 8) + sampleBg(sx, sy + j, 8) + sampleBg(sx, sy, 8)) / 5f
                    bb = (sampleBg(sx - j, sy, 0) + sampleBg(sx + j, sy, 0) + sampleBg(sx, sy - j, 0) + sampleBg(sx, sy + j, 0) + sampleBg(sx, sy, 0)) / 5f
                    val spark = hash2i(x, y)
                    if (spark > 0.96f) { rr += 50f; gg += 60f; bb += 70f }
                } else {
                    rr = sampleBg((sx + nx * dispPx).coerceIn(0f, (w - 1).toFloat()), (sy + ny * dispPx).coerceIn(0f, (h - 1).toFloat()), 16).toFloat()
                    gg = sampleBg(sx, sy, 8).toFloat()
                    bb = sampleBg((sx - nx * dispPx).coerceIn(0f, (w - 1).toFloat()), (sy - ny * dispPx).coerceIn(0f, (h - 1).toFloat()), 0).toFloat()
                }

                rr = rr * (1f - tintOp) + tintR * tintOp
                gg = gg * (1f - tintOp) + tintG * tintOp
                bb = bb * (1f - tintOp) + tintB * tintOp

                val ndh = (nx * nhx + ny * nhy + nz * nhz).coerceIn(0f, 1f)
                val spec = ndh.pow(shininess) * (0.55f + glossFrac * 1.15f)
                val fresnel = (1f - nz).coerceIn(0f, 1f).pow(1.85f)
                val rim = (1f - (dist[i] / (maxBevelPx * 0.45f)).coerceIn(0f, 1f))

                if (isHolo) {
                    val phase = (nx * 2.5f + ny * 2.5f + (x + y) * 0.015f) * Math.PI.toFloat()
                    val holoR = (0.5f + 0.5f * sin(phase)) * 255f
                    val holoG = (0.5f + 0.5f * sin(phase + 2.094f)) * 255f
                    val holoB = (0.5f + 0.5f * sin(phase + 4.188f)) * 255f
                    val holoMask = (fresnel * 0.85f + rim * 0.55f).coerceIn(0f, 1f)
                    rr = rr * (1f - holoMask * 0.52f) + holoR * holoMask * 0.65f
                    gg = gg * (1f - holoMask * 0.52f) + holoG * holoMask * 0.65f
                    bb = bb * (1f - holoMask * 0.52f) + holoB * holoMask * 0.65f
                }

                val hi = spec * 215f + fresnel * 115f + rim * 55f * glossFrac + facetFlash
                rr += hi; gg += hi; bb += hi

                if (imageDetailBlend > 0.04f) {
                    val pOrig = srcPx[i]
                    val mix = imageDetailBlend * 0.55f
                    rr = rr * (1f - mix) + (((pOrig ushr 16) and 0xFF) + hi * 0.5f) * mix
                    gg = gg * (1f - mix) + (((pOrig ushr 8) and 0xFF) + hi * 0.5f) * mix
                    bb = bb * (1f - mix) + ((pOrig and 0xFF) + hi * 0.5f) * mix
                }

                val outA = (a * 255f).roundToInt().coerceIn(0, 255)
                outPx[i] = (outA shl 24) or
                    (rr.roundToInt().coerceIn(0, 255) shl 16) or
                    (gg.roundToInt().coerceIn(0, 255) shl 8) or
                    bb.roundToInt().coerceIn(0, 255)
            }
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun applyAgslMetalFinish(src: Bitmap, lx: Float, ly: Float, boost: Float): Bitmap? {
        return runCatching {
            val agsl = """
                uniform shader uImg;
                uniform float2 uLight;
                uniform float uBoost;
                half4 main(float2 p) {
                    half4 c = uImg.eval(p);
                    if (c.a < 0.01) return c;
                    float2 grad = float2(
                        dot(uImg.eval(p + float2(1.0, 0.0)).rgb - uImg.eval(p - float2(1.0, 0.0)).rgb, float3(0.3, 0.59, 0.11)),
                        dot(uImg.eval(p + float2(0.0, 1.0)).rgb - uImg.eval(p - float2(0.0, 1.0)).rgb, float3(0.3, 0.59, 0.11))
                    );
                    float2 gVec = float2(-grad.x, -grad.y);
                    float gLen = length(gVec);
                    float2 nDir = (gLen > 0.0001) ? (gVec / gLen) : float2(0.0);
                    float glint = clamp(dot(nDir, uLight), 0.0, 1.0);
                    float3 straight = c.rgb / max(float(c.a), 0.001);
                    float3 rgb = clamp(straight + float3(pow(glint, 4.0) * uBoost * length(grad) * 1.4), 0.0, 1.0);
                    return half4(half3(rgb * float(c.a)), c.a);
                }
            """.trimIndent()
            val shader = RuntimeShader(agsl)
            shader.setInputShader("uImg", BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
            shader.setFloatUniform("uLight", lx, ly)
            shader.setFloatUniform("uBoost", boost)
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            Canvas(out).drawRect(0f, 0f, src.width.toFloat(), src.height.toFloat(), Paint().apply { this.shader = shader })
            out
        }.getOrNull()
    }

    // ==================== CACHED PROCEDURAL SWATCH THUMBNAILS (60fps GRID) ====================

    private val swatchScope = CoroutineScope(SupervisorJob() + DeviceTierManager.effectWorkerDispatcher)
    private val swatchCache = LruCache<Material3DType, ImageBitmap>(88)
    private val pendingSwatches = ConcurrentHashMap<Material3DType, Boolean>()
    private val _swatchRevision = MutableStateFlow(0)
    val swatchRevision: StateFlow<Int> = _swatchRevision.asStateFlow()

    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            material3dCache.evictAll()
            fast3dCache.evictAll()
            lastReady3d.clear()
            pending3dKeys.clear()
            swatchCache.evictAll()
            vectorTileCache.values.forEach { if (!it.isRecycled) it.recycle() }
            vectorTileCache.clear()
            templateGlyphBmp = null
            templateBackdropBmp = null
        } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            fast3dCache.evictAll()
            material3dCache.trimToSize(material3dCache.maxSize() / 3)
            swatchCache.trimToSize(24)
        } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            material3dCache.trimToSize(material3dCache.maxSize() / 2)
        }
    }

    // ==================== HARDWARE-ACCELERATED VECTOR 3D / PSD SHADER ENGINE ====================

    private enum class VectorTexturePattern {
        SATIN_METAL,
        GLITTER_GOLD,
        BRUSHED_STREAKS,
        MOLTEN_RIPPLE,
        STONE_GRAIN,
        LAVA_CRACKS,
        WOOD_RING,
        PAPER_FIBERS,
        CANDY_GLOSS,
        NEON_SCAN
    }

    private val vectorTileCache = ConcurrentHashMap<VectorTexturePattern, Bitmap>()

    private fun patternFor(mat: Material3DType): VectorTexturePattern = when (mat) {
        Material3DType.GOLD_GLITTER -> VectorTexturePattern.GLITTER_GOLD
        Material3DType.SILVER_BRUSHED, Material3DType.ANTIQUE_BRASS,
        Material3DType.DARK_TITANIUM, Material3DType.ENGRAVED_SILVER -> VectorTexturePattern.BRUSHED_STREAKS
        Material3DType.GOLD_MOLTEN, Material3DType.LIQUID_MERCURY,
        Material3DType.WATER_SPLASH_LIQUID, Material3DType.HONEY_AMBER -> VectorTexturePattern.MOLTEN_RIPPLE
        Material3DType.STONE_GRANITE, Material3DType.STONE_CLIFF_CARVED,
        Material3DType.ANCIENT_SANDSTONE, Material3DType.BRUTALIST_CONCRETE,
        Material3DType.TERRACOTTA_BRICK, Material3DType.MOSS_FOREST_STONE,
        Material3DType.MOSSY_RUINS_GLOW, Material3DType.GOLD_VEIN_ROCK -> VectorTexturePattern.STONE_GRAIN
        Material3DType.VOLCANIC_MAGMA_LAVA, Material3DType.BLAZING_FLAME,
        Material3DType.SCORCHED_IRON_EMBERS, Material3DType.NEON_MAGMA,
        Material3DType.RUSTED_METAL_BLOCK -> VectorTexturePattern.LAVA_CRACKS
        Material3DType.WOOD_NATURAL_OAK, Material3DType.WOOD_DARK_WALNUT,
        Material3DType.WOOD_AGED_BARK, Material3DType.WOOD_POLISHED_MAHOGANY,
        Material3DType.WOOD_CHARRED, Material3DType.WOOD_BAMBOO -> VectorTexturePattern.WOOD_RING
        Material3DType.MATTE_WHITE_EMBOSS, Material3DType.CHALK_PASTEL_MATTE,
        Material3DType.FLUFFY_SKY_CLOUD, Material3DType.PLUSH_PURPLE_FUR,
        Material3DType.VELVET_SUEDE, Material3DType.STITCHED_LEATHER,
        Material3DType.DENIM_WOVEN, Material3DType.KNITTED_WOOL -> VectorTexturePattern.PAPER_FIBERS
        Material3DType.JELLY_GLOSSY_3D, Material3DType.BALLOON_FOIL_PINK,
        Material3DType.BALLOON_PASTEL_BUBBLE, Material3DType.GLOSSY_GREEN_BUBBLE,
        Material3DType.SOFT_3D_CLAY, Material3DType.CARTOON_COMIC_3D,
        Material3DType.GLASS_3D_CLEAR, Material3DType.GLASS_3D_PRISM,
        Material3DType.ICE_FROSTED_GLACIER, Material3DType.GLASS_3D_TINTED -> VectorTexturePattern.CANDY_GLOSS
        Material3DType.NEON_CHROME_PINK_CYAN, Material3DType.TECH_BLUE_METALLIC,
        Material3DType.CARBON_FIBER_3D, Material3DType.ACID_TOXIC_GLOW -> VectorTexturePattern.NEON_SCAN
        else -> VectorTexturePattern.SATIN_METAL
    }

    private fun getOrCreateSeamlessTile(pattern: VectorTexturePattern): Bitmap {
        vectorTileCache[pattern]?.takeIf { !it.isRecycled }?.let { return it }
        synchronized(vectorTileCache) {
            vectorTileCache[pattern]?.takeIf { !it.isRecycled }?.let { return it }
            val sz = 256
            val px = IntArray(sz * sz)
            val twoPi = (Math.PI * 2.0).toFloat()
            for (y in 0 until sz) {
                val ny = y.toFloat() / sz
                val row = y * sz
                for (x in 0 until sz) {
                    val nx = x.toFloat() / sz
                    // Seamless periodic coordinates via sin/cos torus mapping
                    val tx = cos(nx * twoPi) * 2.2f + 4.1f
                    val ty = sin(nx * twoPi) * 2.2f + 4.1f
                    val tz = cos(ny * twoPi) * 2.2f + sin(ny * twoPi) * 1.7f + 5.3f
                    val n1 = fbm2D(tx + tz * 0.6f, ty + tz * 0.6f, 2)
                    val gVal: Float
                    var rOut = 128
                    var gOut = 128
                    var bOut = 128
                    when (pattern) {
                        VectorTexturePattern.SATIN_METAL -> {
                            val micro = (hash2i(x and 255, y and 255) - 0.5f) * 16f
                            val v = (128f + (n1 - 0.5f) * 34f + micro).roundToInt().coerceIn(85, 175)
                            rOut = v; gOut = v; bOut = v
                        }
                        VectorTexturePattern.GLITTER_GOLD -> {
                            val cellX = x / 4
                            val cellY = y / 4
                            val sp = hash2i(cellX and 63, cellY and 63)
                            if (sp > 0.84f) {
                                val boost = ((sp - 0.84f) / 0.16f)
                                rOut = (195 + boost * 60).roundToInt().coerceIn(0, 255)
                                gOut = (180 + boost * 75).roundToInt().coerceIn(0, 255)
                                bOut = (120 + boost * 135).roundToInt().coerceIn(0, 255)
                            } else {
                                val base = (92f + sp * 68f).roundToInt().coerceIn(65, 165)
                                rOut = base; gOut = (base * 0.96f).roundToInt(); bOut = (base * 0.84f).roundToInt()
                            }
                        }
                        VectorTexturePattern.BRUSHED_STREAKS -> {
                            val streak = sin((ny * twoPi * 18f) + n1 * 1.4f) * 0.5f +
                                hash2i((x / 16) and 15, y and 255) * 0.5f
                            val v = (102f + streak * 56f).roundToInt().coerceIn(65, 190)
                            rOut = v; gOut = v; bOut = v
                        }
                        VectorTexturePattern.MOLTEN_RIPPLE -> {
                            val wave = sin(nx * twoPi * 3f + sin(ny * twoPi * 2f) * 2.2f) * 0.5f + 0.5f
                            val v = (104f + wave * 54f + (n1 - 0.5f) * 24f).roundToInt().coerceIn(70, 195)
                            rOut = v; gOut = v; bOut = v
                        }
                        VectorTexturePattern.STONE_GRAIN -> {
                            val speck = hash2i(x and 255, y and 255)
                            val grit = if (speck > 0.86f) 48f else if (speck < 0.14f) -46f else 0f
                            val v = (118f + (n1 - 0.5f) * 64f + grit).roundToInt().coerceIn(40, 225)
                            rOut = v; gOut = v; bOut = v
                        }
                        VectorTexturePattern.LAVA_CRACKS -> {
                            val w = worleyEdgeAndHash(nx * 6f, ny * 6f)
                            val edge = ((w ushr 24) and 0xFFFF) / 1000f
                            val crack = (1f - (edge / 0.18f).coerceIn(0f, 1f)).pow(1.6f)
                            rOut = (96f + crack * 159f).roundToInt().coerceIn(0, 255)
                            gOut = (84f + crack * 145f).roundToInt().coerceIn(0, 255)
                            bOut = (82f + crack * 65f).roundToInt().coerceIn(0, 255)
                        }
                        VectorTexturePattern.WOOD_RING -> {
                            val ring = sin(ny * twoPi * 6f + n1 * 4.5f) * 0.5f + 0.5f
                            val v = (96f + ring * 68f).roundToInt().coerceIn(55, 195)
                            rOut = v; gOut = (v * 0.94f).roundToInt(); bOut = (v * 0.86f).roundToInt()
                        }
                        VectorTexturePattern.PAPER_FIBERS -> {
                            val fib = hash2i(x and 255, y and 255)
                            val v = (122f + (n1 - 0.5f) * 28f + (fib - 0.5f) * 22f).roundToInt().coerceIn(85, 172)
                            rOut = v; gOut = v; bOut = v
                        }
                        VectorTexturePattern.CANDY_GLOSS -> {
                            gVal = sin((nx + ny) * twoPi * 2f) * 0.5f + 0.5f
                            val v = (118f + gVal * 32f).roundToInt().coerceIn(95, 170)
                            rOut = v; gOut = v; bOut = v
                        }
                        VectorTexturePattern.NEON_SCAN -> {
                            val scan = if ((y and 3) == 0) 148 else 118
                            rOut = scan; gOut = scan; bOut = (scan + 8).coerceAtMost(255)
                        }
                    }
                    px[row + x] = (0xFF shl 24) or (rOut shl 16) or (gOut shl 8) or bOut
                }
            }
            val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
            bmp.setPixels(px, 0, sz, 0, 0, sz, sz)
            vectorTileCache[pattern] = bmp
            return bmp
        }
    }

    private fun psdRampColors(mat: Material3DType, glossFrac: Float): Pair<IntArray, FloatArray> {
        val stops: List<EnvStop> = RAMPS[mat] ?: when (mat) {
            Material3DType.CARTOON_COMIC_3D -> listOf(
                stop(0.00f, 0xFFF200), stop(0.45f, 0xFFAE00), stop(0.55f, 0xFFFF88), stop(1.00f, 0xFF6A00)
            )
            Material3DType.VOLCANIC_MAGMA_LAVA, Material3DType.BLAZING_FLAME, Material3DType.SCORCHED_IRON_EMBERS -> listOf(
                stop(0.00f, 0x3D0903), stop(0.26f, 0xC81E09), stop(0.48f, 0xFF6D00),
                stop(0.62f, 0xFFF176), stop(0.80f, 0xD83107), stop(1.00f, 0x4A0C04)
            )
            Material3DType.NEON_MAGMA -> listOf(
                stop(0.00f, 0x2E064E), stop(0.32f, 0xD946EF), stop(0.52f, 0xFFFFFF),
                stop(0.75f, 0x9333EA), stop(1.00f, 0xF472B6)
            )
            Material3DType.JELLY_GLOSSY_3D -> listOf(
                stop(0.00f, 0xFF3366), stop(0.38f, 0xFF6B35), stop(0.52f, 0xFFE6EC),
                stop(0.68f, 0xFF477E), stop(1.00f, 0xD90429)
            )
            Material3DType.BALLOON_FOIL_PINK -> listOf(
                stop(0.00f, 0x9D174D), stop(0.32f, 0xF472B6), stop(0.50f, 0xFFFFFF),
                stop(0.66f, 0xEC4899), stop(1.00f, 0x831843)
            )
            Material3DType.BALLOON_PASTEL_BUBBLE -> listOf(
                stop(0.00f, 0x60A5FA), stop(0.38f, 0xC4B5FD), stop(0.52f, 0xFFFFFF),
                stop(0.72f, 0x93C5FD), stop(1.00f, 0x38BDF8)
            )
            Material3DType.GLOSSY_GREEN_BUBBLE, Material3DType.ACID_TOXIC_GLOW -> listOf(
                stop(0.00f, 0x15803D), stop(0.34f, 0x4ADE80), stop(0.50f, 0xECFCCB),
                stop(0.70f, 0x22C55E), stop(1.00f, 0x14532D)
            )
            Material3DType.SOFT_3D_CLAY -> listOf(
                stop(0.00f, 0xFCA5A5), stop(0.45f, 0xF87171), stop(0.58f, 0xFEE2E2), stop(1.00f, 0xEA580C)
            )
            Material3DType.MATTE_WHITE_EMBOSS -> listOf(
                stop(0.00f, 0xFFFFFF), stop(0.45f, 0xF1F5F9), stop(0.72f, 0xE2E8F0), stop(1.00f, 0xCBD5E1)
            )
            Material3DType.STONE_CLIFF_CARVED, Material3DType.STONE_GRANITE, Material3DType.BRUTALIST_CONCRETE -> listOf(
                stop(0.00f, 0x94A3B8), stop(0.30f, 0x64748B), stop(0.50f, 0xCBD5E1),
                stop(0.72f, 0x475569), stop(1.00f, 0x334155)
            )
            Material3DType.ANCIENT_SANDSTONE, Material3DType.TERRACOTTA_BRICK -> listOf(
                stop(0.00f, 0xFDE68A), stop(0.40f, 0xD97706), stop(0.68f, 0x92400E), stop(1.00f, 0xB45309)
            )
            Material3DType.MARBLE_WHITE_CARRARA -> listOf(
                stop(0.00f, 0xFFFFFF), stop(0.38f, 0xE2E8F0), stop(0.55f, 0xFFFFFF), stop(1.00f, 0xCBD5E1)
            )
            Material3DType.MARBLE_BLACK_GOLD, Material3DType.GOLD_VEIN_ROCK, Material3DType.OBSIDIAN_GOLD_RIM -> listOf(
                stop(0.00f, 0x0F172A), stop(0.35f, 0x334155), stop(0.50f, 0xFCD34D),
                stop(0.62f, 0x1E293B), stop(1.00f, 0x090D16)
            )
            Material3DType.WOOD_NATURAL_OAK, Material3DType.WOOD_BAMBOO -> listOf(
                stop(0.00f, 0xD99B58), stop(0.38f, 0xA66732), stop(0.56f, 0xE8B478), stop(1.00f, 0x7A471E)
            )
            Material3DType.WOOD_DARK_WALNUT, Material3DType.WOOD_AGED_BARK, Material3DType.WOOD_CHARRED -> listOf(
                stop(0.00f, 0x7C4D31), stop(0.42f, 0x4A2B18), stop(0.62f, 0x8F5B3C), stop(1.00f, 0x2B180C)
            )
            Material3DType.WOOD_POLISHED_MAHOGANY -> listOf(
                stop(0.00f, 0x9E2A1B), stop(0.44f, 0x5E160E), stop(0.56f, 0xDC6B54), stop(1.00f, 0x3D0D08)
            )
            Material3DType.LEAF_TROPICAL_GREEN, Material3DType.MOSS_FOREST_STONE, Material3DType.GRASS_TURF -> listOf(
                stop(0.00f, 0x4ADE80), stop(0.40f, 0x16A34A), stop(0.56f, 0x86EFAC), stop(1.00f, 0x14532D)
            )
            Material3DType.GLASS_3D_CLEAR, Material3DType.ICE_FROSTED_GLACIER -> listOf(
                stop(0.00f, 0xFFFFFF), stop(0.28f, 0xBAE6FD), stop(0.48f, 0xFFFFFF),
                stop(0.70f, 0x7DD3FC), stop(1.00f, 0xE0F2FE)
            )
            Material3DType.GLASS_3D_PRISM, Material3DType.HOLOGRAPHIC_FOIL -> listOf(
                stop(0.00f, 0xF472B6), stop(0.25f, 0xFDE047), stop(0.50f, 0xFFFFFF),
                stop(0.72f, 0x34D399), stop(1.00f, 0x60A5FA)
            )
            Material3DType.WATER_SPLASH_LIQUID, Material3DType.GLASS_3D_TINTED -> listOf(
                stop(0.00f, 0xE0F2FE), stop(0.32f, 0x38BDF8), stop(0.50f, 0xFFFFFF),
                stop(0.70f, 0x0284C7), stop(1.00f, 0x7DD3FC)
            )
            Material3DType.CRYSTAL_AMETHYST_PURPLE, Material3DType.PLUSH_PURPLE_FUR -> listOf(
                stop(0.00f, 0xF3E8FF), stop(0.35f, 0xA855F7), stop(0.50f, 0xFFFFFF),
                stop(0.75f, 0x6B21A8), stop(1.00f, 0xC084FC)
            )
            Material3DType.GEM_EMERALD -> listOf(
                stop(0.00f, 0xD1FAE5), stop(0.35f, 0x10B981), stop(0.50f, 0xFFFFFF),
                stop(0.75f, 0x047857), stop(1.00f, 0x34D399)
            )
            Material3DType.GEM_RUBY -> listOf(
                stop(0.00f, 0xFFE4E6), stop(0.35f, 0xF43F5E), stop(0.50f, 0xFFFFFF),
                stop(0.75f, 0x9F1239), stop(1.00f, 0xFB7185)
            )
            Material3DType.GEM_DIAMOND_FACET -> listOf(
                stop(0.00f, 0xFFFFFF), stop(0.28f, 0x93C5FD), stop(0.50f, 0xFFFFFF),
                stop(0.72f, 0xDBEAFE), stop(1.00f, 0x60A5FA)
            )
            else -> listOf(
                stop(0.00f, 0xE2E8F0), stop(0.45f, 0x94A3B8), stop(0.56f, 0xFFFFFF), stop(1.00f, 0x475569)
            )
        }
        val shineBoost = ((glossFrac - 0.5f) * 0.55f).coerceIn(-0.35f, 0.48f)
        val colors = IntArray(stops.size)
        val positions = FloatArray(stops.size)
        for (i in stops.indices) {
            val s = stops[i]
            positions[i] = s.pos
            val lum = s.r * 0.299f + s.g * 0.587f + s.b * 0.114f
            val boost = if (lum > 0.62f && shineBoost > 0f) shineBoost else if (lum < 0.35f && shineBoost > 0f) -shineBoost * 0.45f else shineBoost * 0.3f
            val r = ((s.r + boost) * 255f).roundToInt().coerceIn(0, 255)
            val g = ((s.g + boost) * 255f).roundToInt().coerceIn(0, 255)
            val b = ((s.b + boost) * 255f).roundToInt().coerceIn(0, 255)
            colors[i] = Color.argb(255, r, g, b)
        }
        return colors to positions
    }

    private fun buildHueAndRoughnessColorFilter(
        hueShiftDeg: Float,
        roughFrac: Float,
        glossFrac: Float
    ): ColorMatrixColorFilter? {
        val applyHue = abs(hueShiftDeg) > 0.8f
        val sat = (1f - (roughFrac - 0.25f) * 0.28f + (glossFrac - 0.7f) * 0.12f).coerceIn(0.62f, 1.30f)
        val contrast = (1f + (glossFrac - 0.6f) * 0.24f - roughFrac * 0.20f).coerceIn(0.76f, 1.28f)
        val needFilter = applyHue || abs(sat - 1f) > 0.02f || abs(contrast - 1f) > 0.02f
        if (!needFilter) return null

        val cm = ColorMatrix()
        if (abs(sat - 1f) > 0.02f) {
            cm.setSaturation(sat)
        }
        if (abs(contrast - 1f) > 0.02f) {
            val t = (1f - contrast) * 128f
            val cMat = ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, t,
                    0f, contrast, 0f, 0f, t,
                    0f, 0f, contrast, 0f, t,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            cm.postConcat(cMat)
        }
        if (applyHue) {
            val rad = Math.toRadians(hueShiftDeg.toDouble())
            val cosH = cos(rad).toFloat()
            val sinH = sin(rad).toFloat()
            val lumR = 0.213f; val lumG = 0.715f; val lumB = 0.072f
            val hueMat = ColorMatrix(
                floatArrayOf(
                    lumR + cosH * (1 - lumR) + sinH * (-lumR), lumG + cosH * (-lumG) + sinH * (-lumG), lumB + cosH * (-lumB) + sinH * (1 - lumB), 0f, 0f,
                    lumR + cosH * (-lumR) + sinH * (0.143f), lumG + cosH * (1 - lumG) + sinH * (0.140f), lumB + cosH * (-lumB) + sinH * (-0.283f), 0f, 0f,
                    lumR + cosH * (-lumR) + sinH * (-(1 - lumR)), lumG + cosH * (-lumG) + sinH * (lumG), lumB + cosH * (1 - lumB) + sinH * (lumB), 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            cm.postConcat(hueMat)
        }
        return ColorMatrixColorFilter(cm)
    }

    /**
     * Full-resolution hardware-accelerated vector Canvas + Shader 3D/PSD text renderer.
     * - Zero downscaled bitmaps, zero CPU per-pixel loops, zero base-text ghosting.
     * - Razor-sharp at 100%-800% zoom and high-DPI export on both short titles and 4,000-char paragraphs.
     */
    fun drawVectorMaterial3DText(
        canvas: Canvas,
        basePaint: TextPaint,
        strokePaint: TextPaint?,
        cfg: Material3DConfig,
        boundsL: Float,
        boundsT: Float,
        boundsR: Float,
        boundsB: Float,
        textLength: Int,
        hasShadow: Boolean,
        shadowBlur: Float,
        shadowDx: Float,
        shadowDy: Float,
        shadowColor: Int,
        drawPass: (paint: TextPaint, isStrokeOnly: Boolean) -> Unit
    ) {
        val mat = cfg.material
        val bevelFrac = (cfg.bevelDepth.finiteOr(mat.defaultBevel) / 100f).coerceIn(0f, 1.8f)
        val extrusionFrac = (cfg.extrusionDepth.finiteOr(mat.defaultExtrusion) / 100f).coerceIn(0f, 1.8f)
        val glossFrac = (cfg.glossShine.finiteOr(mat.defaultGloss) / 100f).coerceIn(0f, 1.6f)
        val roughFrac = (cfg.surfaceRoughness.finiteOr(mat.defaultRoughness) / 100f).coerceIn(0f, 1.6f)
        val scaleFrac = (cfg.textureScale.finiteOr(mat.defaultScale) / 100f).coerceIn(0.10f, 4.0f)
        val hueShiftDeg = cfg.tintHueShift.finiteOr(0f).coerceIn(-360f, 360f)
        val applyHueShift = abs(hueShiftDeg) > 0.8f
        val cosHue = if (applyHueShift) cos(Math.toRadians(hueShiftDeg.toDouble())).toFloat() else 1f
        val sinHue = if (applyHueShift) sin(Math.toRadians(hueShiftDeg.toDouble())).toFloat() else 0f

        val rad = Math.toRadians(cfg.lightAngle.finiteOr(45f).toDouble())
        val dirX = cos(rad).toFloat()
        val dirY = sin(rad).toFloat()
        val fontSize = basePaint.textSize.coerceAtLeast(8f)
        val isLargeText = textLength > 600

        val extPx = (fontSize * 0.24f * extrusionFrac).coerceIn(0f, 96f)
        val extSteps = if (extPx < 0.75f) 0 else if (isLargeText) (extPx / 2.6f).roundToInt().coerceIn(2, 12) else (extPx / 1.15f).roundToInt().coerceIn(2, 28)
        val totalExtDx = dirX * extPx
        val totalExtDy = dirY * extPx

        val colorFilter = buildHueAndRoughnessColorFilter(hueShiftDeg, roughFrac, glossFrac)
        val workPaint = TextPaint(basePaint).apply {
            shader = null
            clearShadowLayer()
            this.colorFilter = null
        }

        // 1. Live-editable Drop Shadow (at back of extrusion) or Neon Outer Glow
        if (hasShadow) {
            workPaint.set(basePaint)
            workPaint.shader = null
            workPaint.colorFilter = null
            workPaint.style = Paint.Style.FILL
            workPaint.color = shadowColor
            workPaint.setShadowLayer(shadowBlur.coerceAtLeast(0.5f), shadowDx, shadowDy, shadowColor)
            canvas.save()
            canvas.translate(totalExtDx, totalExtDy)
            drawPass(workPaint, false)
            canvas.restore()
            workPaint.clearShadowLayer()
        } else if (mat == Material3DType.NEON_CHROME_PINK_CYAN || mat == Material3DType.NEON_MAGMA || mat == Material3DType.ACID_TOXIC_GLOW) {
            val glowCol = when (mat) {
                Material3DType.ACID_TOXIC_GLOW -> 0xBB4ADE80.toInt()
                Material3DType.NEON_MAGMA -> 0xBBE879F9.toInt()
                else -> 0xBBEC4899.toInt()
            }
            workPaint.set(basePaint)
            workPaint.shader = null
            workPaint.colorFilter = colorFilter
            workPaint.style = Paint.Style.FILL
            workPaint.color = glowCol
            workPaint.setShadowLayer((fontSize * 0.22f).coerceIn(4f, 32f), 0f, 0f, glowCol)
            drawPass(workPaint, false)
            workPaint.clearShadowLayer()
            workPaint.colorFilter = null
        }

        // 2. Crisp Multi-Pass Vector 3D Extrusion
        if (extSteps > 0) {
            val baseSideCol = sideWallColorFor(mat, applyHueShift, cosHue, sinHue)
            val sR = (baseSideCol ushr 16) and 0xFF
            val sG = (baseSideCol ushr 8) and 0xFF
            val sB = baseSideCol and 0xFF
            val alphaMult = basePaint.alpha.coerceIn(0, 255)
            workPaint.set(basePaint)
            workPaint.shader = null
            workPaint.colorFilter = null
            workPaint.clearShadowLayer()
            workPaint.style = Paint.Style.FILL
            if (mat == Material3DType.CARTOON_COMIC_3D) {
                workPaint.style = Paint.Style.FILL_AND_STROKE
                workPaint.strokeWidth = (fontSize * 0.055f).coerceIn(1.5f, 10f)
                workPaint.strokeJoin = Paint.Join.ROUND
                workPaint.strokeCap = Paint.Cap.ROUND
            }
            for (step in extSteps downTo 1) {
                val frac = step.toFloat() / extSteps.toFloat()
                val shade = (1f - frac * 0.48f).coerceIn(0.32f, 1f)
                workPaint.color = Color.argb(
                    alphaMult,
                    (sR * shade).roundToInt().coerceIn(0, 255),
                    (sG * shade).roundToInt().coerceIn(0, 255),
                    (sB * shade).roundToInt().coerceIn(0, 255)
                )
                canvas.save()
                canvas.translate(totalExtDx * frac, totalExtDy * frac)
                drawPass(workPaint, false)
                canvas.restore()
            }
        }

        // 3. Optional User Outline Stroke (100% live-editable)
        if (strokePaint != null) {
            val sp = TextPaint(strokePaint).apply {
                clearShadowLayer()
            }
            drawPass(sp, true)
        }

        // 4. Sculpted Vector Inner/Edge Bevel (Highlight toward light + Deep Shadow away from light)
        if (bevelFrac > 0.04f) {
            val bevelOff = (fontSize * 0.032f * bevelFrac).coerceIn(0.6f, 5.5f)
            val bevelStroke = (fontSize * 0.042f * bevelFrac).coerceIn(0.75f, 6.5f)
            val darkAlpha = ((145f + bevelFrac * 70f) * (basePaint.alpha / 255f)).roundToInt().coerceIn(0, 230)
            val hiAlpha = ((155f + glossFrac * 85f) * (basePaint.alpha / 255f)).roundToInt().coerceIn(0, 245)

            // Dark bevel rim away from light
            workPaint.set(basePaint)
            workPaint.shader = null
            workPaint.colorFilter = null
            workPaint.style = Paint.Style.FILL_AND_STROKE
            workPaint.strokeWidth = bevelStroke
            workPaint.strokeJoin = Paint.Join.ROUND
            workPaint.strokeCap = Paint.Cap.ROUND
            workPaint.color = Color.argb(darkAlpha, 12, 8, 4)
            canvas.save()
            canvas.translate(dirX * bevelOff, dirY * bevelOff)
            drawPass(workPaint, false)
            canvas.restore()

            // Bright specular bevel catchlight toward light
            workPaint.color = when (mat) {
                Material3DType.GOLD_24K, Material3DType.GOLD_ROYAL_BEVEL,
                Material3DType.GOLD_GLITTER, Material3DType.GOLD_MOLTEN -> Color.argb(hiAlpha, 255, 249, 214)
                Material3DType.ROSE_GOLD -> Color.argb(hiAlpha, 255, 238, 234)
                Material3DType.ESPORTS_RED_CHROME -> Color.argb(hiAlpha, 255, 228, 230)
                Material3DType.ESPORTS_BLUE_CHROME -> Color.argb(hiAlpha, 224, 242, 254)
                else -> Color.argb(hiAlpha, 255, 255, 255)
            }
            if (applyHueShift) workPaint.colorFilter = colorFilter
            canvas.save()
            canvas.translate(-dirX * bevelOff, -dirY * bevelOff)
            drawPass(workPaint, false)
            canvas.restore()
            workPaint.colorFilter = null
        }

        // 5. Razor-Sharp Metallic / Gloss / Texture Face via ComposeShader + Matrix + ColorMatrixColorFilter
        val safeW = (boundsR - boundsL).coerceAtLeast(32f)
        val safeH = (boundsB - boundsT).coerceAtLeast(32f)
        val cx = (boundsL + boundsR) * 0.5f
        val cy = (boundsT + boundsB) * 0.5f
        val span = hypot(safeW, safeH) * 0.55f
        val gx0 = cx - dirX * span
        val gy0 = cy - dirY * span
        val gx1 = cx + dirX * span
        val gy1 = cy + dirY * span

        val (gradCols, gradPos) = psdRampColors(mat, glossFrac)
        val metallicGrad = LinearGradient(gx0, gy0, gx1, gy1, gradCols, gradPos, Shader.TileMode.MIRROR)

        val tilePattern = patternFor(mat)
        val tileBmp = getOrCreateSeamlessTile(tilePattern)
        val tileShader = BitmapShader(tileBmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        val tileMatrix = Matrix().apply {
            val s = (scaleFrac * (fontSize / 96f).coerceIn(0.45f, 3.5f)).coerceIn(0.15f, 8f)
            setScale(s, s)
            if (tilePattern == VectorTexturePattern.BRUSHED_STREAKS || tilePattern == VectorTexturePattern.GLITTER_GOLD) {
                postRotate(cfg.lightAngle * 0.35f, cx, cy)
            }
        }
        tileShader.setLocalMatrix(tileMatrix)

        val blendMode = when (tilePattern) {
            VectorTexturePattern.GLITTER_GOLD -> PorterDuff.Mode.SCREEN
            else -> PorterDuff.Mode.OVERLAY
        }
        val composed = ComposeShader(metallicGrad, tileShader, blendMode)

        workPaint.set(basePaint)
        workPaint.style = Paint.Style.FILL
        workPaint.clearShadowLayer()
        workPaint.color = Color.argb(basePaint.alpha.coerceIn(0, 255), 255, 255, 255)
        workPaint.shader = composed
        workPaint.colorFilter = colorFilter
        drawPass(workPaint, false)

        // 6. Crisp Inner Specular Bevel Rim for 3D Comic Pop & Royal Bevel / Glossy Candy
        if (mat == Material3DType.CARTOON_COMIC_3D || mat == Material3DType.GOLD_ROYAL_BEVEL ||
            mat == Material3DType.ESPORTS_RED_CHROME || mat == Material3DType.ESPORTS_BLUE_CHROME ||
            mat == Material3DType.JELLY_GLOSSY_3D
        ) {
            val rimAlpha = ((95f + glossFrac * 95f) * (basePaint.alpha / 255f)).roundToInt().coerceIn(0, 210)
            workPaint.shader = LinearGradient(
                gx0, gy0, gx1, gy1,
                intArrayOf(
                    Color.argb(rimAlpha, 255, 255, 255),
                    Color.TRANSPARENT,
                    Color.argb((rimAlpha * 0.55f).roundToInt(), 0, 0, 0)
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            workPaint.colorFilter = null
            workPaint.style = Paint.Style.STROKE
            workPaint.strokeWidth = (fontSize * 0.024f * (0.4f + bevelFrac * 0.6f)).coerceIn(0.6f, 3.2f)
            workPaint.strokeJoin = Paint.Join.ROUND
            workPaint.strokeCap = Paint.Cap.ROUND
            drawPass(workPaint, false)
        }
    }

    @Volatile
    private var templateGlyphBmp: Bitmap? = null
    @Volatile
    private var templateBackdropBmp: Bitmap? = null

    private fun ensureSwatchTemplates() {
        if (templateGlyphBmp == null || templateGlyphBmp?.isRecycled == true) {
            val sz = 96
            val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 54f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val fm = p.fontMetrics
            val cy = sz / 2f - (fm.ascent + fm.descent) * 0.5f
            c.drawText("Aa", sz / 2f, cy, p)
            templateGlyphBmp = bmp

            val bg = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
            val bc = Canvas(bg)
            val tile = 16
            val pDark = Paint().apply { color = 0xFF1F2937.toInt() }
            val pLight = Paint().apply { color = 0xFF334155.toInt() }
            for (ry in 0 until sz step tile) {
                for (rx in 0 until sz step tile) {
                    val isDark = ((rx / tile) + (ry / tile)) and 1 == 0
                    bc.drawRect(rx.toFloat(), ry.toFloat(), (rx + tile).toFloat(), (ry + tile).toFloat(), if (isDark) pDark else pLight)
                }
            }
            templateBackdropBmp = bg
        }
    }

    fun getOrRequestSwatchThumb(material: Material3DType): ImageBitmap? {
        swatchCache.get(material)?.let { return it }
        if (pendingSwatches.putIfAbsent(material, true) == null) {
            swatchScope.launch {
                try {
                    ensureSwatchTemplates()
                    val glyph = templateGlyphBmp ?: return@launch
                    val bg = if (material.usesBackdropRefraction()) templateBackdropBmp else null
                    val cfg = Material3DConfig(
                        enabled = true,
                        material = material,
                        bevelDepth = material.defaultBevel,
                        extrusionDepth = material.defaultExtrusion,
                        glossShine = material.defaultGloss,
                        textureScale = material.defaultScale,
                        surfaceRoughness = material.defaultRoughness,
                        lightAngle = 45f,
                        tintHueShift = 0f,
                        preserveImageDetail = 0f
                    )
                    val rendered = applyMaterial3D(glyph, bg, cfg)
                    if (!rendered.isRecycled) {
                        swatchCache.put(material, rendered.asImageBitmap())
                        _swatchRevision.value = _swatchRevision.value + 1
                    }
                } finally {
                    pendingSwatches.remove(material)
                }
            }
        }
        return null
    }
}
