package org.lumalab.app.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfDocument
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lumalab.app.model.*
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.roundToInt

data class ExportResult(
    val success: Boolean,
    val displayLocation: String,
    val errorMessage: String? = null
)

object ExportManager {
    private const val MAX_EXPORT_DIM = 4096

    private fun maxSafeExportDim(format: ExportFormat): Int = when (format) {
        ExportFormat.PSB -> 16384
        else -> 8192
    }

    fun parsePageIndices(totalPages: Int, currentIdx: Int, scope: ExportPageScope, customRange: String): List<Int> {
        if (totalPages <= 1 || scope == ExportPageScope.CURRENT_PAGE) {
            return listOf(currentIdx.coerceIn(0, (totalPages - 1).coerceAtLeast(0)))
        }
        if (scope == ExportPageScope.ALL_PAGES) {
            return (0 until totalPages).toList()
        }
        val parsed = LinkedHashSet<Int>()
        customRange.split(',').forEach { token ->
            val t = token.trim()
            if ('-' in t) {
                val parts = t.split('-')
                val a = parts.getOrNull(0)?.trim()?.toIntOrNull()
                val b = parts.getOrNull(1)?.trim()?.toIntOrNull()
                if (a != null && b != null) {
                    val lo = minOf(a, b).coerceIn(1, totalPages)
                    val hi = maxOf(a, b).coerceIn(1, totalPages)
                    for (p in lo..hi) parsed.add(p - 1)
                }
            } else {
                t.toIntOrNull()?.let { p ->
                    if (p in 1..totalPages) parsed.add(p - 1)
                }
            }
        }
        return if (parsed.isEmpty()) listOf(currentIdx.coerceIn(0, (totalPages - 1).coerceAtLeast(0))) else parsed.toList()
    }

