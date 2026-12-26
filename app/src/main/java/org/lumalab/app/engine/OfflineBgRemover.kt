package org.lumalab.app.engine

import android.graphics.Bitmap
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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 100% Offline 1-Tap Background Remover:
 * - Border background color prior + central foreground prior
 * - OpenCV GrabCut (5 iterations)
 * - Morphological open/close noise & hole cleanup
 * - Smooth alpha feathering (Edge Softness) + Keep/Erase user touch refinement
 */
object OfflineBgRemover {

    suspend fun removeBackground(
        source: Bitmap,
        featherPx: Float = 2.5f,
        userMaskHints: ByteArray? = null, // 0=auto, 1=Keep (GC_FGD), 2=Erase (GC_BGD)
        maskHintW: Int = 0,
        maskHintH: Int = 0
    ): Result<Bitmap> = withContext(Dispatchers.Default) {
        if (userMaskHints == null) {
            return@withContext BestQualityEngineSelector.removeBackgroundBestQuality(
                context = LumaLabApplication.instance,
                source = source,
                mode = AiCutoutMode.AUTO_SUBJECT,
                edgeRefine = (featherPx / 1.1f).roundToInt().coerceIn(0, 5),
                featherPx = featherPx
            ).map { it.bitmap }
        }
        runCatching {
            runHintGuidedGrabCut(source, featherPx, userMaskHints, maskHintW, maskHintH)
        }
    }

