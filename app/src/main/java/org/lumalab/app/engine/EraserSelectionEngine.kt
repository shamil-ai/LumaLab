package org.lumalab.app.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import androidx.compose.ui.graphics.Path as ComposePath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lumalab.app.LumaLabApplication
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Rect as CvRect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

enum class SelectionCombineMode {
    REPLACE, ADD, SUBTRACT
}

object EraserSelectionEngine {

    fun snapMagneticPoint(
        sobelGrad: FloatArray?,
        w: Int,
        h: Int,
        pt: PointF,
        snapRadiusPx: Float = 18f
    ): PointF {
        if (sobelGrad == null || sobelGrad.size < w * h) return pt
        val cx = pt.x.roundToInt().coerceIn(0, w - 1)
        val cy = pt.y.roundToInt().coerceIn(0, h - 1)
        val r = snapRadiusPx.roundToInt().coerceIn(4, 48)
        val x0 = (cx - r).coerceAtLeast(0)
        val y0 = (cy - r).coerceAtLeast(0)
        val x1 = (cx + r).coerceAtMost(w - 1)
        val y1 = (cy + r).coerceAtMost(h - 1)
        var bestX = cx
        var bestY = cy
        var bestScore = 24f // minimum edge threshold before snapping
        val rSq = (r * r).toFloat().coerceAtLeast(1f)
        for (y in y0..y1) {
            val dy = y - cy
            val row = y * w
            for (x in x0..x1) {
                val dx = x - cx
                val dSq = (dx * dx + dy * dy).toFloat()
                if (dSq > rSq) continue
                val g = sobelGrad[row + x]
                val proxWeight = 1f - 0.35f * (dSq / rSq)
                val score = g * proxWeight
                if (score > bestScore) {
                    bestScore = score
                    bestX = x
                    bestY = y
                }
            }
        }
        return PointF(bestX.toFloat(), bestY.toFloat())
    }

    fun combineMask(
        base: ByteArray?,
        incoming: ByteArray,
        mode: SelectionCombineMode
    ): ByteArray {
        if (base == null || mode == SelectionCombineMode.REPLACE) return incoming
        val out = ByteArray(incoming.size)
        for (i in incoming.indices) {
            val b = base[i].toInt() and 0xFF
            val inc = incoming[i].toInt() and 0xFF
            out[i] = when (mode) {
                SelectionCombineMode.ADD -> maxOf(b, inc).toByte()
                SelectionCombineMode.SUBTRACT -> (b - inc).coerceIn(0, 255).toByte()
                SelectionCombineMode.REPLACE -> inc.toByte()
            }
        }
        return out
    }

    fun rasterizePolygonSelection(
        w: Int,
        h: Int,
        points: List<PointF>,
        existingMask: ByteArray?,
        mode: SelectionCombineMode = SelectionCombineMode.REPLACE
    ): ByteArray? {
        if (points.size < 3 || w <= 0 || h <= 0) return existingMask
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)
        val p = Path().apply {
            moveTo(points[0].x, points[0].y)
            for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
            close()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        c.drawPath(p, paint)
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        bmp.recycle()
        val incoming = ByteArray(w * h) { ((px[it] ushr 24) and 0xFF).toByte() }
        return combineMask(existingMask, incoming, mode)
    }

