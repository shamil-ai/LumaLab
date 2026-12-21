package org.lumalab.app.engine

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.os.Build
import org.lumalab.app.model.LayerBlendMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object BlendModeEngine {

    /**
     * Returns the native Android BlendMode on API 29+ if exact hardware support exists,
     * or null when the mode requires our custom pixel-buffer Photoshop compositor.
     */
    fun toNativeBlendMode(mode: LayerBlendMode): BlendMode? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return when (mode) {
            LayerBlendMode.NORMAL -> BlendMode.SRC_OVER
            LayerBlendMode.DARKEN -> BlendMode.DARKEN
            LayerBlendMode.MULTIPLY -> BlendMode.MULTIPLY
            LayerBlendMode.COLOR_BURN -> BlendMode.COLOR_BURN
            LayerBlendMode.LIGHTEN -> BlendMode.LIGHTEN
            LayerBlendMode.SCREEN -> BlendMode.SCREEN
            LayerBlendMode.COLOR_DODGE -> BlendMode.COLOR_DODGE
            LayerBlendMode.LINEAR_DODGE -> BlendMode.PLUS
            LayerBlendMode.OVERLAY -> BlendMode.OVERLAY
            LayerBlendMode.SOFT_LIGHT -> BlendMode.SOFT_LIGHT
            LayerBlendMode.HARD_LIGHT -> BlendMode.HARD_LIGHT
            LayerBlendMode.DIFFERENCE -> BlendMode.DIFFERENCE
            LayerBlendMode.EXCLUSION -> BlendMode.EXCLUSION
            LayerBlendMode.HUE -> BlendMode.HUE
            LayerBlendMode.SATURATION -> BlendMode.SATURATION
            LayerBlendMode.COLOR -> BlendMode.COLOR
            LayerBlendMode.LUMINOSITY -> BlendMode.LUMINOSITY
            // Custom pixel-buffer Photoshop modes
            LayerBlendMode.DISSOLVE,
            LayerBlendMode.LINEAR_BURN,
            LayerBlendMode.DARKER_COLOR,
            LayerBlendMode.LIGHTER_COLOR,
            LayerBlendMode.VIVID_LIGHT,
            LayerBlendMode.LINEAR_LIGHT,
            LayerBlendMode.PIN_LIGHT,
            LayerBlendMode.HARD_MIX,
            LayerBlendMode.SUBTRACT,
            LayerBlendMode.DIVIDE -> null
        }
    }

    fun requiresPixelBuffer(mode: LayerBlendMode): Boolean =
        mode != LayerBlendMode.NORMAL && toNativeBlendMode(mode) == null

    private class PixelScratch {
        var dstPixels = IntArray(0)
        var srcPixels = IntArray(0)
    }

    private val threadPixelScratch = ThreadLocal<PixelScratch>()

    /**
     * Composites [srcBmp] onto [dstBmp] in-place using authentic Photoshop [mode] math.
     * Both bitmaps must have the same dimensions and ARGB_8888 config.
     */
    fun compositePixelBlend(dstBmp: Bitmap, srcBmp: Bitmap, mode: LayerBlendMode) {
        if (dstBmp.isRecycled || srcBmp.isRecycled || !dstBmp.isMutable) return
        val w = minOf(dstBmp.width, srcBmp.width)
        val h = minOf(dstBmp.height, srcBmp.height)
        if (w <= 0 || h <= 0) return

        val count = w * h
        val scratch = threadPixelScratch.get() ?: PixelScratch().also { threadPixelScratch.set(it) }
        if (scratch.dstPixels.size < count) {
            scratch.dstPixels = IntArray(count)
            scratch.srcPixels = IntArray(count)
        }
        val dstPixels = scratch.dstPixels
        val srcPixels = scratch.srcPixels
        dstBmp.getPixels(dstPixels, 0, w, 0, 0, w, h)
        srcBmp.getPixels(srcPixels, 0, w, 0, 0, w, h)

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val idx = rowOff + x
                val sp = srcPixels[idx]
                val saByte = (sp ushr 24) and 0xFF
                if (saByte == 0) continue

                val dp = dstPixels[idx]
                val daByte = (dp ushr 24) and 0xFF

                val sr = ((sp shr 16) and 0xFF) / 255f
                val sg = ((sp shr 8) and 0xFF) / 255f
                val sb = (sp and 0xFF) / 255f

                if (mode == LayerBlendMode.DISSOLVE) {
                    val hash = (((x * 374761393) + (y * 668265263)) xor ((x xor 0x5A5A) * (y xor 0xA5A5))) ushr 24
                    if (saByte == 255 || hash < saByte) {
                        dstPixels[idx] = (0xFF shl 24) or (sp and 0x00FFFFFF)
                    }
                    continue
                }

                val sa = saByte / 255f
                if (daByte == 0) {
                    dstPixels[idx] = sp
                    continue
                }

                val da = daByte / 255f
                val br = ((dp shr 16) and 0xFF) / 255f
                val bg = ((dp shr 8) and 0xFF) / 255f
                val bb = (dp and 0xFF) / 255f

                val blendedR: Float
                val blendedG: Float
                val blendedB: Float

                when (mode) {
                    LayerBlendMode.DARKER_COLOR -> {
                        val lSrc = 0.299f * sr + 0.587f * sg + 0.114f * sb
                        val lDst = 0.299f * br + 0.587f * bg + 0.114f * bb
                        if (lSrc < lDst) {
                            blendedR = sr; blendedG = sg; blendedB = sb
                        } else {
                            blendedR = br; blendedG = bg; blendedB = bb
                        }
                    }
                    LayerBlendMode.LIGHTER_COLOR -> {
                        val lSrc = 0.299f * sr + 0.587f * sg + 0.114f * sb
                        val lDst = 0.299f * br + 0.587f * bg + 0.114f * bb
                        if (lSrc > lDst) {
                            blendedR = sr; blendedG = sg; blendedB = sb
                        } else {
                            blendedR = br; blendedG = bg; blendedB = bb
                        }
                    }
                    LayerBlendMode.HUE -> {
                        val (rr, rg, rb) = setLum(setSat(sr, sg, sb, sat(br, bg, bb)), lum(br, bg, bb))
                        blendedR = rr; blendedG = rg; blendedB = rb
                    }
                    LayerBlendMode.SATURATION -> {
                        val (rr, rg, rb) = setLum(setSat(br, bg, bb, sat(sr, sg, sb)), lum(br, bg, bb))
                        blendedR = rr; blendedG = rg; blendedB = rb
                    }
                    LayerBlendMode.COLOR -> {
                        val (rr, rg, rb) = setLum(Triple(sr, sg, sb), lum(br, bg, bb))
                        blendedR = rr; blendedG = rg; blendedB = rb
                    }
                    LayerBlendMode.LUMINOSITY -> {
                        val (rr, rg, rb) = setLum(Triple(br, bg, bb), lum(sr, sg, sb))
                        blendedR = rr; blendedG = rg; blendedB = rb
                    }
                    else -> {
                        blendedR = blendChannel(br, sr, mode)
                        blendedG = blendChannel(bg, sg, mode)
                        blendedB = blendChannel(bb, sb, mode)
                    }
                }

                val outA = (sa + da - sa * da).coerceIn(0f, 1f)
                if (outA <= 0.0001f) {
                    dstPixels[idx] = 0
                } else {
                    val invDa = 1f - da
                    val invSa = 1f - sa
                    val saDa = sa * da
                    val outR = ((sa * invDa * sr + da * invSa * br + saDa * blendedR) / outA).coerceIn(0f, 1f)
                    val outG = ((sa * invDa * sg + da * invSa * bg + saDa * blendedG) / outA).coerceIn(0f, 1f)
                    val outB = ((sa * invDa * sb + da * invSa * bb + saDa * blendedB) / outA).coerceIn(0f, 1f)

                    val aI = (outA * 255f).roundToInt().coerceIn(0, 255)
                    val rI = (outR * 255f).roundToInt().coerceIn(0, 255)
                    val gI = (outG * 255f).roundToInt().coerceIn(0, 255)
                    val bI = (outB * 255f).roundToInt().coerceIn(0, 255)
                    dstPixels[idx] = (aI shl 24) or (rI shl 16) or (gI shl 8) or bI
                }
            }
        }
        dstBmp.setPixels(dstPixels, 0, w, 0, 0, w, h)
    }

    private fun blendChannel(b: Float, s: Float, mode: LayerBlendMode): Float = when (mode) {
        LayerBlendMode.NORMAL -> s
        LayerBlendMode.DARKEN -> min(b, s)
        LayerBlendMode.MULTIPLY -> b * s
        LayerBlendMode.COLOR_BURN -> if (b >= 0.9999f) 1f else if (s <= 0.0001f) 0f else (1f - min(1f, (1f - b) / s))
        LayerBlendMode.LINEAR_BURN -> max(0f, b + s - 1f)
        LayerBlendMode.LIGHTEN -> max(b, s)
        LayerBlendMode.SCREEN -> 1f - (1f - b) * (1f - s)
        LayerBlendMode.COLOR_DODGE -> if (b <= 0.0001f) 0f else if (s >= 0.9999f) 1f else min(1f, b / (1f - s))
        LayerBlendMode.LINEAR_DODGE -> min(1f, b + s)
        LayerBlendMode.OVERLAY -> if (b < 0.5f) 2f * b * s else 1f - 2f * (1f - b) * (1f - s)
        LayerBlendMode.SOFT_LIGHT -> {
            if (s <= 0.5f) {
                b - (1f - 2f * s) * b * (1f - b)
            } else {
                val d = if (b <= 0.25f) ((16f * b - 12f) * b + 4f) * b else sqrt(b)
                b + (2f * s - 1f) * (d - b)
            }
        }
        LayerBlendMode.HARD_LIGHT -> if (s < 0.5f) 2f * b * s else 1f - 2f * (1f - b) * (1f - s)
        LayerBlendMode.VIVID_LIGHT -> {
            if (s <= 0.5f) {
                val s2 = 2f * s
                if (s2 <= 0.0001f) 0f else (1f - min(1f, (1f - b) / s2)).coerceIn(0f, 1f)
            } else {
                val s2 = 2f * (s - 0.5f)
                if (s2 >= 0.9999f) 1f else min(1f, b / (1f - s2)).coerceIn(0f, 1f)
            }
        }
        LayerBlendMode.LINEAR_LIGHT -> (b + 2f * s - 1f).coerceIn(0f, 1f)
        LayerBlendMode.PIN_LIGHT -> if (s <= 0.5f) min(b, 2f * s) else max(b, 2f * (s - 0.5f))
        LayerBlendMode.HARD_MIX -> if (b + s >= 1f) 1f else 0f
        LayerBlendMode.DIFFERENCE -> abs(b - s)
        LayerBlendMode.EXCLUSION -> b + s - 2f * b * s
        LayerBlendMode.SUBTRACT -> max(0f, b - s)
        LayerBlendMode.DIVIDE -> if (s <= 0.0001f) 1f else min(1f, b / s)
        else -> s
    }

    private fun lum(r: Float, g: Float, b: Float): Float = 0.299f * r + 0.587f * g + 0.114f * b

    private fun sat(r: Float, g: Float, b: Float): Float = max(r, max(g, b)) - min(r, min(g, b))

    private fun setLum(rgb: Triple<Float, Float, Float>, l: Float): Triple<Float, Float, Float> {
        val d = l - lum(rgb.first, rgb.second, rgb.third)
        return clipColor(rgb.first + d, rgb.second + d, rgb.third + d)
    }

    private fun clipColor(rIn: Float, gIn: Float, bIn: Float): Triple<Float, Float, Float> {
        var r = rIn; var g = gIn; var b = bIn
        val l = lum(r, g, b)
        val n = min(r, min(g, b))
        val x = max(r, max(g, b))
        if (n < 0f) {
            val denom = (l - n).coerceAtLeast(1e-4f)
            r = l + ((r - l) * l) / denom
            g = l + ((g - l) * l) / denom
            b = l + ((b - l) * l) / denom
        }
        if (x > 1f) {
            val denom = (x - l).coerceAtLeast(1e-4f)
            r = l + ((r - l) * (1f - l)) / denom
            g = l + ((g - l) * (1f - l)) / denom
            b = l + ((b - l) * (1f - l)) / denom
        }
        return Triple(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
    }

    private fun setSat(rIn: Float, gIn: Float, bIn: Float, s: Float): Triple<Float, Float, Float> {
        val arr = floatArrayOf(rIn, gIn, bIn)
        val idx = intArrayOf(0, 1, 2)
        // Sort 3 indices ascending
        if (arr[idx[0]] > arr[idx[1]]) { val t = idx[0]; idx[0] = idx[1]; idx[1] = t }
        if (arr[idx[1]] > arr[idx[2]]) { val t = idx[1]; idx[1] = idx[2]; idx[2] = t }
        if (arr[idx[0]] > arr[idx[1]]) { val t = idx[0]; idx[0] = idx[1]; idx[1] = t }

        val minI = idx[0]; val midI = idx[1]; val maxI = idx[2]
        if (arr[maxI] > arr[minI]) {
            arr[midI] = ((arr[midI] - arr[minI]) * s) / (arr[maxI] - arr[minI])
            arr[maxI] = s
        } else {
            arr[midI] = 0f
            arr[maxI] = 0f
        }
        arr[minI] = 0f
        return Triple(arr[0], arr[1], arr[2])
    }
}
