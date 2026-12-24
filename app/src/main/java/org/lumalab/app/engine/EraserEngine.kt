package org.lumalab.app.engine

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.PointF
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Modular high-precision Eraser engine:
 * - Single shared Screen <-> Bitmap transform (Cursor Offset in screen Y before inverse mapping)
 * - Soft feathered Manual Erase & Immutable-Source Repair with optional Smart Edge Lock
 * - 25-step compressed alpha-mask Undo/Redo helper
 */
object EraserEngine {

    const val MAX_UNDO_STEPS = 25

    fun buildForwardAndInverse(
        originX: Float,
        originY: Float,
        totalScale: Float
    ): Pair<Matrix, Matrix> {
        val safeScale = if (totalScale.isFinite() && totalScale > 0.001f) totalScale else 1f
        val forward = Matrix().apply {
            setScale(safeScale, safeScale)
            postTranslate(originX, originY)
        }
        val inverse = Matrix()
        if (!forward.invert(inverse)) {
            inverse.setScale(1f / safeScale, 1f / safeScale)
            inverse.preTranslate(-originX, -originY)
        }
        return forward to inverse
    }

    fun screenToBitmap(
        screenPos: Offset,
        cursorOffsetScreenPx: Float,
        inverseMatrix: Matrix,
        bmpW: Int,
        bmpH: Int,
        scratchPts: FloatArray = FloatArray(2)
    ): PointF {
        scratchPts[0] = screenPos.x
        scratchPts[1] = screenPos.y - cursorOffsetScreenPx
        inverseMatrix.mapPoints(scratchPts)
        val maxX = (bmpW - 1).coerceAtLeast(0).toFloat()
        val maxY = (bmpH - 1).coerceAtLeast(0).toFloat()
        return PointF(
            scratchPts[0].coerceIn(0f, maxX),
            scratchPts[1].coerceIn(0f, maxY)
        )
    }

    fun bitmapToScreen(
        bmpPt: PointF,
        forwardMatrix: Matrix,
        scratchPts: FloatArray = FloatArray(2)
    ): Offset {
        scratchPts[0] = bmpPt.x
        scratchPts[1] = bmpPt.y
        forwardMatrix.mapPoints(scratchPts)
        return Offset(scratchPts[0], scratchPts[1])
    }

