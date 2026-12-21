package org.lumalab.app.engine

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.asComposeRenderEffect
import org.lumalab.app.model.HslBand
import org.lumalab.app.model.ProAdjustments
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Hardware-accelerated GPU RenderEffect using AGSL RuntimeShader (Android 13 / API 33+).
 * Evaluates Exposure, Contrast, Highlights/Shadows/Whites/Blacks/HDR, Temp/Tint, Vibrance/Saturation/Hue,
 * 4-channel Fritsch-Carlson Tone Curve LUT (256x1 RGBA BitmapShader), Color Grading, Profiles, and Vignette
 * in a single GPU fragment pass at 60-120fps with zero CPU pixel loops or per-frame Bitmap allocations.
 */
object ProAdjustGpuEffect {

    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun needsCpuSpatialBase(adj: ProAdjustments): Boolean {
        return adj.blurAmount > 0f ||
            adj.noiseReduction > 0f ||
            adj.texture != 0f ||
            adj.clarity != 0f ||
            adj.sharpening > 0f ||
            adj.grain > 0f ||
            adj.removeChromaticAberration ||
            (adj.enableLensCorrections && adj.lensDistortion != 0f) ||
            adj.hslMix.values.any { !it.isIdentity() } ||
            adj.localMasks.any { it.enabled && it.hasAdjustments() }
    }