    suspend fun objectSelectionGrabCut(
        originalPixels: IntArray,
        w: Int,
        h: Int,
        rectLeft: Float,
        rectTop: Float,
        rectRight: Float,
        rectBottom: Float,
        existingMask: ByteArray?,
        mode: SelectionCombineMode = SelectionCombineMode.REPLACE
    ): ByteArray? = withContext(Dispatchers.Default) {
        val x0 = minOf(rectLeft, rectRight).roundToInt().coerceIn(0, w - 2)
        val y0 = minOf(rectTop, rectBottom).roundToInt().coerceIn(0, h - 2)
        val x1 = maxOf(rectLeft, rectRight).roundToInt().coerceIn(x0 + 2, w - 1)
        val y1 = maxOf(rectTop, rectBottom).roundToInt().coerceIn(y0 + 2, h - 1)

        if (!LumaLabApplication.isOpenCvReady) {
            val out = ByteArray(w * h)
            for (y in y0..y1) {
                val row = y * w
                for (x in x0..x1) out[row + x] = (-1).toByte()
            }
            return@withContext combineMask(existingMask, out, mode)
        }

        val maxSide = maxOf(w, h)
        val scale = if (maxSide > 440) 440f / maxSide else 1f
        val sw = (w * scale).roundToInt().coerceIn(16, 440)
        val sh = (h * scale).roundToInt().coerceIn(16, 440)
        val sx0 = (x0 * scale).roundToInt().coerceIn(1, sw - 3)
        val sy0 = (y0 * scale).roundToInt().coerceIn(1, sh - 3)
        val sx1 = (x1 * scale).roundToInt().coerceIn(sx0 + 2, sw - 2)
        val sy1 = (y1 * scale).roundToInt().coerceIn(sy0 + 2, sh - 2)

        val bgrBytes = ByteArray(sw * sh * 3)
        for (y in 0 until sh) {
            val srcY = ((y / scale).roundToInt()).coerceIn(0, h - 1)
            for (x in 0 until sw) {
                val srcX = ((x / scale).roundToInt()).coerceIn(0, w - 1)
                val c = originalPixels[srcY * w + srcX]
                val p = (y * sw + x) * 3
                bgrBytes[p] = (c and 0xFF).toByte()
                bgrBytes[p + 1] = ((c shr 8) and 0xFF).toByte()
                bgrBytes[p + 2] = ((c shr 16) and 0xFF).toByte()
            }
        }

        val imgMat = Mat(sh, sw, CvType.CV_8UC3)
        val maskMat = Mat(sh, sw, CvType.CV_8UC1)
        val bgModel = Mat()
        val fgModel = Mat()
        val incoming = ByteArray(w * h)
        try {
            imgMat.put(0, 0, bgrBytes)
            val cvRect = CvRect(sx0, sy0, (sx1 - sx0).coerceAtLeast(2), (sy1 - sy0).coerceAtLeast(2))
            Imgproc.grabCut(imgMat, maskMat, cvRect, bgModel, fgModel, 4, Imgproc.GC_INIT_WITH_RECT)

            val smallMask = ByteArray(sw * sh)
            maskMat.get(0, 0, smallMask)
            val binMat = Mat(sh, sw, CvType.CV_8UC1)
            val binBytes = ByteArray(sw * sh) { i ->
                val v = smallMask[i].toInt() and 0xFF
                if (v == Imgproc.GC_FGD || v == Imgproc.GC_PR_FGD) (-1).toByte() else 0
            }
            binMat.put(0, 0, binBytes)
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))
            Imgproc.morphologyEx(binMat, binMat, Imgproc.MORPH_CLOSE, kernel)
            Imgproc.GaussianBlur(binMat, binMat, Size(3.0, 3.0), 0.8)
            val fullMat = Mat()
            Imgproc.resize(binMat, fullMat, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
            fullMat.get(0, 0, incoming)
            kernel.release(); binMat.release(); fullMat.release()
        } catch (_: Throwable) {
            for (y in y0..y1) {
                val row = y * w
                for (x in x0..x1) incoming[row + x] = (-1).toByte()
            }
        } finally {
            imgMat.release(); maskMat.release(); bgModel.release(); fgModel.release()
        }

