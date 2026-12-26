package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import org.json.JSONArray
import org.json.JSONObject
import org.lumalab.app.model.*
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Pure-Kotlin offline encoders for all worldwide image, vector/print, and layered project formats.
 * All encoders are wrapped in try/catch (Throwable) and designed to run on Dispatchers.Default / IO.
 */
object UniversalExporters {

    // =========================================================================
    // 1. RASTER IMAGE ENCODERS (BMP, TGA, TIFF, GIF, ICO, HEIF)
    // =========================================================================

    fun encodeBmp(bitmap: Bitmap): ByteArray {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val rowBytes = w * 4
        val imageSize = rowBytes * h
        val fileSize = 54 + imageSize
        val buf = ByteBuffer.allocate(fileSize).order(ByteOrder.LITTLE_ENDIAN)

        // BITMAPFILEHEADER (14 bytes)
        buf.put('B'.code.toByte())
        buf.put('M'.code.toByte())
        buf.putInt(fileSize)
        buf.putShort(0)
        buf.putShort(0)
        buf.putInt(54)

        // BITMAPINFOHEADER (40 bytes) — negative height = top-down 32-bit BGRA
        buf.putInt(40)
        buf.putInt(w)
        buf.putInt(-h)
        buf.putShort(1)
        buf.putShort(32)
        buf.putInt(0) // BI_RGB
        buf.putInt(imageSize)
        buf.putInt(11811) // 300 DPI X
        buf.putInt(11811) // 300 DPI Y
        buf.putInt(0)
        buf.putInt(0)

        for (p in pixels) {
            buf.put((p and 0xFF).toByte())         // B
            buf.put(((p ushr 8) and 0xFF).toByte())  // G
            buf.put(((p ushr 16) and 0xFF).toByte()) // R
            buf.put(((p ushr 24) and 0xFF).toByte()) // A
        }
        return buf.array()
    }

