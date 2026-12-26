package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lumalab.app.LumaLabApplication
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Rect as CvRect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.opencv.photo.Photo
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 100% Offline / Local Poster Decomposer Engine:
 * - Background cleanup via OpenCV Photo.inpaint (TELEA)
 * - Subject / Portrait cutout via ML Kit Selfie Segmentation + OpenCV refinement
 * - Square / Rounded Card / Banner / Circle detection via OpenCV Contours + real color sampling
 * - Multi-language Offline OCR (Malayalam + English + Arabic) via Tesseract4Android
 */
object LocalPosterDecomposer {

    data class ExtractedGraphicElement(
        val name: String,
        val bitmap: Bitmap,
        val rectNorm: RectF
    )

    private data class OcrTextLine(
        val text: String,
        val rect: RectF,
        val conf: Float
    )

    fun listInstalledOfflineOcrLangs(context: Context): List<String> {
        val assetLangs = runCatching {
            context.assets.list("tessdata")
                ?.filter { it.endsWith(".traineddata", ignoreCase = true) }
                ?.map { it.removeSuffix(".traineddata") }
                ?: emptyList()
        }.getOrDefault(emptyList())
        val localDir = File(context.filesDir, "ocr_root/tessdata")
        val diskLangs = localDir.listFiles { f -> f.isFile && f.name.endsWith(".traineddata", true) && f.length() > 10_000L }
            ?.map { it.name.removeSuffix(".traineddata") }
            ?: emptyList()
        return (assetLangs + diskLangs).distinct().sorted()
    }

    private fun ensureTessDataReady(context: Context): Pair<File, List<String>> {
        val rootDir = File(context.filesDir, "ocr_root").apply { mkdirs() }
        val tessDir = File(rootDir, "tessdata").apply { mkdirs() }
        val assetFiles = runCatching { context.assets.list("tessdata") }.getOrNull().orEmpty()
        for (fn in assetFiles) {
            if (!fn.endsWith(".traineddata", ignoreCase = true)) continue
            val outFile = File(tessDir, fn)
            if (!outFile.exists() || outFile.length() < 10_000L) {
                runCatching {
                    context.assets.open("tessdata/$fn").use { ins ->
                        FileOutputStream(outFile).use { outs -> ins.copyTo(outs) }
                    }
                }
            }
        }
        val readyLangs = tessDir.listFiles { f -> f.isFile && f.name.endsWith(".traineddata", true) && f.length() > 10_000L }
            ?.map { it.name.removeSuffix(".traineddata") }
            ?: emptyList()
        return rootDir to readyLangs
    }