        combineMask(existingMask, incoming, mode)
    }

    fun quickSelectBrushGrow(
        originalPixels: IntArray,
        sobelGrad: FloatArray?,
        w: Int,
        h: Int,
        existingMask: ByteArray?,
        prevPt: PointF?,
        currPt: PointF,
        brushRadiusPx: Float,
        isSubtract: Boolean
    ): ByteArray {
        val out = existingMask?.copyOf() ?: ByteArray(w * h)
        val r = brushRadiusPx.coerceIn(4f, 220f)
        val growR = (r * 2.2f).coerceIn(12f, minOf(w, h) * 0.45f)
        val growRInt = ceil(growR).toInt()
        val growRSq = growR * growR
        val stepDist = maxOf(2f, r * 0.35f)

        val centers = if (prevPt == null) listOf(currPt) else {
            val d = hypot(currPt.x - prevPt.x, currPt.y - prevPt.y)
            val steps = ceil(d / stepDist).toInt().coerceIn(1, 64)
            List(steps) { i ->
                val t = (i + 1).toFloat() / steps
                PointF(prevPt.x + (currPt.x - prevPt.x) * t, prevPt.y + (currPt.y - prevPt.y) * t)
            }
        }

        val side = growRInt * 2 + 1
        val cap = side * side
        val visited = IntArray(cap)
        val queue = IntArray(cap)
        var token = 0
        val gradLimit = 72f

        for (cPt in centers) {
            val cx = cPt.x.roundToInt().coerceIn(0, w - 1)
            val cy = cPt.y.roundToInt().coerceIn(0, h - 1)
            val seedCol = originalPixels[cy * w + cx]
            val sr = (seedCol shr 16) and 0xFF
            val sg = (seedCol shr 8) and 0xFF
            val sb = seedCol and 0xFF

            val x0 = (cx - growRInt).coerceIn(0, w - 1)
            val y0 = (cy - growRInt).coerceIn(0, h - 1)
            val x1 = (cx + growRInt).coerceIn(0, w - 1)
            val y1 = (cy + growRInt).coerceIn(0, h - 1)
            val lw = x1 - x0 + 1

            token++
            var head = 0
            var tail = 0
            val startLocal = (cy - y0) * lw + (cx - x0)
            visited[startLocal] = token
            queue[tail++] = cy * w + cx

            while (head < tail) {
                val idx = queue[head++]
                val px = idx % w
                val py = idx / w
                val dx = (px - cx).toFloat()
                val dy = (py - cy).toFloat()
                val distSq = dx * dx + dy * dy
                if (distSq > growRSq) continue

                val col = originalPixels[idx]
                val dr = ((col shr 16) and 0xFF) - sr
                val dg = ((col shr 8) and 0xFF) - sg
                val db = (col and 0xFF) - sb
                val colorDist = hypot(hypot(dr.toFloat(), dg.toFloat()), db.toFloat())
                val grad = sobelGrad?.getOrNull(idx) ?: 0f

                val insideBrushCore = distSq <= r * r * 0.55f
                if (!insideBrushCore && (colorDist > 54f || grad > gradLimit)) continue

                out[idx] = if (isSubtract) 0 else (-1).toByte()

                val nxArr = intArrayOf(px - 1, px + 1, px, px)
                val nyArr = intArrayOf(py, py, py - 1, py + 1)
                for (k in 0..3) {
                    val nx = nxArr[k]
                    val ny = nyArr[k]
                    if (nx in x0..x1 && ny in y0..y1) {
                        val lIdx = (ny - y0) * lw + (nx - x0)
                        if (visited[lIdx] != token) {
                            visited[lIdx] = token
                            if (tail < cap) queue[tail++] = ny * w + nx
                        }
                    }
                }
            }
        }
        return out
    }

    suspend fun magicWandSelect(
        originalPixels: IntArray,
        w: Int,
        h: Int,
        seedX: Int,
        seedY: Int,
        tolerance: Float,
        contiguous: Boolean,
        existingMask: ByteArray?,
        mode: SelectionCombineMode = SelectionCombineMode.REPLACE
    ): ByteArray = withContext(Dispatchers.Default) {
        val sx = seedX.coerceIn(0, w - 1)
        val sy = seedY.coerceIn(0, h - 1)
        val seedPx = originalPixels[sy * w + sx]
        val seedLab = FloatArray(3)
        rgbToLab((seedPx shr 16) and 0xFF, (seedPx shr 8) and 0xFF, seedPx and 0xFF, seedLab)
        val maxDist = (tolerance.coerceIn(0f, 100f) * 1.15f + 4f)
        val featherDist = 8f

        fun matchAlpha(px: Int): Int {
            val lab = FloatArray(3)
            rgbToLab((px shr 16) and 0xFF, (px shr 8) and 0xFF, px and 0xFF, lab)
            val d = hypot(hypot(lab[0] - seedLab[0], lab[1] - seedLab[1]), lab[2] - seedLab[2])
            return when {
                d <= maxDist -> 255
                d <= maxDist + featherDist -> ((1f - (d - maxDist) / featherDist) * 255f).roundToInt().coerceIn(0, 255)
                else -> 0
            }
        }

        val incoming = ByteArray(w * h)
        if (!contiguous) {
            for (i in originalPixels.indices) {
                incoming[i] = matchAlpha(originalPixels[i]).toByte()
            }
        } else {
            val visited = BooleanArray(w * h)
            val queue = IntArray(w * h)
            var head = 0
            var tail = 0
            val startIdx = sy * w + sx
            visited[startIdx] = true
            queue[tail++] = startIdx
            while (head < tail) {
                val idx = queue[head++]
                val a = matchAlpha(originalPixels[idx])
                if (a <= 0) continue
                incoming[idx] = a.toByte()
                val px = idx % w
                val py = idx / w
                if (px > 0) {
                    val ni = idx - 1
                    if (!visited[ni]) { visited[ni] = true; queue[tail++] = ni }
                }
                if (px < w - 1) {
                    val ni = idx + 1
                    if (!visited[ni]) { visited[ni] = true; queue[tail++] = ni }
                }
                if (py > 0) {
                    val ni = idx - w
                    if (!visited[ni]) { visited[ni] = true; queue[tail++] = ni }
                }
                if (py < h - 1) {
                    val ni = idx + w
                    if (!visited[ni]) { visited[ni] = true; queue[tail++] = ni }
                }
            }
        }
        combineMask(existingMask, incoming, mode)
    }

    fun paintSelectionBrush(
        w: Int,
        h: Int,
        existingMask: ByteArray?,
        prevPt: PointF?,
        currPt: PointF,
        brushRadiusPx: Float,
        featherFrac: Float,
        isSubtract: Boolean,
        stampCache: BrushStampCache? = null
    ): ByteArray {
        val out = existingMask?.copyOf() ?: ByteArray(w * h)
        val r = brushRadiusPx.coerceIn(2f, 256f)
        val f = featherFrac.coerceIn(0f, 0.95f)
        val (dim, stamp) = stampCache?.getOrBuild(r, f) ?: OpenCvEraseEngine.createRadialBrushMask(r, f)
        val half = dim / 2
        val stepDist = maxOf(1f, r * 0.15f)
        val centers = if (prevPt == null) listOf(currPt) else {
            val d = hypot(currPt.x - prevPt.x, currPt.y - prevPt.y)
            val steps = ceil(d / stepDist).toInt().coerceIn(1, 180)
            List(steps) { i ->
                val t = (i + 1).toFloat() / steps
                PointF(prevPt.x + (currPt.x - prevPt.x) * t, prevPt.y + (currPt.y - prevPt.y) * t)
            }
        }
        for (c in centers) {
            val cx = c.x.roundToInt()
            val cy = c.y.roundToInt()
            val x0 = maxOf(0, cx - half)
            val y0 = maxOf(0, cy - half)
            val x1 = minOf(w - 1, cx - half + dim - 1)
            val y1 = minOf(h - 1, cy - half + dim - 1)
            for (py in y0..y1) {
                val sy = py - (cy - half)
                val maskRow = py * w
                val stampRow = sy * dim
                for (px in x0..x1) {
                    val sx = px - (cx - half)
                    val sw = stamp[stampRow + sx]
                    if (sw <= 0.01f) continue
                    val idx = maskRow + px
                    val cur = out[idx].toInt() and 0xFF
                    val next = if (isSubtract) {
                        (cur * (1f - sw)).roundToInt().coerceIn(0, 255)
                    } else {
                        maxOf(cur, (sw * 255f).roundToInt()).coerceIn(0, 255)
                    }
                    out[idx] = next.toByte()
                }
            }
        }
        return out
    }

    fun invertSelectionMask(mask: ByteArray): ByteArray {
        val out = ByteArray(mask.size)
        for (i in mask.indices) {
            out[i] = (255 - (mask[i].toInt() and 0xFF)).toByte()
        }
        return out
    }

    suspend fun featherSelectionMask(
        mask: ByteArray,
        w: Int,
        h: Int,
        featherPx: Float
    ): ByteArray = withContext(Dispatchers.Default) {
        val r = featherPx.coerceIn(0f, 25f)
        if (r < 0.5f) return@withContext mask.copyOf()
        val out = ByteArray(w * h)
        if (LumaLabApplication.isOpenCvReady) {
            val src = Mat(h, w, CvType.CV_8UC1)
            val dst = Mat()
            try {
                src.put(0, 0, mask)
                val k = (r.roundToInt() * 2 + 1).coerceAtLeast(3)
                Imgproc.GaussianBlur(src, dst, Size(k.toDouble(), k.toDouble()), (r * 0.6).coerceAtLeast(0.5))
                dst.get(0, 0, out)
                return@withContext out
            } finally {
                src.release(); dst.release()
            }
        }
        mask.copyOf()
    }

    fun applySelectionErase(
        alphaMask: ByteArray,
        selectionMask: ByteArray,
        eraseInside: Boolean
    ): ByteArray {
        val out = ByteArray(alphaMask.size)
        for (i in alphaMask.indices) {
            val curA = alphaMask[i].toInt() and 0xFF
            val sel = (selectionMask[i].toInt() and 0xFF) / 255f
            val keepFrac = if (eraseInside) (1f - sel) else sel
            out[i] = (curA * keepFrac).roundToInt().coerceIn(0, curA).toByte()
        }
        return out
    }

    suspend fun extractSelectionContourPath(
        selectionMask: ByteArray,
        w: Int,
        h: Int
    ): ComposePath = withContext(Dispatchers.Default) {
        val path = ComposePath()
        if (!LumaLabApplication.isOpenCvReady || w <= 2 || h <= 2) return@withContext path
        val maxSide = maxOf(w, h)
        val scale = if (maxSide > 480) 480f / maxSide else 1f
        val sw = (w * scale).roundToInt().coerceIn(8, 480)
        val sh = (h * scale).roundToInt().coerceIn(8, 480)

        val src = Mat(h, w, CvType.CV_8UC1)
        val small = Mat()
        val bin = Mat()
        val contours = ArrayList<MatOfPoint>()
        val hierarchy = Mat()
        try {
            src.put(0, 0, selectionMask)
            if (sw != w || sh != h) {
                Imgproc.resize(src, small, Size(sw.toDouble(), sh.toDouble()), 0.0, 0.0, Imgproc.INTER_NEAREST)
            } else {
                src.copyTo(small)
            }
            Imgproc.threshold(small, bin, 127.0, 255.0, Imgproc.THRESH_BINARY)
            Imgproc.findContours(bin, contours, hierarchy, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
            val invScale = 1f / scale
            for (c in contours) {
                val pts = c.toArray()
                if (pts.size < 3) continue
                path.moveTo((pts[0].x * invScale).toFloat(), (pts[0].y * invScale).toFloat())
                for (i in 1 until pts.size) {
                    path.lineTo((pts[i].x * invScale).toFloat(), (pts[i].y * invScale).toFloat())
                }
                path.close()
            }
        } catch (_: Throwable) {
        } finally {
            contours.forEach { it.release() }
            hierarchy.release(); bin.release(); small.release(); src.release()
        }
        path
    }

    suspend fun buildSelectionTintOverlayBitmap(
        selectionMask: ByteArray,
        w: Int,
        h: Int
    ): Bitmap = withContext(Dispatchers.Default) {
        val maxSide = maxOf(w, h)
        val scale = if (maxSide > 480) 480f / maxSide else 1f
        val sw = (w * scale).roundToInt().coerceIn(8, 480)
        val sh = (h * scale).roundToInt().coerceIn(8, 480)
        val px = IntArray(sw * sh)
        for (y in 0 until sh) {
            val sy = (y / scale).roundToInt().coerceIn(0, h - 1)
            for (x in 0 until sw) {
                val sx = (x / scale).roundToInt().coerceIn(0, w - 1)
                val s = selectionMask[sy * w + sx].toInt() and 0xFF
                px[y * sw + x] = if (s > 16) ((s * 68 / 255) shl 24) or 0x00FFFFFF else 0
            }
        }
        Bitmap.createBitmap(px, sw, sh, Bitmap.Config.ARGB_8888)
    }

    private fun rgbToLab(r: Int, g: Int, b: Int, out: FloatArray) {
        fun lin(c: Int): Float {
            val v = c / 255f
            return if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
        }
        val lr = lin(r); val lg = lin(g); val lb = lin(b)
        val x = (lr * 0.4124f + lg * 0.3576f + lb * 0.1805f) / 0.95047f
        val y = (lr * 0.2126f + lg * 0.7152f + lb * 0.0722f) / 1.00000f
        val z = (lr * 0.0193f + lg * 0.1192f + lb * 0.9505f) / 1.08883f
        fun f(t: Float) = if (t > 0.008856f) t.pow(1f / 3f) else (7.787f * t + 16f / 116f)
        val fx = f(x); val fy = f(y); val fz = f(z)
        out[0] = 116f * fy - 16f
        out[1] = 500f * (fx - fy)
        out[2] = 200f * (fy - fz)
    }
}