    fun encodeTga(bitmap: Bitmap): ByteArray {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val buf = ByteBuffer.allocate(18 + w * h * 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(0) // ID length
        buf.put(0) // Color map type
        buf.put(2) // Uncompressed true-color
        buf.putShort(0); buf.putShort(0); buf.put(0) // Color map spec
        buf.putShort(0); buf.putShort(0) // X/Y origin
        buf.putShort(w.toShort())
        buf.putShort(h.toShort())
        buf.put(32) // 32-bit BGRA
        buf.put(0x28.toByte()) // Top-left origin + 8-bit alpha

        for (p in pixels) {
            buf.put((p and 0xFF).toByte())
            buf.put(((p ushr 8) and 0xFF).toByte())
            buf.put(((p ushr 16) and 0xFF).toByte())
            buf.put(((p ushr 24) and 0xFF).toByte())
        }
        return buf.array()
    }

    fun encodeTiff(bitmap: Bitmap, dpi: Int = 300): ByteArray {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val stripBytes = w * h * 4
        val numTags = 13
        val ifdOffset = 8
        val ifdSize = 2 + numTags * 12 + 4
        val extraDataOffset = ifdOffset + ifdSize
        // Extra data: BitsPerSample (8 bytes: 4 shorts) + XRes (8 bytes) + YRes (8 bytes) = 24 bytes
        val pixelOffset = extraDataOffset + 24

        val buf = ByteBuffer.allocate(pixelOffset + stripBytes).order(ByteOrder.LITTLE_ENDIAN)
        // TIFF Header (Little-Endian)
        buf.put('I'.code.toByte())
        buf.put('I'.code.toByte())
        buf.putShort(42)
        buf.putInt(ifdOffset)

        // IFD
        buf.putShort(numTags.toShort())
        fun writeTag(tag: Int, type: Int, count: Int, valueOrOffset: Int) {
            buf.putShort(tag.toShort())
            buf.putShort(type.toShort())
            buf.putInt(count)
            buf.putInt(valueOrOffset)
        }
        writeTag(256, 4, 1, w)                  // ImageWidth
        writeTag(257, 4, 1, h)                  // ImageLength
        writeTag(258, 3, 4, extraDataOffset)    // BitsPerSample (8,8,8,8)
        writeTag(259, 3, 1, 1)                  // Compression = None
        writeTag(262, 3, 1, 2)                  // PhotometricInterpretation = RGB
        writeTag(273, 4, 1, pixelOffset)        // StripOffsets
        writeTag(277, 3, 1, 4)                  // SamplesPerPixel = 4 (RGBA)
        writeTag(278, 4, 1, h)                  // RowsPerStrip = h
        writeTag(279, 4, 1, stripBytes)         // StripByteCounts
        writeTag(282, 5, 1, extraDataOffset + 8)  // XResolution
        writeTag(283, 5, 1, extraDataOffset + 16) // YResolution
        writeTag(296, 3, 1, 2)                  // ResolutionUnit = Inch
        writeTag(338, 3, 1, 2)                  // ExtraSamples = Unassociated Alpha
        buf.putInt(0) // Next IFD offset = 0

        val safeDpi = dpi.coerceIn(72, 1200)
        // BitsPerSample: 4 x short(8)
        repeat(4) { buf.putShort(8) }
        // XResolution rational (dpi / 1)
        buf.putInt(safeDpi); buf.putInt(1)
        // YResolution rational (dpi / 1)
        buf.putInt(safeDpi); buf.putInt(1)

        // RGBA pixel bytes
        for (p in pixels) {
            buf.put(((p ushr 16) and 0xFF).toByte()) // R
            buf.put(((p ushr 8) and 0xFF).toByte())  // G
            buf.put((p and 0xFF).toByte())         // B
            buf.put(((p ushr 24) and 0xFF).toByte()) // A
        }
        return buf.array()
    }

    /**
     * Uncompressed Print-Ready CMYK TIFF (PhotometricInterpretation = 5 Separated CMYK, 4x8-bit channels).
     */
    fun encodeCmykTiff(bitmap: Bitmap, dpi: Int = 300): ByteArray {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val stripBytes = w * h * 4
        val numTags = 12
        val ifdOffset = 8
        val ifdSize = 2 + numTags * 12 + 4
        val extraDataOffset = ifdOffset + ifdSize
        val pixelOffset = extraDataOffset + 24

        val buf = ByteBuffer.allocate(pixelOffset + stripBytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.put('I'.code.toByte())
        buf.put('I'.code.toByte())
        buf.putShort(42)
        buf.putInt(ifdOffset)

        buf.putShort(numTags.toShort())
        fun writeTag(tag: Int, type: Int, count: Int, valueOrOffset: Int) {
            buf.putShort(tag.toShort())
            buf.putShort(type.toShort())
            buf.putInt(count)
            buf.putInt(valueOrOffset)
        }
        writeTag(256, 4, 1, w)
        writeTag(257, 4, 1, h)
        writeTag(258, 3, 4, extraDataOffset)
        writeTag(259, 3, 1, 1)
        writeTag(262, 3, 1, 5) // PhotometricInterpretation = Separated (CMYK)
        writeTag(273, 4, 1, pixelOffset)
        writeTag(277, 3, 1, 4) // SamplesPerPixel = 4 (C, M, Y, K)
        writeTag(278, 4, 1, h)
        writeTag(279, 4, 1, stripBytes)
        writeTag(282, 5, 1, extraDataOffset + 8)
        writeTag(283, 5, 1, extraDataOffset + 16)
        writeTag(296, 3, 1, 2)
        buf.putInt(0)

        repeat(4) { buf.putShort(8) }
        val safeDpi = dpi.coerceIn(72, 1200)
        buf.putInt(safeDpi); buf.putInt(1)
        buf.putInt(safeDpi); buf.putInt(1)

        for (p in pixels) {
            val a = ((p ushr 24) and 0xFF) / 255f
            val r = (((p ushr 16) and 0xFF) * a + 255f * (1f - a)) / 255f
            val g = (((p ushr 8) and 0xFF) * a + 255f * (1f - a)) / 255f
            val b = ((p and 0xFF) * a + 255f * (1f - a)) / 255f
            val k = 1f - maxOf(r, maxOf(g, b))
            val denom = (1f - k).coerceAtLeast(0.0001f)
            val cVal = if (k >= 0.999f) 0f else ((1f - r - k) / denom).coerceIn(0f, 1f)
            val mVal = if (k >= 0.999f) 0f else ((1f - g - k) / denom).coerceIn(0f, 1f)
            val yVal = if (k >= 0.999f) 0f else ((1f - b - k) / denom).coerceIn(0f, 1f)
            buf.put((cVal * 255f).toInt().coerceIn(0, 255).toByte())
            buf.put((mVal * 255f).toInt().coerceIn(0, 255).toByte())
            buf.put((yVal * 255f).toInt().coerceIn(0, 255).toByte())
            buf.put((k * 255f).toInt().coerceIn(0, 255).toByte())
        }
        return buf.array()
    }

    fun encodeIco(bitmap: Bitmap): ByteArray {
        val maxDim = 256
        val srcW = bitmap.width.coerceAtLeast(1)
        val srcH = bitmap.height.coerceAtLeast(1)
        val scale = min(1f, min(maxDim.toFloat() / srcW, maxDim.toFloat() / srcH))
        val w = (srcW * scale).roundToInt().coerceIn(1, 256)
        val h = (srcH * scale).roundToInt().coerceIn(1, 256)
        val scaled = if (w != srcW || h != srcH) Bitmap.createScaledBitmap(bitmap, w, h, true) else bitmap
        val pngBytes = try {
            ByteArrayOutputStream().apply {
                scaled.compress(Bitmap.CompressFormat.PNG, 100, this)
            }.toByteArray()
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
        }

        val buf = ByteBuffer.allocate(6 + 16 + pngBytes.size).order(ByteOrder.LITTLE_ENDIAN)
        // ICONDIR
        buf.putShort(0) // Reserved
        buf.putShort(1) // Type = 1 (ICO)
        buf.putShort(1) // Count = 1
        // ICONDIRENTRY
        buf.put(if (w >= 256) 0.toByte() else w.toByte())
        buf.put(if (h >= 256) 0.toByte() else h.toByte())
        buf.put(0) // ColorCount
        buf.put(0) // Reserved
        buf.putShort(1)  // Planes
        buf.putShort(32) // BitCount
        buf.putInt(pngBytes.size)
        buf.putInt(22) // ImageOffset (6 + 16)
        buf.put(pngBytes)
        return buf.array()
    }

    private fun clampProportional(rawW: Float, rawH: Float, maxLongEdge: Int): Pair<Int, Int> {
        val sw = rawW.coerceAtLeast(1f)
        val sh = rawH.coerceAtLeast(1f)
        val ratio = minOf(1f, maxLongEdge.toFloat() / maxOf(sw, sh))
        return (sw * ratio).roundToInt().coerceAtLeast(1) to (sh * ratio).roundToInt().coerceAtLeast(1)
    }

    fun encodeGif(bitmap: Bitmap): ByteArray {
        val (w, h) = clampProportional(bitmap.width.toFloat(), bitmap.height.toFloat(), 4096)
        val src = if (w != bitmap.width || h != bitmap.height) {
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else bitmap
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        if (src !== bitmap && !src.isRecycled) src.recycle()

        // Build 256-color palette: 0..215 = 6x6x6 RGB cube, 216..254 = 39 grayscale steps, 255 = transparent
        val palette = ByteArray(256 * 3)
        var idx = 0
        for (r in 0..5) {
            for (g in 0..5) {
                for (b in 0..5) {
                    palette[idx++] = (r * 51).toByte()
                    palette[idx++] = (g * 51).toByte()
                    palette[idx++] = (b * 51).toByte()
                }
            }
        }
        for (i in 0 until 39) {
            val v = ((i * 255) / 38).toByte()
            palette[idx++] = v; palette[idx++] = v; palette[idx++] = v
        }
        palette[idx++] = 0; palette[idx++] = 0; palette[idx] = 0

        var hasAlpha = false
        val indices = ByteArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val a = (c ushr 24) and 0xFF
            if (a < 128) {
                hasAlpha = true
                indices[i] = 255.toByte()
            } else {
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val ri = (r * 5 + 127) / 255
                val gi = (g * 5 + 127) / 255
                val bi = (b * 5 + 127) / 255
                indices[i] = (ri * 36 + gi * 6 + bi).toByte()
            }
        }

        val out = ByteArrayOutputStream(w * h / 2 + 1024)
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        // Logical Screen Descriptor
        writeShortLE(out, w)
        writeShortLE(out, h)
        out.write(0xF7) // Global Color Table Flag (1), Color Res (7), Sort (0), Size (7 -> 256 colors)
        out.write(0)    // Background Color Index
        out.write(0)    // Pixel Aspect Ratio
        out.write(palette)

        if (hasAlpha) {
            // Graphic Control Extension for transparency index 255
            out.write(0x21); out.write(0xF9); out.write(4)
            out.write(0x01) // Transparent Color Flag
            writeShortLE(out, 0)
            out.write(255)  // Transparent Color Index
            out.write(0)
        }

        // Image Descriptor
        out.write(0x2C)
        writeShortLE(out, 0); writeShortLE(out, 0)
        writeShortLE(out, w); writeShortLE(out, h)
        out.write(0) // No local color table

        // LZW Minimum Code Size = 8
        out.write(8)
        writeGifLzw(out, indices, 8)
        out.write(0)    // Block Terminator
        out.write(0x3B) // GIF Trailer
        return out.toByteArray()
    }

    private fun writeGifLzw(out: OutputStream, pixels: ByteArray, minCodeSize: Int) {
        val clearCode = 1 shl minCodeSize
        val eofCode = clearCode + 1
        var codeSize = minCodeSize + 1
        var nextCode = eofCode + 1
        val maxTableSize = 4096

        val table = HashMap<Int, Int>(4096)
        fun resetTable() {
            table.clear()
            codeSize = minCodeSize + 1
            nextCode = eofCode + 1
        }

        val block = ByteArray(256)
        var blockLen = 0
        var bitBuf = 0
        var bitCount = 0

        fun emitByte(b: Int) {
            block[blockLen++] = b.toByte()
            if (blockLen == 255) {
                out.write(255)
                out.write(block, 0, 255)
                blockLen = 0
            }
        }

        fun emitCode(code: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) {
                emitByte(bitBuf and 0xFF)
                bitBuf = bitBuf ushr 8
                bitCount -= 8
            }
        }

        emitCode(clearCode)
        if (pixels.isEmpty()) {
            emitCode(eofCode)
        } else {
            var prefix = pixels[0].toInt() and 0xFF
            for (i in 1 until pixels.size) {
                val c = pixels[i].toInt() and 0xFF
                val key = (prefix shl 8) or c
                val hit = table[key]
                if (hit != null) {
                    prefix = hit
                } else {
                    emitCode(prefix)
                    if (nextCode < maxTableSize) {
                        table[key] = nextCode++
                        if (nextCode >= (1 shl codeSize) && codeSize < 12) {
                            codeSize++
                        }
                    } else {
                        emitCode(clearCode)
                        resetTable()
                    }
                    prefix = c
                }
            }
            emitCode(prefix)
            emitCode(eofCode)
        }
        if (bitCount > 0) emitByte(bitBuf and 0xFF)
        if (blockLen > 0) {
            out.write(blockLen)
            out.write(block, 0, blockLen)
        }
    }

    fun encodeHeifOrFallback(bitmap: Bitmap): Pair<ByteArray, String> {
        // Android platform doesn't ship a standalone HeifWriter without androidx.heifwriter;
        // use WEBP_LOSSY (API 30+) or JPEG wrapped safely so export never fails on any ARM64 device.
        val baos = ByteArrayOutputStream()
        val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        bitmap.compress(fmt, 92, baos)
        return baos.toByteArray() to "image/webp"
    }

    // =========================================================================
    // 2. VECTOR & PRINT EXPORTERS (EPS, AI)
    // =========================================================================

    fun exportProjectToEps(state: ProjectState, outW: Int = state.canvasWidth, outH: Int = state.canvasHeight): String {
        val cw = state.canvasWidth.toFloat().coerceAtLeast(1f)
        val ch = state.canvasHeight.toFloat().coerceAtLeast(1f)
        val w = outW.coerceAtLeast(1)
        val h = outH.coerceAtLeast(1)
        val sx = w.toFloat() / cw
        val sy = h.toFloat() / ch

        val sb = StringBuilder()
        sb.append("%!PS-Adobe-3.0 EPSF-3.0\n")
        sb.append("%%BoundingBox: 0 0 $w $h\n")
        sb.append("%%HiResBoundingBox: 0.00 0.00 ${fmt(w.toFloat())} ${fmt(h.toFloat())}\n")
        sb.append("%%Creator: LumaLab Pro Vector Engine\n")
        sb.append("%%LanguageLevel: 2\n")
        sb.append("%%EndComments\n")
        sb.append("gsave\n")
        // Map top-left Y-down canvas coords to PostScript bottom-left Y-up
        sb.append("0 ${fmt(h.toFloat())} translate\n")
        sb.append("${fmt3(sx)} ${fmt3(-sy)} scale\n")
        sb.append("0 0 ${fmt(cw)} ${fmt(ch)} rectclip\n")

        // Background
        when (val bg = state.background) {
            is CanvasBackground.Transparent -> Unit
            is CanvasBackground.SolidColor -> {
                sb.append("${psRgb(bg.color)} setrgbcolor 0 0 ${fmt(cw)} ${fmt(ch)} rectfill\n")
            }
            is CanvasBackground.Gradient -> {
                val c1 = bg.config.resolvedStops().firstOrNull()?.color ?: bg.config.startColor
                sb.append("${psRgb(c1)} setrgbcolor 0 0 ${fmt(cw)} ${fmt(ch)} rectfill\n")
            }
            is CanvasBackground.Image -> {
                val bmp = BitmapUtils.getCachedBitmap(bg.imagePath, 1024, allowSyncDecode = true)
                if (bmp != null && !bmp.isRecycled) {
                    val srcW = bmp.width.coerceAtLeast(1).toFloat()
                    val srcH = bmp.height.coerceAtLeast(1).toFloat()
                    val scale = maxOf(cw / srcW, ch / srcH)
                    val drawW = srcW * scale
                    val drawH = srcH * scale
                    val drawX = (cw - drawW) / 2f
                    val drawY = (ch - drawH) / 2f
                    appendPsRasterImage(sb, bmp, drawX, drawY, drawW, drawH)
                }
            }
        }

        val byId = state.layers.associateBy { it.id }
        var openEpsGroupId: String? = null
        for (layer in state.layers) {
            if (layer is GroupLayer) {
                if (openEpsGroupId != null) {
                    sb.append("%AI5_EndLayer\n")
                }
                sb.append("%AI5_BeginLayer\n% (${layer.name.replace("(", "[").replace(")", "]")})\n")
                openEpsGroupId = layer.id
                continue
            }
            if (!LayerGroupUtils.isEffectivelyVisible(layer, byId)) continue
            val needsRasterEps = !layer.perspective.isIdentity() && layer.perspective.enabled ||
                layer.opacity < 0.99f ||
                when (layer) {
                    is ImageLayer -> layer.psFilter.isActive() || layer.shapeMask.type != ShapeMaskType.NONE || layer.bezierMask.enabled || layer.rasterMask.enabled
                    is ShapeLayer -> layer.psFilter.isActive() || layer.shapeMask.type != ShapeMaskType.NONE || layer.bezierMask.enabled || layer.rasterMask.enabled
                    is TextLayer -> layer.psFilter.isActive() || layer.shapeMask.type != ShapeMaskType.NONE || layer.bezierMask.enabled || layer.rasterMask.enabled || layer.is3dTextEnabled
                    is VectorLayer -> layer.shapeMask.type != ShapeMaskType.NONE || layer.bezierMask.enabled || layer.rasterMask.enabled
                    else -> false
                }
            if (needsRasterEps) {
                val bounds = PerspectiveWarpEngine.computeExpandedCanvasBounds(
                    layer,
                    if (layer is TextLayer) CanvasRenderer.measureTextLayerHeight(layer) else null
                )
                val bw = bounds.width().roundToInt().coerceIn(8, 2048)
                val bh = bounds.height().roundToInt().coerceIn(8, 2048)
                val lBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                val lc = Canvas(lBmp)
                lc.translate(-bounds.left, -bounds.top)
                CanvasRenderer.drawLayer(lc, layer, 2048, synchronous = true)
                sb.append("gsave\n")
                appendPsRasterImage(sb, lBmp, bounds.left, bounds.top, bounds.width(), bounds.height())
                sb.append("grestore\n")
                if (!lBmp.isRecycled) lBmp.recycle()
                continue
            }
            sb.append("gsave\n")
            sb.append("${fmt(layer.x)} ${fmt(layer.y)} translate\n")
            if (abs(layer.rotation) > 0.01f) sb.append("${fmt(layer.rotation)} rotate\n")
            if (abs(layer.scaleX - 1f) > 0.001f || abs(layer.scaleY - 1f) > 0.001f) {
                sb.append("${fmt3(layer.scaleX)} ${fmt3(layer.scaleY)} scale\n")
            }
            when (layer) {
                is TextLayer -> appendTextLayerEps(sb, layer)
                is ShapeLayer -> {
                    val hw = layer.width / 2f; val hh = layer.height / 2f
                    val path = CanvasRenderer.buildShapePath(layer.shapeType, -hw, -hh, hw, hh, layer.cornerRadius)
                    appendAndroidPathEps(sb, path, layer.fillColor, if (layer.stroke.enabled) layer.stroke else null)
                }
                is ArrowLayer -> {
                    val path = SvgExporter.buildArrowOutlinePath(layer)
                    appendAndroidPathEps(sb, path, layer.fillColor, if (layer.stroke.enabled) layer.stroke else null)
                }
                is BezierLayer -> appendBezierLayerEps(sb, layer)
                is DrawingLayer -> appendDrawingLayerEps(sb, layer)
                is VectorLayer -> appendVectorLayerEps(sb, layer)
                is ImageLayer -> {
                    val bmp = BitmapUtils.getCachedBitmap(layer.imagePath, 1024, allowSyncDecode = true)
                    if (bmp != null && !bmp.isRecycled) {
                        val hw = layer.width / 2f; val hh = layer.height / 2f
                        appendPsRasterImage(sb, bmp, -hw, -hh, layer.width, layer.height)
                    }
                }
                is GroupLayer -> {}
            }
            sb.append("grestore\n")
        }
        if (openEpsGroupId != null) {
            sb.append("%AI5_EndLayer\n")
        }

        sb.append("grestore\n")
        sb.append("%%EOF\n")
        return sb.toString()
    }

    fun exportVectorPathsToEps(paths: List<VectorPathItem>, width: Float, height: Float): String {
        val w = width.coerceAtLeast(1f)
        val h = height.coerceAtLeast(1f)
        val sb = StringBuilder()
        sb.append("%!PS-Adobe-3.0 EPSF-3.0\n")
        sb.append("%%BoundingBox: 0 0 ${w.roundToInt()} ${h.roundToInt()}\n")
        sb.append("%%Creator: LumaLab Image Trace\n")
        sb.append("%%EndComments\n")
        sb.append("gsave\n0 ${fmt(h)} translate\n1 -1 scale\n")
        for (item in paths) {
            if (item.svgPathData.isBlank()) continue
            val path = androidx.core.graphics.PathParser.createPathFromPathData(item.svgPathData) ?: continue
            val sc = if (item.strokeColor != null && item.strokeWidth > 0f) StrokeConfig(enabled = true, color = item.strokeColor, width = item.strokeWidth) else null
            appendAndroidPathEps(sb, path, item.fillColor, sc, useEvenOdd = item.useEvenOdd)
        }
        sb.append("grestore\n%%EOF\n")
        return sb.toString()
    }

    fun exportProjectToAi(context: Context, state: ProjectState, outW: Int, outH: Int): ByteArray {
        val pdf = PdfDocument()
        return try {
            val info = PdfDocument.PageInfo.Builder(outW.coerceAtLeast(1), outH.coerceAtLeast(1), 1).create()
            val page = pdf.startPage(info)
            ExportManager.renderVectorPdfPage(page.canvas, state, outW.coerceAtLeast(1), outH.coerceAtLeast(1))
            pdf.finishPage(page)
            ByteArrayOutputStream().apply { pdf.writeTo(this) }.toByteArray()
        } finally {
            pdf.close()
        }
    }

    fun exportVectorPathsToAi(context: Context, paths: List<VectorPathItem>, width: Float, height: Float): ByteArray {
        val (w, h) = clampProportional(width.coerceAtLeast(64f), height.coerceAtLeast(64f), 8192)
        val pdf = PdfDocument()
        return try {
            val info = PdfDocument.PageInfo.Builder(w, h, 1).create()
            val page = pdf.startPage(info)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            for (item in paths) {
                if (item.svgPathData.isBlank()) continue
                val path = androidx.core.graphics.PathParser.createPathFromPathData(item.svgPathData) ?: continue
                path.fillType = if (item.useEvenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
                paint.color = item.fillColor
                page.canvas.drawPath(path, paint)
            }
            pdf.finishPage(page)
            ByteArrayOutputStream().apply { pdf.writeTo(this) }.toByteArray()
        } finally {
            pdf.close()
        }
    }

    // =========================================================================
    // 3. LAYERED PROJECT EXPORTERS (PSD with lsct groups, ZIP)
    // =========================================================================

    fun exportProjectToPsd(state: ProjectState, outW: Int = state.canvasWidth, outH: Int = state.canvasHeight): ByteArray {
        val (w, h) = clampProportional(outW.toFloat(), outH.toFloat(), 8192)
        val sx = w.toFloat() / state.canvasWidth.coerceAtLeast(1).toFloat()
        val sy = h.toFloat() / state.canvasHeight.coerceAtLeast(1).toFloat()

        // Build PSD layer list bottom-to-top, expanding GroupLayer into </Group> (type 3) + children + Group folder (type 1/2)
        data class PsdLayerEntry(
            val name: String,
            val opacity: Int,
            val visible: Boolean,
            val blendKey: String,
            val isGroupDivider: Boolean,
            val groupSectionType: Int, // 0=normal, 1=open folder, 2=closed folder, 3=closing </Group>
            val left: Int,
            val top: Int,
            val right: Int,
            val bottom: Int,
            val rleChannels: List<ByteArray>, // [Alpha, R, G, B]
            val isClipped: Boolean = false
        )

        val entries = ArrayList<PsdLayerEntry>()

        // Background layer at bottom
        if (state.background !is CanvasBackground.Transparent) {
            val bgBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                val c = Canvas(bgBmp)
                c.scale(sx, sy)
                val bgOnly = state.copy(layers = emptyList(), globalEffects = GlobalEffects())
                CanvasRenderer.renderProject(c, bgOnly, max(w, h), synchronous = true)
                val chans = encodePsdLayerChannelsRle(bgBmp, 0, 0, w, h)
                entries.add(PsdLayerEntry("Background", 255, true, "norm", false, 0, 0, 0, w, h, chans))
            } finally {
                if (!bgBmp.isRecycled) bgBmp.recycle()
            }
        }

        // Flatten tree bottom-to-top so PSD group dividers wrap children properly
        val byId = state.layers.associateBy { it.id }
        val emitted = HashSet<String>()

        fun renderLeafEntry(layer: CanvasLayer): PsdLayerEntry? {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            return try {
                val c = Canvas(bmp)
                c.scale(sx, sy)
                val singleState = state.copy(
                    background = CanvasBackground.Transparent,
                    layers = listOf(layer.withCommon(
                        opacity = 1f, // Opacity stored in PSD layer record
                        blendMode = LayerBlendMode.NORMAL // Blend mode stored in PSD layer record
                    )),
                    globalEffects = GlobalEffects()
                )
                CanvasRenderer.renderProject(c, singleState, max(w, h), synchronous = true)
                val bounds = findOpaqueBounds(bmp) ?: return PsdLayerEntry(
                    name = layer.name,
                    opacity = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255),
                    visible = layer.isVisible,
                    blendKey = psdBlendKey(layer.blendMode),
                    isClipped = layer.isClippedToBelow,
                    isGroupDivider = false,
                    groupSectionType = 0,
                    left = 0, top = 0, right = 0, bottom = 0,
                    rleChannels = List(4) { ByteArray(0) }
                )
                val chans = encodePsdLayerChannelsRle(bmp, bounds.left, bounds.top, bounds.right, bounds.bottom)
                PsdLayerEntry(
                    name = layer.name,
                    opacity = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255),
                    visible = layer.isVisible,
                    blendKey = psdBlendKey(layer.blendMode),
                    isClipped = layer.isClippedToBelow,
                    isGroupDivider = false,
                    groupSectionType = 0,
                    left = bounds.left, top = bounds.top, right = bounds.right, bottom = bounds.bottom,
                    rleChannels = chans
                )
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }

        fun emitNode(layer: CanvasLayer) {
            if (!emitted.add(layer.id)) return
            if (layer is GroupLayer) {
                entries.add(
                    PsdLayerEntry(
                        name = "</Layer group>",
                        opacity = 255, visible = true, blendKey = "norm",
                        isGroupDivider = true, groupSectionType = 3,
                        left = 0, top = 0, right = 0, bottom = 0,
                        rleChannels = List(4) { ByteArray(0) }
                    )
                )
                state.layers.filter { it.parentGroupId == layer.id }.forEach { child -> emitNode(child) }
                entries.add(
                    PsdLayerEntry(
                        name = layer.name,
                        opacity = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255),
                        visible = layer.isVisible,
                        blendKey = psdBlendKey(layer.blendMode),
                        isGroupDivider = true,
                        groupSectionType = if (layer.isExpanded) 1 else 2,
                        left = 0, top = 0, right = 0, bottom = 0,
                        rleChannels = List(4) { ByteArray(0) }
                    )
                )
            } else {
                renderLeafEntry(layer)?.let { entries.add(it) }
            }
        }

