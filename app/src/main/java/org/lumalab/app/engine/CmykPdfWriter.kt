package org.lumalab.app.engine

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import kotlin.math.max

/**
 * Generates print-ready PDF 1.4 files using true /DeviceCMYK image streams (FlateDecode)
 * with exact physical page size in points based on target DPI (e.g. 300 / 600 DPI).
 */
object CmykPdfWriter {

    fun encodeCmykPdf(pages: List<Bitmap>, dpi: Int = 300): ByteArray {
        if (pages.isEmpty()) return ByteArray(0)
        val safeDpi = dpi.coerceIn(72, 1200).toFloat()
        val out = ByteArrayOutputStream()
        val offsets = ArrayList<Int>()

        fun writeLatin1(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
        fun beginObj(id: Int) {
            offsets.add(out.size())
            writeLatin1("$id 0 obj\n")
        }
        fun endObj() = writeLatin1("\nendobj\n")

        writeLatin1("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n")

        val pageCount = pages.size.coerceAtLeast(1)
        // Object layout: 1=Catalog, 2=Pages, then per page: (pageObj, contentObj, imgObj)
        val firstPageObj = 3
        val pageIds = (0 until pageCount).map { firstPageObj + it * 3 }

        // 1: Catalog
        beginObj(1)
        writeLatin1("<< /Type /Catalog /Pages 2 0 R >>")
        endObj()

        // 2: Pages
        beginObj(2)
        val kids = pageIds.joinToString(" ") { "$it 0 R" }
        writeLatin1("<< /Type /Pages /Kids [ $kids ] /Count $pageCount >>")
        endObj()

        pages.forEachIndexed { idx, bmp ->
            val pageId = firstPageObj + idx * 3
            val contentId = pageId + 1
            val imgId = pageId + 2

            val w = bmp.width.coerceAtLeast(1)
            val h = bmp.height.coerceAtLeast(1)
            val wPt = String.format(java.util.Locale.US, "%.2f", w * 72f / safeDpi)
            val hPt = String.format(java.util.Locale.US, "%.2f", h * 72f / safeDpi)

            // Convert ARGB pixels -> CMYK bytes (white paper background composite)
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            val cmyk = ByteArray(w * h * 4)
            var j = 0
            for (p in px) {
                val a = ((p ushr 24) and 0xFF) / 255f
                val r = (((p ushr 16) and 0xFF) * a + 255f * (1f - a)) / 255f
                val g = (((p ushr 8) and 0xFF) * a + 255f * (1f - a)) / 255f
                val b = ((p and 0xFF) * a + 255f * (1f - a)) / 255f
                val k = 1f - max(r, max(g, b))
                val denom = (1f - k).coerceAtLeast(0.0001f)
                val cVal = if (k >= 0.999f) 0f else ((1f - r - k) / denom).coerceIn(0f, 1f)
                val mVal = if (k >= 0.999f) 0f else ((1f - g - k) / denom).coerceIn(0f, 1f)
                val yVal = if (k >= 0.999f) 0f else ((1f - b - k) / denom).coerceIn(0f, 1f)
                cmyk[j++] = (cVal * 255f).toInt().coerceIn(0, 255).toByte()
                cmyk[j++] = (mVal * 255f).toInt().coerceIn(0, 255).toByte()
                cmyk[j++] = (yVal * 255f).toInt().coerceIn(0, 255).toByte()
                cmyk[j++] = (k * 255f).toInt().coerceIn(0, 255).toByte()
            }

            val compBuf = ByteArrayOutputStream()
            DeflaterOutputStream(compBuf).use { it.write(cmyk) }
            val compressed = compBuf.toByteArray()

            // Page object
            beginObj(pageId)
            writeLatin1(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $wPt $hPt] " +
                "/Resources << /XObject << /Im0 $imgId 0 R >> >> " +
                "/Contents $contentId 0 R >>"
            )
            endObj()

            // Content stream
            val contentStream = "q $wPt 0 0 $hPt 0 0 cm /Im0 Do Q\n".toByteArray(Charsets.ISO_8859_1)
            beginObj(contentId)
            writeLatin1("<< /Length ${contentStream.size} >>\nstream\n")
            out.write(contentStream)
            writeLatin1("endstream")
            endObj()

            // CMYK Image XObject
            beginObj(imgId)
            writeLatin1(
                "<< /Type /XObject /Subtype /Image /Width $w /Height $h " +
                "/ColorSpace /DeviceCMYK /BitsPerComponent 8 /Filter /FlateDecode " +
                "/Length ${compressed.size} >>\nstream\n"
            )
            out.write(compressed)
            writeLatin1("\nendstream")
            endObj()
        }

        val xrefPos = out.size()
        val totalObjs = offsets.size + 1
        writeLatin1("xref\n0 $totalObjs\n")
        writeLatin1("0000000000 65535 f \n")
        for (off in offsets) {
            writeLatin1(String.format(java.util.Locale.US, "%010d 00000 n \n", off))
        }
        writeLatin1("trailer\n<< /Size $totalObjs /Root 1 0 R >>\nstartxref\n$xrefPos\n%%EOF\n")
        return out.toByteArray()
    }
}
