package org.lumalab.app.engine

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lumalab.app.LumaLabApplication
import org.lumalab.app.model.VectorPathItem
import org.lumalab.app.model.VectorizeMode
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import java.io.File
import java.util.Locale
import kotlin.math.*

data class VectorizeResult(
    val paths: List<VectorPathItem>,
    val width: Float,
    val height: Float
)

object VectorizeEngine {

    suspend fun traceBitmap(
        source: Bitmap,
        mode: VectorizeMode,
        colorCount: Int = 8,
        smoothness: Float = 45f,
        removeBackground: Boolean = false,
        threshold: Float = 128f,
        invert: Boolean = false,
        despeckle: Float = 15f,
        grayscale: Boolean = false,
        cornerFidelity: Float = 60f
    ): VectorizeResult = withContext(Dispatchers.Default) {
        if (source.isRecycled || source.width <= 1 || source.height <= 1) {
            return@withContext VectorizeResult(emptyList(), 512f, 512f)
        }
        val safe = BitmapUtils.ensureSoftwareArgb8888(source)
        val maxSide = maxOf(safe.width, safe.height)
        val workScale = if (maxSide > 768) 768f / maxSide else 1f
        val ww = (safe.width * workScale).roundToInt().coerceIn(32, 768)
        val wh = (safe.height * workScale).roundToInt().coerceIn(32, 768)
        val workBmp = if (ww != safe.width || wh != safe.height) {
            Bitmap.createScaledBitmap(safe, ww, wh, true)
        } else safe

        val safeSmooth = (if (smoothness.isFinite()) smoothness else 45f).coerceIn(0f, 100f)
        val safeThreshold = (if (threshold.isFinite()) threshold else 128f).coerceIn(0f, 255f)
        val safeDespeckle = (if (despeckle.isFinite()) despeckle else 15f).coerceIn(0f, 100f)
        val minContourArea = 4.0 + (safeDespeckle * 2.5)
        val safeCorner = (if (cornerFidelity.isFinite()) cornerFidelity else 60f).coerceIn(0f, 100f)
        val cleanStrength = safeDespeckle
        try {
            if (!LumaLabApplication.isOpenCvReady) {
                return@withContext VectorizeResult(
                    fallbackGridTrace(workBmp, mode, colorCount, removeBackground, safeThreshold, invert, grayscale),
                    ww.toFloat(),
                    wh.toFloat()
                )
            }
            val paths = try {
                when (mode) {
                    VectorizeMode.COLOR_VECTOR -> traceColorOpenCv(workBmp, colorCount.coerceIn(2, 32), safeSmooth, removeBackground, minContourArea, grayscale, cleanStrength, safeCorner)
                    VectorizeMode.LOGO_BW -> traceBwLogoOpenCv(workBmp, safeSmooth, removeBackground, safeThreshold, invert, minContourArea, cleanStrength, safeCorner)
                    VectorizeMode.SILHOUETTE -> traceSilhouetteOpenCv(workBmp, safeSmooth, removeBackground, safeThreshold, invert, minContourArea, cleanStrength, safeCorner)
                    VectorizeMode.LINE_ART -> traceLineArtOpenCv(workBmp, safeSmooth, removeBackground, safeThreshold, invert, minContourArea, cleanStrength, safeCorner)
                }
            } catch (_: Throwable) {
                fallbackGridTrace(workBmp, mode, colorCount, removeBackground, safeThreshold, invert, grayscale)
            }
            VectorizeResult(paths, ww.toFloat(), wh.toFloat())
        } finally {
            if (workBmp !== safe && !workBmp.isRecycled) workBmp.recycle()
            if (safe !== source && !safe.isRecycled) safe.recycle()
        }
    }

    private fun buildForegroundMask(bmp: Bitmap, removeBackground: Boolean): BooleanArray {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val fg = BooleanArray(w * h)

        var bgR = 0; var bgG = 0; var bgB = 0; var bgCount = 0
        if (removeBackground) {
            val corners = intArrayOf(
                px[0], px[w - 1], px[(h - 1) * w], px[(h - 1) * w + w - 1]
            )
            for (c in corners) {
                if (((c ushr 24) and 0xFF) > 200) {
                    bgR += (c shr 16) and 0xFF
                    bgG += (c shr 8) and 0xFF
                    bgB += c and 0xFF
                    bgCount++
                }
            }
            if (bgCount > 0) {
                bgR /= bgCount; bgG /= bgCount; bgB /= bgCount
            }
        }

        val tolSq = 36 * 36 * 3
        for (i in px.indices) {
            val c = px[i]
            val a = (c ushr 24) and 0xFF
            if (a < 48) {
                fg[i] = false
            } else if (removeBackground && bgCount > 0) {
                val dr = ((c shr 16) and 0xFF) - bgR
                val dg = ((c shr 8) and 0xFF) - bgG
                val db = (c and 0xFF) - bgB
                fg[i] = (dr * dr + dg * dg + db * db) > tolSq
            } else {
                fg[i] = true
            }
        }
        return fg
    }

