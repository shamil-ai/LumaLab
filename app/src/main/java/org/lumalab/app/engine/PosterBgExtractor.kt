package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lumalab.app.LumaLabApplication
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Point
import org.opencv.core.Rect as CvRect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.opencv.photo.Photo
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * AI Poster Background Extractor:
 * 1. Detects text bounding boxes via bundled Tesseract OCR + OpenCV morphological text/edge detection
 * 2. Detects salient foreground subject via OpenCV GrabCut / segmentation
 * 3. Reconstructs a clean background using 2-stage OpenCV Photo.inpaint(INPAINT_TELEA) + smooth gradient seam blend
 */
object PosterBgExtractor {

    data class ExtractResult(
        val original: Bitmap,
        val cleanedBg: Bitmap,
        val detectedRegions: Int
    )

    suspend fun extractCleanBackground(
        context: Context,
        source: Bitmap,
        removeText: Boolean = true,
        removeSubject: Boolean = true,
        customBrushBoxesNorm: List<RectF> = emptyList(),
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<ExtractResult> = withContext(Dispatchers.Default) {
        runCatching {
            val origW = source.width.coerceAtLeast(1)
            val origH = source.height.coerceAtLeast(1)
            val maxSide = 1280
            val sc = min(1f, maxSide.toFloat() / max(origW, origH).toFloat())
            val w = (origW * sc).roundToInt().coerceAtLeast(64)
            val h = (origH * sc).roundToInt().coerceAtLeast(64)
            val work = if (sc < 0.99f) Bitmap.createScaledBitmap(source, w, h, true) else source.copy(Bitmap.Config.ARGB_8888, false)

            onProgress(0.15f, "Scanning text via Tesseract OCR...")
            val boxesNorm = ArrayList<RectF>()
            boxesNorm.addAll(customBrushBoxesNorm)

            if (removeText) {
                val ocrLines = runCatching { LocalPosterDecomposer.detectOcrLinesPublic(context, work) }.getOrNull().orEmpty()
                ocrLines.forEach { boxesNorm.add(it) }
            }

            if (!LumaLabApplication.isOpenCvReady) {
                onProgress(0.75f, "Inpainting regions...")
                val clean = AiStudioEngine.inpaintPosterRegionsOffline(work, boxesNorm)
                onProgress(1f, "Done")
                return@runCatching ExtractResult(work, clean, boxesNorm.size)
            }

            onProgress(0.40f, "Building text & salient subject mask...")
            val rgba = Mat()
            val rgb = Mat()
            val gray = Mat()
            val grad = Mat()
            val mask = Mat.zeros(h, w, CvType.CV_8UC1)
            val outRgb = Mat()
            val outRgba = Mat()

            try {
                Utils.bitmapToMat(work, rgba)
                Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)

                // Add OCR boxes (dilated ~10px)
                val pad = max(8, (min(w, h) * 0.015f).roundToInt())
                for (b in boxesNorm) {
                    val x0 = ((b.left * w).roundToInt() - pad).coerceIn(0, w - 1)
                    val y0 = ((b.top * h).roundToInt() - pad).coerceIn(0, h - 1)
                    val x1 = ((b.right * w).roundToInt() + pad).coerceIn(0, w - 1)
                    val y1 = ((b.bottom * h).roundToInt() + pad).coerceIn(0, h - 1)
                    if (x1 > x0 && y1 > y0) {
                        Imgproc.rectangle(mask, Point(x0.toDouble(), y0.toDouble()), Point(x1.toDouble(), y1.toDouble()), Scalar(255.0), -1)
                    }
                }

                // Supplement with high-contrast morphological text-stroke regions if few OCR boxes
                if (removeText && boxesNorm.size < 3) {
                    Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
                    val morphKernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))
                    val textKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(15.0, 5.0))
                    val bw = Mat(); val connected = Mat()
                    val contours = ArrayList<MatOfPoint>()
                    val hierarchy = Mat()
                    try {
                        Imgproc.morphologyEx(gray, grad, Imgproc.MORPH_GRADIENT, morphKernel)
                        Imgproc.threshold(grad, bw, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
                        Imgproc.morphologyEx(bw, connected, Imgproc.MORPH_CLOSE, textKernel)
                        Imgproc.findContours(connected, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
                        for (ct in contours) {
                            val r = Imgproc.boundingRect(ct)
                            val ar = r.width.toFloat() / max(1, r.height)
                            if (r.width > 18 && r.height in 8..(h / 5) && ar > 1.4f && r.width < w * 0.85f) {
                                val x0 = (r.x - 6).coerceIn(0, w - 1)
                                val y0 = (r.y - 6).coerceIn(0, h - 1)
                                val x1 = (r.x + r.width + 6).coerceIn(0, w - 1)
                                val y1 = (r.y + r.height + 6).coerceIn(0, h - 1)
                                Imgproc.rectangle(mask, Point(x0.toDouble(), y0.toDouble()), Point(x1.toDouble(), y1.toDouble()), Scalar(255.0), -1)
                            }
                            ct.release()
                        }
                    } finally {
                        morphKernel.release(); textKernel.release(); bw.release(); connected.release(); hierarchy.release()
                    }
                }

                // Add salient subject mask via OpenCV GrabCut on downscaled frame
                if (removeSubject) {
                    onProgress(0.60f, "Detecting foreground subject...")
                    val gW = 256
                    val gH = ((h.toFloat() / w) * gW).roundToInt().coerceIn(64, 320)
                    val smallRgb = Mat(); val gcMask = Mat(gH, gW, CvType.CV_8UC1); val bgM = Mat(); val fgM = Mat()
                    val fgBin = Mat(); val fgUp = Mat()
                    try {
                        Imgproc.resize(rgb, smallRgb, Size(gW.toDouble(), gH.toDouble()))
                        val rect = CvRect((gW * 0.14).toInt(), (gH * 0.12).toInt(), (gW * 0.72).toInt(), (gH * 0.76).toInt())
                        Imgproc.grabCut(smallRgb, gcMask, rect, bgM, fgM, 2, Imgproc.GC_INIT_WITH_RECT)
                        Core.compare(gcMask, Scalar(Imgproc.GC_PR_FGD.toDouble()), fgBin, Core.CMP_EQ)
                        val fgSure = Mat()
                        Core.compare(gcMask, Scalar(Imgproc.GC_FGD.toDouble()), fgSure, Core.CMP_EQ)
                        Core.bitwise_or(fgBin, fgSure, fgBin)
                        fgSure.release()

                        val fgRatio = Core.countNonZero(fgBin).toFloat() / (gW * gH).toFloat()
                        if (fgRatio in 0.04f..0.62f) {
                            Imgproc.resize(fgBin, fgUp, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_NEAREST)
                            val dilK = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(13.0, 13.0))
                            Imgproc.dilate(fgUp, fgUp, dilK)
                            dilK.release()
                            Core.bitwise_or(mask, fgUp, mask)
                        }
                    } catch (_: Throwable) {
                    } finally {
                        smallRgb.release(); gcMask.release(); bgM.release(); fgM.release(); fgBin.release(); fgUp.release()
                    }
                }

                onProgress(0.80f, "Inpainting clean background (TELEA)...")
                val dilK = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(11.0, 11.0))
                val dilated = Mat()
                Imgproc.dilate(mask, dilated, dilK)
                dilK.release()

