package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import com.caverock.androidsvg.SVG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lumalab.app.model.*
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ImportDocumentResult(
    val state: ProjectState?,
    val noticeMessage: String? = null,
    val errorMessage: String? = null
)

/**
 * Pure-Kotlin Universal Editable File Importer.
 * Runs strictly on Dispatchers.IO, bounded by DeviceTierManager RAM limits,
 * dispatching by extension AND magic bytes (so Android SAF application/octet-stream works reliably).
 */
object UniversalDocumentImporter {

    @Volatile
    var lastImportNotice: String? = null

    @Volatile
    var lastImportDiagnostic: String? = null

    private const val MAX_ZIP_ENTRY_BYTES = 32 * 1024 * 1024
    private const val MAX_PAGES_IMPORT = 40

    private fun safeMaxCanvasEdge(): Int =
        DeviceTierManager.maxWorkingProxyEdgePx.coerceIn(768, 2048)

    private fun fail(message: String, detail: Throwable? = null): ImportDocumentResult {
        val diag = if (detail != null) "$message\n\n${detail.stackTraceToString().take(2000)}" else message
        lastImportDiagnostic = diag
        PsdAiImporter.lastImportDiagnostic = diag
        return ImportDocumentResult(state = null, errorMessage = message)
    }

    suspend fun importFromUri(context: Context, uri: Uri, displayName: String? = null): ProjectState? =
        importResultFromUri(context, uri, displayName).state

    suspend fun importResultFromUri(
        context: Context,
        uri: Uri,
        displayName: String? = null
    ): ImportDocumentResult = withContext(Dispatchers.IO) {
        lastImportNotice = null
        lastImportDiagnostic = null
        val resolvedName = displayName?.takeIf { it.isNotBlank() }
            ?: runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                    null, null, null
                )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull()
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "Imported_Document"

