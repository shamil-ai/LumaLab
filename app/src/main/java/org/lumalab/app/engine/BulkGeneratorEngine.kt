package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.lumalab.app.model.*
import java.io.File
import java.io.FileOutputStream

/**
 * Bulk Certificate / ID Card / Badge Generator:
 * Replaces {{placeholder}} tags across TextLayers using rows from CSV or pasted lines,
 * and batch-exports into a single multi-page PDF or PNG folder on Dispatchers.Default.
 */
object BulkGeneratorEngine {

    private val PLACEHOLDER_REGEX = Regex("""\{\{\s*([a-zA-Z0-9_.\-]+)\s*\}\}""")

    fun findPlaceholders(state: ProjectState): List<String> {
        val found = LinkedHashSet<String>()
        state.layers.filterIsInstance<TextLayer>().forEach { tl ->
            PLACEHOLDER_REGEX.findAll(tl.text).forEach { m ->
                found.add(m.groupValues[1])
            }
        }
        return found.toList()
    }

    /**
     * Parses CSV (first row = headers when multiple columns or matching placeholders) or plain lines (mapped to first placeholder / "name").
     */
    fun parseRecords(rawInput: String, placeholders: List<String>): List<Map<String, String>> {
        val lines = rawInput.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()

        val firstSplit = parseCsvLine(lines.first())
        val hasHeaderRow = firstSplit.size > 1 || firstSplit.any { cell ->
            placeholders.any { it.equals(cell.trim(), ignoreCase = true) }
        }

        if (hasHeaderRow && lines.size >= 2) {
            val headers = firstSplit.map { it.trim() }
            return lines.drop(1).map { line ->
                val cols = parseCsvLine(line)
                val map = LinkedHashMap<String, String>()
                headers.forEachIndexed { idx, h ->
                    map[h] = cols.getOrElse(idx) { "" }.trim()
                }
                map
            }
        }

        val defaultKey = placeholders.firstOrNull() ?: "name"
        return lines.map { line ->
            val cols = parseCsvLine(line)
            if (cols.size == 1) {
                mapOf(defaultKey to cols[0])
            } else {
                val map = LinkedHashMap<String, String>()
                cols.forEachIndexed { idx, v ->
                    val k = placeholders.getOrNull(idx) ?: "col${idx + 1}"
                    map[k] = v.trim()
                }
                map
            }
        }
    }

    private fun parseCsvLine(line: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        cur.append('"'); i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    out.add(cur.toString().trim())
                    cur.clear()
                }
                else -> cur.append(ch)
            }
            i++
        }
        out.add(cur.toString().trim())
        return out
    }

    fun applyRecordToState(base: ProjectState, record: Map<String, String>): ProjectState {
        val lowerMap = record.entries.associate { it.key.lowercase() to it.value }
        val newLayers = base.layers.map { l ->
            if (l is TextLayer) {
                val replaced = PLACEHOLDER_REGEX.replace(l.text) { m ->
                    val key = m.groupValues[1]
                    record[key] ?: lowerMap[key.lowercase()] ?: m.value
                }
                l.copy(text = replaced)
            } else l
        }
        return base.copy(layers = newLayers)
    }

    suspend fun exportBulkPdf(
        context: Context,
        baseState: ProjectState,
        records: List<Map<String, String>>,
        fileName: String = "LumaLab_Bulk_${System.currentTimeMillis()}",
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<String> = withContext(Dispatchers.Default) {
        runCatching {
            if (records.isEmpty()) error("No records to export")
            val pdf = PdfDocument()
            val outW = baseState.canvasWidth.coerceIn(200, 2400)
            val outH = baseState.canvasHeight.coerceIn(200, 2400)
            try {
                records.forEachIndexed { idx, rec ->
                    currentCoroutineContext().ensureActive()
                    onProgress(idx + 1, records.size)
                    val itemState = applyRecordToState(baseState, rec)
                    val pageInfo = PdfDocument.PageInfo.Builder(outW, outH, idx + 1).create()
                    val page = pdf.startPage(pageInfo)
                    page.canvas.save()
                    page.canvas.scale(outW.toFloat() / itemState.canvasWidth.coerceAtLeast(1), outH.toFloat() / itemState.canvasHeight.coerceAtLeast(1))
                    CanvasRenderer.renderProject(page.canvas, itemState, maxOf(outW, outH), synchronous = true)
                    page.canvas.restore()
                    pdf.finishPage(page)
                }
                val dir = if (PixelLabStorage.ensureLumaLabDirs(context)) {
                    PixelLabStorage.LUMALAB_PDF_DIR.apply { mkdirs() }
                } else {
                    File(context.filesDir, "bulk_exports").apply { mkdirs() }
                }
                val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val outFile = File(dir, "$safeName.pdf")
                FileOutputStream(outFile).use { pdf.writeTo(it) }
                PixelLabStorage.scanFile(context, outFile, "application/pdf")
                outFile.absolutePath
            } finally {
                pdf.close()
            }
        }
    }

    suspend fun exportBulkPngFolder(
        context: Context,
        baseState: ProjectState,
        records: List<Map<String, String>>,
        folderName: String = "Bulk_${System.currentTimeMillis()}",
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<String> = withContext(Dispatchers.Default) {
        runCatching {
            if (records.isEmpty()) error("No records to export")
            val root = if (PixelLabStorage.ensureLumaLabDirs(context)) {
                File(PixelLabStorage.LUMALAB_EXPORTS_DIR, "Bulk/$folderName").apply { mkdirs() }
            } else {
                File(context.filesDir, "bulk_exports/$folderName").apply { mkdirs() }
            }
            val w = baseState.canvasWidth.coerceIn(200, 2400)
            val h = baseState.canvasHeight.coerceIn(200, 2400)
            records.forEachIndexed { idx, rec ->
                currentCoroutineContext().ensureActive()
                onProgress(idx + 1, records.size)
                val itemState = applyRecordToState(baseState, rec)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                CanvasRenderer.renderProject(c, itemState, maxOf(w, h), synchronous = true)
                val label = rec.values.firstOrNull()?.replace(Regex("[^a-zA-Z0-9._-]"), "_")?.take(24) ?: "item"
                val outFile = File(root, "${idx + 1}_$label.png")
                FileOutputStream(outFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
                if (!bmp.isRecycled) bmp.recycle()
                PixelLabStorage.scanFile(context, outFile, "image/png")
            }
            root.absolutePath
        }
    }
}
