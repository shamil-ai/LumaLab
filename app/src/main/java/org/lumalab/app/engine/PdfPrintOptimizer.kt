package org.lumalab.app.engine

import android.graphics.*
import android.graphics.pdf.PdfDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lumalab.app.model.ProjectState
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

enum class PdfSizeTarget(val label: String, val maxBytes: Long?) {
    FULL("Full Print", null),
    UNDER_9MB("< 9 MB", 9L * 1024L * 1024L),
    UNDER_5MB("< 5 MB", 5L * 1024L * 1024L),
    UNDER_2MB("< 2 MB", 2L * 1024L * 1024L)
}

/**
 * Print Bleed / Crop Marks & Smart PDF Size Target Optimizer.
 * Draws standard corner crop marks and optimizes multi-page/high-res PDFs cleanly to hit
 * target file sizes (< 9 MB, < 5 MB, < 2 MB) while preserving clickable URI annotations.
 */
object PdfPrintOptimizer {

    fun drawBleedCropMarks(
        canvas: Canvas,
        pageW: Float,
        pageH: Float,
        bleedPx: Float
    ) {
        val b = bleedPx.coerceIn(8f, minOf(pageW, pageH) * 0.1f)
        val markLen = (b * 0.72f).coerceIn(10f, 36f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E293B.toInt()
            strokeWidth = maxOf(1f, minOf(pageW, pageH) * 0.0012f)
            style = Paint.Style.STROKE
        }
        // Top-Left
        canvas.drawLine(b - markLen, b, b - 3f, b, p)
        canvas.drawLine(b, b - markLen, b, b - 3f, p)
        // Top-Right
        canvas.drawLine(pageW - b + 3f, b, pageW - b + markLen, b, p)
        canvas.drawLine(pageW - b, b - markLen, pageW - b, b - 3f, p)
        // Bottom-Left
        canvas.drawLine(b - markLen, pageH - b, b - 3f, pageH - b, p)
        canvas.drawLine(b, pageH - b + 3f, b, pageH - b + markLen, p)
        // Bottom-Right
        canvas.drawLine(pageW - b + 3f, pageH - b, pageW - b + markLen, pageH - b, p)
        canvas.drawLine(pageW - b, pageH - b + 3f, pageW - b, pageH - b + markLen, p)
    }

    /**
     * If rawPdfBytes exceeds targetMaxBytes, iteratively compresses page renderings into
     * JPEG-backed PDF streams (stepping quality 88 -> 72 -> 56 and resolution down if needed)
     * while preserving all clickable PdfLinkRect annotations!
     */
    suspend fun optimizePdfToTargetSize(
        rawPdfBytes: ByteArray,
        state: ProjectState,
        pageIndices: List<Int>,
        outW: Int,
        outH: Int,
        targetMaxBytes: Long?,
        pageLinks: List<List<PdfLinkRect>>,
        showCropMarks: Boolean
    ): ByteArray = withContext(Dispatchers.Default) {
        if (targetMaxBytes == null || rawPdfBytes.size <= targetMaxBytes) {
            return@withContext rawPdfBytes
        }

        val scaleSteps = listOf(1.0f, 0.78f, 0.58f, 0.42f)
        val qualSteps = listOf(88, 74, 60, 48)
        var bestBytes = rawPdfBytes

        for (i in scaleSteps.indices) {
            val sc = scaleSteps[i]
            val q = qualSteps[i]
            val w = (outW * sc).roundToInt().coerceIn(320, outW)
            val h = (outH * sc).roundToInt().coerceIn(320, outH)

            val pdf = PdfDocument()
            try {
                pageIndices.forEachIndexed { seqIdx, pageIdx ->
                    val pState = state.pageProjectState(pageIdx)
                    val bleedPad = if (showCropMarks) (minOf(w, h) * 0.025f).roundToInt().coerceIn(6, 64) else 0
                    val fullW = w + bleedPad * 2
                    val fullH = h + bleedPad * 2
                    val bmp = Bitmap.createBitmap(fullW, fullH, Bitmap.Config.ARGB_8888)
                    val c = Canvas(bmp)
                    c.drawColor(Color.WHITE)
                    c.save()
                    c.translate(bleedPad.toFloat(), bleedPad.toFloat())
                    c.scale(w.toFloat() / pState.canvasWidth.coerceAtLeast(1), h.toFloat() / pState.canvasHeight.coerceAtLeast(1))
                    CanvasRenderer.renderProject(c, pState, maxOf(w, h), synchronous = true)
                    c.restore()
                    if (showCropMarks) {
                        drawBleedCropMarks(c, fullW.toFloat(), fullH.toFloat(), bleedPad.toFloat())
                    }

                    // Re-encode via JPEG to dramatically shrink raster stream inside PDF
                    val jpgStream = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, q, jpgStream)
                    if (!bmp.isRecycled) bmp.recycle()
                    val jpgBytes = jpgStream.toByteArray()
                    val decoded = BitmapFactory.decodeByteArray(jpgBytes, 0, jpgBytes.size)

                    val outBleed = if (showCropMarks) (minOf(outW, outH) * 0.025f).roundToInt().coerceIn(8, 72) else 0
                    val pageW = outW + outBleed * 2
                    val pageH = outH + outBleed * 2
                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, seqIdx + 1).create()
                    val page = pdf.startPage(pageInfo)
                    if (decoded != null) {
                        page.canvas.drawBitmap(decoded, null, RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                        if (!decoded.isRecycled) decoded.recycle()
                    }
                    pdf.finishPage(page)
                }

                val rawCand = ByteArrayOutputStream().apply { pdf.writeTo(this) }.toByteArray()
                val withLinks = PdfLinkAnnotator.injectLinksIntoPdf(rawCand, pageLinks)
                bestBytes = withLinks
                if (withLinks.size <= targetMaxBytes) {
                    return@withContext withLinks
                }
            } finally {
                pdf.close()
            }
        }
        bestBytes
    }
}