        val ext = resolvedName.substringAfterLast('.', "").lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]"), "")
            .ifBlank { "bin" }
        val tmpFile = File(context.cacheDir, "udi_${UUID.randomUUID()}.$ext")
        try {
            context.contentResolver.openInputStream(uri)?.use { ins ->
                FileOutputStream(tmpFile).use { outs -> ins.copyTo(outs) }
            } ?: return@withContext fail("Cannot open selected file ($resolvedName).")
            if (!tmpFile.exists() || tmpFile.length() <= 0L) {
                return@withContext fail("Selected file is empty ($resolvedName).")
            }
            importResultFromFile(context, tmpFile, resolvedName)
        } catch (t: Throwable) {
            fail("Failed reading $resolvedName: ${t.message ?: t::class.java.simpleName}", t)
        } finally {
            tmpFile.delete()
        }
    }

    suspend fun importFromFile(
        context: Context,
        file: File,
        displayName: String? = null
    ): ProjectState? = importResultFromFile(context, file, displayName).state

    suspend fun importResultFromFile(
        context: Context,
        file: File,
        displayName: String? = null
    ): ImportDocumentResult = withContext(Dispatchers.IO) {
        lastImportNotice = null
        lastImportDiagnostic = null
        if (!file.exists()) return@withContext fail("File not found: ${file.name}")

        if (file.isDirectory) {
            val dirState = parseDirectoryProject(context, file)
            return@withContext if (dirState != null) {
                ImportDocumentResult(dirState)
            } else {
                fail("Folder does not contain a valid LumaLab or PixelLab project.")
            }
        }
        if (file.length() <= 0L) return@withContext fail("File is empty: ${file.name}")

        val rawName = displayName?.takeIf { it.isNotBlank() } ?: file.name
        val baseTitle = rawName.substringBeforeLast('.').ifBlank { "Imported Project" }
        val ext = rawName.substringAfterLast('.', "").lowercase(Locale.US)

        val sniff = ByteArray(4096)
        val nRead = runCatching { file.inputStream().use { it.read(sniff) } }.getOrElse {
            return@withContext fail("Permission error reading ${file.name}: ${it.message}", it)
        }
        if (nRead <= 0) return@withContext fail("Cannot read header of ${file.name}.")

        val headAscii = String(sniff, 0, minOf(nRead, 1024), Charsets.ISO_8859_1)
        val trimmedAscii = headAscii.trimStart('\uFEFF', ' ', '\t', '\r', '\n')

        val isOle2 = nRead >= 8 &&
            sniff[0] == 0xD0.toByte() && sniff[1] == 0xCF.toByte() &&
            sniff[2] == 0x11.toByte() && sniff[3] == 0xE0.toByte() &&
            sniff[4] == 0xA1.toByte() && sniff[5] == 0xB1.toByte() &&
            sniff[6] == 0x1A.toByte() && sniff[7] == 0xE1.toByte()

        if (isOle2) {
            return@withContext when (ext) {
                "ppt" -> fail("Legacy binary .ppt format is not editable on device. Re-save as .pptx in PowerPoint or Google Slides and import.")
                "doc" -> fail("Legacy binary .doc format is not supported. Re-save as .docx in Word or Google Docs and import.")
                else -> fail("Legacy Microsoft Office binary format is not supported. Re-save as .docx or .pptx and import.")
            }
        }

        // 1. Photoshop (.psd / .psb)
        if (headAscii.startsWith("8BPS") || ext == "psd" || ext == "psb") {
            val st = PsdAiImporter.importFromFile(context, file, rawName)
            return@withContext if (st != null) {
                ImportDocumentResult(st.copy(projectName = st.projectName.ifBlank { baseTitle }))
            } else {
                fail(PsdAiImporter.lastImportDiagnostic ?: "Could not parse Photoshop file ($rawName).")
            }
        }

        // 2. ZIP Containers (.llp, .luma, .plp, .pst, .pptx, .ppsx, .potx, .odp, .docx, .cdr)
        val isZip = nRead >= 4 && sniff[0] == 'P'.code.toByte() && sniff[1] == 'K'.code.toByte() &&
            ((sniff[2] == 3.toByte() && sniff[3] == 4.toByte()) || (sniff[2] == 5.toByte() && sniff[3] == 6.toByte()))
        if (isZip) {
            return@withContext dispatchZipContainer(context, file, rawName, baseTitle, ext)
        }

        // 3. PDF & Adobe Illustrator (.pdf / .ai)
        if (headAscii.startsWith("%PDF-") || ext == "pdf" || ext == "ai") {
            if (headAscii.contains("%PDF-")) {
                val st = PsdAiImporter.parseAiPdfWithLayers(context, file, baseTitle)
                return@withContext if (st != null) {
                    ImportDocumentResult(st)
                } else {
                    fail("Could not render pages from ${if (ext == "ai") "Illustrator" else "PDF"} file ($rawName).")
                }
            }
            if (ext == "ai") {
                if (trimmedAscii.startsWith("%!PS-Adobe")) {
                    val psState = SvgEpsImporter.parseEpsOrPostScriptFile(context, file, baseTitle)
                    if (psState != null) return@withContext ImportDocumentResult(psState)
                }
                return@withContext fail("This .ai file was saved without PDF compatibility. Re-save in Illustrator with 'Create PDF Compatible File' enabled.")
            }
            return@withContext fail("Invalid or corrupted PDF file ($rawName).")
        }

        // 4. SVG
        if (trimmedAscii.startsWith("<svg", true) ||
            (trimmedAscii.startsWith("<?xml", true) && headAscii.contains("<svg", true)) ||
            ext == "svg"
        ) {
            val st = parseSvgHybrid(context, file, baseTitle)
            return@withContext if (st != null) {
                ImportDocumentResult(st)
            } else {
                fail("Invalid or unsupported SVG file ($rawName).")
            }
        }

        // 5. EPS / PostScript
        val isDosEps = nRead >= 4 &&
            sniff[0] == 0xC5.toByte() && sniff[1] == 0xD0.toByte() &&
            sniff[2] == 0xD3.toByte() && sniff[3] == 0xC6.toByte()
        if (isDosEps || trimmedAscii.startsWith("%!PS-Adobe") || ext == "eps") {
            return@withContext parseEpsSmart(context, file, baseTitle)
        }

        // 6. CorelDRAW RIFF (.cdr)
        val isRiffCdr = nRead >= 12 &&
            sniff[0] == 'R'.code.toByte() && sniff[1] == 'I'.code.toByte() &&
            sniff[2] == 'F'.code.toByte() && sniff[3] == 'F'.code.toByte()
        if (isRiffCdr || ext == "cdr") {
            return@withContext parseCdrFile(context, file, baseTitle)
        }

        // 7. Legacy JSON projects (.luma / .lb / .plp / .plab)
        if (trimmedAscii.startsWith("{") || ext in setOf("llp", "luma", "lb", "lumalab", "plp", "pst", "plab")) {
            val bytes = if (file.length() <= 64L * 1024L * 1024L) file.readBytes() else null
            if (bytes != null) {
                val llpState = ProjectSerializer.parseLlpOrLumaBytesToState(context, bytes, rawName)
                if (llpState != null) {
                    return@withContext ImportDocumentResult(llpState.copy(projectName = llpState.projectName.ifBlank { baseTitle }))
                }
                val plpState = ProjectSerializer.parsePlpBytesToState(context, bytes, rawName, file.parentFile)
                if (plpState != null) {
                    return@withContext ImportDocumentResult(plpState.copy(projectName = plpState.projectName.ifBlank { baseTitle }))
                }
            }
            return@withContext fail("Invalid or corrupted project file ($rawName).")
        }

        // 8. RTF
        if (trimmedAscii.startsWith("{\\rtf", true) || ext == "rtf") {
            return@withContext parseRtfFile(context, file, baseTitle)
        }

        // 9. High-end & standard raster photo formats (.heic, .heif, .tiff, .tif, .webp, .png, .jpg, .bmp, .gif)
        if (isRasterHeader(sniff, nRead) || ext in setOf("heic", "heif", "tiff", "tif", "webp", "png", "jpg", "jpeg", "bmp", "gif")) {
            return@withContext parseRasterPhotoFile(context, file, baseTitle)
        }

        // 10. Plain Text (.txt)
        if (ext == "txt" || looksLikePlainText(sniff, nRead)) {
            return@withContext parseTxtFile(context, file, baseTitle)
        }

        fail("Unsupported file format: $rawName")
    }

    private suspend fun parseDirectoryProject(context: Context, dir: File): ProjectState? {
        val projJson = File(dir, "project.json").takeIf { it.isFile && it.length() > 0L }
            ?: File(dir, "lumalab_ext.json").takeIf { it.isFile && it.length() > 0L }
            ?: File(dir, "lumalab.json").takeIf { it.isFile && it.length() > 0L }
        if (projJson != null) {
            val st = runCatching {
                ProjectSerializer.fromJson(org.json.JSONObject(projJson.readText().trim().removePrefix("\uFEFF")))
            }.getOrNull()
            if (st != null) {
                return ProjectSerializer.mapProjectMediaPaths(st) { p ->
                    ProjectSerializer.resolveMediaPathMultiStrategy(context, p, listOf(dir))
                }.copy(projectName = st.projectName.ifBlank { dir.name })
            }
        }
        val plab = File(dir, "data.plab").takeIf { it.isFile && it.length() > 0L } ?: return null
        return BundledAssetManager.plabPresetToProjectState(
            context,
            PlabPreset(dir.name, dir.name, File(dir, "thumb").takeIf { it.exists() }?.absolutePath, plab.readText()),
            dir
        ).copy(projectName = dir.name)
    }

    private suspend fun dispatchZipContainer(
        context: Context,
        file: File,
        rawName: String,
        baseTitle: String,
        ext: String
    ): ImportDocumentResult {
        val entryNames = listZipEntryNames(file)
        val hasLlp = entryNames.any {
            it.equals("project.json", true) || it.equals("lumalab.json", true) || it.equals("lumalab_ext.json", true)
        }
        val hasPlp = entryNames.any {
            it.equals("data.plab", true) || it.equals("preset.plp", true) || it.equals("text.plp", true)
        }
        val hasPptx = entryNames.any { it.equals("ppt/presentation.xml", true) || it.startsWith("ppt/slides/", true) }
        val hasDocx = entryNames.any { it.equals("word/document.xml", true) }
        val hasOdp = entryNames.any { it.equals("content.xml", true) } &&
            (ext == "odp" || entryNames.any { it.startsWith("Pictures/", true) } || readZipEntryText(file, "mimetype")?.contains("presentation", true) == true)
        val hasCdr = ext == "cdr" || entryNames.any {
            it.contains("riffData.cdr", true) || it.contains("content/root.dat", true)
        }

        return when {
            hasLlp || ext in setOf("llp", "luma", "lb", "lumalab") -> {
                val st = ProjectSerializer.parseLlpOrLumaFileToState(context, file, rawName)
                if (st != null) ImportDocumentResult(st.copy(projectName = st.projectName.ifBlank { baseTitle }))
                else fail("Could not unpack LumaLab project ($rawName).")
            }
            hasPlp || ext in setOf("plp", "pst") -> {
                val bytes = if (file.length() <= 64L * 1024L * 1024L) file.readBytes() else return fail("PLP archive too large.")
                val st = ProjectSerializer.parsePlpBytesToState(context, bytes, rawName, file.parentFile)
                if (st != null) ImportDocumentResult(st.copy(projectName = st.projectName.ifBlank { baseTitle }))
                else fail(PsdAiImporter.lastImportDiagnostic ?: "Invalid or corrupted PLP archive ($rawName).")
            }
            hasPptx || ext in setOf("pptx", "ppsx", "potx") -> parsePptxFile(context, file, baseTitle)
            hasDocx || ext == "docx" -> parseDocxFile(context, file, baseTitle)
            hasOdp || ext == "odp" -> parseOdpFile(context, file, baseTitle)
            hasCdr -> parseCdrFile(context, file, baseTitle)
            else -> fail("Unrecognized ZIP document archive ($rawName).")
        }
    }

    // =========================================================================
    // 1. POWERPOINT (.PPTX / .PPSX / .POTX) IMPORTER
    // =========================================================================

    private suspend fun parsePptxFile(context: Context, file: File, projectName: String): ImportDocumentResult {
        return runCatching {
            val projAssetsDir = createPersistentProjectAssetDir(context)
            val savedMediaMap = HashMap<String, String>()
            val themeColors = HashMap<String, Int>()

            ZipFile(file).use { zf ->
                val presXml = readZipEntryStream(zf, "ppt/presentation.xml")?.use { parseXmlPullTree(it) }
                    ?: return fail("Missing ppt/presentation.xml in $projectName.")

                val sldSz = presXml.findFirst("sldSz")
                val slideW = sldSz?.attr("cx")?.toLongOrNull()?.coerceAtLeast(1000L) ?: 12192000L
                val slideH = sldSz?.attr("cy")?.toLongOrNull()?.coerceAtLeast(1000L) ?: 6858000L

                val maxEdge = safeMaxCanvasEdge()
                val aspect = (slideW.toFloat() / slideH.toFloat()).coerceIn(0.2f, 5f)
                val canvasW: Int
                val canvasH: Int
                if (aspect >= 1f) {
                    canvasW = maxEdge
                    canvasH = (maxEdge / aspect).roundToInt().coerceAtLeast(120)
                } else {
                    canvasH = maxEdge
                    canvasW = (maxEdge * aspect).roundToInt().coerceAtLeast(120)
                }
                val sx = canvasW.toFloat() / slideW.toFloat()
                val sy = canvasH.toFloat() / slideH.toFloat()
                // 1 pt = 12700 EMUs
                val ptScale = 12700f * minOf(sx, sy)

                // Parse theme colors
                zf.entries().asSequence()
                    .firstOrNull { !it.isDirectory && it.name.startsWith("ppt/theme/theme") && it.name.endsWith(".xml") }
                    ?.let { themeEntry ->
                        zf.getInputStream(themeEntry).use { parseXmlPullTree(it) }?.let { themeTree ->
                            parsePptxThemeColors(themeTree, themeColors)
                        }
                    }

                val presRels = readZipRelsMap(zf, "ppt/_rels/presentation.xml.rels", "ppt")
                val slidePaths = ArrayList<String>()
                presXml.findFirst("sldIdLst")?.children("sldId")?.forEach { sid ->
                    val rId = sid.attr("id")
                    val target = presRels[rId]
                    if (!target.isNullOrBlank() && zf.getEntry(target) != null) {
                        slidePaths.add(target)
                    }
                }
                if (slidePaths.isEmpty()) {
                    zf.entries().asSequence()
                        .filter { !it.isDirectory && Regex("""ppt/slides/slide\d+\.xml""").matches(it.name) }
                        .sortedBy { Regex("""(\d+)""").find(it.name)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }
                        .forEach { slidePaths.add(it.name) }
                }
                if (slidePaths.isEmpty()) return fail("No slides found in PowerPoint file.")

                fun copyMedia(zipPath: String): String? {
                    savedMediaMap[zipPath]?.let { return it }
                    val entry = zf.getEntry(zipPath) ?: return null
                    if (entry.size > MAX_ZIP_ENTRY_BYTES) return null
                    val raw = zf.getInputStream(entry).use { it.readBytes() }
                    val outPath = persistImageBytes(raw, projAssetsDir, zipPath.substringAfterLast('/')) ?: return null
                    savedMediaMap[zipPath] = outPath
                    return outPath
                }

                val pages = ArrayList<PageState>(minOf(slidePaths.size, MAX_PAGES_IMPORT))
                for ((sIdx, slidePath) in slidePaths.take(MAX_PAGES_IMPORT).withIndex()) {
                    val slideTree = readZipEntryStream(zf, slidePath)?.use { parseXmlPullTree(it) } ?: continue
                    val relsPath = slidePath.substringBeforeLast('/') + "/_rels/" + slidePath.substringAfterLast('/') + ".rels"
                    val slideRels = readZipRelsMap(zf, relsPath, slidePath.substringBeforeLast('/'))

                    // Slide background (with layout/master fallback)
                    var slideBg: CanvasBackground = parsePptxBackground(slideTree, slideRels, themeColors, ::copyMedia)
                        ?: CanvasBackground.SolidColor(Color.WHITE)
                    if (slideBg is CanvasBackground.SolidColor && slideBg.color == Color.WHITE) {
                        val layoutPath = slideRels.values.firstOrNull { it.contains("slideLayouts/") }
                        if (layoutPath != null) {
                            val lRelsPath = layoutPath.substringBeforeLast('/') + "/_rels/" + layoutPath.substringAfterLast('/') + ".rels"
                            val lRels = readZipRelsMap(zf, lRelsPath, layoutPath.substringBeforeLast('/'))
                            readZipEntryStream(zf, layoutPath)?.use { parseXmlPullTree(it) }?.let { lTree ->
                                parsePptxBackground(lTree, lRels, themeColors, ::copyMedia)?.let { slideBg = it }
                            }
                        }
                    }

                    val layers = ArrayList<CanvasLayer>()
                    val spTree = slideTree.findFirst("cSld")?.findFirst("spTree")
                    if (spTree != null) {
                        parsePptxShapeTree(
                            container = spTree,
                            rels = slideRels,
                            themeColors = themeColors,
                            context = context,
                            offsetX = 0f,
                            offsetY = 0f,
                            scaleX = sx,
                            scaleY = sy,
                            ptScale = ptScale,
                            canvasW = canvasW,
                            canvasH = canvasH,
                            copyMedia = ::copyMedia,
                            outLayers = layers
                        )
                    }

                    pages.add(
                        PageState(
                            name = "Slide ${sIdx + 1}",
                            canvasWidth = canvasW,
                            canvasHeight = canvasH,
                            background = slideBg,
                            layers = layers,
                            selectedLayerId = layers.lastOrNull()?.id
                        )
                    )
                }

                if (pages.isEmpty()) return fail("No readable slides in PowerPoint file.")
                val first = pages.first()
                ImportDocumentResult(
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
                )
            }
        }.getOrElse { fail("Failed parsing PowerPoint (.pptx): ${it.message}", it) }
    }

    private fun parsePptxThemeColors(themeTree: XNode, out: MutableMap<String, Int>) {
        val clrScheme = themeTree.findFirst("clrScheme") ?: return
        for (c in clrScheme.children) {
            val key = c.name.lowercase(Locale.US)
            val srgb = c.findFirst("srgbClr")?.attr("val")
                ?: c.findFirst("sysClr")?.attr("lastClr")
                ?: c.findFirst("sysClr")?.attr("val")
            if (!srgb.isNullOrBlank()) {
                parseHexColor(srgb)?.let { out[key] = it }
            }
        }
        out["tx1"] = out["dk1"] ?: Color.BLACK
        out["bg1"] = out["lt1"] ?: Color.WHITE
        out["tx2"] = out["dk2"] ?: Color.DKGRAY
        out["bg2"] = out["lt2"] ?: Color.LTGRAY
    }

    private fun resolvePptxColor(node: XNode?, themeColors: Map<String, Int>): Int? {
        if (node == null) return null
        val srgb = node.findFirst("srgbClr")
        if (srgb != null) {
            val base = parseHexColor(srgb.attr("val")) ?: return null
            val alpha = srgb.findFirst("alpha")?.attr("val")?.toIntOrNull()
            return if (alpha != null) applyColorAlpha(base, alpha / 100000f) else base
        }
        val scheme = node.findFirst("schemeClr")
        if (scheme != null) {
            val key = scheme.attr("val").lowercase(Locale.US)
            val base = themeColors[key] ?: when (key) {
                "lt1", "bg1" -> Color.WHITE
                "dk1", "tx1" -> Color.BLACK
                else -> 0xFF2680EB.toInt()
            }
            val alpha = scheme.findFirst("alpha")?.attr("val")?.toIntOrNull()
            return if (alpha != null) applyColorAlpha(base, alpha / 100000f) else base
        }
        return null
    }

    private fun parsePptxBackground(
        slideTree: XNode,
        rels: Map<String, String>,
        themeColors: Map<String, Int>,
        copyMedia: (String) -> String?
    ): CanvasBackground? {
        val bgPr = slideTree.findFirst("cSld")?.findFirst("bg")?.findFirst("bgPr") ?: return null
        bgPr.findFirst("blipFill")?.findFirst("blip")?.attr("embed")?.let { rId ->
            val path = rels[rId]?.let(copyMedia)
            if (path != null) return CanvasBackground.Image(path)
        }
        bgPr.findFirst("gradFill")?.let { gf ->
            val stops = gf.findFirst("gsLst")?.children("gs")?.mapNotNull { gs ->
                val pos = (gs.attr("pos").toFloatOrNull() ?: 0f) / 100000f
                val col = resolvePptxColor(gs, themeColors) ?: return@mapNotNull null
                GradientStop(pos.coerceIn(0f, 1f), col)
            }.orEmpty()
            if (stops.size >= 2) {
                val angle = (gf.findFirst("lin")?.attr("ang")?.toFloatOrNull() ?: 5400000f) / 60000f
                return CanvasBackground.Gradient(
                    GradientConfig(
                        startColor = stops.first().color,
                        endColor = stops.last().color,
                        angleDegrees = angle,
                        stops = stops
                    )
                )
            }
        }
        bgPr.findFirst("solidFill")?.let { sf ->
            resolvePptxColor(sf, themeColors)?.let { return CanvasBackground.SolidColor(it) }
        }
        return null
    }

    private fun parsePptxShapeTree(
        container: XNode,
        rels: Map<String, String>,
        themeColors: Map<String, Int>,
        context: Context,
        offsetX: Float,
        offsetY: Float,
        scaleX: Float,
        scaleY: Float,
        ptScale: Float,
        canvasW: Int,
        canvasH: Int,
        copyMedia: (String) -> String?,
        outLayers: MutableList<CanvasLayer>
    ) {
        for (child in container.children) {
            when (child.name) {
                "grpSp" -> {
                    val xfrm = child.findFirst("grpSpPr")?.findFirst("xfrm")
                    val off = xfrm?.findFirst("off")
                    val ext = xfrm?.findFirst("ext")
                    val chOff = xfrm?.findFirst("chOff")
                    val chExt = xfrm?.findFirst("chExt")
                    val gx = off?.attr("x")?.toFloatOrNull() ?: 0f
                    val gy = off?.attr("y")?.toFloatOrNull() ?: 0f
                    val gw = ext?.attr("cx")?.toFloatOrNull()?.takeIf { it > 0f } ?: 1f
                    val gh = ext?.attr("cy")?.toFloatOrNull()?.takeIf { it > 0f } ?: 1f
                    val cx0 = chOff?.attr("x")?.toFloatOrNull() ?: 0f
                    val cy0 = chOff?.attr("y")?.toFloatOrNull() ?: 0f
                    val cw0 = chExt?.attr("cx")?.toFloatOrNull()?.takeIf { it > 0f } ?: gw
                    val ch0 = chExt?.attr("cy")?.toFloatOrNull()?.takeIf { it > 0f } ?: gh

                    val childScaleX = scaleX * (gw / cw0)
                    val childScaleY = scaleY * (gh / ch0)
                    val childOffX = offsetX + gx * scaleX - cx0 * childScaleX
                    val childOffY = offsetY + gy * scaleY - cy0 * childScaleY
                    parsePptxShapeTree(
                        child, rels, themeColors, context,
                        childOffX, childOffY, childScaleX, childScaleY, ptScale,
                        canvasW, canvasH, copyMedia, outLayers
                    )
                }
                "pic" -> {
                    val spPr = child.findFirst("spPr")
                    val xfrm = spPr?.findFirst("xfrm") ?: continue
                    val (cx, cy, wPx, hPx, rot) = mapXfrm(xfrm, offsetX, offsetY, scaleX, scaleY)
                    if (wPx < 2f || hPx < 2f) continue
                    val rId = child.findFirst("blipFill")?.findFirst("blip")?.attr("embed") ?: continue
                    val mediaZipPath = rels[rId] ?: continue
                    val savedPath = copyMedia(mediaZipPath) ?: continue
                    val name = child.findFirst("nvPicPr")?.findFirst("cNvPr")?.attr("name")?.ifBlank { "Image" } ?: "Image"
                    outLayers.add(
                        ImageLayer(
                            name = name,
                            x = cx,
                            y = cy,
                            width = wPx,
                            height = hPx,
                            rotation = rot,
                            imagePath = savedPath
                        )
                    )
                }
                "sp" -> {
                    val spPr = child.findFirst("spPr")
                    val xfrm = spPr?.findFirst("xfrm")
                    val phType = child.findFirst("nvSpPr")?.findFirst("nvPr")?.findFirst("ph")?.attr("type").orEmpty()
                    val (cx, cy, wPx, hPx, rot) = if (xfrm != null) {
                        mapXfrm(xfrm, offsetX, offsetY, scaleX, scaleY)
                    } else {
                        val fallbackY = when (phType.lowercase(Locale.US)) {
                            "title", "ctrtitle" -> canvasH * 0.18f
                            "ftr", "sldnum", "dt" -> canvasH * 0.90f
                            else -> canvasH * 0.54f
                        }
                        XfrmRect(canvasW / 2f, fallbackY, canvasW * 0.78f, canvasH * 0.22f, 0f)
                    }
                    val spName = child.findFirst("nvSpPr")?.findFirst("cNvPr")?.attr("name")?.ifBlank { "Shape" } ?: "Shape"

                    val hasNoFill = spPr?.findFirst("noFill") != null
                    val fillCol = if (hasNoFill) null else {
                        spPr?.findFirst("solidFill")?.let { resolvePptxColor(it, themeColors) }
                            ?: spPr?.findFirst("gradFill")?.findFirst("gsLst")?.children("gs")?.firstOrNull()?.let { resolvePptxColor(it, themeColors) }
                    }
                    val ln = spPr?.findFirst("ln")
                    val strokeCol = if (ln?.findFirst("noFill") != null) null else ln?.findFirst("solidFill")?.let { resolvePptxColor(it, themeColors) }
                    val strokeW = ((ln?.attr("w")?.toFloatOrNull() ?: 12700f) * minOf(scaleX, scaleY)).coerceIn(1f, 24f)

                    if (fillCol != null || strokeCol != null) {
                        val prst = spPr?.findFirst("prstGeom")?.attr("prst").orEmpty()
                        val shapeType = mapPptxPresetGeom(prst)
                        if (wPx >= 4f && hPx >= 4f) {
                            outLayers.add(
                                ShapeLayer(
                                    name = spName,
                                    x = cx,
                                    y = cy,
                                    width = wPx,
                                    height = hPx,
                                    rotation = rot,
                                    shapeType = shapeType,
                                    fillColor = fillCol ?: 0x00000000,
                                    cornerRadius = if (shapeType == ShapeType.ROUNDED_RECT) minOf(wPx, hPx) * 0.14f else 0f,
                                    stroke = if (strokeCol != null) StrokeConfig(enabled = true, color = strokeCol, width = strokeW) else StrokeConfig()
                                )
                            )
                        }
                    }

                    val txBody = child.findFirst("txBody")
                    if (txBody != null) {
                        extractPptxTextLayer(
                            txBody = txBody,
                            name = spName,
                            cx = cx,
                            cy = cy,
                            boxW = maxOf(wPx, 64f),
                            boxH = maxOf(hPx, 28f),
                            rot = rot,
                            ptScale = ptScale,
                            themeColors = themeColors,
                            context = context
                        )?.let { outLayers.add(it) }
                    }
                }
                "graphicFrame" -> {
                    val xfrm = child.findFirst("xfrm")
                    val tbl = child.findFirst("graphic")?.findFirst("graphicData")?.findFirst("tbl")
                    if (xfrm != null && tbl != null) {
                        val (cx, cy, wPx, hPx, _) = mapXfrm(xfrm, offsetX, offsetY, scaleX, scaleY)
                        parsePptxTable(
                            tbl = tbl,
                            left = cx - wPx / 2f,
                            top = cy - hPx / 2f,
                            totalW = wPx,
                            totalH = hPx,
                            ptScale = ptScale,
                            themeColors = themeColors,
                            context = context,
                            outLayers = outLayers
                        )
                    }
                }
            }
        }
    }

    private fun parsePptxTable(
        tbl: XNode,
        left: Float,
        top: Float,
        totalW: Float,
        totalH: Float,
        ptScale: Float,
        themeColors: Map<String, Int>,
        context: Context,
        outLayers: MutableList<CanvasLayer>
    ) {
        val gridCols = tbl.findFirst("tblGrid")?.children("gridCol")?.map {
            it.attr("w").toFloatOrNull()?.coerceAtLeast(1f) ?: 1f
        }.orEmpty()
        val rows = tbl.children("tr")
        if (rows.isEmpty()) return

        val totalGridW = gridCols.sum().takeIf { it > 0f } ?: 1f
        val rowHeightsRaw = rows.map { it.attr("h").toFloatOrNull()?.coerceAtLeast(1f) ?: 1f }
        val totalGridH = rowHeightsRaw.sum().takeIf { it > 0f } ?: 1f

        var curY = top
        rows.forEachIndexed { rIdx, tr ->
            val rh = totalH * (rowHeightsRaw[rIdx] / totalGridH)
            val cells = tr.children("tc")
            var curX = left
            cells.forEachIndexed { cIdx, tc ->
                val cw = if (cIdx < gridCols.size) {
                    totalW * (gridCols[cIdx] / totalGridW)
                } else {
                    totalW / cells.size.coerceAtLeast(1)
                }
                val cellBg = tc.findFirst("tcPr")?.findFirst("solidFill")?.let { resolvePptxColor(it, themeColors) }
                if (cellBg != null && cw > 4f && rh > 4f) {
                    outLayers.add(
                        ShapeLayer(
                            name = "Cell ${rIdx + 1}:${cIdx + 1}",
                            x = curX + cw / 2f,
                            y = curY + rh / 2f,
                            width = cw,
                            height = rh,
                            shapeType = ShapeType.RECTANGLE,
                            fillColor = cellBg,
                            stroke = StrokeConfig(enabled = true, color = 0x44000000, width = 1f)
                        )
                    )
                }
                tc.findFirst("txBody")?.let { txBody ->
                    extractPptxTextLayer(
                        txBody = txBody,
                        name = "Cell ${rIdx + 1}:${cIdx + 1}",
                        cx = curX + cw / 2f,
                        cy = curY + rh / 2f,
                        boxW = (cw - 8f).coerceAtLeast(32f),
                        boxH = (rh - 4f).coerceAtLeast(20f),
                        rot = 0f,
                        ptScale = ptScale,
                        themeColors = themeColors,
                        context = context
                    )?.let { outLayers.add(it) }
                }
                curX += cw
            }
            curY += rh
        }
    }

    private fun extractPptxTextLayer(
        txBody: XNode,
        name: String,
        cx: Float,
        cy: Float,
        boxW: Float,
        boxH: Float,
        rot: Float,
        ptScale: Float,
        themeColors: Map<String, Int>,
        context: Context
    ): TextLayer? {
        val paragraphs = txBody.children("p")
        if (paragraphs.isEmpty()) return null
        val sb = StringBuilder()
        var domSizePt = 0f
        var domColor: Int? = null
        var domBold = false
        var domItalic = false
        var domUnderline = false
        var domFont: String? = null
        var align = TextAlignMode.LEFT

        paragraphs.forEachIndexed { pIdx, p ->
            if (pIdx > 0) sb.append('\n')
            if (pIdx == 0) {
                align = when (p.findFirst("pPr")?.attr("algn")?.lowercase(Locale.US)) {
                    "ctr" -> TextAlignMode.CENTER
                    "r" -> TextAlignMode.RIGHT
                    "just" -> TextAlignMode.JUSTIFY
                    else -> TextAlignMode.LEFT
                }
            }
            val defRPr = p.findFirst("pPr")?.findFirst("defRPr")
            for (child in p.children) {
                when (child.name) {
                    "r", "fld" -> {
                        val rPr = child.findFirst("rPr") ?: defRPr
                        val txt = child.findFirst("t")?.text.orEmpty()
                        if (txt.isNotEmpty()) {
                            sb.append(txt)
                            if (domSizePt <= 0f) {
                                domSizePt = ((rPr?.attr("sz")?.toFloatOrNull() ?: 1800f) / 100f).coerceIn(6f, 220f)
                            }
                            if (domColor == null) {
                                domColor = rPr?.findFirst("solidFill")?.let { resolvePptxColor(it, themeColors) }
                            }
                            if (rPr != null) {
                                if (rPr.attr("b") == "1" || rPr.attr("b") == "true") domBold = true
                                if (rPr.attr("i") == "1" || rPr.attr("i") == "true") domItalic = true
                                val uAttr = rPr.attr("u")
                                if (uAttr.isNotBlank() && uAttr != "none") domUnderline = true
                                if (domFont == null) {
                                    domFont = rPr.findFirst("latin")?.attr("typeface")?.takeIf { !it.startsWith("+") }
                                }
                            }
                        }
                    }
                    "br" -> sb.append('\n')
                }
            }
        }

        val fullText = sb.toString().trim()
        if (fullText.isEmpty()) return null
        val fsPx = ((if (domSizePt > 0f) domSizePt else 18f) * ptScale).coerceIn(12f, 360f)
        val fontKey = FontManager.resolveFontKeyFuzzy(context, domFont) ?: if (domBold) "system:sans-bold" else "system:sans"
        val base = TextLayer(
            name = name.take(24),
            x = cx,
            y = cy,
            width = boxW.coerceAtLeast(48f),
            height = boxH.coerceAtLeast(fsPx * 1.3f),
            rotation = rot,
            text = fullText,
            fontKey = fontKey,
            fontSize = fsPx,
            color = domColor ?: Color.BLACK,
            isBold = domBold,
            isItalic = domItalic,
            isUnderline = domUnderline,
            alignment = align
        )
        return base.copy(height = maxOf(boxH, CanvasRenderer.measureTextLayerHeight(base)))
    }

    private data class XfrmRect(val cx: Float, val cy: Float, val w: Float, val h: Float, val rot: Float)

    private fun mapXfrm(xfrm: XNode, offX: Float, offY: Float, sx: Float, sy: Float): XfrmRect {
        val off = xfrm.findFirst("off")
        val ext = xfrm.findFirst("ext")
        val x = offX + (off?.attr("x")?.toFloatOrNull() ?: 0f) * sx
        val y = offY + (off?.attr("y")?.toFloatOrNull() ?: 0f) * sy
        val w = (ext?.attr("cx")?.toFloatOrNull() ?: 0f) * sx
        val h = (ext?.attr("cy")?.toFloatOrNull() ?: 0f) * sy
        val rot = (xfrm.attr("rot").toFloatOrNull() ?: 0f) / 60000f
        return XfrmRect(x + w / 2f, y + h / 2f, w.coerceAtLeast(1f), h.coerceAtLeast(1f), rot)
    }

    private fun mapPptxPresetGeom(prst: String): ShapeType = when (prst) {
        "roundRect", "snip1Rect", "snip2SameRect", "round1Rect", "round2SameRect" -> ShapeType.ROUNDED_RECT
        "ellipse", "oval", "donut" -> ShapeType.CIRCLE
        "triangle", "isoscelesTriangle" -> ShapeType.TRIANGLE
        "rtTriangle" -> ShapeType.RIGHT_TRIANGLE
        "diamond" -> ShapeType.DIAMOND
        "pentagon", "homePlate" -> ShapeType.PENTAGON
        "hexagon" -> ShapeType.HEXAGON
        "octagon" -> ShapeType.OCTAGON
        "trapezoid" -> ShapeType.TRAPEZOID
        "parallelogram" -> ShapeType.PARALLELOGRAM
        "star4", "star5" -> ShapeType.STAR
        "star6" -> ShapeType.STAR_6
        "star8", "star10", "star12", "star16", "star24", "star32" -> ShapeType.STARBURST
        "heart" -> ShapeType.HEART
        "plus", "mathPlus" -> ShapeType.CROSS
        "rightArrow", "leftArrow", "upArrow", "downArrow" -> ShapeType.ARROW
        "leftRightArrow", "upDownArrow" -> ShapeType.DOUBLE_ARROW
        "wedgeRectCallout", "wedgeRoundRectCallout", "wedgeEllipseCallout", "cloudCallout" -> ShapeType.SPEECH_BUBBLE
        "moon" -> ShapeType.CRESCENT
        "blockArc" -> ShapeType.ARCH
        else -> ShapeType.RECTANGLE
    }

    // =========================================================================
    // 2. OPENDOCUMENT PRESENTATION (.ODP) IMPORTER
    // =========================================================================

    private suspend fun parseOdpFile(context: Context, file: File, projectName: String): ImportDocumentResult {
        return runCatching {
            val projAssetsDir = createPersistentProjectAssetDir(context)
            val savedMedia = HashMap<String, String>()

            ZipFile(file).use { zf ->
                val contentTree = readZipEntryStream(zf, "content.xml")?.use { parseXmlPullTree(it) }
                    ?: return fail("Missing content.xml in .odp archive.")
                val stylesTree = readZipEntryStream(zf, "styles.xml")?.use { parseXmlPullTree(it) }

                var pageWIn = 11.0f // ~28cm default presentation
                var pageHIn = 6.1875f
                stylesTree?.findFirst("automatic-styles")?.children("page-layout")?.firstOrNull()
                    ?.findFirst("page-layout-properties")?.let { pl ->
                        parseOdpInches(pl.attr("page-width"))?.let { pageWIn = it }
                        parseOdpInches(pl.attr("page-height"))?.let { pageHIn = it }
                    }

                val maxEdge = safeMaxCanvasEdge()
                val aspect = (pageWIn / pageHIn).coerceIn(0.2f, 5f)
                val canvasW: Int
                val canvasH: Int
                if (aspect >= 1f) {
                    canvasW = maxEdge
                    canvasH = (maxEdge / aspect).roundToInt().coerceAtLeast(120)
                } else {
                    canvasH = maxEdge
                    canvasW = (maxEdge * aspect).roundToInt().coerceAtLeast(120)
                }
                val sx = canvasW / pageWIn
                val sy = canvasH / pageHIn
                val ptScale = minOf(sx, sy) / 72f

                fun copyMedia(href: String): String? {
                    val clean = href.removePrefix("./").trimStart('/')
                    savedMedia[clean]?.let { return it }
                    val entry = zf.getEntry(clean) ?: return null
                    if (entry.size > MAX_ZIP_ENTRY_BYTES) return null
                    val raw = zf.getInputStream(entry).use { it.readBytes() }
                    val outPath = persistImageBytes(raw, projAssetsDir, clean.substringAfterLast('/')) ?: return null
                    savedMedia[clean] = outPath
                    return outPath
                }

                val rawPages = contentTree.findFirst("body")?.findFirst("presentation")?.children("page").orEmpty()
                if (rawPages.isEmpty()) return fail("No slides found in .odp file.")

                val pages = ArrayList<PageState>(minOf(rawPages.size, MAX_PAGES_IMPORT))
                for ((idx, pageNode) in rawPages.take(MAX_PAGES_IMPORT).withIndex()) {
                    val layers = ArrayList<CanvasLayer>()
                    for (node in pageNode.children) {
                        val x = (parseOdpInches(node.attr("x")) ?: 0.5f) * sx
                        val y = (parseOdpInches(node.attr("y")) ?: 0.5f) * sy
                        val w = (parseOdpInches(node.attr("width")) ?: 4f) * sx
                        val h = (parseOdpInches(node.attr("height")) ?: 1.5f) * sy
                        val cx = x + w / 2f
                        val cy = y + h / 2f

                        when (node.name) {
                            "frame" -> {
                                val imgNode = node.findFirst("image")
                                val tbNode = node.findFirst("text-box")
                                if (imgNode != null) {
                                    val href = imgNode.attr("href")
                                    val assetPath = if (href.isNotBlank()) copyMedia(href) else null
                                    if (assetPath != null) {
                                        layers.add(
                                            ImageLayer(
                                                name = node.attr("name").ifBlank { "Image" },
                                                x = cx, y = cy,
                                                width = w.coerceAtLeast(8f), height = h.coerceAtLeast(8f),
                                                imagePath = assetPath
                                            )
                                        )
                                    }
                                }
                                if (tbNode != null) {
                                    val txt = tbNode.children("p").joinToString("\n") { it.collectText() }.trim()
                                    if (txt.isNotEmpty()) {
                                        val fsPx = (20f * ptScale).coerceIn(14f, 240f)
                                        val tl = TextLayer(
                                            name = txt.lineSequence().firstOrNull()?.take(20) ?: "Text",
                                            x = cx, y = cy,
                                            width = w.coerceAtLeast(64f),
                                            height = h.coerceAtLeast(fsPx * 1.3f),
                                            text = txt,
                                            fontSize = fsPx,
                                            color = Color.BLACK
                                        )
                                        layers.add(tl.copy(height = maxOf(h, CanvasRenderer.measureTextLayerHeight(tl))))
                                    }
                                }
                            }
                            "rect", "ellipse", "custom-shape" -> {
                                val shapeType = when (node.name) {
                                    "ellipse" -> ShapeType.CIRCLE
                                    else -> ShapeType.RECTANGLE
                                }
                                layers.add(
                                    ShapeLayer(
                                        name = node.attr("name").ifBlank { "Shape" },
                                        x = cx, y = cy,
                                        width = w.coerceAtLeast(8f), height = h.coerceAtLeast(8f),
                                        shapeType = shapeType,
                                        fillColor = 0xFF2680EB.toInt()
                                    )
                                )
                                val txt = node.children("p").joinToString("\n") { it.collectText() }.trim()
                                if (txt.isNotEmpty()) {
                                    val fsPx = (18f * ptScale).coerceIn(12f, 200f)
                                    val tl = TextLayer(
                                        name = txt.take(20),
                                        x = cx, y = cy,
                                        width = w.coerceAtLeast(48f), height = h.coerceAtLeast(fsPx * 1.3f),
                                        text = txt, fontSize = fsPx, color = Color.WHITE, alignment = TextAlignMode.CENTER
                                    )
                                    layers.add(tl)
                                }
                            }
                        }
                    }
                    pages.add(
                        PageState(
                            name = pageNode.attr("name").ifBlank { "Slide ${idx + 1}" },
                            canvasWidth = canvasW,
                            canvasHeight = canvasH,
                            background = CanvasBackground.SolidColor(Color.WHITE),
                            layers = layers,
                            selectedLayerId = layers.lastOrNull()?.id
                        )
                    )
                }
                val first = pages.first()
                ImportDocumentResult(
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
                )
            }
        }.getOrElse { fail("Failed parsing OpenDocument Presentation (.odp): ${it.message}", it) }
    }

    private fun parseOdpInches(raw: String): Float? {
        val s = raw.trim().lowercase(Locale.US)
        if (s.isEmpty()) return null
        return when {
            s.endsWith("cm") -> s.dropLast(2).toFloatOrNull()?.div(2.54f)
            s.endsWith("mm") -> s.dropLast(2).toFloatOrNull()?.div(25.4f)
            s.endsWith("in") -> s.dropLast(2).toFloatOrNull()
            s.endsWith("pt") -> s.dropLast(2).toFloatOrNull()?.div(72f)
            s.endsWith("px") -> s.dropLast(2).toFloatOrNull()?.div(96f)
            else -> s.toFloatOrNull()?.div(2.54f)
        }
    }

    // =========================================================================
    // 3. WORD DOCUMENT (.DOCX) IMPORTER
    // =========================================================================

    private data class DocxStyleDef(
        val fontSizePt: Float? = null,
        val color: Int? = null,
        val bold: Boolean? = null,
        val italic: Boolean? = null,
        val align: TextAlignMode? = null,
        val spaceAfterPt: Float? = null,
        val fontName: String? = null
    )

    private suspend fun parseDocxFile(context: Context, file: File, projectName: String): ImportDocumentResult {
        return runCatching {
            val projAssetsDir = createPersistentProjectAssetDir(context)
            val savedMedia = HashMap<String, String>()

            ZipFile(file).use { zf ->
                val docTree = readZipEntryStream(zf, "word/document.xml")?.use { parseXmlPullTree(it) }
                    ?: return fail("Missing word/document.xml in $projectName.")
                val rels = readZipRelsMap(zf, "word/_rels/document.xml.rels", "word")
                val stylesMap = readZipEntryStream(zf, "word/styles.xml")?.use { parseXmlPullTree(it) }
                    ?.let { parseDocxStyles(it) }.orEmpty()

                val body = docTree.findFirst("body") ?: return fail("Empty Word document body.")
                val sectPr = body.findFirst("sectPr")
                    ?: body.children("p").lastOrNull()?.findFirst("pPr")?.findFirst("sectPr")
                val pgSz = sectPr?.findFirst("pgSz")
                val pgMar = sectPr?.findFirst("pgMar")

                val pageWTwips = pgSz?.attr("w")?.toFloatOrNull()?.coerceAtLeast(1440f) ?: 11906f // A4
                val pageHTwips = pgSz?.attr("h")?.toFloatOrNull()?.coerceAtLeast(1440f) ?: 16838f
                val pageWPt = pageWTwips / 20f
                val pageHPt = pageHTwips / 20f

                val maxEdge = safeMaxCanvasEdge()
                val aspect = (pageWPt / pageHPt).coerceIn(0.25f, 4f)
                val canvasW: Int
                val canvasH: Int
                if (aspect >= 1f) {
                    canvasW = maxEdge
                    canvasH = (maxEdge / aspect).roundToInt().coerceAtLeast(120)
                } else {
                    canvasH = maxEdge
                    canvasW = (maxEdge * aspect).roundToInt().coerceAtLeast(120)
                }
                val ptScale = canvasW.toFloat() / pageWPt

                val marL = ((pgMar?.attr("left")?.toFloatOrNull() ?: 1440f) / 20f * ptScale).coerceIn(24f, canvasW * 0.25f)
                val marR = ((pgMar?.attr("right")?.toFloatOrNull() ?: 1440f) / 20f * ptScale).coerceIn(24f, canvasW * 0.25f)
                val marT = ((pgMar?.attr("top")?.toFloatOrNull() ?: 1440f) / 20f * ptScale).coerceIn(24f, canvasH * 0.25f)
                val marB = ((pgMar?.attr("bottom")?.toFloatOrNull() ?: 1440f) / 20f * ptScale).coerceIn(24f, canvasH * 0.25f)
                val contentW = (canvasW - marL - marR).coerceAtLeast(120f)
                val maxY = canvasH - marB

                fun copyMedia(rId: String): String? {
                    val zipPath = rels[rId] ?: return null
                    savedMedia[zipPath]?.let { return it }
                    val entry = zf.getEntry(zipPath) ?: return null
                    if (entry.size > MAX_ZIP_ENTRY_BYTES) return null
                    val raw = zf.getInputStream(entry).use { it.readBytes() }
                    val outPath = persistImageBytes(raw, projAssetsDir, zipPath.substringAfterLast('/')) ?: return null
                    savedMedia[zipPath] = outPath
                    return outPath
                }

                val pages = ArrayList<PageState>()
                var curLayers = ArrayList<CanvasLayer>()
                var curY = marT

                fun flushPage() {
                    if (pages.size >= MAX_PAGES_IMPORT) return
                    pages.add(
                        PageState(
                            name = "Page ${pages.size + 1}",
                            canvasWidth = canvasW,
                            canvasHeight = canvasH,
                            background = CanvasBackground.SolidColor(Color.WHITE),
                            layers = curLayers,
                            selectedLayerId = curLayers.lastOrNull()?.id
                        )
                    )
                    curLayers = ArrayList()
                    curY = marT
                }

                fun addParagraph(pNode: XNode, boxLeft: Float, boxW: Float, advanceY: Boolean = true): Float {
                    // Explicit page break check
                    val hasPageBreak = pNode.children("r").any { r ->
                        r.children("br").any { it.attr("type").equals("page", true) }
                    }
                    if (hasPageBreak && curLayers.isNotEmpty() && advanceY) {
                        flushPage()
                    }

                    // Embedded images inside paragraph
                    var addedHeight = 0f
                    val imgRIds = collectDocxImageRelIds(pNode)
                    for ((rId, extEmu) in imgRIds) {
                        val path = copyMedia(rId) ?: continue
                        val bmpBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(path, bmpBounds)
                        val natW = bmpBounds.outWidth.coerceAtLeast(1).toFloat()
                        val natH = bmpBounds.outHeight.coerceAtLeast(1).toFloat()
                        val desiredW = if (extEmu != null && extEmu.first > 0f) {
                            (extEmu.first / 12700f) * ptScale
                        } else {
                            minOf(boxW, natW)
                        }.coerceIn(24f, boxW)
                        val desiredH = if (extEmu != null && extEmu.second > 0f && extEmu.first > 0f) {
                            desiredW * (extEmu.second / extEmu.first)
                        } else {
                            desiredW * (natH / natW)
                        }.coerceIn(24f, (maxY - marT).coerceAtLeast(48f))

                        if (advanceY && curY + desiredH > maxY && curLayers.isNotEmpty()) {
                            flushPage()
                        }
                        curLayers.add(
                            ImageLayer(
                                name = "Image ${curLayers.size + 1}",
                                x = boxLeft + desiredW / 2f,
                                y = curY + desiredH / 2f,
                                width = desiredW,
                                height = desiredH,
                                imagePath = path
                            )
                        )
                        if (advanceY) curY += desiredH + 10f * ptScale
                        addedHeight += desiredH + 10f * ptScale
                    }

                    // Extract text + styling
                    val pPr = pNode.findFirst("pPr")
                    val styleId = pPr?.findFirst("pStyle")?.attr("val")
                    val styleDef = styleId?.let { stylesMap[it] }
                    val hasBullet = pPr?.findFirst("numPr") != null

                    val sb = StringBuilder()
                    if (hasBullet) sb.append("• ")
                    var runSizePt: Float? = null
                    var runColor: Int? = null
                    var runBold = false
                    var runItalic = false
                    var runUnderline = false
                    var runFont: String? = null

                    fun collectRun(rNode: XNode) {
                        val rPr = rNode.findFirst("rPr")
                        for (c in rNode.children) {
                            when (c.name) {
                                "t", "delText" -> sb.append(c.text)
                                "tab" -> sb.append("    ")
                                "br" -> if (!c.attr("type").equals("page", true)) sb.append('\n')
                            }
                        }
                        if (rPr != null) {
                            if (runSizePt == null) {
                                runSizePt = rPr.findFirst("sz")?.attr("val")?.toFloatOrNull()?.div(2f)
                            }
                            if (runColor == null) {
                                runColor = parseHexColor(rPr.findFirst("color")?.attr("val"))
                            }
                            if (rPr.findFirst("b")?.let { it.attr("val") != "0" && it.attr("val") != "false" } == true) {
                                runBold = true
                            }
                            if (rPr.findFirst("i")?.let { it.attr("val") != "0" && it.attr("val") != "false" } == true) {
                                runItalic = true
                            }
                            val uNode = rPr.findFirst("u")
                            if (uNode != null && uNode.attr("val") != "none") runUnderline = true
                            if (runFont == null) {
                                runFont = rPr.findFirst("rFonts")?.let {
                                    it.attr("ascii").ifBlank { it.attr("hAnsi") }
                                }?.takeIf { it.isNotBlank() }
                            }
                        }
                    }

                    for (c in pNode.children) {
                        when (c.name) {
                            "r" -> collectRun(c)
                            "hyperlink", "ins", "smartTag" -> c.children("r").forEach(::collectRun)
                        }
                    }

                    val textStr = sb.toString().trimEnd()
                    if (textStr.isNotBlank()) {
                        val effPt = (runSizePt ?: styleDef?.fontSizePt ?: 11f).coerceIn(6f, 96f)
                        val effBold = runBold || (styleDef?.bold == true) ||
                            (styleId?.contains("Heading", true) == true || styleId?.equals("Title", true) == true)
                        val effItalic = runItalic || (styleDef?.italic == true)
                        val effColor = runColor ?: styleDef?.color ?: Color.BLACK
                        val jcRaw = pPr?.findFirst("jc")?.attr("val")?.lowercase(Locale.US)
                        val effAlign = when (jcRaw) {
                            "center" -> TextAlignMode.CENTER
                            "right", "end" -> TextAlignMode.RIGHT
                            "both", "distribute" -> TextAlignMode.JUSTIFY
                            else -> styleDef?.align ?: TextAlignMode.LEFT
                        }
                        val fsPx = (effPt * ptScale).coerceIn(12f, 240f)
                        val fontKey = FontManager.resolveFontKeyFuzzy(context, runFont ?: styleDef?.fontName)
                            ?: if (effBold) "system:sans-bold" else "system:sans"

                        val tlDraft = TextLayer(
                            name = textStr.lineSequence().firstOrNull()?.take(22) ?: "Paragraph",
                            x = boxLeft + boxW / 2f,
                            y = curY,
                            width = boxW,
                            height = fsPx * 1.4f,
                            text = textStr,
                            fontKey = fontKey,
                            fontSize = fsPx,
                            color = effColor,
                            isBold = effBold,
                            isItalic = effItalic,
                            isUnderline = runUnderline,
                            alignment = effAlign
                        )
                        val measuredH = CanvasRenderer.measureTextLayerHeight(tlDraft).coerceAtLeast(fsPx * 1.25f)
                        if (advanceY && curY + measuredH > maxY && curLayers.isNotEmpty()) {
                            flushPage()
                        }
                        val finalTl = tlDraft.copy(
                            y = curY + measuredH / 2f,
                            height = measuredH
                        )
                        curLayers.add(finalTl)
                        val gap = ((styleDef?.spaceAfterPt ?: 6f) * ptScale).coerceIn(4f, 36f)
                        if (advanceY) curY += measuredH + gap
                        addedHeight += measuredH + gap
                    } else if (addedHeight == 0f && advanceY) {
                        curY += 10f * ptScale
                    }
                    return addedHeight
                }

                for (node in body.children) {
                    if (pages.size >= MAX_PAGES_IMPORT) break
                    when (node.name) {
                        "p" -> addParagraph(node, marL, contentW, advanceY = true)
                        "tbl" -> {
                            val rows = node.children("tr")
                            val gridCols = node.findFirst("tblGrid")?.children("gridCol")?.map {
                                it.attr("w").toFloatOrNull()?.coerceAtLeast(1f) ?: 1f
                            }.orEmpty()
                            val totalGrid = gridCols.sum().takeIf { it > 0f } ?: 1f

                            for (tr in rows) {
                                if (pages.size >= MAX_PAGES_IMPORT) break
                                val cells = tr.children("tc")
                                if (cells.isEmpty()) continue
                                val rowStartY = curY
                                var maxRowH = 0f
                                var colX = marL
                                cells.forEachIndexed { cIdx, tc ->
                                    val cw = if (cIdx < gridCols.size) {
                                        contentW * (gridCols[cIdx] / totalGrid)
                                    } else {
                                        contentW / cells.size.coerceAtLeast(1)
                                    }
                                    val cellText = tc.children("p").joinToString("\n") { it.collectText() }.trim()
                                    if (cellText.isNotEmpty()) {
                                        val fsPx = (10.5f * ptScale).coerceIn(11f, 64f)
                                        val tl = TextLayer(
                                            name = cellText.take(18),
                                            x = colX + cw / 2f,
                                            y = rowStartY,
                                            width = (cw - 8f).coerceAtLeast(24f),
                                            height = fsPx * 1.3f,
                                            text = cellText,
                                            fontSize = fsPx,
                                            color = Color.BLACK
                                        )
                                        val mh = CanvasRenderer.measureTextLayerHeight(tl).coerceAtLeast(fsPx * 1.3f)
                                        maxRowH = maxOf(maxRowH, mh)
                                        if (rowStartY + mh > maxY && curLayers.isNotEmpty()) {
                                            flushPage()
                                        }
                                        curLayers.add(tl.copy(y = curY + mh / 2f, height = mh))
                                    }
                                    colX += cw
                                }
                                curY += maxOf(maxRowH, 16f * ptScale) + 6f * ptScale
                                if (curY > maxY) flushPage()
                            }
                        }
                    }
                }

                if (curLayers.isNotEmpty() || pages.isEmpty()) {
                    flushPage()
                }
                val first = pages.first()
                ImportDocumentResult(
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
                )
            }
        }.getOrElse { fail("Failed parsing Word document (.docx): ${it.message}", it) }
    }

    private fun parseDocxStyles(stylesTree: XNode): Map<String, DocxStyleDef> {
        val out = HashMap<String, DocxStyleDef>()
        for (st in stylesTree.children("style")) {
            val id = st.attr("styleId")
            if (id.isBlank()) continue
            val rPr = st.findFirst("rPr")
            val pPr = st.findFirst("pPr")
            val sz = rPr?.findFirst("sz")?.attr("val")?.toFloatOrNull()?.div(2f)
            val col = parseHexColor(rPr?.findFirst("color")?.attr("val"))
            val bold = rPr?.findFirst("b")?.let { it.attr("val") != "0" && it.attr("val") != "false" }
            val italic = rPr?.findFirst("i")?.let { it.attr("val") != "0" && it.attr("val") != "false" }
            val jc = when (pPr?.findFirst("jc")?.attr("val")?.lowercase(Locale.US)) {
                "center" -> TextAlignMode.CENTER
                "right", "end" -> TextAlignMode.RIGHT
                "both" -> TextAlignMode.JUSTIFY
                else -> null
            }
            val spaceAfter = pPr?.findFirst("spacing")?.attr("after")?.toFloatOrNull()?.div(20f)
            val fontName = rPr?.findFirst("rFonts")?.attr("ascii")?.takeIf { it.isNotBlank() }
            out[id] = DocxStyleDef(sz, col, bold, italic, jc, spaceAfter, fontName)
        }
        return out
    }

    private fun collectDocxImageRelIds(node: XNode): List<Pair<String, Pair<Float, Float>?>> {
        val out = ArrayList<Pair<String, Pair<Float, Float>?>>()
        fun walk(n: XNode, curExtent: Pair<Float, Float>?) {
            var nextExt = curExtent
            if (n.name == "inline" || n.name == "anchor") {
                val ext = n.findFirst("extent")
                val cx = ext?.attr("cx")?.toFloatOrNull()
                val cy = ext?.attr("cy")?.toFloatOrNull()
                if (cx != null && cy != null) nextExt = cx to cy
            }
            if (n.name == "blip") {
                val rId = n.attr("embed").ifBlank { n.attr("link") }
                if (rId.isNotBlank()) out.add(rId to nextExt)
            } else if (n.name == "imagedata") {
                val rId = n.attr("id").ifBlank { n.attr("href") }
                if (rId.isNotBlank()) out.add(rId to nextExt)
            }
            for (c in n.children) walk(c, nextExt)
        }
        walk(node, null)
        return out
    }

    // =========================================================================
    // 4. RTF & TXT IMPORTERS
    // =========================================================================

    private suspend fun parseTxtFile(context: Context, file: File, projectName: String): ImportDocumentResult {
        return runCatching {
            val bytes = file.readBytes()
            val text = decodeTextBytesWithBom(bytes).replace("\r\n", "\n").replace('\r', '\n').trimEnd()
            if (text.isBlank()) return fail("Text file is empty.")
            createPaginatedTextProject(context, projectName, text)
        }.getOrElse { fail("Failed reading text file: ${it.message}", it) }
    }

    private suspend fun parseRtfFile(context: Context, file: File, projectName: String): ImportDocumentResult {
        return runCatching {
            val raw = file.readText(Charsets.ISO_8859_1)
            val plain = stripRtfToPlainText(raw).trim()
            if (plain.isBlank()) return fail("No readable text found in RTF document.")
            createPaginatedTextProject(context, projectName, plain)
        }.getOrElse { fail("Failed parsing RTF document: ${it.message}", it) }
    }

    private fun stripRtfToPlainText(rtf: String): String {
        val skipDestinations = setOf(
            "fonttbl", "colortbl", "stylesheet", "info", "pict", "object",
            "fldinst", "header", "footer", "headerl", "headerr", "headerf",
            "footerl", "footerr", "footerf", "footnote", "themedata", "colorschememapping",
            "datastore", "latentstyles", "xmlnstbl"
        )
        val out = StringBuilder(rtf.length / 2)
        val skipStack = ArrayList<Boolean>()
        val ucStack = ArrayList<Int>()
        var skipping = false
        var ucSkip = 1
        var i = 0
        val len = rtf.length
        while (i < len) {
            when (val ch = rtf[i]) {
                '{' -> {
                    skipStack.add(skipping)
                    ucStack.add(ucSkip)
                    i++
                }
                '}' -> {
                    skipping = skipStack.removeLastOrNull() ?: false
                    ucSkip = ucStack.removeLastOrNull() ?: 1
                    i++
                }
                '\\' -> {
                    i++
                    if (i >= len) break
                    val nxt = rtf[i]
                    when {
                        nxt == '*' -> {
                            skipping = true
                            i++
                        }
                        nxt == '\\' || nxt == '{' || nxt == '}' -> {
                            if (!skipping) out.append(nxt)
                            i++
                        }
                        nxt == '~' -> {
                            if (!skipping) out.append(' ')
                            i++
                        }
                        nxt == '-' || nxt == '_' -> {
                            if (!skipping) out.append('-')
                            i++
                        }
                        nxt == '\'' && i + 2 < len -> {
                            val hex = rtf.substring(i + 1, i + 3).toIntOrNull(16)
                            if (!skipping && hex != null) out.append(hex.toChar())
                            i += 3
                        }
                        nxt == '\r' || nxt == '\n' -> {
                            if (!skipping) out.append('\n')
                            i++
                        }
                        nxt.isLetter() -> {
                            val start = i
                            while (i < len && rtf[i].isLetter()) i++
                            val word = rtf.substring(start, i)
                            val numStart = i
                            if (i < len && (rtf[i] == '-' || rtf[i].isDigit())) {
                                i++
                                while (i < len && rtf[i].isDigit()) i++
                            }
                            val param = if (i > numStart) rtf.substring(numStart, i).toIntOrNull() else null
                            if (i < len && rtf[i] == ' ') i++

                            if (word in skipDestinations) {
                                skipping = true
                            } else if (!skipping) {
                                when (word) {
                                    "par", "line" -> out.append('\n')
                                    "tab" -> out.append('\t')
                                    "emdash" -> out.append('—')
                                    "endash" -> out.append('–')
                                    "lquote" -> out.append('‘')
                                    "rquote" -> out.append('’')
                                    "ldblquote" -> out.append('“')
                                    "rdblquote" -> out.append('”')
                                    "bullet" -> out.append('•')
                                    "uc" -> ucSkip = (param ?: 1).coerceIn(0, 8)
                                    "u" -> if (param != null) {
                                        val code = if (param < 0) param + 65536 else param
                                        out.append(code.toChar())
                                        var rem = ucSkip
                                        while (rem > 0 && i < len && rtf[i] != '\\' && rtf[i] != '{' && rtf[i] != '}') {
                                            i++; rem--
                                        }
                                    }
                                }
                            }
                        }
                        else -> i++
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    if (!skipping) out.append(ch)
                    i++
                }
            }
        }
        return out.toString()
    }

    private fun createPaginatedTextProject(
        context: Context,
        projectName: String,
        text: String
    ): ImportDocumentResult {
        val maxEdge = safeMaxCanvasEdge()
        val canvasW = (maxEdge * 0.75f).roundToInt().coerceIn(600, maxEdge)
        val canvasH = maxEdge
        val pad = (canvasW * 0.08f).roundToInt().toFloat()
        val boxW = canvasW - pad * 2f
        val maxBoxH = canvasH - pad * 2f
        val fsPx = (canvasW * 0.032f).coerceIn(22f, 44f)

        val paragraphs = text.split('\n')
        val pages = ArrayList<PageState>()
        var curBuf = StringBuilder()

        fun flushTextPage() {
            val pageText = curBuf.toString().trimEnd()
            if (pageText.isEmpty() && pages.isNotEmpty()) return
            val tl = TextLayer(
                name = "Text ${pages.size + 1}",
                x = canvasW / 2f,
                y = pad,
                width = boxW,
                height = fsPx * 1.4f,
                text = pageText.ifEmpty { " " },
                fontKey = "system:sans",
                fontSize = fsPx,
                color = Color.BLACK,
                alignment = TextAlignMode.LEFT
            )
            val mh = CanvasRenderer.measureTextLayerHeight(tl).coerceAtLeast(fsPx * 1.4f)
            val finalTl = tl.copy(y = pad + mh / 2f, height = mh)
            pages.add(
                PageState(
                    name = "Page ${pages.size + 1}",
                    canvasWidth = canvasW,
                    canvasHeight = canvasH,
                    background = CanvasBackground.SolidColor(Color.WHITE),
                    layers = listOf(finalTl),
                    selectedLayerId = finalTl.id
                )
            )
            curBuf = StringBuilder()
        }

        for (para in paragraphs) {
            if (pages.size >= MAX_PAGES_IMPORT) break
            val candidate = if (curBuf.isEmpty()) para else "${curBuf}\n$para"
            val probe = TextLayer(
                width = boxW,
                text = candidate,
                fontKey = "system:sans",
                fontSize = fsPx
            )
            val h = CanvasRenderer.measureTextLayerHeight(probe)
            if (h > maxBoxH && curBuf.isNotEmpty()) {
                flushTextPage()
            }
            if (curBuf.isNotEmpty()) curBuf.append('\n')
            curBuf.append(para)
        }
        if (curBuf.isNotEmpty() || pages.isEmpty()) {
            flushTextPage()
        }

        val first = pages.first()
        return ImportDocumentResult(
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
        )
    }

    // =========================================================================
    // 5. HYBRID SVG IMPORTER (Editable Shapes/Text/Images + Crisp Path Artwork)
    // =========================================================================

    private suspend fun parseSvgHybrid(context: Context, file: File, projectName: String): ProjectState? {
        return runCatching {
            val rawXml = file.readText(Charsets.UTF_8)
            val svgTree = ByteArrayInputStream(rawXml.toByteArray(Charsets.UTF_8)).use { parseXmlPullTree(it) }
                ?: return SvgEpsImporter.parseSvgText(context, rawXml, projectName, file.parentFile)

            if (!svgTree.name.equals("svg", true)) {
                return SvgEpsImporter.parseSvgText(context, rawXml, projectName, file.parentFile)
            }

            val vbParts = svgTree.attr("viewBox").trim().split(Regex("[\\s,]+")).mapNotNull { it.toFloatOrNull() }
            val vbX = if (vbParts.size >= 4) vbParts[0] else 0f
            val vbY = if (vbParts.size >= 4) vbParts[1] else 0f
            val attrW = parseSvgLen(svgTree.attr("width"), 512f)
            val attrH = parseSvgLen(svgTree.attr("height"), 512f)
            val srcW = (if (vbParts.size >= 4 && vbParts[2] > 0f) vbParts[2] else attrW).coerceAtLeast(16f)
            val srcH = (if (vbParts.size >= 4 && vbParts[3] > 0f) vbParts[3] else attrH).coerceAtLeast(16f)

            val maxEdge = safeMaxCanvasEdge()
            val aspect = (srcW / srcH).coerceIn(0.15f, 6.5f)
            val canvasW: Int
            val canvasH: Int
            if (aspect >= 1f) {
                canvasW = maxOf(srcW.roundToInt(), 720).coerceIn(512, maxEdge)
                canvasH = (canvasW / aspect).roundToInt().coerceIn(128, maxEdge)
            } else {
                canvasH = maxOf(srcH.roundToInt(), 720).coerceIn(512, maxEdge)
                canvasW = (canvasH * aspect).roundToInt().coerceIn(128, maxEdge)
            }
            val sx = canvasW.toFloat() / srcW
            val sy = canvasH.toFloat() / srcH
            val scaleAvg = (sx + sy) * 0.5f

            val projAssetsDir = createPersistentProjectAssetDir(context)
            val editableLayers = ArrayList<CanvasLayer>()
            var hasComplexArtwork = false
            var allRectsConverted = true
            var allCirclesConverted = true
            var allEllipsesConverted = true
            var allPolygonsConverted = true
            var allTextsConverted = true
            var allImagesConverted = true

            fun markTagComplex(tag: String) {
                hasComplexArtwork = true
                when (tag) {
                    "rect" -> allRectsConverted = false
                    "circle" -> allCirclesConverted = false
                    "ellipse" -> allEllipsesConverted = false
                    "polygon" -> allPolygonsConverted = false
                    "text" -> allTextsConverted = false
                    "image" -> allImagesConverted = false
                }
            }

            fun mapX(x: Float) = (x - vbX) * sx
            fun mapY(y: Float) = (y - vbY) * sy

            // Walk top-level + <g> elements for simple editable primitives, text, images; mark complex <path>/<use>/gradients
            fun walk(node: XNode, txAcc: Float, tyAcc: Float, depth: Int) {
                if (depth > 16) return
                for (c in node.children) {
                    if (c.name in setOf("defs", "style", "metadata", "title", "desc", "clippath", "mask")) continue
                    val styleMap = parseCssInlineStyle(c.attr("style"))
                    fun attrOrStyle(k: String): String = styleMap[k] ?: c.attr(k)
                    if (attrOrStyle("display") == "none" || attrOrStyle("visibility") == "hidden") continue

                    val tf = c.attr("transform")
                    val hasNonTranslateTf = tf.isNotBlank() && !Regex("""^\s*translate\([^)]+\)\s*$""").matches(tf)
                    var curTx = txAcc
                    var curTy = tyAcc
                    if (tf.isNotBlank() && !hasNonTranslateTf) {
                        val nums = Regex("""[-+0-9.eE]+""").findAll(tf).mapNotNull { it.value.toFloatOrNull() }.toList()
                        curTx += nums.getOrElse(0) { 0f }
                        curTy += nums.getOrElse(1) { 0f }
                    }
                    if (hasNonTranslateTf && c.name != "g") {
                        markTagComplex(c.name)
                        continue
                    }

                    val fillRaw = attrOrStyle("fill").ifBlank { "#000000" }
                    val strokeRaw = attrOrStyle("stroke").ifBlank { "none" }
                    if (fillRaw.startsWith("url(", true) || strokeRaw.startsWith("url(", true)) {
                        markTagComplex(c.name)
                        if (c.name != "g") continue
                    }

                    val fillCol = parseSvgColorHex(fillRaw)
                    val strokeCol = parseSvgColorHex(strokeRaw)
                    val strokeW = (parseSvgLen(attrOrStyle("stroke-width"), 1f) * scaleAvg).coerceIn(0f, 36f)
                    val strokeCfg = if (strokeCol != null && strokeW > 0.2f) {
                        StrokeConfig(enabled = true, color = strokeCol, width = strokeW)
                    } else StrokeConfig()
                    val elName = c.attr("label").ifBlank { c.attr("id") }

                    when (c.name) {
                        "g", "a", "switch" -> {
                            if (hasNonTranslateTf) {
                                hasComplexArtwork = true
                                allRectsConverted = false
                                allCirclesConverted = false
                                allEllipsesConverted = false
                                allPolygonsConverted = false
                                allTextsConverted = false
                                allImagesConverted = false
                            } else walk(c, curTx, curTy, depth + 1)
                        }
                        "rect" -> {
                            val rx = c.attr("x").toFloatOrNull() ?: 0f
                            val ry = c.attr("y").toFloatOrNull() ?: 0f
                            val rw = parseSvgLen(c.attr("width"), 0f)
                            val rh = parseSvgLen(c.attr("height"), 0f)
                            val rad = parseSvgLen(c.attr("rx").ifBlank { c.attr("ry") }, 0f) * scaleAvg
                            if (rw > 0.5f && rh > 0.5f && (fillCol != null || strokeCol != null)) {
                                editableLayers.add(
                                    ShapeLayer(
                                        name = elName.ifBlank { "Rect" },
                                        x = mapX(rx + curTx + rw / 2f),
                                        y = mapY(ry + curTy + rh / 2f),
                                        width = (rw * sx).coerceAtLeast(4f),
                                        height = (rh * sy).coerceAtLeast(4f),
                                        shapeType = if (rad > 1f) ShapeType.ROUNDED_RECT else ShapeType.RECTANGLE,
                                        fillColor = fillCol ?: 0x00000000,
                                        cornerRadius = rad,
                                        stroke = strokeCfg
                                    )
                                )
                            }
                        }
                        "circle" -> {
                            val ccx = c.attr("cx").toFloatOrNull() ?: 0f
                            val ccy = c.attr("cy").toFloatOrNull() ?: 0f
                            val r = parseSvgLen(c.attr("r"), 0f)
                            if (r > 0.5f && (fillCol != null || strokeCol != null)) {
                                editableLayers.add(
                                    ShapeLayer(
                                        name = elName.ifBlank { "Circle" },
                                        x = mapX(ccx + curTx),
                                        y = mapY(ccy + curTy),
                                        width = (r * 2f * sx).coerceAtLeast(4f),
                                        height = (r * 2f * sy).coerceAtLeast(4f),
                                        shapeType = ShapeType.CIRCLE,
                                        fillColor = fillCol ?: 0x00000000,
                                        stroke = strokeCfg
                                    )
                                )
                            }
                        }
                        "ellipse" -> {
                            val ccx = c.attr("cx").toFloatOrNull() ?: 0f
                            val ccy = c.attr("cy").toFloatOrNull() ?: 0f
                            val rx = parseSvgLen(c.attr("rx"), 0f)
                            val ry = parseSvgLen(c.attr("ry"), 0f)
                            if (rx > 0.5f && ry > 0.5f && (fillCol != null || strokeCol != null)) {
                                editableLayers.add(
                                    ShapeLayer(
                                        name = elName.ifBlank { "Ellipse" },
                                        x = mapX(ccx + curTx),
                                        y = mapY(ccy + curTy),
                                        width = (rx * 2f * sx).coerceAtLeast(4f),
                                        height = (ry * 2f * sy).coerceAtLeast(4f),
                                        shapeType = ShapeType.CIRCLE,
                                        fillColor = fillCol ?: 0x00000000,
                                        stroke = strokeCfg
                                    )
                                )
                            }
                        }
                        "polygon" -> {
                            val nums = Regex("""[-+0-9.eE]+""").findAll(c.attr("points")).mapNotNull { it.value.toFloatOrNull() }.toList()
                            if (nums.size >= 6) {
                                var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
                                var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
                                var k = 0
                                while (k + 1 < nums.size) {
                                    minX = minOf(minX, nums[k]); maxX = maxOf(maxX, nums[k])
                                    minY = minOf(minY, nums[k + 1]); maxY = maxOf(maxY, nums[k + 1])
                                    k += 2
                                }
                                val numPts = nums.size / 2
                                val shapeType = when (numPts) {
                                    3 -> ShapeType.TRIANGLE
                                    4 -> ShapeType.DIAMOND
                                    5 -> ShapeType.PENTAGON
                                    6 -> ShapeType.HEXAGON
                                    8 -> ShapeType.OCTAGON
                                    10 -> ShapeType.STAR
                                    else -> {
                                        markTagComplex("polygon")
                                        null
                                    }
                                }
                                if (shapeType != null && (fillCol != null || strokeCol != null)) {
                                    editableLayers.add(
                                        ShapeLayer(
                                            name = elName.ifBlank { "Polygon" },
                                            x = mapX((minX + maxX) * 0.5f + curTx),
                                            y = mapY((minY + maxY) * 0.5f + curTy),
                                            width = ((maxX - minX) * sx).coerceAtLeast(6f),
                                            height = ((maxY - minY) * sy).coerceAtLeast(6f),
                                            shapeType = shapeType,
                                            fillColor = fillCol ?: 0x00000000,
                                            stroke = strokeCfg
                                        )
                                    )
                                }
                            }
                        }
                        "text" -> {
                            val tspans = c.children("tspan").mapNotNull { it.collectText().trim().takeIf { s -> s.isNotEmpty() } }
                            val txt = if (tspans.size > 1) tspans.joinToString("\n") else c.collectText().trim()
                            if (txt.isNotEmpty()) {
                                val tx = c.attr("x").split(Regex("[\\s,]+")).firstOrNull()?.toFloatOrNull() ?: 0f
                                val ty = c.attr("y").split(Regex("[\\s,]+")).firstOrNull()?.toFloatOrNull() ?: 0f
                                val fs = (parseSvgLen(attrOrStyle("font-size"), 24f) * scaleAvg).coerceIn(10f, 360f)
                                val bold = attrOrStyle("font-weight").contains("bold", true) || (attrOrStyle("font-weight").toIntOrNull() ?: 400) >= 600
                                val italic = attrOrStyle("font-style").equals("italic", true)
                                val underline = attrOrStyle("text-decoration").contains("underline", true)
                                val align = when (attrOrStyle("text-anchor").lowercase(Locale.US)) {
                                    "middle" -> TextAlignMode.CENTER
                                    "end" -> TextAlignMode.RIGHT
                                    else -> TextAlignMode.LEFT
                                }
                                val fontFam = attrOrStyle("font-family").split(',').firstOrNull()?.trim()?.trim('\'', '"')
                                val fk = FontManager.resolveFontKeyFuzzy(context, fontFam) ?: if (bold) "system:sans-bold" else "system:sans"
                                val boxW = maxOf(64f, (txt.lines().maxOfOrNull { it.length } ?: 1) * fs * 0.65f)
                                val cx = when (align) {
                                    TextAlignMode.LEFT -> mapX(tx + curTx) + boxW / 2f
                                    TextAlignMode.RIGHT -> mapX(tx + curTx) - boxW / 2f
                                    else -> mapX(tx + curTx)
                                }
                                val tl = TextLayer(
                                    name = elName.ifBlank { txt.lineSequence().firstOrNull()?.take(18) ?: "Text" },
                                    x = cx.coerceIn(0f, canvasW.toFloat()),
                                    y = mapY(ty + curTy).coerceIn(0f, canvasH.toFloat()),
                                    width = boxW,
                                    height = fs * 1.3f,
                                    text = txt,
                                    fontKey = fk,
                                    fontSize = fs,
                                    color = fillCol ?: Color.BLACK,
                                    isBold = bold,
                                    isItalic = italic,
                                    isUnderline = underline,
                                    alignment = align
                                )
                                editableLayers.add(tl.copy(height = CanvasRenderer.measureTextLayerHeight(tl)))
                            }
                        }
                        "image" -> {
                            val href = c.attr("href").trim()
                            if (href.startsWith("data:image", true) && href.contains("base64,", true)) {
                                val b64 = href.substringAfter("base64,").trim()
                                val imgBytes = runCatching { android.util.Base64.decode(b64, android.util.Base64.DEFAULT) }.getOrNull()
                                if (imgBytes != null && imgBytes.size > 16) {
                                    val savedPath = persistImageBytes(imgBytes, projAssetsDir, "svg_img.png")
                                    if (savedPath != null) {
                                        val ix = c.attr("x").toFloatOrNull() ?: 0f
                                        val iy = c.attr("y").toFloatOrNull() ?: 0f
                                        val iw = parseSvgLen(c.attr("width"), srcW)
                                        val ih = parseSvgLen(c.attr("height"), srcH)
                                        editableLayers.add(
                                            ImageLayer(
                                                name = elName.ifBlank { "Image" },
                                                x = mapX(ix + curTx + iw / 2f),
                                                y = mapY(iy + curTy + ih / 2f),
                                                width = (iw * sx).coerceAtLeast(8f),
                                                height = (ih * sy).coerceAtLeast(8f),
                                                imagePath = savedPath
                                            )
                                        )
                                    }
                                } else {
                                    markTagComplex("image")
                                }
                            } else {
                                markTagComplex("image")
                            }
                        }
                        "path", "polyline", "line", "use" -> hasComplexArtwork = true
                    }
                }
            }

            walk(svgTree, 0f, 0f, 0)

            val finalLayers = ArrayList<CanvasLayer>()
            if (hasComplexArtwork || editableLayers.isEmpty()) {
                val tagsToStrip = buildList {
                    if (allTextsConverted) add("text")
                    if (allRectsConverted) add("rect")
                    if (allCirclesConverted) add("circle")
                    if (allEllipsesConverted) add("ellipse")
                    if (allPolygonsConverted) add("polygon")
                    if (allImagesConverted) add("image")
                }
                val strippedXml = if (editableLayers.isNotEmpty() && tagsToStrip.isNotEmpty()) {
                    stripConvertedSvgTags(rawXml, tagsToStrip)
                } else rawXml
                val bmp = renderSvgStringToBitmap(strippedXml, canvasW, canvasH, srcW, srcH, vbX, vbY)
                if (bmp != null) {
                    val trimmed = trimTransparentRegion(bmp)
                    if (!bmp.isRecycled && trimmed?.first !== bmp) bmp.recycle()
                    if (trimmed != null) {
                        val (cropBmp, rect) = trimmed
                        val savedPath = persistBitmapAsPng(cropBmp, projAssetsDir, "svg_artwork.png")
                        if (!cropBmp.isRecycled) cropBmp.recycle()
                        if (savedPath != null) {
                            finalLayers.add(
                                ImageLayer(
                                    name = "Vector Artwork",
                                    x = rect.centerX(),
                                    y = rect.centerY(),
                                    width = rect.width().coerceAtLeast(8f),
                                    height = rect.height().coerceAtLeast(8f),
                                    imagePath = savedPath
                                )
                            )
                        }
                    }
                }
            }
            finalLayers.addAll(editableLayers)

            if (finalLayers.isEmpty()) {
                return SvgEpsImporter.parseSvgText(context, rawXml, projectName, file.parentFile)
            }
            ProjectState(
                projectName = projectName,
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                background = CanvasBackground.Transparent,
                layers = finalLayers,
                selectedLayerId = finalLayers.lastOrNull()?.id
            )
        }.getOrElse {
            SvgEpsImporter.parseSvgFile(context, file, projectName)
        }
    }

    private fun stripConvertedSvgTags(svgXml: String, blockTags: List<String>): String {
        var cleaned = svgXml
        for (tag in blockTags) {
            cleaned = cleaned.replace(Regex("""<$tag\b[^>]*/>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            cleaned = cleaned.replace(Regex("""<$tag\b[^>]*>.*?</$tag>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
        }
        return cleaned
    }

    private fun renderSvgStringToBitmap(
        svgXml: String,
        outW: Int,
        outH: Int,
        srcW: Float,
        srcH: Float,
        vbX: Float,
        vbY: Float
    ): Bitmap? = runCatching {
        val svg = SVG.getFromString(svgXml) ?: return@runCatching null
        val vb = svg.documentViewBox
        if (vb == null || vb.width() <= 0f || vb.height() <= 0f) {
            svg.setDocumentViewBox(vbX, vbY, srcW, srcH)
        }
        svg.documentWidth = outW.toFloat()
        svg.documentHeight = outH.toFloat()
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(bmp)
        svg.renderToCanvas(canvas)
        bmp
    }.getOrNull()

    // =========================================================================
    // 6. CORELDRAW (.CDR) & ENCAPSULATED POSTSCRIPT (.EPS) SMART HANDLING
    // =========================================================================

    private suspend fun parseCdrFile(context: Context, file: File, projectName: String): ImportDocumentResult {
        val guidance = "Imported preview from .cdr — export as PDF or SVG from CorelDRAW for full editable layers"
        var previewBmp: Bitmap? = null

        val head = ByteArray(16)
        val n = runCatching { file.inputStream().use { it.read(head) } }.getOrDefault(0)
        val isZip = n >= 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()

        if (isZip) {
            runCatching {
                ZipFile(file).use { zf ->
                    val preferredNames = listOf(
                        "metadata/thumbnails/thumbnail.png",
                        "previews/preview.png",
                        "thumbnail.png",
                        "preview.png"
                    )
                    val entries = zf.entries().asSequence().filter { !it.isDirectory }.toList()
                    val bestEntry = preferredNames.firstNotNullOfOrNull { target ->
                        entries.firstOrNull { it.name.equals(target, ignoreCase = true) }
                    } ?: entries.firstOrNull { e ->
                        val low = e.name.lowercase(Locale.US)
                        (low.contains("thumb") || low.contains("preview")) &&
                            (low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".bmp"))
                    }
                    if (bestEntry != null && bestEntry.size in 32L..MAX_ZIP_ENTRY_BYTES.toLong()) {
                        val bytes = zf.getInputStream(bestEntry).use { it.readBytes() }
                        previewBmp = decodeImageBytesBounded(bytes, safeMaxCanvasEdge())
                    }
                }
            }
        } else if (file.length() <= 64L * 1024L * 1024L) {
            // RIFF CDR: scan for embedded PNG, BMP, or RIFF DISP DIB chunk
            runCatching {
                val bytes = file.readBytes()
                previewBmp = extractRiffPreviewBitmap(bytes, safeMaxCanvasEdge())
            }
        }

        val bmp = previewBmp
        if (bmp != null && !bmp.isRecycled) {
            val state = bitmapToProjectState(context, bmp, projectName, transparentBg = bmp.hasAlpha())
            if (!bmp.isRecycled) bmp.recycle()
            if (state != null) {
                lastImportNotice = guidance
                return ImportDocumentResult(state = state, noticeMessage = guidance)
            }
        }
        return fail("CorelDRAW (.cdr) has no readable preview image. Export as PDF or SVG from CorelDRAW for full editable layers.")
    }

    private fun extractRiffPreviewBitmap(bytes: ByteArray, maxEdge: Int): Bitmap? {
        if (bytes.size < 20) return null
        val pngMagic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val pngIdx = indexOfSequence(bytes, pngMagic, 12)
        if (pngIdx >= 0) {
            val sub = bytes.copyOfRange(pngIdx, bytes.size)
            decodeImageBytesBounded(sub, maxEdge)?.let { return it }
        }
        // Scan RIFF DISP chunk (Windows Clipboard CF_DIB = 8)
        val dispSig = "DISP".toByteArray(Charsets.US_ASCII)
        val dispIdx = indexOfSequence(bytes, dispSig, 12)
        if (dispIdx >= 0 && dispIdx + 12 < bytes.size) {
            val buf = ByteBuffer.wrap(bytes, dispIdx + 4, 8).order(ByteOrder.LITTLE_ENDIAN)
            val chunkSize = buf.int
            val clipFmt = buf.int
            if (clipFmt == 8 && chunkSize > 44 && dispIdx + 8 + chunkSize <= bytes.size) {
                val dibLen = chunkSize - 4
                val bmpBytes = ByteArray(14 + dibLen)
                bmpBytes[0] = 'B'.code.toByte()
                bmpBytes[1] = 'M'.code.toByte()
                ByteBuffer.wrap(bmpBytes, 2, 12).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(bmpBytes.size)
                    putShort(0)
                    putShort(0)
                    putInt(54)
                }
                System.arraycopy(bytes, dispIdx + 12, bmpBytes, 14, dibLen)
                decodeImageBytesBounded(bmpBytes, maxEdge)?.let { return it }
            }
        }
        return null
    }

    private suspend fun parseEpsSmart(context: Context, file: File, projectName: String): ImportDocumentResult {
        val psState = SvgEpsImporter.parseEpsOrPostScriptFile(context, file, projectName)
        if (psState != null && psState.layers.isNotEmpty()) {
            return ImportDocumentResult(psState)
        }
        // Fallback: DOS EPS embedded TIFF preview (bytes 20..27)
        if (file.length() in 32L..(64L * 1024L * 1024L)) {
            val bytes = file.readBytes()
            if (bytes.size >= 30 &&
                bytes[0] == 0xC5.toByte() && bytes[1] == 0xD0.toByte() &&
                bytes[2] == 0xD3.toByte() && bytes[3] == 0xC6.toByte()
            ) {
                val bb = ByteBuffer.wrap(bytes, 20, 8).order(ByteOrder.LITTLE_ENDIAN)
                val tiffOff = bb.int
                val tiffLen = bb.int
                if (tiffOff in 30 until bytes.size && tiffLen > 16) {
                    val end = (tiffOff + tiffLen).coerceAtMost(bytes.size)
                    val tiffBytes = bytes.copyOfRange(tiffOff, end)
                    val bmp = decodeImageBytesBounded(tiffBytes, safeMaxCanvasEdge())
                        ?: decodeBaselineTiff(tiffBytes, safeMaxCanvasEdge())
                    if (bmp != null && !bmp.isRecycled) {
                        val st = bitmapToProjectState(context, bmp, projectName, transparentBg = bmp.hasAlpha())
                        if (!bmp.isRecycled) bmp.recycle()
                        if (st != null) {
                            val msg = "Imported TIFF preview from .eps — export as SVG or PDF for full editable layers"
                            lastImportNotice = msg
                            return ImportDocumentResult(state = st, noticeMessage = msg)
                        }
                    }
                }
            }
        }
        return fail("Could not decode .eps file. Please convert to SVG or PDF for full editable layers.")
    }

    // =========================================================================
    // 7. HIGH-END PHOTO FORMATS (.HEIC / .HEIF / .TIFF / .WEBP / .PNG / .JPG)
    // =========================================================================

    private suspend fun parseRasterPhotoFile(context: Context, file: File, projectName: String): ImportDocumentResult {
        val maxEdge = safeMaxCanvasEdge()
        var bmp: Bitmap? = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            bmp = runCatching {
                val src = ImageDecoder.createSource(file)
                ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val sw = info.size.width.coerceAtLeast(1)
                    val sh = info.size.height.coerceAtLeast(1)
                    val maxS = maxOf(sw, sh)
                    if (maxS > maxEdge) {
                        val r = maxEdge.toFloat() / maxS.toFloat()
                        decoder.setTargetSize(
                            (sw * r).roundToInt().coerceAtLeast(1),
                            (sh * r).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
            }.getOrNull()
        }

        if (bmp == null) {
            bmp = runCatching {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, opts)
                if (opts.outWidth > 0 && opts.outHeight > 0) {
                    var sample = 1
                    var w = opts.outWidth
                    var h = opts.outHeight
                    while (maxOf(w / 2, h / 2) >= maxEdge) {
                        w /= 2; h /= 2; sample *= 2
                    }
                    BitmapFactory.decodeFile(
                        file.absolutePath,
                        BitmapFactory.Options().apply { inSampleSize = sample }
                    )
                } else null
            }.getOrNull()
        }

        if (bmp == null && file.length() <= 64L * 1024L * 1024L) {
            bmp = runCatching { decodeBaselineTiff(file.readBytes(), maxEdge) }.getOrNull()
        }

        if (bmp == null || bmp.isRecycled) {
            return fail("Could not decode image file (${file.name}).")
        }
        val state = bitmapToProjectState(context, bmp, projectName, transparentBg = bmp.hasAlpha())
        if (!bmp.isRecycled) bmp.recycle()
        return if (state != null) ImportDocumentResult(state)
        else fail("Failed saving decoded image to project assets.")
    }

    private suspend fun bitmapToProjectState(
        context: Context,
        bmp: Bitmap,
        projectName: String,
        transparentBg: Boolean
    ): ProjectState? {
        val projAssetsDir = createPersistentProjectAssetDir(context)
        val savedPath = persistBitmapAsPng(bmp, projAssetsDir, "imported.png") ?: return null
        val maxEdge = safeMaxCanvasEdge()
        val w = bmp.width.coerceAtLeast(1)
        val h = bmp.height.coerceAtLeast(1)
        val scale = minOf(1f, maxEdge.toFloat() / maxOf(w, h).toFloat())
        val cw = (w * scale).roundToInt().coerceIn(64, maxEdge)
        val ch = (h * scale).roundToInt().coerceIn(64, maxEdge)
        val layer = ImageLayer(
            name = projectName.take(24),
            x = cw / 2f,
            y = ch / 2f,
            width = cw.toFloat(),
            height = ch.toFloat(),
            imagePath = savedPath
        )
        return ProjectState(
            projectName = projectName,
            canvasWidth = cw,
            canvasHeight = ch,
            background = if (transparentBg) CanvasBackground.Transparent else CanvasBackground.SolidColor(Color.WHITE),
            layers = listOf(layer),
            selectedLayerId = layer.id
        )
    }

    // =========================================================================
    // XML / ZIP / MEDIA HELPERS
    // =========================================================================

    private class XNode(
        val name: String,
        val attrs: Map<String, String>,
        val children: MutableList<XNode> = ArrayList(),
        var text: String = ""
    ) {
        fun attr(localKey: String): String = attrs[localKey] ?: ""
        fun children(localName: String): List<XNode> = children.filter { it.name == localName }
        fun findFirst(localName: String): XNode? {
            for (c in children) if (c.name == localName) return c
            for (c in children) c.findFirst(localName)?.let { return it }
            return null
        }
        fun collectText(): String {
            val sb = StringBuilder()
            fun walk(n: XNode) {
                if (n.text.isNotEmpty()) sb.append(n.text)
                for (c in n.children) walk(c)
            }
            walk(this)
            return sb.toString()
        }
    }

    private fun parseXmlPullTree(input: InputStream): XNode? = runCatching {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser().apply { setInput(input, "UTF-8") }
        val stack = ArrayList<XNode>()
        var root: XNode? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val localName = parser.name.substringAfter(':')
                    val attrs = HashMap<String, String>(parser.attributeCount)
                    for (i in 0 until parser.attributeCount) {
                        val aLocal = parser.getAttributeName(i).substringAfter(':')
                        attrs[aLocal] = parser.getAttributeValue(i) ?: ""
                    }
                    val node = XNode(localName, attrs)
                    if (stack.isEmpty()) root = node else stack.last().children.add(node)
                    stack.add(node)
                }
                XmlPullParser.TEXT -> {
                    val t = parser.text
                    if (!t.isNullOrEmpty() && stack.isNotEmpty()) {
                        stack.last().text += t
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                }
            }
            event = parser.next()
        }
        root
    }.getOrNull()

    private fun readZipEntryStream(zf: ZipFile, path: String): InputStream? {
        val entry = zf.getEntry(path) ?: return null
        if (entry.size > MAX_ZIP_ENTRY_BYTES) return null
        return zf.getInputStream(entry)
    }

    private fun readZipEntryText(file: File, path: String): String? = runCatching {
        ZipFile(file).use { zf ->
            val e = zf.getEntry(path) ?: return@use null
            if (e.size > 1024 * 1024) return@use null
            zf.getInputStream(e).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }.getOrNull()

    private fun listZipEntryNames(file: File): List<String> {
        runCatching {
            ZipFile(file).use { zf ->
                return zf.entries().asSequence().filter { !it.isDirectory }.map { it.name }.toList()
            }
        }
        return runCatching {
            val out = ArrayList<String>()
            ZipInputStream(file.inputStream()).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    if (!e.isDirectory) out.add(e.name)
                    e = zis.nextEntry
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun readZipRelsMap(zf: ZipFile, relsPath: String, baseFolder: String): Map<String, String> {
        val tree = readZipEntryStream(zf, relsPath)?.use { parseXmlPullTree(it) } ?: return emptyMap()
        val out = HashMap<String, String>()
        for (rel in tree.children("Relationship")) {
            val id = rel.attr("Id")
            val target = rel.attr("Target")
            if (id.isNotBlank() && target.isNotBlank()) {
                out[id] = resolveZipTarget(baseFolder, target)
            }
        }
        return out
    }

    private fun resolveZipTarget(baseFolder: String, target: String): String {
        val cleanTarget = target.trimStart('/')
        if (target.startsWith("/")) return cleanTarget
        val parts = (if (baseFolder.isBlank()) emptyList() else baseFolder.split('/')).toMutableList()
        for (seg in cleanTarget.split('/')) {
            when (seg) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(seg)
            }
        }
        return parts.joinToString("/")
    }

    private fun createPersistentProjectAssetDir(context: Context): File =
        File(File(context.filesDir, "project_assets"), "imp_${UUID.randomUUID().toString().take(12)}").apply { mkdirs() }

    private fun persistImageBytes(bytes: ByteArray, destDir: File, originalName: String): String? {
        if (bytes.size < 16) return null
        val ext = PixelLabStorage.detectResourceExtension(bytes).ifBlank {
            originalName.substringAfterLast('.', "png").lowercase(Locale.US).ifBlank { "png" }
        }
        val cleanStem = originalName.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "img" }
        val outFile = File(destDir, "${UUID.randomUUID().toString().take(8)}_$cleanStem.$ext")
        return runCatching {
            outFile.writeBytes(bytes)
            outFile.absolutePath
        }.getOrNull()
    }

    private fun persistBitmapAsPng(bmp: Bitmap, destDir: File, fileName: String): String? {
        val outFile = File(destDir, "${UUID.randomUUID().toString().take(8)}_$fileName")
        return runCatching {
            outFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (outFile.exists() && outFile.length() > 0L) outFile.absolutePath else null
        }.getOrNull()
    }

    private fun decodeImageBytesBounded(bytes: ByteArray, maxEdge: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val src = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
                return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val sw = info.size.width.coerceAtLeast(1)
                    val sh = info.size.height.coerceAtLeast(1)
                    if (maxOf(sw, sh) > maxEdge) {
                        val r = maxEdge.toFloat() / maxOf(sw, sh).toFloat()
                        decoder.setTargetSize(
                            (sw * r).roundToInt().coerceAtLeast(1),
                            (sh * r).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
            }
        }
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            var w = bounds.outWidth
            var h = bounds.outHeight
            while (maxOf(w / 2, h / 2) >= maxEdge) {
                w /= 2; h /= 2; sample *= 2
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
    }

    private fun decodeBaselineTiff(bytes: ByteArray, maxEdge: Int): Bitmap? = runCatching {
        if (bytes.size < 16) return@runCatching null
        val order = when {
            bytes[0] == 'I'.code.toByte() && bytes[1] == 'I'.code.toByte() -> ByteOrder.LITTLE_ENDIAN
            bytes[0] == 'M'.code.toByte() && bytes[1] == 'M'.code.toByte() -> ByteOrder.BIG_ENDIAN
            else -> return@runCatching null
        }
        val bb = ByteBuffer.wrap(bytes).order(order)
        if (bb.getShort(2).toInt() != 42) return@runCatching null
        val ifdOff = bb.getInt(4)
        if (ifdOff < 8 || ifdOff + 2 > bytes.size) return@runCatching null
        val count = bb.getShort(ifdOff).toInt() and 0xFFFF
        var w = 0; var h = 0; var spp = 3; var comp = 1
        var stripOff = -1; var stripBytes = 0
        for (i in 0 until count) {
            val pos = ifdOff + 2 + i * 12
            if (pos + 12 > bytes.size) break
            val tag = bb.getShort(pos).toInt() and 0xFFFF
            val type = bb.getShort(pos + 2).toInt() and 0xFFFF
            val cnt = bb.getInt(pos + 4)
            val valRaw = if (type == 3 && cnt == 1) (bb.getShort(pos + 8).toInt() and 0xFFFF) else bb.getInt(pos + 8)
            when (tag) {
                256 -> w = valRaw
                257 -> h = valRaw
                259 -> comp = valRaw
                273 -> stripOff = if (cnt == 1) valRaw else if (valRaw + 4 <= bytes.size) bb.getInt(valRaw) else -1
                277 -> spp = valRaw
                279 -> stripBytes = valRaw
            }
        }
        if (comp != 1 || w !in 1..8192 || h !in 1..8192 || stripOff < 0 || spp !in 1..4) return@runCatching null
        val needed = w * h * spp
        if (stripOff + needed > bytes.size) return@runCatching null
        val pixels = IntArray(w * h)
        var p = stripOff
        for (i in pixels.indices) {
            when (spp) {
                1 -> {
                    val v = bytes[p++].toInt() and 0xFF
                    pixels[i] = Color.rgb(v, v, v)
                }
                3 -> {
                    val r = bytes[p++].toInt() and 0xFF
                    val g = bytes[p++].toInt() and 0xFF
                    val b = bytes[p++].toInt() and 0xFF
                    pixels[i] = Color.rgb(r, g, b)
                }
                4 -> {
                    val r = bytes[p++].toInt() and 0xFF
                    val g = bytes[p++].toInt() and 0xFF
                    val b = bytes[p++].toInt() and 0xFF
                    val a = bytes[p++].toInt() and 0xFF
                    pixels[i] = Color.argb(a, r, g, b)
                }
            }
        }
        val raw = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        if (maxOf(w, h) > maxEdge) {
            val scale = maxEdge.toFloat() / maxOf(w, h).toFloat()
            Bitmap.createScaledBitmap(raw, (w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1), true)
                .also { if (it !== raw && !raw.isRecycled) raw.recycle() }
        } else raw
    }.getOrNull()

    private fun trimTransparentRegion(bmp: Bitmap): Pair<Bitmap, RectF>? {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if (((px[row + x] ushr 24) and 0xFF) > 2) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return null
        val cw = (maxX - minX + 1).coerceAtLeast(1)
        val ch = (maxY - minY + 1).coerceAtLeast(1)
        val cropped = Bitmap.createBitmap(bmp, minX, minY, cw, ch)
        return cropped to RectF(minX.toFloat(), minY.toFloat(), (minX + cw).toFloat(), (minY + ch).toFloat())
    }

    private fun parseHexColor(raw: String?): Int? {
        val clean = raw?.trim()?.removePrefix("#")?.takeIf { it.isNotEmpty() && !it.equals("auto", true) } ?: return null
        return runCatching {
            when (clean.length) {
                6 -> (0xFF000000.toInt() or clean.toInt(16))
                8 -> clean.toLong(16).toInt()
                else -> null
            }
        }.getOrNull()
    }

    private fun parseSvgColorHex(raw: String): Int? {
        val s = raw.trim().lowercase(Locale.US)
        if (s.isEmpty() || s == "none" || s == "transparent" || s.startsWith("url(")) return null
        if (s.startsWith("#") && s.length == 4) {
            val r = s[1]; val g = s[2]; val b = s[3]
            return runCatching { Color.parseColor("#$r$r$g$g$b$b") }.getOrNull()
        }
        return runCatching { Color.parseColor(s) }.getOrNull()
    }

    private fun applyColorAlpha(color: Int, alphaFrac: Float): Int {
        val a = (Color.alpha(color) * alphaFrac.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun parseSvgLen(raw: String, defaultVal: Float): Float {
        val clean = raw.trim().lowercase(Locale.US)
        if (clean.isBlank() || clean.endsWith("%")) return defaultVal
        val num = clean.replace(Regex("(px|pt|pc|mm|cm|in)$"), "").toFloatOrNull() ?: return defaultVal
        return when {
            clean.endsWith("pt") -> num * 1.3333f
            clean.endsWith("in") -> num * 96f
            clean.endsWith("cm") -> num * 37.795f
            clean.endsWith("mm") -> num * 3.7795f
            else -> num
        }
    }

    private fun parseCssInlineStyle(style: String): Map<String, String> {
        if (style.isBlank()) return emptyMap()
        val out = HashMap<String, String>()
        style.split(';').forEach { decl ->
            val idx = decl.indexOf(':')
            if (idx > 0) {
                val k = decl.substring(0, idx).trim().lowercase(Locale.US)
                val v = decl.substring(idx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) out[k] = v
            }
        }
        return out
    }

    private fun isRasterHeader(b: ByteArray, n: Int): Boolean {
        if (n < 4) return false
        if (b[0] == 0x89.toByte() && b[1] == 0x50.toByte() && b[2] == 0x4E.toByte() && b[3] == 0x47.toByte()) return true // PNG
        if (b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte()) return true // JPG
        if (b[0] == 'G'.code.toByte() && b[1] == 'I'.code.toByte() && b[2] == 'F'.code.toByte()) return true // GIF
        if (b[0] == 'B'.code.toByte() && b[1] == 'M'.code.toByte()) return true // BMP
        if ((b[0] == 'I'.code.toByte() && b[1] == 'I'.code.toByte() && b[2] == 42.toByte()) ||
            (b[0] == 'M'.code.toByte() && b[1] == 'M'.code.toByte() && b[3] == 42.toByte())
        ) return true // TIFF
        if (n >= 12 && b[0] == 'R'.code.toByte() && b[8] == 'W'.code.toByte() && b[9] == 'E'.code.toByte()) return true // WEBP
        if (n >= 12 && b[4] == 'f'.code.toByte() && b[5] == 't'.code.toByte() && b[6] == 'y'.code.toByte() && b[7] == 'p'.code.toByte()) return true // HEIC/HEIF
        return false
    }

    private fun looksLikePlainText(b: ByteArray, n: Int): Boolean {
        if (n <= 0) return false
        var bad = 0
        for (i in 0 until minOf(n, 512)) {
            val v = b[i].toInt() and 0xFF
            if (v == 0) return false
            if (v < 9 || (v in 14..31)) bad++
        }
        return bad == 0
    }

    private fun decodeTextBytesWithBom(bytes: ByteArray): String {
        return when {
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            else -> String(bytes, Charsets.UTF_8)
        }
    }

    private fun indexOfSequence(haystack: ByteArray, needle: ByteArray, startFrom: Int = 0): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        val limit = haystack.size - needle.size
        var i = startFrom.coerceAtLeast(0)
        while (i <= limit) {
            var match = true
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) {
                    match = false
                    break
                }
            }
            if (match) return i
            i++
        }
        return -1
    }
}
