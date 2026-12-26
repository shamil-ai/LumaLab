package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lumalab.app.importer.SpecPsdPsbReader
import org.lumalab.app.model.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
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
 * - Adobe Photoshop (.psd / .psb) streamed via RandomAccessFile (handles 350 MB+ files safely by seeking past lnk2/XMP)
 *   with accurate CMYK ink inversion, user layer masks (channel -2), lsct/lsdk folder groups & TySh font/text parsing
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
            val canScanBytes = file.length() <= 64_000_000L
            val rawBytes: ByteArray? = if (canScanBytes) file.readBytes() else null
            val iso: String? = rawBytes?.let { String(it, Charsets.ISO_8859_1) }

            if (rawBytes != null && iso != null) {
                val ocgs = extractPdfOcgs(iso)
                if (ocgs.size >= 2) {
                    val multiState = tryRenderOcgLayers(context, rawBytes, iso, ocgs, projectName)
                    if (multiState != null && multiState.layers.isNotEmpty()) return multiState
                }
            }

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
                            val targetMax = DeviceTierManager.maxWorkingProxyEdgePx.coerceIn(768, 2048).toFloat()
                            val scale = (targetMax / maxOf(rawW, rawH)).coerceIn(1f, 4f)
                            val bmpW = (rawW * scale).roundToInt().coerceIn(64, targetMax.roundToInt())
                            val bmpH = (rawH * scale).roundToInt().coerceIn(64, targetMax.roundToInt())
                            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.TRANSPARENT)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            val pageLayers = ArrayList<CanvasLayer>()
                            val splitObjects = splitTransparentBitmapIntoLayers(context, bmp, "Object")
                            if (splitObjects.size >= 2) {
                                pageLayers.addAll(splitObjects)
                                if (!bmp.isRecycled) bmp.recycle()
                            } else {
                                val path = BitmapUtils.saveBitmapAsProjectAsset(context, bmp)
                                if (!bmp.isRecycled) bmp.recycle()
                                if (path != null) {
                                    pageLayers.add(
                                        ImageLayer(
                                            name = "Artboard ${i + 1}",
                                            x = bmpW / 2f,
                                            y = bmpH / 2f,
                                            width = bmpW.toFloat(),
                                            height = bmpH.toFloat(),
                                            imagePath = path
                                        )
                                    )
                                }
                            }

                            if (pageLayers.isNotEmpty()) {
                                val extractedText = if (rawBytes != null && iso != null && count == 1) {
                                    extractPdfEditableTextLayers(
                                        context = context,
                                        rawBytes = rawBytes,
                                        pdfIso = iso,
                                        pageW = rawW.toFloat(),
                                        pageH = rawH.toFloat(),
                                        scale = scale,
                                        canvasW = bmpW,
                                        canvasH = bmpH
                                    )
                                } else emptyList()
                                pageLayers.addAll(extractedText)
                                pages.add(
                                    PageState(
                                        name = "Artboard ${i + 1}",
                                        canvasWidth = bmpW,
                                        canvasHeight = bmpH,
                                        background = CanvasBackground.Transparent,
                                        layers = pageLayers,
                                        selectedLayerId = pageLayers.lastOrNull()?.id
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
        val objRegex = Regex("""(\d+)\s+\d+\s+obj\s*<<(.{1,1200}?)>>\s*endobj""", setOf(RegexOption.DOT_MATCHES_ALL))
        objRegex.findAll(pdfIso).forEach { m ->
            val body = m.groupValues[2]
            if (!body.contains("/Type") || !Regex("""/Type\s*/OCG\b""").containsMatchIn(body)) return@forEach
            val objId = m.groupValues[1].toIntOrNull() ?: return@forEach
            if (!seenIds.add(objId)) return@forEach
            val nameMatch = Regex("""/Name\s*\(([^)\\]*(?:\\.[^)\\]*)*)\)""").find(body)
            val hexNameMatch = Regex("""/Name\s*<([0-9A-Fa-f\s]+)>""").find(body)
            val decoded = when {
                nameMatch != null -> unescapePdfString(nameMatch.groupValues[1])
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

    private suspend fun splitTransparentBitmapIntoLayers(
        context: Context,
        bmp: Bitmap,
        namePrefix: String
    ): List<ImageLayer> {
        val w = bmp.width
        val h = bmp.height
        if (w < 48 || h < 48) return emptyList()

        val ds = 4
        val sw = (w / ds).coerceAtLeast(1)
        val sh = (h / ds).coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(bmp, sw, sh, true)
        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        if (!small.isRecycled) small.recycle()

        var transparentCount = 0
        val fg = BooleanArray(sw * sh)
        for (i in px.indices) {
            val a = (px[i] ushr 24) and 0xFF
            if (a < 10) transparentCount++ else fg[i] = true
        }
        // Only split transparent artboards (skip opaque full-bleed posters)
        if (transparentCount.toFloat() / px.size.toFloat() < 0.25f) return emptyList()

        // 2px dilation in downscaled space (= 8px merge radius) so Malayalam letters & diacritics stay together
        val dilated = BooleanArray(sw * sh)
        val dilR = 2
        for (y in 0 until sh) {
            val yMin = (y - dilR).coerceAtLeast(0)
            val yMax = (y + dilR).coerceAtMost(sh - 1)
            for (x in 0 until sw) {
                if (!fg[y * sw + x]) continue
                val xMin = (x - dilR).coerceAtLeast(0)
                val xMax = (x + dilR).coerceAtMost(sw - 1)
                for (ny in yMin..yMax) {
                    val rowOff = ny * sw
                    for (nx in xMin..xMax) {
                        dilated[rowOff + nx] = true
                    }
                }
            }
        }

        val visited = BooleanArray(sw * sh)
        val queue = IntArray(sw * sh)
        val boxes = ArrayList<android.graphics.Rect>()
        val minBoxSmall = 6

        for (y in 0 until sh) {
            for (x in 0 until sw) {
                val startIdx = y * sw + x
                if (!dilated[startIdx] || visited[startIdx]) continue
                var head = 0
                var tail = 0
                queue[tail++] = startIdx
                visited[startIdx] = true
                var minX = x; var maxX = x
                var minY = y; var maxY = y
                while (head < tail) {
                    val cur = queue[head++]
                    val cx = cur % sw
                    val cy = cur / sw
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy
                    val left = cx - 1; val right = cx + 1; val up = cy - 1; val down = cy + 1
                    if (left >= 0) {
                        val ni = cy * sw + left
                        if (dilated[ni] && !visited[ni]) { visited[ni] = true; queue[tail++] = ni }
                    }
                    if (right < sw) {
                        val ni = cy * sw + right
                        if (dilated[ni] && !visited[ni]) { visited[ni] = true; queue[tail++] = ni }
                    }
                    if (up >= 0) {
                        val ni = up * sw + cx
                        if (dilated[ni] && !visited[ni]) { visited[ni] = true; queue[tail++] = ni }
                    }
                    if (down < sh) {
                        val ni = down * sw + cx
                        if (dilated[ni] && !visited[ni]) { visited[ni] = true; queue[tail++] = ni }
                    }
                }
                if ((maxX - minX) >= minBoxSmall && (maxY - minY) >= minBoxSmall) {
                    val pad = 4
                    val fx0 = (minX * ds - pad).coerceAtLeast(0)
                    val fy0 = (minY * ds - pad).coerceAtLeast(0)
                    val fx1 = ((maxX + 1) * ds + pad).coerceAtMost(w)
                    val fy1 = ((maxY + 1) * ds + pad).coerceAtMost(h)
                    boxes.add(android.graphics.Rect(fx0, fy0, fx1, fy1))
                }
            }
        }

        if (boxes.size < 2 || boxes.size > 80) return emptyList()
        boxes.sortWith(compareBy<android.graphics.Rect>({ it.top / 120 }, { it.left }))

        val out = ArrayList<ImageLayer>(boxes.size)
        boxes.forEachIndexed { idx, r ->
            val cw = (r.right - r.left).coerceAtLeast(1)
            val ch = (r.bottom - r.top).coerceAtLeast(1)
            val sub = runCatching { Bitmap.createBitmap(bmp, r.left, r.top, cw, ch) }.getOrNull() ?: return@forEachIndexed
            val trimmed = trimTransparentBounds(sub)
            if (!sub.isRecycled && trimmed?.first !== sub) sub.recycle()
            if (trimmed != null) {
                val (cropBmp, tRect) = trimmed
                val assetPath = BitmapUtils.saveBitmapAsProjectAsset(context, cropBmp)
                if (!cropBmp.isRecycled) cropBmp.recycle()
                if (assetPath != null) {
                    val absLeft = r.left + tRect.left
                    val absTop = r.top + tRect.top
                    out.add(
                        ImageLayer(
                            name = "$namePrefix ${idx + 1}",
                            x = absLeft + tRect.width() / 2f,
                            y = absTop + tRect.height() / 2f,
                            width = tRect.width().toFloat().coerceAtLeast(8f),
                            height = tRect.height().toFloat().coerceAtLeast(8f),
                            imagePath = assetPath
                        )
                    )
                }
            }
        }
        return out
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
            val pageLayersMap = LinkedHashMap<Int, ArrayList<CanvasLayer>>()
            val pageDimsMap = LinkedHashMap<Int, Pair<Int, Int>>()
            var totalPages = 0

            for (target in ocgs.take(32)) {
                val others = ocgs.filter { it.objNum != target.objNum }.joinToString(" ") { "${it.objNum} 0 R" }
                val patchedD = "/D<</BaseState/OFF/ON[${target.objNum} 0 R]/OFF[$others]>>"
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
                        val pCount = renderer.pageCount.coerceIn(0, 40)
                        if (pCount <= 0) return@use
                        if (totalPages == 0) totalPages = pCount
                        for (pIdx in 0 until pCount) {
                            renderer.openPage(pIdx).use { page ->
                                val rawW = page.width.coerceAtLeast(1)
                                val rawH = page.height.coerceAtLeast(1)
                                val scale = (2048f / maxOf(rawW, rawH)).coerceIn(1f, 4f)
                                val cW = (rawW * scale).roundToInt().coerceIn(64, 2048)
                                val cH = (rawH * scale).roundToInt().coerceIn(64, 2048)
                                pageDimsMap[pIdx] = cW to cH

                                val bmp = Bitmap.createBitmap(cW, cH, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.TRANSPARENT)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                                val list = pageLayersMap.getOrPut(pIdx) { ArrayList() }
                                val splitObjs = splitTransparentBitmapIntoLayers(context, bmp, target.name)
                                if (splitObjs.size >= 2) {
                                    list.addAll(splitObjs)
                                    if (!bmp.isRecycled) bmp.recycle()
                                } else {
                                    val trimmed = trimTransparentBounds(bmp)
                                    if (!bmp.isRecycled && trimmed?.first !== bmp) bmp.recycle()
                                    if (trimmed != null) {
                                        val (cropBmp, rect) = trimmed
                                        val assetPath = BitmapUtils.saveBitmapAsProjectAsset(context, cropBmp)
                                        if (!cropBmp.isRecycled) cropBmp.recycle()
                                        if (assetPath != null) {
                                            list.add(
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
                }
            }

            if (totalPages <= 0) return null
            val pages = ArrayList<PageState>(totalPages)
            for (pIdx in 0 until totalPages) {
                val layers = pageLayersMap[pIdx].orEmpty()
                if (layers.isEmpty()) continue
                val (cW, cH) = pageDimsMap[pIdx] ?: (1080 to 1080)
                pages.add(
                    PageState(
                        name = "Artboard ${pIdx + 1}",
                        canvasWidth = cW,
                        canvasHeight = cH,
                        background = CanvasBackground.Transparent,
                        layers = layers,
                        selectedLayerId = layers.lastOrNull()?.id
                    )
                )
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
            val fontMap = HashMap<String, String>()
            val objIdToBaseFont = HashMap<Int, String>()
            val fontObjRegex = Regex("""(\d+)\s+\d+\s+obj\s*<<((?:(?!endobj).){1,4000}?)>>""", RegexOption.DOT_MATCHES_ALL)
            fontObjRegex.findAll(pdfIso).forEach { m ->
                val body = m.groupValues[2]
                if (!body.contains("/Type") || !Regex("""/Type\s*/Font\b""").containsMatchIn(body)) return@forEach
                val oid = m.groupValues[1].toIntOrNull() ?: return@forEach
                val bf = Regex("""/BaseFont\s*/([A-Za-z0-9_+\-]+)""").find(body)?.groupValues?.getOrNull(1)
                if (!bf.isNullOrBlank()) objIdToBaseFont[oid] = bf.substringAfter('+')
            }
            val fontRefRegex = Regex("""/(F\w+)\s+(\d+)\s+0\s+R""")
            fontRefRegex.findAll(pdfIso).forEach { m ->
                val fKey = m.groupValues[1]
                val oid = m.groupValues[2].toIntOrNull() ?: return@forEach
                objIdToBaseFont[oid]?.let { bf -> fontMap[fKey] = bf }
            }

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

                if (dataEnd > dataStart && dataEnd <= rawBytes.size && !dictSnippet.contains("/Subtype /Image")) {
                    val slice = rawBytes.copyOfRange(dataStart, dataEnd)
                    val textStream = if (dictSnippet.contains("/FlateDecode")) {
                        runCatching {
                            val inf = Inflater()
                            inf.setInput(slice)
                            val baos = ByteArrayOutputStream()
                            val buf = ByteArray(4096)
                            var guardBytes = 0
                            while (!inf.finished() && guardBytes < 4_000_000) {
                                val n = inf.inflate(buf)
                                if (n == 0) {
                                    if (inf.needsInput() || inf.needsDictionary()) break
                                } else {
                                    baos.write(buf, 0, n)
                                    guardBytes += n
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
            val cmykRegex = Regex("""([0-9.]+)\s+([0-9.]+)\s+([0-9.]+)\s+([0-9.]+)\s+k\b""")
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

                    val textCol = rgbRegex.findAll(block).lastOrNull()?.let { cm ->
                        val r = ((cm.groupValues[1].toFloatOrNull() ?: 0f) * 255f).roundToInt().coerceIn(0, 255)
                        val g = ((cm.groupValues[2].toFloatOrNull() ?: 0f) * 255f).roundToInt().coerceIn(0, 255)
                        val b = ((cm.groupValues[3].toFloatOrNull() ?: 0f) * 255f).roundToInt().coerceIn(0, 255)
                        Color.rgb(r, g, b)
                    } ?: cmykRegex.findAll(block).lastOrNull()?.let { km ->
                        val c = (km.groupValues[1].toFloatOrNull() ?: 0f).coerceIn(0f, 1f)
                        val m = (km.groupValues[2].toFloatOrNull() ?: 0f).coerceIn(0f, 1f)
                        val y = (km.groupValues[3].toFloatOrNull() ?: 0f).coerceIn(0f, 1f)
                        val k = (km.groupValues[4].toFloatOrNull() ?: 0f).coerceIn(0f, 1f)
                        Color.rgb(
                            (255f * (1f - c) * (1f - k)).roundToInt().coerceIn(0, 255),
                            (255f * (1f - m) * (1f - k)).roundToInt().coerceIn(0, 255),
                            (255f * (1f - y) * (1f - k)).roundToInt().coerceIn(0, 255)
                        )
                    } ?: grayRegex.findAll(block).lastOrNull()?.let { gm ->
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

    // ===================== ADOBE PHOTOSHOP (.PSD/.PSB STREAMED READER) =====================

    private class SeekablePsdReader(private val raf: RandomAccessFile) : AutoCloseable {
        val length: Long = raf.length()
        val pos: Long get() = raf.filePointer

        fun seek(target: Long) = raf.seek(target.coerceIn(0L, length))
        fun skip(delta: Long) = seek(pos + delta)
        fun remaining(): Long = (length - pos).coerceAtLeast(0L)
        fun readUByte(): Int = raf.readUnsignedByte()
        fun readShort(): Int = raf.readShort().toInt()
        fun readUShort(): Int = raf.readUnsignedShort()
        fun readInt(): Int = raf.readInt()
        fun readLong(): Long = raf.readLong()
        fun readBytes(count: Int): ByteArray {
            val safe = count.coerceIn(0, remaining().coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            val out = ByteArray(safe)
            raf.readFully(out)
            return out
        }
        fun readAscii(count: Int): String = String(readBytes(count), Charsets.US_ASCII)
        override fun close() = raf.close()
    }

    private val psb64BitTagKeys = setOf(
        "LMsk", "Lr16", "Lr32", "Layr", "Mt16", "Mt32", "Mtrn",
        "Alph", "FMsk", "lnk2", "FEid", "FXid", "PxSD"
    )

    private val pseudoPsdFonts = setOf(
        "adobeinvisfont",
        "normal cmyk",
        "normal rgb",
        "photoshopkinsokuhard",
        "photoshopkinsokusoft",
        "photoshop6mojikumiSet".lowercase()
    )

    private data class PsdChannelInfo(val id: Int, val dataLength: Long)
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
        val lsctType: Int?, // null/0=normal layer, 1=open group, 2=closed group, 3=group end divider
        val hasLayerMask: Boolean = false,
        val maskTop: Int = 0,
        val maskLeft: Int = 0,
        val maskBottom: Int = 0,
        val maskRight: Int = 0,
        val maskDefaultColor: Int = 255,
        val maskFlags: Int = 0,
        val textInfo: PsdTextInfo? = null,
        val effectShadow: ShadowConfig? = null,
        val effectStroke: StrokeConfig? = null,
        val unknownBlocks: List<PreservedRawBlock> = emptyList()
    )

    private fun extractPsdTyShText(blockBytes: ByteArray): PsdTextInfo? {
        return runCatching {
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
            // Preserve exact raw UTF-16BE bytes (only unescape \(, \), \\ so byte alignment is never corrupted!)
            while (p < blockBytes.size) {
                val b = blockBytes[p].toInt() and 0xFF
                if (b == '\\'.code && p + 1 < blockBytes.size) {
                    p++
                    textBytes.write(blockBytes[p].toInt() and 0xFF)
                    p++
                    continue
                }
                if (b == ')'.code) break
                textBytes.write(b)
                p++
            }
            val rawStr = textBytes.toByteArray()
            val decoded = if (rawStr.size >= 2 && rawStr[0] == 0xFE.toByte() && rawStr[1] == 0xFF.toByte()) {
                val evenLen = ((rawStr.size - 2) / 2) * 2
                String(rawStr, 2, evenLen, Charsets.UTF_16BE)
            } else {
                String(rawStr, Charsets.UTF_8)
                    .replace("\\r", "\n")
                    .replace("\\n", "\n")
            }.replace('\r', '\n').trimEnd('\u0000', '\n', '\r')
            if (decoded.isBlank()) return null

            val fsMatch = Regex("/FontSize\\s+([0-9]+(?:\\.[0-9]+)?)").find(rawAscii)
            val rawFontSize = fsMatch?.groupValues?.getOrNull(1)?.toFloatOrNull()?.coerceAtLeast(4f) ?: 64f
            val fontSize = (rawFontSize * scaleY).coerceIn(8f, 1200f)

            // Support both 4-value ARGB [a r g b] and 5-value CMYK [a c m y k] EngineData FillColor
            val valMatch = Regex("/FillColor\\s*<<[^>]*?/Values\\s*\\[([^]]+)]").find(rawAscii)
            val color = if (valMatch != null) {
                val nums = Regex("""[-0-9.]+""").findAll(valMatch.groupValues[1]).mapNotNull { it.value.toFloatOrNull() }.toList()
                when {
                    nums.size >= 5 -> {
                        val a = (nums[0] * 255f).roundToInt().coerceIn(0, 255)
                        val c = nums[1].coerceIn(0f, 1f)
                        val m = nums[2].coerceIn(0f, 1f)
                        val y = nums[3].coerceIn(0f, 1f)
                        val k = nums[4].coerceIn(0f, 1f)
                        Color.argb(
                            a,
                            (255f * (1f - c) * (1f - k)).roundToInt().coerceIn(0, 255),
                            (255f * (1f - m) * (1f - k)).roundToInt().coerceIn(0, 255),
                            (255f * (1f - y) * (1f - k)).roundToInt().coerceIn(0, 255)
                        )
                    }
                    nums.size >= 4 -> {
                        val a = (nums[0] * 255f).roundToInt().coerceIn(0, 255)
                        val r = (nums[1] * 255f).roundToInt().coerceIn(0, 255)
                        val g = (nums[2] * 255f).roundToInt().coerceIn(0, 255)
                        val b = (nums[3] * 255f).roundToInt().coerceIn(0, 255)
                        Color.argb(a, r, g, b)
                    }
                    nums.size >= 2 -> {
                        val a = (nums[0] * 255f).roundToInt().coerceIn(0, 255)
                        val g = (nums[1] * 255f).roundToInt().coerceIn(0, 255)
                        Color.argb(a, g, g, g)
                    }
                    else -> Color.WHITE
                }
            } else Color.WHITE

            // Extract full /FontSet list and resolve actual used font index (filtering AdobeInvisFont / Kinsoku pseudo-fonts)
            val fontList = ArrayList<String>()
            val fontSetIdx = rawAscii.indexOf("/FontSet")
            if (fontSetIdx >= 0) {
                val brStart = rawAscii.indexOf('[', fontSetIdx)
                if (brStart >= 0) {
                    var depth = 0
                    var brEnd = (brStart + 8000).coerceAtMost(rawAscii.length)
                    for (k in brStart until brEnd) {
                        val ch = rawAscii[k]
                        if (ch == '[') depth++
                        else if (ch == ']') {
                            depth--
                            if (depth == 0) { brEnd = k; break }
                        }
                    }
                    val fontSetSlice = rawAscii.substring(brStart, brEnd)
                    Regex("""/Name\s*\(([^)]+)\)""").findAll(fontSetSlice).forEach { fm ->
                        val rawFn = fm.groupValues[1]
                        val cleanFn = if (rawFn.startsWith("\u00FE\u00FF")) {
                            String(rawFn.substring(2).toByteArray(Charsets.ISO_8859_1), Charsets.UTF_16BE).trimEnd('\u0000').trim()
                        } else rawFn.trim()
                        if (cleanFn.isNotEmpty()) fontList.add(cleanFn)
                    }
                }
            }
            val runFontIdx = Regex("""/StyleSheetData\s*<<[^>]*?/Font\s+(\d+)""").find(rawAscii)
                ?.groupValues?.getOrNull(1)?.toIntOrNull()
            val candidateFromRun = runFontIdx?.let { fontList.getOrNull(it) }
                ?.takeIf { it.lowercase() !in pseudoPsdFonts }
            val fontName = candidateFromRun
                ?: fontList.firstOrNull { it.lowercase() !in pseudoPsdFonts }

            val justCode = Regex("""/Justification\s+(\d+)""").find(rawAscii)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val alignment = when (justCode) {
                1 -> TextAlignMode.RIGHT
                2 -> TextAlignMode.CENTER
                3, 4, 5, 6 -> TextAlignMode.JUSTIFY
                else -> TextAlignMode.LEFT
            }

            val autoLead = Regex("""/AutoLeading\s+(true|false)""").find(rawAscii)?.groupValues?.getOrNull(1) != "false"
            val rawLeading = Regex("""/Leading\s+([0-9]+(?:\.[0-9]+)?)""").find(rawAscii)?.groupValues?.getOrNull(1)?.toFloatOrNull()
            val lineSpacing = if (!autoLead && rawLeading != null && rawLeading > 1f) {
                (rawLeading / rawFontSize).coerceIn(0.6f, 3.0f)
            } else 1.15f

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

    private fun pad2(n: Long): Long = (n + 1L) and 1L.inv()
    private fun pad4(n: Long): Long = (n + 3L) and 3L.inv()

    private suspend fun parsePsd(context: Context, file: File, projectName: String): ProjectState? {
        return try {
            val fileLen = file.length()
            if (fileLen < 26L) return recordError("Corrupted PSD/PSB: header shorter than 26 bytes")
            SeekablePsdReader(RandomAccessFile(file, "r")).use { r ->
                val sig = r.readAscii(4)
                if (sig != "8BPS") {
                    return recordError("Invalid PSD/PSB magic signature (expected 8BPS)")
                }
                val version = r.readUShort()
                if (version != 1 && version != 2) {
                    return recordError("Unsupported Photoshop version $version (expected 1 for PSD or 2 for PSB)")
                }
                r.skip(6L) // reserved
                val docChannels = r.readUShort()
                val docHeight = r.readInt().coerceIn(1, 300000)
                val docWidth = r.readInt().coerceIn(1, 300000)
                val depth = r.readUShort()
                val colorMode = r.readUShort()
                if (depth != 1 && depth != 8 && depth != 16) {
                    return recordError("Unsupported bit depth $depth-bit (expected 1, 8, or 16 bit)")
                }

                // Color Mode Data
                val colorDataLen = r.readInt().toLong().coerceAtLeast(0L)
                val palette = if (colorMode == 2 && colorDataLen in 768L..65536L) {
                    r.readBytes(colorDataLen.toInt())
                } else {
                    r.skip(colorDataLen)
                    null
                }

                // Image Resources (seek cleanly past huge 7.5MB+ XMP 1060 blocks!)
                val projectId = UUID.randomUUID().toString()
                val imgResLen = r.readInt().toLong().coerceAtLeast(0L)
                val imgResEnd = (r.pos + imgResLen).coerceAtMost(r.length)
                val preservedRes = ArrayList<Pair<Int, ByteArray>>()
                while (r.pos + 12L <= imgResEnd) {
                    val rSig = r.readAscii(4)
                    if (rSig != "8BIM" && rSig != "8B64") break
                    val rId = r.readUShort()
                    val rNameLen = r.readUByte()
                    val rNameSkip = if ((rNameLen + 1) % 2 != 0) rNameLen + 1 else rNameLen
                    r.skip(rNameSkip.toLong())
                    if (r.pos + 4L > imgResEnd) break
                    val rSize = r.readInt().toLong().coerceAtLeast(0L)
                    val rStart = r.pos
                    val rEnd = (rStart + rSize).coerceAtMost(imgResEnd)
                    if (rId != 0x03ED && rSize in 1L..65536L && rStart + rSize <= imgResEnd) {
                        preservedRes.add(rId to r.readBytes(rSize.toInt()))
                    }
                    r.seek((rStart + pad2(rSize)).coerceAtMost(imgResEnd))
                    if (r.pos == rStart && rEnd > rStart) r.seek(rEnd)
                }
                r.seek(imgResEnd)
                ThirdPartyBlockStore.saveProjectResources(projectId, preservedRes)

                // Layer & Mask Information Section (safe 64-bit math for PSB; skips 303MB+ lnk2 cleanly!)
                val layerMaskLenLong = if (version == 2) r.readLong() else (r.readInt().toLong() and 0xFFFFFFFFL)
                val layerMaskEnd = (r.pos + layerMaskLenLong.coerceAtLeast(0L)).coerceAtMost(r.length)
                val extractedLayers = ArrayList<CanvasLayer>()

                if (layerMaskLenLong > 8L && r.pos + 8L <= layerMaskEnd) {
                    val layerInfoLenLong = if (version == 2) r.readLong() else (r.readInt().toLong() and 0xFFFFFFFFL)
                    val layerInfoEnd = (r.pos + layerInfoLenLong.coerceAtLeast(0L)).coerceAtMost(layerMaskEnd)
                    if (layerInfoLenLong > 2L && r.pos + 2L <= layerInfoEnd) {
                        val rawCount = r.readShort()
                        val layerCount = abs(rawCount)
                        val records = ArrayList<PsdLayerRecord>(layerCount)
                        val soCoColors = HashMap<Int, Int>()

                        for (i in 0 until layerCount) {
                            if (r.pos + 18L > layerInfoEnd) break
                            val rawTop = r.readInt()
                            val rawLeft = r.readInt()
                            val rawBottom = r.readInt()
                            val rawRight = r.readInt()
                            val top = minOf(rawTop, rawBottom)
                            val bottom = maxOf(rawTop, rawBottom)
                            val left = minOf(rawLeft, rawRight)
                            val right = maxOf(rawLeft, rawRight)
                            val numCh = r.readUShort()
                            val chList = ArrayList<PsdChannelInfo>(numCh)
                            for (c in 0 until numCh) {
                                val chId = r.readShort()
                                val chLenLong = if (version == 2) r.readLong() else (r.readInt().toLong() and 0xFFFFFFFFL)
                                chList.add(PsdChannelInfo(chId, chLenLong.coerceAtLeast(0L)))
                            }
                            val blendSig = r.readAscii(4)
                            val blendKey = r.readAscii(4)
                            val blendStr = if (blendSig == "8BIM") blendKey else "norm"
                            val opacityByte = r.readUByte()
                            val clippingByte = r.readUByte()
                            val flags = r.readUByte()
                            r.readUByte() // filler
                            val extraLen = r.readInt().toLong().coerceAtLeast(0L)
                            val extraEnd = (r.pos + extraLen).coerceAtMost(layerInfoEnd)

                            var layerName = "Layer ${i + 1}"
                            var lsctType: Int? = null
                            var tyShInfo: PsdTextInfo? = null
                            var hasLayerMask = false
                            var maskTop = 0; var maskLeft = 0; var maskBottom = 0; var maskRight = 0
                            var maskDefaultColor = 255; var maskFlags = 0
                            var effectShadow: ShadowConfig? = null
                            var effectStroke: StrokeConfig? = null
                            val unknownBlocks = ArrayList<PreservedRawBlock>()

                            // Layer Mask Data (parse bounds & flags for channel -2!)
                            if (r.pos + 4L <= extraEnd) {
                                val lMaskLen = r.readInt().toLong().coerceAtLeast(0L)
                                val lMaskEnd = (r.pos + lMaskLen).coerceAtMost(extraEnd)
                                if (lMaskLen >= 20L && r.pos + 20L <= lMaskEnd) {
                                    val mt = r.readInt(); val ml = r.readInt()
                                    val mb = r.readInt(); val mr = r.readInt()
                                    maskTop = minOf(mt, mb); maskBottom = maxOf(mt, mb)
                                    maskLeft = minOf(ml, mr); maskRight = maxOf(ml, mr)
                                    maskDefaultColor = r.readUByte()
                                    maskFlags = r.readUByte()
                                    hasLayerMask = (maskFlags and 0x02) == 0 // bit 1 = disabled
                                }
                                r.seek(lMaskEnd)
                            }
                            // Blending Ranges
                            if (r.pos + 4L <= extraEnd) {
                                val bRangeLen = r.readInt().toLong().coerceAtLeast(0L)
                                r.seek((r.pos + bRangeLen).coerceAtMost(extraEnd))
                            }
                            // Pascal Layer Name + Additional Tagged Blocks
                            if (r.pos < extraEnd) {
                                val pLen = r.readUByte()
                                val pBytes = r.readBytes(pLen.coerceAtMost((extraEnd - r.pos).toInt()))
                                val parsedName = String(pBytes, Charsets.UTF_8).trim()
                                if (parsedName.isNotEmpty()) layerName = parsedName
                                val pad = (4 - ((pLen + 1) % 4)) % 4
                                r.seek((r.pos + pad.toLong()).coerceAtMost(extraEnd))

                                while (r.pos + 12L <= extraEnd) {
                                    val sigStart = r.pos
                                    var sigStr = r.readAscii(4)
                                    if (sigStr != "8BIM" && sigStr != "8B64") {
                                        r.seek(sigStart)
                                        val peek = r.readBytes(minOf(12L, extraEnd - sigStart).toInt())
                                        val peekStr = String(peek, Charsets.ISO_8859_1)
                                        val off = listOf("8BIM", "8B64")
                                            .map { peekStr.indexOf(it) }
                                            .filter { it > 0 }
                                            .minOrNull()
                                        if (off != null) {
                                            r.seek(sigStart + off.toLong())
                                            continue
                                        }
                                        break
                                    }
                                    val keyStr = r.readAscii(4)
                                    val tLenLong = if (version == 2 && keyStr in psb64BitTagKeys) {
                                        r.readLong()
                                    } else {
                                        r.readInt().toLong() and 0xFFFFFFFFL
                                    }
                                    val tStart = r.pos
                                    if (tStart + tLenLong > extraEnd) break

                                    if (sigStr == "8BIM" && keyStr == "luni" && tLenLong >= 4L) {
                                        val uCount = r.readInt().coerceIn(0, ((tLenLong - 4L) / 2L).toInt())
                                        val chars = CharArray(uCount) { r.readUShort().toChar() }
                                        val uName = String(chars).trim('\u0000', ' ')
                                        if (uName.isNotEmpty()) layerName = uName
                                    } else if ((keyStr == "lsct" || keyStr == "lsdk") && tLenLong >= 4L) {
                                        lsctType = r.readInt()
                                    } else if (sigStr == "8BIM" && keyStr == "TySh" && tLenLong in 16L..2_000_000L) {
                                        tyShInfo = extractPsdTyShText(r.readBytes(tLenLong.toInt()))
                                    } else if (sigStr == "8BIM" && keyStr == "SoCo" && tLenLong in 16L..65536L) {
                                        val soCoBytes = r.readBytes(tLenLong.toInt())
                                        extractPsdSoCoColor(soCoBytes)?.let { soCoColors[i] = it }
                                        unknownBlocks.add(PreservedRawBlock(sigStr, keyStr, soCoBytes))
                                    } else if (sigStr == "8BIM" && (keyStr == "lfx2" || keyStr == "lrFX") && tLenLong in 16L..524_288L) {
                                        val lfxBytes = r.readBytes(tLenLong.toInt())
                                        val (sh, st) = SpecPsdPsbReader.parseLayerEffectsBlock(lfxBytes)
                                        if (sh != null) effectShadow = sh
                                        if (st != null) effectStroke = st
                                        unknownBlocks.add(PreservedRawBlock(sigStr, keyStr, lfxBytes))
                                    } else if (keyStr !in setOf("iOpa", "SoLd", "PlLd", "lnk2", "lnkE", "lnkD") &&
                                        tLenLong in 1L..262_144L
                                    ) {
                                        unknownBlocks.add(PreservedRawBlock(sigStr, keyStr, r.readBytes(tLenLong.toInt())))
                                    }

                                    var nextPos = tStart + pad2(tLenLong)
                                    if (nextPos + 4L <= extraEnd) {
                                        r.seek(nextPos)
                                        val peek2 = r.readAscii(4)
                                        if (peek2 != "8BIM" && peek2 != "8B64") {
                                            val next4 = tStart + pad4(tLenLong)
                                            if (next4 + 4L <= extraEnd) {
                                                r.seek(next4)
                                                val peek4 = r.readAscii(4)
                                                if (peek4 == "8BIM" || peek4 == "8B64") {
                                                    nextPos = next4
                                                }
                                            }
                                        }
                                    }
                                    r.seek(nextPos.coerceAtMost(extraEnd))
                                }
                            }
                            r.seek(extraEnd)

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
                                    hasLayerMask = hasLayerMask,
                                    maskTop = maskTop,
                                    maskLeft = maskLeft,
                                    maskBottom = maskBottom,
                                    maskRight = maskRight,
                                    maskDefaultColor = maskDefaultColor,
                                    maskFlags = maskFlags,
                                    textInfo = tyShInfo,
                                    effectShadow = effectShadow,
                                    effectStroke = effectStroke,
                                    unknownBlocks = unknownBlocks
                                )
                            )
                        }

                        val scaleFit = minOf(1f, 2048f / maxOf(docWidth, docHeight).toFloat())
                        val docCanvasW = (docWidth * scaleFit).roundToInt().coerceIn(64, 2048)
                        val docCanvasH = (docHeight * scaleFit).roundToInt().coerceIn(64, 2048)
                        val openGroups = ArrayList<GroupLayer>()

                        records.forEachIndexed { recIdx, rec ->
                            val lw = (rec.right - rec.left).coerceAtLeast(0)
                            val lh = (rec.bottom - rec.top).coerceAtLeast(0)
                            val mw = (rec.maskRight - rec.maskLeft).coerceAtLeast(0)
                            val mh = (rec.maskBottom - rec.maskTop).coerceAtLeast(0)
                            val isNormalLayer = rec.lsctType == null || rec.lsctType == 0
                            val chBytesMap = HashMap<Int, ByteArray>()
                            var maskBytes: ByteArray? = null

                            for (ch in rec.channels) {
                                val chStart = r.pos
                                val chEnd = (chStart + ch.dataLength).coerceAtMost(layerInfoEnd)
                                if (isNormalLayer && ch.dataLength in 2L..96_000_000L && chStart + 2L <= chEnd) {
                                    if (ch.id == -2 && rec.hasLayerMask && mw > 0 && mh > 0 && mw.toLong() * mh.toLong() <= 40_000_000L) {
                                        val comp = r.readUShort()
                                        maskBytes = decodePsdChannel(r, chEnd, mw, mh, depth, comp, version)
                                    } else if (ch.id != -2 && ch.id != -3 && lw > 0 && lh > 0 && lw.toLong() * lh.toLong() <= 40_000_000L) {
                                        val comp = r.readUShort()
                                        val decoded = decodePsdChannel(r, chEnd, lw, lh, depth, comp, version)
                                        if (decoded != null) chBytesMap[ch.id] = decoded
                                    }
                                }
                                r.seek(chEnd)
                            }

                            when (rec.lsctType) {
                                3 -> {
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
                                        val scaledFs = (tInfo.fontSize * scaleFit).coerceIn(10f, 1200f)
                                        val maxLineChars = tInfo.text.lines().maxOfOrNull { it.length } ?: tInfo.text.length
                                        val boxW = if (lw > 8) {
                                            (lw * scaleFit * 1.06f).coerceAtLeast(maxOf(64f, scaledFs * 1.4f))
                                        } else {
                                            maxOf(80f, maxLineChars * scaledFs * 0.58f)
                                        }
                                        val boxH = (lh * scaleFit).coerceAtLeast(scaledFs * 1.25f)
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
                                            shadow = rec.effectShadow ?: ShadowConfig(),
                                            stroke = rec.effectStroke ?: StrokeConfig(),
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
                                        val finalTl = tl.copy(height = maxOf(tl.height, CanvasRenderer.measureTextLayerHeight(tl)))
                                        ThirdPartyBlockStore.saveLayerBlocks(finalTl.id, rec.unknownBlocks)
                                        extractedLayers.add(finalTl)
                                    } else if (lw > 0 && lh > 0 && chBytesMap.isNotEmpty()) {
                                        val bmp = assemblePsdLayerBitmap(
                                            w = lw,
                                            h = lh,
                                            colorMode = colorMode,
                                            palette = palette,
                                            channels = chBytesMap,
                                            layerLeft = rec.left,
                                            layerTop = rec.top,
                                            maskBytes = if (rec.hasLayerMask) maskBytes else null,
                                            maskLeft = rec.maskLeft,
                                            maskTop = rec.maskTop,
                                            maskW = mw,
                                            maskH = mh,
                                            maskDefaultColor = rec.maskDefaultColor,
                                            maskFlags = rec.maskFlags
                                        )
                                        chBytesMap.clear()
                                        if (bmp != null) {
                                            val scaledBmp = if (maxOf(lw, lh) > 2048) {
                                                val ratio = 2048f / maxOf(lw, lh)
                                                Bitmap.createScaledBitmap(
                                                    bmp,
                                                    (lw * ratio).roundToInt().coerceAtLeast(1),
                                                    (lh * ratio).roundToInt().coerceAtLeast(1),
                                                    true
                                                ).also { if (it !== bmp && !bmp.isRecycled) bmp.recycle() }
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
                                                    shadow = rec.effectShadow ?: ShadowConfig(),
                                                    stroke = rec.effectStroke ?: StrokeConfig(),
                                                    isClippedToBelow = rec.isClipped,
                                                    blendMode = rec.blendMode,
                                                    parentGroupId = openGroups.lastOrNull()?.id,
                                                    imagePath = path
                                                )
                                                ThirdPartyBlockStore.saveLayerBlocks(il.id, rec.unknownBlocks)
                                                extractedLayers.add(il)
                                            }
                                        }
                                    } else if (lw > 0 && lh > 0 && soCoColors.containsKey(recIdx)) {
                                        val solidCol = soCoColors[recIdx] ?: Color.WHITE
                                        val sl = ShapeLayer(
                                            name = rec.name,
                                            x = (rec.left + lw / 2f) * scaleFit,
                                            y = (rec.top + lh / 2f) * scaleFit,
                                            width = (lw * scaleFit).coerceAtLeast(8f),
                                            height = (lh * scaleFit).coerceAtLeast(8f),
                                            opacity = rec.opacity,
                                            isVisible = rec.visible,
                                            isLocked = rec.locked,
                                            shadow = rec.effectShadow ?: ShadowConfig(),
                                            stroke = rec.effectStroke ?: StrokeConfig(),
                                            isClippedToBelow = rec.isClipped,
                                            blendMode = rec.blendMode,
                                            parentGroupId = openGroups.lastOrNull()?.id,
                                            shapeType = ShapeType.RECTANGLE,
                                            fillColor = solidCol
                                        )
                                        ThirdPartyBlockStore.saveLayerBlocks(sl.id, rec.unknownBlocks)
                                        extractedLayers.add(sl)
                                    }
                                }
                            }
                        }

                        while (openGroups.isNotEmpty()) {
                            extractedLayers.add(openGroups.removeAt(openGroups.lastIndex))
                        }
                    }
                }

                // Jump straight over GlobalLayerMaskInfo + lnk2 (303 MB+) to Merged Composite!
                r.seek(layerMaskEnd)
                val canvasW = (docWidth * minOf(1f, 2048f / maxOf(docWidth, docHeight))).roundToInt().coerceIn(64, 2048)
                val canvasH = (docHeight * minOf(1f, 2048f / maxOf(docWidth, docHeight))).roundToInt().coerceIn(64, 2048)

                if (extractedLayers.isEmpty() && r.remaining() >= 2L && docWidth.toLong() * docHeight.toLong() <= 40_000_000L) {
                    val compBmp = decodeFlattenedPsdComposite(r, docWidth, docHeight, docChannels, depth, colorMode, palette, version)
                    if (compBmp != null) {
                        val scaledComp = if (maxOf(docWidth, docHeight) > 2048) {
                            Bitmap.createScaledBitmap(compBmp, canvasW, canvasH, true).also {
                                if (it !== compBmp && !compBmp.isRecycled) compBmp.recycle()
                            }
                        } else compBmp
                        val path = BitmapUtils.saveBitmapAsProjectAsset(context, scaledComp)
                        if (!scaledComp.isRecycled) scaledComp.recycle()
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
            }
        } catch (t: Throwable) {
            recordError("Failed parsing PSD/PSB '$projectName': ${t.message}", t)
        }
    }

    private fun decodePsdChannel(
        r: SeekablePsdReader,
        chEnd: Long,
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
                val needed = planeSize.toLong() * bytesPerSample
                if (chEnd - r.pos < needed) return null
                if (depth == 8) {
                    r.readBytes(planeSize)
                } else {
                    val raw = r.readBytes(needed.toInt())
                    ByteArray(planeSize) { i -> raw[i * 2] }
                }
            }
            1 -> {
                val rowTableBytes = h.toLong() * (if (version == 2) 4L else 2L)
                if (chEnd - r.pos < rowTableBytes) return null
                val rowSizes = IntArray(h) {
                    if (version == 2) r.readInt().coerceAtLeast(0) else r.readUShort()
                }
                val avail = (chEnd - r.pos).coerceAtLeast(0L)
                val rowBytes = w * bytesPerSample
                val rawOut = ByteArray(planeSize * bytesPerSample)
                var outPos = 0
                if (avail <= 64_000_000L) {
                    val packed = r.readBytes(avail.toInt())
                    var pOff = 0
                    for (row in 0 until h) {
                        val rLen = rowSizes[row]
                        val unpacked = unpackBitsArray(packed, pOff, rLen, rowBytes)
                        System.arraycopy(unpacked, 0, rawOut, outPos, minOf(rowBytes, rawOut.size - outPos))
                        outPos += rowBytes
                        pOff = (pOff + rLen).coerceAtMost(packed.size)
                    }
                } else {
                    for (row in 0 until h) {
                        val rLen = rowSizes[row]
                        val rowEnd = (r.pos + rLen.toLong()).coerceAtMost(chEnd)
                        val rowData = r.readBytes((rowEnd - r.pos).toInt())
                        val unpacked = unpackBitsArray(rowData, 0, rowData.size, rowBytes)
                        System.arraycopy(unpacked, 0, rawOut, outPos, minOf(rowBytes, rawOut.size - outPos))
                        outPos += rowBytes
                        r.seek(rowEnd)
                    }
                }
                if (depth == 8) rawOut else ByteArray(planeSize) { i -> rawOut[i * 2] }
            }
            2, 3 -> {
                val avail = (chEnd - r.pos).coerceIn(0L, 64_000_000L).toInt()
                if (avail <= 0) return null
                val compressed = r.readBytes(avail)
                SpecPsdPsbReader.decodeZipChannel(compressed, w, h, depth, withPrediction = (compression == 3))
            }
            else -> null
        }
    }

    private fun decodeFlattenedPsdComposite(
        r: SeekablePsdReader,
        w: Int,
        h: Int,
        channels: Int,
        depth: Int,
        colorMode: Int,
        palette: ByteArray?,
        version: Int
    ): Bitmap? {
        if (r.remaining() < 2L) return null
        val comp = r.readUShort()
        val bytesPerSample = if (depth == 16) 2 else 1
        val planeSize = w * h
        val baseColorChannels = when (colorMode) {
            1, 2 -> 1
            4 -> 4 // CMYK: channels 0..3 are C, M, Y, K; Alpha is channel 4!
            else -> 3 // RGB: channels 0..2 are R, G, B; Alpha is channel 3!
        }
        val chMap = HashMap<Int, ByteArray>()

        if (comp == 0) {
            val needed = planeSize.toLong() * bytesPerSample
            for (c in 0 until minOf(channels, baseColorChannels + 1)) {
                if (r.remaining() < needed) break
                val arr = if (depth == 8) r.readBytes(planeSize)
                else {
                    val raw = r.readBytes(needed.toInt())
                    ByteArray(planeSize) { i -> raw[i * 2] }
                }
                val id = if (c < baseColorChannels) c else -1
                chMap[id] = arr
            }
        } else if (comp == 1) {
            val totalRows = h * channels
            val tableBytes = totalRows.toLong() * (if (version == 2) 4L else 2L)
            if (r.remaining() < tableBytes) return null
            val rowSizes = IntArray(totalRows) {
                if (version == 2) r.readInt().coerceAtLeast(0) else r.readUShort()
            }
            val rowBytes = w * bytesPerSample
            for (c in 0 until channels) {
                val rawOut = ByteArray(planeSize * bytesPerSample)
                var outPos = 0
                val keep = c <= baseColorChannels
                for (row in 0 until h) {
                    val rLen = rowSizes[c * h + row]
                    val rEnd = (r.pos + rLen.toLong()).coerceAtMost(r.length)
                    if (keep) {
                        val rowData = r.readBytes((rEnd - r.pos).toInt())
                        val unpacked = unpackBitsArray(rowData, 0, rowData.size, rowBytes)
                        System.arraycopy(unpacked, 0, rawOut, outPos, minOf(rowBytes, rawOut.size - outPos))
                        outPos += rowBytes
                    }
                    r.seek(rEnd)
                }
                if (keep) {
                    val id = if (c < baseColorChannels) c else -1
                    chMap[id] = if (depth == 8) rawOut else ByteArray(planeSize) { i -> rawOut[i * 2] }
                }
            }
        }
        return assemblePsdLayerBitmap(w, h, colorMode, palette, chMap)
    }

    private fun unpackBitsArray(src: ByteArray, offset: Int, len: Int, expectedLen: Int): ByteArray {
        val out = ByteArray(expectedLen)
        var p = offset.coerceIn(0, src.size)
        val end = (p + len).coerceAtMost(src.size)
        var outPos = 0
        while (p < end && outPos < expectedLen) {
            val n = src[p++].toInt()
            if (n >= 0) {
                val count = (n + 1).coerceAtMost(end - p)
                val copyLen = count.coerceAtMost(expectedLen - outPos)
                System.arraycopy(src, p, out, outPos, copyLen)
                p += count
                outPos += copyLen
            } else if (n != -128) {
                if (p >= end) break
                val v = src[p++]
                val count = (1 - n).coerceAtMost(expectedLen - outPos)
                for (i in 0 until count) out[outPos++] = v
            }
        }
        return out
    }

    private fun assemblePsdLayerBitmap(
        w: Int,
        h: Int,
        colorMode: Int,
        palette: ByteArray?,
        channels: Map<Int, ByteArray>,
        layerLeft: Int = 0,
        layerTop: Int = 0,
        maskBytes: ByteArray? = null,
        maskLeft: Int = 0,
        maskTop: Int = 0,
        maskW: Int = 0,
        maskH: Int = 0,
        maskDefaultColor: Int = 255,
        maskFlags: Int = 0
    ): Bitmap? {
        if (colorMode == 0 || colorMode == 9) {
            return SpecPsdPsbReader.assembleExtendedColorMode(w, h, colorMode, channels)
        }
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
                // Photoshop PSD CMYK bytes are inverted: 255 = 0% ink (white), 0 = 100% ink!
                val cCh = channels[0] ?: return null
                val mCh = channels[1] ?: cCh
                val yCh = channels[2] ?: cCh
                val kCh = channels[3]
                for (i in 0 until count) {
                    val cRaw = cCh[i].toInt() and 0xFF
                    val mRaw = mCh[i].toInt() and 0xFF
                    val yRaw = yCh[i].toInt() and 0xFF
                    val kRaw = if (kCh != null) (kCh[i].toInt() and 0xFF) else 255
                    val r = (cRaw * kRaw + 127) / 255
                    val g = (mRaw * kRaw + 127) / 255
                    val b = (yRaw * kRaw + 127) / 255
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

        // Apply Photoshop User Layer Mask (channel -2) onto alpha when present and enabled
        if (maskBytes != null && maskW > 0 && maskH > 0) {
            val relative = (maskFlags and 0x01) != 0
            val invertMask = (maskFlags and 0x04) != 0
            val defM = if (invertMask) 255 - maskDefaultColor else maskDefaultColor
            for (ly in 0 until h) {
                val rowOff = ly * w
                val my = if (relative) (ly - maskTop) else (layerTop + ly - maskTop)
                for (lx in 0 until w) {
                    val mx = if (relative) (lx - maskLeft) else (layerLeft + lx - maskLeft)
                    val mVal = if (mx in 0 until maskW && my in 0 until maskH) {
                        val rawM = maskBytes[my * maskW + mx].toInt() and 0xFF
                        if (invertMask) 255 - rawM else rawM
                    } else defM
                    if (mVal < 255) {
                        val idx = rowOff + lx
                        val px = pixels[idx]
                        val origA = (px ushr 24) and 0xFF
                        val newA = (origA * mVal + 127) / 255
                        pixels[idx] = (newA shl 24) or (px and 0x00FFFFFF)
                    }
                }
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun extractPsdSoCoColor(bytes: ByteArray): Int? {
        return runCatching {
            val ascii = String(bytes, Charsets.ISO_8859_1)
            fun readDoub(key4: String): Double? {
                val idx = ascii.indexOf(key4 + "doub")
                if (idx < 0 || idx + 16 > bytes.size) return null
                return ByteBuffer.wrap(bytes, idx + 8, 8).order(ByteOrder.BIG_ENDIAN).double
            }
            val rd = readDoub("Rd  ")
            val grn = readDoub("Grn ")
            val bl = readDoub("Bl  ")
            if (rd != null && grn != null && bl != null) {
                return@runCatching Color.rgb(
                    rd.roundToInt().coerceIn(0, 255),
                    grn.roundToInt().coerceIn(0, 255),
                    bl.roundToInt().coerceIn(0, 255)
                )
            }
            val c = readDoub("Cyn ")
            val m = readDoub("Mgnt")
            val y = readDoub("Ylw ")
            val k = readDoub("Blck")
            if (c != null && m != null && y != null && k != null) {
                val cf = (c / 100.0).coerceIn(0.0, 1.0)
                val mf = (m / 100.0).coerceIn(0.0, 1.0)
                val yf = (y / 100.0).coerceIn(0.0, 1.0)
                val kf = (k / 100.0).coerceIn(0.0, 1.0)
                return@runCatching Color.rgb(
                    (255.0 * (1.0 - cf) * (1.0 - kf)).roundToInt().coerceIn(0, 255),
                    (255.0 * (1.0 - mf) * (1.0 - kf)).roundToInt().coerceIn(0, 255),
                    (255.0 * (1.0 - yf) * (1.0 - kf)).roundToInt().coerceIn(0, 255)
                )
            }
            null
        }.getOrNull()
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
