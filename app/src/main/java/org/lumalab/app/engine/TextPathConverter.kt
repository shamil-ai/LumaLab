package org.lumalab.app.engine

import android.content.Context
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import org.lumalab.app.model.*
import java.util.UUID
import kotlin.math.max

/**
 * Converts any TextLayer (English, Malayalam, Arabic, Hindi, Urdu) into an editable VectorLayer
 * using Android Paint.getTextPath + StaticLayout line positioning so users can stretch, color,
 * stroke, apply 3D materials/filters, or convert glyph outlines directly.
 */
object TextPathConverter {

    fun convertTextLayerToVector(context: Context, layer: TextLayer): VectorLayer? {
        if (layer.text.isBlank()) return null
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = layer.fontSize.coerceAtLeast(12f)
            typeface = FontManager.resolveTypeface(layer.fontKey, layer.isBold, layer.isItalic, layer.fontWeight)
            letterSpacing = layer.letterSpacing
            if (layer.fauxBold) isFakeBoldText = true
            if (layer.fauxItalic) textSkewX = -0.25f
        }

        val availW = layer.width.toInt().coerceAtLeast(64)
        val layoutAlign = when (layer.alignment) {
            TextAlignMode.LEFT -> Layout.Alignment.ALIGN_NORMAL
            TextAlignMode.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_CENTER
        }
        val textDir = when (layer.textDirection) {
            TextDirectionMode.LTR -> TextDirectionHeuristics.LTR
            TextDirectionMode.RTL -> TextDirectionHeuristics.RTL
            TextDirectionMode.AUTO -> TextDirectionHeuristics.FIRSTSTRONG_LTR
        }

        val layout = StaticLayout.Builder.obtain(layer.text, 0, layer.text.length, tp, availW)
            .setAlignment(layoutAlign)
            .setLineSpacing(0f, layer.lineSpacing.coerceIn(0.6f, 3f))
            .setTextDirection(textDir)
            .setIncludePad(true)
            .build()

        val combinedPath = Path()
        for (lineIdx in 0 until layout.lineCount) {
            val start = layout.getLineStart(lineIdx)
            val end = layout.getLineEnd(lineIdx)
            val lineStr = layer.text.substring(start, end).trimEnd('\n', '\r')
            if (lineStr.isEmpty()) continue
            val lineX = layout.getLineLeft(lineIdx)
            val lineBaseline = layout.getLineBaseline(lineIdx).toFloat()
            val linePath = Path()
            tp.getTextPath(lineStr, 0, lineStr.length, lineX, lineBaseline, linePath)
            combinedPath.addPath(linePath)
        }

        val bounds = RectF()
        combinedPath.computeBounds(bounds, true)
        if (bounds.isEmpty || bounds.width() < 2f || bounds.height() < 2f) return null

        val pad = max(4f, layer.stroke.width)
        val outW = bounds.width() + pad * 2f
        val outH = bounds.height() + pad * 2f
        combinedPath.offset(-bounds.left + pad, -bounds.top + pad)

        val svgD = androidPathToSvgD(combinedPath)
        if (svgD.isBlank()) return null

        val pathItem = VectorPathItem(
            svgPathData = svgD,
            fillColor = layer.color,
            strokeColor = if (layer.stroke.enabled) layer.stroke.color else null,
            strokeWidth = if (layer.stroke.enabled) layer.stroke.width else 0f,
            useEvenOdd = false
        )

        return VectorLayer(
            id = UUID.randomUUID().toString(),
            name = "${layer.name} (Path)",
            x = layer.x,
            y = layer.y,
            width = outW,
            height = outH,
            scaleX = layer.scaleX,
            scaleY = layer.scaleY,
            rotation = layer.rotation,
            opacity = layer.opacity,
            isVisible = layer.isVisible,
            isLocked = layer.isLocked,
            shadow = layer.shadow,
            stroke = layer.stroke,
            emboss = layer.emboss,
            blendMode = layer.blendMode,
            parentGroupId = layer.parentGroupId,
            linkUrl = layer.linkUrl,
            paths = listOf(pathItem),
            sourceWidth = outW,
            sourceHeight = outH
        )
    }

    private fun androidPathToSvgD(path: Path): String {
        val pm = PathMeasure(path, false)
        val sb = StringBuilder()
        val pos = FloatArray(2)
        do {
            val len = pm.length
            if (len < 0.5f) continue
            val steps = (len / 2.2f).toInt().coerceIn(8, 240)
            for (i in 0..steps) {
                val d = (i.toFloat() / steps) * len
                if (pm.getPosTan(d, pos, null)) {
                    if (i == 0) sb.append(String.format(java.util.Locale.US, "M%.1f,%.1f ", pos[0], pos[1]))
                    else sb.append(String.format(java.util.Locale.US, "L%.1f,%.1f ", pos[0], pos[1]))
                }
            }
            if (pm.isClosed) sb.append("Z ")
        } while (pm.nextContour())
        return sb.toString().trim()
    }
}
