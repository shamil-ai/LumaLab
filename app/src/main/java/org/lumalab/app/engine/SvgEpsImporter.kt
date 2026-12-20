package org.lumalab.app.engine

import android.content.Context
import android.graphics.*
import android.util.Base64
import org.lumalab.app.model.*
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import java.util.Locale
import java.util.UUID
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.*

/**
 * Pure-Kotlin Multi-Layer Importers for Vector & PostScript formats:
 * - SVG (.svg): XML DOM -> nested GroupLayer + VectorLayer + TextLayer + ImageLayer
 * - EPS (.eps) & Legacy PostScript AI (.ai): PostScript/AI path & text interpreter -> GroupLayer + VectorLayer + TextLayer
 */
object SvgEpsImporter {

    // ===================== 1. MULTI-LAYER SVG IMPORTER =====================

    suspend fun parseSvgFile(context: Context, file: File, projectName: String): ProjectState? {
        return try {
            val raw = file.readText()
            parseSvgText(context, raw, projectName, file.parentFile)
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun parseSvgText(
        context: Context,
        svgXml: String,
        projectName: String,
        baseDir: File? = null
    ): ProjectState? {
        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val doc = factory.newDocumentBuilder().parse(svgXml.byteInputStream())
            val root = doc.documentElement ?: return null
            if (!root.tagName.substringAfter(':').equals("svg", ignoreCase = true)) return null

            val vbParts = root.getAttribute("viewBox").trim()
                .split(Regex("[\\s,]+"))
                .mapNotNull { it.toFloatOrNull() }
            val vbX = if (vbParts.size >= 4) vbParts[0] else 0f
            val vbY = if (vbParts.size >= 4) vbParts[1] else 0f
            val attrW = parseSvgLength(root.getAttribute("width"))
            val attrH = parseSvgLength(root.getAttribute("height"))
            val srcW = (if (vbParts.size >= 4 && vbParts[2] > 0f) vbParts[2] else attrW).coerceAtLeast(16f)
            val srcH = (if (vbParts.size >= 4 && vbParts[3] > 0f) vbParts[3] else attrH).coerceAtLeast(16f)

            val aspect = (srcW / srcH).coerceIn(0.12f, 8.5f)
            val canvasW: Int
            val canvasH: Int
            if (aspect >= 1f) {
                canvasW = srcW.roundToInt().coerceIn(720, 2048)
                canvasH = (canvasW / aspect).roundToInt().coerceIn(128, 2048)
            } else {
                canvasH = srcH.roundToInt().coerceIn(720, 2048)
                canvasW = (canvasH * aspect).roundToInt().coerceIn(128, 2048)
            }
            val sx = canvasW.toFloat() / srcW
            val sy = canvasH.toFloat() / srcH
            val rootMatrix = Matrix().apply {
                if (vbX != 0f || vbY != 0f) postTranslate(-vbX, -vbY)
                postScale(sx, sy)
            }

            // Collect <defs> gradients for basic url(#id) fill fallback
            val defColors = parseSvgDefsColors(root)
            val outLayers = ArrayList<CanvasLayer>()

            fun walkChildren(parent: Element, parentGroupId: String?, parentMatrix: Matrix, parentOpacity: Float, parentVisible: Boolean, depth: Int) {
                if (depth > 20) return
                val kids = parent.childNodes
                for (i in 0 until kids.length) {
                    val n = kids.item(i)
                    if (n.nodeType != Node.ELEMENT_NODE) continue
                    val el = n as Element
                    val tag = el.tagName.substringAfter(':').lowercase(Locale.US)
                    if (tag == "defs" || tag == "style" || tag == "metadata" || tag == "title" || tag == "desc" || tag == "clippath" || tag == "mask") {
                        continue
                    }

                    val styleMap = parseStyleMap(el.getAttribute("style"))
                    fun attrOrStyle(key: String): String =
                        styleMap[key]?.takeIf { it.isNotBlank() } ?: el.getAttribute(key).trim()

                    val disp = attrOrStyle("display")
                    val visAttr = attrOrStyle("visibility")
                    val visible = parentVisible && disp != "none" && visAttr != "hidden"
                    val elOpacity = (attrOrStyle("opacity").toFloatOrNull() ?: 1f).coerceIn(0f, 1f)
                    val combinedOpacity = (parentOpacity * elOpacity).coerceIn(0f, 1f)

                    val localMat = Matrix(parentMatrix)
                    val tfAttr = el.getAttribute("transform")
                    if (tfAttr.isNotBlank()) {
                        localMat.preConcat(parseSvgTransform(tfAttr))
                    }

                    val elName = el.getAttribute("inkscape:label").takeIf { it.isNotBlank() }
                        ?: el.getAttribute("id").takeIf { it.isNotBlank() }

                    when (tag) {
                        "g", "a", "switch" -> {
                            val groupName = elName ?: "Group ${outLayers.count { it is GroupLayer } + 1}"
                            val grp = GroupLayer(
                                id = UUID.randomUUID().toString(),
                                name = groupName,
                                x = canvasW / 2f,
                                y = canvasH / 2f,
                                width = canvasW.toFloat(),
                                height = canvasH.toFloat(),
                                opacity = elOpacity,
                                isVisible = visible,
                                parentGroupId = parentGroupId,
                                isExpanded = true
                            )
                            val sizeBefore = outLayers.size
                            outLayers.add(grp)
                            walkChildren(el, grp.id, localMat, 1f, true, depth + 1)
                            // Remove empty non-meaningful groups
                            if (outLayers.size == sizeBefore + 1) {
                                outLayers.removeAt(sizeBefore)
                            }
                        }
                        "path", "rect", "circle", "ellipse", "polygon", "polyline", "line" -> {
                            val rawPath = elementToAndroidPath(tag, el) ?: continue
                            val transformedPath = Path(rawPath).apply { transform(localMat) }
                            val bounds = RectF()
                            transformedPath.computeBounds(bounds, true)
                            if (bounds.isEmpty && bounds.width() < 0.5f && bounds.height() < 0.5f) continue

                            val fillRaw = attrOrStyle("fill").ifBlank { "#000000" }
                            val fillOp = (attrOrStyle("fill-opacity").toFloatOrNull() ?: 1f).coerceIn(0f, 1f)
                            val strokeRaw = attrOrStyle("stroke").ifBlank { "none" }
                            val strokeOp = (attrOrStyle("stroke-opacity").toFloatOrNull() ?: 1f).coerceIn(0f, 1f)
                            val strokeW = ((attrOrStyle("stroke-width").toFloatOrNull() ?: 1f) * matrixAvgScale(localMat)).coerceAtLeast(0f)

                            val fillColor = resolveSvgColor(fillRaw, defColors, fillOp * combinedOpacity)
                            val strokeColor = resolveSvgColor(strokeRaw, defColors, strokeOp * combinedOpacity)
                            if (fillColor == null && strokeColor == null) continue

                            val pad = if (strokeColor != null) strokeW * 0.6f else 2f
                            val wBox = maxOf(8f, bounds.width() + pad * 2f)
                            val hBox = maxOf(8f, bounds.height() + pad * 2f)
                            val originLeft = bounds.left - pad
                            val originTop = bounds.top - pad
                            val localNormalized = Path(transformedPath).apply {
                                offset(-originLeft, -originTop)
                            }
                            val svgD = androidPathToSvgD(localNormalized)
                            if (svgD.isBlank()) continue

                            val useEvenOdd = attrOrStyle("fill-rule").equals("evenodd", true)
                            val item = VectorPathItem(
                                svgPathData = svgD,
                                fillColor = fillColor ?: 0x00000000,
                                strokeColor = strokeColor,
                                strokeWidth = if (strokeColor != null) maxOf(1f, strokeW) else 0f,
                                useEvenOdd = useEvenOdd
                            )
                            outLayers.add(
                                VectorLayer(
                                    name = elName ?: tag.replaceFirstChar { it.uppercase() },
                                    x = originLeft + wBox / 2f,
                                    y = originTop + hBox / 2f,
                                    width = wBox,
                                    height = hBox,
                                    opacity = if (fillColor != null || strokeColor != null) 1f else combinedOpacity,
                                    isVisible = visible,
                                    parentGroupId = parentGroupId,
                                    paths = listOf(item),
                                    sourceWidth = wBox,
                                    sourceHeight = hBox
                                )
                            )
                        }
                        "text" -> {
                            val tspans = mutableListOf<String>()
                            val childNodes = el.childNodes
                            for (ci in 0 until childNodes.length) {
                                val cn = childNodes.item(ci)
                                if (cn is org.w3c.dom.Element && cn.tagName.equals("tspan", true)) {
                                    val t = cn.textContent?.trim() ?: ""
                                    if (t.isNotEmpty()) tspans.add(t)
                                }
                            }
                            val txt = if (tspans.size > 1) tspans.joinToString("\n") else extractTextContent(el).trim()
                            if (txt.isEmpty()) continue
                            val tx = el.getAttribute("x").trim().split(Regex("[\\s,]+")).firstOrNull()?.toFloatOrNull() ?: 0f
                            val ty = el.getAttribute("y").trim().split(Regex("[\\s,]+")).firstOrNull()?.toFloatOrNull() ?: 0f
                            val pt = floatArrayOf(tx, ty).also { localMat.mapPoints(it) }
                            val fSizeAttr = parseSvgLength(attrOrStyle("font-size").ifBlank { "24" }, defaultVal = 24f)
                            val fSize = (fSizeAttr * matrixAvgScale(localMat)).coerceIn(8f, 480f)
                            val fillRaw = attrOrStyle("fill").ifBlank { "#FFFFFF" }
                            val fillCol = resolveSvgColor(fillRaw, defColors, 1f) ?: Color.WHITE
                            val bold = attrOrStyle("font-weight").contains("bold", true) ||
                                (attrOrStyle("font-weight").toIntOrNull() ?: 400) >= 600
                            val italic = attrOrStyle("font-style").equals("italic", true)
                            val underline = attrOrStyle("text-decoration").contains("underline", true)
                            val fontFamRaw = attrOrStyle("font-family").split(',').firstOrNull()?.trim()?.trim('\'', '"')
                            val resolvedFont = FontManager.resolveFontKeyFuzzy(context, fontFamRaw) ?: "system:sans-bold"
                            val lsRaw = attrOrStyle("letter-spacing").trim()
                            val letterSpacingEm = when {
                                lsRaw.endsWith("em", true) -> lsRaw.dropLast(2).toFloatOrNull() ?: 0f
                                lsRaw.endsWith("px", true) -> (lsRaw.dropLast(2).toFloatOrNull() ?: 0f) / fSize.coerceAtLeast(1f)
                                else -> (lsRaw.toFloatOrNull() ?: 0f) / fSize.coerceAtLeast(1f)
                            }.coerceIn(-0.3f, 1.5f)
                            val matVals = FloatArray(9).also { localMat.getValues(it) }
                            val rotDeg = Math.toDegrees(kotlin.math.atan2(matVals[Matrix.MSKEW_Y].toDouble(), matVals[Matrix.MSCALE_X].toDouble())).toFloat()
                            val anchor = attrOrStyle("text-anchor").lowercase(Locale.US)
                            val align = when (anchor) {
                                "middle" -> TextAlignMode.CENTER
                                "end" -> TextAlignMode.RIGHT
                                else -> TextAlignMode.LEFT
                            }
                            val lines = txt.lines()
                            val maxLineLen = lines.maxOfOrNull { it.length } ?: txt.length
                            val boxW = maxOf(64f, maxLineLen * fSize * 0.65f)
                            val boxH = maxOf(28f, lines.size * fSize * 1.35f)
                            val cx = when (align) {
                                TextAlignMode.LEFT -> pt[0] + boxW / 2f
                                TextAlignMode.RIGHT -> pt[0] - boxW / 2f
                                else -> pt[0]
                            }
                            outLayers.add(
                                TextLayer(
                                    name = elName ?: lines.firstOrNull()?.take(18) ?: "Text",
                                    x = cx.coerceIn(0f, canvasW.toFloat()),
                                    y = (pt[1] - fSize * 0.3f + (lines.size - 1) * fSize * 0.5f).coerceIn(0f, canvasH.toFloat()),
                                    width = boxW,
                                    height = boxH,
                                    rotation = if (rotDeg.isFinite()) rotDeg else 0f,
                                    opacity = combinedOpacity,
                                    isVisible = visible,
                                    parentGroupId = parentGroupId,
                                    text = txt,
                                    fontKey = resolvedFont,
                                    fontSize = fSize,
                                    color = fillCol,
                                    isBold = bold,
                                    isItalic = italic,
                                    isUnderline = underline,
                                    alignment = align,
                                    letterSpacing = letterSpacingEm
                                )
                            )
                        }
                        "image" -> {
                            val href = el.getAttribute("xlink:href").ifBlank { el.getAttribute("href") }.trim()
                            if (href.isBlank()) continue
                            val bmp = decodeSvgImageHref(href, baseDir) ?: continue
                            val ix = el.getAttribute("x").toFloatOrNull() ?: 0f
                            val iy = el.getAttribute("y").toFloatOrNull() ?: 0f
                            val iw = parseSvgLength(el.getAttribute("width"), bmp.width.toFloat())
                            val ih = parseSvgLength(el.getAttribute("height"), bmp.height.toFloat())
                            val r = RectF(ix, iy, ix + iw, iy + ih).also { localMat.mapRect(it) }
                            val imgDir = File(context.filesDir, "images").apply { mkdirs() }
                            val imgFile = File(imgDir, "svg_${UUID.randomUUID()}.png")
                            val savedOk = runCatching {
                                imgFile.outputStream().use { fos -> bmp.compress(Bitmap.CompressFormat.PNG, 100, fos) }
                            }.getOrDefault(false)
                            val path = if (savedOk) imgFile.absolutePath else null
                            if (!bmp.isRecycled) bmp.recycle()
                            if (path != null) {
                                outLayers.add(
                                    ImageLayer(
                                        name = elName ?: "Image",
                                        x = r.centerX(),
                                        y = r.centerY(),
                                        width = maxOf(16f, r.width()),
                                        height = maxOf(16f, r.height()),
                                        opacity = combinedOpacity,
                                        isVisible = visible,
                                        parentGroupId = parentGroupId,
                                        imagePath = path
                                    )
                                )
                            }
                        }
                    }
                }
            }

            walkChildren(root, null, rootMatrix, 1f, true, 0)
            if (outLayers.isEmpty()) return null
            ProjectState(
                projectName = projectName,
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                background = CanvasBackground.Transparent,
                layers = outLayers,
                selectedLayerId = outLayers.lastOrNull { it !is GroupLayer }?.id ?: outLayers.lastOrNull()?.id
            )
        } catch (_: Throwable) {
            null
        }
    }

    // ===================== 2. FULL EPS & POSTSCRIPT .AI IMPORTER =====================

    suspend fun parseEpsOrPostScriptFile(context: Context, file: File, projectName: String): ProjectState? {
        return try {
            val rawBytes = file.readBytes()
            val psText = extractPostScriptPayload(rawBytes) ?: return null
            // Check if EPS wraps a PDF stream (some Illustrator EPS files embed %PDF)
            val pdfIdx = psText.indexOf("%PDF-1.")
            if (pdfIdx >= 0) {
                val tmpPdf = File(context.cacheDir, "eps_embed_${UUID.randomUUID()}.pdf")
                try {
                    tmpPdf.writeBytes(psText.substring(pdfIdx).toByteArray(Charsets.ISO_8859_1))
                    val pdfRes = PsdAiImporter.parseAiPdfWithLayers(context, tmpPdf, projectName)
                    if (pdfRes != null) return pdfRes
                } finally {
                    tmpPdf.delete()
                }
            }
            parsePostScriptVector(psText, projectName)
        } catch (_: Throwable) {
            null
        }
    }

    /** Strips DOS Binary EPS header (0xC5 0xD0 0xD3 0xC6) if present and returns ASCII PostScript string. */
    private fun extractPostScriptPayload(bytes: ByteArray): String? {
        if (bytes.size >= 30 &&
            bytes[0] == 0xC5.toByte() &&
            bytes[1] == 0xD0.toByte() &&
            bytes[2] == 0xD3.toByte() &&
            bytes[3] == 0xC6.toByte()
        ) {
            val psOff = (bytes[4].toInt() and 0xFF) or
                ((bytes[5].toInt() and 0xFF) shl 8) or
                ((bytes[6].toInt() and 0xFF) shl 16) or
                ((bytes[7].toInt() and 0xFF) shl 24)
            val psLen = (bytes[8].toInt() and 0xFF) or
                ((bytes[9].toInt() and 0xFF) shl 8) or
                ((bytes[10].toInt() and 0xFF) shl 16) or
                ((bytes[11].toInt() and 0xFF) shl 24)
            if (psOff in 0 until bytes.size && psLen > 0) {
                val end = (psOff + psLen).coerceAtMost(bytes.size)
                return String(bytes, psOff, end - psOff, Charsets.ISO_8859_1)
            }
        }
        return String(bytes, Charsets.ISO_8859_1)
    }

    private data class PsState(
        val matrix: Matrix = Matrix(),
        var fillColor: Int = Color.BLACK,
        var strokeColor: Int = Color.BLACK,
        var lineWidth: Float = 1f,
        var currentFontSize: Float = 24f
    ) {
        fun copyState() = PsState(Matrix(matrix), fillColor, strokeColor, lineWidth, currentFontSize)
    }

    private fun parsePostScriptVector(psText: String, projectName: String): ProjectState? {
        var llx = 0f; var lly = 0f; var urx = 612f; var ury = 792f
        Regex("%%(?:HiRes)?BoundingBox:\\s*([-+0-9.eE]+)\\s+([-+0-9.eE]+)\\s+([-+0-9.eE]+)\\s+([-+0-9.eE]+)")
            .find(psText)?.let { m ->
                val a = m.groupValues[1].toFloatOrNull()
                val b = m.groupValues[2].toFloatOrNull()
                val c = m.groupValues[3].toFloatOrNull()
                val d = m.groupValues[4].toFloatOrNull()
                if (a != null && b != null && c != null && d != null && c > a && d > b) {
                    llx = a; lly = b; urx = c; ury = d
                }
            }

        val srcW = (urx - llx).coerceAtLeast(16f)
        val srcH = (ury - lly).coerceAtLeast(16f)
        val aspect = (srcW / srcH).coerceIn(0.12f, 8.5f)
        val canvasW: Int
        val canvasH: Int
        if (aspect >= 1f) {
            canvasW = maxOf(srcW.roundToInt(), 1080).coerceIn(720, 2048)
            canvasH = (canvasW / aspect).roundToInt().coerceIn(128, 2048)
        } else {
            canvasH = maxOf(srcH.roundToInt(), 1080).coerceIn(720, 2048)
            canvasW = (canvasH * aspect).roundToInt().coerceIn(128, 2048)
        }
        val scale = canvasW.toFloat() / srcW
        fun toCanvasPt(px: Float, py: Float, mat: Matrix): FloatArray {
            val pt = floatArrayOf(px, py)
            mat.mapPoints(pt)
            return floatArrayOf((pt[0] - llx) * scale, (ury - pt[1]) * scale)
        }

        val tokens = tokenizePostScript(psText)
        val stack = ArrayList<Any>()
        val gStack = ArrayList<PsState>()
        var state = PsState()
        var curPath = Path()
        var curX = 0f; var curY = 0f; var hasPt = false

        val outLayers = ArrayList<CanvasLayer>()
        val groupStack = ArrayList<GroupLayer>()
        var pathIdx = 0

        fun emitVectorLayer(path: Path, fill: Int?, stroke: Int?, strokeW: Float, evenOdd: Boolean, name: String) {
            val bounds = RectF()
            path.computeBounds(bounds, true)
            if (bounds.isEmpty && bounds.width() < 0.5f && bounds.height() < 0.5f) return
            val swScaled = (strokeW * scale).coerceAtLeast(0f)
            val pad = if (stroke != null) swScaled * 0.6f else 2f
            val wBox = maxOf(8f, bounds.width() + pad * 2f)
            val hBox = maxOf(8f, bounds.height() + pad * 2f)
            val ox = bounds.left - pad
            val oy = bounds.top - pad
            val shifted = Path(path).apply { offset(-ox, -oy) }
            val d = androidPathToSvgD(shifted)
            if (d.isBlank()) return
            pathIdx++
            outLayers.add(
                VectorLayer(
                    name = name,
                    x = ox + wBox / 2f,
                    y = oy + hBox / 2f,
                    width = wBox,
                    height = hBox,
                    parentGroupId = groupStack.lastOrNull()?.id,
                    paths = listOf(
                        VectorPathItem(
                            svgPathData = d,
                            fillColor = fill ?: 0x00000000,
                            strokeColor = stroke,
                            strokeWidth = if (stroke != null) maxOf(1f, swScaled) else 0f,
                            useEvenOdd = evenOdd
                        )
                    ),
                    sourceWidth = wBox,
                    sourceHeight = hBox
                )
            )
        }

        fun popNum(): Float = (stack.removeLastOrNull() as? Number)?.toFloat() ?: 0f
        fun popStr(): String = stack.removeLastOrNull()?.toString() ?: ""

        // Strip DSC / Illustrator setup prolog if body starts after %%EndProlog or %%EndSetup
        var startIdx = 0
        for (i in tokens.indices) {
            val t = tokens[i]
            if (t is PsComment && (t.text.startsWith("%%EndSetup") || t.text.startsWith("%%Page:"))) {
                startIdx = i + 1
            }
        }
        // If no EndSetup/Page found, start after %%EndComments / %%EndProlog
        if (startIdx == 0) {
            for (i in tokens.indices) {
                val t = tokens[i]
                if (t is PsComment && t.text.startsWith("%%EndProlog")) {
                    startIdx = i + 1
                }
            }
        }

        for (i in startIdx until tokens.size) {
            val tok = tokens[i]
            if (tok is PsComment) {
                val c = tok.text
                if (c.startsWith("%AI5_BeginLayer") || c.startsWith("%AI8_BeginLayer")) {
                    val gName = c.substringAfter("(", "").substringBeforeLast(")").ifBlank {
                        "Layer ${groupStack.size + 1}"
                    }
                    val grp = GroupLayer(
                        name = gName,
                        x = canvasW / 2f,
                        y = canvasH / 2f,
                        width = canvasW.toFloat(),
                        height = canvasH.toFloat(),
                        parentGroupId = groupStack.lastOrNull()?.id,
                        isExpanded = true
                    )
                    groupStack.add(grp)
                    outLayers.add(grp)
                } else if (c.startsWith("%AI5_EndLayer") || c.startsWith("%AI8_EndLayer") || c.startsWith("%AI5_EndGroup") || c.startsWith("%u")) {
                    if (groupStack.isNotEmpty()) groupStack.removeAt(groupStack.lastIndex)
                }
                continue
            }
            if (tok is Double || tok is PsLitString) {
                stack.add(tok)
                continue
            }
            val op = tok as String
            when (op) {
                "gsave", "q" -> gStack.add(state.copyState())
                "grestore", "Q" -> if (gStack.isNotEmpty()) state = gStack.removeAt(gStack.lastIndex)
                "translate" -> {
                    val ty = popNum(); val tx = popNum()
                    state.matrix.preTranslate(tx, ty)
                }
                "scale" -> {
                    val sy = popNum(); val sx = popNum()
                    state.matrix.preScale(sx, sy)
                }
                "rotate" -> {
                    val deg = popNum()
                    state.matrix.preRotate(deg)
                }
                "concat", "cm" -> {
                    if (op == "concat") {
                        // Pop array [a b c d e f] if pushed on stack
                        val list = stack.removeLastOrNull() as? List<*>
                        if (list != null && list.size >= 6) {
                            val a = (list[0] as? Number)?.toFloat() ?: 1f
                            val b = (list[1] as? Number)?.toFloat() ?: 0f
                            val c = (list[2] as? Number)?.toFloat() ?: 0f
                            val d = (list[3] as? Number)?.toFloat() ?: 1f
                            val e = (list[4] as? Number)?.toFloat() ?: 0f
                            val f = (list[5] as? Number)?.toFloat() ?: 0f
                            val m = Matrix().apply { setValues(floatArrayOf(a, c, e, b, d, f, 0f, 0f, 1f)) }
                            state.matrix.preConcat(m)
                        }
                    } else {
                        val f = popNum(); val e = popNum(); val d = popNum()
                        val c = popNum(); val b = popNum(); val a = popNum()
                        val m = Matrix().apply { setValues(floatArrayOf(a, c, e, b, d, f, 0f, 0f, 1f)) }
                        state.matrix.preConcat(m)
                    }
                }
                "[" -> stack.add(MarkerBracket)
                "]" -> {
                    val arr = ArrayList<Any>()
                    while (stack.isNotEmpty()) {
                        val v = stack.removeAt(stack.lastIndex)
                        if (v === MarkerBracket) break
                        arr.add(0, v)
                    }
                    stack.add(arr)
                }
                "setrgbcolor", "Xa", "XA" -> {
                    val b = (popNum() * 255f).roundToInt().coerceIn(0, 255)
                    val g = (popNum() * 255f).roundToInt().coerceIn(0, 255)
                    val r = (popNum() * 255f).roundToInt().coerceIn(0, 255)
                    val col = Color.rgb(r, g, b)
                    if (op == "XA") state.strokeColor = col else state.fillColor = col
                    if (op == "setrgbcolor") state.strokeColor = col
                }
                "setcmykcolor", "k", "K" -> {
                    val k = popNum().coerceIn(0f, 1f)
                    val y = popNum().coerceIn(0f, 1f)
                    val m = popNum().coerceIn(0f, 1f)
                    val c = popNum().coerceIn(0f, 1f)
                    val r = (255f * (1f - c) * (1f - k)).roundToInt().coerceIn(0, 255)
                    val g = (255f * (1f - m) * (1f - k)).roundToInt().coerceIn(0, 255)
                    val b = (255f * (1f - y) * (1f - k)).roundToInt().coerceIn(0, 255)
                    val col = Color.rgb(r, g, b)
                    if (op == "K") state.strokeColor = col else state.fillColor = col
                    if (op == "setcmykcolor") state.strokeColor = col
                }
                "setgray", "g", "G" -> {
                    val gray = (popNum() * 255f).roundToInt().coerceIn(0, 255)
                    val col = Color.rgb(gray, gray, gray)
                    if (op == "G") state.strokeColor = col else state.fillColor = col
                    if (op == "setgray") state.strokeColor = col
                }
                "setlinewidth", "w" -> state.lineWidth = popNum().coerceAtLeast(0.25f)
                "scalefont" -> state.currentFontSize = popNum().coerceIn(6f, 400f)
                "newpath", "n" -> { curPath = Path(); hasPt = false }
                "moveto", "m" -> {
                    val y = popNum(); val x = popNum()
                    curX = x; curY = y; hasPt = true
                    val p = toCanvasPt(x, y, state.matrix)
                    curPath.moveTo(p[0], p[1])
                }
                "rmoveto" -> {
                    val dy = popNum(); val dx = popNum()
                    curX += dx; curY += dy; hasPt = true
                    val p = toCanvasPt(curX, curY, state.matrix)
                    curPath.moveTo(p[0], p[1])
                }
                "lineto", "l", "L" -> {
                    val y = popNum(); val x = popNum()
                    curX = x; curY = y
                    val p = toCanvasPt(x, y, state.matrix)
                    if (hasPt) curPath.lineTo(p[0], p[1]) else curPath.moveTo(p[0], p[1])
                    hasPt = true
                }
                "rlineto" -> {
                    val dy = popNum(); val dx = popNum()
                    curX += dx; curY += dy
                    val p = toCanvasPt(curX, curY, state.matrix)
                    if (hasPt) curPath.lineTo(p[0], p[1]) else curPath.moveTo(p[0], p[1])
                    hasPt = true
                }
                "curveto", "c", "C" -> {
                    val y3 = popNum(); val x3 = popNum()
                    val y2 = popNum(); val x2 = popNum()
                    val y1 = popNum(); val x1 = popNum()
                    val p1 = toCanvasPt(x1, y1, state.matrix)
                    val p2 = toCanvasPt(x2, y2, state.matrix)
                    val p3 = toCanvasPt(x3, y3, state.matrix)
                    if (!hasPt) curPath.moveTo(p1[0], p1[1])
                    curPath.cubicTo(p1[0], p1[1], p2[0], p2[1], p3[0], p3[1])
                    curX = x3; curY = y3; hasPt = true
                }
                "v" -> {
                    val y3 = popNum(); val x3 = popNum()
                    val y2 = popNum(); val x2 = popNum()
                    val p1 = toCanvasPt(curX, curY, state.matrix)
                    val p2 = toCanvasPt(x2, y2, state.matrix)
                    val p3 = toCanvasPt(x3, y3, state.matrix)
                    curPath.cubicTo(p1[0], p1[1], p2[0], p2[1], p3[0], p3[1])
                    curX = x3; curY = y3
                }
                "y" -> {
                    val y3 = popNum(); val x3 = popNum()
                    val y1 = popNum(); val x1 = popNum()
                    val p1 = toCanvasPt(x1, y1, state.matrix)
                    val p2 = toCanvasPt(x3, y3, state.matrix)
                    curPath.cubicTo(p1[0], p1[1], p2[0], p2[1], p2[0], p2[1])
                    curX = x3; curY = y3
                }
                "rcurveto" -> {
                    val dy3 = popNum(); val dx3 = popNum()
                    val dy2 = popNum(); val dx2 = popNum()
                    val dy1 = popNum(); val dx1 = popNum()
                    val p1 = toCanvasPt(curX + dx1, curY + dy1, state.matrix)
                    val p2 = toCanvasPt(curX + dx2, curY + dy2, state.matrix)
                    val p3 = toCanvasPt(curX + dx3, curY + dy3, state.matrix)
                    curPath.cubicTo(p1[0], p1[1], p2[0], p2[1], p3[0], p3[1])
                    curX += dx3; curY += dy3
                }
                "arc", "arcn" -> {
                    val a2 = popNum(); val a1 = popNum(); val r = popNum(); val cy = popNum(); val cx = popNum()
                    val stepDeg = if (op == "arc") 15f else -15f
                    var curDeg = a1
                    val diff = if (op == "arc") ((a2 - a1 + 360f) % 360f).let { if (it == 0f) 360f else it }
                    else -(((a1 - a2 + 360f) % 360f).let { if (it == 0f) 360f else it })
                    val steps = maxOf(4, (abs(diff) / 15f).roundToInt())
                    for (s in 0..steps) {
                        val ang = Math.toRadians((a1 + diff * s / steps).toDouble())
                        val px = cx + r * cos(ang).toFloat()
                        val py = cy + r * sin(ang).toFloat()
                        val pt = toCanvasPt(px, py, state.matrix)
                        if (s == 0 && !hasPt) curPath.moveTo(pt[0], pt[1]) else curPath.lineTo(pt[0], pt[1])
                        curX = px; curY = py; hasPt = true
                    }
                }
                "rectfill", "rectstroke" -> {
                    val rh = popNum(); val rw = popNum(); val ry = popNum(); val rx = popNum()
                    val p1 = toCanvasPt(rx, ry, state.matrix)
                    val p2 = toCanvasPt(rx + rw, ry, state.matrix)
                    val p3 = toCanvasPt(rx + rw, ry + rh, state.matrix)
                    val p4 = toCanvasPt(rx, ry + rh, state.matrix)
                    val rp = Path().apply {
                        moveTo(p1[0], p1[1]); lineTo(p2[0], p2[1]); lineTo(p3[0], p3[1]); lineTo(p4[0], p4[1]); close()
                    }
                    if (op == "rectfill") {
                        emitVectorLayer(rp, state.fillColor, null, 0f, false, "Rect ${pathIdx + 1}")
                    } else {
                        emitVectorLayer(rp, null, state.strokeColor, state.lineWidth, false, "Rect ${pathIdx + 1}")
                    }
                }
                "closepath", "h" -> curPath.close()
                "fill", "f", "F", "eofill", "f*" -> {
                    val eo = op == "eofill" || op == "f*"
                    emitVectorLayer(curPath, state.fillColor, null, 0f, eo, "Shape ${pathIdx + 1}")
                    curPath = Path(); hasPt = false
                }
                "stroke", "S", "s" -> {
                    if (op == "s") curPath.close()
                    emitVectorLayer(curPath, null, state.strokeColor, state.lineWidth, false, "Stroke ${pathIdx + 1}")
                    curPath = Path(); hasPt = false
                }
                "B", "b", "B*", "b*" -> {
                    if (op.startsWith("b")) curPath.close()
                    emitVectorLayer(curPath, state.fillColor, state.strokeColor, state.lineWidth, op.endsWith("*"), "Path ${pathIdx + 1}")
                    curPath = Path(); hasPt = false
                }
                "show" -> {
                    val txt = popStr().trim()
                    if (txt.isNotEmpty()) {
                        val pt = toCanvasPt(curX, curY, state.matrix)
                        val fSize = (state.currentFontSize * scale * matrixAvgScale(state.matrix)).coerceIn(10f, 360f)
                        val boxW = maxOf(48f, txt.length * fSize * 0.65f)
                        val boxH = maxOf(24f, fSize * 1.35f)
                        outLayers.add(
                            TextLayer(
                                name = txt.take(18),
                                x = (pt[0] + boxW / 2f).coerceIn(0f, canvasW.toFloat()),
                                y = (pt[1] - fSize * 0.3f).coerceIn(0f, canvasH.toFloat()),
                                width = boxW,
                                height = boxH,
                                parentGroupId = groupStack.lastOrNull()?.id,
                                text = txt,
                                fontSize = fSize,
                                color = state.fillColor
                            )
                        )
                    }
                }
                "*" -> {
                    val b = popNum(); val a = popNum(); stack.add((a * b).toDouble())
                }
                "div" -> {
                    val b = popNum(); val a = popNum(); stack.add(if (abs(b) > 1e-6f) (a / b).toDouble() else 0.0)
                }
                "pop" -> stack.removeLastOrNull()
            }
        }

        // Clean any empty trailing groups
        val nonEmpty = outLayers.filter { l ->
            l !is GroupLayer || outLayers.any { it.parentGroupId == l.id }
        }
        if (nonEmpty.isEmpty()) return null
        return ProjectState(
            projectName = projectName,
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            background = CanvasBackground.Transparent,
            layers = nonEmpty,
            selectedLayerId = nonEmpty.lastOrNull { it !is GroupLayer }?.id ?: nonEmpty.lastOrNull()?.id
        )
    }

    private data class PsComment(val text: String)
    private data class PsLitString(val text: String) {
        override fun toString() = text
    }
    private object MarkerBracket

    private fun tokenizePostScript(src: String): List<Any> {
        val out = ArrayList<Any>()
        val len = src.length
        var i = 0
        while (i < len) {
            val ch = src[i]
            when {
                ch.isWhitespace() -> i++
                ch == '%' -> {
                    val end = src.indexOf('\n', i).let { if (it < 0) len else it }
                    val comment = src.substring(i, end).trim()
                    if (comment.startsWith("%%") || comment.startsWith("%AI5_") || comment.startsWith("%AI8_") || comment == "%u") {
                        out.add(PsComment(comment))
                    }
                    i = end
                }
                ch == '(' -> {
                    i++
                    val sb = StringBuilder()
                    var depth = 1
                    while (i < len && depth > 0) {
                        val c = src[i++]
                        if (c == '\\' && i < len) {
                            val esc = src[i++]
                            when (esc) {
                                'n' -> sb.append('\n')
                                'r' -> sb.append('\r')
                                't' -> sb.append('\t')
                                else -> sb.append(esc)
                            }
                        } else if (c == '(') {
                            depth++; sb.append(c)
                        } else if (c == ')') {
                            depth--; if (depth > 0) sb.append(c)
                        } else {
                            sb.append(c)
                        }
                    }
                    out.add(PsLitString(sb.toString()))
                }
                ch == '[' || ch == ']' -> {
                    out.add(ch.toString())
                    i++
                }
                ch == '{' || ch == '}' -> i++
                else -> {
                    val start = i
                    while (i < len && !src[i].isWhitespace() && src[i] != '%' && src[i] != '(' && src[i] != '[' && src[i] != ']' && src[i] != '{' && src[i] != '}') {
                        i++
                    }
                    val tok = src.substring(start, i)
                    val num = tok.toDoubleOrNull()
                    if (num != null) out.add(num) else out.add(tok)
                }
            }
        }
        return out
    }

    // ===================== HELPERS =====================

    private fun parseSvgLength(raw: String, defaultVal: Float = 512f): Float {
        val clean = raw.trim().lowercase(Locale.US)
        if (clean.isBlank() || clean.endsWith("%")) return defaultVal
        val num = clean.replace(Regex("(px|pt|pc|mm|cm|in)$"), "").toFloatOrNull() ?: return defaultVal
        return when {
            clean.endsWith("pt") -> num * 1.3333f
            clean.endsWith("pc") -> num * 16f
            clean.endsWith("in") -> num * 96f
            clean.endsWith("cm") -> num * 37.795f
            clean.endsWith("mm") -> num * 3.7795f
            else -> num
        }
    }

    private fun parseStyleMap(style: String): Map<String, String> {
        if (style.isBlank()) return emptyMap()
        val map = HashMap<String, String>()
        style.split(';').forEach { entry ->
            val idx = entry.indexOf(':')
            if (idx > 0) {
                map[entry.substring(0, idx).trim().lowercase(Locale.US)] = entry.substring(idx + 1).trim()
            }
        }
        return map
    }

    private fun parseSvgDefsColors(root: Element): Map<String, Int> {
        val map = HashMap<String, Int>()
        val grads = listOf("linearGradient", "radialGradient")
        for (tag in grads) {
            val nl = root.getElementsByTagName(tag)
            for (i in 0 until nl.length) {
                val el = nl.item(i) as? Element ?: continue
                val id = el.getAttribute("id").takeIf { it.isNotBlank() } ?: continue
                val stops = el.getElementsByTagName("stop")
                for (s in 0 until stops.length) {
                    val stopEl = stops.item(s) as? Element ?: continue
                    val styleMap = parseStyleMap(stopEl.getAttribute("style"))
                    val colStr = styleMap["stop-color"] ?: stopEl.getAttribute("stop-color")
                    val col = parseCssColor(colStr)
                    if (col != null) {
                        map[id] = col
                        break
                    }
                }
            }
        }
        return map
    }

    private fun resolveSvgColor(raw: String, defColors: Map<String, Int>, alphaScale: Float): Int? {
        val s = raw.trim()
        if (s.equals("none", true) || s.equals("transparent", true)) return null
        val base = if (s.startsWith("url(#")) {
            val id = s.removePrefix("url(#").substringBefore(")").trim()
            defColors[id] ?: return null
        } else {
            parseCssColor(s) ?: return null
        }
        val a = (((base ushr 24) and 0xFF) * alphaScale).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (base and 0x00FFFFFF)
    }

    private fun parseCssColor(raw: String): Int? {
        val s = raw.trim().lowercase(Locale.US)
        if (s.isBlank() || s == "none" || s == "transparent") return null
        if (s.startsWith("#")) {
            val hex = s.drop(1)
            val normalized = when (hex.length) {
                3 -> "#${hex[0]}${hex[0]}${hex[1]}${hex[1]}${hex[2]}${hex[2]}"
                4 -> "#${hex[3]}${hex[3]}${hex[0]}${hex[0]}${hex[1]}${hex[1]}${hex[2]}${hex[2]}"
                6 -> "#$hex"
                8 -> "#$hex"
                else -> return null
            }
            return runCatching { Color.parseColor(normalized) }.getOrNull()
        }
        if (s.startsWith("rgb")) {
            val nums = Regex("[-+0-9.]+").findAll(s).mapNotNull { it.value.toFloatOrNull() }.toList()
            if (nums.size >= 3) {
                val r = nums[0].roundToInt().coerceIn(0, 255)
                val g = nums[1].roundToInt().coerceIn(0, 255)
                val b = nums[2].roundToInt().coerceIn(0, 255)
                val a = if (nums.size >= 4) (nums[3].coerceIn(0f, 1f) * 255f).roundToInt() else 255
                return Color.argb(a, r, g, b)
            }
        }
        return when (s) {
            "black" -> Color.BLACK
            "white" -> Color.WHITE
            "red" -> Color.RED
            "green" -> Color.rgb(0, 128, 0)
            "blue" -> Color.BLUE
            "yellow" -> Color.YELLOW
            "cyan" -> Color.CYAN
            "magenta" -> Color.MAGENTA
            "gray", "grey" -> Color.GRAY
            "orange" -> Color.rgb(255, 165, 0)
            "purple" -> Color.rgb(128, 0, 128)
            else -> runCatching { Color.parseColor(s) }.getOrNull()
        }
    }

    private fun parseSvgTransform(attr: String): Matrix {
        val m = Matrix()
        val cmdRegex = Regex("([a-zA-Z]+)\\s*\\(([^)]*)\\)")
        cmdRegex.findAll(attr).forEach { match ->
            val fn = match.groupValues[1].lowercase(Locale.US)
            val nums = Regex("[-+0-9.eE]+").findAll(match.groupValues[2])
                .mapNotNull { it.value.toFloatOrNull() }
                .toList()
            when (fn) {
                "translate" -> if (nums.isNotEmpty()) {
                    m.preTranslate(nums[0], nums.getOrElse(1) { 0f })
                }
                "scale" -> if (nums.isNotEmpty()) {
                    val sx = nums[0]
                    val sy = nums.getOrElse(1) { sx }
                    m.preScale(sx, sy)
                }
                "rotate" -> if (nums.isNotEmpty()) {
                    val ang = nums[0]
                    val cx = nums.getOrElse(1) { 0f }
                    val cy = nums.getOrElse(2) { 0f }
                    m.preRotate(ang, cx, cy)
                }
                "skewx" -> if (nums.isNotEmpty()) {
                    m.preSkew(tan(Math.toRadians(nums[0].toDouble())).toFloat(), 0f)
                }
                "skewy" -> if (nums.isNotEmpty()) {
                    m.preSkew(0f, tan(Math.toRadians(nums[0].toDouble())).toFloat())
                }
                "matrix" -> if (nums.size >= 6) {
                    val cm = Matrix().apply {
                        setValues(floatArrayOf(nums[0], nums[2], nums[4], nums[1], nums[3], nums[5], 0f, 0f, 1f))
                    }
                    m.preConcat(cm)
                }
            }
        }
        return m
    }

    private fun matrixAvgScale(m: Matrix): Float {
        val v = FloatArray(9)
        m.getValues(v)
        val sx = hypot(v[Matrix.MSCALE_X], v[Matrix.MSKEW_Y])
        val sy = hypot(v[Matrix.MSKEW_X], v[Matrix.MSCALE_Y])
        return ((sx + sy) * 0.5f).coerceAtLeast(0.05f)
    }

    private fun elementToAndroidPath(tag: String, el: Element): Path? {
        return when (tag) {
            "path" -> {
                val d = el.getAttribute("d")
                if (d.isBlank()) null else runCatching { androidx.core.graphics.PathParser.createPathFromPathData(d) }.getOrNull()
            }
            "rect" -> {
                val x = el.getAttribute("x").toFloatOrNull() ?: 0f
                val y = el.getAttribute("y").toFloatOrNull() ?: 0f
                val w = el.getAttribute("width").toFloatOrNull() ?: 0f
                val h = el.getAttribute("height").toFloatOrNull() ?: 0f
                if (w <= 0f || h <= 0f) null else {
                    val rx = el.getAttribute("rx").toFloatOrNull() ?: el.getAttribute("ry").toFloatOrNull() ?: 0f
                    val ry = el.getAttribute("ry").toFloatOrNull() ?: rx
                    Path().apply { addRoundRect(RectF(x, y, x + w, y + h), rx, ry, Path.Direction.CW) }
                }
            }
            "circle" -> {
                val cx = el.getAttribute("cx").toFloatOrNull() ?: 0f
                val cy = el.getAttribute("cy").toFloatOrNull() ?: 0f
                val r = el.getAttribute("r").toFloatOrNull() ?: 0f
                if (r <= 0f) null else Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }
            }
            "ellipse" -> {
                val cx = el.getAttribute("cx").toFloatOrNull() ?: 0f
                val cy = el.getAttribute("cy").toFloatOrNull() ?: 0f
                val rx = el.getAttribute("rx").toFloatOrNull() ?: 0f
                val ry = el.getAttribute("ry").toFloatOrNull() ?: 0f
                if (rx <= 0f || ry <= 0f) null else Path().apply {
                    addOval(RectF(cx - rx, cy - ry, cx + rx, cy + ry), Path.Direction.CW)
                }
            }
            "polygon", "polyline" -> {
                val pts = Regex("[-+0-9.eE]+").findAll(el.getAttribute("points"))
                    .mapNotNull { it.value.toFloatOrNull() }.toList()
                if (pts.size < 4) null else Path().apply {
                    moveTo(pts[0], pts[1])
                    var i = 2
                    while (i + 1 < pts.size) {
                        lineTo(pts[i], pts[i + 1])
                        i += 2
                    }
                    if (tag == "polygon") close()
                }
            }
            "line" -> {
                val x1 = el.getAttribute("x1").toFloatOrNull() ?: 0f
                val y1 = el.getAttribute("y1").toFloatOrNull() ?: 0f
                val x2 = el.getAttribute("x2").toFloatOrNull() ?: 0f
                val y2 = el.getAttribute("y2").toFloatOrNull() ?: 0f
                Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
            }
            else -> null
        }
    }

