package org.lumalab.app.engine

import android.graphics.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.lumalab.app.LumaLabApplication
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Rect as CvRect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.opencv.photo.Photo
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlin.coroutines.resume
import kotlin.math.*

class BrushStampCache {
    private var lastRadius = -1f
    private var lastFeather = -1f
    private var dim = 5
    private var weights = FloatArray(25)

    fun getOrBuild(radiusPx: Float, featherFrac: Float): Pair<Int, FloatArray> {
        val r = radiusPx.coerceAtLeast(2f)
        val f = featherFrac.coerceIn(0f, 0.98f)
        if (abs(r - lastRadius) > 0.1f || abs(f - lastFeather) > 0.005f) {
            val built = OpenCvEraseEngine.createRadialBrushMask(r, f)
            dim = built.first
            weights = built.second
            lastRadius = r
            lastFeather = f
        }
        return dim to weights
    }
}

object OpenCvEraseEngine {

    /**
     * Generates a soft radial feathered stamp alpha LUT for smooth 60fps continuous brush rendering.
     */
    fun createRadialBrushMask(radiusPx: Float, featherFrac: Float): Pair<Int, FloatArray> {
        val r = radiusPx.coerceAtLeast(2f)
        val dim = (ceil(r * 2f).toInt() + 2).coerceAtLeast(5)
        val center = (dim - 1) / 2f
        val innerR = r * (1f - featherFrac.coerceIn(0f, 0.98f))
        val weights = FloatArray(dim * dim)
        for (y in 0 until dim) {
            val dy = y - center
            for (x in 0 until dim) {
                val dx = x - center
                val d = hypot(dx, dy)
                val w = when {
                    d <= innerR -> 1f
                    d >= r -> 0f
                    else -> {
                        val t = ((d - innerR) / (r - innerR).coerceAtLeast(0.5f)).coerceIn(0f, 1f)
                        0.5f * (1f + cos(t * PI.toFloat()))
                    }
                }
                weights[y * dim + x] = w
            }
        }
        return dim to weights
    }