    private fun traceColorOpenCv(
        bmp: Bitmap,
        k: Int,
        smoothness: Float,
        removeBackground: Boolean,
        minArea: Double = 10.0,
        grayscale: Boolean = false,
        despeckle: Float = 15f,
        cornerFidelity: Float = 60f
    ): List<VectorPathItem> {
        val w = bmp.width
        val h = bmp.height
        val fgMask = buildForegroundMask(bmp, removeBackground)
        val fgIndices = ArrayList<Int>(w * h / 2)
        for (i in fgMask.indices) if (fgMask[i]) fgIndices.add(i)
        if (fgIndices.isEmpty()) return emptyList()

        val rgba = Mat()
        val bgr = Mat()
        val smooth = Mat()
        val sampleMat = Mat()
        val labels = Mat()
        val centers = Mat()

        try {
            Utils.bitmapToMat(bmp, rgba)
            if (grayscale) {
                val grayTmp = Mat()
                Imgproc.cvtColor(rgba, grayTmp, Imgproc.COLOR_RGBA2GRAY)
                Imgproc.cvtColor(grayTmp, bgr, Imgproc.COLOR_GRAY2BGR)
                grayTmp.release()
            } else {
                Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            }
            if (despeckle >= 12f) {
                val kMed = if (despeckle >= 55f) 5 else 3
                Imgproc.medianBlur(bgr, bgr, kMed)
            }
            val sigmaColor = 20.0 + (smoothness / 100.0) * 60.0
            Imgproc.bilateralFilter(bgr, smooth, 7, sigmaColor, 32.0)

            val bgrBytes = ByteArray(w * h * 3)
            smooth.get(0, 0, bgrBytes)

            val maxSamples = 20000
            val step = maxOf(1, fgIndices.size / maxSamples)
            val sampleCount = (fgIndices.size + step - 1) / step
            val actualK = minOf(k, sampleCount).coerceAtLeast(1)

            val sampleData = FloatArray(sampleCount * 3)
            var sIdx = 0
            var i = 0
            while (i < fgIndices.size && sIdx < sampleCount) {
                val p = fgIndices[i] * 3
                sampleData[sIdx * 3] = (bgrBytes[p].toInt() and 0xFF).toFloat()
                sampleData[sIdx * 3 + 1] = (bgrBytes[p + 1].toInt() and 0xFF).toFloat()
                sampleData[sIdx * 3 + 2] = (bgrBytes[p + 2].toInt() and 0xFF).toFloat()
                sIdx++
                i += step
            }
            sampleMat.create(sIdx, 3, CvType.CV_32F)
            sampleMat.put(0, 0, sampleData.copyOf(sIdx * 3))

            val criteria = TermCriteria(TermCriteria.EPS + TermCriteria.MAX_ITER, 16, 1.5)
            Core.kmeans(sampleMat, actualK, labels, criteria, 2, Core.KMEANS_PP_CENTERS, centers)

            val centerFloats = FloatArray(actualK * 3)
            centers.get(0, 0, centerFloats)

            val clusterColors = IntArray(actualK) { c ->
                val b = centerFloats[c * 3].roundToInt().coerceIn(0, 255)
                val g = centerFloats[c * 3 + 1].roundToInt().coerceIn(0, 255)
                val r = centerFloats[c * 3 + 2].roundToInt().coerceIn(0, 255)
                Color.rgb(r, g, b)
            }

            // Assign each foreground pixel to nearest centroid
            val pixelCluster = IntArray(w * h) { -1 }
            val clusterCounts = IntArray(actualK)
            for (idx in fgIndices) {
                val p = idx * 3
                val b = (bgrBytes[p].toInt() and 0xFF).toFloat()
                val g = (bgrBytes[p + 1].toInt() and 0xFF).toFloat()
                val r = (bgrBytes[p + 2].toInt() and 0xFF).toFloat()
                var bestC = 0
                var bestDist = Float.MAX_VALUE
                for (c in 0 until actualK) {
                    val db = b - centerFloats[c * 3]
                    val dg = g - centerFloats[c * 3 + 1]
                    val dr = r - centerFloats[c * 3 + 2]
                    val d = db * db + dg * dg + dr * dr
                    if (d < bestDist) {
                        bestDist = d
                        bestC = c
                    }
                }
                pixelCluster[idx] = bestC
                clusterCounts[bestC]++
            }

            // Merge perceptual near-duplicate clusters so flat artwork stays crisp
            val mergedTarget = IntArray(actualK) { it }
            val mergeDistSq = 18f * 18f
            for (c in 0 until actualK) {
                if (clusterCounts[c] == 0) continue
                for (other in 0 until c) {
                    if (mergedTarget[other] != other) continue
                    val dr = Color.red(clusterColors[c]) - Color.red(clusterColors[other])
                    val dg = Color.green(clusterColors[c]) - Color.green(clusterColors[other])
                    val db = Color.blue(clusterColors[c]) - Color.blue(clusterColors[other])
                    if (dr * dr + dg * dg + db * db < mergeDistSq) {
                        mergedTarget[c] = other
                        clusterCounts[other] += clusterCounts[c]
                        clusterCounts[c] = 0
                        break
                    }
                }
            }
            for (idx in fgIndices) {
                val pc = pixelCluster[idx]
                if (pc >= 0) pixelCluster[idx] = mergedTarget[pc]
            }

            // Draw largest clusters first so small foreground details sit on top
            val sortedClusters = (0 until actualK).filter { mergedTarget[it] == it }.sortedByDescending { clusterCounts[it] }
            val fidelityFactor = 1f - (cornerFidelity / 100f) * 0.45f
            val eps = ((0.35f + (smoothness / 100f) * 3.8f) * fidelityFactor).toDouble()
            val outPaths = ArrayList<VectorPathItem>()
            val maskBytes = ByteArray(w * h)
            val maskMat = Mat(h, w, CvType.CV_8UC1)
            val morphKernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))