                // Multi-scale TELEA inpaint for smooth gradient reconstruction without ghost edges
                val sw = (w * 0.35f).roundToInt().coerceAtLeast(32)
                val sh = (h * 0.35f).roundToInt().coerceAtLeast(32)
                val sRgb = Mat(); val sMask = Mat(); val sOut = Mat()
                val upOut = Mat(); val stage1 = Mat(); val seamMask = Mat(); val eroded = Mat()
                val seamK = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(9.0, 9.0))
                try {
                    Imgproc.resize(rgb, sRgb, Size(sw.toDouble(), sh.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
                    Imgproc.resize(dilated, sMask, Size(sw.toDouble(), sh.toDouble()), 0.0, 0.0, Imgproc.INTER_NEAREST)
                    Photo.inpaint(sRgb, sMask, sOut, 13.0, Photo.INPAINT_TELEA)
                    Imgproc.resize(sOut, upOut, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_CUBIC)
                    rgb.copyTo(stage1)
                    upOut.copyTo(stage1, dilated)
                    Imgproc.erode(dilated, eroded, seamK)
                    Core.subtract(dilated, eroded, seamMask)
                    Photo.inpaint(stage1, seamMask, outRgb, 6.0, Photo.INPAINT_TELEA)
                } finally {
                    sRgb.release(); sMask.release(); sOut.release(); upOut.release()
                    stage1.release(); seamMask.release(); eroded.release(); seamK.release()
                    dilated.release()
                }

                Imgproc.cvtColor(outRgb, outRgba, Imgproc.COLOR_RGB2RGBA)
                val cleaned = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Utils.matToBitmap(outRgba, cleaned)
                onProgress(1f, "Clean background ready!")
                ExtractResult(work, cleaned, boxesNorm.size)
            } finally {
                rgba.release(); rgb.release(); gray.release(); grad.release(); mask.release()
                outRgb.release(); outRgba.release()
            }
        }
    }
}