    private fun extractTextContent(el: Element): String {
        val sb = StringBuilder()
        val kids = el.childNodes
        for (i in 0 until kids.length) {
            val n = kids.item(i)
            when (n.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> sb.append(n.textContent ?: "")
                Node.ELEMENT_NODE -> {
                    val cTag = (n as Element).tagName.substringAfter(':').lowercase(Locale.US)
                    if (cTag == "tspan") {
                        if (sb.isNotEmpty() && !sb.endsWith(" ") && !sb.endsWith("\n")) sb.append(' ')
                        sb.append(n.textContent ?: "")
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun decodeSvgImageHref(href: String, baseDir: File?): Bitmap? {
        return try {
            if (href.startsWith("data:image", true)) {
                val b64 = href.substringAfter("base64,", "")
                if (b64.isBlank()) return null
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                run {
        val bOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bOpts)
        var sample = 1
        val maxD = maxOf(bOpts.outWidth, bOpts.outHeight)
        while (maxD / sample > 2048) sample *= 2
        val dOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, dOpts)
    }
            } else if (baseDir != null) {
                val f = File(baseDir, href)
                if (f.exists() && f.isFile) BitmapUtils.decodeFileSafe(f.absolutePath, 1536) else null
            } else null
        } catch (_: Throwable) {
            null
        }
    }

    /** Approximates a transformed Android Path into crisp SVG path string (polygon + smooth segments). */
    fun androidPathToSvgD(path: Path): String {
        val pm = PathMeasure(path, false)
        val sb = StringBuilder()
        val pos = FloatArray(2)
        do {
            val len = pm.length
            if (len < 0.5f) continue
            val steps = (len / 4f).roundToInt().coerceIn(4, 160)
            for (s in 0..steps) {
                val dist = (len * s) / steps
                if (pm.getPosTan(dist, pos, null)) {
                    sb.append(
                        String.format(
                            Locale.US,
                            if (s == 0) "M%.2f %.2f" else " L%.2f %.2f",
                            pos[0], pos[1]
                        )
                    )
                }
            }
            if (pm.isClosed) sb.append(" Z")
            sb.append(' ')
        } while (pm.nextContour())
        return sb.toString().trim()
    }
}
