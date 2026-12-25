package org.lumalab.app.engine

import android.graphics.*
import android.os.Build
import android.util.LruCache
import androidx.annotation.RequiresApi
import org.lumalab.app.model.ProAdjustments
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Hardware GPU (Android 13+ AGSL RuntimeShader) + Native Skia SIMD ColorMatrixColorFilter
 * engine for 60-120 FPS zero-allocation live slider previews.
 */
object GpuAdjustShaderEngine {

    private val matrixFilterCache = LruCache<Int, ColorMatrixColorFilter>(48)

    private const val AGSL_ADJUST_SRC = """
        uniform shader img;
        uniform float uExpMult;
        uniform float uContrast;
        uniform float uHighlights;
        uniform float uShadows;
        uniform float uWhites;
        uniform float uBlacks;
        uniform float uTemp;
        uniform float uTint;
        uniform float uSat;
        uniform float uVib;
        uniform float uDehaze;
        uniform float uHueRad;
        uniform float uIsBnW;

        half4 main(float2 coord) {
            half4 c = img.eval(coord);
            float a = c.a;
            if (a <= 0.001) return half4(0.0);
            float3 rgb = c.rgb / a;

            rgb *= uExpMult;
            rgb = (rgb - 0.5) * uContrast + 0.5;

            float lum = dot(rgb, float3(0.299, 0.587, 0.114));
            float hiMask = smoothstep(0.45, 1.0, lum);
            float shMask = 1.0 - smoothstep(0.0, 0.55, lum);
            float whMask = smoothstep(0.70, 1.0, lum);
            float blMask = 1.0 - smoothstep(0.0, 0.30, lum);
            rgb += (uHighlights * hiMask + uShadows * shMask + uWhites * whMask + uBlacks * blMask) * 0.45;

            if (abs(uDehaze) > 0.001) {
                rgb = (rgb - 0.5) * (1.0 + uDehaze * 0.35) + 0.5 - uDehaze * 0.06;
            }

            rgb.r += uTemp * 0.18 - uTint * 0.08;
            rgb.g += uTint * 0.12;
            rgb.b -= uTemp * 0.18 + uTint * 0.08;

            if (abs(uHueRad) > 0.001) {
                float cosA = cos(uHueRad);
                float sinA = sin(uHueRad);
                float3 k = float3(0.57735027);
                rgb = rgb * cosA + cross(k, rgb) * sinA + k * dot(k, rgb) * (1.0 - cosA);
            }

            float l2 = dot(rgb, float3(0.299, 0.587, 0.114));
            if (uIsBnW > 0.5) {
                rgb = float3(l2);
            } else {
                float maxC = max(rgb.r, max(rgb.g, rgb.b));
                float minC = min(rgb.r, min(rgb.g, rgb.b));
                float curSat = maxC - minC;
                float effSat = max(0.0, uSat * (1.0 + uVib * (1.0 - curSat)));
                rgb = mix(float3(l2), rgb, effSat);
            }

            rgb = clamp(rgb, 0.0, 1.0);
            return half4(rgb * a, a);
        }
    """

    private val threadAgslShader = ThreadLocal<Any?>()

    /** True when native ColorMatrixColorFilter can render adjustments in <0.5ms with ZERO Bitmap allocation. */
    fun canUseInstantMatrix(adj: ProAdjustments): Boolean {
        return adj.highlights == 0f
            && adj.shadows == 0f
            && adj.vibrance == 0f
            && adj.dehaze == 0f
            && adj.blurAmount == 0f
            && adj.texture == 0f
            && adj.clarity == 0f
            && adj.sharpening == 0f
            && adj.noiseReduction == 0f
            && !adj.removeChromaticAberration
            && (!adj.enableLensCorrections || (adj.lensDistortion == 0f && adj.lensVignette == 0f))
            && (adj.profileId == "none" || adj.profileAmount == 0f)
            && adj.toneCurve.isIdentity()
            && adj.hslMix.values.none { !it.isIdentity() }
            && adj.colorGrading.isIdentity()
            && adj.localMasks.none { it.enabled && it.hasAdjustments() }
            && adj.vignette == 0f
            && adj.grain == 0f
    }

