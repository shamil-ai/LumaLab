package org.lumalab.app.engine

import android.graphics.*
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.Base64
import org.lumalab.app.model.*
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.*

object SvgExporter {

    fun exportProjectToSvg(state: ProjectState, outW: Int = state.canvasWidth, outH: Int = state.canvasHeight): String {
        val cw = state.canvasWidth.toFloat().coerceAtLeast(1f)
        val ch = state.canvasHeight.toFloat().coerceAtLeast(1f)
        val defs = StringBuilder()
        val body = StringBuilder()
        var idCounter = 0

        fun nextId(prefix: String) = "${prefix}_${++idCounter}"

        // Background
        when (val bg = state.background) {
            is CanvasBackground.Transparent -> Unit
            is CanvasBackground.SolidColor -> {
                body.append("  <rect x=\"0\" y=\"0\" width=\"${fmt(cw)}\" height=\"${fmt(ch)}\" ${fillAttrs(bg.color)} />\n")
            }
            is CanvasBackground.Gradient -> {
                val gid = nextId("grad")
                appendGradientDef(defs, gid, bg.config, 0f, 0f, cw, ch)
                body.append("  <rect x=\"0\" y=\"0\" width=\"${fmt(cw)}\" height=\"${fmt(ch)}\" fill=\"url(#$gid)\" />\n")
            }
            is CanvasBackground.Image -> {
                val bmp = BitmapUtils.getCachedBitmap(bg.imagePath, 2048, allowSyncDecode = true)
                if (bmp != null && !bmp.isRecycled) {
                    val b64 = bitmapToDataUri(bmp, asJpeg = true)
                    body.append("  <image x=\"0\" y=\"0\" width=\"${fmt(cw)}\" height=\"${fmt(ch)}\" preserveAspectRatio=\"xMidYMid slice\" href=\"$b64\" />\n")
                }
            }
        }

        // Layers bottom to top
        val byId = state.layers.associateBy { it.id }
        for (layer in state.layers) {
            if (layer is GroupLayer) continue
            if (!LayerGroupUtils.isEffectivelyVisible(layer, byId)) continue
            val effOp = LayerGroupUtils.effectiveOpacity(layer, byId)
            val opAttr = if (effOp < 0.995f) " opacity=\"${fmt3(effOp.coerceIn(0f, 1f))}\"" else ""
            val transform = "translate(${fmt(layer.x)},${fmt(layer.y)}) rotate(${fmt(layer.rotation)}) scale(${fmt3(layer.scaleX)},${fmt3(layer.scaleY)})"
            body.append("  <g transform=\"$transform\"$opAttr>\n")
            when (layer) {
                is TextLayer -> appendTextLayerSvg(body, defs, layer, ::nextId)
                is ShapeLayer -> appendShapeLayerSvg(body, defs, layer, ::nextId)
                is BezierLayer -> appendBezierLayerSvg(body, defs, layer, ::nextId)
                is ArrowLayer -> appendArrowLayerSvg(body, defs, layer, ::nextId)
                is DrawingLayer -> appendDrawingLayerSvg(body, layer)
                is VectorLayer -> appendVectorLayerSvg(body, layer)
                is ImageLayer -> appendImageLayerSvg(body, defs, layer, ::nextId)
                is GroupLayer -> {}
            }
            body.append("  </g>\n")
        }

        val wStr = outW.coerceAtLeast(1)
        val hStr = outH.coerceAtLeast(1)
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" ")
            append("viewBox=\"0 0 ${fmt(cw)} ${fmt(ch)}\" width=\"$wStr\" height=\"$hStr\">\n")
            if (defs.isNotEmpty()) {
                append("  <defs>\n")
                append(defs)
                append("  </defs>\n")
            }
            append(body)
            append("</svg>\n")
        }
    }

    private fun appendTextLayerSvg(
        out: StringBuilder,
        defs: StringBuilder,
        layer: TextLayer,
        nextId: (String) -> String
    ) {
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

        val totalHeight = layout.height.toFloat().coerceAtLeast(layer.fontSize * 1.15f)
        val maxLineW = (0 until layout.lineCount).maxOfOrNull { layout.getLineWidth(it) } ?: 12f

        // Optional text background box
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
            val bgTop = -totalHeight / 2f - padT
            val bgBottom = totalHeight / 2f + padB
            val fillStr = if (layer.textBgGradient != null) {
                val gid = nextId("tbg")
                appendGradientDef(defs, gid, layer.textBgGradient, bgLeft, bgTop, bgRight, bgBottom)
                "fill=\"url(#$gid)\""
            } else {
                fillAttrs(layer.textBgColor ?: 0)
            }
            out.append("    <rect x=\"${fmt(bgLeft)}\" y=\"${fmt(bgTop)}\" width=\"${fmt(bgRight - bgLeft)}\" height=\"${fmt(bgBottom - bgTop)}\" rx=\"${fmt(layer.textBgRadius)}\" $fillStr />\n")
        }

        // Convert shaped text glyphs to exact SVG <path d="..."/> outlines
        val combinedOutline = Path()
        val linePath = Path()
        val originX = -availW / 2f
        val originY = -layout.height / 2f
        for (lineIdx in 0 until layout.lineCount) {
            val start = layout.getLineStart(lineIdx)
            val end = layout.getLineEnd(lineIdx)
            val lineStr = rawText.substring(start, end).trimEnd('\n', '\r')
            if (lineStr.isEmpty()) continue
            val lx = originX + layout.getLineLeft(lineIdx)
            val ly = originY + layout.getLineBaseline(lineIdx)
            linePath.reset()
            paint.getTextPath(lineStr, 0, lineStr.length, lx, ly, linePath)
            combinedOutline.addPath(linePath)
        }

        val svgD = androidPathToSvgData(combinedOutline, flatTolerance = 0.65f)
        if (svgD.isNotBlank()) {
            val fillAttr = if (layer.gradient != null) {
                val gid = nextId("tgrad")
                appendGradientDef(defs, gid, layer.gradient, -availW / 2f, -totalHeight / 2f, availW / 2f, totalHeight / 2f)
                "fill=\"url(#$gid)\""
            } else {
                fillAttrs(layer.color)
            }
            val strokeAttr = if (layer.stroke.enabled && layer.stroke.width > 0f) {
                " stroke=\"${hexRgb(layer.stroke.color)}\" stroke-width=\"${fmt(layer.stroke.width * 2f)}\" stroke-linejoin=\"round\" stroke-linecap=\"round\" paint-order=\"stroke fill\""
            } else ""
            out.append("    <path d=\"$svgD\" $fillAttr fill-rule=\"nonzero\"$strokeAttr />\n")
        }
    }

    private fun appendShapeLayerSvg(
        out: StringBuilder,
        defs: StringBuilder,
        layer: ShapeLayer,
        nextId: (String) -> String
    ) {
        val hw = layer.width / 2f
        val hh = layer.height / 2f
        val path = CanvasRenderer.buildShapePath(layer.shapeType, -hw, -hh, hw, hh, layer.cornerRadius)
        val d = androidPathToSvgData(path, flatTolerance = 0.8f)
        if (d.isBlank()) return
        val fillAttr = if (layer.fillGradient != null) {
            val gid = nextId("sgrad")
            appendGradientDef(defs, gid, layer.fillGradient, -hw, -hh, hw, hh)
            "fill=\"url(#$gid)\""
        } else {
            fillAttrs(layer.fillColor)
        }
        val strokeAttr = if (layer.stroke.enabled && layer.stroke.width > 0f) {
            " stroke=\"${hexRgb(layer.stroke.color)}\" stroke-width=\"${fmt(layer.stroke.width)}\" stroke-linejoin=\"round\" stroke-linecap=\"round\""
        } else ""
        out.append("    <path d=\"$d\" $fillAttr$strokeAttr />\n")
    }

    private fun appendBezierLayerSvg(
        out: StringBuilder,
        defs: StringBuilder,
        layer: BezierLayer,
        nextId: (String) -> String
    ) {
        if (layer.nodes.size < 2) return
        val hw = layer.width / 2f
        val hh = layer.height / 2f
        fun nx(v: Float) = -hw + v * layer.width
        fun ny(v: Float) = -hh + v * layer.height

        val nodes = layer.nodes
        val d = StringBuilder()
        d.append("M${fmt(nx(nodes[0].x))} ${fmt(ny(nodes[0].y))}")
        for (i in 1 until nodes.size) {
            val prev = nodes[i - 1]
            val cur = nodes[i]
            d.append(" C${fmt(nx(prev.c2x))} ${fmt(ny(prev.c2y))} ${fmt(nx(cur.c1x))} ${fmt(ny(cur.c1y))} ${fmt(nx(cur.x))} ${fmt(ny(cur.y))}")
        }
        if (layer.isClosed && nodes.size >= 3) {
            val last = nodes.last()
            val first = nodes.first()
            d.append(" C${fmt(nx(last.c2x))} ${fmt(ny(last.c2y))} ${fmt(nx(first.c1x))} ${fmt(ny(first.c1y))} ${fmt(nx(first.x))} ${fmt(ny(first.y))} Z")
        }

        val fillAttr = if (layer.fillEnabled) {
            if (layer.fillGradient != null) {
                val gid = nextId("bgrad")
                appendGradientDef(defs, gid, layer.fillGradient, -hw, -hh, hw, hh)
                "fill=\"url(#$gid)\""
            } else {
                fillAttrs(layer.fillColor)
            }
        } else {
            "fill=\"none\""
        }
        val pathId = nextId("bp")
        defs.append("    <path id=\"$pathId\" d=\"$d\" />\n")
        if (!layer.textOnPathEnabled || layer.pathShowRibbon) {
            val strokeAttr = if (layer.stroke.enabled && layer.stroke.width > 0f) {
                " stroke=\"${hexRgb(layer.stroke.color)}\" stroke-width=\"${fmt(layer.stroke.width)}\" stroke-linecap=\"round\" stroke-linejoin=\"round\""
            } else ""
            out.append("    <path d=\"$d\" $fillAttr$strokeAttr />\n")
        }
        if (layer.textOnPathEnabled && layer.pathShowRibbon && layer.pathRibbonWidth > 0.5f) {
            val rCol = layer.pathRibbonColor ?: if (layer.fillEnabled) layer.fillColor else layer.stroke.color
            out.append("    <path d=\"$d\" fill=\"none\" stroke=\"${hexRgb(rCol)}\" stroke-width=\"${fmt(layer.pathRibbonWidth)}\" stroke-linecap=\"round\" stroke-linejoin=\"round\" />\n")
        }
        if (layer.textOnPathEnabled && layer.pathText.isNotBlank()) {
            val esc = layer.pathText.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            val startOff = "${(50f + layer.pathHOffset * 0.45f).coerceIn(0f, 100f).roundToInt()}%"
            val weight = if (layer.pathTextBold) " font-weight=\"bold\"" else ""
            val style = if (layer.pathTextItalic) " font-style=\"italic\"" else ""
            out.append("    <text font-size=\"${fmt(layer.pathTextSize)}\" ${fillAttrs(layer.pathTextColor)}$weight$style text-anchor=\"middle\" dy=\"${fmt(layer.pathVOffset)}\">")
            out.append("<textPath href=\"#$pathId\" startOffset=\"$startOff\">$esc</textPath></text>\n")
        }
    }

    private fun appendArrowLayerSvg(
        out: StringBuilder,
        defs: StringBuilder,
        layer: ArrowLayer,
        nextId: (String) -> String
    ) {
        val hw = layer.width / 2f
        val hh = layer.height / 2f
        val path = buildArrowOutlinePath(layer)
        val d = androidPathToSvgData(path, flatTolerance = 0.8f)
        if (d.isBlank()) return
        val fillAttr = if (layer.fillGradient != null) {
            val gid = nextId("agrad")
            appendGradientDef(defs, gid, layer.fillGradient, -hw, -hh, hw, hh)
            "fill=\"url(#$gid)\""
        } else {
            fillAttrs(layer.fillColor)
        }
        val strokeAttr = if (layer.stroke.enabled && layer.stroke.width > 0f) {
            " stroke=\"${hexRgb(layer.stroke.color)}\" stroke-width=\"${fmt(layer.stroke.width)}\" stroke-linejoin=\"round\" stroke-linecap=\"round\""
        } else ""
        out.append("    <path d=\"$d\" $fillAttr$strokeAttr />\n")
    }

    private fun appendDrawingLayerSvg(out: StringBuilder, layer: DrawingLayer) {
        val hw = layer.width / 2f
        val hh = layer.height / 2f
        for (stroke in layer.strokes) {
            if (stroke.isEraser || stroke.points.isEmpty()) continue
            val pts = stroke.points
            if (pts.size == 1) {
                val p = pts[0]
                out.append("    <circle cx=\"${fmt(p.x - hw)}\" cy=\"${fmt(p.y - hh)}\" r=\"${fmt(stroke.width / 2f)}\" ${fillAttrs(stroke.color)} />\n")
            } else {
                val d = StringBuilder()
                d.append("M${fmt(pts[0].x - hw)} ${fmt(pts[0].y - hh)}")
                for (i in 1 until pts.size) {
                    val prev = pts[i - 1]
                    val cur = pts[i]
                    val mx = (prev.x + cur.x) * 0.5f - hw
                    val my = (prev.y + cur.y) * 0.5f - hh
                    d.append(" Q${fmt(prev.x - hw)} ${fmt(prev.y - hh)} ${fmt(mx)} ${fmt(my)}")
                }
                val last = pts.last()
                d.append(" L${fmt(last.x - hw)} ${fmt(last.y - hh)}")
                val fill = if (stroke.fillInside) {
                    d.append(" Z")
                    fillAttrs(stroke.color)
                } else "fill=\"none\""
                val dash = if (stroke.isDashed) " stroke-dasharray=\"${fmt(stroke.width * 2.2f)} ${fmt(stroke.width * 1.6f)}\"" else ""
                out.append("    <path d=\"$d\" $fill stroke=\"${hexRgb(stroke.color)}\" stroke-width=\"${fmt(stroke.width)}\" stroke-linecap=\"round\" stroke-linejoin=\"round\"$dash />\n")
            }
        }
    }

    private fun appendVectorLayerSvg(out: StringBuilder, layer: VectorLayer) {
        val hw = layer.width.coerceAtLeast(1f) / 2f
        val hh = layer.height.coerceAtLeast(1f) / 2f
        val sx = layer.width.coerceAtLeast(1f) / layer.sourceWidth.coerceAtLeast(1f)
        val sy = layer.height.coerceAtLeast(1f) / layer.sourceHeight.coerceAtLeast(1f)
        out.append("    <g transform=\"translate(${fmt(-hw)},${fmt(-hh)}) scale(${fmt3(sx)},${fmt3(sy)})\">\n")
        for (item in layer.paths) {
            if (item.svgPathData.isBlank()) continue
            val fillCol = layer.fillColorOverride ?: item.fillColor
            val fillRule = if (item.useEvenOdd) " fill-rule=\"evenodd\"" else ""
            val strokeAttr = if (item.strokeColor != null && item.strokeWidth > 0f) {
                " stroke=\"${hexRgb(item.strokeColor)}\" stroke-width=\"${fmt(item.strokeWidth)}\" stroke-linejoin=\"round\" stroke-linecap=\"round\""
            } else if (layer.stroke.enabled && layer.stroke.width > 0f) {
                " stroke=\"${hexRgb(layer.stroke.color)}\" stroke-width=\"${fmt(layer.stroke.width / ((sx + sy) * 0.5f).coerceAtLeast(0.05f))}\" stroke-linejoin=\"round\" stroke-linecap=\"round\""
            } else ""
            out.append("      <path d=\"${item.svgPathData}\" ${fillAttrs(fillCol)}$fillRule$strokeAttr />\n")
        }
        out.append("    </g>\n")
    }

    private fun appendImageLayerSvg(
        out: StringBuilder,
        defs: StringBuilder,
        layer: ImageLayer,
        nextId: (String) -> String
    ) {
        val raw = BitmapUtils.getCachedBitmap(layer.imagePath, 2048, allowSyncDecode = true) ?: return
        if (raw.isRecycled || raw.width <= 0 || raw.height <= 0) return
        val crop = layer.cropRect.clamped()
        val sx = (crop.left * raw.width).roundToInt().coerceIn(0, raw.width - 1)
        val sy = (crop.top * raw.height).roundToInt().coerceIn(0, raw.height - 1)
        val sw = ((crop.right - crop.left) * raw.width).roundToInt().coerceIn(1, raw.width - sx)
        val sh = ((crop.bottom - crop.top) * raw.height).roundToInt().coerceIn(1, raw.height - sy)
        val cropped = if (sx == 0 && sy == 0 && sw == raw.width && sh == raw.height) raw else Bitmap.createBitmap(raw, sx, sy, sw, sh)
        val dataUri = bitmapToDataUri(cropped, asJpeg = false)
        if (cropped !== raw && !cropped.isRecycled) cropped.recycle()

        val hw = layer.width.coerceAtLeast(1f) / 2f
        val hh = layer.height.coerceAtLeast(1f) / 2f
        var clipAttr = ""
        if (layer.cornerRadius > 0.5f) {
            val cid = nextId("clip")
            val r = layer.cornerRadius.coerceIn(0f, minOf(hw, hh))
            defs.append("    <clipPath id=\"$cid\"><rect x=\"${fmt(-hw)}\" y=\"${fmt(-hh)}\" width=\"${fmt(layer.width)}\" height=\"${fmt(layer.height)}\" rx=\"${fmt(r)}\" /></clipPath>\n")
            clipAttr = " clip-path=\"url(#$cid)\""
        }
        out.append("    <image x=\"${fmt(-hw)}\" y=\"${fmt(-hh)}\" width=\"${fmt(layer.width)}\" height=\"${fmt(layer.height)}\" preserveAspectRatio=\"none\"$clipAttr href=\"$dataUri\" />\n")
    }

    fun buildArrowOutlinePath(layer: ArrowLayer): Path {
        val hw = layer.width / 2f
        val hh = layer.height / 2f
        val shaftHalf = (layer.shaftThickness / 2f).coerceIn(2f, maxOf(2f, hh * 0.7f))
        val headSize = layer.headSize.coerceIn(16f, maxOf(16f, hw * 0.9f))
        val headHalfH = (headSize * 0.72f).coerceAtMost(hh)
        val leftX = -hw
        val rightX = hw
        val headBaseX = if (layer.headStyle == ArrowHeadStyle.NONE) rightX else (rightX - headSize).coerceAtLeast(leftX + 12f)
        val tailEndX = when (layer.tailStyle) {
            ArrowTailStyle.NONE -> leftX
            ArrowTailStyle.REVERSE_ARROW -> (leftX + headSize * 0.85f).coerceAtMost(headBaseX - 8f)
            ArrowTailStyle.FEATHER -> (leftX + headSize * 0.7f).coerceAtMost(headBaseX - 8f)
            ArrowTailStyle.CIRCLE -> (leftX + shaftHalf * 2.2f).coerceAtMost(headBaseX - 8f)
            ArrowTailStyle.DIAMOND -> (leftX + headSize * 0.65f).coerceAtMost(headBaseX - 8f)
        }
        val arrowPath = Path()
        arrowPath.moveTo(tailEndX, -shaftHalf)
        arrowPath.lineTo(headBaseX, -shaftHalf)
        when (layer.headStyle) {
            ArrowHeadStyle.TRIANGLE -> {
                arrowPath.lineTo(headBaseX, -headHalfH)
                arrowPath.lineTo(rightX, 0f)
                arrowPath.lineTo(headBaseX, headHalfH)
                arrowPath.lineTo(headBaseX, shaftHalf)
            }
            ArrowHeadStyle.STEALTH -> {
                val notchX = headBaseX + headSize * 0.25f
                arrowPath.lineTo(headBaseX - headSize * 0.1f, -headHalfH)
                arrowPath.lineTo(rightX, 0f)
                arrowPath.lineTo(headBaseX - headSize * 0.1f, headHalfH)
                arrowPath.lineTo(notchX, shaftHalf)
            }
            ArrowHeadStyle.DIAMOND -> {
                val midX = (headBaseX + rightX) / 2f
                arrowPath.lineTo(midX, -headHalfH * 0.8f)
                arrowPath.lineTo(rightX, 0f)
                arrowPath.lineTo(midX, headHalfH * 0.8f)
                arrowPath.lineTo(headBaseX, shaftHalf)
            }
            ArrowHeadStyle.CIRCLE -> arrowPath.lineTo(headBaseX, shaftHalf)
            ArrowHeadStyle.NONE, ArrowHeadStyle.OPEN -> {
                arrowPath.lineTo(rightX, -shaftHalf)
                arrowPath.lineTo(rightX, shaftHalf)
            }
        }
        arrowPath.lineTo(tailEndX, shaftHalf)
        when (layer.tailStyle) {
            ArrowTailStyle.NONE, ArrowTailStyle.CIRCLE -> arrowPath.close()
            ArrowTailStyle.FEATHER -> {
                arrowPath.lineTo(leftX, headHalfH * 0.72f)
                arrowPath.lineTo(leftX + (tailEndX - leftX) * 0.38f, 0f)
                arrowPath.lineTo(leftX, -headHalfH * 0.72f)
                arrowPath.close()
            }
            ArrowTailStyle.DIAMOND -> {
                val midX = (leftX + tailEndX) / 2f
                arrowPath.lineTo(midX, headHalfH * 0.65f)
                arrowPath.lineTo(leftX, 0f)
                arrowPath.lineTo(midX, -headHalfH * 0.65f)
                arrowPath.close()
            }
            ArrowTailStyle.REVERSE_ARROW -> {
                arrowPath.lineTo(tailEndX, headHalfH * 0.9f)
                arrowPath.lineTo(leftX, 0f)
                arrowPath.lineTo(tailEndX, -headHalfH * 0.9f)
                arrowPath.close()
            }
        }
        if (layer.headStyle == ArrowHeadStyle.CIRCLE) {
            arrowPath.addCircle(rightX - headSize * 0.45f, 0f, headSize * 0.45f, Path.Direction.CW)
        }
        if (layer.tailStyle == ArrowTailStyle.CIRCLE) {
            arrowPath.addCircle(leftX + shaftHalf * 1.4f, 0f, shaftHalf * 1.4f, Path.Direction.CW)
        }
        return arrowPath
    }

    fun androidPathToSvgData(path: Path, flatTolerance: Float = 0.7f): String {
        if (path.isEmpty) return ""
        if (Build.VERSION.SDK_INT >= 34) {
            val sb = StringBuilder()
            val iter = path.getPathIterator()
            val pts = FloatArray(8)
            while (iter.hasNext()) {
                when (iter.next(pts, 0)) {
                    PathIterator.VERB_MOVE -> sb.append("M${fmt(pts[0])} ${fmt(pts[1])} ")
                    PathIterator.VERB_LINE -> sb.append("L${fmt(pts[2])} ${fmt(pts[3])} ")
                    PathIterator.VERB_QUAD -> sb.append("Q${fmt(pts[2])} ${fmt(pts[3])} ${fmt(pts[4])} ${fmt(pts[5])} ")
                    PathIterator.VERB_CONIC -> {
                        val w = if (pts[6].isFinite() && pts[6] >= 0f) pts[6] else 0.70710678f
                        val a = (4f * w) / (3f * (1f + w))
                        val cx1 = pts[0] + a * (pts[2] - pts[0])
                        val cy1 = pts[1] + a * (pts[3] - pts[1])
                        val cx2 = pts[4] + a * (pts[2] - pts[4])
                        val cy2 = pts[5] + a * (pts[3] - pts[5])
                        sb.append("C${fmt(cx1)} ${fmt(cy1)} ${fmt(cx2)} ${fmt(cy2)} ${fmt(pts[4])} ${fmt(pts[5])} ")
                    }
                    PathIterator.VERB_CUBIC -> sb.append("C${fmt(pts[2])} ${fmt(pts[3])} ${fmt(pts[4])} ${fmt(pts[5])} ${fmt(pts[6])} ${fmt(pts[7])} ")
                    PathIterator.VERB_CLOSE -> sb.append("Z ")
                    PathIterator.VERB_DONE -> Unit
                    else -> Unit
                }
            }
            return sb.toString().trim()
        }
        val sb = StringBuilder()
        val pm = PathMeasure(path, false)
        val pos = FloatArray(2)
        do {
            val len = pm.length
            if (len <= 0.1f) continue
            val steps = (len / flatTolerance).roundToInt().coerceIn(4, 180)
            for (i in 0..steps) {
                val dist = (i.toFloat() / steps) * len
                if (pm.getPosTan(dist, pos, null)) {
                    sb.append(if (i == 0) "M${fmt(pos[0])} ${fmt(pos[1])}" else " L${fmt(pos[0])} ${fmt(pos[1])}")
                }
            }
            if (pm.isClosed) sb.append(" Z")
            sb.append(" ")
        } while (pm.nextContour())
        return sb.toString().trim()
    }

    private fun appendGradientDef(
        defs: StringBuilder,
        id: String,
        cfg: GradientConfig,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ) {
        val stops = cfg.resolvedStops()
        val bw = (right - left).coerceAtLeast(1f)
        val bh = (bottom - top).coerceAtLeast(1f)
        if (cfg.type == GradientType.RADIAL) {
            val cx = left + (cfg.startX ?: 0.5f) * bw
            val cy = top + (cfg.startY ?: 0.5f) * bh
            val ex = left + (cfg.endX ?: 1f) * bw
            val ey = top + (cfg.endY ?: 0.5f) * bh
            val r = if (cfg.startX != null && cfg.endX != null) hypot(ex - cx, ey - cy).coerceAtLeast(1f) else maxOf(bw, bh) * 0.68f
            defs.append("    <radialGradient id=\"$id\" gradientUnits=\"userSpaceOnUse\" cx=\"${fmt(cx)}\" cy=\"${fmt(cy)}\" r=\"${fmt(r)}\">\n")
            for (s in stops) {
                val op = ((s.color ushr 24) and 0xFF) / 255f
                defs.append("      <stop offset=\"${fmt3(s.position.coerceIn(0f, 1f))}\" stop-color=\"${hexRgb(s.color)}\" stop-opacity=\"${fmt3(op)}\" />\n")
            }
            defs.append("    </radialGradient>\n")
        } else {
            val rad = Math.toRadians(cfg.angleDegrees.toDouble())
            val sx = if (cfg.startX != null) left + cfg.startX * bw else (left + right) / 2f - cos(rad).toFloat() * bw * 0.5f
            val sy = if (cfg.startY != null) top + cfg.startY * bh else (top + bottom) / 2f - sin(rad).toFloat() * bh * 0.5f
            val ex = if (cfg.endX != null) left + cfg.endX * bw else (left + right) / 2f + cos(rad).toFloat() * bw * 0.5f
            val ey = if (cfg.endY != null) top + cfg.endY * bh else (top + bottom) / 2f + sin(rad).toFloat() * bh * 0.5f
            val spread = if (cfg.type == GradientType.REFLECTED) " spreadMethod=\"reflect\"" else ""
            defs.append("    <linearGradient id=\"$id\" gradientUnits=\"userSpaceOnUse\" x1=\"${fmt(sx)}\" y1=\"${fmt(sy)}\" x2=\"${fmt(ex)}\" y2=\"${fmt(ey)}\"$spread>\n")
            for (s in stops) {
                val op = ((s.color ushr 24) and 0xFF) / 255f
                defs.append("      <stop offset=\"${fmt3(s.position.coerceIn(0f, 1f))}\" stop-color=\"${hexRgb(s.color)}\" stop-opacity=\"${fmt3(op)}\" />\n")
            }
            defs.append("    </linearGradient>\n")
        }
    }

    private fun bitmapToDataUri(bmp: Bitmap, asJpeg: Boolean): String {
        val baos = ByteArrayOutputStream()
        if (asJpeg) {
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, baos)
            return "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        }
        bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
        return "data:image/png;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    private fun hexRgb(color: Int): String = String.format(Locale.US, "#%06X", color and 0xFFFFFF)

    private fun fillAttrs(color: Int): String {
        val op = ((color ushr 24) and 0xFF) / 255f
        return if (op < 0.995f) "fill=\"${hexRgb(color)}\" fill-opacity=\"${fmt3(op)}\"" else "fill=\"${hexRgb(color)}\""
    }

    private fun fmt(v: Float): String = String.format(Locale.US, "%.2f", if (v.isFinite()) v else 0f)
    private fun fmt3(v: Float): String = String.format(Locale.US, "%.3f", if (v.isFinite()) v else 0f)
}
