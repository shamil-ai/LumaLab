package org.lumalab.app.engine

import android.graphics.*
import org.lumalab.app.model.CanvasLayer
import org.lumalab.app.model.PerspectiveConfig
import org.lumalab.app.model.PerspectiveMode
import kotlin.math.*

/**
 * Unified, non-destructive Photoshop-style Free Transform engine:
 * supports Free Distort, symmetrical 3D Perspective, 4-edge Skew, and 4x4 Catmull-Rom Mesh Free Warp
 * with zero clipping even when handles extend outside the original layer bounds.
 */
object PerspectiveWarpEngine {

    const val MESH_SUBDIV = 8 // 8x8 quads rendered from 4x4 (3x3 cells) control vertices

    fun defaultMesh4x4(): List<Float> {
        val out = ArrayList<Float>(32)
        for (r in 0..3) {
            val v = r / 3f
            for (c in 0..3) {
                val u = c / 3f
                out.add(u)
                out.add(v)
            }
        }
        return out
    }

    /** Catmull-Rom 1D interpolation between p0, p1, p2, p3 at t in [0..1]. */
    private fun catmullRom(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
        val t2 = t * t
        val t3 = t2 * t
        return 0.5f * (
            (2f * p1) +
                (-p0 + p2) * t +
                (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
                (-p0 + 3f * p1 - 3f * p2 + p3) * t3
            )
    }

    /** Evaluates the 4x4 control grid at normalized (u, v) in [0..1]. */
    fun evalMeshPoint(mesh32: List<Float>, uIn: Float, vIn: Float): PointF {
        if (mesh32.size < 32) return PointF(uIn, vIn)
        val u = uIn.coerceIn(0f, 1f) * 3f
        val v = vIn.coerceIn(0f, 1f) * 3f
        val col = u.toInt().coerceIn(0, 2)
        val row = v.toInt().coerceIn(0, 2)
        val tu = u - col
        val tv = v - row

        fun gx(r: Int, c: Int): Float = mesh32[(r.coerceIn(0, 3) * 4 + c.coerceIn(0, 3)) * 2]
        fun gy(r: Int, c: Int): Float = mesh32[(r.coerceIn(0, 3) * 4 + c.coerceIn(0, 3)) * 2 + 1]

        val rowX = FloatArray(4)
        val rowY = FloatArray(4)
        for (k in 0..3) {
            val rr = (row - 1 + k).coerceIn(0, 3)
            val cm1 = (col - 1).coerceIn(0, 3)
            val c0 = col.coerceIn(0, 3)
            val c1 = (col + 1).coerceIn(0, 3)
            val c2 = (col + 2).coerceIn(0, 3)
            rowX[k] = catmullRom(gx(rr, cm1), gx(rr, c0), gx(rr, c1), gx(rr, c2), tu)
            rowY[k] = catmullRom(gy(rr, cm1), gy(rr, c0), gy(rr, c1), gy(rr, c2), tu)
        }
        return PointF(
            catmullRom(rowX[0], rowX[1], rowX[2], rowX[3], tv),
            catmullRom(rowY[0], rowY[1], rowY[2], rowY[3], tv)
        )
    }

    /** Evaluates either poly-to-poly corners or the 4x4 spline mesh at normalized (u, v). */
    private inline fun Float.finiteOr(fallback: Float): Float = if (isFinite()) this else fallback

    fun evalNormalizedPoint(p: PerspectiveConfig, u: Float, v: Float): PointF {
        val su = u.finiteOr(0f)
        val sv = v.finiteOr(0f)
        if (p.mode == PerspectiveMode.FREE_WARP && p.meshPoints.size == 32) {
            return evalMeshPoint(p.meshPoints, su, sv)
        }
        val tlX = p.tlX.finiteOr(0f); val tlY = p.tlY.finiteOr(0f)
        val trX = p.trX.finiteOr(1f); val trY = p.trY.finiteOr(0f)
        val brX = p.brX.finiteOr(1f); val brY = p.brY.finiteOr(1f)
        val blX = p.blX.finiteOr(0f); val blY = p.blY.finiteOr(1f)
        val m = Matrix()
        val src = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
        val dst = floatArrayOf(tlX, tlY, trX, trY, brX, brY, blX, blY)
        if (m.setPolyToPoly(src, 0, dst, 0, 4)) {
            val pt = floatArrayOf(su, sv)
            m.mapPoints(pt)
            return PointF(pt[0].finiteOr(su), pt[1].finiteOr(sv))
        }
        // Bilinear fallback
        val topX = tlX + (trX - tlX) * su
        val topY = tlY + (trY - tlY) * su
        val botX = blX + (brX - blX) * su
        val botY = blY + (brY - blY) * su
        return PointF(topX + (botX - topX) * sv, topY + (botY - topY) * sv)
    }

    /**
     * Draws a local bitmap rendered cleanly with unclipped perspective homography OR smooth Catmull-Rom mesh warp.
     * Canvas origin MUST already be at layer center (with canvas rotated by layer.rotation).
     */
    fun drawBitmapWithPerspectiveOrWarp(
        canvas: Canvas,
        localBmp: Bitmap,
        boxW: Float,
        boxH: Float,
        scaleX: Float,
        scaleY: Float,
        perspective: PerspectiveConfig,
        paint: Paint
    ) {
        if (localBmp.isRecycled || localBmp.width <= 0 || localBmp.height <= 0) return
        val bw = localBmp.width.toFloat()
        val bh = localBmp.height.toFloat()
        val sBoxW = boxW.finiteOr(bw)
        val sBoxH = boxH.finiteOr(bh)
        val sSX = scaleX.finiteOr(1f)
        val sSY = scaleY.finiteOr(1f)
        val totalW = (sBoxW * sSX).let { if (abs(it) < 1f) if (it < 0f) -1f else 1f else it }
        val totalH = (sBoxH * sSY).let { if (abs(it) < 1f) if (it < 0f) -1f else 1f else it }

        if (perspective.mode == PerspectiveMode.FREE_WARP && perspective.meshPoints.size == 32) {
            val count = MESH_SUBDIV
            val verts = FloatArray((count + 1) * (count + 1) * 2)
            var idx = 0
            for (r in 0..count) {
                val v = r.toFloat() / count
                for (c in 0..count) {
                    val u = c.toFloat() / count
                    val pt = evalMeshPoint(perspective.meshPoints, u, v)
                    verts[idx++] = (pt.x.finiteOr(u) - 0.5f) * totalW
                    verts[idx++] = (pt.y.finiteOr(v) - 0.5f) * totalH
                }
            }
            canvas.drawBitmapMesh(localBmp, count, count, verts, 0, null, 0, paint)
            return
        }

        val pMatrix = Matrix()
        val src = floatArrayOf(0f, 0f, bw, 0f, bw, bh, 0f, bh)
        val dst = floatArrayOf(
            (perspective.tlX.finiteOr(0f) - 0.5f) * totalW, (perspective.tlY.finiteOr(0f) - 0.5f) * totalH,
            (perspective.trX.finiteOr(1f) - 0.5f) * totalW, (perspective.trY.finiteOr(0f) - 0.5f) * totalH,
            (perspective.brX.finiteOr(1f) - 0.5f) * totalW, (perspective.brY.finiteOr(1f) - 0.5f) * totalH,
            (perspective.blX.finiteOr(0f) - 0.5f) * totalW, (perspective.blY.finiteOr(1f) - 0.5f) * totalH
        )
        if (pMatrix.setPolyToPoly(src, 0, dst, 0, 4)) {
            canvas.drawBitmap(localBmp, pMatrix, paint)
        } else {
            val halfW = abs(totalW) / 2f
            val halfH = abs(totalH) / 2f
            canvas.save()
            canvas.scale(if (totalW < 0f) -1f else 1f, if (totalH < 0f) -1f else 1f)
            canvas.drawBitmap(localBmp, null, RectF(-halfW, -halfH, halfW, halfH), paint)
            canvas.restore()
        }
    }

    /**
     * Computes axis-aligned bounds in canvas coordinates around a layer's distorted quad/mesh,
     * ensuring hit-testing and group boxes cover outward-dragged handles without clipping.
     */
    fun computeExpandedCanvasBounds(layer: CanvasLayer, measuredH: Float? = null): RectF {
        val sx = abs(layer.scaleX.finiteOr(1f))
        val sy = abs(layer.scaleY.finiteOr(1f))
        val lw = layer.width.finiteOr(100f) * sx
        val lh = (measuredH ?: layer.height).finiteOr(100f) * sy
        val lx0 = layer.x.finiteOr(0f)
        val ly0 = layer.y.finiteOr(0f)
        val rad = Math.toRadians(layer.rotation.finiteOr(0f).toDouble())
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()

        fun localToCanvas(nx: Float, ny: Float): PointF {
            val lx = (nx.finiteOr(0.5f) - 0.5f) * lw
            val ly = (ny.finiteOr(0.5f) - 0.5f) * lh
            return PointF(
                lx0 + lx * cosR - ly * sinR,
                ly0 + lx * sinR + ly * cosR
            )
        }

        val rect = RectF(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)
        val p = layer.perspective
        if (!p.enabled) {
            listOf(0f to 0f, 1f to 0f, 1f to 1f, 0f to 1f).forEach { (u, v) ->
                val c = localToCanvas(u, v)
                rect.union(c.x, c.y)
            }
        } else if (p.mode == PerspectiveMode.FREE_WARP && p.meshPoints.size == 32) {
            for (i in 0 until 16) {
                val c = localToCanvas(p.meshPoints[i * 2], p.meshPoints[i * 2 + 1])
                rect.union(c.x, c.y)
            }
        } else {
            listOf(p.tlX to p.tlY, p.trX to p.trY, p.brX to p.brY, p.blX to p.blY).forEach { (u, v) ->
                val c = localToCanvas(u, v)
                rect.union(c.x, c.y)
            }
        }
        return if (rect.left.isFinite() && rect.right.isFinite() && rect.top.isFinite() && rect.bottom.isFinite()) {
            rect
        } else {
            RectF(lx0 - lw / 2f, ly0 - lh / 2f, lx0 + lw / 2f, ly0 + lh / 2f)
        }
    }

    /** Guard against degenerate self-intersecting / zero-area 4-corner quads during Free Distort / Perspective. */
    fun isValidQuad(p: PerspectiveConfig): Boolean {
        val values = floatArrayOf(p.tlX, p.tlY, p.trX, p.trY, p.brX, p.brY, p.blX, p.blY)
        if (values.any { !it.isFinite() }) return false
        val src = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
        val area2 = abs(
            (p.tlX * p.trY - p.trX * p.tlY) +
                (p.trX * p.brY - p.brX * p.trY) +
                (p.brX * p.blY - p.blX * p.brY) +
                (p.blX * p.tlY - p.tlX * p.blY)
        )
        if (area2 < 0.01f) return false
        return Matrix().setPolyToPoly(src, 0, values, 0, 4)
    }

    /** Updates symmetrical 4-corner perspective when dragging any corner in PERSPECTIVE mode. */
    fun applySymmetricalPerspectiveDrag(base: PerspectiveConfig, cornerIndex: Int, nx: Float, ny: Float): PerspectiveConfig {
        val dx = when (cornerIndex) {
            0 -> nx - base.tlX
            1 -> nx - base.trX
            2 -> nx - base.brX
            else -> nx - base.blX
        }
        val dy = when (cornerIndex) {
            0 -> ny - base.tlY
            1 -> ny - base.trY
            2 -> ny - base.brY
            else -> ny - base.blY
        }
        // Symmetrical horizontal keystone if |dx| >= |dy|, else symmetrical vertical taper
        return if (abs(dx) >= abs(dy)) {
            when (cornerIndex) {
                0 -> base.copy(enabled = true, mode = PerspectiveMode.PERSPECTIVE, tlX = nx, trX = base.trX - dx, tlY = ny, trY = ny, meshPoints = emptyList())
                1 -> base.copy(enabled = true, mode = PerspectiveMode.PERSPECTIVE, trX = nx, tlX = base.tlX - dx, trY = ny, tlY = ny, meshPoints = emptyList())
                2 -> base.copy(enabled = true, mode = PerspectiveMode.PERSPECTIVE, brX = nx, blX = base.blX - dx, brY = ny, blY = ny, meshPoints = emptyList())
                else -> base.copy(enabled = true, mode = PerspectiveMode.PERSPECTIVE, blX = nx, brX = base.brX - dx, blY = ny, brY = ny, meshPoints = emptyList())
            }
        } else {
            when (cornerIndex) {
                0 -> base.copy(enabled = true, mode = PerspectiveMode.PERSPECTIVE, tlX = nx, blX = nx, tlY = ny, blY = base.blY - dy, meshPoints = emptyList())
                1 -> base.copy(enabled = true, mode = PerspectiveMode.PERSPECTIVE, trX = nx, brX = nx, trY = ny, brY = base.brY - dy, meshPoints = emptyList())
                2 -> base.copy(enabled = true, mode = PerspectiveMode.PERSPECTIVE, brX = nx, trX = nx, brY = ny, trY = base.trY - dy, meshPoints = emptyList())
                else -> base.copy(enabled = true, mode = PerspectiveMode.PERSPECTIVE, blX = nx, tlX = nx, blY = ny, tlY = base.tlY - dy, meshPoints = emptyList())
            }
        }
    }

    /** Updates paired edge corners when dragging top/right/bottom/left edge midpoints in SKEW mode. */
    fun applySkewEdgeDrag(start: PerspectiveConfig, edgeIndex: Int, deltaNormX: Float, deltaNormY: Float): PerspectiveConfig {
        return when (edgeIndex) {
            0 -> start.copy(enabled = true, mode = PerspectiveMode.SKEW, tlX = start.tlX + deltaNormX, trX = start.trX + deltaNormX, meshPoints = emptyList()) // Top edge horizontal shear
            1 -> start.copy(enabled = true, mode = PerspectiveMode.SKEW, trY = start.trY + deltaNormY, brY = start.brY + deltaNormY, meshPoints = emptyList()) // Right edge vertical shear
            2 -> start.copy(enabled = true, mode = PerspectiveMode.SKEW, blX = start.blX + deltaNormX, brX = start.brX + deltaNormX, meshPoints = emptyList()) // Bottom edge horizontal shear
            else -> start.copy(enabled = true, mode = PerspectiveMode.SKEW, tlY = start.tlY + deltaNormY, blY = start.blY + deltaNormY, meshPoints = emptyList()) // Left edge vertical shear
        }
    }
}