    internal suspend fun runHintGuidedGrabCut(
        source: Bitmap,
        featherPx: Float = 2.5f,
        userMaskHints: ByteArray? = null,
        maskHintW: Int = 0,
        maskHintH: Int = 0
    ): Bitmap = withContext(Dispatchers.Default) {
        run {
            val origW = source.width.coerceAtLeast(1)
            val origH = source.height.coerceAtLeast(1)

            if (!LumaLabApplication.isOpenCvReady) {
                val alpha = OpenCvEraseEngine.runOfflineAiAutoSegmentation(source, 35f)
                return@withContext applyAlphaMask(source, alpha)
            }

            // Bounded <= 560px working resolution for snappy non-blocking mobile GrabCut
            val sc = min(1f, 560f / max(origW, origH).toFloat())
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

                val smallPx = IntArray(sw * sh)
                small.getPixels(smallPx, 0, sw, 0, 0, sw, sh)

                // 1. Sample border pixels to build background color prior
                var sumR = 0L
                var sumG = 0L
                var sumB = 0L
                var borderCount = 0
                val borderBand = max(2, min(sw, sh) / 28)
                for (y in 0 until sh) {
                    val isYBorder = y < borderBand || y >= sh - borderBand
                    for (x in 0 until sw) {
                        if (isYBorder || x < borderBand || x >= sw - borderBand) {
                            val c = smallPx[y * sw + x]
                            if (((c ushr 24) and 0xFF) > 16) {
                                sumR += (c ushr 16) and 0xFF
                                sumG += (c ushr 8) and 0xFF
                                sumB += c and 0xFF
                                borderCount++
                            }
                        }
                    }
                }
                val hasBorderPrior = borderCount > 0
                val bgR = if (hasBorderPrior) (sumR / borderCount).toInt() else 255
                val bgG = if (hasBorderPrior) (sumG / borderCount).toInt() else 255
                val bgB = if (hasBorderPrior) (sumB / borderCount).toInt() else 255

                var devSum = 0.0
                if (hasBorderPrior) {
                    for (y in 0 until sh) {
                        val isYBorder = y < borderBand || y >= sh - borderBand
                        for (x in 0 until sw) {
                            if (isYBorder || x < borderBand || x >= sw - borderBand) {
                                val c = smallPx[y * sw + x]
                                val dr = ((c ushr 16) and 0xFF) - bgR
                                val dg = ((c ushr 8) and 0xFF) - bgG
                                val db = (c and 0xFF) - bgB
                                devSum += sqrt((dr * dr + dg * dg + db * db).toDouble())
                            }
                        }
                    }
                }
                val avgBorderSpread = if (hasBorderPrior) (devSum / borderCount).toFloat() else 24f
                val bgMatchThreshold = (avgBorderSpread * 1.45f + 16f).coerceIn(18f, 52f)

                val marginX = (sw * 0.06).toInt().coerceIn(2, sw / 4)
                val marginY = (sh * 0.06).toInt().coerceIn(2, sh / 4)
                val rect = CvRect(marginX, marginY, (sw - marginX * 2).coerceAtLeast(4), (sh - marginY * 2).coerceAtLeast(4))

                // 2. Build hybrid mask: border prior + central foreground prior + user hints
                val maskArr = ByteArray(sw * sh)
                val cx = sw * 0.5f
                val cy = sh * 0.5f
                val invRx = 1f / (sw * 0.38f).coerceAtLeast(1f)
                val invRy = 1f / (sh * 0.40f).coerceAtLeast(1f)
                val outerPadX = max(2, sw / 24)
                val outerPadY = max(2, sh / 24)

                for (y in 0 until sh) {
                    val dy = (y - cy) * invRy
                    val isOuterY = y < outerPadY || y >= sh - outerPadY
                    for (x in 0 until sw) {
                        val idx = y * sw + x
                        val c = smallPx[idx]
                        val a = (c ushr 24) and 0xFF
                        if (a <= 12) {
                            maskArr[idx] = Imgproc.GC_BGD.toByte()
                            continue
                        }
                        val dr = ((c ushr 16) and 0xFF) - bgR
                        val dg = ((c ushr 8) and 0xFF) - bgG
                        val db = (c and 0xFF) - bgB
                        val distBg = sqrt((dr * dr + dg * dg + db * db).toFloat())

                        val isOuter = isOuterY || x < outerPadX || x >= sw - outerPadX
                        val dx = (x - cx) * invRx
                        val ellipDistSq = dx * dx + dy * dy

                        maskArr[idx] = when {
                            isOuter && (!hasBorderPrior || distBg <= bgMatchThreshold * 1.25f) -> Imgproc.GC_BGD.toByte()
                            hasBorderPrior && distBg <= bgMatchThreshold * 0.72f -> Imgproc.GC_PR_BGD.toByte()
                            ellipDistSq <= 0.38f && (!hasBorderPrior || distBg > bgMatchThreshold * 1.6f) -> Imgproc.GC_PR_FGD.toByte()
                            ellipDistSq <= 1.0f -> Imgproc.GC_PR_FGD.toByte()
                            else -> Imgproc.GC_PR_BGD.toByte()
                        }
                    }
                }

                if (userMaskHints != null && maskHintW > 0 && maskHintH > 0) {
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
                }

                gcMask.put(0, 0, maskArr)
                // 3. GrabCut with 5 iterations for clean boundary convergence
                Imgproc.grabCut(rgb, gcMask, rect, bgModel, fgModel, 5, Imgproc.GC_INIT_WITH_MASK)

                Core.compare(gcMask, Scalar(Imgproc.GC_PR_FGD.toDouble()), fgBin, Core.CMP_EQ)
                Core.compare(gcMask, Scalar(Imgproc.GC_FGD.toDouble()), fgSure, Core.CMP_EQ)
                Core.bitwise_or(fgBin, fgSure, fgBin)

                // 4. Morphological open + close noise/hole cleanup
                val openK = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))
                val closeK = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))
                Imgproc.morphologyEx(fgBin, fgBin, Imgproc.MORPH_OPEN, openK)
                Imgproc.morphologyEx(fgBin, fgBin, Imgproc.MORPH_CLOSE, closeK)
                openK.release()
                closeK.release()

                // 5. Smooth alpha feathering
                Imgproc.resize(fgBin, alphaFull, Size(origW.toDouble(), origH.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
                if (featherPx > 0.25f) {
                    val k = (featherPx.roundToInt() * 2 + 1).coerceIn(3, 21)
                    Imgproc.GaussianBlur(alphaFull, alphaFull, Size(k.toDouble(), k.toDouble()), featherPx.toDouble())
                }

                val alphaBytes = ByteArray(origW * origH)
                alphaFull.get(0, 0, alphaBytes)
                val px = IntArray(origW * origH).also { source.getPixels(it, 0, origW, 0, 0, origW, origH) }
                BestQualityEngineSelector.applyAntiHaloMatteCleanup(px, alphaBytes, origW, origH)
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