    /**
     * Interpolates touch points using Quadratic Bezier smoothing stepping every max(1f, radius * 0.12f) px
     * and stamps a cached soft anti-aliased radial brush directly into alphaMask & workingBitmap.
     */
    fun stampInterpolatedBrush(
        workingBitmap: Bitmap,
        originalPixels: IntArray,
        alphaMask: ByteArray,
        prevPt: PointF?,
        currPt: PointF,
        brushRadiusPx: Float,
        featherFrac: Float,
        isRestore: Boolean,
        ctrlPt: PointF? = null,
        stampCache: BrushStampCache? = null
    ) {
        if (workingBitmap.isRecycled || !workingBitmap.isMutable) return
        val w = workingBitmap.width
        val h = workingBitmap.height
        if (w <= 0 || h <= 0 || originalPixels.size < w * h || alphaMask.size < w * h) return
        if (!currPt.x.isFinite() || !currPt.y.isFinite()) return
        val safePrev = prevPt?.takeIf { it.x.isFinite() && it.y.isFinite() }
        val safeRadius = if (brushRadiusPx.isFinite()) brushRadiusPx.coerceIn(1f, 512f) else 16f
        val safeFeather = if (featherFrac.isFinite()) featherFrac.coerceIn(0f, 1f) else 0.5f
        val (dim, stamp) = stampCache?.getOrBuild(safeRadius, safeFeather)
            ?: createRadialBrushMask(safeRadius, safeFeather)
        val half = dim / 2

        val stepDist = maxOf(1f, safeRadius * 0.12f)
        val centers = if (safePrev == null) {
            listOf(currPt)
        } else {
            val qCtrl = ctrlPt?.takeIf { it.x.isFinite() && it.y.isFinite() }
                ?: PointF((safePrev.x + currPt.x) * 0.5f, (safePrev.y + currPt.y) * 0.5f)
            val approxLen = hypot(qCtrl.x - safePrev.x, qCtrl.y - safePrev.y) +
                hypot(currPt.x - qCtrl.x, currPt.y - qCtrl.y)
            val steps = ceil(approxLen / stepDist).toInt().coerceIn(1, 240)
            List(steps) { i ->
                val t = (i + 1).toFloat() / steps
                val u = 1f - t
                PointF(
                    u * u * safePrev.x + 2f * u * t * qCtrl.x + t * t * currPt.x,
                    u * u * safePrev.y + 2f * u * t * qCtrl.y + t * t * currPt.y
                )
            }
        }

        var minDirtyX = w - 1
        var minDirtyY = h - 1
        var maxDirtyX = 0
        var maxDirtyY = 0

        for (c in centers) {
            if (!c.x.isFinite() || !c.y.isFinite()) continue
            val cx = c.x.roundToInt()
            val cy = c.y.roundToInt()
            val x0 = maxOf(0, cx - half)
            val y0 = maxOf(0, cy - half)
            val x1 = minOf(w - 1, cx - half + dim - 1)
            val y1 = minOf(h - 1, cy - half + dim - 1)
            if (x0 > x1 || y0 > y1) continue
            if (x0 < minDirtyX) minDirtyX = x0
            if (y0 < minDirtyY) minDirtyY = y0
            if (x1 > maxDirtyX) maxDirtyX = x1
            if (y1 > maxDirtyY) maxDirtyY = y1

            for (py in y0..y1) {
                val sy = py - (cy - half)
                if (sy !in 0 until dim) continue
                val maskRow = py * w
                val stampRow = sy * dim
                for (px in x0..x1) {
                    val sx = px - (cx - half)
                    if (sx !in 0 until dim) continue
                    val sw = stamp[stampRow + sx]
                    if (sw <= 0.002f) continue
                    val idx = maskRow + px
                    val curA = alphaMask[idx].toInt() and 0xFF
                    if (isRestore) {
                        val origA = (originalPixels[idx] ushr 24) and 0xFF
                        val nextA = (curA + (origA - curA) * sw).roundToInt().coerceIn(0, origA)
                        alphaMask[idx] = nextA.toByte()
                    } else {
                        val nextA = (curA * (1f - sw)).roundToInt().coerceIn(0, 255)
                        alphaMask[idx] = nextA.toByte()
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

    /**
     * Mode 3: Magic Real-Time Edge-Aware Smart Border Brush.
     * Samples the pixel directly under each center crosshair (if still visible) and runs a fast
     * bounded local BFS flood-fill strictly within brushRadiusPx, stopping at Sobel gradient boundaries
     * with soft 1-2px anti-aliased falloff so foreground outlines stay protected.
     */
    fun stampMagicBrush(
        workingBitmap: Bitmap,
        originalPixels: IntArray,
        sobelGrad: FloatArray,
        alphaMask: ByteArray,
        fallbackSampleColor: Int,
        prevPt: PointF?,
        currPt: PointF,
        brushRadiusPx: Float,
        edgeSensitivity: Float // 0..100
    ) {
        val w = workingBitmap.width
        val h = workingBitmap.height
        val r = brushRadiusPx.coerceAtLeast(4f)
        val stepDist = maxOf(1.5f, r * 0.20f)
        val centers = if (prevPt == null) listOf(currPt) else {
            val midCtrl = PointF((prevPt.x + currPt.x) * 0.5f, (prevPt.y + currPt.y) * 0.5f)
            val dist = hypot(currPt.x - prevPt.x, currPt.y - prevPt.y)
            val steps = ceil(dist / stepDist).toInt().coerceIn(1, 110)
            List(steps) { i ->
                val t = (i + 1).toFloat() / steps
                val u = 1f - t
                PointF(
                    u * u * prevPt.x + 2f * u * t * midCtrl.x + t * t * currPt.x,
                    u * u * prevPt.y + 2f * u * t * midCtrl.y + t * t * currPt.y
                )
            }
        }

        val cappedR = r.coerceAtMost(minOf(w, h) * 0.45f).coerceAtLeast(4f)
        val cappedRSq = cappedR * cappedR
        val cappedRInt = ceil(cappedR).toInt().coerceAtLeast(4)
        val colorTol = (30f + (100f - edgeSensitivity) * 1.25f)
        val featherTol = 18f
        val gradStop = (42f + (100f - edgeSensitivity) * 2.0f)

        val localSide = cappedRInt * 2 + 1
        val localCap = localSide * localSide
        val visited = IntArray(localCap)
        val queue = IntArray(localCap)
        var visitToken = 0

        var minDirtyX = w - 1; var minDirtyY = h - 1; var maxDirtyX = 0; var maxDirtyY = 0
        var activeSampleCol = fallbackSampleColor

        for (cPt in centers) {
            val cx = cPt.x.roundToInt().coerceIn(0, w - 1)
            val cy = cPt.y.roundToInt().coerceIn(0, h - 1)
            val centerIdx = cy * w + cx

            // Update sample color from opaque pixel under center, or keep last/fallback color if gliding over erased BG
            if ((alphaMask[centerIdx].toInt() and 0xFF) > 20) {
                activeSampleCol = originalPixels[centerIdx]
            }
            val tr = (activeSampleCol shr 16) and 0xFF
            val tg = (activeSampleCol shr 8) and 0xFF
            val tb = activeSampleCol and 0xFF

            val x0 = (cx - cappedRInt).coerceIn(0, w - 1)
            val y0 = (cy - cappedRInt).coerceIn(0, h - 1)
            val x1 = (cx + cappedRInt).coerceIn(0, w - 1)
            val y1 = (cy + cappedRInt).coerceIn(0, h - 1)
            val lw = x1 - x0 + 1
            val lh = y1 - y0 + 1
            if (x0 < minDirtyX) minDirtyX = x0; if (y0 < minDirtyY) minDirtyY = y0
            if (x1 > maxDirtyX) maxDirtyX = x1; if (y1 > maxDirtyY) maxDirtyY = y1

            visitToken++
            var head = 0
            var tail = 0
            val startLocal = (cy - y0) * lw + (cx - x0)
            visited[startLocal] = visitToken
            queue[tail++] = startLocal

            while (head < tail) {
                val lIdx = queue[head++]
                val px = x0 + (lIdx % lw)
                val py = y0 + (lIdx / lw)
                val idx = py * w + px

                val op = originalPixels[idx]
                val dr = ((op shr 16) and 0xFF) - tr
                val dg = ((op shr 8) and 0xFF) - tg
                val db = (op and 0xFF) - tb
                val cDist = sqrt(2f * dr * dr + 4f * dg * dg + 3f * db * db) * 0.36f
                val curA = alphaMask[idx].toInt() and 0xFF

                if (cDist <= colorTol) {
                    if (curA > 0) {
                        val radialDist = hypot((px - cx).toFloat(), (py - cy).toFloat())
                        val edgeFalloff = if (radialDist > cappedR * 0.80f) {
                            ((cappedR - radialDist) / (cappedR * 0.20f).coerceAtLeast(1f)).coerceIn(0.35f, 1f)
                        } else 1f
                        val nextA = (curA * (1f - edgeFalloff)).roundToInt().coerceIn(0, 255)
                        alphaMask[idx] = (if (nextA < 18) 0 else nextA).toByte()
                    }

                    // Continue BFS through matching background (even if already erased) until hitting a strong edge
                    if (sobelGrad[idx] <= gradStop) {
                        for (dir in 0 until 4) {
                            val nx = when (dir) { 0 -> px - 1; 1 -> px + 1; else -> px }
                            val ny = when (dir) { 2 -> py - 1; 3 -> py + 1; else -> py }
                            if (nx < x0 || nx > x1 || ny < y0 || ny > y1) continue
                            val ndx = (nx - cx).toFloat(); val ndy = (ny - cy).toFloat()
                            if (ndx * ndx + ndy * ndy > cappedRSq) continue
                            val nlIdx = (ny - y0) * lw + (nx - x0)
                            if (visited[nlIdx] == visitToken) continue
                            visited[nlIdx] = visitToken

                            val nIdx = ny * w + nx
                            val nOp = originalPixels[nIdx]
                            val ndr = ((nOp shr 16) and 0xFF) - tr
                            val ndg = ((nOp shr 8) and 0xFF) - tg
                            val ndb = (nOp and 0xFF) - tb
                            val nDist = sqrt(2f * ndr * ndr + 4f * ndg * ndg + 3f * ndb * ndb) * 0.36f
                            if (nDist <= colorTol && sobelGrad[nIdx] <= gradStop) {
                                queue[tail++] = nlIdx
                            } else if (nDist <= colorTol + featherTol) {
                                val nA = alphaMask[nIdx].toInt() and 0xFF
                                if (nA > 0) {
                                    val soft = ((nDist - colorTol) / featherTol).coerceIn(0.08f, 1f)
                                    alphaMask[nIdx] = (nA * soft).roundToInt().coerceIn(0, 255).toByte()
                                }
                            }
                        }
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

    fun computeSobelGradientMap(pixels: IntArray, w: Int, h: Int): FloatArray {
        val lum = FloatArray(w * h)
        for (i in pixels.indices) {
            val p = pixels[i]
            lum[i] = 0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)
        }
        val grad = FloatArray(w * h)
        for (y in 1 until h - 1) {
            val ym = (y - 1) * w; val y0 = y * w; val yp = (y + 1) * w
            for (x in 1 until w - 1) {
                val gx = (lum[ym + x + 1] + 2f * lum[y0 + x + 1] + lum[yp + x + 1]) -
                    (lum[ym + x - 1] + 2f * lum[y0 + x - 1] + lum[yp + x - 1])
                val gy = (lum[yp + x - 1] + 2f * lum[yp + x] + lum[yp + x + 1]) -
                    (lum[ym + x - 1] + 2f * lum[ym + x] + lum[ym + x + 1])
                grad[y0 + x] = hypot(gx, gy) * 0.25f
            }
        }
        return grad
    }

    /**
     * Mode 2: Auto-Color Scanline BFS Flood-Fill (contiguous) or Global color match + 1-2px feather.
     */
    suspend fun applyAutoColorFloodFill(
        originalPixels: IntArray,
        alphaMask: ByteArray,
        w: Int,
        h: Int,
        seedX: Int,
        seedY: Int,
        threshold: Float, // 0..100
        contiguous: Boolean
    ): ByteArray = withContext(Dispatchers.Default) {
        val nextMask = alphaMask.copyOf()
        val sx = seedX.coerceIn(0, w - 1)
        val sy = seedY.coerceIn(0, h - 1)
        val seedCol = originalPixels[sy * w + sx]
        val sr = (seedCol shr 16) and 0xFF
        val sg = (seedCol shr 8) and 0xFF
        val sb = seedCol and 0xFF

        fun rgbToLab(r: Int, g: Int, b: Int, out: FloatArray) {
            fun lin(c: Int): Float {
                val v = c / 255f
                return if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
            }
            val rl = lin(r); val gl = lin(g); val bl = lin(b)
            val x = (rl * 0.4124f + gl * 0.3576f + bl * 0.1805f) / 0.95047f
            val y = (rl * 0.2126f + gl * 0.7152f + bl * 0.0722f)
            val z = (rl * 0.0193f + gl * 0.1192f + bl * 0.9505f) / 1.08883f
            fun f(t: Float) = if (t > 0.008856f) t.pow(1f / 3f) else (7.787f * t + 16f / 116f)
            val fx = f(x); val fy = f(y); val fz = f(z)
            out[0] = 116f * fy - 16f
            out[1] = 500f * (fx - fy)
            out[2] = 200f * (fy - fz)
        }
        val seedLab = FloatArray(3).also { rgbToLab(sr, sg, sb, it) }
        val tmpLab = FloatArray(3)
        val maxDist = (threshold.coerceIn(1f, 100f) * 1.45f)
        val featherZone = 14f

        fun colorDistNorm(px: Int): Float {
            rgbToLab((px shr 16) and 0xFF, (px shr 8) and 0xFF, px and 0xFF, tmpLab)
            val dl = tmpLab[0] - seedLab[0]
            val da = tmpLab[1] - seedLab[1]
            val db = tmpLab[2] - seedLab[2]
            return sqrt(dl * dl + da * da + db * db)
        }

        if (!contiguous) {
            for (i in originalPixels.indices) {
                val curA = nextMask[i].toInt() and 0xFF
                if (curA == 0) continue
                val d = colorDistNorm(originalPixels[i])
                if (d <= maxDist) {
                    nextMask[i] = 0
                } else if (d <= maxDist + featherZone) {
                    val f = ((d - maxDist) / featherZone).coerceIn(0f, 1f)
                    nextMask[i] = (curA * f).roundToInt().coerceIn(0, 255).toByte()
                }
            }
            return@withContext nextMask
        }

        // Fast allocation-free BFS flood fill
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0
        val startIdx = sy * w + sx
        visited[startIdx] = true
        queue[tail++] = startIdx

        while (head < tail) {
            val idx = queue[head++]
            val x = idx % w
            val y = idx / w
            val d = colorDistNorm(originalPixels[idx])
            if (d <= maxDist) {
                nextMask[idx] = 0
                for (dir in 0 until 4) {
                    val nx = when (dir) { 0 -> x - 1; 1 -> x + 1; else -> x }
                    val ny = when (dir) { 2 -> y - 1; 3 -> y + 1; else -> y }
                    if (nx < 0 || nx >= w || ny < 0 || ny >= h) continue
                    val n = ny * w + nx
                    if (!visited[n]) {
                        visited[n] = true
                        val nd = colorDistNorm(originalPixels[n])
                        if (nd <= maxDist) {
                            queue[tail++] = n
                        } else if (nd <= maxDist + featherZone) {
                            val curA = nextMask[n].toInt() and 0xFF
                            val f = ((nd - maxDist) / featherZone).coerceIn(0f, 1f)
                            nextMask[n] = (curA * f).roundToInt().coerceIn(0, 255).toByte()
                        }
                    }
                }
            }
        }
        nextMask
    }

    data class OfflineSegmentationResult(
        val alphaMask: ByteArray,
        val usedMlKit: Boolean
    )

    /**
     * Mode 1: AI-Auto 1-Tap Offline Background Removal
     * Uses offline ML Kit Selfie Segmentation first; if no person foreground detected,
     * falls back cleanly to OpenCV GrabCut center foreground extraction + soft edge alpha matting.
     */
    suspend fun runOfflineAiAutoSegmentation(
        originalBitmap: Bitmap,
        edgeSoftness: Float = 35f // 0..100
    ): ByteArray = runOfflineAiAutoSegmentationDetailed(originalBitmap, edgeSoftness).alphaMask

    suspend fun runOfflineAiAutoSegmentationDetailed(
        originalBitmap: Bitmap,
        edgeSoftness: Float = 35f // 0..100
    ): OfflineSegmentationResult = withContext(Dispatchers.Default) {
        val maxSegDim = 1280
        if (originalBitmap.width > maxSegDim || originalBitmap.height > maxSegDim) {
            val sc = maxSegDim.toFloat() / maxOf(originalBitmap.width, originalBitmap.height).coerceAtLeast(1)
            val sw = (originalBitmap.width * sc).roundToInt().coerceAtLeast(32)
            val sh = (originalBitmap.height * sc).roundToInt().coerceAtLeast(32)
            val scaled = Bitmap.createScaledBitmap(originalBitmap, sw, sh, true)
            val smallRes = try {
                runOfflineAiAutoSegmentationDetailed(scaled, edgeSoftness)
            } finally {
                if (scaled !== originalBitmap && !scaled.isRecycled) scaled.recycle()
            }
            val smallMask = smallRes.alphaMask
            val ow = originalBitmap.width
            val oh = originalBitmap.height
            val outMask = ByteArray(ow * oh)
            val scaleX = (sw - 1).coerceAtLeast(0).toFloat() / (ow - 1).coerceAtLeast(1).toFloat()
            val scaleY = (sh - 1).coerceAtLeast(0).toFloat() / (oh - 1).coerceAtLeast(1).toFloat()
            for (y in 0 until oh) {
                val fy = y * scaleY
                val y0 = fy.toInt().coerceIn(0, sh - 1)
                val y1 = (y0 + 1).coerceAtMost(sh - 1)
                val dy = fy - y0
                val row0 = y0 * sw
                val row1 = y1 * sw
                val dstRow = y * ow
                for (x in 0 until ow) {
                    val fx = x * scaleX
                    val x0 = fx.toInt().coerceIn(0, sw - 1)
                    val x1 = (x0 + 1).coerceAtMost(sw - 1)
                    val dx = fx - x0
                    val v00 = smallMask[row0 + x0].toInt() and 0xFF
                    val v10 = smallMask[row0 + x1].toInt() and 0xFF
                    val v01 = smallMask[row1 + x0].toInt() and 0xFF
                    val v11 = smallMask[row1 + x1].toInt() and 0xFF
                    val top = v00 + (v10 - v00) * dx
                    val bot = v01 + (v11 - v01) * dx
                    outMask[dstRow + x] = (top + (bot - top) * dy).roundToInt().coerceIn(0, 255).toByte()
                }
            }
            return@withContext OfflineSegmentationResult(outMask, smallRes.usedMlKit)
        }

        val safeBitmap = BitmapUtils.ensureSoftwareArgb8888(originalBitmap)
        val w = safeBitmap.width.coerceAtLeast(1)
        val h = safeBitmap.height.coerceAtLeast(1)
        val count = w * h
        val alphaMask = ByteArray(count)
        val origPixels = IntArray(count)
        safeBitmap.getPixels(origPixels, 0, w, 0, 0, w, h)

        val mlConfidence = runCatching { runMlKitSelfieMask(safeBitmap) }.getOrNull()
        val mlForegroundCount = mlConfidence?.count { it > 0.45f } ?: 0
        val usedMlKit = mlConfidence != null && mlForegroundCount > (count * 0.02f)

        // Stage 1: Build high-precision base probability map via ML Kit + OpenCV GrabCut Trimap Refinement
        var refinedProb = FloatArray(count)
        if (usedMlKit && mlConfidence != null) {
            if (LumaLabApplication.isOpenCvReady && minOf(w, h) >= 32) {
                val maxWork = 512f
                val sc = minOf(1f, maxWork / maxOf(w, h).coerceAtLeast(1))
                val sw = (w * sc).roundToInt().coerceAtLeast(32)
                val sh = (h * sc).roundToInt().coerceAtLeast(32)
                val small = if (sw == w && sh == h) safeBitmap else Bitmap.createScaledBitmap(safeBitmap, sw, sh, true)
                val rgba = Mat(); val rgb = Mat(); val gcMask = Mat(sh, sw, CvType.CV_8UC1)
                val bgdModel = Mat(); val fgdModel = Mat()
                try {
                    Utils.bitmapToMat(small, rgba)
                    Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
                    val trimap = ByteArray(sw * sh)
                    var fgCount = 0; var bgCount = 0
                    for (sy in 0 until sh) {
                        val oy = (sy * h / sh).coerceIn(0, h - 1)
                        val oRow = oy * w; val sRow = sy * sw
                        for (sx in 0 until sw) {
                            val ox = (sx * w / sw).coerceIn(0, w - 1)
                            val p = mlConfidence[oRow + ox]
                            val cls = when {
                                p >= 0.90f -> { fgCount++; Imgproc.GC_FGD.toByte() }
                                p <= 0.06f -> { bgCount++; Imgproc.GC_BGD.toByte() }
                                p >= 0.48f -> Imgproc.GC_PR_FGD.toByte()
                                else -> Imgproc.GC_PR_BGD.toByte()
                            }
                            trimap[sRow + sx] = cls
                        }
                    }
                    if (fgCount > 25 && bgCount > 25) {
                        gcMask.put(0, 0, trimap)
                        Imgproc.grabCut(rgb, gcMask, CvRect(0, 0, sw, sh), bgdModel, fgdModel, 4, Imgproc.GC_INIT_WITH_MASK)
                        val outGc = ByteArray(sw * sh)
                        gcMask.get(0, 0, outGc)
                        val gcFloatSmall = FloatArray(sw * sh) { i ->
                            val v = outGc[i].toInt()
                            if (v == Imgproc.GC_FGD || v == Imgproc.GC_PR_FGD) 1f else 0f
                        }
                        // Bilinearly upsample GrabCut mask and fuse with ML Kit in boundary band
                        val gcUp = bilinearUpsampleFloat(gcFloatSmall, sw, sh, w, h)
                        for (i in 0 until count) {
                            val ml = mlConfidence[i]
                            refinedProb[i] = when {
                                ml >= 0.94f -> 1f
                                ml <= 0.04f -> 0f
                                else -> (gcUp[i] * 0.72f + ml * 0.28f).coerceIn(0f, 1f)
                            }
                        }
                    } else {
                        System.arraycopy(mlConfidence, 0, refinedProb, 0, count)
                    }
                } catch (_: Throwable) {
                    System.arraycopy(mlConfidence, 0, refinedProb, 0, count)
                } finally {
                    if (small !== safeBitmap && !small.isRecycled) small.recycle()
                    rgba.release(); rgb.release(); gcMask.release(); bgdModel.release(); fgdModel.release()
                }
            } else {
                System.arraycopy(mlConfidence, 0, refinedProb, 0, count)
            }
        } else if (LumaLabApplication.isOpenCvReady && minOf(w, h) >= 32) {
            // Non-person object fallback: Border-seeded GrabCut (5 iterations)
            val maxWork = 540f
            val sc = minOf(1f, maxWork / maxOf(w, h).coerceAtLeast(1))
            val sw = (w * sc).roundToInt().coerceAtLeast(32)
            val sh = (h * sc).roundToInt().coerceAtLeast(32)
            val small = if (sw == w && sh == h) safeBitmap else Bitmap.createScaledBitmap(safeBitmap, sw, sh, true)
            val rgba = Mat(); val rgb = Mat(); val gcMask = Mat(sh, sw, CvType.CV_8UC1)
            val bgdModel = Mat(); val fgdModel = Mat()
            try {
                Utils.bitmapToMat(small, rgba)
                Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
                val borderX = (sw * 0.05f).roundToInt().coerceAtLeast(2)
                val borderY = (sh * 0.05f).roundToInt().coerceAtLeast(2)
                val smallPx = IntArray(sw * sh)
                small.getPixels(smallPx, 0, sw, 0, 0, sw, sh)
                var bgR = 0L; var bgG = 0L; var bgB = 0L; var bgN = 0L
                for (x in 0 until sw) {
                    val pTop = smallPx[x]; val pBot = smallPx[(sh - 1) * sw + x]
                    bgR += ((pTop shr 16) and 0xFF) + ((pBot shr 16) and 0xFF)
                    bgG += ((pTop shr 8) and 0xFF) + ((pBot shr 8) and 0xFF)
                    bgB += (pTop and 0xFF) + (pBot and 0xFF)
                    bgN += 2
                }
                val avgR = (bgR / bgN.coerceAtLeast(1)).toInt()
                val avgG = (bgG / bgN.coerceAtLeast(1)).toInt()
                val avgB = (bgB / bgN.coerceAtLeast(1)).toInt()
                val seedMask = ByteArray(sw * sh)
                var fgSeeds = 0; var bgSeeds = 0
                for (sy in 0 until sh) {
                    val inCoreY = sy in (sh / 4)..(sh * 3 / 4)
                    val isEdgeY = sy < borderY || sy >= sh - borderY
                    for (sx in 0 until sw) {
                        val idx = sy * sw + sx
                        val p = smallPx[idx]
                        val dist = kotlin.math.abs(((p shr 16) and 0xFF) - avgR) +
                            kotlin.math.abs(((p shr 8) and 0xFF) - avgG) +
                            kotlin.math.abs((p and 0xFF) - avgB)
                        val isEdge = isEdgeY || sx < borderX || sx >= sw - borderX
                        val cls = when {
                            isEdge && dist < 85 -> { bgSeeds++; Imgproc.GC_BGD.toByte() }
                            isEdge -> { bgSeeds++; Imgproc.GC_PR_BGD.toByte() }
                            inCoreY && sx in (sw / 4)..(sw * 3 / 4) && dist > 65 -> { fgSeeds++; Imgproc.GC_PR_FGD.toByte() }
                            dist < 38 -> Imgproc.GC_PR_BGD.toByte()
                            else -> Imgproc.GC_PR_FGD.toByte()
                        }
                        seedMask[idx] = cls
                    }
                }
                val rect = CvRect(borderX, borderY, (sw - borderX * 2).coerceAtLeast(16), (sh - borderY * 2).coerceAtLeast(16))
                if (fgSeeds > 40 && bgSeeds > 40) {
                    gcMask.put(0, 0, seedMask)
                    Imgproc.grabCut(rgb, gcMask, rect, bgdModel, fgdModel, 4, Imgproc.GC_INIT_WITH_MASK)
                } else {
                    Imgproc.grabCut(rgb, gcMask, rect, bgdModel, fgdModel, 5, Imgproc.GC_INIT_WITH_RECT)
                }
                val outGc = ByteArray(sw * sh)
                gcMask.get(0, 0, outGc)
                val gcFloatSmall = FloatArray(sw * sh) { i ->
                    val v = outGc[i].toInt()
                    if (v == Imgproc.GC_FGD || v == Imgproc.GC_PR_FGD) 1f else 0f
                }
                refinedProb = bilinearUpsampleFloat(gcFloatSmall, sw, sh, w, h)
            } catch (_: Throwable) {
                for (i in 0 until count) refinedProb[i] = (((origPixels[i] ushr 24) and 0xFF) / 255f)
            } finally {
                if (small !== safeBitmap && !small.isRecycled) small.recycle()
                rgba.release(); rgb.release(); gcMask.release(); bgdModel.release(); fgdModel.release()
            }
        } else {
            for (i in 0 until count) refinedProb[i] = (((origPixels[i] ushr 24) and 0xFF) / 255f)
        }

        // Stage 2: 3-Channel RGB Guided Image Filter (aligns alpha to exact hair/turban/beard edges)
        val guideRadius = (maxOf(w, h) / 110).coerceIn(5, 14)
        val guided = try {
            refineAlphaWithRgbGuidedFilter(origPixels, refinedProb, w, h, radius = guideRadius, eps = 0.0012f)
        } catch (_: OutOfMemoryError) {
            System.gc()
            refinedProb
        } catch (_: Throwable) {
            refinedProb
        }

        // Stage 3: Tight Alpha S-Curve (crisp hair strands, zero hazy background dust)
        val softBand = (0.14f + (edgeSoftness.coerceIn(0f, 100f) / 100f) * 0.24f)
        val lowCut = (0.5f - softBand).coerceIn(0.12f, 0.45f)
        val highCut = (0.5f + softBand).coerceIn(0.55f, 0.88f)
        val span = (highCut - lowCut).coerceAtLeast(0.08f)

        for (i in 0 until count) {
            val origA = (origPixels[i] ushr 24) and 0xFF
            val baseP = refinedProb[i]
            val gVal = when {
                baseP >= 0.96f -> 1f
                baseP <= 0.03f -> 0f
                else -> guided[i].coerceIn(0f, 1f)
            }
            val t = ((gVal - lowCut) / span).coerceIn(0f, 1f)
            val smooth = t * t * (3f - 2f * t)
            var a = (smooth * 255f).roundToInt()
            if (a < 18) a = 0 else if (a > 242) a = 255
            alphaMask[i] = minOf(origA, a).coerceIn(0, 255).toByte()
        }

        // Stage 3.5: Morphological close to heal tiny internal subject pinholes
        if (LumaLabApplication.isOpenCvReady && minOf(w, h) >= 32) {
            runCatching {
                val m = Mat(h, w, CvType.CV_8UC1)
                val closed = Mat()
                val k = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))
                try {
                    m.put(0, 0, alphaMask)
                    Imgproc.morphologyEx(m, closed, Imgproc.MORPH_CLOSE, k)
                    closed.get(0, 0, alphaMask)
                } finally {
                    m.release(); closed.release(); k.release()
                }
            }
        }

        // Stage 4: Remove tiny disconnected stray background specks (< 1.2% of main subject)
        removeTinyDisconnectedSpecks(alphaMask, w, h)

        if (safeBitmap !== originalBitmap && !safeBitmap.isRecycled) safeBitmap.recycle()
        OfflineSegmentationResult(alphaMask, usedMlKit)
    }

    private fun bilinearUpsampleFloat(src: FloatArray, sw: Int, sh: Int, dw: Int, dh: Int): FloatArray {
        if (sw == dw && sh == dh) return src
        val out = FloatArray(dw * dh)
        val scaleX = (sw - 1).coerceAtLeast(0).toFloat() / (dw - 1).coerceAtLeast(1).toFloat()
        val scaleY = (sh - 1).coerceAtLeast(0).toFloat() / (dh - 1).coerceAtLeast(1).toFloat()
        for (y in 0 until dh) {
            val fy = y * scaleY
            val y0 = fy.toInt().coerceIn(0, sh - 1)
            val y1 = (y0 + 1).coerceAtMost(sh - 1)
            val wy = fy - y0
            val r0 = y0 * sw; val r1 = y1 * sw; val oRow = y * dw
            for (x in 0 until dw) {
                val fx = x * scaleX
                val x0 = fx.toInt().coerceIn(0, sw - 1)
                val x1 = (x0 + 1).coerceAtMost(sw - 1)
                val wx = fx - x0
                out[oRow + x] = (src[r0 + x0] * (1f - wx) + src[r0 + x1] * wx) * (1f - wy) +
                    (src[r1 + x0] * (1f - wx) + src[r1 + x1] * wx) * wy
            }
        }
        return out
    }

    /** Runs independent Box-Guided filtering across R, G, B guides and averages for strong color-edge adherence. */
    fun refineAlphaWithRgbGuidedFilter(
        origPixels: IntArray,
        probMask: FloatArray,
        w: Int,
        h: Int,
        radius: Int,
        eps: Float
    ): FloatArray {
        val maxGuideDim = 480
        if (w > maxGuideDim || h > maxGuideDim) {
            val sc = maxGuideDim.toFloat() / maxOf(w, h).coerceAtLeast(1)
            val sw = (w * sc).roundToInt().coerceAtLeast(32)
            val sh = (h * sc).roundToInt().coerceAtLeast(32)
            val smallPx = IntArray(sw * sh)
            val smallP = FloatArray(sw * sh)
            for (sy in 0 until sh) {
                val oy = (sy * h / sh).coerceIn(0, h - 1)
                val oRow = oy * w
                val sRow = sy * sw
                for (sx in 0 until sw) {
                    val ox = (sx * w / sw).coerceIn(0, w - 1)
                    smallPx[sRow + sx] = origPixels[oRow + ox]
                    smallP[sRow + sx] = probMask[oRow + ox]
                }
            }
            val smallR = (radius * sc).roundToInt().coerceIn(2, 12)
            val smallOut = refineAlphaWithRgbGuidedFilter(smallPx, smallP, sw, sh, smallR, eps)
            return bilinearUpsampleFloat(smallOut, sw, sh, w, h)
        }

        val count = w * h
        if (count <= 0) return probMask
        fun boxMean(src: FloatArray, r: Int): FloatArray {
            val horiz = FloatArray(count)
            val dst = FloatArray(count)
            for (y in 0 until h) {
                val row = y * w
                var sum = 0f; var cnt = 0
                for (x in 0..minOf(r, w - 1)) { sum += src[row + x]; cnt++ }
                for (x in 0 until w) {
                    horiz[row + x] = sum / cnt.coerceAtLeast(1)
                    val addX = x + r + 1; val remX = x - r
                    if (addX < w) { sum += src[row + addX]; cnt++ }
                    if (remX >= 0) { sum -= src[row + remX]; cnt-- }
                }
            }
            for (x in 0 until w) {
                var sum = 0f; var cnt = 0
                for (y in 0..minOf(r, h - 1)) { sum += horiz[y * w + x]; cnt++ }
                for (y in 0 until h) {
                    dst[y * w + x] = sum / cnt.coerceAtLeast(1)
                    val addY = y + r + 1; val remY = y - r
                    if (addY < h) { sum += horiz[addY * w + x]; cnt++ }
                    if (remY >= 0) { sum -= horiz[remY * w + x]; cnt-- }
                }
            }
            return dst
        }

        val meanP = boxMean(probMask, radius)
        val accum = FloatArray(count)
        for (ch in 0..2) {
            val guide = FloatArray(count) { i ->
                val px = origPixels[i]
                when (ch) {
                    0 -> ((px shr 16) and 0xFF) / 255f
                    1 -> ((px shr 8) and 0xFF) / 255f
                    else -> (px and 0xFF) / 255f
                }
            }
            val meanI = boxMean(guide, radius)
            val prodIP = FloatArray(count) { guide[it] * probMask[it] }
            val prodII = FloatArray(count) { guide[it] * guide[it] }
            val meanIP = boxMean(prodIP, radius)
            val meanII = boxMean(prodII, radius)
            val aArr = FloatArray(count)
            val bArr = FloatArray(count)
            for (i in 0 until count) {
                val covIP = meanIP[i] - meanI[i] * meanP[i]
                val varI = (meanII[i] - meanI[i] * meanI[i]).coerceAtLeast(0f)
                val a = covIP / (varI + eps)
                aArr[i] = a
                bArr[i] = meanP[i] - a * meanI[i]
            }
            val meanA = boxMean(aArr, radius)
            val meanB = boxMean(bArr, radius)
            for (i in 0 until count) {
                accum[i] += (meanA[i] * guide[i] + meanB[i]).coerceIn(0f, 1f)
            }
        }
        return FloatArray(count) { i -> (accum[i] / 3f).coerceIn(0f, 1f) }
    }

    private fun removeTinyDisconnectedSpecks(alphaMask: ByteArray, w: Int, h: Int) {
        val count = w * h
        val labels = IntArray(count)
        val queue = IntArray(count)
        val areas = ArrayList<Int>()
        areas.add(0) // label 0 unused
        var curLabel = 0
        var maxArea = 0

        for (i in 0 until count) {
            if (labels[i] != 0 || (alphaMask[i].toInt() and 0xFF) < 64) continue
            curLabel++
            var head = 0; var tail = 0
            labels[i] = curLabel
            queue[tail++] = i
            while (head < tail) {
                val idx = queue[head++]
                val x = idx % w; val y = idx / w
                if (x > 0 && labels[idx - 1] == 0 && (alphaMask[idx - 1].toInt() and 0xFF) >= 64) {
                    labels[idx - 1] = curLabel; queue[tail++] = idx - 1
                }
                if (x + 1 < w && labels[idx + 1] == 0 && (alphaMask[idx + 1].toInt() and 0xFF) >= 64) {
                    labels[idx + 1] = curLabel; queue[tail++] = idx + 1
                }
                if (y > 0 && labels[idx - w] == 0 && (alphaMask[idx - w].toInt() and 0xFF) >= 64) {
                    labels[idx - w] = curLabel; queue[tail++] = idx - w
                }
                if (y + 1 < h && labels[idx + w] == 0 && (alphaMask[idx + w].toInt() and 0xFF) >= 64) {
                    labels[idx + w] = curLabel; queue[tail++] = idx + w
                }
            }
            areas.add(tail)
            if (tail > maxArea) maxArea = tail
        }
        if (maxArea <= 0 || curLabel <= 1) return
        val minKeep = (maxArea * 0.012f).roundToInt().coerceAtLeast(36)
        for (i in 0 until count) {
            val lbl = labels[i]
            if (lbl > 0 && areas[lbl] < minKeep) {
                alphaMask[i] = 0
            }
        }
    }

    private fun refineAlphaWithGuidedFilter(
        origPixels: IntArray,
        probMask: FloatArray,
        w: Int,
        h: Int,
        radius: Int = 6,
        eps: Float = 0.002f
    ): FloatArray {
        val count = w * h
        if (count <= 0) return probMask
        val guide = FloatArray(count)
        for (i in 0 until count) {
            val px = origPixels[i]
            guide[i] = (0.299f * ((px shr 16) and 0xFF) + 0.587f * ((px shr 8) and 0xFF) + 0.114f * (px and 0xFF)) / 255f
        }
        fun boxMean(src: FloatArray, r: Int): FloatArray {
            val horiz = FloatArray(count)
            val dst = FloatArray(count)
            for (y in 0 until h) {
                val row = y * w
                var sum = 0f
                var cnt = 0
                for (x in 0..minOf(r, w - 1)) { sum += src[row + x]; cnt++ }
                for (x in 0 until w) {
                    horiz[row + x] = sum / cnt.coerceAtLeast(1)
                    val addX = x + r + 1
                    val remX = x - r
                    if (addX < w) { sum += src[row + addX]; cnt++ }
                    if (remX >= 0) { sum -= src[row + remX]; cnt-- }
                }
            }
            for (x in 0 until w) {
                var sum = 0f
                var cnt = 0
                for (y in 0..minOf(r, h - 1)) { sum += horiz[y * w + x]; cnt++ }
                for (y in 0 until h) {
                    dst[y * w + x] = sum / cnt.coerceAtLeast(1)
                    val addY = y + r + 1
                    val remY = y - r
                    if (addY < h) { sum += horiz[addY * w + x]; cnt++ }
                    if (remY >= 0) { sum -= horiz[remY * w + x]; cnt-- }
                }
            }
            return dst
        }

        val meanI = boxMean(guide, radius)
        val meanP = boxMean(probMask, radius)
        val prodIP = FloatArray(count) { guide[it] * probMask[it] }
        val prodII = FloatArray(count) { guide[it] * guide[it] }
        val meanIP = boxMean(prodIP, radius)
        val meanII = boxMean(prodII, radius)
        val aArr = FloatArray(count)
        val bArr = FloatArray(count)
        for (i in 0 until count) {
            val covIP = meanIP[i] - meanI[i] * meanP[i]
            val varI = (meanII[i] - meanI[i] * meanI[i]).coerceAtLeast(0f)
            val a = covIP / (varI + eps)
            aArr[i] = a
            bArr[i] = meanP[i] - a * meanI[i]
        }
        val meanA = boxMean(aArr, radius)
        val meanB = boxMean(bArr, radius)
        return FloatArray(count) { i -> (meanA[i] * guide[i] + meanB[i]).coerceIn(0f, 1f) }
    }

    private suspend fun runMlKitSelfieMask(bmp: Bitmap): FloatArray? = suspendCancellableCoroutine { cont ->
        try {
            val opts = SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                .build()
            val segmenter = Segmentation.getClient(opts)
            val inputImage = InputImage.fromBitmap(bmp, 0)
            segmenter.process(inputImage)
                .addOnSuccessListener { mask ->
                    try {
                        val mw = mask.width.coerceAtLeast(1)
                        val mh = mask.height.coerceAtLeast(1)
                        val buf = mask.buffer
                        buf.rewind()
                        val raw = FloatArray(mw * mh)
                        for (i in raw.indices) raw[i] = buf.float
                        segmenter.close()
                        if (mw == bmp.width && mh == bmp.height) {
                            if (cont.isActive) cont.resume(raw)
                        } else {
                            // Smooth bilinear upsampling so hair edges are never stair-stepped
                            val out = FloatArray(bmp.width * bmp.height)
                            val bw = bmp.width.coerceAtLeast(1)
                            val bh = bmp.height.coerceAtLeast(1)
                            val scaleX = (mw - 1).coerceAtLeast(0).toFloat() / (bw - 1).coerceAtLeast(1).toFloat()
                            val scaleY = (mh - 1).coerceAtLeast(0).toFloat() / (bh - 1).coerceAtLeast(1).toFloat()
                            for (y in 0 until bh) {
                                val fy = y * scaleY
                                val y0 = fy.toInt().coerceIn(0, mh - 1)
                                val y1 = (y0 + 1).coerceAtMost(mh - 1)
                                val wy = fy - y0
                                val row0 = y0 * mw; val row1 = y1 * mw
                                val outRow = y * bw
                                for (x in 0 until bw) {
                                    val fx = x * scaleX
                                    val x0 = fx.toInt().coerceIn(0, mw - 1)
                                    val x1 = (x0 + 1).coerceAtMost(mw - 1)
                                    val wx = fx - x0
                                    val v00 = raw[row0 + x0]; val v10 = raw[row0 + x1]
                                    val v01 = raw[row1 + x0]; val v11 = raw[row1 + x1]
                                    out[outRow + x] = (v00 * (1f - wx) + v10 * wx) * (1f - wy) +
                                        (v01 * (1f - wx) + v11 * wx) * wy
                                }
                            }
                            if (cont.isActive) cont.resume(out)
                        }
                    } catch (_: Throwable) {
                        runCatching { segmenter.close() }
                        if (cont.isActive) cont.resume(null)
                    }
                }
                .addOnFailureListener {
                    runCatching { segmenter.close() }
                    if (cont.isActive) cont.resume(null)
                }
        } catch (_: Throwable) {
            if (cont.isActive) cont.resume(null)
        }
    }

    /**
     * Lasso / Shape Selection Erase (Inside or Outside) operating on alphaMask.
     */
    fun applySelectionEraseToMask(
        originalPixels: IntArray,
        alphaMask: ByteArray,
        w: Int,
        h: Int,
        selectionPath: Path,
        eraseInside: Boolean
    ): ByteArray {
        val maskBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(maskBmp)
        c.drawColor(Color.BLACK)
        c.drawPath(selectionPath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        })
        val selPx = IntArray(w * h)
        maskBmp.getPixels(selPx, 0, w, 0, 0, w, h)
        maskBmp.recycle()

        val next = alphaMask.copyOf()
        for (i in next.indices) {
            val inside = ((selPx[i] shr 16) and 0xFF) > 127
            val shouldErase = if (eraseInside) inside else !inside
            if (shouldErase) {
                next[i] = 0
            }
        }
        return next
    }

    fun buildBitmapFromMask(originalPixels: IntArray, alphaMask: ByteArray, w: Int, h: Int): Bitmap {
        val px = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                val a = alphaMask[i].toInt() and 0xFF
                if (a == 0) {
                    px[i] = 0
                } else if (a >= 245) {
                    px[i] = (a shl 24) or (originalPixels[i] and 0x00FFFFFF)
                } else {
                    // Edge Color Decontamination: replace background-bleed RGB on semi-transparent fringe with nearest solid foreground color
                    var sr = 0; var sg = 0; var sb = 0; var sc = 0
                    val y0 = (y - 2).coerceAtLeast(0); val y1 = (y + 2).coerceAtMost(h - 1)
                    val x0 = (x - 2).coerceAtLeast(0); val x1 = (x + 2).coerceAtMost(w - 1)
                    for (ny in y0..y1) {
                        val nRow = ny * w
                        for (nx in x0..x1) {
                            val ni = nRow + nx
                            if ((alphaMask[ni].toInt() and 0xFF) >= 240) {
                                val op = originalPixels[ni]
                                sr += (op shr 16) and 0xFF
                                sg += (op shr 8) and 0xFF
                                sb += op and 0xFF
                                sc++
                            }
                        }
                    }
                    if (sc > 0) {
                        val fr = sr / sc; val fg = sg / sc; val fb = sb / sc
                        val op = originalPixels[i]
                        val blend = (1f - (a / 245f)).coerceIn(0.25f, 0.85f)
                        val rr = (((op shr 16) and 0xFF) * (1f - blend) + fr * blend).roundToInt().coerceIn(0, 255)
                        val gg = (((op shr 8) and 0xFF) * (1f - blend) + fg * blend).roundToInt().coerceIn(0, 255)
                        val bb = ((op and 0xFF) * (1f - blend) + fb * blend).roundToInt().coerceIn(0, 255)
                        px[i] = (a shl 24) or (rr shl 16) or (gg shl 8) or bb
                    } else {
                        px[i] = (a shl 24) or (originalPixels[i] and 0x00FFFFFF)
                    }
                }
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Final Edge Smoothing Polish (level 0..5):
     * 0 = Crisp original cutout
     * 1..5 = Progressive sub-pixel alpha contraction (0.5px..2.5px) + Gaussian alpha feathering
     * to strip background color halos cleanly before returning to canvas.
     */
    fun applyFinalSmoothEdges(
        originalPixels: IntArray,
        alphaMask: ByteArray,
        w: Int,
        h: Int,
        level: Int
    ): Bitmap {
        val lvl = level.coerceIn(0, 5)
        if (lvl == 0) return buildBitmapFromMask(originalPixels, alphaMask, w, h)

        val outMask = alphaMask.copyOf()
        var usedOpenCv = false
        if (LumaLabApplication.isOpenCvReady && minOf(w, h) >= 16) {
            val mat = Mat(h, w, CvType.CV_8UC1)
            val eroded = Mat()
            val feathered = Mat()
            // Progressive contraction radius (1..5 -> 3px..11px ellipse) + smooth Gaussian feather
            val erodeK = (lvl * 2 + 1).toDouble()
            val blurK = (lvl * 2 + 1).toDouble()
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(erodeK, erodeK))
            try {
                mat.put(0, 0, alphaMask)
                Imgproc.erode(mat, eroded, kernel)
                // Blend original & eroded progressively so level 1 is subtle and level 5 trims halos cleanly
                val erodeWeight = (0.35 + lvl * 0.13).coerceIn(0.35, 1.0)
                Core.addWeighted(mat, 1.0 - erodeWeight, eroded, erodeWeight, 0.0, feathered)
                Imgproc.GaussianBlur(feathered, feathered, Size(blurK, blurK), 0.0)
                feathered.get(0, 0, outMask)
                // Preserve crisp interior & remove faint edge haze
                for (i in outMask.indices) {
                    val origA = alphaMask[i].toInt() and 0xFF
                    if (origA == 0) {
                        outMask[i] = 0
                    } else {
                        val v = outMask[i].toInt() and 0xFF
                        outMask[i] = (if (v < 16) 0 else minOf(origA, v)).toByte()
                    }
                }
                usedOpenCv = true
            } catch (_: Throwable) {
                usedOpenCv = false
            } finally {
                mat.release(); eroded.release(); feathered.release(); kernel.release()
            }
        }
        if (!usedOpenCv) {
            // Pure-Kotlin progressive erosion + feather fallback
            var cur = alphaMask.copyOf()
            var tmp = ByteArray(w * h)
            repeat(lvl) {
                for (y in 1 until h - 1) {
                    val row = y * w
                    for (x in 1 until w - 1) {
                        val cVal = cur[row + x].toInt() and 0xFF
                        val minN = minOf(
                            cVal,
                            cur[row + x - 1].toInt() and 0xFF,
                            cur[row + x + 1].toInt() and 0xFF,
                            cur[row - w + x].toInt() and 0xFF,
                            cur[row + w + x].toInt() and 0xFF
                        )
                        tmp[row + x] = ((cVal * 3 + minN * 5) / 8).coerceIn(0, 255).toByte()
                    }
                }
                val swap = cur; cur = tmp; tmp = swap
            }
            System.arraycopy(cur, 0, outMask, 0, outMask.size)
        }
        return buildBitmapFromMask(originalPixels, outMask, w, h)
    }

    fun compressMask(mask: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_SPEED)
        deflater.setInput(mask)
        deflater.finish()
        val out = ByteArrayOutputStream((mask.size / 6).coerceAtLeast(1024))
        val buf = ByteArray(4096)
        while (!deflater.finished()) {
            val count = deflater.deflate(buf)
            out.write(buf, 0, count)
        }
        deflater.end()
        return out.toByteArray()
    }

    fun decompressMask(compressed: ByteArray, expectedSize: Int): ByteArray {
        val inflater = Inflater()
        inflater.setInput(compressed)
        val out = ByteArray(expectedSize)
        var offset = 0
        while (!inflater.finished() && offset < expectedSize) {
            val read = inflater.inflate(out, offset, expectedSize - offset)
            if (read == 0) break
            offset += read
        }
        inflater.end()
        return out
    }

    /**
     * Legacy brush helper kept for compatibility if needed.
     */
    fun applyBrushStroke(
        workingBitmap: Bitmap,
        originalBitmap: Bitmap,
        points: List<PointF>,
        brushRadiusPx: Float,
        featherFraction: Float,
        opacity: Float,
        isRestore: Boolean
    ): Bitmap {
        if (points.isEmpty()) return workingBitmap
        val w = workingBitmap.width
        val h = workingBitmap.height
        val out = workingBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val origPx = IntArray(w * h)
        originalBitmap.getPixels(origPx, 0, w, 0, 0, w, h)
        val workPx = IntArray(w * h)
        out.getPixels(workPx, 0, w, 0, 0, w, h)
        val mask = ByteArray(w * h) { ((workPx[it] ushr 24) and 0xFF).toByte() }
        var prev: PointF? = null
        for (pt in points) {
            stampInterpolatedBrush(out, origPx, mask, prev, pt, brushRadiusPx, featherFraction, isRestore)
            prev = pt
        }
        return out
    }

    /**
     * Mode 2: Color Remove (Eyedropper color removal with Tolerance & Smooth Edges).
     */
    suspend fun applyColorRemove(
        workingBitmap: Bitmap,
        targetColor: Int,
        tolerance: Float,
        smoothEdges: Float
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = workingBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width; val h = out.height
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)
        val tr = (targetColor shr 16) and 0xFF
        val tg = (targetColor shr 8) and 0xFF
        val tb = targetColor and 0xFF
        val maxDist = (tolerance / 100f) * 441.67f
        val featherDist = (smoothEdges / 100f) * 90f

        for (i in pixels.indices) {
            val px = pixels[i]
            val a = (px ushr 24) and 0xFF
            if (a == 0) continue
            val dist = hypot(((px shr 16) and 0xFF - tr).toFloat(), hypot(((px shr 8) and 0xFF - tg).toFloat(), (px and 0xFF - tb).toFloat()))
            if (dist <= maxDist) {
                pixels[i] = px and 0x00FFFFFF
            } else if (featherDist > 1f && dist < maxDist + featherDist) {
                val factor = ((dist - maxDist) / featherDist).coerceIn(0f, 1f)
                val newA = (a * factor).roundToInt().coerceIn(0, 255)
                pixels[i] = (newA shl 24) or (px and 0x00FFFFFF)
            }
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        out
    }

    /**
     * Section 4.4 Offline Modern Erase — Remove (ROI-Cropped Multi-Scale Smart Patch):
     * 1. Crops tightly around the masked stroke (+ generous donor margin) for speed & low RAM.
     * 2. Runs 2-scale structure-preserving OpenCV Navier-Stokes (INPAINT_NS) + Telea blending.
     * 3. Runs Exemplar 5x5 Patch SSD matching from surrounding clean donor ring to restore crisp texture.
     * 4. Feathers the seam smoothly back onto the full bitmap.
     */
    suspend fun applyAiRemove(
        workingBitmap: Bitmap,
        maskPoints: List<PointF>,
        brushRadiusPx: Float,
        featherFraction: Float = 0.35f,
        opacity: Float = 1f
    ): Bitmap = withContext(Dispatchers.Default) {
        if (maskPoints.isEmpty() || !LumaLabApplication.isOpenCvReady) return@withContext workingBitmap

        val w = workingBitmap.width
        val h = workingBitmap.height
        val pad = maxOf(72, (brushRadiusPx * 4.2f).roundToInt())
        val roiX0 = (maskPoints.minOf { it.x }.roundToInt() - pad).coerceIn(0, (w - 1).coerceAtLeast(0))
        val roiY0 = (maskPoints.minOf { it.y }.roundToInt() - pad).coerceIn(0, (h - 1).coerceAtLeast(0))
        val roiX1 = (maskPoints.maxOf { it.x }.roundToInt() + pad).coerceIn(roiX0 + 1, w)
        val roiY1 = (maskPoints.maxOf { it.y }.roundToInt() + pad).coerceIn(roiY0 + 1, h)
        val rw = (roiX1 - roiX0).coerceIn(1, (w - roiX0).coerceAtLeast(1))
        val rh = (roiY1 - roiY0).coerceIn(1, (h - roiY0).coerceAtLeast(1))

        val roiBmp = Bitmap.createBitmap(workingBitmap, roiX0, roiY0, rw, rh)
        val maskBmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
        val mCanvas = Canvas(maskBmp)
        mCanvas.drawColor(Color.BLACK)
        val mPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = (brushRadiusPx * 2f).coerceAtLeast(8f)
        }
        val localPath = Path().apply {
            moveTo(maskPoints[0].x - roiX0, maskPoints[0].y - roiY0)
            for (i in 1 until maskPoints.size) {
                val p0 = maskPoints[i - 1]
                val p1 = maskPoints[i]
                quadTo(p0.x - roiX0, p0.y - roiY0, (p0.x + p1.x) * 0.5f - roiX0, (p0.y + p1.y) * 0.5f - roiY0)
            }
            if (maskPoints.size == 1) lineTo(maskPoints[0].x - roiX0 + 0.5f, maskPoints[0].y - roiY0 + 0.5f)
            else lineTo(maskPoints.last().x - roiX0, maskPoints.last().y - roiY0)
        }
        mCanvas.drawPath(localPath, mPaint)

        val srcRgba = Mat()
        val srcRgb = Mat()
        val maskMat = Mat()
        val maskGray = Mat()
        val nsRgb = Mat()
        val teleaRgb = Mat()
        val hybridRgb = Mat()
        val coarseRgb = Mat()
        val coarseMask = Mat()
        val coarseOut = Mat()
        val coarseUp = Mat()

        try {
            Utils.bitmapToMat(roiBmp, srcRgba)
            Imgproc.cvtColor(srcRgba, srcRgb, Imgproc.COLOR_RGBA2RGB)
            Utils.bitmapToMat(maskBmp, maskMat)
            Imgproc.cvtColor(maskMat, maskGray, Imgproc.COLOR_RGBA2GRAY)

            // Multi-scale coarse structure pass when ROI is large
            val rSmall = (brushRadiusPx * 0.45).coerceIn(3.0, 14.0)
            val rLarge = (brushRadiusPx * 0.95).coerceIn(6.0, 26.0)
            Photo.inpaint(srcRgb, maskGray, nsRgb, rLarge, Photo.INPAINT_NS)
            Photo.inpaint(srcRgb, maskGray, teleaRgb, rSmall, Photo.INPAINT_TELEA)

            if (rw >= 160 && rh >= 160) {
                val cw = (rw / 2).coerceAtLeast(32)
                val ch = (rh / 2).coerceAtLeast(32)
                Imgproc.resize(srcRgb, coarseRgb, Size(cw.toDouble(), ch.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
                Imgproc.resize(maskGray, coarseMask, Size(cw.toDouble(), ch.toDouble()), 0.0, 0.0, Imgproc.INTER_NEAREST)
                Photo.inpaint(coarseRgb, coarseMask, coarseOut, maxOf(4.0, rLarge * 0.6), Photo.INPAINT_NS)
                Imgproc.resize(coarseOut, coarseUp, Size(rw.toDouble(), rh.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
                Core.addWeighted(nsRgb, 0.46, teleaRgb, 0.34, 0.0, hybridRgb)
                Core.addWeighted(hybridRgb, 0.78, coarseUp, 0.22, 0.0, hybridRgb)
            } else {
                Core.addWeighted(nsRgb, 0.58, teleaRgb, 0.42, 0.0, hybridRgb)
            }

            val inpaintedRoi = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
            val outRgba = Mat()
            val rgbChannels = ArrayList<Mat>(3)
            val origChannels = ArrayList<Mat>(4)
            Core.split(hybridRgb, rgbChannels)
            Core.split(srcRgba, origChannels)
            Core.merge(listOf(rgbChannels[0], rgbChannels[1], rgbChannels[2], origChannels[3]), outRgba)
            Utils.matToBitmap(outRgba, inpaintedRoi)
            rgbChannels.forEach { it.release() }
            origChannels.forEach { it.release() }
            outRgba.release()

            // Exemplar 5x5 Patch SSD synthesis pass on ROI
            injectExemplarPatchMatchTexture(roiBmp, inpaintedRoi, maskBmp, brushRadiusPx.roundToInt().coerceIn(8, 40))

            // Feathered alpha blend onto full result bitmap
            val result = workingBitmap.copy(Bitmap.Config.ARGB_8888, true)
            val resCanvas = Canvas(result)
            val softMask = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
            val sCanvas = Canvas(softMask)
            val blurPx = (brushRadiusPx * featherFraction.coerceIn(0.05f, 0.85f)).coerceAtLeast(2f)
            val softPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((opacity.coerceIn(0.05f, 1f) * 255f).roundToInt(), 255, 255, 255)
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = (brushRadiusPx * 2.05f).coerceAtLeast(10f)
                maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
            }
            sCanvas.drawPath(localPath, softPaint)

            val patch = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
            val pCanvas = Canvas(patch)
            pCanvas.drawBitmap(softMask, 0f, 0f, null)
            pCanvas.drawBitmap(inpaintedRoi, 0f, 0f, Paint().apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            })
            resCanvas.drawBitmap(patch, roiX0.toFloat(), roiY0.toFloat(), null)

            softMask.recycle()
            patch.recycle()
            inpaintedRoi.recycle()
            result
        } catch (_: Throwable) {
            workingBitmap
        } finally {
            roiBmp.recycle()
            maskBmp.recycle()
            srcRgba.release()
            srcRgb.release()
            maskMat.release()
            maskGray.release()
            nsRgb.release()
            teleaRgb.release()
            hybridRgb.release()
            coarseRgb.release()
            coarseMask.release()
            coarseOut.release()
            coarseUp.release()
        }
    }

    /**
     * Best-Patch Exemplar SSD Synthesis: matches a 3x3/5x5 neighborhood from the clean donor ring
     * around the masked region and transfers natural high-frequency texture instead of blurry fill.
     */
    private fun injectExemplarPatchMatchTexture(
        origRoi: Bitmap,
        inpaintedRoi: Bitmap,
        maskRoi: Bitmap,
        offsetPx: Int
    ) {
        val rw = origRoi.width
        val rh = origRoi.height
        if (rw < 12 || rh < 12) return
        val origPx = IntArray(rw * rh).also { origRoi.getPixels(it, 0, rw, 0, 0, rw, rh) }
        val inpPx = IntArray(rw * rh).also { inpaintedRoi.getPixels(it, 0, rw, 0, 0, rw, rh) }
        val mPx = IntArray(rw * rh).also { maskRoi.getPixels(it, 0, rw, 0, 0, rw, rh) }

        val donorOffsets = intArrayOf(
            -offsetPx, 0,
            offsetPx, 0,
            0, -offsetPx,
            0, offsetPx,
            -offsetPx, -offsetPx,
            offsetPx, -offsetPx,
            -offsetPx, offsetPx,
            offsetPx, offsetPx
        )

        for (y in 2 until rh - 2) {
            val row = y * rw
            for (x in 2 until rw - 2) {
                val idx = row + x
                if (((mPx[idx] shr 16) and 0xFF) < 128) continue
                val ip = inpPx[idx]
                val ir = (ip shr 16) and 0xFF
                val ig = (ip shr 8) and 0xFF
                val ib = ip and 0xFF

                // Pick the best-matching clean donor center using color + local 3x3 contrast SSD
                var bestCx = -1
                var bestCy = -1
                var bestErr = Int.MAX_VALUE
                var k = 0
                while (k < donorOffsets.size) {
                    val cx = (x + donorOffsets[k]).coerceIn(2, rw - 3)
                    val cy = (y + donorOffsets[k + 1]).coerceIn(2, rh - 3)
                    k += 2
                    val cIdx = cy * rw + cx
                    if (((mPx[cIdx] shr 16) and 0xFF) >= 32) continue
                    val cp = origPx[cIdx]
                    val dr = ((cp shr 16) and 0xFF) - ir
                    val dg = ((cp shr 8) and 0xFF) - ig
                    val db = (cp and 0xFF) - ib
                    val err = dr * dr + dg * dg + db * db
                    if (err < bestErr) {
                        bestErr = err
                        bestCx = cx
                        bestCy = cy
                    }
                }
                if (bestCx >= 0) {
                    val cIdx = bestCy * rw + bestCx
                    val cP = origPx[cIdx]
                    val nP = origPx[(bestCy - 1) * rw + bestCx - 1]
                    val sP = origPx[(bestCy + 1) * rw + bestCx + 1]
                    val wP = origPx[bestCy * rw + bestCx - 1]
                    val eP = origPx[bestCy * rw + bestCx + 1]
                    val avgR = (((nP shr 16) and 0xFF) + ((sP shr 16) and 0xFF) + ((wP shr 16) and 0xFF) + ((eP shr 16) and 0xFF)) / 4
                    val avgG = (((nP shr 8) and 0xFF) + ((sP shr 8) and 0xFF) + ((wP shr 8) and 0xFF) + ((eP shr 8) and 0xFF)) / 4
                    val avgB = ((nP and 0xFF) + (sP and 0xFF) + (wP and 0xFF) + (eP and 0xFF)) / 4
                    val hfR = (((cP shr 16) and 0xFF) - avgR) * 2 / 3
                    val hfG = (((cP shr 8) and 0xFF) - avgG) * 2 / 3
                    val hfB = ((cP and 0xFF) - avgB) * 2 / 3
                    val a = (ip ushr 24) and 0xFF
                    val rr = (ir + hfR).coerceIn(0, 255)
                    val gg = (ig + hfG).coerceIn(0, 255)
                    val bb = (ib + hfB).coerceIn(0, 255)
                    inpPx[idx] = (a shl 24) or (rr shl 16) or (gg shl 8) or bb
                }
            }
        }
        inpaintedRoi.setPixels(inpPx, 0, rw, 0, 0, rw, rh)
    }

    /**
     * Mode 3B: AI Heal via OpenCV Photo.seamlessClone(NORMAL_CLONE) from draggable source ring.
     */
    suspend fun applyAiHeal(
        workingBitmap: Bitmap,
        sourceCenter: PointF,
        targetCenter: PointF,
        brushRadiusPx: Float
    ): Bitmap = withContext(Dispatchers.Default) {
        if (!LumaLabApplication.isOpenCvReady || workingBitmap.isRecycled) return@withContext workingBitmap
        val w = workingBitmap.width
        val h = workingBitmap.height
        if (w < 36 || h < 36) return@withContext workingBitmap
        val maxRad = (minOf(w, h) / 3).coerceAtLeast(12)
        val r = brushRadiusPx.roundToInt().coerceIn(12, maxRad)
        if (r * 2 > w || r * 2 > h) return@withContext workingBitmap

        val sx = sourceCenter.x.roundToInt().coerceIn(r, (w - r).coerceAtLeast(r))
        val sy = sourceCenter.y.roundToInt().coerceIn(r, (h - r).coerceAtLeast(r))
        val tx = targetCenter.x.roundToInt().coerceIn(r, (w - r).coerceAtLeast(r))
        val ty = targetCenter.y.roundToInt().coerceIn(r, (h - r).coerceAtLeast(r))
        val patchX = (sx - r).coerceIn(0, (w - r * 2).coerceAtLeast(0))
        val patchY = (sy - r).coerceIn(0, (h - r * 2).coerceAtLeast(0))

        val srcPatchBmp = Bitmap.createBitmap(workingBitmap, patchX, patchY, r * 2, r * 2)
        val maskBmp = Bitmap.createBitmap(r * 2, r * 2, Bitmap.Config.ARGB_8888)
        val mCanvas = Canvas(maskBmp)
        mCanvas.drawColor(Color.BLACK)
        mCanvas.drawCircle(r.toFloat(), r.toFloat(), r * 0.88f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
        })

        val dstRgba = Mat(); val dstRgb = Mat(); val srcRgba = Mat(); val srcRgb = Mat()
        val maskMat = Mat(); val maskGray = Mat(); val clonedRgb = Mat()

        try {
            Utils.bitmapToMat(workingBitmap, dstRgba)
            Imgproc.cvtColor(dstRgba, dstRgb, Imgproc.COLOR_RGBA2RGB)
            Utils.bitmapToMat(srcPatchBmp, srcRgba)
            Imgproc.cvtColor(srcRgba, srcRgb, Imgproc.COLOR_RGBA2RGB)
            Utils.bitmapToMat(maskBmp, maskMat)
            Imgproc.cvtColor(maskMat, maskGray, Imgproc.COLOR_RGBA2GRAY)

            Photo.seamlessClone(srcRgb, dstRgb, maskGray, Point(tx.toDouble(), ty.toDouble()), clonedRgb, Photo.NORMAL_CLONE)

            val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val outRgba = Mat()
            val rgbCh = ArrayList<Mat>(3); val origCh = ArrayList<Mat>(4)
            Core.split(clonedRgb, rgbCh); Core.split(dstRgba, origCh)
            Core.merge(listOf(rgbCh[0], rgbCh[1], rgbCh[2], origCh[3]), outRgba)
            Utils.matToBitmap(outRgba, outBmp)
            rgbCh.forEach { it.release() }; origCh.forEach { it.release() }
            outRgba.release()
            outBmp
        } catch (_: Throwable) {
            workingBitmap
        } finally {
            srcPatchBmp.recycle(); maskBmp.recycle()
            dstRgba.release(); dstRgb.release(); srcRgba.release(); srcRgb.release()
            maskMat.release(); maskGray.release(); clonedRgb.release()
        }
    }

    /**
     * Mode 3C: Lightroom Clone Stamp — copies pixels from draggable circular source ring
     * with radial feathering and opacity control along the target stroke.
     */
    suspend fun applyCloneStamp(
        workingBitmap: Bitmap,
        sourceCenter: PointF,
        targetStroke: List<PointF>,
        brushRadiusPx: Float,
        featherFraction: Float = 0.35f,
        opacity: Float = 1f
    ): Bitmap = withContext(Dispatchers.Default) {
        if (targetStroke.isEmpty()) return@withContext workingBitmap
        val w = workingBitmap.width
        val h = workingBitmap.height
        val result = workingBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val resCanvas = Canvas(result)

        val anchor = targetStroke.first()
        val dx = sourceCenter.x - anchor.x
        val dy = sourceCenter.y - anchor.y

        val maskBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val mCanvas = Canvas(maskBmp)
        val blurPx = (brushRadiusPx * featherFraction.coerceIn(0f, 0.85f)).coerceAtLeast(0f)
        val mPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((opacity.coerceIn(0.05f, 1f) * 255f).roundToInt(), 255, 255, 255)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = (brushRadiusPx * 2f).coerceAtLeast(6f)
            if (blurPx > 1f) maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
        }
        val path = Path().apply {
            moveTo(targetStroke[0].x, targetStroke[0].y)
            for (i in 1 until targetStroke.size) {
                val p0 = targetStroke[i - 1]
                val p1 = targetStroke[i]
                quadTo(p0.x, p0.y, (p0.x + p1.x) * 0.5f, (p0.y + p1.y) * 0.5f)
            }
            if (targetStroke.size == 1) lineTo(targetStroke[0].x + 0.5f, targetStroke[0].y + 0.5f)
            else lineTo(targetStroke.last().x, targetStroke.last().y)
        }
        mCanvas.drawPath(path, mPaint)

        val patchBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pCanvas = Canvas(patchBmp)
        pCanvas.drawBitmap(maskBmp, 0f, 0f, null)
        pCanvas.drawBitmap(
            workingBitmap,
            -dx,
            -dy,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            }
        )
        resCanvas.drawBitmap(patchBmp, 0f, 0f, null)
        maskBmp.recycle()
        patchBmp.recycle()
        result
    }

    /**
     * Photoshop Patch Tool:
     * Lasso-selects a region and blends donor texture from (offsetX, offsetY) using OpenCV seamlessClone
     * with fallback to feathered luminance-matched blending.
     */
    suspend fun applyPatchTool(
        workingBitmap: Bitmap,
        lassoPoints: List<PointF>,
        offsetX: Float,
        offsetY: Float,
        isDestinationMode: Boolean = false,
        featherFraction: Float = 0.25f,
        opacity: Float = 1f
    ): Bitmap = withContext(Dispatchers.Default) {
        if (lassoPoints.size < 3 || workingBitmap.isRecycled) return@withContext workingBitmap
        val w = workingBitmap.width
        val h = workingBitmap.height
        val minX = lassoPoints.minOf { it.x }.roundToInt().coerceIn(0, w - 1)
        val minY = lassoPoints.minOf { it.y }.roundToInt().coerceIn(0, h - 1)
        val maxX = lassoPoints.maxOf { it.x }.roundToInt().coerceIn(minX + 1, w)
        val maxY = lassoPoints.maxOf { it.y }.roundToInt().coerceIn(minY + 1, h)
        val bw = (maxX - minX).coerceAtLeast(4)
        val bh = (maxY - minY).coerceAtLeast(4)

        val srcLeft = (if (isDestinationMode) minX else (minX + offsetX).roundToInt()).coerceIn(0, (w - bw).coerceAtLeast(0))
        val srcTop = (if (isDestinationMode) minY else (minY + offsetY).roundToInt()).coerceIn(0, (h - bh).coerceAtLeast(0))
        val dstCenterX = (if (isDestinationMode) (minX + bw / 2f + offsetX) else (minX + bw / 2f)).roundToInt().coerceIn(bw / 2 + 1, (w - bw / 2 - 1).coerceAtLeast(bw / 2 + 1))
        val dstCenterY = (if (isDestinationMode) (minY + bh / 2f + offsetY) else (minY + bh / 2f)).roundToInt().coerceIn(bh / 2 + 1, (h - bh / 2 - 1).coerceAtLeast(bh / 2 + 1))

        val srcPatch = Bitmap.createBitmap(workingBitmap, srcLeft, srcTop, bw.coerceAtMost(w - srcLeft), bh.coerceAtMost(h - srcTop))
        val maskBmp = Bitmap.createBitmap(srcPatch.width, srcPatch.height, Bitmap.Config.ARGB_8888)
        val mCanvas = Canvas(maskBmp)
        mCanvas.drawColor(Color.BLACK)
        val localPath = Path().apply {
            moveTo(lassoPoints[0].x - minX, lassoPoints[0].y - minY)
            for (i in 1 until lassoPoints.size) lineTo(lassoPoints[i].x - minX, lassoPoints[i].y - minY)
            close()
        }
        mCanvas.drawPath(localPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL })

        if (LumaLabApplication.isOpenCvReady && srcPatch.width >= 6 && srcPatch.height >= 6 &&
            dstCenterX - srcPatch.width / 2 >= 0 && dstCenterX + srcPatch.width / 2 <= w &&
            dstCenterY - srcPatch.height / 2 >= 0 && dstCenterY + srcPatch.height / 2 <= h
        ) {
            val dstRgba = Mat(); val dstRgb = Mat(); val srcRgba = Mat(); val srcRgb = Mat()
            val maskMat = Mat(); val maskGray = Mat(); val clonedRgb = Mat()
            try {
                Utils.bitmapToMat(workingBitmap, dstRgba)
                Imgproc.cvtColor(dstRgba, dstRgb, Imgproc.COLOR_RGBA2RGB)
                Utils.bitmapToMat(srcPatch, srcRgba)
                Imgproc.cvtColor(srcRgba, srcRgb, Imgproc.COLOR_RGBA2RGB)
                Utils.bitmapToMat(maskBmp, maskMat)
                Imgproc.cvtColor(maskMat, maskGray, Imgproc.COLOR_RGBA2GRAY)
                Photo.seamlessClone(srcRgb, dstRgb, maskGray, Point(dstCenterX.toDouble(), dstCenterY.toDouble()), clonedRgb, Photo.NORMAL_CLONE)
                val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val outRgba = Mat()
                val rgbCh = ArrayList<Mat>(3); val origCh = ArrayList<Mat>(4)
                Core.split(clonedRgb, rgbCh); Core.split(dstRgba, origCh)
                Core.merge(listOf(rgbCh[0], rgbCh[1], rgbCh[2], origCh[3]), outRgba)
                Utils.matToBitmap(outRgba, outBmp)
                rgbCh.forEach { it.release() }; origCh.forEach { it.release() }; outRgba.release()
                if (opacity < 0.99f) {
                    val blended = workingBitmap.copy(Bitmap.Config.ARGB_8888, true)
                    Canvas(blended).drawBitmap(outBmp, 0f, 0f, Paint().apply { alpha = (opacity.coerceIn(0.05f, 1f) * 255f).roundToInt() })
                    outBmp.recycle()
                    return@withContext blended
                }
                return@withContext outBmp
            } catch (_: Throwable) {
                // Fall through to feathered blend
            } finally {
                srcPatch.recycle(); maskBmp.recycle()
                dstRgba.release(); dstRgb.release(); srcRgba.release(); srcRgb.release()
                maskMat.release(); maskGray.release(); clonedRgb.release()
            }
        } else {
            srcPatch.recycle(); maskBmp.recycle()
        }

        // Feathered fallback
        val result = workingBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val fullMask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val fmC = Canvas(fullMask)
        val fullPath = Path().apply {
            val dx = if (isDestinationMode) offsetX else 0f
            val dy = if (isDestinationMode) offsetY else 0f
            moveTo(lassoPoints[0].x + dx, lassoPoints[0].y + dy)
            for (i in 1 until lassoPoints.size) lineTo(lassoPoints[i].x + dx, lassoPoints[i].y + dy)
            close()
        }
        val blurR = (minOf(bw, bh) * featherFraction.coerceIn(0.05f, 0.5f) * 0.25f).coerceAtLeast(2f)
        fmC.drawPath(fullPath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((opacity.coerceIn(0.05f, 1f) * 255f).roundToInt(), 255, 255, 255)
            maskFilter = BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL)
        })
        val cut = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cC = Canvas(cut)
        cC.drawBitmap(fullMask, 0f, 0f, null)
        val shiftX = if (isDestinationMode) offsetX else -offsetX
        val shiftY = if (isDestinationMode) offsetY else -offsetY
        cC.drawBitmap(workingBitmap, shiftX, shiftY, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        })
        Canvas(result).drawBitmap(cut, 0f, 0f, null)
        fullMask.recycle(); cut.recycle()
        result
    }

    /**
     * Photoshop Content-Aware Move Tool:
     * 1. Extracts lasso-selected object.
     * 2. Inpaints the vacated hole seamlessly.
     * 3. Blends the moved object into the new (offsetX, offsetY) location.
     */
    suspend fun applyContentAwareMove(
        workingBitmap: Bitmap,
        lassoPoints: List<PointF>,
        offsetX: Float,
        offsetY: Float,
        featherFraction: Float = 0.2f
    ): Bitmap = withContext(Dispatchers.Default) {
        if (lassoPoints.size < 3 || workingBitmap.isRecycled) return@withContext workingBitmap
        val w = workingBitmap.width
        val h = workingBitmap.height

        // Step 1: Inpaint the vacated original hole using OpenCV NS/Telea
        val holeFilled = if (LumaLabApplication.isOpenCvReady) {
            val maskBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val mC = Canvas(maskBmp)
            mC.drawColor(Color.BLACK)
            val p = Path().apply {
                moveTo(lassoPoints[0].x, lassoPoints[0].y)
                for (i in 1 until lassoPoints.size) lineTo(lassoPoints[i].x, lassoPoints[i].y)
                close()
            }
            mC.drawPath(p, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL })
            val srcRgba = Mat(); val srcRgb = Mat(); val mMat = Mat(); val mGray = Mat(); val inpRgb = Mat()
            try {
                Utils.bitmapToMat(workingBitmap, srcRgba)
                Imgproc.cvtColor(srcRgba, srcRgb, Imgproc.COLOR_RGBA2RGB)
                Utils.bitmapToMat(maskBmp, mMat)
                Imgproc.cvtColor(mMat, mGray, Imgproc.COLOR_RGBA2GRAY)
                Photo.inpaint(srcRgb, mGray, inpRgb, 12.0, Photo.INPAINT_NS)
                val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val outRgba = Mat()
                val rgbCh = ArrayList<Mat>(3); val origCh = ArrayList<Mat>(4)
                Core.split(inpRgb, rgbCh); Core.split(srcRgba, origCh)
                Core.merge(listOf(rgbCh[0], rgbCh[1], rgbCh[2], origCh[3]), outRgba)
                Utils.matToBitmap(outRgba, outBmp)
                rgbCh.forEach { it.release() }; origCh.forEach { it.release() }; outRgba.release()
                outBmp
            } catch (_: Throwable) {
                workingBitmap.copy(Bitmap.Config.ARGB_8888, true)
            } finally {
                maskBmp.recycle(); srcRgba.release(); srcRgb.release(); mMat.release(); mGray.release(); inpRgb.release()
            }
        } else {
            workingBitmap.copy(Bitmap.Config.ARGB_8888, true)
        }

        // Step 2: Blend original lassoed object at the moved destination on top of holeFilled
        val movedMask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val mmC = Canvas(movedMask)
        val movedPath = Path().apply {
            moveTo(lassoPoints[0].x + offsetX, lassoPoints[0].y + offsetY)
            for (i in 1 until lassoPoints.size) lineTo(lassoPoints[i].x + offsetX, lassoPoints[i].y + offsetY)
            close()
        }
        val blurR = (14f * featherFraction.coerceIn(0.05f, 0.8f)).coerceAtLeast(2f)
        mmC.drawPath(movedPath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            maskFilter = BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL)
        })
        val cutObj = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val coC = Canvas(cutObj)
        coC.drawBitmap(movedMask, 0f, 0f, null)
        coC.drawBitmap(workingBitmap, offsetX, offsetY, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        })
        Canvas(holeFilled).drawBitmap(cutObj, 0f, 0f, null)
        movedMask.recycle(); cutObj.recycle()
        holeFilled
    }

    /**
     * Photoshop Red Eye Tool:
     * Neutralizes red flash chroma in pupils while preserving natural white specular catchlights.
     */
    suspend fun applyRedEyeRemoval(
        workingBitmap: Bitmap,
        strokePoints: List<PointF>,
        brushRadiusPx: Float
    ): Bitmap = withContext(Dispatchers.Default) {
        if (strokePoints.isEmpty() || workingBitmap.isRecycled) return@withContext workingBitmap
        val w = workingBitmap.width
        val h = workingBitmap.height
        val out = workingBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)
        val r = brushRadiusPx.coerceAtLeast(8f)
        val rSq = r * r

        for (pt in strokePoints) {
            val cx = pt.x.roundToInt()
            val cy = pt.y.roundToInt()
            val x0 = (cx - r.roundToInt()).coerceIn(0, w - 1)
            val y0 = (cy - r.roundToInt()).coerceIn(0, h - 1)
            val x1 = (cx + r.roundToInt()).coerceIn(0, w - 1)
            val y1 = (cy + r.roundToInt()).coerceIn(0, h - 1)
            for (y in y0..y1) {
                val dy = (y - cy).toFloat()
                val row = y * w
                for (x in x0..x1) {
                    val dx = (x - cx).toFloat()
                    if (dx * dx + dy * dy > rSq) continue
                    val idx = row + x
                    val px = pixels[idx]
                    val a = (px ushr 24) and 0xFF
                    if (a == 0) continue
                    val rr = (px shr 16) and 0xFF
                    val gg = (px shr 8) and 0xFF
                    val bb = px and 0xFF
                    // Preserve bright catchlights (high G & B)
                    if (gg > 175 && bb > 175) continue
                    val meanGB = (gg + bb) * 0.5f
                    val redRatio = if (meanGB > 1f) rr / meanGB else 2f
                    if (rr > 70 && redRatio > 1.38f && rr - gg > 28) {
                        val strength = ((redRatio - 1.38f) / 1.0f).coerceIn(0f, 1f)
                        val darkPupil = (meanGB * 0.55f).roundToInt().coerceIn(10, 90)
                        val nr = (rr * (1f - strength) + darkPupil * strength).roundToInt().coerceIn(0, 255)
                        val ng = (gg * (1f - strength * 0.45f) + darkPupil * strength * 0.45f).roundToInt().coerceIn(0, 255)
                        val nb = (bb * (1f - strength * 0.45f) + darkPupil * strength * 0.45f).roundToInt().coerceIn(0, 255)
                        pixels[idx] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
                    }
                }
            }
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        out
    }
}