    /**
     * Paints Manual (erase alpha -> 0) or Repair (restore alpha -> origAlpha strictly from originalPixels).
     * When isRestore && smartEdgeLock && sobelGrad != null, performs a fast bounded local BFS
     * from each stamp center so restoration locks cleanly inside color/Sobel boundaries without
     * bleeding erased background back in.
     */
    fun stampBrush(
        workingBitmap: Bitmap,
        originalPixels: IntArray,
        alphaMask: ByteArray,
        sobelGrad: FloatArray?,
        prevPt: PointF?,
        currPt: PointF,
        brushRadiusPx: Float,
        smoothPercent: Float,
        isRestore: Boolean,
        smartEdgeLock: Boolean,
        ctrlPt: PointF? = null,
        stampCache: BrushStampCache? = null
    ) {
        if (!isRestore || !smartEdgeLock || sobelGrad == null) {
            val featherFrac = (smoothPercent / 100f).coerceIn(0f, 1f)
            OpenCvEraseEngine.stampInterpolatedBrush(
                workingBitmap = workingBitmap,
                originalPixels = originalPixels,
                alphaMask = alphaMask,
                prevPt = prevPt,
                currPt = currPt,
                brushRadiusPx = brushRadiusPx,
                featherFrac = featherFrac,
                isRestore = isRestore,
                ctrlPt = ctrlPt,
                stampCache = stampCache
            )
            return
        }

        // Smart Edge Lock Repair path
        if (workingBitmap.isRecycled || !workingBitmap.isMutable) return
        val w = workingBitmap.width
        val h = workingBitmap.height
        if (w <= 0 || h <= 0 || originalPixels.size < w * h || alphaMask.size < w * h || sobelGrad.size < w * h) return
        if (!currPt.x.isFinite() || !currPt.y.isFinite()) return

        val safePrev = prevPt?.takeIf { it.x.isFinite() && it.y.isFinite() }
        val safeRadius = if (brushRadiusPx.isFinite()) brushRadiusPx.coerceIn(2f, 256f) else 24f
        val featherFrac = (smoothPercent / 100f).coerceIn(0f, 1f)
        val (dim, stamp) = stampCache?.getOrBuild(safeRadius, featherFrac)
            ?: OpenCvEraseEngine.createRadialBrushMask(safeRadius, featherFrac)
        val half = dim / 2
        val stepDist = maxOf(1f, safeRadius * 0.16f)

        val centers = if (safePrev == null) {
            listOf(currPt)
        } else {
            val qCtrl = ctrlPt?.takeIf { it.x.isFinite() && it.y.isFinite() }
                ?: PointF((safePrev.x + currPt.x) * 0.5f, (safePrev.y + currPt.y) * 0.5f)
            val approxLen = hypot(qCtrl.x - safePrev.x, qCtrl.y - safePrev.y) +
                hypot(currPt.x - qCtrl.x, currPt.y - qCtrl.y)
            val steps = ceil(approxLen / stepDist).toInt().coerceIn(1, 180)
            List(steps) { i ->
                val t = (i + 1).toFloat() / steps
                val u = 1f - t
                PointF(
                    u * u * safePrev.x + 2f * u * t * qCtrl.x + t * t * currPt.x,
                    u * u * safePrev.y + 2f * u * t * qCtrl.y + t * t * currPt.y
                )
            }
        }

        val rInt = ceil(safeRadius).toInt().coerceIn(2, 260)
        val winDim = (rInt * 2 + 1)
        val visited = IntArray(winDim * winDim)
        val queue = IntArray(winDim * winDim)
        var stampGen = 1

        var minDirtyX = w - 1
        var minDirtyY = h - 1
        var maxDirtyX = 0
        var maxDirtyY = 0

        for (c in centers) {
            val cx = c.x.roundToInt().coerceIn(0, w - 1)
            val cy = c.y.roundToInt().coerceIn(0, h - 1)
            val x0 = maxOf(0, cx - rInt)
            val y0 = maxOf(0, cy - rInt)
            val x1 = minOf(w - 1, cx + rInt)
            val y1 = minOf(h - 1, cy + rInt)
            if (x0 > x1 || y0 > y1) continue

            val seedIdx = cy * w + cx
            val seedPx = originalPixels[seedIdx]
            val seedOrigA = (seedPx ushr 24) and 0xFF
            if (seedOrigA == 0) continue
            val sr = (seedPx ushr 16) and 0xFF
            val sg = (seedPx ushr 8) and 0xFF
            val sb = seedPx and 0xFF

            stampGen++
            var qHead = 0
            var qTail = 0
            val scx = cx - x0
            val scy = cy - y0
            visited[scy * winDim + scx] = stampGen
            queue[qTail++] = (scy shl 16) or scx

            while (qHead < qTail) {
                val packed = queue[qHead++]
                val ly = packed ushr 16
                val lx = packed and 0xFFFF
                val px = x0 + lx
                val py = y0 + ly
                val sx = px - (cx - half)
                val sy = py - (cy - half)
                if (sx !in 0 until dim || sy !in 0 until dim) continue
                val sw = stamp[sy * dim + sx]
                if (sw <= 0.002f) continue

                val idx = py * w + px
                val op = originalPixels[idx]
                val origA = (op ushr 24) and 0xFF
                if (origA == 0) continue

                val pr = (op ushr 16) and 0xFF
                val pg = (op ushr 8) and 0xFF
                val pb = op and 0xFF
                val distSeed = abs(pr - sr) + abs(pg - sg) + abs(pb - sb)
                val grad = sobelGrad[idx]
                // Stop expansion cleanly at hard foreground-to-background boundary
                val boundaryWeight = when {
                    distSeed > 130 && grad > 48f -> 0f
                    distSeed > 165 -> 0f
                    grad > 72f && distSeed > 55 -> 0.25f
                    else -> 1f
                }
                if (boundaryWeight > 0.01f) {
                    val curA = alphaMask[idx].toInt() and 0xFF
                    val effW = sw * boundaryWeight
                    val nextA = (curA + (origA - curA) * effW).roundToInt().coerceIn(0, origA)
                    alphaMask[idx] = nextA.toByte()
                    if (px < minDirtyX) minDirtyX = px
                    if (py < minDirtyY) minDirtyY = py
                    if (px > maxDirtyX) maxDirtyX = px
                    if (py > maxDirtyY) maxDirtyY = py
                }

                // Do not traverse across strong edges with different color
                if (grad > 64f && distSeed > 68) continue

                for (dir in 0 until 4) {
                    val nx = when (dir) { 0 -> px - 1; 1 -> px + 1; else -> px }
                    val ny = when (dir) { 2 -> py - 1; 3 -> py + 1; else -> py }
                    if (nx !in x0..x1 || ny !in y0..y1) continue
                    val nlx = nx - x0
                    val nly = ny - y0
                    val vIdx = nly * winDim + nlx
                    if (visited[vIdx] == stampGen) continue
                    val nIdx = ny * w + nx
                    val np = originalPixels[nIdx]
                    val ndist = abs(((np ushr 16) and 0xFF) - pr) +
                        abs(((np ushr 8) and 0xFF) - pg) +
                        abs((np and 0xFF) - pb)
                    val ndSeed = abs(((np ushr 16) and 0xFF) - sr) +
                        abs(((np ushr 8) and 0xFF) - sg) +
                        abs((np and 0xFF) - sb)
                    if (ndSeed <= 145 || (ndist <= 48 && sobelGrad[nIdx] <= 56f)) {
                        visited[vIdx] = stampGen
                        queue[qTail++] = (nly shl 16) or nlx
                    }
                }
            }
        }

        if (maxDirtyX >= minDirtyX && maxDirtyY >= minDirtyY) {
            val dw = maxDirtyX - minDirtyX + 1
            val dh = maxDirtyY - minDirtyY + 1
            val patch = IntArray(dw * dh)
            for (y in 0 until dh) {
                val srcRow = (minDirtyY + y) * w
                val dstRow = y * dw
                for (x in 0 until dw) {
                    val idx = srcRow + minDirtyX + x
                    val a = alphaMask[idx].toInt() and 0xFF
                    patch[dstRow + x] = (a shl 24) or (originalPixels[idx] and 0x00FFFFFF)
                }
            }
            workingBitmap.setPixels(patch, 0, dw, minDirtyX, minDirtyY, dw, dh)
        }
    }

    fun invertAlphaMask(originalPixels: IntArray, currentAlphaMask: ByteArray): ByteArray {
        val out = ByteArray(currentAlphaMask.size)
        for (i in currentAlphaMask.indices) {
            val origA = (originalPixels[i] ushr 24) and 0xFF
            val curA = currentAlphaMask[i].toInt() and 0xFF
            out[i] = minOf(origA, 255 - curA).coerceIn(0, 255).toByte()
        }
        return out
    }

    fun buildOriginalAlphaMask(originalPixels: IntArray): ByteArray {
        return ByteArray(originalPixels.size) { ((originalPixels[it] ushr 24) and 0xFF).toByte() }
    }
}