        for (layer in state.layers) {
            if (layer.parentGroupId == null || byId[layer.parentGroupId] == null) {
                emitNode(layer)
            }
        }

        // Build Layer Info bytes
        val layerInfoBaos = ByteArrayOutputStream()
        val liOut = DataOutputStream(layerInfoBaos)
        liOut.writeShort(entries.size)
        val channelIds = intArrayOf(-1, 0, 1, 2)
        for (e in entries) {
            liOut.writeInt(e.top)
            liOut.writeInt(e.left)
            liOut.writeInt(e.bottom)
            liOut.writeInt(e.right)
            liOut.writeShort(4) // 4 channels: A, R, G, B
            for (ci in 0 until 4) {
                liOut.writeShort(channelIds[ci])
                liOut.writeInt(2 + e.rleChannels[ci].size) // 2-byte compression flag + RLE data
            }
            liOut.write("8BIM".toByteArray(Charsets.US_ASCII))
            liOut.write(e.blendKey.toByteArray(Charsets.US_ASCII))
            liOut.writeByte(e.opacity)
            liOut.writeByte(if (e.isClipped) 1 else 0) // clipping: 0=base, 1=non-base (clipped)
            val flags = if (e.visible) 0x00 else 0x02
            liOut.writeByte(flags)
            liOut.writeByte(0) // filler

            // Extra Data Field
            val extraBaos = ByteArrayOutputStream()
            val exOut = DataOutputStream(extraBaos)
            exOut.writeInt(0) // Layer mask data len
            exOut.writeInt(0) // Blending ranges len

            // Pascal string layer name padded to multiple of 4 bytes
            val nameBytes = e.name.take(255).toByteArray(Charsets.UTF_8)
            val pascalLen = 1 + nameBytes.size
            exOut.writeByte(nameBytes.size)
            exOut.write(nameBytes)
            val pad = (4 - (pascalLen % 4)) % 4
            repeat(pad) { exOut.writeByte(0) }

            // Additional Layer Info: 'luni' (Unicode name)
            val utf16Chars = e.name.toCharArray()
            val luniLen = 4 + utf16Chars.size * 2
            val luniPad = (4 - (luniLen % 4)) % 4
            exOut.write("8BIMluni".toByteArray(Charsets.US_ASCII))
            exOut.writeInt(luniLen + luniPad)
            exOut.writeInt(utf16Chars.size)
            for (ch in utf16Chars) exOut.writeShort(ch.code)
            repeat(luniPad) { exOut.writeByte(0) }

            // Additional Layer Info: 'lsct' (Section divider for GroupLayer)
            if (e.isGroupDivider) {
                exOut.write("8BIMlsct".toByteArray(Charsets.US_ASCII))
                exOut.writeInt(12)
                exOut.writeInt(e.groupSectionType)
                exOut.write("8BIM".toByteArray(Charsets.US_ASCII))
                exOut.write(e.blendKey.toByteArray(Charsets.US_ASCII))
            }

            exOut.flush()
            val extraBytes = extraBaos.toByteArray()
            liOut.writeInt(extraBytes.size)
            liOut.write(extraBytes)
        }
        for (e in entries) {
            for (ci in 0 until 4) {
                liOut.writeShort(1) // Compression = 1 (RLE PackBits)
                liOut.write(e.rleChannels[ci])
            }
        }
        liOut.flush()
        var layerInfoBytes = layerInfoBaos.toByteArray()
        if (layerInfoBytes.size % 2 != 0) {
            layerInfoBytes += 0.toByte()
        }

