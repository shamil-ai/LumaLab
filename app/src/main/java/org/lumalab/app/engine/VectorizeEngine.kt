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
        grayscale: Boolean = false
    ): VectorizeResult = withContext(Dispatchers.Default) {
        if (source.isRecycled || source.width <= 1 || source.height <= 1) {
            return@withContext VectorizeResult(emptyList(), 512f, 512f)
        }
        val safe = BitmapUtils.ensureSoftwareArgb8888(source)
        val maxSide = maxOf(safe.width, safe.height)
        val workScale = if (maxSide > 640) 640f / maxSide else 1f
        val ww = (safe.width * workScale).roundToInt().coerceIn(32, 640)
        val wh = (safe.height * workScale).roundToInt().coerceIn(32, 640)
        val workBmp = if (ww != safe.width || wh != safe.height) {
            Bitmap.createScaledBitmap(safe, ww, wh, true)
        } else safe

        val minContourArea = 6.0 + (despeckle.coerceIn(0f, 100f) * 2.4)
        try {
            if (!LumaLabApplication.isOpenCvReady) {
                return@withContext VectorizeResult(
                    fallbackGridTrace(workBmp, mode, colorCount, removeBackground, threshold, invert, grayscale),
                    ww.toFloat(),
                    wh.toFloat()
                )
            }
            val paths = try {
                when (mode) {
                    VectorizeMode.COLOR_VECTOR -> traceColorOpenCv(workBmp, colorCount.coerceIn(2, 32), smoothness, removeBackground, minContourArea, grayscale)
                    VectorizeMode.LOGO_BW -> traceBwLogoOpenCv(workBmp, smoothness, removeBackground, threshold, invert, minContourArea)
                    VectorizeMode.SILHOUETTE -> traceSilhouetteOpenCv(workBmp, smoothness, removeBackground, threshold, invert, minContourArea)
                    VectorizeMode.LINE_ART -> traceLineArtOpenCv(workBmp, smoothness, removeBackground, threshold, invert, minContourArea)
                }
            } catch (_: Throwable) {
                fallbackGridTrace(workBmp, mode, colorCount, removeBackground, threshold, invert, grayscale)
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
        grayscale: Boolean = false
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
            val sigmaColor = 25.0 + (smoothness / 100.0) * 55.0
            Imgproc.bilateralFilter(bgr, smooth, 7, sigmaColor, 35.0)

            val bgrBytes = ByteArray(w * h * 3)
            smooth.get(0, 0, bgrBytes)

            val maxSamples = 18000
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

            // Draw largest clusters first so small foreground details sit on top
            val sortedClusters = (0 until actualK).sortedByDescending { clusterCounts[it] }
            val eps = (0.45f + (smoothness / 100f) * 4.2f).toDouble()
            val outPaths = ArrayList<VectorPathItem>()
            val maskBytes = ByteArray(w * h)
            val maskMat = Mat(h, w, CvType.CV_8UC1)
            val morphKernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))

            try {
                for (c in sortedClusters) {
                    if (clusterCounts[c] < 12) continue
                    for (pxIdx in pixelCluster.indices) {
                        maskBytes[pxIdx] = if (pixelCluster[pxIdx] == c) (-1).toByte() else 0
                    }
                    maskMat.put(0, 0, maskBytes)
                    Imgproc.morphologyEx(maskMat, maskMat, Imgproc.MORPH_CLOSE, morphKernel)
                    val svgD = extractCompoundSvgPath(maskMat, eps, minArea = minArea, smoothStrength = smoothness / 100f)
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
        minArea: Double = 8.0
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

            val eps = (0.4f + (smoothness / 100f) * 3.8f).toDouble()
            val d = extractCompoundSvgPath(bin, eps, minArea = minArea, smoothStrength = smoothness / 100f)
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
        minArea: Double = 16.0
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

            val eps = (0.6f + (smoothness / 100f) * 4.5f).toDouble()
            val d = extractCompoundSvgPath(bin, eps, minArea = minArea, smoothStrength = smoothness / 100f)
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
        minArea: Double = 6.0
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

            val eps = (0.5f + (smoothness / 100f) * 3.0f).toDouble()
            val d = extractCompoundSvgPath(edges, eps, minArea = minArea, smoothStrength = smoothness / 100f)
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
        smoothStrength: Float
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
                src2f.fromArray(*c.toArray())
                Imgproc.approxPolyDP(src2f, approx, epsilon, true)
                val pts = approx.toArray()
                if (pts.size < 3) continue
                appendSmoothClosedPolygon(sb, pts, smoothStrength)
            }
        } finally {
            contours.forEach { it.release() }
            hierarchy.release()
            approx.release()
            src2f.release()
        }
        return sb.toString().trim()
    }

    private fun appendSmoothClosedPolygon(sb: StringBuilder, pts: Array<Point>, smoothStrength: Float) {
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

        // Smooth closed quadratic Bezier curve with sharp-corner preservation
        val startMidX = (pts[n - 1].x + pts[0].x) * 0.5
        val startMidY = (pts[n - 1].y + pts[0].y) * 0.5
        sb.append(String.format(Locale.US, "M%.2f %.2f", startMidX, startMidY))
        for (i in 0 until n) {
            val prev = pts[(i - 1 + n) % n]
            val cur = pts[i]
            val next = pts[(i + 1) % n]
            val midX = (cur.x + next.x) * 0.5
            val midY = (cur.y + next.y) * 0.5

            // Preserve crisp geometric corners when bend angle is sharp
            val v1x = cur.x - prev.x
            val v1y = cur.y - prev.y
            val v2x = next.x - cur.x
            val v2y = next.y - cur.y
            val len1 = hypot(v1x, v1y).coerceAtLeast(1e-4)
            val len2 = hypot(v2x, v2y).coerceAtLeast(1e-4)
            val dot = (v1x * v2x + v1y * v2y) / (len1 * len2)
            if (dot < 0.25 && smoothStrength < 0.78f) {
                sb.append(String.format(Locale.US, " L%.2f %.2f L%.2f %.2f", cur.x, cur.y, midX, midY))
            } else {
                sb.append(String.format(Locale.US, " Q%.2f %.2f %.2f %.2f", cur.x, cur.y, midX, midY))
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
}
