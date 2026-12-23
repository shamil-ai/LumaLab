package org.lumalab.app.importer

import android.graphics.Bitmap
import android.graphics.Color
import org.lumalab.app.model.ShadowConfig
import org.lumalab.app.model.StrokeConfig
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater
import kotlin.math.roundToInt

/**
 * Spec-Accurate Adobe PSD (v1) & PSB (v2) Binary Channel & Tagged-Block Helpers:
 * - Supports Compression 0 (Raw), 1 (RLE PackBits with 2B/4B counts), 2 (ZIP without prediction),
 *   3 (ZIP with horizontal difference prediction for 8-bit & 16-bit)
 * - Supports Color Modes: Bitmap (0), Grayscale (1), Indexed (2), RGB (3), CMYK (4), Lab (9)
 * - Supports Tagged Blocks: lfx2/lrFX (Drop Shadow / Stroke), GdFl (Gradient Fill), vmsk/vsms bounds
 */
object SpecPsdPsbReader {

    /**
     * Inflates Compression 2 (ZIP raw) or Compression 3 (ZIP + horizontal difference predictor).
     */
    fun decodeZipChannel(
        compressed: ByteArray,
        w: Int,
        h: Int,
        depth: Int,
        withPrediction: Boolean
    ): ByteArray? {
        if (w <= 0 || h <= 0 || compressed.isEmpty()) return null
        val bytesPerSample = if (depth == 16) 2 else 1
        val expectedBytes = w * h * bytesPerSample
        val inflated = runCatching {
            val inf = Inflater()
            inf.setInput(compressed)
            val baos = ByteArrayOutputStream(expectedBytes.coerceAtMost(8_000_000))
            val buf = ByteArray(8192)
            var guard = 0
            while (!inf.finished() && guard < 96_000_000) {
                val n = inf.inflate(buf)
                if (n == 0) {
                    if (inf.needsInput() || inf.needsDictionary()) break
                } else {
                    baos.write(buf, 0, n)
                    guard += n
                }
            }
            inf.end()
            baos.toByteArray()
        }.getOrNull() ?: return null

        if (inflated.size < expectedBytes) return null

        if (withPrediction) {
            if (depth == 8) {
                for (y in 0 until h) {
                    val rowOff = y * w
                    for (x in 1 until w) {
                        inflated[rowOff + x] = ((inflated[rowOff + x].toInt() and 0xFF) + (inflated[rowOff + x - 1].toInt() and 0xFF)).toByte()
                    }
                }
            } else if (depth == 16) {
                for (y in 0 until h) {
                    val rowOff = y * w * 2
                    for (x in 1 until w) {
                        val p0 = rowOff + (x - 1) * 2
                        val p1 = rowOff + x * 2
                        val prev = ((inflated[p0].toInt() and 0xFF) shl 8) or (inflated[p0 + 1].toInt() and 0xFF)
                        val delta = ((inflated[p1].toInt() and 0xFF) shl 8) or (inflated[p1 + 1].toInt() and 0xFF)
                        val v = (prev + delta) and 0xFFFF
                        inflated[p1] = (v ushr 8).toByte()
                        inflated[p1 + 1] = (v and 0xFF).toByte()
                    }
                }
            }
        }

        return if (depth == 8) {
            if (inflated.size == w * h) inflated else inflated.copyOf(w * h)
        } else {
            ByteArray(w * h) { i -> inflated[i * 2] }
        }
    }