    /**
     * Returns true when [adj] only uses color/tone/curve/grading/vignette/profile parameters
     * handled completely on GPU without needing CPU spatial passes.
     */
    fun isFullyGpuAccelerated(adj: ProAdjustments): Boolean =
        isSupported() && !needsCpuSpatialBase(adj)

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    class Session {
        private val shader = RuntimeShader(AGSL_SOURCE)
        private val lutBitmap = Bitmap.createBitmap(256, 1, Bitmap.Config.ARGB_8888)
        private val lutPixels = IntArray(256)
        private var lastCurveHash = Int.MIN_VALUE

        fun buildRenderEffect(
            adj: ProAdjustments,
            viewWidth: Float,
            viewHeight: Float,
            imgLeft: Float,
            imgTop: Float,
            imgWidth: Float,
            imgHeight: Float
        ): androidx.compose.ui.graphics.RenderEffect? {
            if (adj.isIdentity()) return null

            val curveHash = adj.toneCurve.hashCode()
            if (curveHash != lastCurveHash) {
                lastCurveHash = curveHash
                val lumaLut = ProAdjustmentEngine.buildCurveLutPublic(adj.toneCurve.luma)
                val rLut = ProAdjustmentEngine.buildCurveLutPublic(adj.toneCurve.red)
                val gLut = ProAdjustmentEngine.buildCurveLutPublic(adj.toneCurve.green)
                val bLut = ProAdjustmentEngine.buildCurveLutPublic(adj.toneCurve.blue)
                for (i in 0 until 256) {
                    val r = lumaLut[rLut[i]].coerceIn(0, 255)
                    val g = lumaLut[gLut[i]].coerceIn(0, 255)
                    val b = lumaLut[bLut[i]].coerceIn(0, 255)
                    lutPixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
                lutBitmap.setPixels(lutPixels, 0, 256, 0, 0, 256, 1)
                val lutShader = BitmapShader(lutBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                shader.setInputShader("curveLut", lutShader)
            }

            val ev = adj.exposure / 50.0 + (if (adj.hdrMode) 0.15 else 0.0)
            val expMult = 2.0.pow(ev).toFloat()
            val contrastScale = (1f + adj.contrast / 100f).coerceIn(0.15f, 2.5f)
            val dehazeAmt = adj.dehaze / 100f

            shader.setFloatUniform("uExpMult", expMult)
            shader.setFloatUniform("uHasExp", if (adj.exposure != 0f || adj.hdrMode) 1f else 0f)
            shader.setFloatUniform("uTempNorm", adj.temperature / 100f)
            shader.setFloatUniform("uTintNorm", adj.tint / 100f)
            shader.setFloatUniform("uContrast", contrastScale * (1f + dehazeAmt * 0.42f))
            shader.setFloatUniform("uDehazeOffset", dehazeAmt * 20f / 255f)
            shader.setFloatUniform("uHasContrast", if (adj.contrast != 0f || dehazeAmt != 0f) 1f else 0f)

            val hdrSh = if (adj.hdrMode) 18f else 0f
            val hdrHi = if (adj.hdrMode) -18f else 0f
            shader.setFloatUniform("uShadows", (adj.shadows + hdrSh) * 0.85f / 255f)
            shader.setFloatUniform("uHighlights", (adj.highlights + hdrHi) * 0.85f / 255f)
            shader.setFloatUniform("uWhites", adj.whites * 0.75f / 255f)
            shader.setFloatUniform("uBlacks", adj.blacks * 0.75f / 255f)
            shader.setFloatUniform(
                "uHasLightZone",
                if (adj.highlights != 0f || adj.shadows != 0f || adj.whites != 0f || adj.blacks != 0f || adj.hdrMode) 1f else 0f
            )
            shader.setFloatUniform("uHasCurve", if (!adj.toneCurve.isIdentity()) 1f else 0f)

            shader.setFloatUniform("uIsBnW", if (adj.isBnW) 1f else 0f)
            shader.setFloatUniform("uSatMult", if (adj.isBnW) 0f else (1f + adj.saturation / 100f).coerceIn(0f, 2.5f))
            shader.setFloatUniform("uVibAmt", if (adj.isBnW) 0f else adj.vibrance / 100f)
            shader.setFloatUniform("uHueShift", adj.hue)

            val sh = wheelTintNormalized(adj.colorGrading.shadows)
            val mid = wheelTintNormalized(adj.colorGrading.midtones)
            val hi = wheelTintNormalized(adj.colorGrading.highlights)
            val gl = wheelTintNormalized(adj.colorGrading.global)
            shader.setFloatUniform("uHasGrading", if (!adj.colorGrading.isIdentity()) 1f else 0f)
            shader.setFloatUniform("uGradeBalance", (adj.colorGrading.balance / 100f) * 0.35f)
            shader.setFloatUniform("uShTint", sh[0], sh[1], sh[2])
            shader.setFloatUniform("uMidTint", mid[0], mid[1], mid[2])
            shader.setFloatUniform("uHiTint", hi[0], hi[1], hi[2])
            shader.setFloatUniform("uGlTint", gl[0], gl[1], gl[2])

            val profIdInt = when (adj.profileId) {
                "vivid" -> 1
                "matte" -> 2
                "cinema" -> 3
                "warm_film" -> 4
                "cool_noir" -> 5
                "bw_punch" -> 6
                "emerald" -> 7
                else -> 0
            }
            val profBlend = if (profIdInt > 0 && adj.profileAmount > 0f) {
                ((adj.profileAmount / 100f).coerceIn(0f, 2f) * 0.65f).coerceIn(0f, 1f)
            } else 0f
            shader.setFloatUniform("uProfileId", profIdInt.toFloat())
            shader.setFloatUniform("uProfileBlend", profBlend)

            val totalVig = adj.vignette + (if (adj.enableLensCorrections) adj.lensVignette else 0f)
            shader.setFloatUniform("uVigStrength", totalVig / 100f)
            shader.setFloatUniform("uVigMid", (adj.vignetteMidpoint / 100f).coerceIn(0.15f, 0.9f))
            shader.setFloatUniform("uVigFeather", (adj.vignetteFeather / 100f).coerceIn(0.1f, 1f))
            shader.setFloatUniform("uVigRound", (adj.vignetteRoundness / 100f).coerceIn(0f, 1f))
            shader.setFloatUniform("uImgRect", imgLeft, imgTop, imgWidth.coerceAtLeast(1f), imgHeight.coerceAtLeast(1f))
            shader.setFloatUniform("uViewSize", viewWidth.coerceAtLeast(1f), viewHeight.coerceAtLeast(1f))

            return RenderEffect.createRuntimeShaderEffect(shader, "inputShader").asComposeRenderEffect()
        }

        fun release() {
            if (!lutBitmap.isRecycled) lutBitmap.recycle()
        }

        private fun wheelTintNormalized(wheel: org.lumalab.app.model.GradingWheel): FloatArray {
            if (wheel.isIdentity()) return floatArrayOf(0f, 0f, 0f)
            val tintRgb = Color.HSVToColor(floatArrayOf(wheel.hue, 1f, 1f))
            val s = (wheel.saturation / 100f) * 0.45f
            val lumShift = wheel.luminance * 0.45f
            return floatArrayOf(
                ((((tintRgb shr 16) and 0xFF) - 128f) * s + lumShift) / 255f,
                ((((tintRgb shr 8) and 0xFF) - 128f) * s + lumShift) / 255f,
                (((tintRgb and 0xFF) - 128f) * s + lumShift) / 255f
            )
        }
    }

    private const val AGSL_SOURCE = """
        uniform shader inputShader;
        uniform shader curveLut;

        uniform float uExpMult;
        uniform float uHasExp;
        uniform float uTempNorm;
        uniform float uTintNorm;
        uniform float uContrast;
        uniform float uDehazeOffset;
        uniform float uHasContrast;

        uniform float uShadows;
        uniform float uHighlights;
        uniform float uWhites;
        uniform float uBlacks;
        uniform float uHasLightZone;
        uniform float uHasCurve;

        uniform float uIsBnW;
        uniform float uSatMult;
        uniform float uVibAmt;
        uniform float uHueShift;

        uniform float uHasGrading;
        uniform float uGradeBalance;
        uniform float3 uShTint;
        uniform float3 uMidTint;
        uniform float3 uHiTint;
        uniform float3 uGlTint;

        uniform float uProfileId;
        uniform float uProfileBlend;

        uniform float uVigStrength;
        uniform float uVigMid;
        uniform float uVigFeather;
        uniform float uVigRound;
        uniform float4 uImgRect;
        uniform float2 uViewSize;

        float3 rgbToHsv(float3 c) {
            float maxC = max(c.r, max(c.g, c.b));
            float minC = min(c.r, min(c.g, c.b));
            float delta = maxC - minC;
            float h = 0.0;
            if (delta > 0.0001) {
                if (maxC == c.r) {
                    h = 60.0 * mod((c.g - c.b) / delta, 6.0);
                } else if (maxC == c.g) {
                    h = 60.0 * (((c.b - c.r) / delta) + 2.0);
                } else {
                    h = 60.0 * (((c.r - c.g) / delta) + 4.0);
                }
                if (h < 0.0) h += 360.0;
            }
            float s = (maxC > 0.0001) ? (delta / maxC) : 0.0;
            return float3(h, s, maxC);
        }

        float3 hsvToRgb(float3 hsv) {
            float h = hsv.x;
            float s = hsv.y;
            float v = hsv.z;
            float c = v * s;
            float hp = h / 60.0;
            float x = c * (1.0 - abs(mod(hp, 2.0) - 1.0));
            float m = v - c;
            float3 rgb = float3(0.0);
            if (hp < 1.0) rgb = float3(c, x, 0.0);
            else if (hp < 2.0) rgb = float3(x, c, 0.0);
            else if (hp < 3.0) rgb = float3(0.0, c, x);
            else if (hp < 4.0) rgb = float3(0.0, x, c);
            else if (hp < 5.0) rgb = float3(x, 0.0, c);
            else rgb = float3(c, 0.0, x);
            return clamp(rgb + m, 0.0, 1.0);
        }

        half4 main(float2 fragCoord) {
            half4 src = inputShader.eval(fragCoord);
            float a = float(src.a);
            if (a <= 0.001) return src;

            // Unpremultiply Compose bitmap alpha
            float3 rgb = float3(src.rgb) / a;

            if (uHasExp > 0.5) {
                rgb *= uExpMult;
            }

            if (uTempNorm != 0.0 || uTintNorm != 0.0) {
                float lum = clamp(dot(rgb, float3(0.299, 0.587, 0.114)), 0.0, 1.0);
                float d = lum - 0.5;
                float wgt = 0.25 + 0.75 * clamp(1.0 - d * d * 2.0, 0.2, 1.0);
                rgb.r += (uTempNorm * (68.0 / 255.0) - uTintNorm * (22.0 / 255.0)) * wgt;
                rgb.g += (uTintNorm * (52.0 / 255.0)) * wgt;
                rgb.b += (-uTempNorm * (68.0 / 255.0) - uTintNorm * (22.0 / 255.0)) * wgt;
            }

            if (uHasContrast > 0.5) {
                rgb = (rgb - 0.50196) * uContrast + 0.50196 - uDehazeOffset;
            }

            if (uHasLightZone > 0.5) {
                float lum = clamp(dot(rgb, float3(0.299, 0.587, 0.114)), 0.0, 1.0);
                float shadowW = pow(1.0 - lum, 2.2);
                float highW = pow(lum, 2.2);
                float whiteW = clamp((lum - 0.65) / 0.35, 0.0, 1.0);
                float blackW = clamp((0.35 - lum) / 0.35, 0.0, 1.0);
                float delta = uShadows * shadowW + uHighlights * highW + uWhites * whiteW + uBlacks * blackW;
                float lumFloor = max(lum, 0.04);
                float sc = clamp((lumFloor + delta) / lumFloor, 0.0, 3.5);
                rgb *= sc;
            }

            rgb = clamp(rgb, 0.0, 1.0);

            if (uHasCurve > 0.5) {
                float rx = clamp(rgb.r, 0.0, 1.0) * 255.0 + 0.5;
                float gx = clamp(rgb.g, 0.0, 1.0) * 255.0 + 0.5;
                float bx = clamp(rgb.b, 0.0, 1.0) * 255.0 + 0.5;
                rgb.r = float(curveLut.eval(float2(rx, 0.5)).r);
                rgb.g = float(curveLut.eval(float2(gx, 0.5)).g);
                rgb.b = float(curveLut.eval(float2(bx, 0.5)).b);
            }

            if (uIsBnW > 0.5) {
                float gray = clamp(dot(rgb, float3(0.299, 0.587, 0.114)), 0.0, 1.0);
                rgb = float3(gray);
            } else if (uSatMult != 1.0 || uVibAmt != 0.0 || uHueShift != 0.0) {
                float3 hsv = rgbToHsv(rgb);
                if (uHueShift != 0.0) {
                    hsv.x = mod(mod(hsv.x + uHueShift, 360.0) + 360.0, 360.0);
                }
                if (uVibAmt != 0.0) {
                    hsv.y = clamp(hsv.y * (1.0 + uVibAmt * (1.0 - hsv.y)), 0.0, 1.0);
                }
                if (uSatMult != 1.0) {
                    hsv.y = clamp(hsv.y * uSatMult, 0.0, 1.0);
                }
                rgb = hsvToRgb(hsv);
            }

            if (uHasGrading > 0.5) {
                float lum = clamp(dot(rgb, float3(0.299, 0.587, 0.114)) + uGradeBalance, 0.0, 1.0);
                float sw = clamp(1.0 - lum * 2.0, 0.0, 1.0);
                float hw = clamp(lum * 2.0 - 1.0, 0.0, 1.0);
                float mw = clamp(1.0 - abs(lum - 0.5) * 2.0, 0.0, 1.0);
                rgb = clamp(rgb + uShTint * sw + uMidTint * mw + uHiTint * hw + uGlTint, 0.0, 1.0);
            }

            if (uProfileBlend > 0.001) {
                float lum = dot(rgb, float3(0.299, 0.587, 0.114));
                float3 pRgb = rgb;
                if (uProfileId < 1.5) {
                    pRgb = float3(rgb.r * 1.12 - lum * 0.08, rgb.g * 1.08 - lum * 0.04, rgb.b * 1.14 - lum * 0.08);
                } else if (uProfileId < 2.5) {
                    pRgb = rgb * 0.88 + float3(22.0 / 255.0, 20.0 / 255.0, 24.0 / 255.0);
                } else if (uProfileId < 3.5) {
                    pRgb = float3(rgb.r * 0.94 + lum * (14.0 / 255.0), rgb.g * 0.98 + (4.0 / 255.0), rgb.b * 1.06 + (1.0 - lum) * (18.0 / 255.0));
                } else if (uProfileId < 4.5) {
                    pRgb = float3(rgb.r * 1.08 + (8.0 / 255.0), rgb.g * 1.01 + (2.0 / 255.0), rgb.b * 0.86);
                } else if (uProfileId < 5.5) {
                    pRgb = float3(lum * 0.92, lum * 0.98, lum * 1.10 + (8.0 / 255.0));
                } else if (uProfileId < 6.5) {
                    float c = clamp((lum - 0.50196) * 1.35 + 0.50196, 0.0, 1.0);
                    pRgb = float3(c);
                } else {
                    pRgb = float3(rgb.r * 0.85, rgb.g * 1.08 + (6.0 / 255.0), rgb.b * 0.95 + (4.0 / 255.0));
                }
                rgb = clamp(mix(rgb, pRgb, uProfileBlend), 0.0, 1.0);
            }

            if (uVigStrength != 0.0) {
                float cx = uImgRect.x + uImgRect.z * 0.5;
                float cy = uImgRect.y + uImgRect.w * 0.5;
                float halfW = max(uImgRect.z * 0.5, 1.0);
                float halfH = max(uImgRect.w * 0.5, 1.0);
                float nx = abs(fragCoord.x - cx) / halfW;
                float ny = abs(fragCoord.y - cy) / halfH;
                float radialDist = length(fragCoord - float2(cx, cy)) / max(length(float2(halfW, halfH)), 1.0);
                float rectDist = max(nx, ny);
                float dist = mix(rectDist, radialDist, uVigRound);
                float t = clamp((dist - uVigMid) / uVigFeather, 0.0, 1.0);
                float factor = 1.0 + uVigStrength * t * t * 0.85;
                rgb = clamp(rgb * factor, 0.0, 1.0);
            }

            return half4(half3(rgb * a), half(a));
        }
    """
}