    suspend fun exportProject(
        context: Context,
        state: ProjectState,
        format: ExportFormat,
        targetWidth: Int,
        targetHeight: Int,
        rawFileName: String,
        pageScope: ExportPageScope = ExportPageScope.CURRENT_PAGE,
        customRange: String = "1-${state.resolvedPages().size}",
        options: ExportOptions = ExportOptions(),
        onProgress: (step: String, fraction: Float) -> Unit = { _, _ -> }
    ): ExportResult = withContext(Dispatchers.IO) {
        val safeName = rawFileName.trim()
            .ifBlank { "LumaLab_${System.currentTimeMillis()}" }
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val baseName = safeName.substringBeforeLast('.')
        val allPages = state.resolvedPages()
        val pageIndices = parsePageIndices(allPages.size, state.currentPageIndex, pageScope, customRange)

        val maxLimit = maxSafeExportDim(format)
        val clampedDims = clampDimensions(targetWidth, targetHeight, maxLimit)
        val outW = clampedDims.first
        val outH = clampedDims.second
        val preserveAlpha = format != ExportFormat.JPEG
        val isCmykMode = options.colorMode.equals("CMYK", ignoreCase = true) || format == ExportFormat.CMYK_PDF

        try {
            onProgress("Preparing ${format.label} export...", 0.05f)
            when (format) {
                ExportFormat.PDF, ExportFormat.CMYK_PDF -> {
                    if (isCmykMode) {
                        val pageBitmaps = ArrayList<Bitmap>(pageIndices.size)
                        val pageLinks = ArrayList<List<PdfLinkRect>>(pageIndices.size)
                        val safeDpi = options.dpi.coerceIn(72, 1200).toFloat()
                        val wPt = outW.coerceAtLeast(1) * 72f / safeDpi
                        val hPt = outH.coerceAtLeast(1) * 72f / safeDpi
                        try {
                            pageIndices.forEachIndexed { seqIdx, pageIdx ->
                                onProgress("Rendering CMYK PDF page ${seqIdx + 1}/${pageIndices.size}", 0.1f + 0.55f * ((seqIdx + 1f) / pageIndices.size))
                                val pageState = state.pageProjectState(pageIdx)
                                pageBitmaps.add(renderScaledBitmap(pageState, outW, outH, preserveAlpha = false))
                                pageLinks.add(PdfLinkAnnotator.collectPageLinks(pageState, wPt, hPt))
                            }
                            onProgress("Separating /DeviceCMYK PDF (${options.dpi} DPI)...", 0.78f)
                            val cmykBytes = withContext(Dispatchers.Default) {
                                val raw = CmykPdfWriter.encodeCmykPdf(pageBitmaps, dpi = options.dpi)
                                val linked = PdfLinkAnnotator.injectLinksIntoPdf(raw, pageLinks)
                                PdfPrintOptimizer.optimizePdfToTargetSize(
                                    linked, state, pageIndices, outW, outH, options.targetPdfBytes, pageLinks, options.showBleedCropMarks
                                )
                            }
                            onProgress("Saving CMYK PDF atomically...", 0.92f)
                            saveBytesExport(context, cmykBytes, "$baseName.pdf", format, mimeOverride = "application/pdf", isMedia = false)
                        } finally {
                            pageBitmaps.forEach { if (!it.isRecycled) it.recycle() }
                        }
                    } else {
                        val pdf = PdfDocument()
                        val pageLinks = ArrayList<List<PdfLinkRect>>(pageIndices.size)
                        try {
                            pageIndices.forEachIndexed { seqIdx, pageIdx ->
                                onProgress("Rendering PDF page ${seqIdx + 1}/${pageIndices.size}", 0.1f + 0.7f * ((seqIdx + 1f) / pageIndices.size))
                                val pageState = state.pageProjectState(pageIdx)
                                val bleedPad = if (options.showBleedCropMarks) (minOf(outW, outH) * 0.025f).roundToInt().coerceIn(8, 72) else 0
                                val pageW = outW + bleedPad * 2
                                val pageH = outH + bleedPad * 2
                                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, seqIdx + 1).create()
                                val page = pdf.startPage(pageInfo)
                                if (bleedPad > 0) {
                                    page.canvas.save()
                                    page.canvas.translate(bleedPad.toFloat(), bleedPad.toFloat())
                                    renderVectorPdfPage(page.canvas, pageState, outW, outH)
                                    page.canvas.restore()
                                    PdfPrintOptimizer.drawBleedCropMarks(page.canvas, pageW.toFloat(), pageH.toFloat(), bleedPad.toFloat())
                                } else {
                                    renderVectorPdfPage(page.canvas, pageState, outW, outH)
                                }
                                pdf.finishPage(page)
                                pageLinks.add(PdfLinkAnnotator.collectPageLinks(pageState, pageW.toFloat(), pageH.toFloat()))
                            }
                            onProgress("Saving PDF atomically...", 0.9f)
                            val rawPdf = java.io.ByteArrayOutputStream().apply { pdf.writeTo(this) }.toByteArray()
                            val linkedPdf = PdfLinkAnnotator.injectLinksIntoPdf(rawPdf, pageLinks)
                            val finalPdf = PdfPrintOptimizer.optimizePdfToTargetSize(
                                linkedPdf, state, pageIndices, outW, outH, options.targetPdfBytes, pageLinks, options.showBleedCropMarks
                            )
                            saveBytesExport(context, finalPdf, "$baseName.pdf", ExportFormat.PDF, isMedia = false)
                        } finally {
                            pdf.close()
                        }
                    }
                }
                ExportFormat.SVG -> {
                    if (pageIndices.size == 1) {
                        onProgress("Generating vector SVG...", 0.4f)
                        val svgText = SvgExporter.exportProjectToSvg(state.pageProjectState(pageIndices.first()), outW, outH)
                        onProgress("Writing SVG atomically...", 0.85f)
                        saveBytesExport(context, svgText.toByteArray(Charsets.UTF_8), "$baseName.svg", format, isMedia = false)
                    } else {
                        var lastRes = ExportResult(true, PixelLabStorage.LUMALAB_SVG_DIR.absolutePath)
                        for ((seq, pageIdx) in pageIndices.withIndex()) {
                            onProgress("Exporting SVG ${seq + 1}/${pageIndices.size}", (seq + 1f) / pageIndices.size)
                            val svgText = SvgExporter.exportProjectToSvg(state.pageProjectState(pageIdx), outW, outH)
                            lastRes = saveBytesExport(context, svgText.toByteArray(Charsets.UTF_8), "${baseName}_${pageIdx + 1}.svg", format, isMedia = false)
                            if (!lastRes.success) return@withContext lastRes
                        }
                        ExportResult(true, "${PixelLabStorage.LUMALAB_SVG_DIR.absolutePath}/${baseName}_1..${pageIndices.last() + 1}.svg")
                    }
                }
                ExportFormat.EPS -> {
                    var lastRes = ExportResult(true, PixelLabStorage.exportDirForFormat(format).absolutePath)
                    pageIndices.forEachIndexed { seqIdx, pageIdx ->
                        onProgress("Exporting EPS Artboard ${seqIdx + 1}/${pageIndices.size}...", (seqIdx + 0.5f) / pageIndices.size.coerceAtLeast(1))
                        val epsText = withContext(Dispatchers.Default) {
                            CanonicalFileEngine.exportProjectToEpsLevel3(state.pageProjectState(pageIdx), outW, outH, options)
                        }
                        val fname = if (pageIndices.size == 1) "$baseName.eps" else "${baseName}_Artboard_${pageIdx + 1}.eps"
                        lastRes = saveBytesExport(context, epsText.toByteArray(Charsets.UTF_8), fname, format, isMedia = false)
                        if (!lastRes.success) return@withContext lastRes
                    }
                    if (pageIndices.size == 1) lastRes
                    else ExportResult(true, "${PixelLabStorage.exportDirForFormat(format).absolutePath}/${baseName}_Artboard_1..${pageIndices.size}.eps")
                }
                ExportFormat.AI -> {
                    var lastRes = ExportResult(true, PixelLabStorage.exportDirForFormat(format).absolutePath)
                    pageIndices.forEachIndexed { seqIdx, pageIdx ->
                        onProgress("Exporting AI Artboard ${seqIdx + 1}/${pageIndices.size}...", (seqIdx + 0.5f) / pageIndices.size.coerceAtLeast(1))
                        val aiBytes = withContext(Dispatchers.Default) {
                            CanonicalFileEngine.exportProjectToAiPdf15(state.pageProjectState(pageIdx), outW, outH, options)
                        }
                        val fname = if (pageIndices.size == 1) "$baseName.ai" else "${baseName}_Artboard_${pageIdx + 1}.ai"
                        lastRes = saveBytesExport(context, aiBytes, fname, format, isMedia = false)
                        if (!lastRes.success) return@withContext lastRes
                    }
                    if (pageIndices.size == 1) lastRes
                    else ExportResult(true, "${PixelLabStorage.exportDirForFormat(format).absolutePath}/${baseName}_Artboard_1..${pageIndices.size}.ai")
                }
                ExportFormat.PSD, ExportFormat.PSB -> {
                    val isPsb = format == ExportFormat.PSB
                    var lastRes = ExportResult(true, PixelLabStorage.exportDirForFormat(format).absolutePath)
                    pageIndices.forEachIndexed { seqIdx, pageIdx ->
                        val targetPage = state.pageProjectState(pageIdx)
                        val fname = if (pageIndices.size == 1) "$baseName.${format.extension}" else "${baseName}_Artboard_${pageIdx + 1}.${format.extension}"
                        onProgress("Exporting ${format.label} Artboard ${seqIdx + 1}/${pageIndices.size}...", (seqIdx + 0.5f) / pageIndices.size.coerceAtLeast(1))
                        if (PixelLabStorage.ensureLumaLabDirs(context)) {
                            val targetDir = PixelLabStorage.exportDirForFormat(format).apply { mkdirs() }
                            val outFile = File(targetDir, fname)
                            CanonicalFileEngine.writeAtomicVerified(outFile, format) { tmpFile ->
                                withContext(Dispatchers.Default) {
                                    CanonicalFileEngine.exportPsdOrPsbStreaming(targetPage, tmpFile, outW, outH, isPsb, options, onProgress)
                                }
                            }
                            PixelLabStorage.scanFile(context, outFile, format.mimeType)
                            lastRes = ExportResult(true, outFile.absolutePath)
                        } else {
                            val tmpScratch = File(context.cacheDir, "stream_${System.nanoTime()}.${format.extension}")
                            try {
                                withContext(Dispatchers.Default) {
                                    CanonicalFileEngine.exportPsdOrPsbStreaming(targetPage, tmpScratch, outW, outH, isPsb, options, onProgress)
                                }
                                if (!CanonicalFileEngine.validateExportedFile(tmpScratch, format)) {
                                    return@withContext ExportResult(false, "", "${format.label} verification failed")
                                }
                                lastRes = saveBytesExport(context, tmpScratch.readBytes(), fname, format, isMedia = false)
                            } finally {
                                tmpScratch.delete()
                            }
                        }
                        if (!lastRes.success) return@withContext lastRes
                    }
                    if (pageIndices.size == 1) lastRes
                    else ExportResult(true, "${PixelLabStorage.exportDirForFormat(format).absolutePath}/${baseName}_Artboard_1..${pageIndices.size}.${format.extension}")
                }
                ExportFormat.LLP, ExportFormat.LUMA -> {
                    onProgress("Packaging .${format.extension} bundle...", 0.45f)
                    val tmpOut = File(context.cacheDir, "$baseName.${System.nanoTime()}.${format.extension}.tmp")
                    try {
                        val ok = ProjectSerializer.writeLlpZipFromState(state, tmpOut, context) &&
                            CanonicalFileEngine.validateExportedFile(tmpOut, format)
                        if (!ok) {
                            return@withContext ExportResult(false, "", "Failed writing .${format.extension} bundle")
                        }
                        onProgress("Saving to Downloads/LumaLab/...", 0.85f)
                        saveBytesExport(context, tmpOut.readBytes(), "$baseName.${format.extension}", format, isMedia = false)
                    } finally {
                        tmpOut.delete()
                    }
                }
                ExportFormat.PPTX -> {
                    onProgress("Building PowerPoint slides (.pptx)...", 0.45f)
                    val pptxBytes = withContext(Dispatchers.Default) {
                        UniversalExporters.exportProjectToPptx(state, outW, outH, pageIndices)
                    }
                    onProgress("Saving .pptx atomically...", 0.88f)
                    saveBytesExport(context, pptxBytes, "$baseName.pptx", format, isMedia = false)
                }
                ExportFormat.DOCX -> {
                    onProgress("Building Word document (.docx)...", 0.45f)
                    val docxBytes = withContext(Dispatchers.Default) {
                        UniversalExporters.exportProjectToDocx(state, outW, outH, pageIndices)
                    }
                    onProgress("Saving .docx atomically...", 0.88f)
                    saveBytesExport(context, docxBytes, "$baseName.docx", format, isMedia = false)
                }
                ExportFormat.PLP -> {
                    onProgress("Packaging .PLP archive...", 0.45f)
                    val plpDir = if (PixelLabStorage.ensureLumaLabDirs(context)) {
                        PixelLabStorage.LUMALAB_PLP_DIR.apply { mkdirs() }
                    } else {
                        File(context.cacheDir, "exports").apply { mkdirs() }
                    }
                    val outFile = File(plpDir, "$baseName.plp")
                    val tmpFile = File(plpDir, "$baseName.${System.nanoTime()}.plp.tmp")
                    val ok = ProjectSerializer.writePlpZipFromState(state, tmpFile, context) &&
                        CanonicalFileEngine.validateExportedFile(tmpFile, ExportFormat.PLP)
                    if (ok) {
                        if (outFile.exists()) outFile.delete()
                        if (!tmpFile.renameTo(outFile)) {
                            tmpFile.copyTo(outFile, overwrite = true)
                            tmpFile.delete()
                        }
                        onProgress("Complete", 1f)
                        PixelLabStorage.scanFile(context, outFile, format.mimeType)
                        ExportResult(true, outFile.absolutePath)
                    } else {
                        tmpFile.delete()
                        ExportResult(false, "", "Failed writing .PLP archive")
                    }
                }
                ExportFormat.PST -> {
                    onProgress("Packaging .PST text style...", 0.45f)
                    val pstDir = if (PixelLabStorage.ensureLumaLabDirs(context)) {
                        PixelLabStorage.LUMALAB_TEXT_STYLES_DIR.apply { mkdirs() }
                    } else {
                        File(context.cacheDir, "exports").apply { mkdirs() }
                    }
                    val outFile = File(pstDir, "$baseName.pst")
                    val tmpFile = File(pstDir, "$baseName.${System.nanoTime()}.pst.tmp")
                    val ok = ProjectSerializer.writePstZipFromState(state, tmpFile, context) &&
                        CanonicalFileEngine.validateExportedFile(tmpFile, ExportFormat.PST)
                    if (ok) {
                        if (outFile.exists()) outFile.delete()
                        if (!tmpFile.renameTo(outFile)) {
                            tmpFile.copyTo(outFile, overwrite = true)
                            tmpFile.delete()
                        }
                        onProgress("Complete", 1f)
                        PixelLabStorage.scanFile(context, outFile, format.mimeType)
                        ExportResult(true, outFile.absolutePath)
                    } else {
                        tmpFile.delete()
                        ExportResult(false, "", "Failed writing .PST archive")
                    }
                }
                ExportFormat.ZIP -> {
                    if (pageIndices.size == 1) {
                        onProgress("Rendering layers & manifest...", 0.45f)
                        val zipBytes = withContext(Dispatchers.Default) {
                            UniversalExporters.exportProjectToLayerZip(state.pageProjectState(pageIndices.first()), outW, outH)
                        }
                        onProgress("Saving ZIP atomically...", 0.88f)
                        saveBytesExport(context, zipBytes, "$baseName.zip", format, isMedia = false)
                    } else {
                        var lastRes = ExportResult(true, PixelLabStorage.LUMALAB_ROOT_DIR.absolutePath)
                        for ((seq, pageIdx) in pageIndices.withIndex()) {
                            onProgress("Packing ZIP page ${seq + 1}/${pageIndices.size}...", (seq + 1f) / pageIndices.size)
                            val zipBytes = withContext(Dispatchers.Default) {
                                UniversalExporters.exportProjectToLayerZip(state.pageProjectState(pageIdx), outW, outH)
                            }
                            lastRes = saveBytesExport(context, zipBytes, "${baseName}_Page${pageIdx + 1}.zip", format, isMedia = false)
                            if (!lastRes.success) return@withContext lastRes
                        }
                        lastRes
                    }
                }
                else -> {
                    val resLabel = when {
                        maxOf(outW, outH) >= 7000 -> "8K"
                        maxOf(outW, outH) >= 5800 -> "6K"
                        maxOf(outW, outH) >= 3800 -> "4K"
                        else -> "${outW}×${outH}"
                    }
                    if (pageIndices.size == 1) {
                        onProgress("Rendering $resLabel (${outW}×${outH})...", 0.35f)
                        val rawPageState = state.pageProjectState(pageIndices.first())
                        val pageState = if (options.transparentBg && preserveAlpha) {
                            rawPageState.copy(background = CanvasBackground.Transparent)
                        } else rawPageState
                        val bmp = renderScaledBitmap(pageState, outW, outH, preserveAlpha)
                        try {
                            onProgress("Saving ${format.label} atomically...", 0.85f)
                            exportImageToMediaStore(context, bmp, format, "$baseName.${format.extension}", options)
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                    } else {
                        var lastRes = ExportResult(true, PixelLabStorage.LUMALAB_ROOT_DIR.absolutePath)
                        for ((seq, pageIdx) in pageIndices.withIndex()) {
                            onProgress("Exporting $resLabel page ${seq + 1}/${pageIndices.size}", (seq + 1f) / pageIndices.size)
                            val rawPageState = state.pageProjectState(pageIdx)
                            val pageState = if (options.transparentBg && preserveAlpha) {
                                rawPageState.copy(background = CanvasBackground.Transparent)
                            } else rawPageState
                            val bmp = renderScaledBitmap(pageState, outW, outH, preserveAlpha)
                            try {
                                val pageFileName = "${baseName}_${pageIdx + 1}.${format.extension}"
                                lastRes = exportImageToMediaStore(context, bmp, format, pageFileName, options)
                                if (!lastRes.success) return@withContext lastRes
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }
                        ExportResult(true, "${PixelLabStorage.LUMALAB_ROOT_DIR.absolutePath}/${baseName}_1..${pageIndices.last() + 1}.${format.extension}")
                    }
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            ExportResult(false, "", t.message ?: "Export failed")
        }
    }

    suspend fun shareProjectAsPng(context: Context, state: ProjectState): Intent? = withContext(Dispatchers.IO) {
        var bmp: Bitmap? = null
        try {
            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(exportsDir, "LumaLab_Share_${System.currentTimeMillis()}.png")
            val dims = clampDimensions(state.canvasWidth, state.canvasHeight, 2048)
            bmp = renderScaledBitmap(state, dims.first, dims.second, preserveAlpha = true)
            FileOutputStream(outFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = android.content.ClipData.newRawUri("", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (_: Throwable) {
            null
        } finally {
            bmp?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    suspend fun shareSavedProjectAsFormat(
        context: Context,
        fileName: String,
        format: ExportFormat
    ): Intent? = withContext(Dispatchers.IO) {
        try {
            val state = MyProjectsRepository.loadPreset(context, fileName) ?: return@withContext null
            val base = state.projectName.trim().ifBlank { "LumaLab_Project" }
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            shareExportedProject(
                context = context,
                state = state,
                format = format,
                targetWidth = state.canvasWidth,
                targetHeight = state.canvasHeight,
                rawFileName = base,
                pageScope = ExportPageScope.CURRENT_PAGE,
                customRange = "1"
            )
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun shareExportedProject(
        context: Context,
        state: ProjectState,
        format: ExportFormat,
        targetWidth: Int,
        targetHeight: Int,
        rawFileName: String,
        pageScope: ExportPageScope,
        customRange: String,
        options: ExportOptions = ExportOptions()
    ): Intent? = withContext(Dispatchers.IO) {
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val base = rawFileName.trim().ifBlank { "LumaLab_Export" }
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .substringBeforeLast('.')
        val allPages = state.resolvedPages()
        val pageIndices = parsePageIndices(allPages.size, state.currentPageIndex, pageScope, customRange)
        val maxLimit = maxSafeExportDim(format)
        val dims = clampDimensions(targetWidth, targetHeight, maxLimit)
        val isCmykMode = options.colorMode.equals("CMYK", ignoreCase = true) || format == ExportFormat.CMYK_PDF
        try {
            var mime = format.mimeType
            val generatedFiles = ArrayList<File>()

            when (format) {
                ExportFormat.PDF, ExportFormat.CMYK_PDF -> {
                    val outFile = File(exportsDir, "$base.pdf")
                    if (isCmykMode) {
                        val pageBitmaps = ArrayList<Bitmap>(pageIndices.size)
                        val pageLinks = ArrayList<List<PdfLinkRect>>(pageIndices.size)
                        val safeDpi = options.dpi.coerceIn(72, 1200).toFloat()
                        val wPt = dims.first.coerceAtLeast(1) * 72f / safeDpi
                        val hPt = dims.second.coerceAtLeast(1) * 72f / safeDpi
                        try {
                            pageIndices.forEach { pageIdx ->
                                val pState = state.pageProjectState(pageIdx)
                                pageBitmaps.add(renderScaledBitmap(pState, dims.first, dims.second, preserveAlpha = false))
                                pageLinks.add(PdfLinkAnnotator.collectPageLinks(pState, wPt, hPt))
                            }
                            val rawCmyk = CmykPdfWriter.encodeCmykPdf(pageBitmaps, dpi = options.dpi)
                            outFile.writeBytes(PdfLinkAnnotator.injectLinksIntoPdf(rawCmyk, pageLinks))
                        } finally {
                            pageBitmaps.forEach { if (!it.isRecycled) it.recycle() }
                        }
                    } else {
                        val pdf = PdfDocument()
                        val pageLinks = ArrayList<List<PdfLinkRect>>(pageIndices.size)
                        try {
                            pageIndices.forEachIndexed { seqIdx, pageIdx ->
                                val pState = state.pageProjectState(pageIdx)
                                val info = PdfDocument.PageInfo.Builder(dims.first, dims.second, seqIdx + 1).create()
                                val page = pdf.startPage(info)
                                renderVectorPdfPage(page.canvas, pState, dims.first, dims.second)
                                pdf.finishPage(page)
                                pageLinks.add(PdfLinkAnnotator.collectPageLinks(pState, dims.first.toFloat(), dims.second.toFloat()))
                            }
                            val rawPdf = java.io.ByteArrayOutputStream().apply { pdf.writeTo(this) }.toByteArray()
                            outFile.writeBytes(PdfLinkAnnotator.injectLinksIntoPdf(rawPdf, pageLinks))
                        } finally {
                            pdf.close()
                        }
                    }
                    mime = "application/pdf"
                    generatedFiles.add(outFile)
                }
                ExportFormat.LLP, ExportFormat.LUMA -> {
                    val outFile = File(exportsDir, "$base.${format.extension}")
                    if (!ProjectSerializer.writeLlpZipFromState(state, outFile, context)) return@withContext null
                    generatedFiles.add(outFile)
                }
                ExportFormat.PPTX -> {
                    val outFile = File(exportsDir, "$base.pptx")
                    val bytes = withContext(Dispatchers.Default) {
                        UniversalExporters.exportProjectToPptx(state, dims.first, dims.second, pageIndices)
                    }
                    outFile.writeBytes(bytes)
                    generatedFiles.add(outFile)
                }
                ExportFormat.DOCX -> {
                    val outFile = File(exportsDir, "$base.docx")
                    val bytes = withContext(Dispatchers.Default) {
                        UniversalExporters.exportProjectToDocx(state, dims.first, dims.second, pageIndices)
                    }
                    outFile.writeBytes(bytes)
                    generatedFiles.add(outFile)
                }
                ExportFormat.PLP -> {
                    val outFile = File(exportsDir, "$base.plp")
                    if (!ProjectSerializer.writePlpZipFromState(state, outFile, context)) return@withContext null
                    generatedFiles.add(outFile)
                }
                ExportFormat.PST -> {
                    val outFile = File(exportsDir, "$base.pst")
                    if (!ProjectSerializer.writePstZipFromState(state, outFile, context)) return@withContext null
                    generatedFiles.add(outFile)
                }
                else -> {
                    pageIndices.forEach { pageIdx ->
                        val pState = state.pageProjectState(pageIdx)
                        val fname = if (pageIndices.size == 1) "$base.${format.extension}" else "${base}_Artboard_${pageIdx + 1}.${format.extension}"
                        val outFile = File(exportsDir, fname)
                        when (format) {
                            ExportFormat.SVG -> {
                                outFile.writeText(SvgExporter.exportProjectToSvg(pState, dims.first, dims.second), Charsets.UTF_8)
                            }
                            ExportFormat.EPS -> {
                                outFile.writeText(CanonicalFileEngine.exportProjectToEpsLevel3(pState, dims.first, dims.second), Charsets.UTF_8)
                            }
                            ExportFormat.AI -> {
                                outFile.writeBytes(CanonicalFileEngine.exportProjectToAiPdf15(pState, dims.first, dims.second))
                            }
                            ExportFormat.PSD, ExportFormat.PSB -> {
                                CanonicalFileEngine.exportPsdOrPsbStreaming(pState, outFile, dims.first, dims.second, isPsb = (format == ExportFormat.PSB))
                            }
                            ExportFormat.ZIP -> {
                                outFile.writeBytes(UniversalExporters.exportProjectToLayerZip(pState, dims.first, dims.second))
                            }
                            else -> {
                                val targetPageState = if (options.transparentBg && format != ExportFormat.JPEG) {
                                    pState.copy(background = CanvasBackground.Transparent)
                                } else pState
                                val bmp = renderScaledBitmap(targetPageState, dims.first, dims.second, preserveAlpha = format != ExportFormat.JPEG && !(format == ExportFormat.TIFF && isCmykMode))
                                try {
                                    val (bytes, actualMime) = encodeRasterBitmap(bmp, format, options)
                                    mime = actualMime
                                    outFile.writeBytes(bytes)
                                } finally {
                                    if (!bmp.isRecycled) bmp.recycle()
                                }
                            }
                        }
                        generatedFiles.add(outFile)
                    }
                }
            }

            if (generatedFiles.isEmpty()) return@withContext null
            val uris = ArrayList<android.net.Uri>(generatedFiles.size)
            for (f in generatedFiles) {
                uris.add(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f))
            }

            if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                    clipData = android.content.ClipData.newRawUri("", uris.first())
                    putExtra(Intent.EXTRA_SUBJECT, generatedFiles.first().name)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } else {
                val clip = android.content.ClipData.newRawUri("", uris.first())
                for (u in uris.drop(1)) {
                    clip.addItem(android.content.ClipData.Item(u))
                }
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = mime
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                    clipData = clip
                    putExtra(Intent.EXTRA_SUBJECT, "$base (${uris.size} Artboards)")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Draws directly onto Android's native vector PdfDocument.Page.canvas without pre-rasterizing
     * the page into a flat bitmap, keeping TextLayer, ShapeLayer, BezierLayer, ArrowLayer,
     * DrawingLayer, and VectorLayer infinitely sharp at any zoom level.
     */
    internal fun renderVectorPdfPage(
        pdfCanvas: Canvas,
        state: ProjectState,
        outW: Int,
        outH: Int
    ) {
        val cw = state.canvasWidth.toFloat().coerceAtLeast(1f)
        val ch = state.canvasHeight.toFloat().coerceAtLeast(1f)
        val sx = outW.toFloat() / cw
        val sy = outH.toFloat() / ch

        pdfCanvas.save()
        pdfCanvas.scale(sx, sy)
        if (state.background is CanvasBackground.Transparent) {
            pdfCanvas.drawColor(Color.WHITE)
        }
        val hasClippingOrPixelBlend = state.layers.any {
            it.isVisible && (it.isClippedToBelow || it.blendMode != LayerBlendMode.NORMAL)
        }
        if (hasClippingOrPixelBlend) {
            CanvasRenderer.renderProject(pdfCanvas, state, MAX_EXPORT_DIM, synchronous = true)
            pdfCanvas.restore()
            return
        }

        // Vector-first direct PDF draw path: apply GlobalEffects ONLY to Background
        pdfCanvas.clipRect(0f, 0f, cw, ch)
        CanvasRenderer.renderBackgroundWithEffects(pdfCanvas, state, MAX_EXPORT_DIM, synchronous = true)

        // Layers
        val byId = state.layers.associateBy { it.id }
        for (layer in state.layers) {
            if (layer is GroupLayer) continue
            if (!LayerGroupUtils.isEffectivelyVisible(layer, byId)) continue
            val effOpacity = LayerGroupUtils.effectiveOpacity(layer, byId)
            val effLayer = if (effOpacity < 0.995f) layer.withCommon(opacity = effOpacity) else layer
            val canDrawPureVectorText = effLayer is TextLayer &&
                !effLayer.psFilter.isActive() &&
                !effLayer.emboss.enabled &&
                !effLayer.reflectionEnabled &&
                !effLayer.shadow.enabled &&
                !effLayer.innerShadow.enabled &&
                !effLayer.is3dTextEnabled &&
                !effLayer.shadow3dEnabled &&
                abs(effLayer.curveAngle) <= 1f &&
                effLayer.colorSpans.isEmpty() &&
                effLayer.fontSpans.isEmpty() &&
                effLayer.texturePath.isNullOrBlank()

            if (canDrawPureVectorText) {
                drawVectorTextOutlineInPdf(pdfCanvas, effLayer as TextLayer)
            } else {
                // Delegate directly onto pdfCanvas (CanvasRenderer draws shapes, arrows, beziers, vectors, drawings as native Paths, and images at 4096px)
                val singleState = state.copy(
                    background = CanvasBackground.Transparent,
                    layers = listOf(effLayer),
                    globalEffects = GlobalEffects()
                )
                CanvasRenderer.renderProject(pdfCanvas, singleState, MAX_EXPORT_DIM, synchronous = true)
            }
        }

        pdfCanvas.restore()
    }

    private fun drawVectorTextOutlineInPdf(pdfCanvas: Canvas, layer: TextLayer) {
        val typeface = FontManager.resolveTypeface(layer.fontKey, layer.isBold, layer.isItalic)
        val rawText = layer.text.ifEmpty { " " }
        val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = layer.fontSize
            isUnderlineText = layer.isUnderline
            isStrikeThruText = layer.isStrikethrough
            letterSpacing = if (CanvasRenderer.isCursiveRtlScript(rawText)) 0f else layer.letterSpacing
            style = Paint.Style.FILL
            color = layer.color
        }
        val availW = (layer.width - layer.paddingH * 2f).roundToInt().coerceAtLeast(32)
        val layoutAlign = CanvasRenderer.resolveStaticLayoutAlignment(rawText, layer.alignment)
        val layout = StaticLayout.Builder.obtain(rawText, 0, rawText.length, fillPaint, availW)
            .setAlignment(layoutAlign)
            .setLineSpacing(0f, layer.lineSpacing)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setIncludePad(true)
            .apply {
                if (layer.alignment == TextAlignMode.JUSTIFY) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
                    } else {
                        @Suppress("WrongConstant")
                        setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                    }
                }
            }
            .build()

        val totalHeight = layout.height.toFloat().coerceAtLeast(layer.fontSize * 1.15f)
        val maxLineW = (0 until layout.lineCount).maxOfOrNull { layout.getLineWidth(it) } ?: 12f

        pdfCanvas.save()
        pdfCanvas.translate(layer.x, layer.y)
        pdfCanvas.rotate(layer.rotation)
        pdfCanvas.scale(layer.scaleX, layer.scaleY)

        if (layer.opacity < 0.995f) {
            val alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
            fillPaint.alpha = (fillPaint.alpha * alpha) / 255
        }

        if (layer.textBgColor != null || layer.textBgGradient != null) {
            val padL = layer.paddingLeft.coerceAtLeast(0f)
            val padR = layer.paddingRight.coerceAtLeast(0f)
            val padT = layer.paddingTop.coerceAtLeast(0f)
            val padB = layer.paddingBottom.coerceAtLeast(0f)
            val bgW = if (layer.alignment == TextAlignMode.JUSTIFY || layer.alignment == TextAlignMode.JUSTIFY_ALL) availW.toFloat() else maxLineW
            val bgLeft = when (layer.alignment) {
                TextAlignMode.LEFT, TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL -> -availW / 2f - padL
                TextAlignMode.CENTER, TextAlignMode.JUSTIFY_CENTER -> -bgW / 2f - padL
                TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> availW / 2f - bgW - padL
            }
            val bgRight = when (layer.alignment) {
                TextAlignMode.LEFT, TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL -> -availW / 2f + bgW + padR
                TextAlignMode.CENTER, TextAlignMode.JUSTIFY_CENTER -> bgW / 2f + padR
                TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> availW / 2f + padR
            }
            val bgRect = android.graphics.RectF(bgLeft, -totalHeight / 2f - padT, bgRight, totalHeight / 2f + padB)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                if (layer.textBgGradient != null) {
                    shader = CanvasRenderer.buildGradientShader(layer.textBgGradient, bgRect.left, bgRect.top, bgRect.right, bgRect.bottom)
                } else {
                    color = layer.textBgColor ?: 0
                }
            }
            pdfCanvas.drawRoundRect(bgRect, layer.textBgRadius, layer.textBgRadius, bgPaint)
        }

        if (layer.gradient != null) {
            fillPaint.shader = CanvasRenderer.buildGradientShader(layer.gradient, -availW / 2f, -totalHeight / 2f, availW / 2f, totalHeight / 2f)
        }

        val combinedPath = Path()
        val linePath = Path()
        val originX = -availW / 2f
        val originY = -layout.height / 2f
        for (i in 0 until layout.lineCount) {
            val s = layout.getLineStart(i)
            val e = layout.getLineEnd(i)
            val lineStr = rawText.substring(s, e).trimEnd('\n', '\r')
            if (lineStr.isEmpty()) continue
            linePath.reset()
            fillPaint.getTextPath(lineStr, 0, lineStr.length, originX + layout.getLineLeft(i), originY + layout.getLineBaseline(i), linePath)
            combinedPath.addPath(linePath)
        }

        if (layer.stroke.enabled && layer.stroke.width > 0f) {
            val stPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = layer.stroke.width * 2f
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
                color = layer.stroke.color
                if (layer.opacity < 0.995f) alpha = (alpha * layer.opacity).roundToInt().coerceIn(0, 255)
            }
            pdfCanvas.drawPath(combinedPath, stPaint)
        }
        pdfCanvas.drawPath(combinedPath, fillPaint)
        pdfCanvas.restore()
    }

    suspend fun shareSavedProjectAsPlp(context: Context, fileName: String): Intent? =
        shareSavedProjectsAsPlp(context, listOf(fileName))

    suspend fun shareSavedProjectsAsPlp(context: Context, fileKeys: List<String>): Intent? = withContext(Dispatchers.IO) {
        try {
            if (fileKeys.isEmpty()) return@withContext null
            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val usedNames = HashSet<String>(fileKeys.size)
            val generatedFiles = ArrayList<File>(fileKeys.size)

            for (fileKey in fileKeys) {
                val loadedState = runCatching { MyProjectsRepository.loadPreset(context, fileKey) }.getOrNull()
                val rawName = loadedState?.projectName
                    ?: MyProjectsRepository.resolveSourceFile(context, fileKey)?.nameWithoutExtension
                    ?: fileKey.substringAfterLast('/').substringBeforeLast('.')
                var safeBase = rawName.trim().ifBlank { "LumaLab_Project" }
                    .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    .removeSuffix(".plp")
                    .ifBlank { "LumaLab_Project" }
                if (!usedNames.add(safeBase.lowercase())) {
                    var idx = 2
                    while (!usedNames.add("${safeBase}_$idx".lowercase())) idx++
                    safeBase = "${safeBase}_$idx"
                }
                val outFile = File(exportsDir, "$safeBase.plp")
                val ok = if (loadedState != null) {
                    ProjectSerializer.writePlpZipFromState(loadedState.withSyncedActivePage(), outFile, context)
                } else false

                if (ok && outFile.exists() && outFile.length() > 0L) {
                    generatedFiles.add(outFile)
                } else {
                    val srcFile = MyProjectsRepository.resolveSourceFile(context, fileKey)
                        ?.takeIf { it.exists() && it.isFile && it.name.endsWith(".plp", ignoreCase = true) }
                    if (srcFile != null) {
                        srcFile.copyTo(outFile, overwrite = true)
                        if (outFile.exists() && outFile.length() > 0L) {
                            generatedFiles.add(outFile)
                        }
                    }
                }
            }

            if (generatedFiles.isEmpty()) return@withContext null
            val uris = ArrayList<Uri>(generatedFiles.size)
            for (f in generatedFiles) {
                uris.add(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f))
            }

            if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = "application/octet-stream"
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                    clipData = android.content.ClipData.newRawUri(generatedFiles.first().name, uris.first())
                    putExtra(Intent.EXTRA_SUBJECT, generatedFiles.first().name)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } else {
                val clip = android.content.ClipData.newRawUri(generatedFiles.first().name, uris.first())
                for (i in 1 until uris.size) {
                    clip.addItem(android.content.ClipData.Item(uris[i]))
                }
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "application/octet-stream"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                    clipData = clip
                    putExtra(Intent.EXTRA_SUBJECT, "${uris.size} LumaLab Projects (.plp)")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun createCameraTempUri(context: Context): Uri {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "cam_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    private fun renderScaledBitmap(
        state: ProjectState,
        outW: Int,
        outH: Int,
        preserveAlpha: Boolean
    ): Bitmap {
        var curW = outW.coerceAtLeast(16)
        var curH = outH.coerceAtLeast(16)
        var lastOom: OutOfMemoryError? = null
        if (curW.toLong() * curH.toLong() > 16_000_000L) {
            CanvasRenderer.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
            System.gc()
        }
        for (attempt in 0..3) {
            var bmp: Bitmap? = null
            try {
                bmp = Bitmap.createBitmap(curW, curH, Bitmap.Config.ARGB_8888)
                val sx = curW.toFloat() / state.canvasWidth.toFloat().coerceAtLeast(1f)
                val sy = curH.toFloat() / state.canvasHeight.toFloat().coerceAtLeast(1f)
                val renderDim = maxOf(curW, curH).coerceIn(MAX_EXPORT_DIM, 8192)
                try {
                    val canvas = Canvas(bmp)
                    if (!preserveAlpha && state.background is CanvasBackground.Transparent) {
                        canvas.drawColor(Color.WHITE)
                    }
                    canvas.save()
                    canvas.scale(sx, sy)
                    CanvasRenderer.renderProject(canvas, state, renderDim, synchronous = true)
                    canvas.restore()
                    return bmp
                } catch (renderOom: OutOfMemoryError) {
                    // Try 4-strip clipped rendering onto the already allocated output bitmap
                    CanvasRenderer.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
                    System.gc()
                    bmp.eraseColor(if (!preserveAlpha && state.background is CanvasBackground.Transparent) Color.WHITE else Color.TRANSPARENT)
                    val strips = 4
                    val canvas = Canvas(bmp)
                    for (s in 0 until strips) {
                        val y0 = (curH * s) / strips
                        val y1 = (curH * (s + 1)) / strips
                        if (y1 <= y0) continue
                        canvas.save()
                        canvas.clipRect(0f, y0.toFloat(), curW.toFloat(), y1.toFloat())
                        canvas.scale(sx, sy)
                        CanvasRenderer.renderProject(canvas, state, renderDim, synchronous = true)
                        canvas.restore()
                        CanvasRenderer.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
                    }
                    return bmp
                }
            } catch (oom: OutOfMemoryError) {
                lastOom = oom
                bmp?.let { if (!it.isRecycled) it.recycle() }
                CanvasRenderer.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
                System.gc()
                // Proportional step-down preserving exact aspect ratio (8K -> ~6K -> ~4.5K -> ~3.4K)
                curW = (curW * 0.75f).roundToInt().coerceAtLeast(16)
                curH = (curH * 0.75f).roundToInt().coerceAtLeast(16)
            }
        }
        throw lastOom ?: OutOfMemoryError("Unable to allocate export bitmap")
    }

    private fun encodeRasterBitmap(bitmap: Bitmap, format: ExportFormat, options: ExportOptions = ExportOptions()): Pair<ByteArray, String> {
        val isCmyk = options.colorMode.equals("CMYK", ignoreCase = true)
        return when (format) {
            ExportFormat.BMP -> UniversalExporters.encodeBmp(bitmap) to format.mimeType
            ExportFormat.TGA -> UniversalExporters.encodeTga(bitmap) to format.mimeType
            ExportFormat.TIFF -> {
                val bytes = if (isCmyk) UniversalExporters.encodeCmykTiff(bitmap, options.dpi)
                else UniversalExporters.encodeTiff(bitmap, options.dpi)
                bytes to format.mimeType
            }
            ExportFormat.GIF -> UniversalExporters.encodeGif(bitmap) to format.mimeType
            ExportFormat.ICO -> UniversalExporters.encodeIco(bitmap) to format.mimeType
            ExportFormat.HEIF -> UniversalExporters.encodeHeifOrFallback(bitmap)
            else -> {
                val compressFormat = when (format) {
                    ExportFormat.PNG -> Bitmap.CompressFormat.PNG
                    ExportFormat.JPEG -> Bitmap.CompressFormat.JPEG
                    ExportFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        if (options.quality >= 100) Bitmap.CompressFormat.WEBP_LOSSLESS
                        else Bitmap.CompressFormat.WEBP_LOSSY
                    } else {
                        @Suppress("DEPRECATION")
                        Bitmap.CompressFormat.WEBP
                    }
                    else -> Bitmap.CompressFormat.PNG
                }
                val quality = options.quality.coerceIn(10, 100)
                val baos = java.io.ByteArrayOutputStream()
                if (!bitmap.compress(compressFormat, quality, baos)) {
                    throw IllegalStateException("Bitmap compression failed")
                }
                baos.toByteArray() to format.mimeType
            }
        }
    }

    private fun exportImageToMediaStore(
        context: Context,
        bitmap: Bitmap,
        format: ExportFormat,
        fileName: String,
        options: ExportOptions = ExportOptions()
    ): ExportResult {
        val (bytes, actualMime) = encodeRasterBitmap(bitmap, format, options)
        return saveBytesExport(
            context = context,
            bytes = bytes,
            fileName = fileName,
            format = format,
            mimeOverride = actualMime,
            isMedia = format.category == ExportCategory.IMAGE
        )
    }

    private fun saveBytesExport(
        context: Context,
        bytes: ByteArray,
        fileName: String,
        format: ExportFormat,
        mimeOverride: String? = null,
        isMedia: Boolean
    ): ExportResult {
        val mimeType = mimeOverride ?: format.mimeType
        if (PixelLabStorage.ensureLumaLabDirs(context)) {
            return try {
                val targetDir = PixelLabStorage.exportDirForFormat(format).apply { mkdirs() }
                if (PixelLabStorage.isInsidePixelLab(targetDir)) {
                    return ExportResult(false, "", "Blocked write to read-only PixelLab folder")
                }
                val outFile = File(targetDir, fileName)
                val tmpFile = File(targetDir, "$fileName.${System.nanoTime()}.tmp")
                try {
                    FileOutputStream(tmpFile).use { it.write(bytes) }
                    if (!CanonicalFileEngine.validateExportedFile(tmpFile, format)) {
                        tmpFile.delete()
                        return ExportResult(false, "", "Atomic export verification failed for $fileName")
                    }
                    if (outFile.exists()) outFile.delete()
                    if (!tmpFile.renameTo(outFile)) {
                        tmpFile.copyTo(outFile, overwrite = true)
                        tmpFile.delete()
                    }
                } catch (t: Throwable) {
                    tmpFile.delete()
                    throw t
                }
                PixelLabStorage.scanFile(context, outFile, mimeType)
                ExportResult(true, outFile.absolutePath)
            } catch (t: Throwable) {
                ExportResult(false, "", t.message ?: "Failed writing to ${format.extension} export directory")
            }
        }
        val isImageFormat = format.category == ExportCategory.IMAGE
        val isDownloadProject = format == ExportFormat.LLP || format == ExportFormat.LUMA
        val subfolder = if (isImageFormat) "" else "/${format.extension.uppercase()}"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val useImagesMedia = isMedia && format in listOf(
                ExportFormat.PNG, ExportFormat.JPEG, ExportFormat.WEBP, ExportFormat.GIF, ExportFormat.BMP, ExportFormat.HEIF
            )
            val collection = when {
                isDownloadProject -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
                useImagesMedia -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                else -> MediaStore.Files.getContentUri("external")
            }
            val relPath = when {
                isDownloadProject -> "${Environment.DIRECTORY_DOWNLOADS}/LumaLab"
                isImageFormat -> "${Environment.DIRECTORY_PICTURES}/LumaLab"
                else -> "${Environment.DIRECTORY_DOCUMENTS}/LumaLab$subfolder"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = runCatching { resolver.insert(collection, values) }.getOrNull()
                ?: runCatching {
                    resolver.insert(
                        MediaStore.Files.getContentUri("external"),
                        ContentValues(values).apply {
                            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/LumaLab$subfolder")
                        }
                    )
                }.getOrNull()
                ?: return ExportResult(false, "", "Unable to create MediaStore entry")
            try {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: throw IllegalStateException("Unable to open output stream")
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                ExportResult(true, "$relPath/$fileName")
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                ExportResult(false, "", t.message ?: "Failed writing export")
            }
        } else {
            @Suppress("DEPRECATION")
            val baseDir = Environment.getExternalStoragePublicDirectory(
                when {
                    isDownloadProject -> Environment.DIRECTORY_DOWNLOADS
                    isImageFormat -> Environment.DIRECTORY_PICTURES
                    else -> Environment.DIRECTORY_DOCUMENTS
                }
            )
            val lumaDir = File(baseDir, if (isDownloadProject) "LumaLab" else "LumaLab$subfolder").apply { mkdirs() }
            val outFile = File(lumaDir, fileName)
            outFile.writeBytes(bytes)
            MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf(mimeType), null)
            ExportResult(true, outFile.absolutePath)
        }
    }

    suspend fun saveLlpToDownloads(context: Context, state: ProjectState, rawName: String): ExportResult =
        withContext(Dispatchers.IO) {
            val cleanBase = rawName.trim()
                .ifBlank { state.projectName.trim().ifBlank { "LumaLab_Project" } }
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .removeSuffix(".llp")
                .ifBlank { "LumaLab_Project" }
            val tmpFile = File(context.cacheDir, "$cleanBase.${System.nanoTime()}.llp.tmp")
            try {
                val ok = ProjectSerializer.writeLlpZipFromState(state.copy(projectName = cleanBase), tmpFile, context) &&
                    CanonicalFileEngine.validateExportedFile(tmpFile, ExportFormat.LLP)
                if (!ok) return@withContext ExportResult(false, "", "Failed creating .llp project bundle")
                saveBytesExport(context, tmpFile.readBytes(), "$cleanBase.llp", ExportFormat.LLP, isMedia = false)
            } finally {
                tmpFile.delete()
            }
        }

    suspend fun saveLlpToUri(context: Context, state: ProjectState, uri: Uri, rawName: String): ExportResult =
        withContext(Dispatchers.IO) {
            val cleanBase = rawName.trim()
                .ifBlank { state.projectName.trim().ifBlank { "LumaLab_Project" } }
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .removeSuffix(".llp")
                .ifBlank { "LumaLab_Project" }
            val tmpFile = File(context.cacheDir, "$cleanBase.${System.nanoTime()}.llp.tmp")
            try {
                val ok = ProjectSerializer.writeLlpZipFromState(state.copy(projectName = cleanBase), tmpFile, context) &&
                    CanonicalFileEngine.validateExportedFile(tmpFile, ExportFormat.LLP)
                if (!ok) return@withContext ExportResult(false, "", "Failed creating .llp project bundle")
                context.contentResolver.openOutputStream(uri)?.use { outs ->
                    tmpFile.inputStream().use { ins -> ins.copyTo(outs) }
                } ?: return@withContext ExportResult(false, "", "Cannot write to selected destination")
                ExportResult(true, "$cleanBase.llp")
            } catch (t: Throwable) {
                ExportResult(false, "", t.message ?: "Failed saving .llp")
            } finally {
                tmpFile.delete()
            }
        }

    suspend fun shareProjectAsLlp(context: Context, state: ProjectState, rawName: String): Intent? =
        withContext(Dispatchers.IO) {
            try {
                val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
                val cleanBase = rawName.trim()
                    .ifBlank { state.projectName.trim().ifBlank { "LumaLab_Project" } }
                    .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    .removeSuffix(".llp")
                    .ifBlank { "LumaLab_Project" }
                val outFile = File(exportsDir, "$cleanBase.llp")
                if (!ProjectSerializer.writeLlpZipFromState(state.copy(projectName = cleanBase), outFile, context)) {
                    return@withContext null
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
                Intent(Intent.ACTION_SEND).apply {
                    type = "application/octet-stream"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = android.content.ClipData.newRawUri(outFile.name, uri)
                    putExtra(Intent.EXTRA_SUBJECT, outFile.name)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } catch (_: Throwable) {
                null
            }
        }

    private fun savePdfDocument(
        context: Context,
        pdf: PdfDocument,
        fileName: String,
        pageLinks: List<List<PdfLinkRect>> = emptyList()
    ): ExportResult {
        val rawBytes = java.io.ByteArrayOutputStream().apply { pdf.writeTo(this) }.toByteArray()
        val bytes = PdfLinkAnnotator.injectLinksIntoPdf(rawBytes, pageLinks)
        return saveBytesExport(context, bytes, fileName, ExportFormat.PDF, isMedia = false)
    }

    private fun clampDimensions(w: Int, h: Int, maxDim: Int): Pair<Int, Int> {
        val safeW = w.coerceAtLeast(16)
        val safeH = h.coerceAtLeast(16)
        val maxSide = maxOf(safeW, safeH)
        if (maxSide <= maxDim) return safeW to safeH
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        return (safeW * ratio).roundToInt().coerceAtLeast(16) to (safeH * ratio).roundToInt().coerceAtLeast(16)
    }
}
