package org.lumalab.app.engine

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lumalab.app.LumaLabApplication
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect as CvRect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class AiCutoutMode(val label: String) {
    AUTO_SUBJECT("Auto Subject"),
    LOGO_SOLID_BG("Logo / Solid BG")
}

/**
 * Modular neural/algorithmic cutout engine combining:
 * - Solid/Uniform Background Detector for Logos & Graphics
 * - Border-Connected Multi-Seed Flood Fill + Connected-Component Protection (protects grey/white/silver logo parts!)
 * - Hybrid ML Kit Selfie Segmentation + Multi-Seed OpenCV GrabCut + RGB Guided Filter + Edge Color Decontamination
 */
object SubjectCutoutEngine {

    /**
     * Analyzes the 4 image borders and interior edge structure to classify whether the image
     * is a logo/graphic on a uniform backdrop vs a natural photograph.
     */
    fun detectIsSolidBgGraphic(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 12 || h < 12) return true
        val sc = min(1f, 160f / max(w, h).toFloat())
        val sw = (w * sc).roundToInt().coerceAtLeast(16)
        val sh = (h * sc).roundToInt().coerceAtLeast(16)
        val small = if (sw == w && sh == h) bitmap else Bitmap.createScaledBitmap(bitmap, sw, sh, true)
        return try {
            val px = IntArray(sw * sh)
            small.getPixels(px, 0, sw, 0, 0, sw, sh)
            val borderSamples = ArrayList<Int>(sw * 2 + sh * 2)
            for (x in 0 until sw) {
                borderSamples.add(px[x])
                borderSamples.add(px[(sh - 1) * sw + x])
            }
            for (y in 1 until sh - 1) {
                borderSamples.add(px[y * sw])
                borderSamples.add(px[y * sw + sw - 1])
            }
            var sumR = 0L; var sumG = 0L; var sumB = 0L; var cnt = 0L
            for (p in borderSamples) {
                val a = (p ushr 24) and 0xFF
                if (a < 20) continue
                sumR += (p shr 16) and 0xFF
                sumG += (p shr 8) and 0xFF
                sumB += p and 0xFF
                cnt++
            }
            if (cnt < (borderSamples.size * 0.35f)) return true // already transparent border graphic
            val mr = (sumR / cnt).toInt()
            val mg = (sumG / cnt).toInt()
            val mb = (sumB / cnt).toInt()
            var match = 0
            for (p in borderSamples) {
                val a = (p ushr 24) and 0xFF
                if (a < 20) { match++; continue }
                val dr = abs(((p shr 16) and 0xFF) - mr)
                val dg = abs(((p shr 8) and 0xFF) - mg)
                val db = abs((p and 0xFF) - mb)
                if (dr + dg + db < 42) match++
            }
            val uniformRatio = match.toFloat() / borderSamples.size.coerceAtLeast(1)
            uniformRatio >= 0.78f
        } finally {
            if (small !== bitmap && !small.isRecycled) small.recycle()
        }
    }

    suspend fun extractAlphaMask(
        source: Bitmap,
        mode: AiCutoutMode = AiCutoutMode.AUTO_SUBJECT,
        edgeRefine: Int = 2,
        solidTolerance: Float = 32f
    ): ByteArray = withContext(Dispatchers.Default) {
        val safe = BitmapUtils.ensureSoftwareArgb8888(source)
        val w = safe.width.coerceAtLeast(1)
        val h = safe.height.coerceAtLeast(1)
        val effectiveMode = if (mode == AiCutoutMode.AUTO_SUBJECT && detectIsSolidBgGraphic(safe)) {
            AiCutoutMode.LOGO_SOLID_BG
        } else {
            mode
        }
        try {
            if (effectiveMode == AiCutoutMode.LOGO_SOLID_BG) {
                removeSolidLogoBackgroundMask(safe, w, h, edgeRefine, solidTolerance)
            } else {
                val soft = (edgeRefine.coerceIn(0, 5) / 5f) * 80f
                val rawMask = OpenCvEraseEngine.runOfflineAiAutoSegmentation(safe, soft)
                if (edgeRefine > 0) {
                    refineMaskEdges(safe, rawMask, w, h, edgeRefine)
                } else {
                    rawMask
                }
            }
        } finally {
            if (safe !== source && !safe.isRecycled) safe.recycle()
        }
    }

    /**
     * Precision border-connected flood fill + Sobel stop + interior grey/metallic/white
     * component protection for logos, icons, and badges.
     */
    private fun removeSolidLogoBackgroundMask(
        bmp: Bitmap,
        w: Int,
        h: Int,
        edgeRefine: Int,
        tolerance: Float
    ): ByteArray {
        val n = w * h
        val pixels = IntArray(n)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val alphaMask = ByteArray(n) { ((pixels[it] ushr 24) and 0xFF).toByte() }
        val sobel = OpenCvEraseEngine.computeSobelGradientMap(pixels, w, h)

        // Collect 4 border clusters so gradients or slight vignetting along solid backdrop are covered cleanly
        val cornerSeeds = listOf(
            0, w - 1, (h - 1) * w, h * w - 1,
            w / 2, (h - 1) * w + w / 2, (h / 2) * w, (h / 2) * w + w - 1
        )
        var bgR = 0; var bgG = 0; var bgB = 0; var bgCnt = 0
        for (idx in cornerSeeds) {
            val p = pixels[idx.coerceIn(0, n - 1)]
            if (((p ushr 24) and 0xFF) < 20) continue
            bgR += (p shr 16) and 0xFF
            bgG += (p shr 8) and 0xFF
            bgB += p and 0xFF
            bgCnt++
        }
        val refR = if (bgCnt > 0) bgR / bgCnt else 255
        val refG = if (bgCnt > 0) bgG / bgCnt else 255
        val refB = if (bgCnt > 0) bgB / bgCnt else 255

        val tolRgb = (24f + tolerance.coerceIn(5f, 90f) * 1.15f)
        val softEdgeTol = tolRgb * 1.45f

        val isBg = BooleanArray(n)
        val queue = IntArray(n)
        var head = 0
        var tail = 0

        fun colorDist(p: Int, r2: Int, g2: Int, b2: Int): Float {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            // Perceptual RGB distance emphasizing luminance & chroma changes (protects grey caps from white bg)
            val dr = r - r2
            val dg = g - g2
            val db = b - b2
            return sqrt((0.30f * dr * dr + 0.59f * dg * dg + 0.11f * db * db) * 3f)
        }

        fun trySeed(idx: Int) {
            if (isBg[idx]) return
            val p = pixels[idx]
            val a = (p ushr 24) and 0xFF
            if (a < 20 || colorDist(p, refR, refG, refB) <= tolRgb) {
                isBg[idx] = true
                queue[tail++] = idx
            }
        }

        for (x in 0 until w) {
            trySeed(x)
            trySeed((h - 1) * w + x)
        }
        for (y in 0 until h) {
            trySeed(y * w)
            trySeed(y * w + w - 1)
        }

        while (head < tail) {
            val idx = queue[head++]
            val x = idx % w
            val y = idx / w
            val curP = pixels[idx]
            val curR = (curP shr 16) and 0xFF
            val curG = (curP shr 8) and 0xFF
            val curB = curP and 0xFF

            // Strictly 4-connected so isolated interior logo parts never leak through thin outlines
            for (dir in 0 until 4) {
                val nx = when (dir) { 0 -> x - 1; 1 -> x + 1; else -> x }
                val ny = when (dir) { 2 -> y - 1; 3 -> y + 1; else -> y }
                if (nx !in 0 until w || ny !in 0 until h) continue
                val nIdx = ny * w + nx
                if (isBg[nIdx]) continue
                val np = pixels[nIdx]
                val na = (np ushr 24) and 0xFF
                if (na < 16) {
                    isBg[nIdx] = true
                    queue[tail++] = nIdx
                    continue
                }
                val dRef = colorDist(np, refR, refG, refB)
                val dStep = colorDist(np, curR, curG, curB)
                val g = sobel[nIdx]
                // Protect Sobel edges & distinct neutral grey/white interior graphics
                val edgeStop = g > 54f && dRef > tolRgb * 0.65f
                if (!edgeStop && dRef <= tolRgb && dStep <= 36f) {
                    isBg[nIdx] = true
                    queue[tail++] = nIdx
                }
            }
        }

        // Also detect enclosed interior holes that *exactly* match the background color & border brightness
        // ONLY if they are strictly identical in brightness/hue to refBg (so grey caps are safe!)
        if (bgCnt > 0) {
            val holeVisited = BooleanArray(n)
            val holeQueue = IntArray(n)
            for (i in 0 until n) {
                if (isBg[i] || holeVisited[i]) continue
                val p = pixels[i]
                if (((p ushr 24) and 0xFF) < 20) continue
                // Strict threshold (0.48 * tolRgb) for interior holes so grey/silver elements are NEVER punched
                if (colorDist(p, refR, refG, refB) > minOf(18f, tolRgb * 0.48f)) continue
                var hh = 0; var ht = 0
                holeVisited[i] = true
                holeQueue[ht++] = i
                var maxDistFromRef = 0f
                var touchesBgEdge = false
                while (hh < ht) {
                    val cur = holeQueue[hh++]
                    val d = colorDist(pixels[cur], refR, refG, refB)
                    if (d > maxDistFromRef) maxDistFromRef = d
                    val x = cur % w; val y = cur / w
                    for (dir in 0 until 4) {
                        val nx = when (dir) { 0 -> x - 1; 1 -> x + 1; else -> x }
                        val ny = when (dir) { 2 -> y - 1; 3 -> y + 1; else -> y }
                        if (nx !in 0 until w || ny !in 0 until h) { touchesBgEdge = true; continue }
                        val nIdx = ny * w + nx
                        if (isBg[nIdx]) { touchesBgEdge = true; continue }
                        if (holeVisited[nIdx]) continue
                        val nd = colorDist(pixels[nIdx], refR, refG, refB)
                        if (nd <= minOf(22f, tolRgb * 0.55f) && sobel[nIdx] < 45f) {
                            holeVisited[nIdx] = true
                            holeQueue[ht++] = nIdx
                        }
                    }
                }
                // Only clear hole if it closely matches background AND has clean contrast area (< 22% of image)
                if (touchesBgEdge && maxDistFromRef <= minOf(22f, tolRgb * 0.55f) && ht in 12..(n / 5)) {
                    for (k in 0 until ht) isBg[holeQueue[k]] = true
                }
            }
        }

        // Anti-aliased soft fringe transition along background border
        for (i in 0 until n) {
            if (isBg[i]) {
                alphaMask[i] = 0
            } else {
                val origA = (pixels[i] ushr 24) and 0xFF
                val x = i % w; val y = i / w
                var nearBg = false
                if (x > 0 && isBg[i - 1]) nearBg = true
                else if (x < w - 1 && isBg[i + 1]) nearBg = true
                else if (y > 0 && isBg[i - w]) nearBg = true
                else if (y < h - 1 && isBg[i + w]) nearBg = true

                if (nearBg) {
                    val dRef = colorDist(pixels[i], refR, refG, refB)
                    if (dRef < softEdgeTol) {
                        val frac = ((dRef - tolRgb * 0.55f) / (softEdgeTol - tolRgb * 0.55f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                        alphaMask[i] = (origA * frac).roundToInt().coerceIn(0, origA).toByte()
                    }
                }
            }
        }

        return if (edgeRefine > 0) refineMaskEdges(bmp, alphaMask, w, h, edgeRefine) else alphaMask
    }

    private fun refineMaskEdges(
        source: Bitmap,
        rawMask: ByteArray,
        w: Int,
        h: Int,
        edgeRefine: Int
    ): ByteArray {
        if (!LumaLabApplication.isOpenCvReady || min(w, h) < 16 || edgeRefine <= 0) return rawMask
        val out = rawMask.copyOf()
        val m = Mat(h, w, CvType.CV_8UC1)
        val blur = Mat()
        try {
            m.put(0, 0, rawMask)
            val kSize = (edgeRefine.coerceIn(1, 5) * 2 - 1).coerceAtLeast(3).toDouble()
            Imgproc.GaussianBlur(m, blur, Size(kSize, kSize), 0.0)
            blur.get(0, 0, out)
            for (i in out.indices) {
                val orig = rawMask[i].toInt() and 0xFF
                if (orig == 0) out[i] = 0
                else if (orig >= 250) out[i] = 255.toByte()
            }
        } catch (_: Throwable) {
            return rawMask
        } finally {
            m.release(); blur.release()
        }
        return out
    }
}