            try {
                for (c in sortedClusters) {
                    if (clusterCounts[c] < 10) continue
                    for (pxIdx in pixelCluster.indices) {
                        maskBytes[pxIdx] = if (pixelCluster[pxIdx] == c) (-1).toByte() else 0
                    }
                    maskMat.put(0, 0, maskBytes)
                    if (despeckle >= 18f) {
                        Imgproc.morphologyEx(maskMat, maskMat, Imgproc.MORPH_OPEN, morphKernel)
                    }
                    if (despeckle >= 5f) {
                        Imgproc.morphologyEx(maskMat, maskMat, Imgproc.MORPH_CLOSE, morphKernel)
                    }
                    val svgD = extractCompoundSvgPath(
                        maskMat,
                        eps,
                        minArea = minArea,
                        smoothStrength = smoothness / 100f,
                        cornerFidelity = cornerFidelity
                    )
                    if (svgD.isNotBlank()) {
                        outPaths.add(VectorPathItem(svgPathData = svgD, fillColor = clusterColors[c], useEvenOdd = true))
                    }
                }
            } finally {
                maskMat.release()
                morphKernel.release()
            }
            return outPaths
        } finally {
            rgba.release(); bgr.release(); smooth.release()
            sampleMat.release(); labels.release(); centers.release()
        }
    }

    private fun traceBwLogoOpenCv(
        bmp: Bitmap,
        smoothness: Float,
        removeBackground: Boolean,
        thresholdVal: Float = 128f,
        invert: Boolean = false,
        minArea: Double = 8.0,
        despeckle: Float = 15f,
        cornerFidelity: Float = 60f
    ): List<VectorPathItem> {
        val w = bmp.width
        val h = bmp.height
        val fgMask = buildForegroundMask(bmp, removeBackground)
        val rgba = Mat()
        val gray = Mat()
        val bin = Mat()
        try {
            Utils.bitmapToMat(bmp, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.GaussianBlur(gray, gray, Size(3.0, 3.0), 0.8)
            val thrType = if (invert) Imgproc.THRESH_BINARY else Imgproc.THRESH_BINARY_INV
            if (abs(thresholdVal - 128f) < 1.5f) {
                Imgproc.threshold(gray, bin, 0.0, 255.0, thrType or Imgproc.THRESH_OTSU)
            } else {
                Imgproc.threshold(gray, bin, thresholdVal.coerceIn(1f, 254f).toDouble(), 255.0, thrType)
            }

            val binBytes = ByteArray(w * h)
            bin.get(0, 0, binBytes)
            var countOn = 0
            for (i in binBytes.indices) {
                if (!fgMask[i]) {
                    binBytes[i] = 0
                } else if (binBytes[i] != 0.toByte()) {
                    countOn++
                }
            }
            if (countOn < (w * h) / 200) {
                for (i in binBytes.indices) {
                    binBytes[i] = if (fgMask[i]) (-1).toByte() else 0
                }
            }
            bin.put(0, 0, binBytes)
            if (despeckle >= 18f) {
                val morphK = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))
                Imgproc.morphologyEx(bin, bin, Imgproc.MORPH_OPEN, morphK)
                morphK.release()
            }

            val fidelityFactor = 1f - (cornerFidelity / 100f) * 0.45f
            val eps = ((0.35f + (smoothness / 100f) * 3.5f) * fidelityFactor).toDouble()
            val d = extractCompoundSvgPath(bin, eps, minArea = minArea, smoothStrength = smoothness / 100f, cornerFidelity = cornerFidelity)
            return if (d.isNotBlank()) {
                listOf(VectorPathItem(svgPathData = d, fillColor = 0xFF111827.toInt(), useEvenOdd = true))
            } else emptyList()
        } finally {
            rgba.release(); gray.release(); bin.release()
        }
    }

    private fun traceSilhouetteOpenCv(
        bmp: Bitmap,
        smoothness: Float,
        removeBackground: Boolean,
        thresholdVal: Float = 128f,
        invert: Boolean = false,
        minArea: Double = 16.0,
        despeckle: Float = 15f,
        cornerFidelity: Float = 60f
    ): List<VectorPathItem> {
        val w = bmp.width
        val h = bmp.height
        val fgMask = buildForegroundMask(bmp, removeBackground)
        val rgba = Mat()
        val gray = Mat()
        val bin = Mat()
        try {
            Utils.bitmapToMat(bmp, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.GaussianBlur(gray, gray, Size(5.0, 5.0), 0.0)
            val thrType = if (invert) Imgproc.THRESH_BINARY else Imgproc.THRESH_BINARY_INV
            if (abs(thresholdVal - 128f) < 1.5f) {
                Imgproc.threshold(gray, bin, 0.0, 255.0, thrType or Imgproc.THRESH_OTSU)
            } else {
                Imgproc.threshold(gray, bin, thresholdVal.coerceIn(1f, 254f).toDouble(), 255.0, thrType)
            }

            val binBytes = ByteArray(w * h)
            bin.get(0, 0, binBytes)
            var countOn = 0
            for (i in binBytes.indices) {
                if (!fgMask[i]) {
                    binBytes[i] = 0
                } else if (binBytes[i] != 0.toByte()) {
                    countOn++
                }
            }
            if (countOn < (w * h) / 16 || removeBackground) {
                for (i in binBytes.indices) {
                    val fgOn = if (invert) !fgMask[i] else fgMask[i]
                    binBytes[i] = if (fgOn) (-1).toByte() else 0
                }
            }
            bin.put(0, 0, binBytes)
            if (despeckle >= 18f) {
                val morphK = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))
                Imgproc.morphologyEx(bin, bin, Imgproc.MORPH_CLOSE, morphK)
                morphK.release()
            }

            val fidelityFactor = 1f - (cornerFidelity / 100f) * 0.45f
            val eps = ((0.5f + (smoothness / 100f) * 4.2f) * fidelityFactor).toDouble()
            val d = extractCompoundSvgPath(bin, eps, minArea = minArea, smoothStrength = smoothness / 100f, cornerFidelity = cornerFidelity)
            return if (d.isNotBlank()) {
                listOf(VectorPathItem(svgPathData = d, fillColor = 0xFF000000.toInt(), useEvenOdd = true))
            } else emptyList()
        } finally {
            rgba.release(); gray.release(); bin.release()
        }
    }

    private fun traceLineArtOpenCv(
        bmp: Bitmap,
        smoothness: Float,
        removeBackground: Boolean,
        thresholdVal: Float = 128f,
        invert: Boolean = false,
        minArea: Double = 6.0,
        despeckle: Float = 15f,
        cornerFidelity: Float = 60f
    ): List<VectorPathItem> {
        val w = bmp.width
        val h = bmp.height
        val fgMask = buildForegroundMask(bmp, removeBackground)
        val rgba = Mat()
        val gray = Mat()
        val edges = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))
        try {
            Utils.bitmapToMat(bmp, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.bilateralFilter(gray, edges, 5, 40.0, 40.0)
            val low = (20.0 + (thresholdVal / 255.0) * 65.0 + (smoothness / 100.0) * 35.0).coerceIn(15.0, 140.0)
            Imgproc.Canny(edges, edges, low, low * 2.2)
            Imgproc.dilate(edges, edges, kernel)

            val bytes = ByteArray(w * h)
            edges.get(0, 0, bytes)
            for (i in bytes.indices) {
                if (!fgMask[i]) {
                    bytes[i] = 0
                } else if (invert) {
                    bytes[i] = if (bytes[i] == 0.toByte()) (-1).toByte() else 0
                }
            }
            edges.put(0, 0, bytes)
            if (despeckle >= 25f) {
                Imgproc.morphologyEx(edges, edges, Imgproc.MORPH_CLOSE, kernel)
            }

            val fidelityFactor = 1f - (cornerFidelity / 100f) * 0.45f
            val eps = ((0.4f + (smoothness / 100f) * 2.8f) * fidelityFactor).toDouble()
            val d = extractCompoundSvgPath(edges, eps, minArea = minArea, smoothStrength = smoothness / 100f, cornerFidelity = cornerFidelity)
            return if (d.isNotBlank()) {
                listOf(VectorPathItem(svgPathData = d, fillColor = 0xFF111827.toInt(), useEvenOdd = true))
            } else emptyList()
        } finally {
            rgba.release(); gray.release(); edges.release(); kernel.release()
        }
    }

    private fun extractCompoundSvgPath(
        binaryMask: Mat,
        epsilon: Double,
        minArea: Double,
        smoothStrength: Float,
        cornerFidelity: Float = 60f
    ): String {
        val contours = ArrayList<MatOfPoint>()
        val hierarchy = Mat()
        Imgproc.findContours(binaryMask, contours, hierarchy, Imgproc.RETR_CCOMP, Imgproc.CHAIN_APPROX_TC89_L1)
        val sb = StringBuilder()
        val approx = MatOfPoint2f()
        val src2f = MatOfPoint2f()

        try {
            for (c in contours) {
                val area = abs(Imgproc.contourArea(c))
                if (area < minArea) continue
                val rawPts = c.toArray()
                // Sub-pixel weighted Chaikin relaxation before DP simplification for smooth organic curves
                val relaxed = if (smoothStrength > 0.25f && rawPts.size >= 6) {
                    val alpha = (smoothStrength * 0.28).coerceIn(0.05, 0.25)
                    Array(rawPts.size) { idx ->
                        val prev = rawPts[(idx - 1 + rawPts.size) % rawPts.size]
                        val cur = rawPts[idx]
                        val next = rawPts[(idx + 1) % rawPts.size]
                        Point(
                            cur.x * (1.0 - 2.0 * alpha) + (prev.x + next.x) * alpha,
                            cur.y * (1.0 - 2.0 * alpha) + (prev.y + next.y) * alpha
                        )
                    }
                } else rawPts
                src2f.fromArray(*relaxed)
                Imgproc.approxPolyDP(src2f, approx, epsilon.coerceAtLeast(0.25), true)
                val pts = approx.toArray()
                if (pts.size < 3) continue
                appendSmoothClosedPolygon(sb, pts, smoothStrength, cornerFidelity)
            }
        } finally {
            contours.forEach { it.release() }
            hierarchy.release()
            approx.release()
            src2f.release()
        }
        return sb.toString().trim()
    }

    private fun appendSmoothClosedPolygon(
        sb: StringBuilder,
        pts: Array<Point>,
        smoothStrength: Float,
        cornerFidelity: Float = 60f
    ) {
        val n = pts.size
        if (n < 3) return
        if (smoothStrength <= 0.08f) {
            sb.append(String.format(Locale.US, "M%.2f %.2f", pts[0].x, pts[0].y))
            for (i in 1 until n) {
                sb.append(String.format(Locale.US, " L%.2f %.2f", pts[i].x, pts[i].y))
            }
            sb.append(" Z ")
            return
        }

        // Cubic Bezier curve fitting with sharp-corner fidelity preservation
        val cornerCosThreshold = (-0.15 + (cornerFidelity.coerceIn(0f, 100f) / 100.0) * 0.72).coerceIn(-0.15, 0.58)
        val tension = (0.16 + smoothStrength * 0.24).coerceIn(0.14, 0.42)
        val isCorner = BooleanArray(n) { i ->
            val prev = pts[(i - 1 + n) % n]
            val cur = pts[i]
            val next = pts[(i + 1) % n]
            val v1x = cur.x - prev.x
            val v1y = cur.y - prev.y
            val v2x = next.x - cur.x
            val v2y = next.y - cur.y
            val len1 = hypot(v1x, v1y).coerceAtLeast(1e-4)
            val len2 = hypot(v2x, v2y).coerceAtLeast(1e-4)
            val dot = (v1x * v2x + v1y * v2y) / (len1 * len2)
            dot < cornerCosThreshold
        }

        sb.append(String.format(Locale.US, "M%.2f %.2f", pts[0].x, pts[0].y))
        for (i in 0 until n) {
            val p0 = pts[(i - 1 + n) % n]
            val p1 = pts[i]
            val p2 = pts[(i + 1) % n]
            val p3 = pts[(i + 2) % n]

            val dx = p2.x - p1.x
            val dy = p2.y - p1.y
            val segLen = hypot(dx, dy)
            if (isCorner[i] && isCorner[(i + 1) % n] || segLen < 1.2) {
                sb.append(String.format(Locale.US, " L%.2f %.2f", p2.x, p2.y))
            } else {
                val c1x = if (isCorner[i]) p1.x + dx * 0.22 else p1.x + (p2.x - p0.x) * tension * 0.5
                val c1y = if (isCorner[i]) p1.y + dy * 0.22 else p1.y + (p2.y - p0.y) * tension * 0.5
                val nextIdx = (i + 1) % n
                val c2x = if (isCorner[nextIdx]) p2.x - dx * 0.22 else p2.x - (p3.x - p1.x) * tension * 0.5
                val c2y = if (isCorner[nextIdx]) p2.y - dy * 0.22 else p2.y - (p3.y - p1.y) * tension * 0.5
                sb.append(String.format(Locale.US, " C%.2f %.2f %.2f %.2f %.2f %.2f", c1x, c1y, c2x, c2y, p2.x, p2.y))
            }
        }
        sb.append(" Z ")
    }

    private fun fallbackGridTrace(
        bmp: Bitmap,
        mode: VectorizeMode,
        colorCount: Int,
        removeBackground: Boolean,
        threshold: Float = 128f,
        invert: Boolean = false,
        grayscale: Boolean = false
    ): List<VectorPathItem> {
        val w = bmp.width
        val h = bmp.height
        val fg = buildForegroundMask(bmp, removeBackground)
        val step = 8
        val quant = maxOf(1, 256 / colorCount.coerceIn(2, 16))
        val byColor = HashMap<Int, StringBuilder>()
        for (y in 0 until h step step) {
            for (x in 0 until w step step) {
                val idx = y * w + x
                if (!fg[idx]) continue
                val c = bmp.getPixel(x, y)
                val rRaw = (c shr 16) and 0xFF
                val gRaw = (c shr 8) and 0xFF
                val bRaw = c and 0xFF
                val lum = 0.299f * rRaw + 0.587f * gRaw + 0.114f * bRaw
                val col = when (mode) {
                    VectorizeMode.SILHOUETTE -> if (invert) Color.WHITE else Color.BLACK
                    VectorizeMode.LOGO_BW, VectorizeMode.LINE_ART -> {
                        val isDark = lum < threshold
                        val hit = if (invert) !isDark else isDark
                        if (!hit) continue
                        if (invert) Color.WHITE else Color.BLACK
                    }
                    VectorizeMode.COLOR_VECTOR -> if (grayscale) {
                        val q = (lum.roundToInt() / quant) * quant
                        Color.rgb(q.coerceIn(0, 255), q.coerceIn(0, 255), q.coerceIn(0, 255))
                    } else {
                        Color.rgb((rRaw / quant) * quant, (gRaw / quant) * quant, (bRaw / quant) * quant)
                    }
                }
                val sb = byColor.getOrPut(col) { StringBuilder() }
                val rw = minOf(step, w - x)
                val rh = minOf(step, h - y)
                sb.append("M$x $y h$rw v$rh h-$rw Z ")
            }
        }
        return byColor.entries.map { (col, sb) -> VectorPathItem(sb.toString().trim(), col) }
    }

    fun buildSvgDocument(paths: List<VectorPathItem>, width: Float, height: Float): String {
        val wStr = String.format(Locale.US, "%.2f", width.coerceAtLeast(1f))
        val hStr = String.format(Locale.US, "%.2f", height.coerceAtLeast(1f))
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 $wStr $hStr\" width=\"$wStr\" height=\"$hStr\">\n")
        for (item in paths) {
            if (item.svgPathData.isBlank()) continue
            val hexFill = String.format(Locale.US, "#%06X", item.fillColor and 0xFFFFFF)
            val fillOpacity = ((item.fillColor ushr 24) and 0xFF) / 255f
            val fillRule = if (item.useEvenOdd) " fill-rule=\"evenodd\"" else ""
            val opAttr = if (fillOpacity < 0.995f) String.format(Locale.US, " fill-opacity=\"%.3f\"", fillOpacity) else ""
            val strokeAttr = if (item.strokeColor != null && item.strokeWidth > 0f) {
                String.format(Locale.US, " stroke=\"#%06X\" stroke-width=\"%.2f\" stroke-linejoin=\"round\" stroke-linecap=\"round\"", item.strokeColor and 0xFFFFFF, item.strokeWidth)
            } else ""
            sb.append("  <path d=\"${item.svgPathData}\" fill=\"$hexFill\"$opAttr$fillRule$strokeAttr/>\n")
        }
        sb.append("</svg>\n")
        return sb.toString()
    }

    suspend fun saveStandaloneSvg(
        context: Context,
        paths: List<VectorPathItem>,
        width: Float,
        height: Float
    ): Pair<ExportResult, Intent?> = saveStandaloneVector(context, paths, width, height, org.lumalab.app.model.ExportFormat.SVG)

    suspend fun saveStandaloneVector(
        context: Context,
        paths: List<VectorPathItem>,
        width: Float,
        height: Float,
        format: org.lumalab.app.model.ExportFormat
    ): Pair<ExportResult, Intent?> = withContext(Dispatchers.IO) {
        val ext = format.extension
        val fileName = "vector_${System.currentTimeMillis()}.$ext"
        try {
            val bytes: ByteArray = when (format) {
                org.lumalab.app.model.ExportFormat.EPS -> UniversalExporters.exportVectorPathsToEps(paths, width, height).toByteArray(Charsets.UTF_8)
                org.lumalab.app.model.ExportFormat.AI -> UniversalExporters.exportVectorPathsToAi(context, paths, width, height)
                else -> buildSvgDocument(paths, width, height).toByteArray(Charsets.UTF_8)
            }
            val outFile = if (PixelLabStorage.ensureLumaLabDirs(context)) {
                val targetDir = PixelLabStorage.exportDirForFormat(format).apply { mkdirs() }
                File(targetDir, fileName)
            } else {
                val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
                File(exportsDir, fileName)
            }
            outFile.writeBytes(bytes)
            PixelLabStorage.scanFile(context, outFile, format.mimeType)

            val shareFile = if (outFile.parentFile?.absolutePath?.startsWith(context.cacheDir.absolutePath) == true) {
                outFile
            } else {
                val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
                File(exportsDir, fileName).apply { writeBytes(bytes) }
            }
            val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", shareFile)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = format.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ExportResult(true, outFile.absolutePath) to shareIntent
        } catch (t: Throwable) {
            ExportResult(false, "", t.message ?: "Failed saving .$ext") to null
        }
    }

    /**
     * Parses an SVG path string (supporting compound subpaths separated by M/m/Z and cubic C/c,
     * quadratic Q/q, and H/V/L segments) into editable normalized Bezier contours preserving exact
     * cubic anchor control handles for the Pen Node Editor.
     */
    fun svgPathToBezierContours(
        svgPathData: String,
        srcW: Float,
        srcH: Float,
        maxNodesPerContour: Int = 48
    ): List<Pair<Boolean, List<org.lumalab.app.model.BezierNode>>> {
        if (svgPathData.isBlank()) return emptyList()
        val w = srcW.coerceAtLeast(1f)
        val h = srcH.coerceAtLeast(1f)
        data class MutableNode(
            var x: Float,
            var y: Float,
            var c1x: Float,
            var c1y: Float,
            var c2x: Float,
            var c2y: Float,
            var isSmooth: Boolean
        )

        val rawContours = ArrayList<Pair<Boolean, MutableList<MutableNode>>>()
        var current = ArrayList<MutableNode>()
        var isClosed = false
        var startX = 0f
        var startY = 0f

        fun finishSubpath(closed: Boolean) {
            if (current.size >= 2) {
                val first = current.first()
                val last = current.last()
                if (closed && current.size >= 3 &&
                    kotlin.math.hypot((last.x - first.x).toDouble(), (last.y - first.y).toDouble()) < 0.004
                ) {
                    first.c1x = last.c1x
                    first.c1y = last.c1y
                    current.removeAt(current.lastIndex)
                }
                if (current.size >= 2) {
                    rawContours.add(closed to current)
                }
            }
            current = ArrayList()
            isClosed = false
        }

        val tokens = Regex("""[MmLlHhVvCcQqSsTtZz]|[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?""")
            .findAll(svgPathData).map { it.value }.toList()
        var idx = 0
        var cmd = 'M'
        var cx = 0f
        var cy = 0f
        fun nextF(): Float? = tokens.getOrNull(idx++)?.toFloatOrNull()
        fun nx(px: Float) = (px / w).coerceIn(-0.1f, 1.1f)
        fun ny(py: Float) = (py / h).coerceIn(-0.1f, 1.1f)

        while (idx < tokens.size) {
            val t = tokens[idx]
            if (t.length == 1 && t[0].isLetter()) {
                val nc = t[0]
                idx++
                if (nc == 'Z' || nc == 'z') {
                    isClosed = true
                    cx = startX
                    cy = startY
                    finishSubpath(true)
                    continue
                }
                cmd = nc
                continue
            }
            when (cmd) {
                'M', 'm' -> {
                    if (current.isNotEmpty()) finishSubpath(isClosed)
                    val px = nextF() ?: break
                    val py = nextF() ?: break
                    if (cmd == 'm' && rawContours.isNotEmpty()) {
                        cx += px; cy += py
                    } else {
                        cx = px; cy = py
                    }
                    startX = cx; startY = cy
                    val ax = nx(cx); val ay = ny(cy)
                    current.add(MutableNode(ax, ay, ax, ay, ax, ay, false))
                    cmd = if (cmd == 'm') 'l' else 'L'
                }
                'L', 'l' -> {
                    val px = nextF() ?: break
                    val py = nextF() ?: break
                    if (cmd == 'l') { cx += px; cy += py } else { cx = px; cy = py }
                    val ax = nx(cx); val ay = ny(cy)
                    current.add(MutableNode(ax, ay, ax, ay, ax, ay, false))
                }
                'H', 'h' -> {
                    val px = nextF() ?: break
                    cx = if (cmd == 'h') cx + px else px
                    val ax = nx(cx); val ay = ny(cy)
                    current.add(MutableNode(ax, ay, ax, ay, ax, ay, false))
                }
                'V', 'v' -> {
                    val py = nextF() ?: break
                    cy = if (cmd == 'v') cy + py else py
                    val ax = nx(cx); val ay = ny(cy)
                    current.add(MutableNode(ax, ay, ax, ay, ax, ay, false))
                }
                'C', 'c' -> {
                    val x1 = nextF() ?: break; val y1 = nextF() ?: break
                    val x2 = nextF() ?: break; val y2 = nextF() ?: break
                    val ex = nextF() ?: break; val ey = nextF() ?: break
                    val ax1: Float; val ay1: Float
                    val ax2: Float; val ay2: Float
                    val aex: Float; val aey: Float
                    if (cmd == 'c') {
                        ax1 = cx + x1; ay1 = cy + y1
                        ax2 = cx + x2; ay2 = cy + y2
                        aex = cx + ex; aey = cy + ey
                    } else {
                        ax1 = x1; ay1 = y1
                        ax2 = x2; ay2 = y2
                        aex = ex; aey = ey
                    }
                    cx = aex; cy = aey
                    val prev = current.lastOrNull()
                    if (prev != null) {
                        prev.c2x = nx(ax1)
                        prev.c2y = ny(ay1)
                        prev.isSmooth = true
                    }
                    val endX = nx(cx); val endY = ny(cy)
                    current.add(MutableNode(endX, endY, nx(ax2), ny(ay2), endX, endY, true))
                }
                'Q', 'q' -> {
                    val qx = nextF() ?: break; val qy = nextF() ?: break
                    val ex = nextF() ?: break; val ey = nextF() ?: break
                    val aqx = if (cmd == 'q') cx + qx else qx
                    val aqy = if (cmd == 'q') cy + qy else qy
                    val aex = if (cmd == 'q') cx + ex else ex
                    val aey = if (cmd == 'q') cy + ey else ey
                    // Degree elevation: quadratic -> cubic control handles
                    val c1xPx = cx + (2f / 3f) * (aqx - cx)
                    val c1yPx = cy + (2f / 3f) * (aqy - cy)
                    val c2xPx = aex + (2f / 3f) * (aqx - aex)
                    val c2yPx = aey + (2f / 3f) * (aqy - aey)
                    cx = aex; cy = aey
                    current.lastOrNull()?.let { prev ->
                        prev.c2x = nx(c1xPx); prev.c2y = ny(c1yPx); prev.isSmooth = true
                    }
                    val endX = nx(cx); val endY = ny(cy)
                    current.add(MutableNode(endX, endY, nx(c2xPx), ny(c2yPx), endX, endY, true))
                }
                else -> idx++
            }
        }
        if (current.isNotEmpty()) finishSubpath(isClosed)

        return rawContours.map { (closed, nodes) ->
            val kept: List<MutableNode> = if (nodes.size > maxNodesPerContour) {
                val step = nodes.size.toFloat() / maxNodesPerContour.toFloat()
                List(maxNodesPerContour) { i ->
                    val orig = nodes[(i * step).toInt().coerceIn(0, nodes.lastIndex)]
                    val scale = 1f / step.coerceAtLeast(1f)
                    orig.copy(
                        c1x = orig.x + (orig.c1x - orig.x) * scale,
                        c1y = orig.y + (orig.c1y - orig.y) * scale,
                        c2x = orig.x + (orig.c2x - orig.x) * scale,
                        c2y = orig.y + (orig.c2y - orig.y) * scale
                    )
                }
            } else nodes
            closed to kept.map { n ->
                org.lumalab.app.model.BezierNode(
                    x = n.x.coerceIn(0f, 1f),
                    y = n.y.coerceIn(0f, 1f),
                    c1x = n.c1x.coerceIn(-0.15f, 1.15f),
                    c1y = n.c1y.coerceIn(-0.15f, 1.15f),
                    c2x = n.c2x.coerceIn(-0.15f, 1.15f),
                    c2y = n.c2y.coerceIn(-0.15f, 1.15f),
                    isSmooth = n.isSmooth
                )
            }
        }
    }
}