    /** True when Android 13+ GPU RuntimeShader (AGSL) can render Light+Color+Highlights+Shadows+Vibrance+Dehaze on GPU. */
    fun canUseGpuAgslShader(adj: ProAdjustments): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        return adj.blurAmount == 0f
            && adj.texture == 0f
            && adj.clarity == 0f
            && adj.sharpening == 0f
            && adj.noiseReduction == 0f
            && !adj.removeChromaticAberration
            && (!adj.enableLensCorrections || (adj.lensDistortion == 0f && adj.lensVignette == 0f))
            && (adj.profileId == "none" || adj.profileAmount == 0f)
            && adj.toneCurve.isIdentity()
            && adj.hslMix.values.none { !it.isIdentity() }
            && adj.colorGrading.isIdentity()
            && adj.localMasks.none { it.enabled && it.hasAdjustments() }
            && adj.vignette == 0f
            && adj.grain == 0f
    }

    fun buildColorMatrix(adj: ProAdjustments): ColorMatrix {
        val cm = ColorMatrix()

        // 1. Exposure + HDR boost
        val ev = adj.exposure / 50.0 + (if (adj.hdrMode) 0.15 else 0.0)
        val expMult = 2.0.pow(ev).toFloat()
        if (kotlin.math.abs(expMult - 1f) > 0.001f) {
            cm.postConcat(ColorMatrix(floatArrayOf(
                expMult, 0f, 0f, 0f, 0f,
                0f, expMult, 0f, 0f, 0f,
                0f, 0f, expMult, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )))
        }

        // 2. Contrast + Whites / Blacks
        val contrastScale = (1f + adj.contrast / 100f).coerceIn(0.15f, 2.5f)
        val wbScale = (1f + (adj.whites - adj.blacks) / 280f).coerceIn(0.55f, 1.65f)
        val totalScale = contrastScale * wbScale
        val lift = (adj.blacks * 0.42f + adj.whites * 0.18f)
        val translate = 127.5f * (1f - totalScale) + lift
        if (kotlin.math.abs(totalScale - 1f) > 0.001f || kotlin.math.abs(translate) > 0.05f) {
            cm.postConcat(ColorMatrix(floatArrayOf(
                totalScale, 0f, 0f, 0f, translate,
                0f, totalScale, 0f, 0f, translate,
                0f, 0f, totalScale, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )))
        }

        // 3. Temperature & Tint
        val tempNorm = adj.temperature / 100f
        val tintNorm = adj.tint / 100f
        if (kotlin.math.abs(tempNorm) > 0.001f || kotlin.math.abs(tintNorm) > 0.001f) {
            val dr = tempNorm * 42f - tintNorm * 18f
            val dg = tintNorm * 28f
            val db = -tempNorm * 42f - tintNorm * 18f
            cm.postConcat(ColorMatrix(floatArrayOf(
                1f, 0f, 0f, 0f, dr,
                0f, 1f, 0f, 0f, dg,
                0f, 0f, 1f, 0f, db,
                0f, 0f, 0f, 1f, 0f
            )))
        }

        // 4. Hue rotation
        val hueDeg = adj.hue
        if (kotlin.math.abs(hueDeg) > 0.05f) {
            val rad = Math.toRadians(hueDeg.toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            val lumR = 0.213f; val lumG = 0.715f; val lumB = 0.072f
            cm.postConcat(ColorMatrix(floatArrayOf(
                lumR + cosA * (1f - lumR) + sinA * (-lumR), lumG + cosA * (-lumG) + sinA * (-lumG), lumB + cosA * (-lumB) + sinA * (1f - lumB), 0f, 0f,
                lumR + cosA * (-lumR) + sinA * 0.143f, lumG + cosA * (1f - lumG) + sinA * 0.140f, lumB + cosA * (-lumB) + sinA * (-0.283f), 0f, 0f,
                lumR + cosA * (-lumR) + sinA * (-(1f - lumR)), lumG + cosA * (-lumG) + sinA * lumG, lumB + cosA * (1f - lumB) + sinA * lumB, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )))
        }

        // 5. Saturation / B&W
        val satMult = if (adj.isBnW) 0f else (1f + adj.saturation / 100f).coerceIn(0f, 2.5f)
        if (adj.isBnW || kotlin.math.abs(satMult - 1f) > 0.001f) {
            val satCm = ColorMatrix()
            satCm.setSaturation(satMult)
            cm.postConcat(satCm)
        }
        return cm
    }

    fun buildFastColorMatrix(adj: ProAdjustments): ColorMatrixColorFilter {
        val key = adj.hashCode()
        matrixFilterCache.get(key)?.let { return it }
        val filter = ColorMatrixColorFilter(buildColorMatrix(adj))
        matrixFilterCache.put(key, filter)
        return filter
    }

    fun drawBitmapWithGpuAgsl(
        canvas: Canvas,
        bmp: Bitmap,
        src: Rect,
        dst: RectF,
        basePaint: Paint,
        adj: ProAdjustments
    ): Boolean {
        if (Build.VERSION.SDK_INT < 33 || !canvas.isHardwareAccelerated) return false
        return drawAgslApi33(canvas, bmp, src, dst, basePaint, adj)
    }

    @RequiresApi(33)
    private fun drawAgslApi33(
        canvas: Canvas,
        bmp: Bitmap,
        src: Rect,
        dst: RectF,
        basePaint: Paint,
        adj: ProAdjustments
    ): Boolean {
        return runCatching {
            val shader = (threadAgslShader.get() as? RuntimeShader)
                ?: RuntimeShader(AGSL_ADJUST_SRC).also { threadAgslShader.set(it) }
            val bmpShader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val m = Matrix()
            val sw = src.width().coerceAtLeast(1).toFloat()
            val sh = src.height().coerceAtLeast(1).toFloat()
            m.setTranslate(-src.left.toFloat(), -src.top.toFloat())
            m.postScale(dst.width() / sw, dst.height() / sh)
            m.postTranslate(dst.left, dst.top)
            bmpShader.setLocalMatrix(m)

            val ev = adj.exposure / 50.0 + (if (adj.hdrMode) 0.15 else 0.0)
            shader.setInputShader("img", bmpShader)
            shader.setFloatUniform("uExpMult", 2.0.pow(ev).toFloat())
            shader.setFloatUniform("uContrast", (1f + adj.contrast / 100f).coerceIn(0.15f, 2.5f))
            shader.setFloatUniform("uHighlights", adj.highlights / 100f)
            shader.setFloatUniform("uShadows", adj.shadows / 100f)
            shader.setFloatUniform("uWhites", adj.whites / 100f)
            shader.setFloatUniform("uBlacks", adj.blacks / 100f)
            shader.setFloatUniform("uTemp", adj.temperature / 100f)
            shader.setFloatUniform("uTint", adj.tint / 100f)
            shader.setFloatUniform("uSat", if (adj.isBnW) 0f else (1f + adj.saturation / 100f).coerceIn(0f, 2.5f))
            shader.setFloatUniform("uVib", if (adj.isBnW) 0f else adj.vibrance / 100f)
            shader.setFloatUniform("uDehaze", adj.dehaze / 100f)
            shader.setFloatUniform("uHueRad", Math.toRadians((adj.hue).toDouble()).toFloat())
            shader.setFloatUniform("uIsBnW", if (adj.isBnW) 1f else 0f)

            val sp = Paint(basePaint).apply { this.shader = shader }
            canvas.drawRect(dst, sp)
            true
        }.getOrDefault(false)
    }
}
