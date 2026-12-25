package org.lumalab.app.engine

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristic
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.LruCache
import androidx.core.graphics.PathParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.lumalab.app.model.BezierLayer
import org.lumalab.app.model.CanvasLayer
import org.lumalab.app.model.ImageLayer
import org.lumalab.app.model.ShapeInTextConfig
import org.lumalab.app.model.ShapeLayer
import org.lumalab.app.model.ShapeType
import org.lumalab.app.model.StrokePoint
import org.lumalab.app.model.TextAlignMode
import org.lumalab.app.model.TextDirectionMode
import org.lumalab.app.model.TextLayer
import org.lumalab.app.model.TextWrapMode
import org.lumalab.app.model.VectorLayer
import org.lumalab.app.model.WrapInShapeType
import org.lumalab.app.model.WrapOutContour
import org.lumalab.app.model.WrapOutSide
import java.text.BreakIterator
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class MagazineFlowResult(
    val overflows: Boolean,
    val contentHeightUsed: Float,
    val consumedEndOffset: Int = 0
)

data class WrapObstacleBox(
    val rect: RectF,
    val mode: TextWrapMode,
    val margin: Float,
    val marginL: Float = margin,
    val marginR: Float = margin,
    val marginT: Float = margin,
    val marginB: Float = margin,
    val wrapTo: WrapOutSide = WrapOutSide.BOTH,
    val edgePoints: List<StrokePoint> = emptyList(),
    val imagePath: String? = null,
    val shapeType: ShapeType? = null,
    val bezierLayer: BezierLayer? = null,
    val vectorLayer: VectorLayer? = null
)

object TextWrapEngine {

    const val CHAR_COLUMN_BREAK = '\u000B'
    const val CHAR_BOX_BREAK = '\u000C'

    private class ScratchWrapPaints {
        val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
        val strokePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
    }

    private val scratchWrap = ThreadLocal.withInitial(::ScratchWrapPaints)
    private val overflowStatusMap = ConcurrentHashMap<String, Boolean>()
    private val contourScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tightContourCache = LruCache<String, Pair<FloatArray, FloatArray>>(64)
    private val pendingContourScans = ConcurrentHashMap<String, Boolean>()

    fun defaultEdgePoints(): List<StrokePoint> = listOf(
        StrokePoint(0.15f, 0.05f),
        StrokePoint(0.85f, 0.05f),
        StrokePoint(0.95f, 0.50f),
        StrokePoint(0.85f, 0.95f),
        StrokePoint(0.15f, 0.95f),
        StrokePoint(0.05f, 0.50f)
    )

    fun effectiveMargins(layer: CanvasLayer): FloatArray {
        val (base, l, r, t, b) = when (layer) {
            is ImageLayer -> floatArrayOf(layer.textWrapMargin, layer.textWrapMarginL, layer.textWrapMarginR, layer.textWrapMarginT, layer.textWrapMarginB)
            is ShapeLayer -> floatArrayOf(layer.textWrapMargin, layer.textWrapMarginL, layer.textWrapMarginR, layer.textWrapMarginT, layer.textWrapMarginB)
            is VectorLayer -> floatArrayOf(layer.textWrapMargin, layer.textWrapMarginL, layer.textWrapMarginR, layer.textWrapMarginT, layer.textWrapMarginB)
            is BezierLayer -> floatArrayOf(layer.textWrapMargin, layer.textWrapMarginL, layer.textWrapMarginR, layer.textWrapMarginT, layer.textWrapMarginB)
            else -> floatArrayOf(16f, -999f, -999f, -999f, -999f)
        }
        return floatArrayOf(
            if (l > -500f) l else base,
            if (r > -500f) r else base,
            if (t > -500f) t else base,
            if (b > -500f) b else base
        )
    }

