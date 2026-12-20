package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lumalab.app.model.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Unified Pure-Kotlin Multi-Layer Importers for:
 * - Adobe Photoshop (.psd) with lsct/lsdk folder groups
 * - Adobe Illustrator (.ai) with PDF /OCG layer separation + PostScript %AI5_BeginLayer fallback
 * - SVG (.svg) & EPS (.eps) via SvgEpsImporter
 * Zero C++/NDK compilation — runs 100% offline on Dispatchers.IO.
 */
object PsdAiImporter {

    @Volatile
    var lastImportDiagnostic: String? = null

    private fun recordError(summary: String, detail: Throwable? = null): ProjectState? {
        val trace = detail?.stackTraceToString()?.take(2500)
        lastImportDiagnostic = if (trace != null) "$summary\n\n$trace" else summary
        return null
    }

    suspend fun importFromUri(context: Context, uri: Uri, displayName: String?): ProjectState? =
        withContext(Dispatchers.IO) {
            lastImportDiagnostic = null
            val lower = (displayName ?: uri.lastPathSegment ?: "").lowercase()
            val safeExt = when {
                lower.endsWith(".psb") -> "psb"
                lower.endsWith(".psd") -> "psd"
                lower.endsWith(".ai") -> "ai"
                lower.endsWith(".pdf") -> "pdf"
                lower.endsWith(".svg") -> "svg"
                lower.endsWith(".eps") -> "eps"
                lower.endsWith(".plp") -> "plp"
                lower.endsWith(".pst") -> "pst"
                else -> "bin"
            }
            val tempFile = File(context.cacheDir, "import_${UUID.randomUUID()}.$safeExt")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempFile).use { out -> input.copyTo(out) }
                } ?: return@withContext recordError("Cannot open selected file stream ($displayName).")
                importFromFile(context, tempFile, displayName)
            } catch (t: Throwable) {
                recordError("Failed reading URI ($displayName): ${t.message}", t)
            } finally {
                tempFile.delete()
            }
        }

    suspend fun importFromFile(context: Context, file: File, displayName: String? = null): ProjectState? =
        withContext(Dispatchers.IO) {
            lastImportDiagnostic = null
            if (!file.exists() || !file.isFile || file.length() <= 0L) {
                return@withContext recordError("File does not exist or is empty: ${file.name}")
            }
            val rawName = (displayName ?: file.name)
            val name = rawName.substringBeforeLast('.').ifBlank { "Imported Project" }
            val lower = rawName.lowercase()

            val sniff = ByteArray(256)
            val nRead = runCatching {
                file.inputStream().use { it.read(sniff) }
            }.getOrElse {
                return@withContext recordError("Read permission error for ${file.name}: ${it.message}", it)
            }
            if (nRead <= 0) return@withContext recordError("Empty file header in ${file.name}")

            val headAscii = String(sniff, 0, minOf(nRead, 256), Charsets.ISO_8859_1)
            val trimmedHead = headAscii.trimStart()
            val isDosEps = nRead >= 4 &&
                sniff[0] == 0xC5.toByte() && sniff[1] == 0xD0.toByte() &&
                sniff[2] == 0xD3.toByte() && sniff[3] == 0xC6.toByte()

            return@withContext when {
                headAscii.startsWith("8BPS") -> parsePsd(context, file, name)
                trimmedHead.startsWith("<svg", true) ||
                    (trimmedHead.startsWith("<?xml", true) && headAscii.contains("<svg", true)) -> {
                    SvgEpsImporter.parseSvgFile(context, file, name)
                        ?: recordError("Invalid or malformed SVG XML structure in ${file.name}")
                }
                isDosEps || trimmedHead.startsWith("%!PS-Adobe") -> {
                    SvgEpsImporter.parseEpsOrPostScriptFile(context, file, name)
                        ?: recordError("Unsupported or truncated PostScript/EPS stream in ${file.name}")
                }
                headAscii.startsWith("%PDF") -> {
                    parseAiPdfWithLayers(context, file, name)
                        ?: recordError("Could not decode Illustrator/PDF artboards in ${file.name}")
                }
                (nRead >= 2 && sniff[0] == 'P'.code.toByte() && sniff[1] == 'K'.code.toByte()) ||
                    trimmedHead.startsWith("{") -> {
                    ProjectSerializer.parsePlpBytesToState(context, file.readBytes(), name, file.parentFile)
                        ?: recordError("Invalid or corrupted PLP archive/JSON in ${file.name}")
                }
                lower.endsWith(".svg") -> {
                    SvgEpsImporter.parseSvgFile(context, file, name)
                        ?: recordError("Invalid SVG header (expected <svg or <?xml) in ${file.name}")
                }
                lower.endsWith(".eps") || lower.endsWith(".ai") -> {
                    SvgEpsImporter.parseEpsOrPostScriptFile(context, file, name)
                        ?: recordError("Magic header check failed for ${file.name}: expected %PDF- or %!PS-Adobe, got '${headAscii.take(12)}'")
                }
                else -> recordError("Unrecognized file magic header for ${file.name} ('${headAscii.take(16).replace('\n', ' ')}')")
            }
        }

    // ===================== ADOBE ILLUSTRATOR (.AI PDF + /OCG MULTI-LAYER) =====================

    private data class PdfOcg(val objNum: Int, val name: String)

    suspend fun parseAiPdfWithLayers(context: Context, file: File, projectName: String): ProjectState? {
        return try {
            val rawBytes = file.readBytes()
            val iso = String(rawBytes, Charsets.ISO_8859_1)
            val ocgs = extractPdfOcgs(iso)

            // If document has 2+ Optional Content Groups (Illustrator Layers), render each layer independently!
            if (ocgs.size >= 2) {
                val multiState = tryRenderOcgLayers(context, rawBytes, iso, ocgs, projectName)
                if (multiState != null && multiState.layers.isNotEmpty()) return multiState
            }

            // Otherwise render artboard pages cleanly
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            pfd.use { fd ->
                PdfRenderer(fd).use { renderer ->
                    val count = renderer.pageCount.coerceIn(0, 40)
                    if (count == 0) return null
                    val pages = ArrayList<PageState>(count)
                    for (i in 0 until count) {
                        renderer.openPage(i).use { page ->
                            val rawW = page.width.coerceAtLeast(1)
                            val rawH = page.height.coerceAtLeast(1)
                            val targetMax = 2048f
                            val scale = (targetMax / maxOf(rawW, rawH)).coerceIn(1f, 4f)
                            val bmpW = (rawW * scale).roundToInt().coerceIn(64, 2048)
                            val bmpH = (rawH * scale).roundToInt().coerceIn(64, 2048)
                            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.TRANSPARENT)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val path = BitmapUtils.saveBitmapAsProjectAsset(context, bmp)
                            if (!bmp.isRecycled) bmp.recycle()
                            if (path != null) {
                                val bgLayer = ImageLayer(
                                    name = "Artboard ${i + 1}",
                                    x = bmpW / 2f,
                                    y = bmpH / 2f,
                                    width = bmpW.toFloat(),
                                    height = bmpH.toFloat(),
                                    imagePath = path
                                )
                                val pageLayers = mutableListOf<CanvasLayer>(bgLayer)
                                val extractedText = extractPdfEditableTextLayers(
                                    context = context,
                                    rawBytes = rawBytes,
                                    pdfIso = iso,
                                    pageW = rawW.toFloat(),
                                    pageH = rawH.toFloat(),
                                    scale = scale,
                                    canvasW = bmpW,
                                    canvasH = bmpH
                                )
                                pageLayers.addAll(extractedText)
                                pages.add(
                                    PageState(
                                        name = "Artboard ${i + 1}",
                                        canvasWidth = bmpW,
                                        canvasHeight = bmpH,
                                        background = CanvasBackground.Transparent,
                                        layers = pageLayers,
                                        selectedLayerId = extractedText.lastOrNull()?.id ?: bgLayer.id
                                    )
                                )
                            }
                        }
                    }
                    if (pages.isEmpty()) return null
                    val first = pages.first()
                    ProjectState(
                        projectName = projectName,
                        canvasWidth = first.canvasWidth,
                        canvasHeight = first.canvasHeight,
                        background = first.background,
                        layers = first.layers,
                        selectedLayerId = first.selectedLayerId,
                        pages = pages,
                        currentPageIndex = 0
                    )
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun extractPdfOcgs(pdfIso: String): List<PdfOcg> {
        val out = ArrayList<PdfOcg>()
        val seenIds = HashSet<Int>()
        // Match PDF objects like: 12 0 obj << /Type /OCG /Name (Layer 1) >>
        val ocgObjRegex = Regex("""(\d+)\s+\d+\s+obj\s*<<([^>]*?/Type\s*/OCG[^>]*?)>>""", setOf(RegexOption.DOT_MATCHES_ALL))
        ocgObjRegex.findAll(pdfIso).forEach { m ->
            val objId = m.groupValues[1].toIntOrNull() ?: return@forEach
            if (!seenIds.add(objId)) return@forEach
            val body = m.groupValues[2]
            val nameMatch = Regex("""/Name\s*\(([^)]*)\)""").find(body)
            val hexNameMatch = Regex("""/Name\s*<([0-9A-Fa-f]+)>""").find(body)
            val decoded = when {
                nameMatch != null -> nameMatch.groupValues[1]
                hexNameMatch != null -> decodePdfHexString(hexNameMatch.groupValues[1])
                else -> "Layer $objId"
            }.trim().ifBlank { "Layer $objId" }
            out.add(PdfOcg(objId, decoded))
        }
        return out
    }

    private fun decodePdfHexString(hex: String): String {
        val clean = hex.replace(Regex("\\s"), "")
        if (clean.length >= 4 && (clean.startsWith("FEFF", true) || clean.startsWith("FFFE", true))) {
            val sb = StringBuilder()
            var i = 4
            while (i + 3 < clean.length) {
                val code = clean.substring(i, i + 4).toIntOrNull(16) ?: break
                if (code > 0) sb.append(code.toChar())
                i += 4
            }
            return sb.toString()
        }
        val sb = StringBuilder()
        var i = 0
        while (i + 1 < clean.length) {
            val b = clean.substring(i, i + 2).toIntOrNull(16) ?: break
            if (b in 32..126) sb.append(b.toChar())
            i += 2
        }
        return sb.toString()
    }

    private suspend fun tryRenderOcgLayers(
        context: Context,
        rawBytes: ByteArray,
        iso: String,
        ocgs: List<PdfOcg>,
        projectName: String
    ): ProjectState? {
        val dMatch = Regex("""/D\s*<<(.*?)>>""", setOf(RegexOption.DOT_MATCHES_ALL)).find(iso) ?: return null
        val dFull = dMatch.value
        val tmpPdf = File(context.cacheDir, "ai_ocg_${UUID.randomUUID()}.pdf")
        return try {
            var canvasW = 1080
            var canvasH = 1080
            val resultLayers = ArrayList<CanvasLayer>()

            for (target in ocgs.take(32)) {
                val others = ocgs.filter { it.objNum != target.objNum }.joinToString(" ") { "${it.objNum} 0 R" }
                val patchedD = "/D<</BaseState/OFF/ON[${target.objNum} 0 R]/OFF[$others]>>"
                // Preserve exact length padding so PDF xref byte offsets remain 100% valid if shorter, else rewrite bytes
                val replacement = if (patchedD.length <= dFull.length) {
                    patchedD + " ".repeat(dFull.length - patchedD.length)
                } else {
                    null
                }
                if (replacement == null) return null

                val patchedBytes = rawBytes.copyOf()
                val startIdx = dMatch.range.first
                val repBytes = replacement.toByteArray(Charsets.ISO_8859_1)
                System.arraycopy(repBytes, 0, patchedBytes, startIdx, minOf(repBytes.size, dFull.length))
                tmpPdf.writeBytes(patchedBytes)

                val pfd = ParcelFileDescriptor.open(tmpPdf, ParcelFileDescriptor.MODE_READ_ONLY)
                pfd.use { fd ->
                    PdfRenderer(fd).use { renderer ->
                        if (renderer.pageCount <= 0) return@use
                        renderer.openPage(0).use { page ->
                            val rawW = page.width.coerceAtLeast(1)
                            val rawH = page.height.coerceAtLeast(1)
                            val scale = (2048f / maxOf(rawW, rawH)).coerceIn(1f, 4f)
                            canvasW = (rawW * scale).roundToInt().coerceIn(64, 2048)
                            canvasH = (rawH * scale).roundToInt().coerceIn(64, 2048)
                            val bmp = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.TRANSPARENT)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            val trimmed = trimTransparentBounds(bmp)
                            if (!bmp.isRecycled && trimmed?.first !== bmp) bmp.recycle()
                            if (trimmed != null) {
                                val (cropBmp, rect) = trimmed
                                val assetPath = BitmapUtils.saveBitmapAsProjectAsset(context, cropBmp)
                                if (!cropBmp.isRecycled) cropBmp.recycle()
                                if (assetPath != null) {
                                    resultLayers.add(
                                        ImageLayer(
                                            name = target.name,
                                            x = rect.left + rect.width() / 2f,
                                            y = rect.top + rect.height() / 2f,
                                            width = rect.width().toFloat().coerceAtLeast(8f),
                                            height = rect.height().toFloat().coerceAtLeast(8f),
                                            imagePath = assetPath
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (resultLayers.isEmpty()) return null
            ProjectState(
                projectName = projectName,
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                background = CanvasBackground.Transparent,
                layers = resultLayers,
                selectedLayerId = resultLayers.lastOrNull()?.id
            )
        } catch (_: Throwable) {
            null
        } finally {
            tmpPdf.delete()
        }
    }

    private fun trimTransparentBounds(bmp: Bitmap): Pair<Bitmap, android.graphics.Rect>? {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if (((px[row + x] ushr 24) and 0xFF) > 4) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return null
        val tw = (maxX - minX + 1).coerceAtLeast(1)
        val th = (maxY - minY + 1).coerceAtLeast(1)
        val cropped = Bitmap.createBitmap(bmp, minX, minY, tw, th)
        return cropped to android.graphics.Rect(minX, minY, minX + tw, minY + th)
    }

    // ===================== ADOBE PHOTOSHOP (.PSD WITH FOLDER GROUPS) =====================

    private data class PsdChannelInfo(val id: Int, val dataLength: Int)
    private data class PsdTextInfo(
        val text: String,
        val fontSize: Float,
        val color: Int,
        val fontName: String? = null,
        val alignment: TextAlignMode = TextAlignMode.LEFT,
        val lineSpacing: Float = 1.15f,
        val letterSpacing: Float = 0f,
        val rotationDeg: Float = 0f,
        val anchorX: Float? = null,
        val anchorY: Float? = null,
        val isBold: Boolean = false,
        val isItalic: Boolean = false,
        val isUnderline: Boolean = false
    )
    private data class PsdLayerRecord(
        val top: Int,
        val left: Int,
        val bottom: Int,
        val right: Int,
        val channels: List<PsdChannelInfo>,
        val blendMode: LayerBlendMode,
        val opacity: Float,
        val isClipped: Boolean,
        val visible: Boolean,
        val locked: Boolean,
        val name: String,
        val lsctType: Int?, // null=normal layer, 1=open group, 2=closed group, 3=group end divider
        val textInfo: PsdTextInfo? = null,
        val unknownBlocks: List<PreservedRawBlock> = emptyList()
    )

    private fun extractPdfEditableTextLayers(
        context: Context,
        rawBytes: ByteArray,
        pdfIso: String,
        pageW: Float,
        pageH: Float,
        scale: Float,
        canvasW: Int,
        canvasH: Int
    ): List<TextLayer> {
        val out = ArrayList<TextLayer>()
        runCatching {
            // Map PDF font resource names (/F1 -> Poppins-Bold)
            val fontMap = HashMap<String, String>()
            val fontObjRegex = Regex("""(\d+)\s+\d+\s+obj\s*<<([^>]*?/Type\s*/Font[^>]*?)>>""", RegexOption.DOT_MATCHES_ALL)
            val objIdToBaseFont = HashMap<Int, String>()
            fontObjRegex.findAll(pdfIso).forEach { m ->
                val oid = m.groupValues[1].toIntOrNull() ?: return@forEach
                val bf = Regex("""/BaseFont\s*/([A-Za-z0-9_+\-]+)""").find(m.groupValues[2])?.groupValues?.getOrNull(1)
                if (!bf.isNullOrBlank()) objIdToBaseFont[oid] = bf.substringAfter('+')
            }
            val fontRefRegex = Regex("""/(F\w+)\s+(\d+)\s+0\s+R""")
            fontRefRegex.findAll(pdfIso).forEach { m ->
                val fKey = m.groupValues[1]
                val oid = m.groupValues[2].toIntOrNull() ?: return@forEach
                objIdToBaseFont[oid]?.let { bf -> fontMap[fKey] = bf }
            }

            // Collect all decompressed or plain content streams containing BT ... ET
            val streams = ArrayList<String>()
            var pos = 0
            while (pos < pdfIso.length) {
                val sIdx = pdfIso.indexOf("stream", pos)
                if (sIdx < 0) break
                val dictStart = (sIdx - 400).coerceAtLeast(0)
                val dictSnippet = pdfIso.substring(dictStart, sIdx)
                var dataStart = sIdx + 6
                if (dataStart < rawBytes.size && rawBytes[dataStart] == '\r'.code.toByte()) dataStart++
                if (dataStart < rawBytes.size && rawBytes[dataStart] == '\n'.code.toByte()) dataStart++
                val eIdx = pdfIso.indexOf("endstream", dataStart)
                if (eIdx < 0) break
                var dataEnd = eIdx
                if (dataEnd > dataStart && rawBytes[dataEnd - 1] == '\n'.code.toByte()) dataEnd--
                if (dataEnd > dataStart && rawBytes[dataEnd - 1] == '\r'.code.toByte()) dataEnd--

                if (dataEnd > dataStart && dataEnd <= rawBytes.size) {
                    val slice = rawBytes.copyOfRange(dataStart, dataEnd)
                    val textStream = if (dictSnippet.contains("/FlateDecode")) {
                        runCatching {
                            val inf = Inflater()
                            inf.setInput(slice)
                            val baos = ByteArrayOutputStream()
                            val buf = ByteArray(4096)
                            while (!inf.finished()) {
                                val n = inf.inflate(buf)
                                if (n == 0) {
                                    if (inf.needsInput() || inf.needsDictionary()) break
                                } else {
                                    baos.write(buf, 0, n)
                                }
                            }
                            inf.end()
                            String(baos.toByteArray(), Charsets.ISO_8859_1)
                        }.getOrNull()
                    } else {
                        String(slice, Charsets.ISO_8859_1)
                    }
                    if (!textStream.isNullOrBlank() && textStream.contains("BT") && textStream.contains("ET")) {
                        streams.add(textStream)
                    }
                }
                pos = eIdx + 9
            }

            val btRegex = Regex("""BT\b(.*?)\bET""", RegexOption.DOT_MATCHES_ALL)
            val tfRegex = Regex("""/([A-Za-z0-9_]+)\s+([0-9.]+)\s+Tf""")
            val tmRegex = Regex("""([-0-9.]+)\s+([-0-9.]+)\s+([-0-9.]+)\s+([-0-9.]+)\s+([-0-9.]+)\s+([-0-9.]+)\s+Tm""")
            val tdRegex = Regex("""([-0-9.]+)\s+([-0-9.]+)\s+T[dD]""")
            val rgbRegex = Regex("""([0-9.]+)\s+([0-9.]+)\s+([0-9.]+)\s+rg\b""")
            val grayRegex = Regex("""([0-9.]+)\s+g\b""")
            val tjRegex = Regex("""\(([^)\\]*(?:\\.[^)\\]*)*)\)\s*Tj""")
            val tjArrRegex = Regex("""\[(.*?)\]\s*TJ""", RegexOption.DOT_MATCHES_ALL)

            for (stream in streams) {
                for (bt in btRegex.findAll(stream)) {
                    val block = bt.groupValues[1]
                    val tfMatch = tfRegex.find(block)
                    val pdfFontName = tfMatch?.groupValues?.getOrNull(1)
                    val baseFont = pdfFontName?.let { fontMap[it] } ?: pdfFontName
                    val rawFs = tfMatch?.groupValues?.getOrNull(2)?.toFloatOrNull() ?: 24f

                    var tmA = 1f; var tmB = 0f; var tmC = 0f; var tmD = 1f; var tmE = pageW * 0.5f; var tmF = pageH * 0.5f
                    val tmMatch = tmRegex.find(block)
                    if (tmMatch != null) {
                        tmA = tmMatch.groupValues[1].toFloatOrNull() ?: 1f
                        tmB = tmMatch.groupValues[2].toFloatOrNull() ?: 0f
                        tmC = tmMatch.groupValues[3].toFloatOrNull() ?: 0f
                        tmD = tmMatch.groupValues[4].toFloatOrNull() ?: 1f
                        tmE = tmMatch.groupValues[5].toFloatOrNull() ?: (pageW * 0.5f)
                        tmF = tmMatch.groupValues[6].toFloatOrNull() ?: (pageH * 0.5f)
                    } else {
                        val tdMatch = tdRegex.find(block)
                        if (tdMatch != null) {
                            tmE = tdMatch.groupValues[1].toFloatOrNull() ?: (pageW * 0.5f)
                            tmF = tdMatch.groupValues[2].toFloatOrNull() ?: (pageH * 0.5f)
                        }
                    }

                    val textCol = rgbRegex.find(block)?.let { cm ->
                        val r = ((cm.groupValues[1].toFloatOrNull() ?: 0f) * 255f).roundToInt().coerceIn(0, 255)
                        val g = ((cm.groupValues[2].toFloatOrNull() ?: 0f) * 255f).roundToInt().coerceIn(0, 255)
                        val b = ((cm.groupValues[3].toFloatOrNull() ?: 0f) * 255f).roundToInt().coerceIn(0, 255)
                        Color.rgb(r, g, b)
                    } ?: grayRegex.find(block)?.let { gm ->
                        val v = ((gm.groupValues[1].toFloatOrNull() ?: 0f) * 255f).roundToInt().coerceIn(0, 255)
                        Color.rgb(v, v, v)
                    } ?: Color.BLACK

                    val sb = StringBuilder()
                    for (m in tjRegex.findAll(block)) {
                        if (sb.isNotEmpty()) sb.append('\n')
                        sb.append(unescapePdfString(m.groupValues[1]))
                    }
                    if (sb.isEmpty()) {
                        for (m in tjArrRegex.findAll(block)) {
                            val inner = m.groupValues[1]
                            val segs = Regex("""\(([^)\\]*(?:\\.[^)\\]*)*)\)""").findAll(inner)
                            val line = segs.joinToString("") { unescapePdfString(it.groupValues[1]) }
                            if (line.isNotBlank()) {
                                if (sb.isNotEmpty()) sb.append('\n')
                                sb.append(line)
                            }
                        }
                    }
                    val txt = sb.toString().trim()
                    if (txt.isEmpty()) continue

                    val scaleY = hypot(tmC.toDouble(), tmD.toDouble()).toFloat().coerceAtLeast(0.1f)
                    val effFs = (rawFs * scaleY * scale).coerceIn(10f, 600f)
                    val rotDeg = -Math.toDegrees(atan2(tmB.toDouble(), tmA.toDouble())).toFloat()
                    val resolvedFont = FontManager.resolveFontKeyFuzzy(context, baseFont) ?: "system:sans"
                    val boxW = maxOf(64f, txt.lines().maxOf { it.length } * effFs * 0.62f).coerceAtMost(canvasW * 0.95f)
                    val boxH = maxOf(32f, txt.lines().size * effFs * 1.3f)
                    val cx = (tmE * scale + boxW * 0.5f).coerceIn(0f, canvasW.toFloat())
                    val cy = ((pageH - tmF) * scale - effFs * 0.3f).coerceIn(0f, canvasH.toFloat())

                    out.add(
                        TextLayer(
                            name = txt.lineSequence().firstOrNull()?.take(18) ?: "Text",
                            x = cx,
                            y = cy,
                            width = boxW,
                            height = boxH,
                            rotation = rotDeg,
                            text = txt,
                            fontKey = resolvedFont,
                            fontSize = effFs,
                            color = textCol,
                            alignment = TextAlignMode.LEFT
                        )
                    )
                }
            }
        }
        return out
    }

    private fun unescapePdfString(raw: String): String {
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                i++
                when (val nxt = raw[i]) {
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    else -> out.append(nxt)
                }
            } else {
                out.append(ch)
            }
            i++
        }
        return out.toString()
    }

    private fun extractPsdTyShText(blockBytes: ByteArray): PsdTextInfo? {
        return runCatching {
            // TySh starts with 2-byte version (1) + 48-byte affine transform (6 big-endian doubles: xx, xy, yx, yy, tx, ty)
            var scaleY = 1f
            var rotDeg = 0f
            var anchorX: Float? = null
            var anchorY: Float? = null
            if (blockBytes.size >= 50) {
                val tb = ByteBuffer.wrap(blockBytes, 2, 48).order(ByteOrder.BIG_ENDIAN)
                val xx = tb.double
                val xy = tb.double
                val yx = tb.double
                val yy = tb.double
                val tx = tb.double
                val ty = tb.double
                val sy = hypot(yx, yy).toFloat()
                if (sy.isFinite() && sy in 0.05f..100f) scaleY = sy
                val r = Math.toDegrees(atan2(xy, xx)).toFloat()
                if (r.isFinite()) rotDeg = r
                if (tx.isFinite() && ty.isFinite()) {
                    anchorX = tx.toFloat()
                    anchorY = ty.toFloat()
                }
            }

            val rawAscii = String(blockBytes, Charsets.ISO_8859_1)
            val marker = "/Text ("
            val idx = rawAscii.indexOf(marker)
            if (idx < 0) return null
            var p = idx + marker.length
            val textBytes = ByteArrayOutputStream()
            while (p < blockBytes.size) {
                val b = blockBytes[p].toInt() and 0xFF
                if (b == '\\'.code && p + 1 < blockBytes.size) {
                    p++
                    val esc = blockBytes[p].toInt() and 0xFF
                    when (esc) {
                        'r'.code, 'n'.code -> textBytes.write('\n'.code)
                        't'.code -> textBytes.write('\t'.code)
                        else -> textBytes.write(esc)
                    }
                    p++
                    continue
                }
                if (b == ')'.code) break
                textBytes.write(b)
                p++
            }
            val rawStr = textBytes.toByteArray()
            val decoded = if (rawStr.size >= 2 && rawStr[0] == 0xFE.toByte() && rawStr[1] == 0xFF.toByte()) {
                String(rawStr, 2, rawStr.size - 2, Charsets.UTF_16BE)
            } else {
                String(rawStr, Charsets.UTF_8)
            }.replace('\r', '\n').trimEnd('\u0000')
            if (decoded.isBlank()) return null

            val fsMatch = Regex("/FontSize\\s+([0-9]+(?:\\.[0-9]+)?)").find(rawAscii)
            val rawFontSize = fsMatch?.groupValues?.getOrNull(1)?.toFloatOrNull()?.coerceAtLeast(4f) ?: 64f
            val fontSize = (rawFontSize * scaleY).coerceIn(8f, 1200f)

            val colMatch = Regex("/FillColor\\s*<<[^>]*?/Values\\s*\\[\\s*([0-9.]+)\\s+([0-9.]+)\\s+([0-9.]+)\\s+([0-9.]+)\\s*]").find(rawAscii)
            val color = if (colMatch != null) {
                val a = ((colMatch.groupValues[1].toFloatOrNull() ?: 1f) * 255f).roundToInt().coerceIn(0, 255)
                val r = ((colMatch.groupValues[2].toFloatOrNull() ?: 1f) * 255f).roundToInt().coerceIn(0, 255)
                val g = ((colMatch.groupValues[3].toFloatOrNull() ?: 1f) * 255f).roundToInt().coerceIn(0, 255)
                val b = ((colMatch.groupValues[4].toFloatOrNull() ?: 1f) * 255f).roundToInt().coerceIn(0, 255)
                (a shl 24) or (r shl 16) or (g shl 8) or b
            } else 0xFFFFFFFF.toInt()

            // Extract Font Family from /FontSet ... /Name (...)
            val fontSetIdx = rawAscii.indexOf("/FontSet")
            val fontName = if (fontSetIdx >= 0) {
                val sub = rawAscii.substring(fontSetIdx, (fontSetIdx + 600).coerceAtMost(rawAscii.length))
                Regex("""/Name\s*\(([^)]+)\)""").find(sub)?.groupValues?.getOrNull(1)?.let { rawFn ->
                    if (rawFn.startsWith("\u00FE\u00FF")) {
                        String(rawFn.substring(2).toByteArray(Charsets.ISO_8859_1), Charsets.UTF_16BE).trimEnd('\u0000')
                    } else rawFn.trim()
                }
            } else null

            // Alignment (/Justification 0=LEFT, 1=RIGHT, 2=CENTER, 3..6=JUSTIFY)
            val justCode = Regex("""/Justification\s+(\d+)""").find(rawAscii)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val alignment = when (justCode) {
                1 -> TextAlignMode.RIGHT
                2 -> TextAlignMode.CENTER
                3, 4, 5, 6 -> TextAlignMode.JUSTIFY
                else -> TextAlignMode.LEFT
            }

            // Line Spacing (/Leading when /AutoLeading false)
            val autoLead = Regex("""/AutoLeading\s+(true|false)""").find(rawAscii)?.groupValues?.getOrNull(1) != "false"
            val rawLeading = Regex("""/Leading\s+([0-9]+(?:\.[0-9]+)?)""").find(rawAscii)?.groupValues?.getOrNull(1)?.toFloatOrNull()
            val lineSpacing = if (!autoLead && rawLeading != null && rawLeading > 1f) {
                (rawLeading / rawFontSize).coerceIn(0.6f, 3.0f)
            } else 1.15f

            // Tracking (/Tracking in 1/1000 em)
            val tracking = Regex("""/Tracking\s+(-?[0-9]+(?:\.[0-9]+)?)""").find(rawAscii)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 0f
            val letterSpacing = (tracking / 1000f).coerceIn(-0.3f, 1.5f)

            val isBold = Regex("""/FauxBold\s+true""").containsMatchIn(rawAscii) || (fontName?.contains("Bold", true) == true)
            val isItalic = Regex("""/FauxItalic\s+true""").containsMatchIn(rawAscii) || (fontName?.contains("Italic", true) == true)
            val isUnderline = Regex("""/Underline\s+true""").containsMatchIn(rawAscii)

            PsdTextInfo(
                text = decoded,
                fontSize = fontSize,
                color = color,
                fontName = fontName,
                alignment = alignment,
                lineSpacing = lineSpacing,
                letterSpacing = letterSpacing,
                rotationDeg = rotDeg,
                anchorX = anchorX,
                anchorY = anchorY,
                isBold = isBold,
                isItalic = isItalic,
                isUnderline = isUnderline
            )
        }.getOrNull()
    }

    private suspend fun parsePsd(context: Context, file: File, projectName: String): ProjectState? {
        return try {
            val fileLen = file.length()
            if (fileLen < 26L) return recordError("Corrupted PSD/PSB: header shorter than 26 bytes")
            if (fileLen > 220_000_000L) {
                return recordError("File too large for in-memory buffer (${fileLen / (1024 * 1024)} MB). Convert or downscale below 200 MB.")
            }
            val bytes = file.readBytes()
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)

            val sig = ByteArray(4).also { buf.get(it) }
            if (String(sig, Charsets.US_ASCII) != "8BPS") {
                return recordError("Invalid PSD/PSB magic signature (expected 8BPS)")
            }
            val version = buf.short.toInt() and 0xFFFF
            if (version != 1 && version != 2) {
                return recordError("Unsupported Photoshop version $version (expected 1 for PSD or 2 for PSB)")
            }
            buf.position(buf.position() + 6) // reserved
            val docChannels = buf.short.toInt() and 0xFFFF
            val docHeight = buf.int.coerceIn(1, 300000)
            val docWidth = buf.int.coerceIn(1, 300000)
            val depth = buf.short.toInt() and 0xFFFF
            val colorMode = buf.short.toInt() and 0xFFFF
            if (depth != 8 && depth != 16) {
                return recordError("Unsupported bit depth $depth-bit (expected 8 or 16 bit)")
            }

            // Color Mode Data
            val colorDataLen = buf.int.coerceAtLeast(0)
            val palette = if (colorMode == 2 && colorDataLen >= 768) {
                val pal = ByteArray(colorDataLen)
                buf.get(pal)
                pal
            } else {
                buf.position((buf.position() + colorDataLen).coerceAtMost(buf.limit()))
                null
            }

            // Image Resources (skip cleanly while capturing unknown resources for passthrough)
            val projectId = UUID.randomUUID().toString()
            val imgResLen = buf.int.coerceAtLeast(0)
            val imgResEnd = (buf.position() + imgResLen).coerceAtMost(buf.limit())
            val preservedRes = ArrayList<Pair<Int, ByteArray>>()
            while (buf.position() + 10 <= imgResEnd) {
                val rSig = ByteArray(4).also { buf.get(it) }
                if (String(rSig, Charsets.US_ASCII) != "8BIM") break
                val rId = buf.short.toInt() and 0xFFFF
                val rNameLen = buf.get().toInt() and 0xFF
                val rNameSkip = (if ((rNameLen + 1) % 2 != 0) rNameLen + 1 else rNameLen)
                buf.position((buf.position() + rNameSkip).coerceAtMost(imgResEnd))
                if (buf.position() + 4 > imgResEnd) break
                val rSize = buf.int.coerceAtLeast(0)
                val rEnd = (buf.position() + rSize).coerceAtMost(imgResEnd)
                if (rId != 0x03ED && rSize in 1..65536 && buf.position() + rSize <= imgResEnd) {
                    val pay = ByteArray(rSize)
                    buf.get(pay)
                    preservedRes.add(rId to pay)
                }
                buf.position(rEnd)
                if (rSize % 2 != 0 && buf.position() < imgResEnd) buf.get()
            }
            buf.position(imgResEnd)
            ThirdPartyBlockStore.saveProjectResources(projectId, preservedRes)

            // Layer & Mask Information Section (safe 64-bit math for PSB)
            val layerMaskLenLong = if (version == 2) buf.long else (buf.int.toLong() and 0xFFFFFFFFL)
            val layerMaskEnd = (buf.position().toLong() + layerMaskLenLong.coerceAtLeast(0L))
                .coerceAtMost(buf.limit().toLong()).toInt()
            val extractedLayers = ArrayList<CanvasLayer>()

            if (layerMaskLenLong > 8L && buf.position() + 8 <= layerMaskEnd) {
                val layerInfoLenLong = if (version == 2) buf.long else (buf.int.toLong() and 0xFFFFFFFFL)
                val layerInfoEnd = (buf.position().toLong() + layerInfoLenLong.coerceAtLeast(0L))
                    .coerceAtMost(layerMaskEnd.toLong()).toInt()
                if (layerInfoLenLong > 2L && buf.position() + 2 <= layerInfoEnd) {
                    val rawCount = buf.short.toInt()
                    val layerCount = abs(rawCount)
                    val records = ArrayList<PsdLayerRecord>(layerCount)

                    for (i in 0 until layerCount) {
                        if (buf.position() + 18 > layerInfoEnd) break
                        val rawTop = buf.int
                        val rawLeft = buf.int
                        val rawBottom = buf.int
                        val rawRight = buf.int
                        val top = minOf(rawTop, rawBottom)
                        val bottom = maxOf(rawTop, rawBottom)
                        val left = minOf(rawLeft, rawRight)
                        val right = maxOf(rawLeft, rawRight)
                        val numCh = buf.short.toInt() and 0xFFFF
                        val chList = ArrayList<PsdChannelInfo>(numCh)
                        for (c in 0 until numCh) {
                            val chId = buf.short.toInt()
                            val chLenLong = if (version == 2) buf.long else (buf.int.toLong() and 0xFFFFFFFFL)
                            chList.add(PsdChannelInfo(chId, chLenLong.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()))
                        }
                        val blendSig = ByteArray(4).also { buf.get(it) }
                        val blendKey = ByteArray(4).also { buf.get(it) }
                        val blendStr = if (String(blendSig, Charsets.US_ASCII) == "8BIM") String(blendKey, Charsets.US_ASCII) else "norm"
                        val opacityByte = buf.get().toInt() and 0xFF
                        val clippingByte = buf.get().toInt() and 0xFF
                        val flags = buf.get().toInt() and 0xFF
                        buf.get() // filler
                        val extraLen = buf.int.coerceAtLeast(0)
                        val extraEnd = (buf.position() + extraLen).coerceAtMost(layerInfoEnd)

                        var layerName = "Layer ${i + 1}"
                        var lsctType: Int? = null
                        var tyShInfo: PsdTextInfo? = null
                        val unknownBlocks = ArrayList<PreservedRawBlock>()
                        if (buf.position() + 4 <= extraEnd) {
                            val lMaskLen = buf.int.coerceAtLeast(0)
                            buf.position((buf.position() + lMaskLen).coerceAtMost(extraEnd))
                        }
                        if (buf.position() + 4 <= extraEnd) {
                            val bRangeLen = buf.int.coerceAtLeast(0)
                            buf.position((buf.position() + bRangeLen).coerceAtMost(extraEnd))
                        }
                        if (buf.position() < extraEnd) {
                            val pLen = buf.get().toInt() and 0xFF
                            val pBytes = ByteArray(pLen.coerceAtMost(extraEnd - buf.position()))
                            buf.get(pBytes)
                            val parsedName = String(pBytes, Charsets.UTF_8).trim()
                            if (parsedName.isNotEmpty()) layerName = parsedName
                            val pad = (4 - ((pLen + 1) % 4)) % 4
                            buf.position((buf.position() + pad).coerceAtMost(extraEnd))

                            while (buf.position() + 12 <= extraEnd) {
                                val tSig = ByteArray(4).also { buf.get(it) }
                                val tKey = ByteArray(4).also { buf.get(it) }
                                val tLen = buf.int.coerceAtLeast(0)
                                val tEnd = (buf.position() + tLen).coerceAtMost(extraEnd)
                                val keyStr = String(tKey, Charsets.US_ASCII)
                                val sigStr = String(tSig, Charsets.US_ASCII)
                                if (sigStr == "8BIM" && keyStr == "luni" && tLen >= 4) {
                                    val uCount = buf.int.coerceIn(0, (tLen - 4) / 2)
                                    val chars = CharArray(uCount) { buf.short.toInt().toChar() }
                                    val uName = String(chars).trim('\u0000', ' ')
                                    if (uName.isNotEmpty()) layerName = uName
                                } else if ((sigStr == "8BIM" || sigStr == "8B64") && (keyStr == "lsct" || keyStr == "lsdk") && tLen >= 4) {
                                    lsctType = buf.int
                                } else if (sigStr == "8BIM" && keyStr == "TySh" && tLen in 16..2_000_000) {
                                    val tyBytes = ByteArray(tLen)
                                    buf.get(tyBytes)
                                    tyShInfo = extractPsdTyShText(tyBytes)
                                } else if ((sigStr == "8BIM" || sigStr == "8B64") && keyStr !in setOf("iOpa") && tLen in 1..2_000_000 && buf.position() + tLen <= extraEnd) {
                                    val pay = ByteArray(tLen)
                                    buf.get(pay)
                                    unknownBlocks.add(PreservedRawBlock(sigStr, keyStr, pay))
                                }
                                buf.position(tEnd)
                                if (tLen % 2 != 0 && buf.position() < extraEnd) buf.get()
                            }
                        }
                        buf.position(extraEnd)

                        records.add(
                            PsdLayerRecord(
                                top = top,
                                left = left,
                                bottom = bottom,
                                right = right,
                                channels = chList,
                                blendMode = mapPsdBlendMode(blendStr),
                                opacity = (opacityByte / 255f).coerceIn(0f, 1f),
                                isClipped = clippingByte != 0,
                                visible = (flags and 0x02) == 0,
                                locked = (flags and 0x04) != 0 || (flags and 0x08) != 0,
                                name = layerName,
                                lsctType = lsctType,
                                textInfo = tyShInfo,
                                unknownBlocks = unknownBlocks
                            )
                        )
                    }

                    val scaleFit = minOf(1f, 2048f / maxOf(docWidth, docHeight).toFloat())
                    val docCanvasW = (docWidth * scaleFit).roundToInt().coerceIn(64, 2048)
                    val docCanvasH = (docHeight * scaleFit).roundToInt().coerceIn(64, 2048)

                    // Stack for PSD group markers (bottom-to-top: lsct=3 opens scope, lsct=1/2 closes & names GroupLayer)
                    val openGroups = ArrayList<GroupLayer>()

                    for (rec in records) {
                        val lw = (rec.right - rec.left).coerceAtLeast(0)
                        val lh = (rec.bottom - rec.top).coerceAtLeast(0)
                        val chBytesMap = HashMap<Int, ByteArray>()
                        for (ch in rec.channels) {
                            val chStart = buf.position()
                            val chEnd = (chStart + ch.dataLength).coerceAtMost(layerInfoEnd)
                            if (rec.lsctType == null && lw > 0 && lh > 0 && ch.dataLength >= 2 && chStart + 2 <= chEnd) {
                                val comp = buf.short.toInt() and 0xFFFF
                                val decoded = decodePsdChannel(buf, chEnd, lw, lh, depth, comp, version)
                                if (decoded != null) chBytesMap[ch.id] = decoded
                            }
                            buf.position(chEnd)
                        }

                        when (rec.lsctType) {
                            3 -> {
                                // Start of group in bottom-to-top PSD order
                                val grp = GroupLayer(
                                    id = UUID.randomUUID().toString(),
                                    name = "Group ${openGroups.size + 1}",
                                    x = docCanvasW / 2f,
                                    y = docCanvasH / 2f,
                                    width = docCanvasW.toFloat(),
                                    height = docCanvasH.toFloat(),
                                    parentGroupId = openGroups.lastOrNull()?.id,
                                    isExpanded = true
                                )
                                openGroups.add(grp)
                            }
                            1, 2 -> {
                                // Group folder header record (contains real folder name, visibility, opacity, expand state)
                                val grp = openGroups.removeLastOrNull()
                                if (grp != null) {
                                    extractedLayers.add(
                                        grp.copy(
                                            name = rec.name.ifBlank { grp.name },
                                            isVisible = rec.visible,
                                            opacity = rec.opacity,
                                            blendMode = rec.blendMode,
                                            isExpanded = (rec.lsctType == 1)
                                        )
                                    )
                                }
                            }
                            else -> {
                                val tInfo = rec.textInfo
                                if (tInfo != null) {
                                    val maxLineChars = tInfo.text.lines().maxOfOrNull { it.length } ?: tInfo.text.length
                                    val boxW = (lw * scaleFit).coerceAtLeast(maxOf(80f, maxLineChars * tInfo.fontSize * scaleFit * 0.58f))
                                    val boxH = (lh * scaleFit).coerceAtLeast(tInfo.fontSize * scaleFit * 1.3f)
                                    val cx = when {
                                        lw > 0 -> (rec.left + lw / 2f) * scaleFit
                                        tInfo.anchorX != null -> tInfo.anchorX * scaleFit
                                        else -> docCanvasW / 2f
                                    }
                                    val cy = when {
                                        lh > 0 -> (rec.top + lh / 2f) * scaleFit
                                        tInfo.anchorY != null -> tInfo.anchorY * scaleFit
                                        else -> docCanvasH / 2f
                                    }
                                    val resolvedFont = FontManager.resolveFontKeyFuzzy(context, tInfo.fontName) ?: "system:sans-bold"
                                    val tl = TextLayer(
                                        name = rec.name,
                                        x = cx,
                                        y = cy,
                                        width = boxW,
                                        height = boxH,
                                        rotation = tInfo.rotationDeg,
                                        opacity = rec.opacity,
                                        isVisible = rec.visible,
                                        isLocked = rec.locked,
                                        isClippedToBelow = rec.isClipped,
                                        blendMode = rec.blendMode,
                                        parentGroupId = openGroups.lastOrNull()?.id,
                                        text = tInfo.text,
                                        fontKey = resolvedFont,
                                        fontSize = (tInfo.fontSize * scaleFit).coerceIn(10f, 1200f),
                                        color = tInfo.color,
                                        isBold = tInfo.isBold,
                                        isItalic = tInfo.isItalic,
                                        isUnderline = tInfo.isUnderline,
                                        alignment = tInfo.alignment,
                                        lineSpacing = tInfo.lineSpacing,
                                        letterSpacing = tInfo.letterSpacing
                                    )
                                    ThirdPartyBlockStore.saveLayerBlocks(tl.id, rec.unknownBlocks)
                                    extractedLayers.add(tl)
                                } else if (lw > 0 && lh > 0 && chBytesMap.isNotEmpty()) {
                                    val bmp = assemblePsdLayerBitmap(lw, lh, colorMode, palette, chBytesMap)
                                    if (bmp != null) {
                                        val scaledBmp = if (maxOf(lw, lh) > 2048) {
                                            val r = 2048f / maxOf(lw, lh)
                                            Bitmap.createScaledBitmap(bmp, (lw * r).roundToInt().coerceAtLeast(1), (lh * r).roundToInt().coerceAtLeast(1), true).also {
                                                if (it !== bmp) bmp.recycle()
                                            }
                                        } else bmp
                                        val path = BitmapUtils.saveBitmapAsProjectAsset(context, scaledBmp)
                                        if (!scaledBmp.isRecycled) scaledBmp.recycle()
                                        if (path != null) {
                                            val il = ImageLayer(
                                                name = rec.name,
                                                x = (rec.left + lw / 2f) * scaleFit,
                                                y = (rec.top + lh / 2f) * scaleFit,
                                                width = (lw * scaleFit).coerceAtLeast(8f),
                                                height = (lh * scaleFit).coerceAtLeast(8f),
                                                opacity = rec.opacity,
                                                isVisible = rec.visible,
                                                isLocked = rec.locked,
                                                isClippedToBelow = rec.isClipped,
                                                blendMode = rec.blendMode,
                                                parentGroupId = openGroups.lastOrNull()?.id,
                                                imagePath = path
                                            )
                                            ThirdPartyBlockStore.saveLayerBlocks(il.id, rec.unknownBlocks)
                                            extractedLayers.add(il)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Flush any unmatched group placeholders
                    while (openGroups.isNotEmpty()) {
                        extractedLayers.add(openGroups.removeAt(openGroups.lastIndex))
                    }
                }
            }

            buf.position(layerMaskEnd)
            val canvasW = (docWidth * minOf(1f, 2048f / maxOf(docWidth, docHeight))).roundToInt().coerceIn(64, 2048)
            val canvasH = (docHeight * minOf(1f, 2048f / maxOf(docWidth, docHeight))).roundToInt().coerceIn(64, 2048)

            // Composite fallback if PSD has 0 layers (flattened PSD)
            if (extractedLayers.isEmpty() && buf.remaining() >= 2) {
                val compBmp = decodeFlattenedPsdComposite(buf, docWidth, docHeight, docChannels, depth, colorMode, palette, version)
                if (compBmp != null) {
                    val path = BitmapUtils.saveBitmapAsProjectAsset(context, compBmp)
                    if (!compBmp.isRecycled) compBmp.recycle()
                    if (path != null) {
                        extractedLayers.add(
                            ImageLayer(
                                name = "Composite",
                                x = canvasW / 2f,
                                y = canvasH / 2f,
                                width = canvasW.toFloat(),
                                height = canvasH.toFloat(),
                                imagePath = path
                            )
                        )
                    }
                }
            }

            if (extractedLayers.isEmpty()) return recordError("No readable layers or composite image found in $projectName")
            ProjectState(
                projectId = projectId,
                projectName = projectName,
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                background = CanvasBackground.Transparent,
                layers = extractedLayers,
                selectedLayerId = extractedLayers.lastOrNull { it !is GroupLayer }?.id ?: extractedLayers.lastOrNull()?.id
            )
        } catch (t: Throwable) {
            recordError("Failed parsing PSD/PSB '$projectName': ${t.message}", t)
        }
    }

    private fun decodePsdChannel(
        buf: ByteBuffer,
        chEnd: Int,
        w: Int,
        h: Int,
        depth: Int,
        compression: Int,
        version: Int
    ): ByteArray? {
        val bytesPerSample = if (depth == 16) 2 else 1
        val planeSize = w * h
        return when (compression) {
            0 -> {
                val needed = planeSize * bytesPerSample
                if (buf.remaining() < needed) return null
                if (depth == 8) {
                    ByteArray(planeSize).also { buf.get(it) }
                } else {
                    ByteArray(planeSize) { (buf.short.toInt() ushr 8).toByte() }
                }
            }
            1 -> {
                val rowSizes = IntArray(h) {
                    if (version == 2) buf.int.coerceAtLeast(0) else (buf.short.toInt() and 0xFFFF)
                }
                val rowBytes = w * bytesPerSample
                val rawOut = ByteArray(planeSize * bytesPerSample)
                var outPos = 0
                for (r in 0 until h) {
                    val rLen = rowSizes[r]
                    val rowEnd = (buf.position() + rLen).coerceAtMost(chEnd)
                    val unpacked = unpackBits(buf, rowEnd, rowBytes)
                    val copyLen = minOf(rowBytes, rawOut.size - outPos)
                    System.arraycopy(unpacked, 0, rawOut, outPos, copyLen)
                    outPos += rowBytes
                    buf.position(rowEnd)
                }
                if (depth == 8) rawOut else ByteArray(planeSize) { i -> rawOut[i * 2] }
            }
            else -> null
        }
    }

    private fun decodeFlattenedPsdComposite(
        buf: ByteBuffer,
        w: Int,
        h: Int,
        channels: Int,
        depth: Int,
        colorMode: Int,
        palette: ByteArray?,
        version: Int
    ): Bitmap? {
        if (buf.remaining() < 2) return null
        val comp = buf.short.toInt() and 0xFFFF
        val bytesPerSample = if (depth == 16) 2 else 1
        val planeSize = w * h
        val chMap = HashMap<Int, ByteArray>()

        if (comp == 0) {
            for (c in 0 until minOf(channels, 4)) {
                if (buf.remaining() < planeSize * bytesPerSample) break
                val arr = if (depth == 8) ByteArray(planeSize).also { buf.get(it) }
                else ByteArray(planeSize) { (buf.short.toInt() ushr 8).toByte() }
                val id = if (c == 3) -1 else c
                chMap[id] = arr
            }
        } else if (comp == 1) {
            val totalRows = h * channels
            if (buf.remaining() < totalRows * (if (version == 2) 4 else 2)) return null
            val rowSizes = IntArray(totalRows) {
                if (version == 2) buf.int.coerceAtLeast(0) else (buf.short.toInt() and 0xFFFF)
            }
            val rowBytes = w * bytesPerSample
            for (c in 0 until channels) {
                val rawOut = ByteArray(planeSize * bytesPerSample)
                var outPos = 0
                for (r in 0 until h) {
                    val rLen = rowSizes[c * h + r]
                    val rEnd = (buf.position() + rLen).coerceAtMost(buf.limit())
                    val unpacked = unpackBits(buf, rEnd, rowBytes)
                    System.arraycopy(unpacked, 0, rawOut, outPos, minOf(rowBytes, rawOut.size - outPos))
                    outPos += rowBytes
                    buf.position(rEnd)
                }
                if (c < 4) {
                    val id = if (c == 3) -1 else c
                    chMap[id] = if (depth == 8) rawOut else ByteArray(planeSize) { i -> rawOut[i * 2] }
                }
            }
        }
        return assemblePsdLayerBitmap(w, h, colorMode, palette, chMap)
    }

    private fun unpackBits(buf: ByteBuffer, limitEnd: Int, expectedLen: Int): ByteArray {
        val out = ByteArrayOutputStream(expectedLen)
        while (buf.position() < limitEnd && out.size() < expectedLen) {
            val n = buf.get().toInt()
            if (n >= 0) {
                val count = (n + 1).coerceAtMost(limitEnd - buf.position())
                for (i in 0 until count) {
                    if (out.size() < expectedLen) out.write(buf.get().toInt() and 0xFF) else buf.get()
                }
            } else if (n != -128) {
                if (buf.position() >= limitEnd) break
                val v = buf.get().toInt() and 0xFF
                val count = -n + 1
                for (i in 0 until count) {
                    if (out.size() < expectedLen) out.write(v)
                }
            }
        }
        val res = out.toByteArray()
        return if (res.size == expectedLen) res else res.copyOf(expectedLen)
    }

    private fun assemblePsdLayerBitmap(
        w: Int,
        h: Int,
        colorMode: Int,
        palette: ByteArray?,
        channels: Map<Int, ByteArray>
    ): Bitmap? {
        val count = w * h
        val aCh = channels[-1]
        val pixels = IntArray(count)
        when (colorMode) {
            1 -> {
                val g = channels[0] ?: return null
                for (i in 0 until count) {
                    val v = g[i].toInt() and 0xFF
                    val a = aCh?.get(i)?.toInt()?.and(0xFF) ?: 255
                    pixels[i] = (a shl 24) or (v shl 16) or (v shl 8) or v
                }
            }
            2 -> {
                val idx = channels[0] ?: return null
                val pal = palette ?: return null
                for (i in 0 until count) {
                    val p = idx[i].toInt() and 0xFF
                    val r = pal[p].toInt() and 0xFF
                    val g = pal[256 + p].toInt() and 0xFF
                    val b = pal[512 + p].toInt() and 0xFF
                    val a = aCh?.get(i)?.toInt()?.and(0xFF) ?: 255
                    pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            4 -> {
                val cCh = channels[0] ?: return null
                val mCh = channels[1] ?: cCh
                val yCh = channels[2] ?: cCh
                val kCh = channels[3] ?: ByteArray(count) { 0 }
                for (i in 0 until count) {
                    val c = (cCh[i].toInt() and 0xFF) / 255f
                    val m = (mCh[i].toInt() and 0xFF) / 255f
                    val y = (yCh[i].toInt() and 0xFF) / 255f
                    val k = (kCh[i].toInt() and 0xFF) / 255f
                    val r = (255f * (1f - c) * (1f - k)).roundToInt().coerceIn(0, 255)
                    val g = (255f * (1f - m) * (1f - k)).roundToInt().coerceIn(0, 255)
                    val b = (255f * (1f - y) * (1f - k)).roundToInt().coerceIn(0, 255)
                    val a = aCh?.get(i)?.toInt()?.and(0xFF) ?: 255
                    pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            else -> {
                val rCh = channels[0] ?: return null
                val gCh = channels[1] ?: rCh
                val bCh = channels[2] ?: rCh
                for (i in 0 until count) {
                    val r = rCh[i].toInt() and 0xFF
                    val g = gCh[i].toInt() and 0xFF
                    val b = bCh[i].toInt() and 0xFF
                    val a = aCh?.get(i)?.toInt()?.and(0xFF) ?: 255
                    pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun mapPsdBlendMode(key: String): LayerBlendMode = when (key) {
        "dark" -> LayerBlendMode.DARKEN
        "mul " -> LayerBlendMode.MULTIPLY
        "idiv" -> LayerBlendMode.COLOR_BURN
        "lbrn" -> LayerBlendMode.LINEAR_BURN
        "dkCl" -> LayerBlendMode.DARKER_COLOR
        "lite" -> LayerBlendMode.LIGHTEN
        "scrn" -> LayerBlendMode.SCREEN
        "div " -> LayerBlendMode.COLOR_DODGE
        "lddg" -> LayerBlendMode.LINEAR_DODGE
        "lgCl" -> LayerBlendMode.LIGHTER_COLOR
        "over" -> LayerBlendMode.OVERLAY
        "sLit" -> LayerBlendMode.SOFT_LIGHT
        "hLit" -> LayerBlendMode.HARD_LIGHT
        "vLit" -> LayerBlendMode.VIVID_LIGHT
        "lLit" -> LayerBlendMode.LINEAR_LIGHT
        "pLit" -> LayerBlendMode.PIN_LIGHT
        "hMix" -> LayerBlendMode.HARD_MIX
        "diff" -> LayerBlendMode.DIFFERENCE
        "smud" -> LayerBlendMode.EXCLUSION
        "fsub" -> LayerBlendMode.SUBTRACT
        "fdiv" -> LayerBlendMode.DIVIDE
        "hue " -> LayerBlendMode.HUE
        "sat " -> LayerBlendMode.SATURATION
        "colr" -> LayerBlendMode.COLOR
        "lum " -> LayerBlendMode.LUMINOSITY
        "diss" -> LayerBlendMode.DISSOLVE
        else -> LayerBlendMode.NORMAL
    }
}