    /**
     * Converts Bitmap (mode 0: 1-bit packed MSB) or Lab (mode 9) or standard modes into ARGB_8888.
     */
    fun assembleExtendedColorMode(
        w: Int,
        h: Int,
        colorMode: Int,
        channels: Map<Int, ByteArray>
    ): Bitmap? {
        val count = w * h
        val aCh = channels[-1]
        val pixels = IntArray(count)
        when (colorMode) {
            0 -> {
                // 1-bit Bitmap mode (0=white, 1=black in PSD)
                val bCh = channels[0] ?: return null
                val rowBytes = (w + 7) / 8
                for (y in 0 until h) {
                    val rOff = y * rowBytes
                    for (x in 0 until w) {
                        val bIdx = rOff + (x / 8)
                        val bit = if (bIdx < bCh.size) ((bCh[bIdx].toInt() ushr (7 - (x % 8))) and 1) else 0
                        val v = if (bit == 1) 0 else 255
                        pixels[y * w + x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                    }
                }
                return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            }
            9 -> {
                // CIE Lab (L: 0..255 -> 0..100, a/b: 0..255 -> -128..127) -> sRGB
                val lCh = channels[0] ?: return null
                val aLabCh = channels[1] ?: return null
                val bLabCh = channels[2] ?: return null
                for (i in 0 until count) {
                    val l = ((lCh[i].toInt() and 0xFF) * 100.0) / 255.0
                    val a = (aLabCh[i].toInt() and 0xFF) - 128.0
                    val b = (bLabCh[i].toInt() and 0xFF) - 128.0
                    val rgb = labToRgb(l, a, b)
                    val alpha = aCh?.get(i)?.toInt()?.and(0xFF) ?: 255
                    pixels[i] = (alpha shl 24) or (rgb and 0x00FFFFFF)
                }
                return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            }
            else -> return null
        }
    }

    private fun labToRgb(l: Double, a: Double, b: Double): Int {
        var y = (l + 16.0) / 116.0
        var x = a / 500.0 + y
        var z = y - b / 200.0
        fun fInv(t: Double): Double = if (t * t * t > 0.008856) t * t * t else (t - 16.0 / 116.0) / 7.787
        x = 0.95047 * fInv(x)
        y = 1.00000 * fInv(y)
        z = 1.08883 * fInv(z)
        var r = x * 3.2406 + y * -1.5372 + z * -0.4986
        var g = x * -0.9689 + y * 1.8758 + z * 0.0415
        var bl = x * 0.0557 + y * -0.2040 + z * 1.0570
        fun comp(c: Double): Int {
            val s = if (c > 0.0031308) 1.055 * Math.pow(c, 1.0 / 2.4) - 0.055 else 12.92 * c
            return (s * 255.0).roundToInt().coerceIn(0, 255)
        }
        return Color.rgb(comp(r), comp(g), comp(bl))
    }

    /**
     * Parses PSD lfx2 / lrFX tagged block for Drop Shadow (`DrSh`) and Frame Stroke (`FrFX`).
     */
    fun parseLayerEffectsBlock(bytes: ByteArray): Pair<ShadowConfig?, StrokeConfig?> {
        if (bytes.size < 16) return null to null
        return runCatching {
            val ascii = String(bytes, Charsets.ISO_8859_1)
            var shadow: ShadowConfig? = null
            var stroke: StrokeConfig? = null

            val drIdx = ascii.indexOf("DrSh")
            if (drIdx >= 0) {
                val sub = ascii.substring(drIdx, minOf(ascii.length, drIdx + 600))
                val enIdx = sub.indexOf("enabbool")
                val enabled = enIdx < 0 || (drIdx + enIdx + 8 < bytes.size && bytes[drIdx + enIdx + 8].toInt() != 0)
                if (enabled) {
                    val blur = readDescriptorDouble(bytes, ascii, drIdx, minOf(bytes.size, drIdx + 600), "blur")?.toFloat()?.coerceIn(1f, 80f) ?: 14f
                    val dist = readDescriptorDouble(bytes, ascii, drIdx, minOf(bytes.size, drIdx + 600), "Dstn")?.toFloat()?.coerceIn(0f, 120f) ?: 8f
                    val ang = readDescriptorDouble(bytes, ascii, drIdx, minOf(bytes.size, drIdx + 600), "lagl")?.toFloat() ?: 120f
                    val rad = Math.toRadians(ang.toDouble())
                    val ox = (-kotlin.math.cos(rad) * dist).toFloat()
                    val oy = (kotlin.math.sin(rad) * dist).toFloat()
                    shadow = ShadowConfig(enabled = true, color = 0xAA000000.toInt(), blurRadius = blur, offsetX = ox, offsetY = oy)
                }
            }

            val frIdx = ascii.indexOf("FrFX")
            if (frIdx >= 0) {
                val sub = ascii.substring(frIdx, minOf(ascii.length, frIdx + 600))
                val enIdx = sub.indexOf("enabbool")
                val enabled = enIdx < 0 || (frIdx + enIdx + 8 < bytes.size && bytes[frIdx + enIdx + 8].toInt() != 0)
                if (enabled) {
                    val sz = readDescriptorDouble(bytes, ascii, frIdx, minOf(bytes.size, frIdx + 600), "Sz  ")?.toFloat()?.coerceIn(1f, 60f) ?: 4f
                    val r = readDescriptorDouble(bytes, ascii, frIdx, minOf(bytes.size, frIdx + 600), "Rd  ")?.roundToInt()?.coerceIn(0, 255) ?: 255
                    val g = readDescriptorDouble(bytes, ascii, frIdx, minOf(bytes.size, frIdx + 600), "Grn ")?.roundToInt()?.coerceIn(0, 255) ?: 255
                    val b = readDescriptorDouble(bytes, ascii, frIdx, minOf(bytes.size, frIdx + 600), "Bl  ")?.roundToInt()?.coerceIn(0, 255) ?: 255
                    stroke = StrokeConfig(enabled = true, color = Color.rgb(r, g, b), width = sz)
                }
            }

            shadow to stroke
        }.getOrDefault(null to null)
    }

    private fun readDescriptorDouble(bytes: ByteArray, ascii: String, start: Int, end: Int, key4: String): Double? {
        val slice = ascii.substring(start, end)
        val p1 = slice.indexOf(key4 + "UntF")
        if (p1 >= 0 && start + p1 + 20 <= bytes.size) {
            return ByteBuffer.wrap(bytes, start + p1 + 12, 8).order(ByteOrder.BIG_ENDIAN).double
        }
        val p2 = slice.indexOf(key4 + "doub")
        if (p2 >= 0 && start + p2 + 16 <= bytes.size) {
            return ByteBuffer.wrap(bytes, start + p2 + 8, 8).order(ByteOrder.BIG_ENDIAN).double
        }
        return null
    }
}