        // Write full PSD stream
        val psdOut = ByteArrayOutputStream(layerInfoBytes.size + 1024 * 64)
        val out = DataOutputStream(psdOut)
        // Header (26 bytes)
        out.write("8BPS".toByteArray(Charsets.US_ASCII))
        out.writeShort(1) // Version 1
        repeat(6) { out.writeByte(0) }
        out.writeShort(4) // Channels: RGBA
        out.writeInt(h)
        out.writeInt(w)
        out.writeShort(8) // 8 bits/channel
        out.writeShort(3) // RGB Color

        // Color Mode Data
        out.writeInt(0)
        // Image Resources
        out.writeInt(0)

        // Layer and Mask Information
        out.writeInt(4 + layerInfoBytes.size + 4)
        out.writeInt(layerInfoBytes.size)
        out.write(layerInfoBytes)
        out.writeInt(0) // Global layer mask info

        // Merged Composite Image Data (RLE PackBits, planar R, G, B, A)
        val mergedBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val c = Canvas(mergedBmp)
            c.scale(sx, sy)
            CanvasRenderer.renderProject(c, state, max(w, h), synchronous = true)
            out.writeShort(1) // RLE compression
            val mergedChans = encodePsdCompositeRle(mergedBmp, w, h)
            out.write(mergedChans)
        } finally {
            if (!mergedBmp.isRecycled) mergedBmp.recycle()
        }
        out.flush()
        return psdOut.toByteArray()
    }

    fun exportProjectToLayerZip(state: ProjectState, outW: Int = state.canvasWidth, outH: Int = state.canvasHeight): ByteArray {
        val (w, h) = clampProportional(outW.toFloat(), outH.toFloat(), 8192)
        val sx = w.toFloat() / state.canvasWidth.coerceAtLeast(1).toFloat()
        val sy = h.toFloat() / state.canvasHeight.coerceAtLeast(1).toFloat()

        val baos = ByteArrayOutputStream()
        val manifest = JSONObject().apply {
            put("projectName", state.projectName)
            put("width", w)
            put("height", h)
        }
        val layersArr = JSONArray()

        ZipOutputStream(baos).use { zos ->
            // Composite
            val compBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                val c = Canvas(compBmp)
                c.scale(sx, sy)
                CanvasRenderer.renderProject(c, state, max(w, h), synchronous = true)
                zos.putNextEntry(ZipEntry("composite.png"))
                compBmp.compress(Bitmap.CompressFormat.PNG, 100, zos)
                zos.closeEntry()
            } finally {
                if (!compBmp.isRecycled) compBmp.recycle()
            }

            state.layers.forEachIndexed { idx, layer ->
                val obj = JSONObject().apply {
                    put("index", idx)
                    put("id", layer.id)
                    put("name", layer.name)
                    put("type", layer::class.java.simpleName)
                    put("x", layer.x)
                    put("y", layer.y)
                    put("width", layer.width)
                    put("height", layer.height)
                    put("opacity", layer.opacity)
                    put("visible", layer.isVisible)
                    put("blendMode", layer.blendMode.name)
                    put("parentGroupId", layer.parentGroupId)
                }
                if (layer !is GroupLayer) {
                    val safeName = layer.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "layer" }
                    val entryName = String.format(Locale.US, "layers/%02d_%s.png", idx + 1, safeName)
                    obj.put("file", entryName)
                    val lBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    try {
                        val lc = Canvas(lBmp)
                        lc.scale(sx, sy)
                        val single = state.copy(
                            background = CanvasBackground.Transparent,
                            layers = listOf(layer),
                            globalEffects = GlobalEffects()
                        )
                        CanvasRenderer.renderProject(lc, single, max(w, h), synchronous = true)
                        zos.putNextEntry(ZipEntry(entryName))
                        lBmp.compress(Bitmap.CompressFormat.PNG, 100, zos)
                        zos.closeEntry()
                    } finally {
                        if (!lBmp.isRecycled) lBmp.recycle()
                    }
                }
                layersArr.put(obj)
            }
            manifest.put("layers", layersArr)
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return baos.toByteArray()
    }

    // =========================================================================
    // 4. OPENXML OFFICE EXPORTERS (.PPTX, .DOCX) VIA PURE-KOTLIN ZIPOUTPUTSTREAM
    // =========================================================================

    private fun xmlEscape(raw: String): String {
        val sb = StringBuilder(raw.length + 16)
        for (ch in raw) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                '\t', '\n', '\r' -> sb.append(ch)
                else -> if (ch.code >= 0x20) sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun hexRgb6(color: Int): String =
        String.format(Locale.US, "%02X%02X%02X", (color ushr 16) and 0xFF, (color ushr 8) and 0xFF, color and 0xFF)

    private fun pptxShapePreset(type: ShapeType): String = when (type) {
        ShapeType.ROUNDED_RECT -> "roundRect"
        ShapeType.CIRCLE -> "ellipse"
        ShapeType.TRIANGLE -> "triangle"
        ShapeType.RIGHT_TRIANGLE -> "rtTriangle"
        ShapeType.DIAMOND -> "diamond"
        ShapeType.PENTAGON -> "pentagon"
        ShapeType.HEXAGON -> "hexagon"
        ShapeType.OCTAGON -> "octagon"
        ShapeType.TRAPEZOID -> "trapezoid"
        ShapeType.PARALLELOGRAM -> "parallelogram"
        ShapeType.STAR -> "star5"
        ShapeType.STAR_6 -> "star6"
        ShapeType.STARBURST -> "star12"
        ShapeType.HEART -> "heart"
        ShapeType.CROSS -> "plus"
        ShapeType.ARROW -> "rightArrow"
        ShapeType.DOUBLE_ARROW -> "leftRightArrow"
        ShapeType.SPEECH_BUBBLE -> "wedgeRoundRectCallout"
        ShapeType.CRESCENT -> "moon"
        ShapeType.ARCH -> "blockArc"
        else -> "rect"
    }

    private fun renderLayerToPngBytes(pageState: ProjectState, layer: CanvasLayer, maxEdge: Int = 1600): Triple<ByteArray, Int, Int>? {
        val cw = pageState.canvasWidth.coerceAtLeast(1)
        val ch = pageState.canvasHeight.coerceAtLeast(1)
        val scale = minOf(1f, maxEdge.toFloat() / maxOf(cw, ch).toFloat())
        val bw = (cw * scale).roundToInt().coerceAtLeast(16)
        val bh = (ch * scale).roundToInt().coerceAtLeast(16)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        return try {
            val c = Canvas(bmp)
            c.scale(bw.toFloat() / cw.toFloat(), bh.toFloat() / ch.toFloat())
            val single = pageState.copy(
                background = CanvasBackground.Transparent,
                layers = listOf(layer),
                globalEffects = GlobalEffects()
            )
            CanvasRenderer.renderProject(c, single, maxOf(bw, bh), synchronous = true)
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
            Triple(baos.toByteArray(), bw, bh)
        } catch (_: Throwable) {
            null
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    fun exportProjectToPptx(
        state: ProjectState,
        outW: Int = state.canvasWidth,
        outH: Int = state.canvasHeight,
        pageIndices: List<Int>? = null
    ): ByteArray {
        val allPages = state.resolvedPages()
        val indices = (pageIndices?.takeIf { it.isNotEmpty() } ?: allPages.indices.toList())
            .filter { it in allPages.indices }
            .ifEmpty { listOf(0) }

        val firstPage = state.pageProjectState(indices.first())
        val cw = firstPage.canvasWidth.coerceAtLeast(1)
        val ch = firstPage.canvasHeight.coerceAtLeast(1)
        val slideCxEmu = cw.toLong() * 9525L
        val slideCyEmu = ch.toLong() * 9525L

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun putTextEntry(path: String, content: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }

            fun putBytesEntry(path: String, bytes: ByteArray) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(bytes)
                zos.closeEntry()
            }

            val slideOverrides = StringBuilder()
            val presRelEntries = StringBuilder()
            val presSlideIds = StringBuilder()
            var mediaCounter = 0

            indices.forEachIndexed { seqIdx, pageIdx ->
                val slideNum = seqIdx + 1
                val pState = state.pageProjectState(pageIdx)
                val pCw = pState.canvasWidth.coerceAtLeast(1)
                val pCh = pState.canvasHeight.coerceAtLeast(1)
                val sxEmu = slideCxEmu.toDouble() / pCw.toDouble()
                val syEmu = slideCyEmu.toDouble() / pCh.toDouble()

                slideOverrides.append("  <Override PartName=\"/ppt/slides/slide$slideNum.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>\n")
                presRelEntries.append("  <Relationship Id=\"rIdSlide$slideNum\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide$slideNum.xml\"/>\n")
                presSlideIds.append("    <p:sldId id=\"${256 + seqIdx}\" r:id=\"rIdSlide$slideNum\"/>\n")

                val slideRels = StringBuilder()
                slideRels.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
                slideRels.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n")
                slideRels.append("  <Relationship Id=\"rIdLayout\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>\n")

                var nextRelId = 1
                var shapeId = 2
                val bgXml = StringBuilder()
                when (val bg = pState.background) {
                    is CanvasBackground.SolidColor -> {
                        bgXml.append("    <p:bg><p:bgPr><a:solidFill><a:srgbClr val=\"${hexRgb6(bg.color)}\"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>\n")
                    }
                    is CanvasBackground.Gradient -> {
                        val stops = bg.config.resolvedStops()
                        bgXml.append("    <p:bg><p:bgPr><a:gradFill><a:gsLst>")
                        stops.forEach { st ->
                            val pos = (st.position.coerceIn(0f, 1f) * 100000f).roundToInt()
                            bgXml.append("<a:gs pos=\"$pos\"><a:srgbClr val=\"${hexRgb6(st.color)}\"/></a:gs>")
                        }
                        val ang = (bg.config.angleDegrees * 60000f).roundToInt()
                        bgXml.append("</a:gsLst><a:lin ang=\"$ang\" scaled=\"1\"/></a:gradFill><a:effectLst/></p:bgPr></p:bg>\n")
                    }
                    is CanvasBackground.Image -> {
                        val bgBmp = BitmapUtils.getCachedBitmap(bg.imagePath, 1920, allowSyncDecode = true)
                        if (bgBmp != null && !bgBmp.isRecycled) {
                            val imgBaos = ByteArrayOutputStream()
                            bgBmp.compress(Bitmap.CompressFormat.PNG, 100, imgBaos)
                            val mName = "media_bg_${++mediaCounter}.png"
                            putBytesEntry("ppt/media/$mName", imgBaos.toByteArray())
                            val rId = "rId${nextRelId++}"
                            slideRels.append("  <Relationship Id=\"$rId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"../media/$mName\"/>\n")
                            bgXml.append("    <p:bg><p:bgPr><a:blipFill><a:blip r:embed=\"$rId\"/><a:stretch><a:fillRect/></a:stretch></a:blipFill><a:effectLst/></p:bgPr></p:bg>\n")
                        }
                    }
                    CanvasBackground.Transparent -> Unit
                }

                val spTreeBody = StringBuilder()
                val byId = pState.layers.associateBy { it.id }
                for (layer in pState.layers) {
                    if (layer is GroupLayer || !LayerGroupUtils.isEffectivelyVisible(layer, byId)) continue
                    val idNow = shapeId++
                    val effOpacity = LayerGroupUtils.effectiveOpacity(layer, byId)

                    when (layer) {
                        is TextLayer -> {
                            val effH = maxOf(layer.height, CanvasRenderer.measureTextLayerHeight(layer))
                            val lw = (layer.width * abs(layer.scaleX)).coerceAtLeast(32f)
                            val lh = (effH * abs(layer.scaleY)).coerceAtLeast(24f)
                            val xEmu = ((layer.x - lw / 2f) * sxEmu).roundToLong()
                            val yEmu = ((layer.y - lh / 2f) * syEmu).roundToLong()
                            val wEmu = (lw * sxEmu).roundToLong().coerceAtLeast(9525L)
                            val hEmu = (lh * syEmu).roundToLong().coerceAtLeast(9525L)
                            val rotEmu = (layer.rotation * 60000f).roundToLong()
                            val szHundredths = (layer.fontSize * 0.75f * abs(layer.scaleY) * 100f).roundToInt().coerceIn(600, 40000)
                            val algn = when (layer.alignment) {
                                TextAlignMode.CENTER, TextAlignMode.JUSTIFY_CENTER -> "ctr"
                                TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> "r"
                                TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL -> "just"
                                TextAlignMode.LEFT -> "l"
                            }
                            val fontName = FontManager.resolveFontDisplayName(layer.fontKey).ifBlank { "Sans" }
                            val bFlag = if (layer.isBold) "1" else "0"
                            val iFlag = if (layer.isItalic) "1" else "0"
                            val uAttr = if (layer.isUnderline) " u=\"sng\"" else ""
                            val alphaPct = (effOpacity * 100000f).roundToInt().coerceIn(0, 100000)

                            spTreeBody.append("      <p:sp>\n")
                            spTreeBody.append("        <p:nvSpPr><p:cNvPr id=\"$idNow\" name=\"${xmlEscape(layer.name)}\"/><p:cNvSpPr txBox=\"1\"/><p:nvPr/></p:nvSpPr>\n")
                            spTreeBody.append("        <p:spPr><a:xfrm rot=\"$rotEmu\"><a:off x=\"$xEmu\" y=\"$yEmu\"/><a:ext cx=\"$wEmu\" cy=\"$hEmu\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom><a:noFill/></p:spPr>\n")
                            spTreeBody.append("        <p:txBody><a:bodyPr wrap=\"square\" lIns=\"0\" tIns=\"0\" rIns=\"0\" bIns=\"0\"/><a:lstStyle/>\n")
                            val lines = layer.text.split('\n')
                            for (line in lines) {
                                spTreeBody.append("          <a:p><a:pPr algn=\"$algn\"/>")
                                if (line.isNotEmpty()) {
                                    spTreeBody.append("<a:r><a:rPr lang=\"en-US\" sz=\"$szHundredths\" b=\"$bFlag\" i=\"$iFlag\"$uAttr dirty=\"0\"><a:solidFill><a:srgbClr val=\"${hexRgb6(layer.color)}\"><a:alpha val=\"$alphaPct\"/></a:srgbClr></a:solidFill><a:latin typeface=\"${xmlEscape(fontName)}\"/></a:rPr><a:t>${xmlEscape(line)}</a:t></a:r>")
                                } else {
                                    spTreeBody.append("<a:endParaRPr lang=\"en-US\" sz=\"$szHundredths\"/>")
                                }
                                spTreeBody.append("</a:p>\n")
                            }
                            spTreeBody.append("        </p:txBody>\n")
                            spTreeBody.append("      </p:sp>\n")
                        }
                        is ShapeLayer -> {
                            val lw = (layer.width * abs(layer.scaleX)).coerceAtLeast(8f)
                            val lh = (layer.height * abs(layer.scaleY)).coerceAtLeast(8f)
                            val xEmu = ((layer.x - lw / 2f) * sxEmu).roundToLong()
                            val yEmu = ((layer.y - lh / 2f) * syEmu).roundToLong()
                            val wEmu = (lw * sxEmu).roundToLong().coerceAtLeast(9525L)
                            val hEmu = (lh * syEmu).roundToLong().coerceAtLeast(9525L)
                            val rotEmu = (layer.rotation * 60000f).roundToLong()
                            val prst = pptxShapePreset(layer.shapeType)
                            val alphaPct = (effOpacity * layer.fillOpacity * 100000f).roundToInt().coerceIn(0, 100000)

                            spTreeBody.append("      <p:sp>\n")
                            spTreeBody.append("        <p:nvSpPr><p:cNvPr id=\"$idNow\" name=\"${xmlEscape(layer.name)}\"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>\n")
                            spTreeBody.append("        <p:spPr><a:xfrm rot=\"$rotEmu\"><a:off x=\"$xEmu\" y=\"$yEmu\"/><a:ext cx=\"$wEmu\" cy=\"$hEmu\"/></a:xfrm><a:prstGeom prst=\"$prst\"><a:avLst/></a:prstGeom>")
                            spTreeBody.append("<a:solidFill><a:srgbClr val=\"${hexRgb6(layer.fillColor)}\"><a:alpha val=\"$alphaPct\"/></a:srgbClr></a:solidFill>")
                            if (layer.stroke.enabled && layer.stroke.width > 0f) {
                                val lnW = (layer.stroke.width * 12700f).roundToLong().coerceAtLeast(6350L)
                                spTreeBody.append("<a:ln w=\"$lnW\"><a:solidFill><a:srgbClr val=\"${hexRgb6(layer.stroke.color)}\"/></a:solidFill></a:ln>")
                            } else {
                                spTreeBody.append("<a:ln><a:noFill/></a:ln>")
                            }
                            spTreeBody.append("</p:spPr>\n")
                            spTreeBody.append("      </p:sp>\n")
                        }
                        is ImageLayer -> {
                            val bmp = BitmapUtils.getCachedBitmap(layer.imagePath, 1600, allowSyncDecode = true)
                            if (bmp != null && !bmp.isRecycled) {
                                val imgBaos = ByteArrayOutputStream()
                                bmp.compress(Bitmap.CompressFormat.PNG, 100, imgBaos)
                                val mName = "media_img_${++mediaCounter}.png"
                                putBytesEntry("ppt/media/$mName", imgBaos.toByteArray())
                                val rId = "rId${nextRelId++}"
                                slideRels.append("  <Relationship Id=\"$rId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"../media/$mName\"/>\n")

                                val lw = (layer.width * abs(layer.scaleX)).coerceAtLeast(8f)
                                val lh = (layer.height * abs(layer.scaleY)).coerceAtLeast(8f)
                                val xEmu = ((layer.x - lw / 2f) * sxEmu).roundToLong()
                                val yEmu = ((layer.y - lh / 2f) * syEmu).roundToLong()
                                val wEmu = (lw * sxEmu).roundToLong().coerceAtLeast(9525L)
                                val hEmu = (lh * syEmu).roundToLong().coerceAtLeast(9525L)
                                val rotEmu = (layer.rotation * 60000f).roundToLong()

                                spTreeBody.append("      <p:pic>\n")
                                spTreeBody.append("        <p:nvPicPr><p:cNvPr id=\"$idNow\" name=\"${xmlEscape(layer.name)}\"/><p:cNvPicPr/><p:nvPr/></p:nvPicPr>\n")
                                spTreeBody.append("        <p:blipFill><a:blip r:embed=\"$rId\"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>\n")
                                spTreeBody.append("        <p:spPr><a:xfrm rot=\"$rotEmu\"><a:off x=\"$xEmu\" y=\"$yEmu\"/><a:ext cx=\"$wEmu\" cy=\"$hEmu\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr>\n")
                                spTreeBody.append("      </p:pic>\n")
                            }
                        }
                        else -> {
                            val rendered = renderLayerToPngBytes(pState, layer, 1400)
                            if (rendered != null) {
                                val mName = "media_layer_${++mediaCounter}.png"
                                putBytesEntry("ppt/media/$mName", rendered.first)
                                val rId = "rId${nextRelId++}"
                                slideRels.append("  <Relationship Id=\"$rId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"../media/$mName\"/>\n")
                                spTreeBody.append("      <p:pic>\n")
                                spTreeBody.append("        <p:nvPicPr><p:cNvPr id=\"$idNow\" name=\"${xmlEscape(layer.name)}\"/><p:cNvPicPr/><p:nvPr/></p:nvPicPr>\n")
                                spTreeBody.append("        <p:blipFill><a:blip r:embed=\"$rId\"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>\n")
                                spTreeBody.append("        <p:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$slideCxEmu\" cy=\"$slideCyEmu\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr>\n")
                                spTreeBody.append("      </p:pic>\n")
                            }
                        }
                    }
                }

                slideRels.append("</Relationships>\n")
                putTextEntry("ppt/slides/_rels/slide$slideNum.xml.rels", slideRels.toString())

                val slideXml = buildString {
                    append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
                    append("<p:sld xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\">\n")
                    append("  <p:cSld>\n")
                    append(bgXml)
                    append("    <p:spTree>\n")
                    append("      <p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>\n")
                    append("      <p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/><a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>\n")
                    append(spTreeBody)
                    append("    </p:spTree>\n")
                    append("  </p:cSld>\n")
                    append("  <p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>\n")
                    append("</p:sld>\n")
                }
                putTextEntry("ppt/slides/slide$slideNum.xml", slideXml)
            }

            putTextEntry(
                "[Content_Types].xml",
                buildString {
                    append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
                    append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">\n")
                    append("  <Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>\n")
                    append("  <Default Extension=\"xml\" ContentType=\"application/xml\"/>\n")
                    append("  <Default Extension=\"png\" ContentType=\"image/png\"/>\n")
                    append("  <Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>\n")
                    append("  <Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>\n")
                    append("  <Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml\"/>\n")
                    append("  <Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml\"/>\n")
                    append("  <Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>\n")
                    append(slideOverrides)
                    append("</Types>\n")
                }
            )

            putTextEntry(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
</Relationships>
"""
            )

            putTextEntry(
                "ppt/_rels/presentation.xml.rels",
                buildString {
                    append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
                    append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n")
                    append("  <Relationship Id=\"rIdMaster1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"slideMasters/slideMaster1.xml\"/>\n")
                    append("  <Relationship Id=\"rIdTheme1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme\" Target=\"theme/theme1.xml\"/>\n")
                    append(presRelEntries)
                    append("</Relationships>\n")
                }
            )

            putTextEntry(
                "ppt/presentation.xml",
                buildString {
                    append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
                    append("<p:presentation xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\">\n")
                    append("  <p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rIdMaster1\"/></p:sldMasterIdLst>\n")
                    append("  <p:sldIdLst>\n")
                    append(presSlideIds)
                    append("  </p:sldIdLst>\n")
                    append("  <p:sldSz cx=\"$slideCxEmu\" cy=\"$slideCyEmu\"/>\n")
                    append("  <p:notesSz cx=\"6858000\" cy=\"9144000\"/>\n")
                    append("</p:presentation>\n")
                }
            )

            putTextEntry(
                "ppt/slideMasters/_rels/slideMaster1.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/>
</Relationships>
"""
            )

            putTextEntry(
                "ppt/slideMasters/slideMaster1.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr></p:spTree></p:cSld>
  <p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>
  <p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst>
</p:sldMaster>
"""
            )

            putTextEntry(
                "ppt/slideLayouts/_rels/slideLayout1.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>
</Relationships>
"""
            )

            putTextEntry(
                "ppt/slideLayouts/slideLayout1.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" type="blank">
  <p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr></p:spTree></p:cSld>
  <p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>
</p:sldLayout>
"""
            )

            putTextEntry(
                "ppt/theme/theme1.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="LumaLab Theme">
  <a:themeElements>
    <a:clrScheme name="LumaLab">
      <a:dk1><a:srgbClr val="000000"/></a:dk1><a:lt1><a:srgbClr val="FFFFFF"/></a:lt1>
      <a:dk2><a:srgbClr val="262626"/></a:dk2><a:lt2><a:srgbClr val="F4F4F5"/></a:lt2>
      <a:accent1><a:srgbClr val="2680EB"/></a:accent1><a:accent2><a:srgbClr val="10B981"/></a:accent2>
      <a:accent3><a:srgbClr val="F59E0B"/></a:accent3><a:accent4><a:srgbClr val="EF4444"/></a:accent4>
      <a:accent5><a:srgbClr val="8B5CF6"/></a:accent5><a:accent6><a:srgbClr val="06B6D4"/></a:accent6>
      <a:hlink><a:srgbClr val="2680EB"/></a:hlink><a:folHlink><a:srgbClr val="6366F1"/></a:folHlink>
    </a:clrScheme>
    <a:fontScheme name="LumaLab"><a:majorFont><a:latin typeface="Calibri"/></a:majorFont><a:minorFont><a:latin typeface="Calibri"/></a:minorFont></a:fontScheme>
    <a:fmtScheme name="LumaLab"><a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst><a:lnStyleLst><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst><a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst><a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst></a:fmtScheme>
  </a:themeElements>
</a:theme>
"""
            )
        }
        return baos.toByteArray()
    }

    fun exportProjectToDocx(
        state: ProjectState,
        outW: Int = state.canvasWidth,
        outH: Int = state.canvasHeight,
        pageIndices: List<Int>? = null
    ): ByteArray {
        val allPages = state.resolvedPages()
        val indices = (pageIndices?.takeIf { it.isNotEmpty() } ?: allPages.indices.toList())
            .filter { it in allPages.indices }
            .ifEmpty { listOf(0) }

        val firstPage = state.pageProjectState(indices.first())
        val aspect = firstPage.canvasWidth.coerceAtLeast(1).toFloat() / firstPage.canvasHeight.coerceAtLeast(1).toFloat()
        val pgWTwips: Int
        val pgHTwips: Int
        if (aspect >= 1.15f) {
            // Landscape A4
            pgWTwips = 16838
            pgHTwips = (16838f / aspect).roundToInt().coerceIn(5760, 22680)
        } else {
            // Portrait A4
            pgWTwips = 11906
            pgHTwips = (11906f / aspect).roundToInt().coerceIn(5760, 22680)
        }
        val marTwips = 720 // 0.5 inch margin
        val contentWidthEmu = ((pgWTwips - marTwips * 2).coerceAtLeast(1440) * 635L)

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun putTextEntry(path: String, content: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }

            fun putBytesEntry(path: String, bytes: ByteArray) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(bytes)
                zos.closeEntry()
            }

            val docRels = StringBuilder()
            docRels.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
            docRels.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n")

            val bodyXml = StringBuilder()
            var imgCounter = 0
            var docPrId = 1

            fun appendImageParagraph(pngBytes: ByteArray, bmpW: Int, bmpH: Int, name: String) {
                val imgNum = ++imgCounter
                val rId = "rIdImg$imgNum"
                val mName = "media/img_$imgNum.png"
                putBytesEntry("word/$mName", pngBytes)
                docRels.append("  <Relationship Id=\"$rId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"$mName\"/>\n")

                val cxEmu = contentWidthEmu.coerceAtMost(bmpW.toLong() * 9525L)
                val cyEmu = ((cxEmu.toDouble() * bmpH.coerceAtLeast(1)) / bmpW.coerceAtLeast(1)).roundToLong().coerceAtLeast(9525L)
                val pid = docPrId++
                bodyXml.append("    <w:p><w:pPr><w:jc w:val=\"center\"/></w:pPr><w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\" xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\"><wp:extent cx=\"$cxEmu\" cy=\"$cyEmu\"/><wp:docPr id=\"$pid\" name=\"${xmlEscape(name)}\"/><a:graphic xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\"><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:pic xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:nvPicPr><pic:cNvPr id=\"$pid\" name=\"${xmlEscape(name)}\"/><pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip r:embed=\"$rId\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cxEmu\" cy=\"$cyEmu\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>\n")
            }

            indices.forEachIndexed { seqIdx, pageIdx ->
                if (seqIdx > 0) {
                    bodyXml.append("    <w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>\n")
                }
                val pState = state.pageProjectState(pageIdx)
                val byId = pState.layers.associateBy { it.id }
                val sortedLayers = pState.layers
                    .filter { it !is GroupLayer && LayerGroupUtils.isEffectivelyVisible(it, byId) }
                    .sortedBy { it.y }

                // If page has a non-plain background or non-text layers, include a crisp page preview or individual image layers + editable text
                val hasComplexVisualBg = pState.background is CanvasBackground.Image || pState.background is CanvasBackground.Gradient
                if (hasComplexVisualBg && sortedLayers.none { it is ImageLayer }) {
                    val (cwSafe, chSafe) = clampProportional(pState.canvasWidth.toFloat(), pState.canvasHeight.toFloat(), 1400)
                    val bgBmp = Bitmap.createBitmap(cwSafe, chSafe, Bitmap.Config.ARGB_8888)
                    try {
                        val c = Canvas(bgBmp)
                        c.scale(cwSafe.toFloat() / pState.canvasWidth.coerceAtLeast(1), chSafe.toFloat() / pState.canvasHeight.coerceAtLeast(1))
                        CanvasRenderer.renderBackgroundWithEffects(c, pState, maxOf(cwSafe, chSafe), synchronous = true)
                        val imgBaos = ByteArrayOutputStream()
                        bgBmp.compress(Bitmap.CompressFormat.PNG, 100, imgBaos)
                        appendImageParagraph(imgBaos.toByteArray(), cwSafe, chSafe, "Background")
                    } finally {
                        if (!bgBmp.isRecycled) bgBmp.recycle()
                    }
                }

                for (layer in sortedLayers) {
                    when (layer) {
                        is TextLayer -> {
                            val jc = when (layer.alignment) {
                                TextAlignMode.CENTER, TextAlignMode.JUSTIFY_CENTER -> "center"
                                TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> "right"
                                TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL -> "both"
                                TextAlignMode.LEFT -> "left"
                            }
                            val halfPts = (layer.fontSize * 0.75f * abs(layer.scaleY) * 2f).roundToInt().coerceIn(16, 160)
                            val colorHex = hexRgb6(layer.color).let { hex ->
                                if (hex == "FFFFFF" && pState.background is CanvasBackground.SolidColor && pState.background.color == Color.WHITE) "111111" else hex
                            }
                            val fontName = FontManager.resolveFontDisplayName(layer.fontKey).ifBlank { "Calibri" }
                            for (line in layer.text.split('\n')) {
                                bodyXml.append("    <w:p><w:pPr><w:jc w:val=\"$jc\"/><w:spacing w:after=\"120\"/></w:pPr>")
                                if (line.isNotEmpty()) {
                                    bodyXml.append("<w:r><w:rPr><w:rFonts w:ascii=\"${xmlEscape(fontName)}\" w:hAnsi=\"${xmlEscape(fontName)}\"/>")
                                    if (layer.isBold) bodyXml.append("<w:b/>")
                                    if (layer.isItalic) bodyXml.append("<w:i/>")
                                    if (layer.isUnderline) bodyXml.append("<w:u w:val=\"single\"/>")
                                    bodyXml.append("<w:color w:val=\"$colorHex\"/><w:sz w:val=\"$halfPts\"/><w:szCs w:val=\"$halfPts\"/></w:rPr>")
                                    bodyXml.append("<w:t xml:space=\"preserve\">${xmlEscape(line)}</w:t></w:r>")
                                }
                                bodyXml.append("</w:p>\n")
                            }
                        }
                        is ImageLayer -> {
                            val bmp = BitmapUtils.getCachedBitmap(layer.imagePath, 1400, allowSyncDecode = true)
                            if (bmp != null && !bmp.isRecycled) {
                                val imgBaos = ByteArrayOutputStream()
                                bmp.compress(Bitmap.CompressFormat.PNG, 100, imgBaos)
                                appendImageParagraph(imgBaos.toByteArray(), bmp.width, bmp.height, layer.name)
                            }
                        }
                        else -> {
                            val rendered = renderLayerToPngBytes(pState, layer, 1200)
                            if (rendered != null) {
                                appendImageParagraph(rendered.first, rendered.second, rendered.third, layer.name)
                            }
                        }
                    }
                }
            }

            docRels.append("</Relationships>\n")
            putTextEntry("word/_rels/document.xml.rels", docRels.toString())

            putTextEntry(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Default Extension="png" ContentType="image/png"/>
  <Default Extension="jpg" ContentType="image/jpeg"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>
"""
            )

            putTextEntry(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>
"""
            )

            putTextEntry(
                "word/document.xml",
                buildString {
                    append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
                    append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">\n")
                    append("  <w:body>\n")
                    append(bodyXml)
                    append("    <w:sectPr><w:pgSz w:w=\"$pgWTwips\" w:h=\"$pgHTwips\"/><w:pgMar w:top=\"$marTwips\" w:right=\"$marTwips\" w:bottom=\"$marTwips\" w:left=\"$marTwips\" w:header=\"720\" w:footer=\"720\" w:gutter=\"0\"/></w:sectPr>\n")
                    append("  </w:body>\n")
                    append("</w:document>\n")
                }
            )
        }
        return baos.toByteArray()
    }

    // =========================================================================
    // INTERNAL HELPERS (EPS, PSD RLE, Byte helpers)
    // =========================================================================

    private fun appendTextLayerEps(sb: StringBuilder, layer: TextLayer) {
        val typeface = FontManager.resolveTypeface(layer.fontKey, layer.isBold, layer.isItalic)
        val rawText = layer.text.ifEmpty { " " }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = layer.fontSize
            isUnderlineText = layer.isUnderline
            isStrikeThruText = layer.isStrikethrough
            letterSpacing = if (CanvasRenderer.isCursiveRtlScript(rawText)) 0f else layer.letterSpacing
        }
        val availW = (layer.width - layer.paddingH * 2f).roundToInt().coerceAtLeast(32)
        val layoutAlign = CanvasRenderer.resolveStaticLayoutAlignment(rawText, layer.alignment)
        val layout = StaticLayout.Builder.obtain(rawText, 0, rawText.length, paint, availW)
            .setAlignment(layoutAlign)
            .setLineSpacing(0f, layer.lineSpacing)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setIncludePad(true)
            .build()
        val combined = Path()
        val linePath = Path()
        val ox = -availW / 2f
        val oy = -layout.height / 2f
        for (i in 0 until layout.lineCount) {
            val s = layout.getLineStart(i); val e = layout.getLineEnd(i)
            val str = rawText.substring(s, e).trimEnd('\n', '\r')
            if (str.isEmpty()) continue
            linePath.reset()
            paint.getTextPath(str, 0, str.length, ox + layout.getLineLeft(i), oy + layout.getLineBaseline(i), linePath)
            combined.addPath(linePath)
        }
        appendAndroidPathEps(sb, combined, layer.color, if (layer.stroke.enabled) layer.stroke else null)
    }

    private fun appendBezierLayerEps(sb: StringBuilder, layer: BezierLayer) {
        if (layer.nodes.size < 2) return
        val hw = layer.width / 2f; val hh = layer.height / 2f
        fun nx(v: Float) = -hw + v * layer.width
        fun ny(v: Float) = -hh + v * layer.height
        val path = Path()
        val nodes = layer.nodes
        path.moveTo(nx(nodes[0].x), ny(nodes[0].y))
        for (i in 1 until nodes.size) {
            val prev = nodes[i - 1]; val cur = nodes[i]
            path.cubicTo(nx(prev.c2x), ny(prev.c2y), nx(cur.c1x), ny(cur.c1y), nx(cur.x), ny(cur.y))
        }
        if (layer.isClosed && nodes.size >= 3) {
            val last = nodes.last(); val first = nodes.first()
            path.cubicTo(nx(last.c2x), ny(last.c2y), nx(first.c1x), ny(first.c1y), nx(first.x), ny(first.y))
            path.close()
        }
        appendAndroidPathEps(
            sb, path,
            if (layer.fillEnabled) layer.fillColor else null,
            if (layer.stroke.enabled) layer.stroke else null
        )
    }

    private fun appendDrawingLayerEps(sb: StringBuilder, layer: DrawingLayer) {
        val hw = layer.width / 2f; val hh = layer.height / 2f
        for (st in layer.strokes) {
            if (st.isEraser || st.points.isEmpty()) continue
            val path = Path()
            val pts = st.points
            path.moveTo(pts[0].x - hw, pts[0].y - hh)
            for (i in 1 until pts.size) {
                val prev = pts[i - 1]; val cur = pts[i]
                path.quadTo(prev.x - hw, prev.y - hh, (prev.x + cur.x) * 0.5f - hw, (prev.y + cur.y) * 0.5f - hh)
            }
            if (st.fillInside) path.close()
            appendAndroidPathEps(sb, path, if (st.fillInside) st.color else null, StrokeConfig(enabled = true, color = st.color, width = st.width))
        }
    }

    private fun appendVectorLayerEps(sb: StringBuilder, layer: VectorLayer) {
        val hw = layer.width.coerceAtLeast(1f) / 2f
        val hh = layer.height.coerceAtLeast(1f) / 2f
        val sx = layer.width.coerceAtLeast(1f) / layer.sourceWidth.coerceAtLeast(1f)
        val sy = layer.height.coerceAtLeast(1f) / layer.sourceHeight.coerceAtLeast(1f)
        sb.append("gsave ${fmt(-hw)} ${fmt(-hh)} translate ${fmt3(sx)} ${fmt3(sy)} scale\n")
        for (item in layer.paths) {
            if (item.svgPathData.isBlank()) continue
            val path = androidx.core.graphics.PathParser.createPathFromPathData(item.svgPathData) ?: continue
            val fillCol = layer.fillColorOverride ?: item.fillColor
            val sc = if (item.strokeColor != null && item.strokeWidth > 0f) StrokeConfig(enabled = true, color = item.strokeColor, width = item.strokeWidth) else null
            appendAndroidPathEps(sb, path, fillCol, sc, useEvenOdd = item.useEvenOdd)
        }
        sb.append("grestore\n")
    }

    private fun appendAndroidPathEps(
        sb: StringBuilder,
        path: Path,
        fillColor: Int?,
        stroke: StrokeConfig?,
        useEvenOdd: Boolean = false
    ) {
        if (path.isEmpty) return
        val pathCmds = StringBuilder("newpath\n")
        if (Build.VERSION.SDK_INT >= 34) {
            val iter = path.getPathIterator()
            val pts = FloatArray(8)
            while (iter.hasNext()) {
                when (iter.next(pts, 0)) {
                    android.graphics.PathIterator.VERB_MOVE -> pathCmds.append("${fmt(pts[0])} ${fmt(pts[1])} moveto\n")
                    android.graphics.PathIterator.VERB_LINE -> pathCmds.append("${fmt(pts[2])} ${fmt(pts[3])} lineto\n")
                    android.graphics.PathIterator.VERB_QUAD -> {
                        val cx1 = pts[0] + (2f / 3f) * (pts[2] - pts[0])
                        val cy1 = pts[1] + (2f / 3f) * (pts[3] - pts[1])
                        val cx2 = pts[4] + (2f / 3f) * (pts[2] - pts[4])
                        val cy2 = pts[5] + (2f / 3f) * (pts[3] - pts[5])
                        pathCmds.append("${fmt(cx1)} ${fmt(cy1)} ${fmt(cx2)} ${fmt(cy2)} ${fmt(pts[4])} ${fmt(pts[5])} curveto\n")
                    }
                    android.graphics.PathIterator.VERB_CONIC -> {
                        val w = if (pts[6].isFinite() && pts[6] >= 0f) pts[6] else 0.70710678f
                        val a = (4f * w) / (3f * (1f + w))
                        val cx1 = pts[0] + a * (pts[2] - pts[0])
                        val cy1 = pts[1] + a * (pts[3] - pts[1])
                        val cx2 = pts[4] + a * (pts[2] - pts[4])
                        val cy2 = pts[5] + a * (pts[3] - pts[5])
                        pathCmds.append("${fmt(cx1)} ${fmt(cy1)} ${fmt(cx2)} ${fmt(cy2)} ${fmt(pts[4])} ${fmt(pts[5])} curveto\n")
                    }
                    android.graphics.PathIterator.VERB_CUBIC -> {
                        pathCmds.append("${fmt(pts[2])} ${fmt(pts[3])} ${fmt(pts[4])} ${fmt(pts[5])} ${fmt(pts[6])} ${fmt(pts[7])} curveto\n")
                    }
                    android.graphics.PathIterator.VERB_CLOSE -> pathCmds.append("closepath\n")
                    android.graphics.PathIterator.VERB_DONE -> Unit
                    else -> Unit
                }
            }
        } else {
            val pm = PathMeasure(path, false)
            val pos = FloatArray(2)
            do {
                val len = pm.length
                if (len <= 0.1f) continue
                val steps = (len / 0.9f).roundToInt().coerceIn(4, 160)
                for (i in 0..steps) {
                    if (pm.getPosTan((i.toFloat() / steps) * len, pos, null)) {
                        pathCmds.append("${fmt(pos[0])} ${fmt(pos[1])} ${if (i == 0) "moveto" else "lineto"}\n")
                    }
                }
                if (pm.isClosed) pathCmds.append("closepath\n")
            } while (pm.nextContour())
        }
        val cmds = pathCmds.toString()
        if (fillColor != null && ((fillColor ushr 24) and 0xFF) > 0) {
            sb.append(cmds)
            sb.append("${psRgb(fillColor)} setrgbcolor ${if (useEvenOdd) "eofill" else "fill"}\n")
        }
        if (stroke != null && stroke.enabled && stroke.width > 0f) {
            sb.append(cmds)
            sb.append("${psRgb(stroke.color)} setrgbcolor ${fmt(stroke.width)} setlinewidth 1 setlinecap 1 setlinejoin stroke\n")
        }
    }

    private fun appendPsRasterImage(sb: StringBuilder, bmp: Bitmap, x: Float, y: Float, w: Float, h: Float) {
        val maxSide = 256
        val scale = min(1f, min(maxSide.toFloat() / bmp.width.coerceAtLeast(1), maxSide.toFloat() / bmp.height.coerceAtLeast(1)))
        val rw = (bmp.width * scale).roundToInt().coerceIn(1, 256)
        val rh = (bmp.height * scale).roundToInt().coerceIn(1, 256)
        val scaled = if (rw != bmp.width || rh != bmp.height) Bitmap.createScaledBitmap(bmp, rw, rh, true) else bmp
        try {
            val px = IntArray(rw * rh)
            scaled.getPixels(px, 0, rw, 0, 0, rw, rh)
            sb.append("gsave\n")
            sb.append("${fmt(x)} ${fmt(y)} translate ${fmt(w)} ${fmt(h)} scale\n")
            sb.append("/picstr ${rw * 3} string def\n")
            sb.append("$rw $rh 8 [$rw 0 0 $rh 0 0] { currentfile picstr readhexstring pop } false 3 colorimage\n")
            for (row in 0 until rh) {
                for (col in 0 until rw) {
                    val c = px[row * rw + col]
                    sb.append(String.format(Locale.US, "%02x%02x%02x", (c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF))
                }
                sb.append('\n')
            }
            sb.append("grestore\n")
        } finally {
            if (scaled !== bmp && !scaled.isRecycled) scaled.recycle()
        }
    }

    private fun findOpaqueBounds(bmp: Bitmap): android.graphics.Rect? {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                if (((px[rowOff + x] ushr 24) and 0xFF) != 0) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        return if (maxX < minX || maxY < minY) null else android.graphics.Rect(minX, minY, maxX + 1, maxY + 1)
    }

    private fun encodePsdLayerChannelsRle(bmp: Bitmap, left: Int, top: Int, right: Int, bottom: Int): List<ByteArray> {
        val rw = (right - left).coerceAtLeast(0)
        val rh = (bottom - top).coerceAtLeast(0)
        if (rw == 0 || rh == 0) return List(4) { ByteArray(0) }
        val px = IntArray(rw * rh)
        bmp.getPixels(px, 0, rw, left, top, rw, rh)
        val shifts = intArrayOf(24, 16, 8, 0) // A, R, G, B
        return shifts.map { shift ->
            val counts = ShortArray(rh)
            val rows = ArrayList<ByteArray>(rh)
            for (y in 0 until rh) {
                val raw = ByteArray(rw)
                val rowOff = y * rw
                for (x in 0 until rw) raw[x] = ((px[rowOff + x] ushr shift) and 0xFF).toByte()
                val rle = packBits(raw)
                counts[y] = rle.size.toShort()
                rows.add(rle)
            }
            val baos = ByteArrayOutputStream(rh * 2 + rw * rh / 2)
            val dos = DataOutputStream(baos)
            for (c in counts) dos.writeShort(c.toInt())
            for (r in rows) dos.write(r)
            dos.flush()
            baos.toByteArray()
        }
    }

    private fun encodePsdCompositeRle(bmp: Bitmap, w: Int, h: Int): ByteArray {
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val shifts = intArrayOf(16, 8, 0, 24) // R, G, B, A
        val counts = ShortArray(4 * h)
        val rows = ArrayList<ByteArray>(4 * h)
        var ci = 0
        for (shift in shifts) {
            for (y in 0 until h) {
                val raw = ByteArray(w)
                val rowOff = y * w
                for (x in 0 until w) raw[x] = ((px[rowOff + x] ushr shift) and 0xFF).toByte()
                val rle = packBits(raw)
                counts[ci++] = rle.size.toShort()
                rows.add(rle)
            }
        }
        val baos = ByteArrayOutputStream(4 * h * 2 + w * h)
        val dos = DataOutputStream(baos)
        for (c in counts) dos.writeShort(c.toInt())
        for (r in rows) dos.write(r)
        dos.flush()
        return baos.toByteArray()
    }

    private fun packBits(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(input.size + input.size / 64 + 8)
        var i = 0
        val n = input.size
        while (i < n) {
            var run = 1
            while (i + run < n && run < 128 && input[i + run] == input[i]) run++
            if (run >= 3) {
                out.write((257 - run) and 0xFF)
                out.write(input[i].toInt() and 0xFF)
                i += run
            } else {
                val start = i
                var lit = 0
                while (i < n && lit < 128) {
                    var ahead = 1
                    while (i + ahead < n && ahead < 3 && input[i + ahead] == input[i]) ahead++
                    if (ahead >= 3 && lit > 0) break
                    i++
                    lit++
                }
                out.write((lit - 1) and 0xFF)
                out.write(input, start, lit)
            }
        }
        return out.toByteArray()
    }

    private fun psdBlendKey(mode: LayerBlendMode): String = when (mode) {
        LayerBlendMode.NORMAL -> "norm"
        LayerBlendMode.MULTIPLY -> "mul "
        LayerBlendMode.SCREEN -> "scrn"
        LayerBlendMode.OVERLAY -> "over"
        LayerBlendMode.DARKEN -> "dark"
        LayerBlendMode.LIGHTEN -> "lite"
        LayerBlendMode.COLOR_DODGE -> "div "
        LayerBlendMode.COLOR_BURN -> "idiv"
        LayerBlendMode.LINEAR_BURN -> "lbrn"
        LayerBlendMode.DARKER_COLOR -> "dkCl"
        LayerBlendMode.LINEAR_DODGE -> "lddg"
        LayerBlendMode.LIGHTER_COLOR -> "lgCl"
        LayerBlendMode.SOFT_LIGHT -> "sLit"
        LayerBlendMode.HARD_LIGHT -> "hLit"
        LayerBlendMode.VIVID_LIGHT -> "vLit"
        LayerBlendMode.LINEAR_LIGHT -> "lLit"
        LayerBlendMode.PIN_LIGHT -> "pLit"
        LayerBlendMode.HARD_MIX -> "hMix"
        LayerBlendMode.DIFFERENCE -> "diff"
        LayerBlendMode.EXCLUSION -> "smud"
        LayerBlendMode.SUBTRACT -> "fsub"
        LayerBlendMode.DIVIDE -> "fdiv"
        LayerBlendMode.HUE -> "hue "
        LayerBlendMode.SATURATION -> "sat "
        LayerBlendMode.COLOR -> "colr"
        LayerBlendMode.LUMINOSITY -> "lum "
        LayerBlendMode.DISSOLVE -> "diss"
        else -> "norm"
    }

    private fun writeShortLE(out: OutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
    }

    private fun psRgb(color: Int): String {
        val r = ((color shr 16) and 0xFF) / 255f
        val g = ((color shr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        return String.format(Locale.US, "%.3f %.3f %.3f", r, g, b)
    }

    private fun fmt(v: Float): String = String.format(Locale.US, "%.2f", if (v.isFinite()) v else 0f)
    private fun fmt3(v: Float): String = String.format(Locale.US, "%.3f", if (v.isFinite()) v else 0f)
}