    private fun getOrRequestTightAlphaContour(imagePath: String): Pair<FloatArray, FloatArray>? {
        tightContourCache.get(imagePath)?.let { return it }
        if (pendingContourScans.putIfAbsent(imagePath, true) == null) {
            contourScope.launch {
                try {
                    val bmp = if (imagePath.startsWith(BitmapUtils.ASSET_PREFIX)) {
                        BitmapUtils.decodeAssetSafe(imagePath.removePrefix(BitmapUtils.ASSET_PREFIX), 128)
                    } else {
                        BitmapUtils.decodeFileSafe(imagePath, 128)
                    }
                    if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                        val bw = bmp.width
                        val bh = bmp.height
                        val pixels = IntArray(bw * bh)
                        bmp.getPixels(pixels, 0, bw, 0, 0, bw, bh)
                        if (!bmp.isRecycled) bmp.recycle()
                        val rows = 128
                        val lefts = FloatArray(rows) { -1f }
                        val rights = FloatArray(rows) { -1f }
                        for (r in 0 until rows) {
                            val py = ((r + 0.5f) / rows * bh).toInt().coerceIn(0, bh - 1)
                            val rowOff = py * bw
                            var lPx = bw
                            var rPx = -1
                            for (x in 0 until bw) {
                                if (((pixels[rowOff + x] ushr 24) and 0xFF) > 20) {
                                    if (x < lPx) lPx = x
                                    if (x > rPx) rPx = x
                                }
                            }
                            if (rPx >= lPx) {
                                lefts[r] = lPx.toFloat() / bw
                                rights[r] = (rPx + 1).toFloat() / bw
                            }
                        }
                        tightContourCache.put(imagePath, lefts to rights)
                        BitmapUtils.notifyAsyncUpdate()
                    }
                } finally {
                    pendingContourScans.remove(imagePath)
                }
            }
        }
        return null
    }

    fun isLayerOverflowing(layerId: String): Boolean = overflowStatusMap[layerId] == true

    fun updateOverflowFlag(layerId: String, overflows: Boolean) {
        overflowStatusMap[layerId] = overflows
    }

    fun needsMagazineFlowEngine(layer: TextLayer, hasObstacles: Boolean): Boolean {
        return layer.columnCount > 1 ||
            layer.areaHeight > 0f ||
            layer.wrapInEnabled ||
            layer.wrapOutActive ||
            layer.dropCapEnabled ||
            layer.hangingIndent > 0.5f ||
            !layer.flowGroupId.isNullOrBlank() ||
            layer.text.contains(CHAR_COLUMN_BREAK) ||
            layer.text.contains(CHAR_BOX_BREAK) ||
            (hasObstacles && !layer.ignoreTextWrap)
    }

    fun buildWrapInPath(
        shapeType: WrapInShapeType,
        targetLayer: CanvasLayer?,
        boxW: Float,
        boxH: Float,
        padding: Float
    ): Path {
        val pad = padding.coerceIn(0f, minOf(boxW, boxH) * 0.35f)
        val l = pad
        val t = pad
        val r = (boxW - pad).coerceAtLeast(l + 16f)
        val b = (boxH - pad).coerceAtLeast(t + 16f)
        val w = r - l
        val h = b - t
        val cx = (l + r) * 0.5f
        val cy = (t + b) * 0.5f
        val path = Path()

        when (shapeType) {
            WrapInShapeType.CIRCLE -> {
                val rad = minOf(w, h) * 0.5f
                path.addCircle(cx, cy, rad, Path.Direction.CW)
            }
            WrapInShapeType.OVAL -> {
                path.addOval(RectF(l, t, r, b), Path.Direction.CW)
            }
            WrapInShapeType.ROUNDED_RECT -> {
                val cr = minOf(w, h) * 0.18f
                path.addRoundRect(RectF(l, t, r, b), cr, cr, Path.Direction.CW)
            }
            WrapInShapeType.DIAMOND -> {
                path.moveTo(cx, t)
                path.lineTo(r, cy)
                path.lineTo(cx, b)
                path.lineTo(l, cy)
                path.close()
            }
            WrapInShapeType.HEXAGON -> {
                val rx = w * 0.5f
                val ry = h * 0.5f
                for (i in 0 until 6) {
                    val ang = -PI / 2.0 + i * (PI / 3.0)
                    val px = cx + (rx * cos(ang)).toFloat()
                    val py = cy + (ry * sin(ang)).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            WrapInShapeType.HEART -> {
                path.moveTo(cx, t + h * 0.28f)
                path.cubicTo(cx - w * 0.15f, t - h * 0.02f, l, t + h * 0.05f, l, t + h * 0.34f)
                path.cubicTo(l, t + h * 0.62f, cx - w * 0.22f, t + h * 0.80f, cx, b)
                path.cubicTo(cx + w * 0.22f, t + h * 0.80f, r, t + h * 0.62f, r, t + h * 0.34f)
                path.cubicTo(r, t + h * 0.05f, cx + w * 0.15f, t - h * 0.02f, cx, t + h * 0.28f)
                path.close()
            }
            WrapInShapeType.ARCH -> {
                val arcH = minOf(h * 0.55f, w * 0.5f)
                path.moveTo(l, b)
                path.lineTo(l, t + arcH)
                path.arcTo(RectF(l, t, r, t + arcH * 2f), 180f, 180f, false)
                path.lineTo(r, b)
                path.close()
            }
            WrapInShapeType.STAR -> {
                val outerRx = w * 0.5f
                val outerRy = h * 0.5f
                val innerRx = outerRx * 0.44f
                val innerRy = outerRy * 0.44f
                for (i in 0 until 10) {
                    val ang = -PI / 2.0 + i * (PI / 5.0)
                    val rx = if (i % 2 == 0) outerRx else innerRx
                    val ry = if (i % 2 == 0) outerRy else innerRy
                    val px = cx + (rx * cos(ang)).toFloat()
                    val py = cy + (ry * sin(ang)).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            WrapInShapeType.SPEECH_BUBBLE -> {
                val tailH = h * 0.16f
                val bodyBot = b - tailH
                val cr = minOf(w, bodyBot - t) * 0.16f
                path.addRoundRect(RectF(l, t, r, bodyBot), cr, cr, Path.Direction.CW)
                path.moveTo(l + w * 0.20f, bodyBot - 2f)
                path.lineTo(l + w * 0.14f, b)
                path.lineTo(l + w * 0.36f, bodyBot - 2f)
                path.close()
            }
            WrapInShapeType.CUSTOM_LAYER -> {
                when (targetLayer) {
                    is BezierLayer -> {
                        val nodes = targetLayer.nodes
                        if (nodes.size >= 3) {
                            path.moveTo(l + nodes[0].x * w, t + nodes[0].y * h)
                            for (i in 1 until nodes.size) {
                                val prev = nodes[i - 1]
                                val cur = nodes[i]
                                path.cubicTo(
                                    l + prev.c2x * w, t + prev.c2y * h,
                                    l + cur.c1x * w, t + cur.c1y * h,
                                    l + cur.x * w, t + cur.y * h
                                )
                            }
                            val last = nodes.last()
                            val first = nodes.first()
                            path.cubicTo(
                                l + last.c2x * w, t + last.c2y * h,
                                l + first.c1x * w, t + first.c1y * h,
                                l + first.x * w, t + first.y * h
                            )
                            path.close()
                        } else {
                            path.addRect(l, t, r, b, Path.Direction.CW)
                        }
                    }
                    is ShapeLayer -> {
                        val sub = when (targetLayer.shapeType) {
                            ShapeType.CIRCLE -> WrapInShapeType.CIRCLE
                            ShapeType.DIAMOND -> WrapInShapeType.DIAMOND
                            ShapeType.HEXAGON -> WrapInShapeType.HEXAGON
                            ShapeType.HEART -> WrapInShapeType.HEART
                            ShapeType.STAR, ShapeType.STAR_6 -> WrapInShapeType.STAR
                            else -> WrapInShapeType.ROUNDED_RECT
                        }
                        return buildWrapInPath(sub, null, boxW, boxH, padding)
                    }
                    else -> path.addOval(RectF(l, t, r, b), Path.Direction.CW)
                }
            }
        }
        return path
    }

    fun flattenPath(path: Path): FloatArray {
        return try {
            path.approximate(0.8f)
        } catch (_: Throwable) {
            floatArrayOf()
        }
    }

    fun scanlineIntervals(flatPts: FloatArray, yMid: Float): List<Pair<Float, Float>> {
        val count = flatPts.size / 3
        if (count < 3) return emptyList()
        val xs = ArrayList<Float>(8)
        for (i in 0 until count) {
            val j = (i + 1) % count
            val x1 = flatPts[i * 3 + 1]
            val y1 = flatPts[i * 3 + 2]
            val x2 = flatPts[j * 3 + 1]
            val y2 = flatPts[j * 3 + 2]
            if ((y1 <= yMid && y2 > yMid) || (y2 <= yMid && y1 > yMid)) {
                val t = (yMid - y1) / (y2 - y1)
                xs.add(x1 + t * (x2 - x1))
            }
        }
        if (xs.size < 2) return emptyList()
        xs.sort()
        val intervals = ArrayList<Pair<Float, Float>>(xs.size / 2)
        var k = 0
        while (k + 1 < xs.size) {
            val a = xs[k]
            val b = xs[k + 1]
            if (b - a > 12f) intervals.add(a to b)
            k += 2
        }
        return intervals
    }

    fun collectObstacles(
        textLayer: TextLayer,
        allLayers: List<CanvasLayer>,
        boxLeft: Float,
        contentTopY: Float,
        cornersProvider: (CanvasLayer) -> List<android.graphics.PointF>
    ): List<WrapObstacleBox> {
        if (textLayer.ignoreTextWrap) return emptyList()
        val out = ArrayList<WrapObstacleBox>()
        val rad = -Math.toRadians(textLayer.rotation.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val invSx = 1f / (textLayer.scaleX.takeIf { abs(it) > 0.01f } ?: 1f)
        val invSy = 1f / (textLayer.scaleY.takeIf { abs(it) > 0.01f } ?: 1f)
        val textIdx = allLayers.indexOfFirst { it.id == textLayer.id }

        for ((otherIdx, other) in allLayers.withIndex()) {
            if (other.id == textLayer.id || !other.isVisible) continue
            if (textLayer.wrapInEnabled && other.id == textLayer.wrapInTargetLayerId) continue

            val (wMode, wMargin, imgPath, shpType) = when (other) {
                is ImageLayer -> listOf(other.textWrapMode, other.textWrapMargin, other.imagePath, null)
                is ShapeLayer -> listOf(other.textWrapMode, other.textWrapMargin, null, other.shapeType)
                is VectorLayer -> listOf(other.textWrapMode, other.textWrapMargin, null, null)
                is BezierLayer -> listOf(other.textWrapMode, other.textWrapMargin, null, null)
                else -> continue
            }
            val rawMode = wMode as TextWrapMode
            if (rawMode == TextWrapMode.INSIDE) continue
            val defaultContourMode = if (textLayer.wrapOutContour == WrapOutContour.ALPHA) {
                TextWrapMode.OBJECT_SHAPE
            } else {
                TextWrapMode.BOUNDING_BOX
            }
            val mode = when {
                rawMode != TextWrapMode.NONE -> {
                    if (textLayer.wrapOutActive && textLayer.wrapOutContour == WrapOutContour.BOX) TextWrapMode.BOUNDING_BOX
                    else rawMode
                }
                textLayer.wrapOutActive -> defaultContourMode
                textLayer.textWrapMargin > 0.5f && textIdx >= 0 && otherIdx > textIdx -> defaultContourMode
                else -> continue
            }
            val extraTextMargin = if (textLayer.wrapOutActive && textLayer.textWrapMargin < 0.5f) 10f else textLayer.textWrapMargin
            val effM = if (rawMode != TextWrapMode.NONE) effectiveMargins(other) else floatArrayOf(0f, 0f, 0f, 0f)
            val mL = (effM[0] + extraTextMargin).coerceIn(-20f, 160f)
            val mR = (effM[1] + extraTextMargin).coerceIn(-20f, 160f)
            val mT = (effM[2] + extraTextMargin).coerceIn(-20f, 160f)
            val mB = (effM[3] + extraTextMargin).coerceIn(-20f, 160f)
            val margin = (mL + mR) * 0.5f
            val otherWrapTo = when (other) {
                is ImageLayer -> other.textWrapSide
                is ShapeLayer -> other.textWrapSide
                is VectorLayer -> other.textWrapSide
                is BezierLayer -> other.textWrapSide
                else -> WrapOutSide.BOTH
            }
            val otherEdgePts = when (other) {
                is ImageLayer -> other.textWrapEdgePoints
                is ShapeLayer -> other.textWrapEdgePoints
                is VectorLayer -> other.textWrapEdgePoints
                is BezierLayer -> other.textWrapEdgePoints
                else -> emptyList()
            }

            val worldCorners = cornersProvider(other)
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (pt in worldCorners) {
                val dx = pt.x - textLayer.x
                val dy = pt.y - textLayer.y
                val lx = (dx * cosA - dy * sinA) * invSx - boxLeft
                val ly = (dx * sinA + dy * cosA) * invSy - contentTopY
                if (lx < minX) minX = lx
                if (ly < minY) minY = ly
                if (lx > maxX) maxX = lx
                if (ly > maxY) maxY = ly
            }
            if (maxX > minX && maxY > minY) {
                val r = RectF(minX - mL, minY - mT, maxX + mR, maxY + mB)
                out.add(
                    WrapObstacleBox(
                        rect = r,
                        mode = mode,
                        margin = margin,
                        marginL = mL,
                        marginR = mR,
                        marginT = mT,
                        marginB = mB,
                        wrapTo = otherWrapTo,
                        edgePoints = otherEdgePts,
                        imagePath = imgPath as String?,
                        shapeType = shpType as ShapeType?,
                        bezierLayer = other as? BezierLayer,
                        vectorLayer = other as? VectorLayer
                    )
                )
            }
        }
        return out
    }

    fun computeObstacleBandX(obs: WrapObstacleBox, yTop: Float, yBot: Float): Pair<Float, Float>? {
        val r = obs.rect
        if (yBot <= r.top || yTop >= r.bottom) return null
        if (obs.mode == TextWrapMode.BOUNDING_BOX || obs.mode == TextWrapMode.JUMP_OBJECT) {
            return r.left to r.right
        }
        val midY = ((yTop + yBot) * 0.5f).coerceIn(r.top, r.bottom)
        val innerTop = r.top + obs.marginT
        val innerBot = r.bottom - obs.marginB
        val innerL = r.left + obs.marginL
        val innerR = r.right - obs.marginR
        val innerW = (innerR - innerL).coerceAtLeast(1f)
        val innerH = (innerBot - innerTop).coerceAtLeast(1f)
        val normY = ((midY - innerTop) / innerH).coerceIn(0f, 1f)

        if (obs.mode == TextWrapMode.EDGE) {
            val pts = if (obs.edgePoints.size >= 3) obs.edgePoints else defaultEdgePoints()
            val p = Path()
            p.moveTo(pts[0].x * innerW, pts[0].y * innerH)
            for (i in 1 until pts.size) {
                p.lineTo(pts[i].x * innerW, pts[i].y * innerH)
            }
            p.close()
            val ivs = scanlineIntervals(flattenPath(p), normY * innerH)
            if (ivs.isNotEmpty()) {
                val l = innerL + ivs.first().first - obs.marginL
                val ri = innerL + ivs.last().second + obs.marginR
                return if (ri > l + 2f) l to ri else null
            }
            return null
        }

        if (obs.shapeType == ShapeType.CIRCLE) {
            val dy = (normY - 0.5f) * 2f
            val half = sqrt((1f - dy * dy).coerceAtLeast(0f)) * (innerW * 0.5f)
            val cx = (innerL + innerR) * 0.5f
            val l = cx - half - obs.marginL
            val ri = cx + half + obs.marginR
            return if (ri > l + 2f) l to ri else null
        }
        if (obs.shapeType == ShapeType.DIAMOND) {
            val half = (1f - abs(normY - 0.5f) * 2f).coerceAtLeast(0f) * (innerW * 0.5f)
            val cx = (innerL + innerR) * 0.5f
            val l = cx - half - obs.marginL
            val ri = cx + half + obs.marginR
            return if (ri > l + 2f) l to ri else null
        }
        if (obs.shapeType == ShapeType.TRIANGLE) {
            val half = normY.coerceIn(0.02f, 1f) * (innerW * 0.5f)
            val cx = (innerL + innerR) * 0.5f
            val l = cx - half - obs.marginL
            val ri = cx + half + obs.marginR
            return if (ri > l + 2f) l to ri else null
        }
        obs.shapeType?.let { st ->
            if (st != ShapeType.RECTANGLE) {
                val shapePath = CanvasRenderer.buildShapePath(st, 0f, 0f, innerW, innerH, minOf(innerW, innerH) * 0.12f, minOf(innerW, innerH) * 0.12f)
                val ivs = scanlineIntervals(flattenPath(shapePath), normY * innerH)
                if (ivs.isNotEmpty()) {
                    val l = innerL + ivs.first().first - obs.marginL
                    val ri = innerL + ivs.last().second + obs.marginR
                    return if (ri > l + 2f) l to ri else null
                }
                return null
            }
        }
        obs.bezierLayer?.let { bl ->
            if (bl.nodes.size >= 3) {
                val p = buildWrapInPath(WrapInShapeType.CUSTOM_LAYER, bl, innerW, innerH, 0f)
                val ivs = scanlineIntervals(flattenPath(p), normY * innerH)
                if (ivs.isNotEmpty()) {
                    val l = innerL + ivs.first().first - obs.marginL
                    val ri = innerL + ivs.last().second + obs.marginR
                    return if (ri > l + 2f) l to ri else null
                }
                return null
            }
        }
        obs.vectorLayer?.let { vl ->
            val p = Path()
            val sx = innerW / vl.sourceWidth.coerceAtLeast(1f)
            val sy = innerH / vl.sourceHeight.coerceAtLeast(1f)
            val m = Matrix().apply { setScale(sx, sy) }
            for (vp in vl.paths) {
                runCatching {
                    val sub = PathParser.createPathFromPathData(vp.svgPathData)
                    sub.transform(m)
                    p.addPath(sub)
                }
            }
            if (!p.isEmpty) {
                val ivs = scanlineIntervals(flattenPath(p), normY * innerH)
                if (ivs.isNotEmpty()) {
                    val l = innerL + ivs.first().first - obs.marginL
                    val ri = innerL + ivs.last().second + obs.marginR
                    return if (ri > l + 2f) l to ri else null
                }
                return null
            }
        }
        if (!obs.imagePath.isNullOrBlank()) {
            // Zero drag-frame pixel scans: use precomputed 128px alpha contour cached on Dispatchers.Default
            val contour = getOrRequestTightAlphaContour(obs.imagePath)
            if (contour != null) {
                val maxIdx = (contour.first.size - 1).coerceAtLeast(0)
                val normTop = ((yTop - innerTop) / innerH).coerceIn(0f, 1f)
                val normBot = ((yBot - innerTop) / innerH).coerceIn(0f, 1f)
                val r0 = (normTop * maxIdx).toInt().coerceIn(0, maxIdx)
                val r1 = (normBot * maxIdx).toInt().coerceIn(r0, maxIdx)
                val isNegative = obs.marginL < 0f || obs.marginR < 0f
                var bestL = Float.POSITIVE_INFINITY
                var bestR = Float.NEGATIVE_INFINITY
                if (isNegative) {
                    val rowIdx = (normY * maxIdx).roundToInt().coerceIn(0, maxIdx)
                    val lf = contour.first[rowIdx]
                    val rf = contour.second[rowIdx]
                    if (rf >= lf && lf >= 0f) {
                        bestL = lf
                        bestR = rf
                    }
                } else {
                    for (ri in r0..r1) {
                        val lf = contour.first[ri]
                        val rf = contour.second[ri]
                        if (rf >= lf && lf >= 0f) {
                            if (lf < bestL) bestL = lf
                            if (rf > bestR) bestR = rf
                        }
                    }
                }
                if (bestR >= bestL && bestL.isFinite()) {
                    val l = innerL + bestL * innerW - obs.marginL
                    val ri = innerL + bestR * innerW + obs.marginR
                    return if (ri > l + 2f) l to ri else null
                }
                return null
            }
        }
        return r.left to r.right
    }

    private data class FlowLineRecord(
        val offset: Int,
        val drawEnd: Int,
        val x: Float,
        val y: Float,
        val spanW: Int,
        val useJustify: Boolean,
        val isParaEnd: Boolean
    )

    private data class CachedMagazineFlow(
        val result: MagazineFlowResult,
        val lines: List<FlowLineRecord>,
        val maxColBottom: Float,
        val cols: Int,
        val colW: Float,
        val gap: Float
    )

    private val magazineFlowCache = LruCache<String, CachedMagazineFlow>(48)

    fun clearFlowCache() {
        magazineFlowCache.evictAll()
    }

    private fun buildFlowCacheKey(
        layer: TextLayer,
        spannable: SpannableString,
        availW: Float,
        effectiveBoxH: Float,
        lineHeight: Float,
        effLeading: Float,
        layoutAlign: Layout.Alignment,
        obstacles: List<WrapObstacleBox>,
        targetWrapInLayer: CanvasLayer?,
        startOffset: Int
    ): String {
        var obsHash = 17
        for (o in obstacles) {
            obsHash = obsHash * 31 + o.rect.left.roundToInt()
            obsHash = obsHash * 31 + o.rect.top.roundToInt()
            obsHash = obsHash * 31 + o.rect.right.roundToInt()
            obsHash = obsHash * 31 + o.rect.bottom.roundToInt()
            obsHash = obsHash * 31 + o.mode.ordinal
            obsHash = obsHash * 31 + o.wrapTo.ordinal
            obsHash = obsHash * 31 + o.edgePoints.hashCode()
        }
        val wrapTargetHash = when (targetWrapInLayer) {
            is BezierLayer -> targetWrapInLayer.nodes.hashCode()
            is ShapeLayer -> targetWrapInLayer.shapeType.ordinal
            else -> 0
        }
        return "${spannable.toString().hashCode()}|${spannable.length}|${layer.fontKey}|${layer.fontSize}|${layer.isBold}|${layer.isItalic}|${layer.fontWeight}|" +
            "${availW.roundToInt()}|${effectiveBoxH.roundToInt()}|${lineHeight.roundToInt()}|$effLeading|${layoutAlign.ordinal}|" +
            "${layer.columnCount}|${layer.columnGap}|${layer.balanceColumns}|${layer.wrapInEnabled}|${layer.wrapInShape.ordinal}|${layer.wrapInPadding}|" +
            "${layer.wrapOutSide.ordinal}|${layer.indentFirstLine}|${layer.hangingIndent}|${layer.letterSpacing}|" +
            "${layer.fontSpans.hashCode()}|$obsHash|$wrapTargetHash|$startOffset"
    }

    private fun snapLineEndWordAndGraphemeSafe(
        str: String,
        charIter: BreakIterator,
        wordIter: BreakIterator,
        offset: Int,
        rawEnd: Int,
        nlPos: Int
    ): Int {
        if (rawEnd >= nlPos) return nlPos
        if (rawEnd <= offset) return (offset + 1).coerceAtMost(nlPos)
        var end = rawEnd
        // Ensure rawEnd never splits inside a Malayalam conjunct/vowel cluster or emoji
        if (!charIter.isBoundary(end)) {
            val prevChar = charIter.preceding(end)
            end = if (prevChar > offset) prevChar else charIter.following(offset).coerceAtMost(nlPos)
        }
        // Snap back to a clean word boundary if we ended mid-word
        if (end < nlPos && !Character.isWhitespace(str[end]) && !Character.isWhitespace(str[end - 1])) {
            val wb = wordIter.preceding(end)
            if (wb > offset) {
                end = wb
            }
        }
        return end.coerceIn(offset + 1, nlPos)
    }

    fun flowMagazineText(
        canvas: Canvas?,
        layer: TextLayer,
        spannable: SpannableString,
        fillPaint: TextPaint,
        strokePaint: TextPaint?,
        availW: Float,
        boxH: Float,
        lineHeight: Float,
        effLeading: Float,
        layoutAlign: Layout.Alignment,
        dirHeuristic: TextDirectionHeuristic,
        obstacles: List<WrapObstacleBox>,
        targetWrapInLayer: CanvasLayer?,
        dryRun: Boolean = false,
        startOffset: Int = 0
    ): MagazineFlowResult {
        val cols = layer.columnCount.coerceIn(1, 20)
        val gap = layer.columnGap.coerceIn(4f, 80f)
        val colW = ((availW - (cols - 1) * gap) / cols).coerceAtLeast(24f)
        val hasExplicitHeight = layer.areaHeight > 0f || layer.wrapInEnabled || !layer.flowGroupId.isNullOrBlank()
        val effectiveBoxH = if (layer.areaHeight > 0f) {
            layer.areaHeight.coerceAtLeast(lineHeight)
        } else {
            boxH.coerceAtLeast(lineHeight)
        }

        val wrapInPath = if (layer.wrapInEnabled) {
            buildWrapInPath(layer.wrapInShape, targetWrapInLayer, availW, effectiveBoxH, layer.wrapInPadding)
        } else null

        if (!dryRun && canvas != null && wrapInPath != null && layer.wrapInShowBorder) {
            val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = layer.wrapInBorderWidth.coerceIn(0.5f, 20f)
                color = layer.wrapInBorderColor
            }
            canvas.drawPath(wrapInPath, bp)
        }

        val cacheKey = buildFlowCacheKey(
            layer, spannable, availW, effectiveBoxH, lineHeight, effLeading, layoutAlign, obstacles, targetWrapInLayer, startOffset
        )
        val cached = magazineFlowCache.get(cacheKey)
        if (cached != null) {
            if (!dryRun && canvas != null) {
                if (cached.cols > 1 && layer.columnDivider) {
                    val divP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0x66FFFFFF
                        strokeWidth = 1.4f
                    }
                    for (cIdx in 0 until cached.cols - 1) {
                        val dx = cIdx * (cached.colW + cached.gap) + cached.colW + cached.gap * 0.5f
                        canvas.drawLine(dx, 0f, dx, cached.maxColBottom, divP)
                    }
                }
                for (rec in cached.lines) {
                    val drawLayoutBuilder = { p: TextPaint ->
                        StaticLayout.Builder.obtain(spannable, rec.offset, rec.drawEnd, p, rec.spanW)
                            .setAlignment(layoutAlign)
                            .setLineSpacing(0f, effLeading)
                            .setTextDirection(dirHeuristic)
                            .setIncludePad(false)
                            .apply {
                                if (rec.useJustify && !rec.isParaEnd) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                        setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
                                    } else {
                                        @Suppress("WrongConstant")
                                        setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                                    }
                                }
                            }
                            .build()
                    }
                    canvas.save()
                    canvas.translate(rec.x, rec.y)
                    strokePaint?.let { sp -> drawLayoutBuilder(sp).draw(canvas) }
                    drawLayoutBuilder(fillPaint).draw(canvas)
                    canvas.restore()
                }
            }
            if (!dryRun && layer.flowGroupId.isNullOrBlank()) {
                val realFixedOverflow = hasExplicitHeight && cached.result.overflows
                updateOverflowFlag(layer.id, realFixedOverflow)
            }
            return cached.result
        }

        val wrapInFlat = wrapInPath?.let { flattenPath(it) }

        // Balance columns when enabled & multi-column
        val maxColBottom = if (cols > 1 && layer.balanceColumns && !dryRun) {
            var lo = lineHeight
            var hi = effectiveBoxH.coerceAtLeast(lineHeight * 2f)
            var best = hi
            repeat(7) {
                val mid = (lo + hi) * 0.5f
                val test = runColumnPass(
                    canvas = null,
                    layer = layer,
                    spannable = spannable,
                    fillPaint = fillPaint,
                    strokePaint = strokePaint,
                    availW = availW,
                    colW = colW,
                    cols = cols,
                    gap = gap,
                    maxColHeight = mid,
                    stopAtMaxColHeight = true,
                    lineHeight = lineHeight,
                    effLeading = effLeading,
                    layoutAlign = layoutAlign,
                    dirHeuristic = dirHeuristic,
                    obstacles = obstacles,
                    wrapInFlat = wrapInFlat,
                    startOffset = startOffset
                )
                if (!test.overflows) {
                    best = mid
                    hi = mid
                } else {
                    lo = mid
                }
            }
            best
        } else if (cols > 1 && !hasExplicitHeight) {
            // Natural multi-column distribution when no fixed areaHeight was dragged yet
            var lo = lineHeight
            var hi = maxOf(effectiveBoxH * 1.4f, lineHeight * 2f)
            repeat(7) {
                val mid = (lo + hi) * 0.5f
                val test = runColumnPass(
                    canvas = null,
                    layer = layer,
                    spannable = spannable,
                    fillPaint = fillPaint,
                    strokePaint = strokePaint,
                    availW = availW,
                    colW = colW,
                    cols = cols,
                    gap = gap,
                    maxColHeight = mid,
                    stopAtMaxColHeight = true,
                    lineHeight = lineHeight,
                    effLeading = effLeading,
                    layoutAlign = layoutAlign,
                    dirHeuristic = dirHeuristic,
                    obstacles = obstacles,
                    wrapInFlat = wrapInFlat,
                    startOffset = startOffset
                )
                if (!test.overflows) hi = mid else lo = mid
            }
            hi
        } else {
            effectiveBoxH
        }

        if (!dryRun && canvas != null && cols > 1 && layer.columnDivider) {
            val divP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x66FFFFFF
                strokeWidth = 1.4f
            }
            for (cIdx in 0 until cols - 1) {
                val dx = cIdx * (colW + gap) + colW + gap * 0.5f
                canvas.drawLine(dx, 0f, dx, maxColBottom, divP)
            }
        }

        val recordedLines = ArrayList<FlowLineRecord>(32)
        val res = runColumnPass(
            canvas = if (dryRun) null else canvas,
            layer = layer,
            spannable = spannable,
            fillPaint = fillPaint,
            strokePaint = strokePaint,
            availW = availW,
            colW = colW,
            cols = cols,
            gap = gap,
            maxColHeight = maxColBottom,
            stopAtMaxColHeight = hasExplicitHeight || dryRun,
            lineHeight = lineHeight,
            effLeading = effLeading,
            layoutAlign = layoutAlign,
            dirHeuristic = dirHeuristic,
            obstacles = obstacles,
            wrapInFlat = wrapInFlat,
            startOffset = startOffset,
            recordedLinesOut = recordedLines
        )
        if (!dryRun || !hasExplicitHeight) {
            magazineFlowCache.put(cacheKey, CachedMagazineFlow(res, recordedLines, maxColBottom, cols, colW, gap))
        }
        if (!dryRun && layer.flowGroupId.isNullOrBlank()) {
            val realFixedOverflow = hasExplicitHeight && res.overflows
            updateOverflowFlag(layer.id, realFixedOverflow)
        }
        return res
    }

    private fun runColumnPass(
        canvas: Canvas?,
        layer: TextLayer,
        spannable: SpannableString,
        fillPaint: TextPaint,
        strokePaint: TextPaint?,
        availW: Float,
        colW: Float,
        cols: Int,
        gap: Float,
        maxColHeight: Float,
        stopAtMaxColHeight: Boolean,
        lineHeight: Float,
        effLeading: Float,
        layoutAlign: Layout.Alignment,
        dirHeuristic: TextDirectionHeuristic,
        obstacles: List<WrapObstacleBox>,
        wrapInFlat: FloatArray?,
        startOffset: Int = 0,
        recordedLinesOut: MutableList<FlowLineRecord>? = null
    ): MagazineFlowResult {
        val totalLen = spannable.length
        if (startOffset >= totalLen || totalLen == 0) {
            return MagazineFlowResult(false, lineHeight, totalLen)
        }
        val rawStr = spannable.toString()
        val mlLoc = Locale("ml", "IN")
        val charIter = BreakIterator.getCharacterInstance(mlLoc).apply { setText(rawStr) }
        val wordIter = BreakIterator.getWordInstance(mlLoc).apply { setText(rawStr) }

        var offset = startOffset.coerceIn(0, totalLen)
        var maxUsedY = 0f
        var lineInPara = 0
        val minWrappableSpan = maxOf(fillPaint.textSize * 2.1f, 40f)
        val useJustify = layer.alignment == TextAlignMode.JUSTIFY ||
            layer.alignment == TextAlignMode.JUSTIFY_CENTER ||
            layer.alignment == TextAlignMode.JUSTIFY_RIGHT ||
            layer.alignment == TextAlignMode.JUSTIFY_ALL

        colLoop@ for (colIdx in 0 until cols) {
            if (offset >= totalLen) break
            val colLeft = colIdx * (colW + gap)
            val colRight = (colLeft + colW).coerceAtMost(availW)
            var cursorY = 0f
            var safety = 0

            while (offset < totalLen && safety < 2500) {
                safety++
                if (spannable[offset] == CHAR_BOX_BREAK) {
                    offset++
                    break@colLoop
                }
                if (spannable[offset] == CHAR_COLUMN_BREAK) {
                    offset++
                    lineInPara = 0
                    break
                }
                val isLastCol = colIdx == cols - 1
                if ((stopAtMaxColHeight || !isLastCol) && cursorY + lineHeight * 0.85f > maxColHeight) {
                    break
                }

                // Skip empty newline
                if (spannable[offset] == '\n') {
                    offset++
                    cursorY += lineHeight
                    lineInPara = 0
                    continue
                }

                val lineTop = cursorY
                val lineBot = cursorY + lineHeight

                // Handle JUMP_OBJECT
                var jumped = false
                for (obs in obstacles) {
                    if (obs.mode == TextWrapMode.JUMP_OBJECT &&
                        obs.rect.right > colLeft && obs.rect.left < colRight &&
                        lineBot > obs.rect.top && lineTop < obs.rect.bottom
                    ) {
                        cursorY = obs.rect.bottom + 2f
                        jumped = true
                        break
                    }
                }
                if (jumped) continue

                val indent = if (lineInPara == 0) layer.indentFirstLine.coerceAtLeast(0f) else layer.hangingIndent.coerceAtLeast(0f)
                var spans = if (wrapInFlat != null) {
                    val midY = (lineTop + lineBot) * 0.5f
                    val inIvs = scanlineIntervals(wrapInFlat, midY)
                    inIvs.mapNotNull { (a, b) ->
                        val cl = maxOf(a, colLeft + indent)
                        val cr = minOf(b, colRight)
                        if (cr - cl >= minOf(minWrappableSpan, colRight - colLeft)) cl to cr else null
                    }
                } else {
                    val cl = colLeft + indent
                    if (colRight - cl >= minOf(minWrappableSpan, colW)) listOf(cl to colRight) else emptyList()
                }

                // Subtract Wrap Out obstacles (respecting Both Sides vs Largest vs Left/Right)
                for (obs in obstacles) {
                    if (obs.mode == TextWrapMode.JUMP_OBJECT) continue
                    val band = computeObstacleBandX(obs, lineTop, lineBot) ?: continue
                    val effSide = if (obs.wrapTo != WrapOutSide.BOTH) obs.wrapTo else layer.wrapOutSide
                    val adjBand = when (effSide) {
                        WrapOutSide.LEFT -> if (band.first < colRight && band.second > colLeft) band.first to colRight else continue
                        WrapOutSide.RIGHT -> if (band.first < colRight && band.second > colLeft) colLeft to band.second else continue
                        WrapOutSide.BOTH, WrapOutSide.LARGEST -> band
                    }
                    val nextSpans = ArrayList<Pair<Float, Float>>()
                    for ((a, b) in spans) {
                        if (adjBand.second <= a || adjBand.first >= b) {
                            nextSpans.add(a to b)
                        } else {
                            val leftSeg = if (adjBand.first - a >= minOf(minWrappableSpan, colW * 0.65f)) a to adjBand.first else null
                            val rightSeg = if (b - adjBand.second >= minOf(minWrappableSpan, colW * 0.65f)) adjBand.second to b else null
                            if (effSide == WrapOutSide.LARGEST) {
                                val pick = when {
                                    leftSeg != null && rightSeg != null ->
                                        if ((leftSeg.second - leftSeg.first) >= (rightSeg.second - rightSeg.first)) leftSeg else rightSeg
                                    leftSeg != null -> leftSeg
                                    else -> rightSeg
                                }
                                if (pick != null) nextSpans.add(pick)
                            } else {
                                if (leftSeg != null) nextSpans.add(leftSeg)
                                if (rightSeg != null) nextSpans.add(rightSeg)
                            }
                        }
                    }
                    spans = nextSpans
                }

                if (spans.isEmpty()) {
                    cursorY += lineHeight
                    continue
                }

                var drewOnRow = false
                for ((sL, sR) in spans) {
                    while (offset < totalLen && spannable[offset] == ' ') offset++
                    if (offset >= totalLen || spannable[offset] == '\n') break
                    if (spannable[offset] == CHAR_COLUMN_BREAK || spannable[offset] == CHAR_BOX_BREAK) break
                    val spanW = (sR - sL).roundToInt().coerceAtLeast(18)

                    // Find next hard newline or break char within remaining text
                    var nlPos = offset
                    while (nlPos < totalLen && spannable[nlPos] != '\n' &&
                        spannable[nlPos] != CHAR_COLUMN_BREAK && spannable[nlPos] != CHAR_BOX_BREAK
                    ) {
                        nlPos++
                    }
                    if (nlPos <= offset) break

                    val probeLayout = StaticLayout.Builder.obtain(spannable, offset, nlPos, fillPaint, spanW)
                        .setAlignment(layoutAlign)
                        .setLineSpacing(0f, effLeading)
                        .setTextDirection(dirHeuristic)
                        .setIncludePad(false)
                        .setMaxLines(1)
                        .build()

                    if (probeLayout.lineCount <= 0) break
                    val rawEnd = probeLayout.getLineEnd(0).coerceIn(offset + 1, nlPos)
                    val lineEnd = snapLineEndWordAndGraphemeSafe(rawStr, charIter, wordIter, offset, rawEnd, nlPos)
                    val isParaEnd = lineEnd >= nlPos
                    var drawEnd = lineEnd
                    while (drawEnd > offset && spannable[drawEnd - 1] == ' ') drawEnd--
                    if (drawEnd <= offset) drawEnd = lineEnd

                    recordedLinesOut?.add(
                        FlowLineRecord(
                            offset = offset,
                            drawEnd = drawEnd,
                            x = sL,
                            y = cursorY,
                            spanW = spanW,
                            useJustify = useJustify,
                            isParaEnd = isParaEnd
                        )
                    )

                    if (canvas != null) {
                        val drawLayoutBuilder = { p: TextPaint ->
                            StaticLayout.Builder.obtain(spannable, offset, drawEnd, p, spanW)
                                .setAlignment(layoutAlign)
                                .setLineSpacing(0f, effLeading)
                                .setTextDirection(dirHeuristic)
                                .setIncludePad(false)
                                .apply {
                                    if (useJustify && !isParaEnd) {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                            setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
                                        } else {
                                            @Suppress("WrongConstant")
                                            setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                                        }
                                    }
                                }
                                .build()
                        }
                        canvas.save()
                        canvas.translate(sL, cursorY)
                        strokePaint?.let { sp -> drawLayoutBuilder(sp).draw(canvas) }
                        drawLayoutBuilder(fillPaint).draw(canvas)
                        canvas.restore()
                    }

                    offset = lineEnd
                    drewOnRow = true
                    if (offset < totalLen && spannable[offset] == '\n') {
                        offset++
                        lineInPara = 0
                        break
                    } else if (offset < totalLen && (spannable[offset] == CHAR_COLUMN_BREAK || spannable[offset] == CHAR_BOX_BREAK)) {
                        break
                    } else {
                        lineInPara++
                    }
                }

                cursorY += lineHeight
                if (drewOnRow && cursorY > maxUsedY) maxUsedY = cursorY
            }
        }

        while (offset < totalLen && (spannable[offset] == ' ' || spannable[offset] == '\n')) offset++
        return MagazineFlowResult(
            overflows = offset < totalLen,
            contentHeightUsed = maxUsedY.coerceAtLeast(lineHeight),
            consumedEndOffset = offset
        )
    }

    fun resolveLinkedTextChain(allLayers: List<CanvasLayer>, flowGroupId: String): List<TextLayer> {
        return allLayers
            .filterIsInstance<TextLayer>()
            .filter { it.flowGroupId == flowGroupId && it.isVisible }
            .sortedWith(compareBy<TextLayer> { it.flowOrder }.thenBy { allLayers.indexOf(it) })
    }

    fun computeStartOffsetForLinkedTextLayer(
        target: TextLayer,
        allLayers: List<CanvasLayer>,
        spannable: SpannableString,
        fillPaint: TextPaint,
        lineHeight: Float,
        effLeading: Float,
        layoutAlign: Layout.Alignment,
        dirHeuristic: TextDirectionHeuristic,
        obstaclesForBox: (TextLayer, Float, Float) -> List<WrapObstacleBox>
    ): Pair<Int, Boolean> {
        val fgid = target.flowGroupId ?: return 0 to false
        val chain = resolveLinkedTextChain(allLayers, fgid)
        if (chain.size <= 1) return 0 to false
        var offset = 0
        var targetStart = 0
        for ((idx, box) in chain.withIndex()) {
            val padH = box.paddingH
            val padV = box.paddingV
            val indL = box.indentLeft
            val indR = box.indentRight
            val availW = (box.width - padH * 2f - indL - indR).coerceAtLeast(32f)
            val boxLeft = -box.width / 2f + padH + indL
            val boxH = (if (box.areaHeight > 0f) box.areaHeight else box.height).coerceAtLeast(lineHeight)
            val contentH = (boxH - padV * 2f - box.spaceBefore - box.spaceAfter).coerceAtLeast(lineHeight)
            val contentTopY = -boxH / 2f + padV + box.spaceBefore
            if (box.id == target.id) {
                targetStart = offset
            }
            val obs = obstaclesForBox(box, boxLeft, contentTopY)
            val dry = flowMagazineText(
                canvas = null,
                layer = box,
                spannable = spannable,
                fillPaint = fillPaint,
                strokePaint = null,
                availW = availW,
                boxH = contentH,
                lineHeight = lineHeight,
                effLeading = effLeading,
                layoutAlign = layoutAlign,
                dirHeuristic = dirHeuristic,
                obstacles = obs,
                targetWrapInLayer = null,
                dryRun = true,
                startOffset = offset
            )
            offset = dry.consumedEndOffset
            if (idx < chain.lastIndex) {
                updateOverflowFlag(box.id, false)
            } else {
                updateOverflowFlag(box.id, dry.overflows)
            }
        }
        return targetStart to (target.id == chain.last().id && isLayerOverflowing(chain.last().id))
    }

    // -------------------------------------------------------------------------
    // IN-SHAPE TEXT CONTAINERS & LINKED MULTI-SHAPE MAGAZINE FLOW (1 -> 2 -> 3)
    // -------------------------------------------------------------------------

    fun inShapeTextOf(layer: CanvasLayer?): ShapeInTextConfig? = when (layer) {
        is ShapeLayer -> layer.inShapeText
        is BezierLayer -> layer.inShapeText
        is ImageLayer -> layer.inShapeText
        else -> null
    }

    fun flowGroupIdOf(layer: CanvasLayer?): String? = when (layer) {
        is ShapeLayer -> layer.flowGroupId
        is BezierLayer -> layer.flowGroupId
        is ImageLayer -> layer.flowGroupId
        else -> null
    }

    fun flowOrderOf(layer: CanvasLayer?): Int = when (layer) {
        is ShapeLayer -> layer.flowOrder
        is BezierLayer -> layer.flowOrder
        is ImageLayer -> layer.flowOrder
        else -> 0
    }

    fun withInShapeAndFlow(
        layer: CanvasLayer,
        inShapeText: ShapeInTextConfig = inShapeTextOf(layer) ?: ShapeInTextConfig(),
        flowGroupId: String? = flowGroupIdOf(layer),
        flowOrder: Int = flowOrderOf(layer)
    ): CanvasLayer = when (layer) {
        is ShapeLayer -> layer.copy(inShapeText = inShapeText, flowGroupId = flowGroupId, flowOrder = flowOrder)
        is BezierLayer -> layer.copy(inShapeText = inShapeText, flowGroupId = flowGroupId, flowOrder = flowOrder)
        is ImageLayer -> layer.copy(inShapeText = inShapeText, flowGroupId = flowGroupId, flowOrder = flowOrder)
        else -> layer
    }

    fun resolveLinkedChain(allLayers: List<CanvasLayer>, flowGroupId: String): List<CanvasLayer> {
        return allLayers
            .filter { flowGroupIdOf(it) == flowGroupId && it.isVisible }
            .sortedWith(compareBy<CanvasLayer> { flowOrderOf(it) }.thenBy { allLayers.indexOf(it) })
    }

    fun resolveChainMasterConfig(chain: List<CanvasLayer>, fallbackLayer: CanvasLayer): ShapeInTextConfig {
        val master = chain.firstOrNull { (inShapeTextOf(it)?.enabled == true) } ?: chain.firstOrNull() ?: fallbackLayer
        return inShapeTextOf(master) ?: ShapeInTextConfig()
    }

    fun buildLayerInteriorPath(layer: CanvasLayer, padding: Float): Path {
        val w = layer.width.coerceAtLeast(24f)
        val h = layer.height.coerceAtLeast(24f)
        val pad = padding.coerceIn(0f, minOf(w, h) * 0.40f)
        val l = -w * 0.5f + pad
        val t = -h * 0.5f + pad
        val r = (w * 0.5f - pad).coerceAtLeast(l + 12f)
        val b = (h * 0.5f - pad).coerceAtLeast(t + 12f)
        val iw = r - l
        val ih = b - t
        return when (layer) {
            is ShapeLayer -> {
                val rawRad = layer.effectiveCornerRadiusPx()
                val scaleR = minOf(iw / w, ih / h).coerceIn(0.2f, 1f)
                val adjRad = (rawRad * scaleR - pad * 0.35f).coerceAtLeast(0f)
                CanvasRenderer.buildShapePath(layer.shapeType, l, t, r, b, adjRad, adjRad)
            }
            is BezierLayer -> {
                val p = Path()
                val nodes = layer.nodes
                if (nodes.size >= 3) {
                    p.moveTo(l + nodes[0].x * iw, t + nodes[0].y * ih)
                    for (i in 1 until nodes.size) {
                        val prev = nodes[i - 1]
                        val cur = nodes[i]
                        p.cubicTo(
                            l + prev.c2x * iw, t + prev.c2y * ih,
                            l + cur.c1x * iw, t + cur.c1y * ih,
                            l + cur.x * iw, t + cur.y * ih
                        )
                    }
                    val last = nodes.last()
                    val first = nodes.first()
                    p.cubicTo(
                        l + last.c2x * iw, t + last.c2y * ih,
                        l + first.c1x * iw, t + first.c1y * ih,
                        l + first.x * iw, t + first.y * ih
                    )
                    p.close()
                } else {
                    p.addRect(l, t, r, b, Path.Direction.CW)
                }
                p
            }
            is ImageLayer -> {
                val p = Path()
                val cr = (layer.cornerRadius - pad * 0.35f).coerceIn(0f, minOf(iw, ih) * 0.5f)
                if (cr > 0.5f) p.addRoundRect(RectF(l, t, r, b), cr, cr, Path.Direction.CW)
                else p.addRect(l, t, r, b, Path.Direction.CW)
                p
            }
            else -> Path().apply { addRect(l, t, r, b, Path.Direction.CW) }
        }
    }

    private fun collectLocalObstaclesForContainer(
        container: CanvasLayer,
        allLayers: List<CanvasLayer>,
        excludeFlowGroupId: String?
    ): List<WrapObstacleBox> {
        val out = ArrayList<WrapObstacleBox>()
        val rad = -Math.toRadians(container.rotation.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val invSx = 1f / (container.scaleX.takeIf { abs(it) > 0.01f } ?: 1f)
        val invSy = 1f / (container.scaleY.takeIf { abs(it) > 0.01f } ?: 1f)

        for (other in allLayers) {
            if (other.id == container.id || !other.isVisible) continue
            if (excludeFlowGroupId != null && flowGroupIdOf(other) == excludeFlowGroupId) continue
            val (wMode, wMargin, imgPath, shpType) = when (other) {
                is ImageLayer -> listOf(other.textWrapMode, other.textWrapMargin, other.imagePath, null)
                is ShapeLayer -> listOf(other.textWrapMode, other.textWrapMargin, null, other.shapeType)
                is VectorLayer -> listOf(other.textWrapMode, other.textWrapMargin, null, null)
                is BezierLayer -> listOf(other.textWrapMode, other.textWrapMargin, null, null)
                else -> continue
            }
            val mode = wMode as TextWrapMode
            if (mode == TextWrapMode.NONE) continue
            val margin = (wMargin as Float).coerceIn(0f, 160f)

            val worldCorners = CanvasRenderer.computeWorldTightCorners(other)
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (pt in worldCorners) {
                val dx = pt.x - container.x
                val dy = pt.y - container.y
                val lx = (dx * cosA - dy * sinA) * invSx
                val ly = (dx * sinA + dy * cosA) * invSy
                if (lx < minX) minX = lx
                if (ly < minY) minY = ly
                if (lx > maxX) maxX = lx
                if (ly > maxY) maxY = ly
            }
            if (maxX > minX && maxY > minY) {
                out.add(
                    WrapObstacleBox(
                        rect = RectF(minX - margin, minY - margin, maxX + margin, maxY + margin),
                        mode = mode,
                        margin = margin,
                        imagePath = imgPath as String?,
                        shapeType = shpType as ShapeType?,
                        bezierLayer = other as? BezierLayer,
                        vectorLayer = other as? VectorLayer
                    )
                )
            }
        }
        return out
    }

    private fun buildSpannableForInShape(cfg: ShapeInTextConfig, basePaint: TextPaint): Pair<SpannableString, TextDirectionHeuristic> {
        val raw = cfg.text
        val sp = SpannableString(raw)
        val len = sp.length
        val proxyTextLayer = TextLayer(
            text = raw,
            fontKey = cfg.fontKey,
            fontSize = cfg.fontSize,
            color = cfg.color,
            isBold = cfg.isBold,
            isItalic = cfg.isItalic,
            alignment = cfg.alignment,
            textDirection = cfg.textDirection,
            lineSpacing = cfg.lineSpacing,
            letterSpacing = cfg.letterSpacing,
            fontSpans = cfg.fontSpans,
            colorSpans = cfg.colorSpans
        )
        CanvasRenderer.applyTextFontSpansPublic(sp, proxyTextLayer)
        CanvasRenderer.applyPhysicalParagraphAlignSpans(sp, cfg.alignment, cfg.textDirection)
        for (csp in cfg.colorSpans) {
            val s = csp.start.coerceIn(0, len)
            val e = csp.end.coerceIn(0, len)
            if (s < e && csp.color != null) {
                sp.setSpan(android.text.style.ForegroundColorSpan(csp.color), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        val dirH = when (cfg.textDirection) {
            TextDirectionMode.LTR -> TextDirectionHeuristics.LTR
            TextDirectionMode.RTL -> TextDirectionHeuristics.RTL
            TextDirectionMode.AUTO -> TextDirectionHeuristics.FIRSTSTRONG_LTR
        }
        return sp to dirH
    }

    private data class InShapeLineSpan(
        val start: Int,
        val end: Int,
        val x: Float,
        val y: Float,
        val width: Int,
        val isParaEnd: Boolean
    )

    fun drawInShapeText(
        canvas: Canvas,
        layer: CanvasLayer,
        allLayers: List<CanvasLayer>
    ) {
        val selfCfg = inShapeTextOf(layer) ?: return
        if (!selfCfg.enabled) return

        val fgid = flowGroupIdOf(layer)
        val chain = if (!fgid.isNullOrBlank() && allLayers.isNotEmpty()) {
            resolveLinkedChain(allLayers, fgid).ifEmpty { listOf(layer) }
        } else {
            listOf(layer)
        }
        val masterCfg = resolveChainMasterConfig(chain, layer)
        if (masterCfg.text.isEmpty()) {
            updateOverflowFlag(layer.id, false)
            return
        }

        val sw = scratchWrap.get() ?: ScratchWrapPaints()
        val typeface = FontManager.resolveTypeface(masterCfg.fontKey, masterCfg.isBold, masterCfg.isItalic, 400)
        val fillPaint = sw.fillPaint.apply {
            reset()
            flags = Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG
            this.typeface = typeface
            textSize = masterCfg.fontSize.coerceIn(6f, 360f)
            color = masterCfg.color
            isFakeBoldText = masterCfg.isBold && !typeface.isBold
            textSkewX = if (masterCfg.isItalic && !typeface.isItalic) -0.25f else 0f
            letterSpacing = if (CanvasRenderer.isComplexUnicodeScript(masterCfg.text)) 0f else masterCfg.letterSpacing.coerceIn(-0.4f, 3f)
        }
        val (spannable, dirHeuristic) = buildSpannableForInShape(masterCfg, fillPaint)
        val totalLen = spannable.length
        val effLeading = masterCfg.lineSpacing.coerceIn(0.6f, 4f)
        val fm = fillPaint.fontMetrics
        val lineHeight = ((fm.descent - fm.ascent) * effLeading).coerceAtLeast(fillPaint.textSize * 0.9f)
        val layoutAlign = CanvasRenderer.resolveStaticLayoutAlignment(spannable, masterCfg.alignment, masterCfg.textDirection)
        val useJustify = masterCfg.alignment == TextAlignMode.JUSTIFY ||
            masterCfg.alignment == TextAlignMode.JUSTIFY_CENTER ||
            masterCfg.alignment == TextAlignMode.JUSTIFY_RIGHT ||
            masterCfg.alignment == TextAlignMode.JUSTIFY_ALL

        var charOffset = 0
        var targetLines: List<InShapeLineSpan> = emptyList()
        var targetClipPath: Path? = null

        for (frame in chain) {
            val framePad = inShapeTextOf(frame)?.innerPadding ?: masterCfg.innerPadding
            val interiorPath = buildLayerInteriorPath(frame, framePad)
            val flatPts = flattenPath(interiorPath)
            val hh = frame.height.coerceAtLeast(24f) * 0.5f
            val yMin = -hh + framePad.coerceIn(0f, hh * 0.8f)
            val yMax = hh - framePad.coerceIn(0f, hh * 0.8f)
            val obstacles = if (allLayers.isNotEmpty()) collectLocalObstaclesForContainer(frame, allLayers, fgid) else emptyList()

            val linesForFrame = ArrayList<InShapeLineSpan>()
            var cursorY = yMin
            var safety = 0
            while (charOffset < totalLen && cursorY + lineHeight * 0.82f <= yMax && safety < 600) {
                safety++
                if (spannable[charOffset] == '\n') {
                    charOffset++
                    cursorY += lineHeight
                    continue
                }
                val lineTop = cursorY
                val lineBot = cursorY + lineHeight

                var jumped = false
                for (obs in obstacles) {
                    if (obs.mode == TextWrapMode.JUMP_OBJECT && lineBot > obs.rect.top && lineTop < obs.rect.bottom) {
                        cursorY = obs.rect.bottom + 2f
                        jumped = true
                        break
                    }
                }
                if (jumped) continue

                val midY = (lineTop + lineBot) * 0.5f
                var spans = scanlineIntervals(flatPts, midY)
                for (obs in obstacles) {
                    if (obs.mode == TextWrapMode.JUMP_OBJECT) continue
                    val band = computeObstacleBandX(obs, lineTop, lineBot) ?: continue
                    val nextSpans = ArrayList<Pair<Float, Float>>()
                    for ((a, b) in spans) {
                        if (band.second <= a || band.first >= b) {
                            nextSpans.add(a to b)
                        } else {
                            if (band.first > a + 16f) nextSpans.add(a to band.first)
                            if (band.second < b - 16f) nextSpans.add(band.second to b)
                        }
                    }
                    spans = nextSpans
                }

                for ((sL, sR) in spans) {
                    while (charOffset < totalLen && spannable[charOffset] == ' ') charOffset++
                    if (charOffset >= totalLen || spannable[charOffset] == '\n') break
                    val spanW = (sR - sL).roundToInt().coerceAtLeast(16)
                    var nlPos = charOffset
                    while (nlPos < totalLen && spannable[nlPos] != '\n') nlPos++
                    if (nlPos <= charOffset) break

                    val probeLayout = StaticLayout.Builder.obtain(spannable, charOffset, nlPos, fillPaint, spanW)
                        .setAlignment(layoutAlign)
                        .setLineSpacing(0f, effLeading)
                        .setTextDirection(dirHeuristic)
                        .setIncludePad(false)
                        .setMaxLines(1)
                        .build()
                    if (probeLayout.lineCount <= 0) break
                    val lineEnd = probeLayout.getLineEnd(0).coerceIn(charOffset + 1, nlPos)
                    val isParaEnd = lineEnd >= nlPos
                    var drawEnd = lineEnd
                    while (drawEnd > charOffset && spannable[drawEnd - 1] == ' ') drawEnd--
                    if (drawEnd <= charOffset) drawEnd = lineEnd
                    linesForFrame.add(
                        InShapeLineSpan(
                            start = charOffset,
                            end = drawEnd,
                            x = sL,
                            y = cursorY,
                            width = spanW,
                            isParaEnd = isParaEnd
                        )
                    )
                    charOffset = lineEnd
                    if (charOffset < totalLen && spannable[charOffset] == '\n') {
                        charOffset++
                        break
                    }
                }
                cursorY += lineHeight
            }

            if (frame.id == layer.id) {
                targetLines = linesForFrame
                targetClipPath = interiorPath
            }
            if (frame.id != chain.last().id) {
                updateOverflowFlag(frame.id, false)
            }
        }

        while (charOffset < totalLen && (spannable[charOffset] == ' ' || spannable[charOffset] == '\n')) charOffset++
        updateOverflowFlag(chain.last().id, charOffset < totalLen)

        if (targetLines.isEmpty()) return

        if (masterCfg.shadow.enabled) {
            fillPaint.setShadowLayer(
                masterCfg.shadow.blurRadius.coerceAtLeast(0.5f),
                masterCfg.shadow.offsetX,
                masterCfg.shadow.offsetY,
                masterCfg.shadow.color
            )
        }
        val strokePaint = if (masterCfg.stroke.enabled && masterCfg.stroke.width > 0f) {
            sw.strokePaint.apply {
                set(fillPaint)
                shader = null
                clearShadowLayer()
                style = Paint.Style.STROKE
                strokeWidth = masterCfg.stroke.width * 2f
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
                color = masterCfg.stroke.color
            }
        } else null

        canvas.save()
        targetClipPath?.let { canvas.clipPath(it) }
        for (line in targetLines) {
            fun buildLineLayout(p: TextPaint): StaticLayout {
                return StaticLayout.Builder.obtain(spannable, line.start, line.end, p, line.width)
                    .setAlignment(layoutAlign)
                    .setLineSpacing(0f, effLeading)
                    .setTextDirection(dirHeuristic)
                    .setIncludePad(false)
                    .apply {
                        if (useJustify && !line.isParaEnd) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
                            } else {
                                @Suppress("WrongConstant")
                                setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                            }
                        }
                    }
                    .build()
            }
            canvas.save()
            canvas.translate(line.x, line.y)
            strokePaint?.let { sp -> buildLineLayout(sp).draw(canvas) }
            buildLineLayout(fillPaint).draw(canvas)
            canvas.restore()
        }
        canvas.restore()
    }
}