    /**
     * Clean poster background using OpenCV Photo.inpaint(INPAINT_TELEA + INPAINT_NS).
     * Supports both normalized rectangular boxes AND exact pixel-level alpha masks (e.g. subject silhouette).
     * Automatically falls back to fast scanline inpainter if OpenCV isn't initialized.
     */
    fun inpaintPosterBackgroundWithOpenCv(
        source: Bitmap,
        boxesNorm: List<RectF>,
        maxSide: Int = 1080,
        extraAlphaMask: ByteArray? = null,
        extraMaskW: Int = 0,
        extraMaskH: Int = 0
    ): Bitmap {
        val hasExtraMask = extraAlphaMask != null && extraMaskW > 0 && extraMaskH > 0 &&
            extraAlphaMask.size >= extraMaskW * extraMaskH
        if (!LumaLabApplication.isOpenCvReady || (boxesNorm.isEmpty() && !hasExtraMask)) {
            return AiStudioEngine.inpaintPosterRegionsOffline(source, boxesNorm)
        }
        val sc = min(1f, maxSide.toFloat() / max(source.width, source.height).coerceAtLeast(1).toFloat())
        val w = (source.width * sc).roundToInt().coerceAtLeast(32)
        val h = (source.height * sc).roundToInt().coerceAtLeast(32)
        val work = if (sc < 0.99f) Bitmap.createScaledBitmap(source, w, h, true) else source.copy(Bitmap.Config.ARGB_8888, false)

        val rgba = Mat()
        val rgb = Mat()
        val mask = Mat.zeros(h, w, CvType.CV_8UC1)
        val dilated = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(11.0, 11.0))
        val outRgb = Mat()
        val outRgba = Mat()
        return try {
            Utils.bitmapToMat(work, rgba)
            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
            val pad = max(6, (min(w, h) * 0.014f).roundToInt())
            for (b in boxesNorm) {
                val x0 = ((b.left * w).roundToInt() - pad).coerceIn(0, w - 1)
                val y0 = ((b.top * h).roundToInt() - pad).coerceIn(0, h - 1)
                val x1 = ((b.right * w).roundToInt() + pad).coerceIn(0, w - 1)
                val y1 = ((b.bottom * h).roundToInt() + pad).coerceIn(0, h - 1)
                if (x1 > x0 && y1 > y0) {
                    Imgproc.rectangle(mask, Point(x0.toDouble(), y0.toDouble()), Point(x1.toDouble(), y1.toDouble()), Scalar(255.0), -1)
                }
            }
            if (hasExtraMask && extraAlphaMask != null) {
                val mRaw = Mat(extraMaskH, extraMaskW, CvType.CV_8UC1)
                val mResized = Mat()
                val mBin = Mat()
                try {
                    mRaw.put(0, 0, extraAlphaMask)
                    Imgproc.resize(mRaw, mResized, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
                    Imgproc.threshold(mResized, mBin, 45.0, 255.0, Imgproc.THRESH_BINARY)
                    Core.bitwise_or(mask, mBin, mask)
                } finally {
                    mRaw.release(); mResized.release(); mBin.release()
                }
            }
            Imgproc.dilate(mask, dilated, kernel)
            // 2-Stage Multi-Scale Inpainting (TELEA + NS) for ghost-free clean poster backgrounds
            val sw = (w * 0.40f).roundToInt().coerceAtLeast(32)
            val sh = (h * 0.40f).roundToInt().coerceAtLeast(32)
            val smallRgb = Mat(); val smallMask = Mat(); val smallInpainted = Mat()
            val upRgb = Mat(); val stage1 = Mat(); val eroded = Mat(); val seamMask = Mat()
            val seamKernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(7.0, 7.0))
            try {
                Imgproc.resize(rgb, smallRgb, Size(sw.toDouble(), sh.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
                Imgproc.resize(dilated, smallMask, Size(sw.toDouble(), sh.toDouble()), 0.0, 0.0, Imgproc.INTER_NEAREST)
                Photo.inpaint(smallRgb, smallMask, smallInpainted, 12.0, Photo.INPAINT_TELEA)
                Imgproc.resize(smallInpainted, upRgb, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_CUBIC)
                rgb.copyTo(stage1)
                upRgb.copyTo(stage1, dilated)
                Imgproc.erode(dilated, eroded, seamKernel)
                Core.subtract(dilated, eroded, seamMask)
                Photo.inpaint(stage1, seamMask, outRgb, 6.0, Photo.INPAINT_NS)
            } finally {
                smallRgb.release(); smallMask.release(); smallInpainted.release()
                upRgb.release(); stage1.release(); eroded.release(); seamMask.release(); seamKernel.release()
            }
            Imgproc.cvtColor(outRgb, outRgba, Imgproc.COLOR_RGB2RGBA)
            val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(outRgba, outBmp)
            outBmp
        } catch (_: Throwable) {
            AiStudioEngine.inpaintPosterRegionsOffline(source, boxesNorm)
        } finally {
            if (work !== source && !work.isRecycled) work.recycle()
            rgba.release(); rgb.release(); mask.release(); dilated.release()
            kernel.release(); outRgb.release(); outRgba.release()
        }
    }

    private fun toHex(color: Int): String = String.format("#%06X", color and 0x00FFFFFF)

    private fun sampleDominantBorderHex(bmp: Bitmap): String {
        val w = bmp.width; val h = bmp.height
        var sr = 0L; var sg = 0L; var sb = 0L; var cnt = 0L
        val stepX = max(1, w / 24); val stepY = max(1, h / 24)
        for (x in 0 until w step stepX) {
            for (y in listOf(2.coerceAtMost(h - 1), (h - 3).coerceAtLeast(0))) {
                val c = bmp.getPixel(x, y)
                sr += Color.red(c); sg += Color.green(c); sb += Color.blue(c); cnt++
            }
        }
        for (y in 0 until h step stepY) {
            for (x in listOf(2.coerceAtMost(w - 1), (w - 3).coerceAtLeast(0))) {
                val c = bmp.getPixel(x, y)
                sr += Color.red(c); sg += Color.green(c); sb += Color.blue(c); cnt++
            }
        }
        if (cnt == 0L) return "#111827"
        return toHex(Color.rgb((sr / cnt).toInt(), (sg / cnt).toInt(), (sb / cnt).toInt()))
    }

    /** Samples real text ink color inside a bounding rect by picking pixels farthest from the box border background. */
    private fun sampleTextInkColor(bmp: Bitmap, rect: RectF): String {
        val w = bmp.width; val h = bmp.height
        val x0 = (rect.left * w).toInt().coerceIn(0, w - 1)
        val y0 = (rect.top * h).toInt().coerceIn(0, h - 1)
        val x1 = (rect.right * w).toInt().coerceIn(x0 + 1, w)
        val y1 = (rect.bottom * h).toInt().coerceIn(y0 + 1, h)

        // Average border pixels just outside/on edges to estimate local background
        var br = 0L; var bg = 0L; var bb = 0L; var bCnt = 0L
        val bx0 = (x0 - 2).coerceAtLeast(0); val bx1 = (x1 + 1).coerceAtMost(w - 1)
        val by0 = (y0 - 2).coerceAtLeast(0); val by1 = (y1 + 1).coerceAtMost(h - 1)
        val sx = max(1, (bx1 - bx0) / 16)
        for (x in bx0..bx1 step sx) {
            val c1 = bmp.getPixel(x, by0); val c2 = bmp.getPixel(x, by1)
            br += Color.red(c1) + Color.red(c2)
            bg += Color.green(c1) + Color.green(c2)
            bb += Color.blue(c1) + Color.blue(c2)
            bCnt += 2
        }
        val bgR = if (bCnt > 0) (br / bCnt).toInt() else 128
        val bgG = if (bCnt > 0) (bg / bCnt).toInt() else 128
        val bgB = if (bCnt > 0) (bb / bCnt).toInt() else 128

        // Collect interior pixels ranked by color distance from local background (top 22% = text ink)
        val samples = ArrayList<Pair<Int, Int>>()
        val stepX = max(1, (x1 - x0) / 36)
        val stepY = max(1, (y1 - y0) / 14)
        for (y in y0 until y1 step stepY) {
            for (x in x0 until x1 step stepX) {
                val c = bmp.getPixel(x, y)
                val dr = Color.red(c) - bgR
                val dg = Color.green(c) - bgG
                val db = Color.blue(c) - bgB
                val d2 = dr * dr + dg * dg + db * db
                samples.add(d2 to c)
            }
        }
        if (samples.isEmpty()) return "#FFFFFF"
        samples.sortByDescending { it.first }
        val takeN = max(1, (samples.size * 0.18f).roundToInt()).coerceAtMost(samples.size)
        var fr = 0L; var fg = 0L; var fb = 0L
        for (i in 0 until takeN) {
            val c = samples[i].second
            fr += Color.red(c); fg += Color.green(c); fb += Color.blue(c)
        }
        return toHex(Color.rgb((fr / takeN).toInt(), (fg / takeN).toInt(), (fb / takeN).toInt()))
    }

    private suspend fun detectOfflineSubject(source: Bitmap): Pair<AiDesignAction.ExtractPosterRegion?, RectF?> {
        return runCatching {
            val origW = source.width.coerceAtLeast(1)
            val origH = source.height.coerceAtLeast(1)
            val sc = min(1f, 512f / max(origW, origH).toFloat())
            val sw = (origW * sc).roundToInt().coerceAtLeast(16)
            val sh = (origH * sc).roundToInt().coerceAtLeast(16)
            val work = if (sc < 0.99f) Bitmap.createScaledBitmap(source, sw, sh, true) else source
            val alpha = OpenCvEraseEngine.runOfflineAiAutoSegmentation(work, 35f)
            if (work !== source && !work.isRecycled) work.recycle()

            var minX = sw; var minY = sh; var maxX = -1; var maxY = -1; var fgCount = 0
            for (y in 0 until sh) {
                val row = y * sw
                for (x in 0 until sw) {
                    val a = alpha[row + x].toInt() and 0xFF
                    if (a > 95) {
                        fgCount++
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
            val cov = fgCount.toFloat() / (sw * sh).coerceAtLeast(1).toFloat()
            if (maxX <= minX || maxY <= minY || cov < 0.04f || cov > 0.72f) {
                return@runCatching null to null
            }
            val l = (minX.toFloat() / sw).coerceIn(0f, 0.96f)
            val t = (minY.toFloat() / sh).coerceIn(0f, 0.96f)
            val r = ((maxX + 1).toFloat() / sw).coerceIn(l + 0.04f, 1f)
            val b = ((maxY + 1).toFloat() / sh).coerceIn(t + 0.04f, 1f)
            val rect = RectF(l, t, r, b)
            val act = AiDesignAction.ExtractPosterRegion(
                name = "Subject Cutout",
                xNorm = rect.centerX(),
                yNorm = rect.centerY(),
                widthNorm = rect.width(),
                heightNorm = rect.height(),
                removeBg = true
            )
            act to rect
        }.getOrDefault(null to null)
    }

    private fun rectIoU(a: RectF, b: RectF): Float {
        val ix0 = max(a.left, b.left); val iy0 = max(a.top, b.top)
        val ix1 = min(a.right, b.right); val iy1 = min(a.bottom, b.bottom)
        if (ix1 <= ix0 || iy1 <= iy0) return 0f
        val inter = (ix1 - ix0) * (iy1 - iy0)
        val union = a.width() * a.height() + b.width() * b.height() - inter
        return if (union > 0f) inter / union else 0f
    }

    private fun detectOfflineShapesWithBoxes(
        source: Bitmap,
        subjectRect: RectF?
    ): Pair<List<AiDesignAction.AddShape>, List<RectF>> {
        if (!LumaLabApplication.isOpenCvReady) return emptyList<AiDesignAction.AddShape>() to emptyList()
        val sc = min(1f, 720f / max(source.width, source.height).coerceAtLeast(1).toFloat())
        val w = (source.width * sc).roundToInt().coerceAtLeast(32)
        val h = (source.height * sc).roundToInt().coerceAtLeast(32)
        val work = if (sc < 0.99f) Bitmap.createScaledBitmap(source, w, h, true) else source

        val rgba = Mat(); val rgb = Mat(); val gray = Mat(); val blur = Mat()
        val edges = Mat(); val closed = Mat(); val hierarchy = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
        val contours = ArrayList<MatOfPoint>()
        val results = ArrayList<Pair<RectF, AiDesignAction.AddShape>>()

        return try {
            Utils.bitmapToMat(work, rgba)
            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.GaussianBlur(gray, blur, Size(5.0, 5.0), 0.0)
            Imgproc.Canny(blur, edges, 40.0, 130.0)
            Imgproc.morphologyEx(edges, closed, Imgproc.MORPH_CLOSE, kernel)
            Imgproc.findContours(closed, contours, hierarchy, Imgproc.RETR_TREE, Imgproc.CHAIN_APPROX_SIMPLE)

            val imgArea = (w * h).toDouble().coerceAtLeast(1.0)
            val sorted = contours.sortedByDescending { Imgproc.contourArea(it) }.take(60)

            for (cnt in sorted) {
                val area = Imgproc.contourArea(cnt)
                val areaFrac = area / imgArea
                if (areaFrac < 0.004 || areaFrac > 0.62) continue
                val cvR: CvRect = Imgproc.boundingRect(cnt)
                if (cvR.width < w * 0.04 || cvR.height < h * 0.018) continue
                if (cvR.width > w * 0.96 && cvR.height > h * 0.96) continue

                val rectArea = (cvR.width * cvR.height).toDouble().coerceAtLeast(1.0)
                val extent = area / rectArea
                if (extent < 0.66) continue

                val normRect = RectF(
                    cvR.x.toFloat() / w,
                    cvR.y.toFloat() / h,
                    (cvR.x + cvR.width).toFloat() / w,
                    (cvR.y + cvR.height).toFloat() / h
                )
                if (subjectRect != null && rectIoU(normRect, subjectRect) > 0.45f) continue
                if (results.any { rectIoU(it.first, normRect) > 0.50f }) continue

                // Check interior color uniformity (or smooth gradient) so natural photos aren't mistaken for UI cards
                val roi = rgb.submat(cvR)
                val meanMat = MatOfDouble(); val stdMat = MatOfDouble()
                Core.meanStdDev(roi, meanMat, stdMat)
                val meanArr = meanMat.toArray()
                val stdArr = stdMat.toArray()
                meanMat.release(); stdMat.release()
                if (meanArr.size < 3 || stdArr.size < 3) {
                    roi.release()
                    continue
                }
                val avgStd = (stdArr[0] + stdArr[1] + stdArr[2]) / 3.0
                if (avgStd > 72.0) {
                    roi.release()
                    continue
                }
                // Sample top vs bottom half for optional gradient reconstruction
                var gradHexEnd: String? = null
                var fillHex = toHex(Color.rgb(
                    meanArr[0].roundToInt().coerceIn(0, 255),
                    meanArr[1].roundToInt().coerceIn(0, 255),
                    meanArr[2].roundToInt().coerceIn(0, 255)
                ))
                if (cvR.height >= 12) {
                    val topRoi = roi.submat(0, cvR.height / 2, 0, cvR.width)
                    val botRoi = roi.submat(cvR.height / 2, cvR.height, 0, cvR.width)
                    val tm = Core.mean(topRoi).`val`
                    val bm = Core.mean(botRoi).`val`
                    topRoi.release(); botRoi.release()
                    val diff = abs(tm[0] - bm[0]) + abs(tm[1] - bm[1]) + abs(tm[2] - bm[2])
                    if (diff >= 30.0) {
                        fillHex = toHex(Color.rgb(
                            tm[0].roundToInt().coerceIn(0, 255),
                            tm[1].roundToInt().coerceIn(0, 255),
                            tm[2].roundToInt().coerceIn(0, 255)
                        ))
                        gradHexEnd = toHex(Color.rgb(
                            bm[0].roundToInt().coerceIn(0, 255),
                            bm[1].roundToInt().coerceIn(0, 255),
                            bm[2].roundToInt().coerceIn(0, 255)
                        ))
                    }
                }
                roi.release()

                val c2f = MatOfPoint2f(*cnt.toArray())
                val approx = MatOfPoint2f()
                val peri = Imgproc.arcLength(c2f, true)
                Imgproc.approxPolyDP(c2f, approx, 0.025 * peri, true)
                val vertices = approx.rows()
                c2f.release(); approx.release()

                val circularity = if (peri > 1.0) (4.0 * PI * area) / (peri * peri) else 0.0
                val aspect = cvR.width.toFloat() / cvR.height.coerceAtLeast(1).toFloat()
                val shapeType: String
                val cornerR: Float
                when {
                    circularity > 0.78 && aspect in 0.78f..1.28f -> {
                        shapeType = "CIRCLE"; cornerR = 0f
                    }
                    vertices == 4 && extent > 0.90 -> {
                        shapeType = "RECTANGLE"; cornerR = 0f
                    }
                    else -> {
                        shapeType = "ROUNDED_RECT"
                        cornerR = (min(cvR.width, cvR.height) * 0.18f).coerceIn(10f, 52f)
                    }
                }

                results.add(
                    normRect to AiDesignAction.AddShape(
                        shapeType = shapeType,
                        xNorm = normRect.centerX(),
                        yNorm = normRect.centerY(),
                        widthNorm = normRect.width(),
                        heightNorm = normRect.height(),
                        hexColor = fillHex,
                        cornerRadius = cornerR,
                        opacity = 0.96f,
                        rotation = 0f,
                        gradientHexEnd = gradHexEnd,
                        gradientAngle = 90f
                    )
                )
                if (results.size >= 10) break
            }
            results.map { it.second } to results.map { it.first }
        } catch (_: Throwable) {
            emptyList<AiDesignAction.AddShape>() to emptyList()
        } finally {
            if (work !== source && !work.isRecycled) work.recycle()
            contours.forEach { it.release() }
            rgba.release(); rgb.release(); gray.release(); blur.release()
            edges.release(); closed.release(); hierarchy.release(); kernel.release()
        }
    }

    /**
     * Detects distinct remaining graphic elements (icons, logos, badges, illustrations)
     * not covered by text, shapes, or main subject, and cuts out their local background cleanly.
     */
    fun detectOfflineGraphicElementsPublic(
        source: Bitmap,
        occupiedBoxes: List<RectF>,
        maxElements: Int = 6
    ): List<ExtractedGraphicElement> {
        if (!LumaLabApplication.isOpenCvReady) return emptyList()
        val sc = min(1f, 720f / max(source.width, source.height).coerceAtLeast(1).toFloat())
        val w = (source.width * sc).roundToInt().coerceAtLeast(32)
        val h = (source.height * sc).roundToInt().coerceAtLeast(32)
        val work = if (sc < 0.99f) Bitmap.createScaledBitmap(source, w, h, true) else source

        val rgba = Mat(); val rgb = Mat(); val gray = Mat(); val blur = Mat()
        val edges = Mat(); val closed = Mat(); val hierarchy = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(9.0, 9.0))
        val contours = ArrayList<MatOfPoint>()
        val picked = ArrayList<ExtractedGraphicElement>()

        return try {
            Utils.bitmapToMat(work, rgba)
            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.GaussianBlur(gray, blur, Size(3.0, 3.0), 0.0)
            Imgproc.Canny(blur, edges, 55.0, 165.0)
            Imgproc.morphologyEx(edges, closed, Imgproc.MORPH_CLOSE, kernel)
            Imgproc.findContours(closed, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)

            val imgArea = (w * h).toDouble().coerceAtLeast(1.0)
            val sorted = contours.sortedByDescending { Imgproc.contourArea(it) }.take(40)
            val pickedRects = ArrayList<RectF>()

            for (cnt in sorted) {
                val cvR = Imgproc.boundingRect(cnt)
                val boxArea = (cvR.width * cvR.height).toDouble() / imgArea
                if (boxArea < 0.005 || boxArea > 0.34) continue
                if (cvR.width < w * 0.045 || cvR.height < h * 0.045) continue
                if (cvR.width > w * 0.88 && cvR.height > h * 0.88) continue

                val normRect = RectF(
                    (cvR.x.toFloat() / w).coerceIn(0f, 0.98f),
                    (cvR.y.toFloat() / h).coerceIn(0f, 0.98f),
                    ((cvR.x + cvR.width).toFloat() / w).coerceIn(0.02f, 1f),
                    ((cvR.y + cvR.height).toFloat() / h).coerceIn(0.02f, 1f)
                )
                if (occupiedBoxes.any { rectIoU(it, normRect) > 0.28f }) continue
                if (pickedRects.any { rectIoU(it, normRect) > 0.35f }) continue

                val roi = rgb.submat(cvR)
                val meanMat = MatOfDouble(); val stdMat = MatOfDouble()
                Core.meanStdDev(roi, meanMat, stdMat)
                val stdArr = stdMat.toArray()
                roi.release(); meanMat.release(); stdMat.release()
                val avgStd = if (stdArr.size >= 3) (stdArr[0] + stdArr[1] + stdArr[2]) / 3.0 else 0.0
                if (avgStd < 18.0) continue

                val padX = (source.width * 0.012f).roundToInt().coerceAtLeast(2)
                val padY = (source.height * 0.012f).roundToInt().coerceAtLeast(2)
                val sx0 = ((normRect.left * source.width).roundToInt() - padX).coerceIn(0, source.width - 2)
                val sy0 = ((normRect.top * source.height).roundToInt() - padY).coerceIn(0, source.height - 2)
                val sx1 = ((normRect.right * source.width).roundToInt() + padX).coerceIn(sx0 + 2, source.width)
                val sy1 = ((normRect.bottom * source.height).roundToInt() + padY).coerceIn(sy0 + 2, source.height)
                val rawCrop = Bitmap.createBitmap(source, sx0, sy0, sx1 - sx0, sy1 - sy0)
                val cutout = stripBorderColorToTransparent(rawCrop)
                if (!rawCrop.isRecycled) rawCrop.recycle()

                pickedRects.add(normRect)
                picked.add(
                    ExtractedGraphicElement(
                        name = "Graphic Element ${picked.size + 1}",
                        bitmap = cutout,
                        rectNorm = RectF(
                            sx0.toFloat() / source.width,
                            sy0.toFloat() / source.height,
                            sx1.toFloat() / source.width,
                            sy1.toFloat() / source.height
                        )
                    )
                )
                if (picked.size >= maxElements) break
            }
            picked
        } catch (_: Throwable) {
            emptyList()
        } finally {
            if (work !== source && !work.isRecycled) work.recycle()
            contours.forEach { it.release() }
            rgba.release(); rgb.release(); gray.release(); blur.release()
            edges.release(); closed.release(); hierarchy.release(); kernel.release()
        }
    }

    /** Flood-fills transparent alpha inward from border pixels matching the crop perimeter background color. */
    private fun stripBorderColorToTransparent(crop: Bitmap): Bitmap {
        val w = crop.width.coerceAtLeast(1)
        val h = crop.height.coerceAtLeast(1)
        val px = IntArray(w * h)
        crop.getPixels(px, 0, w, 0, 0, w, h)
        var sr = 0L; var sg = 0L; var sb = 0L; var cnt = 0L
        for (x in 0 until w) {
            val c1 = px[x]; val c2 = px[(h - 1) * w + x]
            sr += Color.red(c1) + Color.red(c2)
            sg += Color.green(c1) + Color.green(c2)
            sb += Color.blue(c1) + Color.blue(c2)
            cnt += 2
        }
        for (y in 1 until h - 1) {
            val c1 = px[y * w]; val c2 = px[y * w + w - 1]
            sr += Color.red(c1) + Color.red(c2)
            sg += Color.green(c1) + Color.green(c2)
            sb += Color.blue(c1) + Color.blue(c2)
            cnt += 2
        }
        val bgR = (sr / cnt.coerceAtLeast(1L)).toInt()
        val bgG = (sg / cnt.coerceAtLeast(1L)).toInt()
        val bgB = (sb / cnt.coerceAtLeast(1L)).toInt()
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var qHead = 0
        var qTail = 0
        fun colorDist(c: Int): Int {
            val dr = Color.red(c) - bgR
            val dg = Color.green(c) - bgG
            val db = Color.blue(c) - bgB
            return abs(dr) + abs(dg) + abs(db)
        }
        fun push(idx: Int) {
            if (!visited[idx] && colorDist(px[idx]) <= 78) {
                visited[idx] = true
                queue[qTail++] = idx
            }
        }
        for (x in 0 until w) {
            push(x)
            push((h - 1) * w + x)
        }
        for (y in 1 until h - 1) {
            push(y * w)
            push(y * w + w - 1)
        }
        while (qHead < qTail) {
            val cur = queue[qHead++]
            val x = cur % w
            val y = cur / w
            val d = colorDist(px[cur])
            val alpha = if (d <= 44) 0 else (((d - 44f) / 34f) * 255f).roundToInt().coerceIn(0, 255)
            px[cur] = (alpha shl 24) or (px[cur] and 0x00FFFFFF)
            if (x > 0) push(cur - 1)
            if (x + 1 < w) push(cur + 1)
            if (y > 0) push(cur - w)
            if (y + 1 < h) push(cur + w)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    fun detectOfflineShapesPublic(
        source: Bitmap,
        subjectRect: RectF? = null
    ): List<AiDesignAction.AddShape> = detectOfflineShapesWithBoxes(source, subjectRect).first

    fun detectOfflineShapesWithBoxesPublic(
        source: Bitmap,
        subjectRect: RectF? = null
    ): Pair<List<AiDesignAction.AddShape>, List<RectF>> = detectOfflineShapesWithBoxes(source, subjectRect)

    fun sampleDominantBorderHexPublic(source: Bitmap): String = sampleDominantBorderHex(source)

    /**
     * Combines bundled Tesseract OCR (`mal+eng+ara`) + OpenCV morphological text-stroke detection
     * to locate all text/typography regions (including stylized headings, outlines & shadows).
     */
    fun detectTextBoxesForRemoval(
        context: Context,
        source: Bitmap,
        effortLevel: String = "High"
    ): List<RectF> {
        val boxes = ArrayList<RectF>()
        // 1. Tesseract OCR lines + words (lower confidence floor for display fonts)
        val (rootDir, readyLangs) = ensureTessDataReady(context)
        if (readyLangs.isNotEmpty()) {
            val langSpec = buildList {
                if ("mal" in readyLangs) add("mal")
                if ("eng" in readyLangs) add("eng")
                if ("ara" in readyLangs) add("ara")
                readyLangs.forEach { if (it !in this) add(it) }
            }.joinToString("+")
            val sc = min(1.5f, 1400f / max(source.width, source.height).coerceAtLeast(1).toFloat())
            val w = (source.width * sc).roundToInt().coerceAtLeast(64)
            val h = (source.height * sc).roundToInt().coerceAtLeast(64)
            val work = if (abs(sc - 1f) > 0.04f) Bitmap.createScaledBitmap(source, w, h, true) else source
            val tess = TessBaseAPI()
            try {
                if (tess.init(rootDir.absolutePath, langSpec)) {
                    tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
                    tess.setImage(work)
                    tess.getUTF8Text()
                    val iter = tess.getResultIterator()
                    if (iter != null) {
                        iter.begin()
                        val lvl = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE
                        do {
                            val txt = iter.getUTF8Text(lvl)?.trim().orEmpty()
                            val conf = iter.confidence(lvl)
                            val box = iter.getBoundingRect(lvl)
                            val valid = txt.count { it.isLetterOrDigit() || it.code in 0x0590..0x0DFF }
                            if (box != null && valid >= 1 && conf >= 20f) {
                                val bw = box.width().toFloat() / w
                                val bh = box.height().toFloat() / h
                                if (bw >= 0.02f && bh in 0.008f..0.42f) {
                                    boxes.add(
                                        RectF(
                                            (box.left.toFloat() / w).coerceIn(0f, 0.99f),
                                            (box.top.toFloat() / h).coerceIn(0f, 0.99f),
                                            (box.right.toFloat() / w).coerceIn(0.01f, 1f),
                                            (box.bottom.toFloat() / h).coerceIn(0.01f, 1f)
                                        )
                                    )
                                }
                            }
                        } while (iter.next(lvl))
                        iter.delete()
                    }
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { tess.recycle() }
                if (work !== source && !work.isRecycled) work.recycle()
            }
        }

        // 2. OpenCV high-contrast morphological text-stroke detector (catches stylized display typography)
        if (LumaLabApplication.isOpenCvReady) {
            val sc = min(1f, 960f / max(source.width, source.height).coerceAtLeast(1).toFloat())
            val w = (source.width * sc).roundToInt().coerceAtLeast(32)
            val h = (source.height * sc).roundToInt().coerceAtLeast(32)
            val work = if (sc < 0.99f) Bitmap.createScaledBitmap(source, w, h, true) else source
            val rgba = Mat(); val gray = Mat(); val grad = Mat(); val bw = Mat(); val closed = Mat()
            val morphK = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))
            val textK = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(17.0, 5.0))
            val hierarchy = Mat()
            val contours = ArrayList<MatOfPoint>()
            try {
                Utils.bitmapToMat(work, rgba)
                Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
                Imgproc.morphologyEx(gray, grad, Imgproc.MORPH_GRADIENT, morphK)
                Imgproc.threshold(grad, bw, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
                Imgproc.morphologyEx(bw, closed, Imgproc.MORPH_CLOSE, textK)
                Imgproc.findContours(closed, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
                for (ct in contours) {
                    val r = Imgproc.boundingRect(ct)
                    val ar = r.width.toFloat() / max(1, r.height)
                    val areaFrac = (r.width * r.height).toFloat() / (w * h).coerceAtLeast(1)
                    if (r.width >= 16 && r.height in 8..(h / 4) && ar >= 1.25f && areaFrac <= 0.25f) {
                        val nr = RectF(
                            (r.x.toFloat() / w).coerceIn(0f, 0.99f),
                            (r.y.toFloat() / h).coerceIn(0f, 0.99f),
                            ((r.x + r.width).toFloat() / w).coerceIn(0.01f, 1f),
                            ((r.y + r.height).toFloat() / h).coerceIn(0.01f, 1f)
                        )
                        if (boxes.none { rectIoU(it, nr) > 0.65f }) {
                            boxes.add(nr)
                        }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                if (work !== source && !work.isRecycled) work.recycle()
                contours.forEach { it.release() }
                rgba.release(); gray.release(); grad.release(); bw.release()
                closed.release(); morphK.release(); textK.release(); hierarchy.release()
            }
        }
        return boxes
    }

    private fun detectOfflineTexts(
        context: Context,
        source: Bitmap,
        canvasH: Int,
        effortLevel: String
    ): Pair<List<AiDesignAction.AddText>, List<RectF>> {
        val (rootDir, readyLangs) = ensureTessDataReady(context)
        if (readyLangs.isEmpty()) return emptyList<AiDesignAction.AddText>() to emptyList()

        val orderedLangs = buildList {
            if ("mal" in readyLangs) add("mal")
            if ("eng" in readyLangs) add("eng")
            if ("ara" in readyLangs) add("ara")
            readyLangs.forEach { if (it !in this) add(it) }
        }
        val langSpec = orderedLangs.joinToString("+")

        val targetMax = when (effortLevel.lowercase()) {
            "high" -> 1500f
            "low" -> 960f
            else -> 1240f
        }
        val sc = min(1.5f, targetMax / max(source.width, source.height).coerceAtLeast(1).toFloat())
        val w = (source.width * sc).roundToInt().coerceAtLeast(64)
        val h = (source.height * sc).roundToInt().coerceAtLeast(64)
        val work = if (abs(sc - 1f) > 0.04f) Bitmap.createScaledBitmap(source, w, h, true) else source

        val rawLines = ArrayList<OcrTextLine>()
        val tess = TessBaseAPI()
        try {
            val ok = tess.init(rootDir.absolutePath, langSpec)
            if (!ok) return emptyList<AiDesignAction.AddText>() to emptyList()
            tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
            tess.setImage(work)
            tess.getUTF8Text() // triggers full recognition

            val iter = tess.getResultIterator()
            if (iter != null) {
                iter.begin()
                val lvl = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE
                do {
                    val txt = iter.getUTF8Text(lvl)?.replace('\r', ' ')?.replace('\n', ' ')?.trim().orEmpty()
                    val conf = iter.confidence(lvl)
                    val box = iter.getBoundingRect(lvl)
                    val validLetters = txt.count { it.isLetterOrDigit() || it.code in 0x0590..0x0DFF }
                    if (box != null && txt.isNotBlank() && validLetters >= 2 && conf >= 36f) {
                        val bw = box.width().toFloat() / w
                        val bh = box.height().toFloat() / h
                        if (bw >= 0.03f && bh >= 0.012f && bh <= 0.35f) {
                            val r = RectF(
                                (box.left.toFloat() / w).coerceIn(0f, 0.99f),
                                (box.top.toFloat() / h).coerceIn(0f, 0.99f),
                                (box.right.toFloat() / w).coerceIn(0.01f, 1f),
                                (box.bottom.toFloat() / h).coerceIn(0.01f, 1f)
                            )
                            rawLines.add(OcrTextLine(txt, r, conf))
                        }
                    }
                } while (iter.next(lvl))
                iter.delete()
            }
        } catch (_: Throwable) {
            // gracefully return whatever was parsed
        } finally {
            runCatching { tess.recycle() }
            if (work !== source && !work.isRecycled) work.recycle()
        }

        if (rawLines.isEmpty()) return emptyList<AiDesignAction.AddText>() to emptyList()

        // Group closely stacked OCR lines of similar size & horizontal span into clean editable paragraphs
        rawLines.sortWith(compareBy<OcrTextLine> { it.rect.top }.thenBy { it.rect.left })
        val groups = ArrayList<MutableList<OcrTextLine>>()
        for (ln in rawLines) {
            val match = groups.firstOrNull { grp ->
                val last = grp.last()
                val avgH = (last.rect.height() + ln.rect.height()) * 0.5f
                val vGap = ln.rect.top - last.rect.bottom
                val hRatio = max(last.rect.height(), ln.rect.height()) / min(last.rect.height(), ln.rect.height()).coerceAtLeast(0.005f)
                val horizOverlap = min(last.rect.right, ln.rect.right) - max(last.rect.left, ln.rect.left) > -0.05f
                vGap >= -avgH * 0.3f && vGap <= avgH * 1.15f && hRatio <= 1.55f && horizOverlap
            }
            if (match != null) match.add(ln) else groups.add(mutableListOf(ln))
        }

        val actions = ArrayList<AiDesignAction.AddText>(groups.size)
        val boxes = ArrayList<RectF>(groups.size)
        for (grp in groups.take(18)) {
            val union = RectF(grp[0].rect)
            grp.forEach { union.union(it.rect) }
            val joinedText = grp.joinToString("\n") { it.text }
            val avgLineH = grp.map { it.rect.height() }.average().toFloat()
            val maxFontPx = (canvasH * 0.28f).coerceAtLeast(180f)
            val estFontPx = (avgLineH * canvasH * 0.84f).coerceIn(22f, maxFontPx)
            val topHalf = RectF(union.left, union.top, union.right, union.centerY())
            val botHalf = RectF(union.left, union.centerY(), union.right, union.bottom)
            val inkHex = sampleTextInkColor(source, topHalf)
            val botInkHex = sampleTextInkColor(source, botHalf)
            val topRgb = runCatching { Color.parseColor(inkHex) }.getOrDefault(Color.WHITE)
            val botRgb = runCatching { Color.parseColor(botInkHex) }.getOrDefault(topRgb)
            val colorDiff = abs(Color.red(topRgb) - Color.red(botRgb)) +
                abs(Color.green(topRgb) - Color.green(botRgb)) +
                abs(Color.blue(topRgb) - Color.blue(botRgb))
            val gradEnd = if (colorDiff >= 58) botInkHex else null

            // Estimate stroke weight (thin/regular/medium/bold/black) & slant from ink pixels inside union
            val (estWeight, estItalic) = estimateInkWeightAndSlant(source, union, topRgb)
            val isBoldEst = estWeight >= 600
            val avgCharsPerLine = grp.map { it.text.length }.average().toFloat().coerceAtLeast(1f)
            val charAspect = (union.width() / avgCharsPerLine) / avgLineH.coerceAtLeast(0.01f)
            val styleToken = when {
                charAspect < 0.36f && estWeight >= 600 -> "condensed"
                estWeight >= 850 && estFontPx >= 64f -> "display"
                else -> "sans"
            }
            val weightToken = when {
                estWeight >= 850 -> "black"
                estWeight >= 650 -> "bold"
                estWeight >= 500 -> "medium"
                estWeight <= 320 -> "light"
                else -> "regular"
            }

            val hasMal = joinedText.any { it.code in 0x0D00..0x0D7F }
            val hasAra = joinedText.any { it.code in 0x0600..0x06FF || it.code in 0xFE70..0xFEFF }
            val hasHin = joinedText.any { it.code in 0x0900..0x097F }
            val scriptToken = when {
                hasMal -> "malayalam"
                hasAra -> "arabic"
                hasHin -> "hindi"
                else -> "english"
            }
            val fontHint = "$scriptToken $styleToken $weightToken"

            val align = if (grp.size >= 2) {
                val leftVar = grp.maxOf { it.rect.left } - grp.minOf { it.rect.left }
                val centerVar = grp.maxOf { it.rect.centerX() } - grp.minOf { it.rect.centerX() }
                val rightVar = grp.maxOf { it.rect.right } - grp.minOf { it.rect.right }
                when {
                    centerVar <= leftVar && centerVar <= rightVar -> "CENTER"
                    rightVar < leftVar -> "RIGHT"
                    else -> "LEFT"
                }
            } else {
                when {
                    hasAra && union.left > 0.28f -> "RIGHT"
                    abs(union.centerX() - 0.5f) < 0.09f -> "CENTER"
                    union.left < 0.14f && union.right < 0.72f -> "LEFT"
                    union.right > 0.86f && union.left > 0.28f -> "RIGHT"
                    else -> "CENTER"
                }
            }
            val wNorm = (union.width() * 1.14f).coerceIn(0.16f, 0.94f)
            actions.add(
                AiDesignAction.AddText(
                    text = joinedText,
                    xNorm = union.centerX().coerceIn(0.05f, 0.95f),
                    yNorm = union.centerY().coerceIn(0.04f, 0.96f),
                    widthNorm = wNorm,
                    fontSize = estFontPx,
                    hexColor = inkHex,
                    isBold = isBoldEst,
                    alignment = align,
                    lineSpacing = 1.15f,
                    shadowEnabled = true,
                    isItalic = estItalic,
                    fontFamilyHint = fontHint,
                    gradientHexEnd = gradEnd,
                    weightHint = estWeight
                )
            )
            boxes.add(union)
        }
        return actions to boxes
    }

    /** Estimates font weight (300..900) and italic slant from ink pixel density & run-lengths inside text box. */
    private fun estimateInkWeightAndSlant(bmp: Bitmap, rect: RectF, inkRgb: Int): Pair<Int, Boolean> {
        val w = bmp.width; val h = bmp.height
        val x0 = (rect.left * w).toInt().coerceIn(0, w - 1)
        val y0 = (rect.top * h).toInt().coerceIn(0, h - 1)
        val x1 = (rect.right * w).toInt().coerceIn(x0 + 1, w)
        val y1 = (rect.bottom * h).toInt().coerceIn(y0 + 1, h)
        val ir = Color.red(inkRgb); val ig = Color.green(inkRgb); val ib = Color.blue(inkRgb)
        val bw = (x1 - x0).coerceAtLeast(1)
        val bh = (y1 - y0).coerceAtLeast(1)
        val stepX = max(1, bw / 48)
        val stepY = max(1, bh / 20)
        var totalSamples = 0
        var inkHits = 0
        var topSumX = 0L; var topCnt = 0L
        var botSumX = 0L; var botCnt = 0L
        val midY = (y0 + y1) / 2
        for (y in y0 until y1 step stepY) {
            for (x in x0 until x1 step stepX) {
                totalSamples++
                val c = bmp.getPixel(x, y)
                val dist = abs(Color.red(c) - ir) + abs(Color.green(c) - ig) + abs(Color.blue(c) - ib)
                if (dist <= 95) {
                    inkHits++
                    if (y < midY) { topSumX += x; topCnt++ } else { botSumX += x; botCnt++ }
                }
            }
        }
        val density = inkHits.toFloat() / totalSamples.coerceAtLeast(1).toFloat()
        val weight = when {
            density >= 0.44f -> 900
            density >= 0.34f -> 700
            density >= 0.25f -> 500
            density <= 0.16f -> 300
            else -> 400
        }
        val isItalic = if (topCnt > 6 && botCnt > 6) {
            val shift = (topSumX.toFloat() / topCnt) - (botSumX.toFloat() / botCnt)
            shift > bh * 0.10f
        } else false
        return weight to isItalic
    }

    /**
     * Full 100% Offline Poster Decomposition:
     * Background (OpenCV TELEA Inpaint) + Shapes (OpenCV) + Subject Cutout (ML Kit/OpenCV) + Texts (Tesseract mal/eng/ara)
     */
    suspend fun decomposeOffline(
        context: Context,
        source: Bitmap,
        canvasW: Int,
        canvasH: Int,
        effortLevel: String = "Medium"
    ): AiCommandResult = withContext(Dispatchers.Default) {
        if (source.isRecycled || source.width <= 4 || source.height <= 4) {
            return@withContext AiCommandResult(false, "Invalid image for offline decomposition.")
        }
        runCatching {
            val actions = ArrayList<AiDesignAction>()
            actions.add(AiDesignAction.ClearCanvas(true))

            val domHex = sampleDominantBorderHex(source)
            actions.add(AiDesignAction.ExtractPosterBackground(fallbackHexColor = domHex, useGeminiClean = false))

            val (subjAct, subjRect) = detectOfflineSubject(source)
            val (shapes, shapeBoxes) = detectOfflineShapesWithBoxes(source, subjRect)
            val (texts, textBoxes) = detectOfflineTexts(context, source, canvasH, effortLevel)
            val occupied = ArrayList<RectF>(textBoxes.size + shapeBoxes.size + 1).apply {
                addAll(textBoxes)
                addAll(shapeBoxes)
                if (subjRect != null) add(subjRect)
            }
            val graphics = detectOfflineGraphicElementsPublic(source, occupied, maxElements = 5)
            val graphicActs = graphics.map { g ->
                if (!g.bitmap.isRecycled) g.bitmap.recycle()
                AiDesignAction.ExtractPosterRegion(
                    name = g.name,
                    xNorm = g.rectNorm.centerX(),
                    yNorm = g.rectNorm.centerY(),
                    widthNorm = g.rectNorm.width(),
                    heightNorm = g.rectNorm.height(),
                    removeBg = true
                )
            }

            actions.addAll(shapes)
            actions.addAll(graphicActs)
            if (subjAct != null) actions.add(subjAct)
            actions.addAll(texts)

            val ocrLangs = listInstalledOfflineOcrLangs(context)
            val summaryParts = buildList {
                add("1 Clean BG")
                if (shapes.isNotEmpty()) add("${shapes.size} Shapes")
                if (graphicActs.isNotEmpty()) add("${graphicActs.size} Graphics")
                if (subjAct != null) add("1 Subject")
                if (texts.isNotEmpty()) add("${texts.size} Texts")
            }
            val note = if (texts.isEmpty() && ocrLangs.isEmpty()) {
                "Offline Full Editable ready (${summaryParts.joinToString(", ")}). Note: Offline OCR data missing, so text blocks were not extracted."
            } else {
                "100% Offline Full Editable പൂർത്തിയായി! Extracted: ${summaryParts.joinToString(" • ")} (OCR: ${ocrLangs.joinToString("+").ifBlank { "none" }}). ഇനി ഓരോ ലെയറും ടാപ്പ് ചെയ്ത് എഡിറ്റ് ചെയ്യാം."
            }
            AiCommandResult(
                success = true,
                message = note,
                actions = actions,
                stepSummary = "Offline Local AI • Full Editable"
            )
        }.getOrElse { err ->
            AiCommandResult(false, "Offline decomposition error: ${err.message ?: "unknown error"}")
        }
    }
}
