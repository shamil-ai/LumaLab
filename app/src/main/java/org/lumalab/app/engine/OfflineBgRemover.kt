package org.lumalab.app.engine

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lumalab.app.LumaLabApplication
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect as CvRect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 100% Offline 1-Tap Background Remover:
 * Uses OpenCV GrabCut + center-saliency seed + morphological edge feathering,
 * with optional user Keep/Erase refinement mask support.
 */
object OfflineBgRemover {

    suspend fun removeBackground(
        source: Bitmap,
        featherPx: Float = 2.5f,
        userMaskHints: ByteArray? = null, // 0=auto, 1=forceFG, 2=forceBG (same w*h as maskHintW/H)
        maskHintW: Int = 0,
        maskHintH: Int = 0
    ): Result<Bitmap> = withContext(Dispatchers.Default) {
        runCatching {
            val origW = source.width.coerceAtLeast(1)
            val origH = source.height.coerceAtLeast(1)

            if (!LumaLabApplication.isOpenCvReady) {
                val alpha = OpenCvEraseEngine.runOfflineAiAutoSegmentation(source, 35f)
                return@runCatching applyAlphaMask(source, alpha)
            }

            // Work at <= 640px for instant < 400ms GrabCut on mobile CPUs, then feather & upscale alpha
            val sc = min(1f, 520f / max(origW, origH).toFloat())
            val sw = (origW * sc).roundToInt().coerceAtLeast(24)
            val sh = (origH * sc).roundToInt().coerceAtLeast(24)
            val small = if (sc < 0.99f) Bitmap.createScaledBitmap(source, sw, sh, true) else source

            val rgba = Mat()
            val rgb = Mat()
            val gcMask = Mat(sh, sw, CvType.CV_8UC1)
            val bgModel = Mat()
            val fgModel = Mat()
            val fgBin = Mat()
            val fgSure = Mat()
            val alphaFull = Mat()

            try {
                Utils.bitmapToMat(small, rgba)
                Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)

                val marginX = (sw * 0.08).toInt().coerceIn(2, sw / 4)
                val marginY = (sh * 0.08).toInt().coerceIn(2, sh / 4)
                val rect = CvRect(marginX, marginY, (sw - marginX * 2).coerceAtLeast(4), (sh - marginY * 2).coerceAtLeast(4))

                if (userMaskHints != null && maskHintW > 0 && maskHintH > 0) {
                    gcMask.setTo(Scalar(Imgproc.GC_PR_BGD.toDouble()))
                    val inner = Mat(gcMask, rect)
                    inner.setTo(Scalar(Imgproc.GC_PR_FGD.toDouble()))
                    inner.release()

                    val maskArr = ByteArray(sw * sh)
                    gcMask.get(0, 0, maskArr)
                    for (y in 0 until sh) {
                        val hy = ((y.toFloat() / sh) * maskHintH).toInt().coerceIn(0, maskHintH - 1)
                        for (x in 0 until sw) {
                            val hx = ((x.toFloat() / sw) * maskHintW).toInt().coerceIn(0, maskHintW - 1)
                            when (userMaskHints[hy * maskHintW + hx].toInt()) {
                                1 -> maskArr[y * sw + x] = Imgproc.GC_FGD.toByte()
                                2 -> maskArr[y * sw + x] = Imgproc.GC_BGD.toByte()
                            }
                        }
                    }
                    gcMask.put(0, 0, maskArr)
                    Imgproc.grabCut(rgb, gcMask, rect, bgModel, fgModel, 3, Imgproc.GC_INIT_WITH_MASK)
                } else {
                    Imgproc.grabCut(rgb, gcMask, rect, bgModel, fgModel, 3, Imgproc.GC_INIT_WITH_RECT)
                }

                Core.compare(gcMask, Scalar(Imgproc.GC_PR_FGD.toDouble()), fgBin, Core.CMP_EQ)
                Core.compare(gcMask, Scalar(Imgproc.GC_FGD.toDouble()), fgSure, Core.CMP_EQ)
                Core.bitwise_or(fgBin, fgSure, fgBin)

                // Clean tiny noise specks
                val openK = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))
                Imgproc.morphologyEx(fgBin, fgBin, Imgproc.MORPH_OPEN, openK)
                openK.release()

                Imgproc.resize(fgBin, alphaFull, Size(origW.toDouble(), origH.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
                if (featherPx > 0.3f) {
                    val k = (featherPx.roundToInt() * 2 + 1).coerceIn(3, 21)
                    Imgproc.GaussianBlur(alphaFull, alphaFull, Size(k.toDouble(), k.toDouble()), featherPx.toDouble())
                }

                val alphaBytes = ByteArray(origW * origH)
                alphaFull.get(0, 0, alphaBytes)
                applyAlphaMask(source, alphaBytes)
            } finally {
                if (small !== source && !small.isRecycled) small.recycle()
                rgba.release(); rgb.release(); gcMask.release()
                bgModel.release(); fgModel.release(); fgBin.release(); fgSure.release(); alphaFull.release()
            }
        }
    }

    private fun applyAlphaMask(source: Bitmap, alphaBytes: ByteArray): Bitmap {
        val w = source.width
        val h = source.height
        val px = IntArray(w * h)
        source.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val origA = (px[i] ushr 24) and 0xFF
            val maskA = alphaBytes.getOrElse(i) { 255.toByte() }.toInt() and 0xFF
            val finalA = (origA * maskA + 127) / 255
            px[i] = (finalA shl 24) or (px[i] and 0x00FFFFFF)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}
