package org.lumalab.app.engine

import android.graphics.RectF
import org.lumalab.app.model.CanvasLayer
import org.lumalab.app.model.GroupLayer
import org.lumalab.app.model.LayerGroupUtils
import org.lumalab.app.model.ProjectState
import java.io.ByteArrayOutputStream
import java.util.Locale

data class PdfLinkRect(
    val left: Float,
    val bottom: Float,
    val right: Float,
    val top: Float,
    val url: String
)

/**
 * Collects clickable layer hyperlinks in PDF coordinate space and injects standard PDF 1.4+
 * /Link URI annotations into exported PDF byte streams (both Android PdfDocument & CmykPdfWriter).
 */
object PdfLinkAnnotator {

    fun normalizeLinkUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.US)
        return when {
            lower.startsWith("https://") ||
                lower.startsWith("http://") ||
                lower.startsWith("mailto:") ||
                lower.startsWith("tel:") ||
                lower.startsWith("whatsapp:") -> trimmed
            else -> "https://$trimmed"
        }
    }

    fun collectPageLinks(
        state: ProjectState,
        pdfPageW: Float,
        pdfPageH: Float
    ): List<PdfLinkRect> {
        if (pdfPageW <= 0f || pdfPageH <= 0f) return emptyList()
        val cw = state.canvasWidth.toFloat().coerceAtLeast(1f)
        val ch = state.canvasHeight.toFloat().coerceAtLeast(1f)
        val sx = pdfPageW / cw
        val sy = pdfPageH / ch
        val byId = state.layers.associateBy { it.id }
        val result = ArrayList<PdfLinkRect>()

        for (layer in state.layers) {
            val url = normalizeLinkUrl(layer.linkUrl) ?: continue
            if (!LayerGroupUtils.isEffectivelyVisible(layer, byId)) continue
            val aabb: RectF = if (layer is GroupLayer) {
                CanvasRenderer.computeGroupWorldAabb(layer, state.layers)
            } else {
                CanvasRenderer.computeWorldTightAabb(layer)
            }
            val l = aabb.left.coerceIn(0f, cw)
            val r = aabb.right.coerceIn(0f, cw)
            val t = aabb.top.coerceIn(0f, ch)
            val b = aabb.bottom.coerceIn(0f, ch)
            if (r - l < 1f || b - t < 1f) continue

            val pdfLeft = (l * sx).coerceIn(0f, pdfPageW)
            val pdfRight = (r * sx).coerceIn(0f, pdfPageW)
            val pdfBottom = (pdfPageH - b * sy).coerceIn(0f, pdfPageH)
            val pdfTop = (pdfPageH - t * sy).coerceIn(0f, pdfPageH)
            if (pdfRight - pdfLeft >= 0.5f && pdfTop - pdfBottom >= 0.5f) {
                result.add(PdfLinkRect(pdfLeft, pdfBottom, pdfRight, pdfTop, url))
            }
        }
        return result
    }

    fun injectLinksIntoPdf(
        pdfBytes: ByteArray,
        pageLinks: List<List<PdfLinkRect>>
    ): ByteArray {
        if (pdfBytes.isEmpty() || pageLinks.all { it.isEmpty() }) return pdfBytes
        return runCatching {
            val text = String(pdfBytes, Charsets.ISO_8859_1)
            val parsedObjs = scanIndirectObjects(pdfBytes, text)
            if (parsedObjs.isEmpty()) return pdfBytes

            val rootId = findTrailerRootId(text)
            val pageObjIds = resolveOrderedPageIds(text, parsedObjs, rootId)
            if (pageObjIds.isEmpty()) return pdfBytes

            val maxExistingId = parsedObjs.keys.maxOrNull() ?: return pdfBytes
            var nextObjId = maxExistingId + 1

            val newAnnotObjects = ArrayList<Pair<Int, ByteArray>>()
            val pageToAnnotIds = HashMap<Int, List<Int>>()

            pageObjIds.forEachIndexed { pageIdx, pageId ->
                val links = pageLinks.getOrNull(pageIdx).orEmpty()
                if (links.isNotEmpty()) {
                    val idsForPage = ArrayList<Int>(links.size)
                    for (lnk in links) {
                        val annotId = nextObjId++
                        idsForPage.add(annotId)
                        val lStr = formatPt(lnk.left)
                        val bStr = formatPt(lnk.bottom)
                        val rStr = formatPt(lnk.right)
                        val tStr = formatPt(lnk.top)
                        val uriEscaped = escapePdfLiteral(lnk.url)
                        val objBody = (
                            "$annotId 0 obj\n" +
                                "<< /Type /Annot /Subtype /Link /Rect [$lStr $bStr $rStr $tStr] " +
                                "/Border [0 0 0] /F 4 " +
                                "/A << /Type /Action /S /URI /URI ($uriEscaped) >> >>\n" +
                                "endobj\n"
                            ).toByteArray(Charsets.ISO_8859_1)
                        newAnnotObjects.add(annotId to objBody)
                    }
                    pageToAnnotIds[pageId] = idsForPage
                }
            }

            if (newAnnotObjects.isEmpty()) return pdfBytes

            val out = ByteArrayOutputStream(pdfBytes.size + newAnnotObjects.size * 180)
            val headerEnd = parsedObjs.values.first().first
            out.write(pdfBytes, 0, headerEnd)

            val totalObjs = nextObjId
            val newOffsets = IntArray(totalObjs) { -1 }

            for ((objId, range) in parsedObjs) {
                newOffsets[objId] = out.size()
                val annotIds = pageToAnnotIds[objId]
                if (annotIds == null) {
                    out.write(pdfBytes, range.first, range.second - range.first)
                    out.write('\n'.code)
                } else {
                    val origSlice = text.substring(range.first, range.second)
                    val patchedSlice = insertAnnotsIntoPageObj(origSlice, annotIds)
                    out.write(patchedSlice.toByteArray(Charsets.ISO_8859_1))
                    out.write('\n'.code)
                }
            }

            for ((annotId, bytes) in newAnnotObjects) {
                newOffsets[annotId] = out.size()
                out.write(bytes)
            }

            val xrefOffset = out.size()
            val sb = StringBuilder(totalObjs * 22 + 128)
            sb.append("xref\n0 ").append(totalObjs).append('\n')
            sb.append("0000000000 65535 f \n")
            for (id in 1 until totalObjs) {
                val off = newOffsets[id]
                if (off >= 0) {
                    sb.append(String.format(Locale.US, "%010d 00000 n \n", off))
                } else {
                    sb.append("0000000000 65535 f \n")
                }
            }
            val effectiveRoot = rootId ?: 1
            sb.append("trailer\n<< /Size ").append(totalObjs)
                .append(" /Root ").append(effectiveRoot).append(" 0 R >>\n")
                .append("startxref\n").append(xrefOffset).append("\n%%EOF\n")
            out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
            out.toByteArray()
        }.getOrElse { pdfBytes }
    }

    private fun formatPt(v: Float): String = String.format(Locale.US, "%.2f", v)

    private fun escapePdfLiteral(raw: String): String {
        val sb = StringBuilder(raw.length + 8)
        for (ch in raw) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '(' -> sb.append("\\(")
                ')' -> sb.append("\\)")
                '\r', '\n' -> Unit
                else -> if (ch.code in 0x20..0x7E) {
                    sb.append(ch)
                } else {
                    for (b in ch.toString().toByteArray(Charsets.UTF_8)) {
                        sb.append(String.format(Locale.US, "%%%02X", b.toInt() and 0xFF))
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun insertAnnotsIntoPageObj(objStr: String, annotIds: List<Int>): String {
        val refs = annotIds.joinToString(" ") { "$it 0 R" }
        val dictStart = objStr.indexOf("<<")
        if (dictStart < 0) return objStr
        var depth = 0
        var i = dictStart
        var dictEnd = -1
        while (i < objStr.length - 1) {
            val c0 = objStr[i]
            val c1 = objStr[i + 1]
            if (c0 == '<' && c1 == '<') {
                depth++
                i += 2
                continue
            }
            if (c0 == '>' && c1 == '>') {
                depth--
                if (depth == 0) {
                    dictEnd = i
                    break
                }
                i += 2
                continue
            }
            if (c0 == '(') {
                i++
                while (i < objStr.length) {
                    if (objStr[i] == '\\') i += 2
                    else if (objStr[i] == ')') { i++; break }
                    else i++
                }
                continue
            }
            i++
        }
        if (dictEnd < 0) return objStr

        val dictContent = objStr.substring(dictStart, dictEnd)
        val existingAnnotsMatch = Regex("""/Annots\s*\[""").find(dictContent)
        return if (existingAnnotsMatch != null) {
            val openBracketAbs = dictStart + existingAnnotsMatch.range.last
            val closeBracketAbs = objStr.indexOf(']', openBracketAbs)
            if (closeBracketAbs > openBracketAbs && closeBracketAbs < dictEnd) {
                objStr.substring(0, closeBracketAbs) + " " + refs + objStr.substring(closeBracketAbs)
            } else {
                objStr.substring(0, dictEnd) + " /Annots [ $refs ] " + objStr.substring(dictEnd)
            }
        } else {
            objStr.substring(0, dictEnd) + " /Annots [ $refs ] " + objStr.substring(dictEnd)
        }
    }

    private fun scanIndirectObjects(bytes: ByteArray, text: String): LinkedHashMap<Int, Pair<Int, Int>> {
        val result = LinkedHashMap<Int, Pair<Int, Int>>()
        val objHeaderRegex = Regex("""(?:^|\r?\n)(\d+)\s+0\s+obj\b""")
        val lenRegex = Regex("""/Length\s+(\d+)(?!\s+\d+\s+R)""")
        var pos = 0
        val n = text.length

        while (pos < n) {
            val m = objHeaderRegex.find(text, pos) ?: break
            val objId = m.groupValues[1].toIntOrNull() ?: break
            val startOffset = m.range.first + if (text[m.range.first] == '\r' || text[m.range.first] == '\n') {
                if (text[m.range.first] == '\r' && m.range.first + 1 < n && text[m.range.first + 1] == '\n') 2 else 1
            } else 0
            val bodyStart = m.range.last + 1

            // Check whether this object contains a stream before endobj
            val endObjIdx = text.indexOf("endobj", bodyStart)
            if (endObjIdx < 0) break
            val streamIdx = text.indexOf("stream", bodyStart)
            if (streamIdx in bodyStart until endObjIdx) {
                // Ensure "stream" is preceded by whitespace/>> and followed by \n or \r\n
                val afterStream = streamIdx + 6
                val dataStart = when {
                    afterStream + 1 < n && text[afterStream] == '\r' && text[afterStream + 1] == '\n' -> afterStream + 2
                    afterStream < n && text[afterStream] == '\n' -> afterStream + 1
                    afterStream < n && text[afterStream] == '\r' -> afterStream + 1
                    else -> -1
                }
                if (dataStart > 0) {
                    val dictHeader = text.substring(bodyStart, streamIdx)
                    val lenVal = lenRegex.find(dictHeader)?.groupValues?.get(1)?.toIntOrNull()
                    val searchEndStreamFrom = if (lenVal != null && dataStart + lenVal <= bytes.size) {
                        dataStart + lenVal
                    } else {
                        dataStart
                    }
                    val endStreamIdx = text.indexOf("endstream", searchEndStreamFrom)
                    if (endStreamIdx >= searchEndStreamFrom) {
                        val realEndObj = text.indexOf("endobj", endStreamIdx + 9)
                        if (realEndObj > 0) {
                            val endOffset = realEndObj + 6
                            result[objId] = startOffset to endOffset
                            pos = endOffset
                            continue
                        }
                    }
                }
            }

            val endOffset = endObjIdx + 6
            result[objId] = startOffset to endOffset
            pos = endOffset
        }
        return result
    }

    private fun findTrailerRootId(text: String): Int? {
        val lastTrailer = text.lastIndexOf("trailer")
        if (lastTrailer < 0) return null
        val tail = text.substring(lastTrailer)
        return Regex("""/Root\s+(\d+)\s+0\s+R""").find(tail)?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun resolveOrderedPageIds(
        text: String,
        objs: LinkedHashMap<Int, Pair<Int, Int>>,
        rootId: Int?
    ): List<Int> {
        if (rootId != null && objs.containsKey(rootId)) {
            val catRange = objs[rootId]!!
            val catText = text.substring(catRange.first, catRange.second)
            val pagesRootId = Regex("""/Pages\s+(\d+)\s+0\s+R""").find(catText)?.groupValues?.get(1)?.toIntOrNull()
            if (pagesRootId != null && objs.containsKey(pagesRootId)) {
                val ordered = ArrayList<Int>()
                val visited = HashSet<Int>()
                fun collectKids(nodeId: Int) {
                    if (!visited.add(nodeId)) return
                    val range = objs[nodeId] ?: return
                    val body = text.substring(range.first, range.second)
                    val isPagesNode = Regex("""/Type\s*/Pages\b""").containsMatchIn(body)
                    if (isPagesNode) {
                        val kidsMatch = Regex("""/Kids\s*\[(.*?)]""", RegexOption.DOT_MATCHES_ALL).find(body)
                        if (kidsMatch != null) {
                            val kidRefs = Regex("""(\d+)\s+0\s+R""").findAll(kidsMatch.groupValues[1])
                            for (kr in kidRefs) {
                                val kidId = kr.groupValues[1].toIntOrNull() ?: continue
                                collectKids(kidId)
                            }
                        }
                    } else if (Regex("""/Type\s*/Page(?![sA-Za-z])""").containsMatchIn(body)) {
                        ordered.add(nodeId)
                    }
                }
                collectKids(pagesRootId)
                if (ordered.isNotEmpty()) return ordered
            }
        }

        // Fallback: document-order scan of /Type /Page objects
        val fallback = ArrayList<Int>()
        for ((id, range) in objs) {
            val body = text.substring(range.first, range.second)
            if (Regex("""/Type\s*/Page(?![sA-Za-z])""").containsMatchIn(body)) {
                fallback.add(id)
            }
        }
        return fallback
    }
}
