package org.lumalab.app.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.lumalab.app.LumaLabApplication
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Memory-safe tiled 4K upscaler (up to 3840px long edge preserving exact aspect ratio)
 * tuned for 3-4GB RAM Android devices:
 * - Progressive OpenCV INTER_LANCZOS4 upscaling in bounded overlapping tiles
 * - Subtle bilateral denoise + adaptive unsharp + mild CLAHE local contrast
 * - Optional remote Real-ESRGAN/Gradio URL configurable in AI Settings
 */
object Tiled4KUpscaler {

    private const val PREFS = "lumalab_ai_studio_prefs"
    private const val KEY_REMOTE_UPSCALE_URL = "remote_upscaler_url"

    fun getRemoteUpscalerUrl(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_REMOTE_UPSCALE_URL, "") ?: ""

    fun setRemoteUpscalerUrl(context: Context, url: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_REMOTE_UPSCALE_URL, url.trim())
            .apply()
    }

    suspend fun upscaleTo4K(
        context: Context,
        source: Bitmap,
        targetLongEdge: Int = 3840,
        sharpenStrength: Float = 0.55f,
        denoiseStrength: Float = 0.35f,
        tryRemoteFirst: Boolean = false,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<Bitmap> = withContext(Dispatchers.Default) {
        runCatching {
            val srcW = source.width.coerceAtLeast(1)
            val srcH = source.height.coerceAtLeast(1)
            val longSide = max(srcW, srcH)
            val scale = targetLongEdge.toFloat() / longSide.toFloat()
            val outW = (srcW * scale).roundToInt().coerceIn(64, targetLongEdge)
            val outH = (srcH * scale).roundToInt().coerceIn(64, targetLongEdge)

            onProgress(0.05f, "Preparing ${outW}×${outH} 4K canvas...")

            val remoteUrl = getRemoteUpscalerUrl(context)
            if (tryRemoteFirst && remoteUrl.isNotBlank()) {
                onProgress(0.12f, "Contacting remote 4K Real-ESRGAN...")
                val remoteBmp = tryRemoteUpscale(source, remoteUrl)
                if (remoteBmp != null) {
                    onProgress(1f, "4K Remote Upscale Complete")
                    return@runCatching remoteBmp
                }
            }

            if (!LumaLabApplication.isOpenCvReady) {
                onProgress(0.5f, "Upscaling via high-quality filter...")
                val scaled = Bitmap.createScaledBitmap(source, outW, outH, true)
                onProgress(1f, "4K Upscale Complete")
                return@runCatching scaled
            }

            // Check both totalMem & live availMem before allocating 4K buffer
            val memBudget = DeviceTierManager.queryLiveMemoryBudget(context)
            val estOutMb = ((outW.toLong() * outH.toLong() * 4L) / (1024L * 1024L)).coerceAtLeast(16L)
            val (ramOk, ramMsg) = DeviceTierManager.ensureMemoryForHeavyOperation(context, estOutMb + 96L)
            if (!ramOk) error(ramMsg)

            // Adaptive tile size per RAM tier: 192px (3-4GB), 256px (6GB), 384px (8GB), 512px (12GB+)
            val outBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val tileSizeOut = memBudget.adaptiveTilePx
            val overlapOut = if (tileSizeOut <= 192) 16 else 24
            val cols = ceil(outW.toFloat() / tileSizeOut).toInt().coerceAtLeast(1)
            val rows = ceil(outH.toFloat() / tileSizeOut).toInt().coerceAtLeast(1)
            val totalTiles = cols * rows
            var doneTiles = 0

            val srcMatFull = Mat()
            Utils.bitmapToMat(source, srcMatFull)
            val hasAlpha = source.hasAlpha()
            val rowBuf = IntArray(tileSizeOut * tileSizeOut)

            try {
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        currentCoroutineContext().ensureActive()
                        val ox0 = c * tileSizeOut
                        val oy0 = r * tileSizeOut
                        val ox1 = min(outW, ox0 + tileSizeOut)
                        val oy1 = min(outH, oy0 + tileSizeOut)
                        val ow = ox1 - ox0
                        val oh = oy1 - oy0

                        val padOx0 = max(0, ox0 - overlapOut)
                        val padOy0 = max(0, oy0 - overlapOut)
                        val padOx1 = min(outW, ox1 + overlapOut)
                        val padOy1 = min(outH, oy1 + overlapOut)
                        val padOw = padOx1 - padOx0
                        val padOh = padOy1 - padOy0

                        val sx0 = ((padOx0.toFloat() / outW) * srcW).toInt().coerceIn(0, srcW - 1)
                        val sy0 = ((padOy0.toFloat() / outH) * srcH).toInt().coerceIn(0, srcH - 1)
                        val sx1 = ceil((padOx1.toFloat() / outW) * srcW).toInt().coerceIn(sx0 + 1, srcW)
                        val sy1 = ceil((padOy1.toFloat() / outH) * srcH).toInt().coerceIn(sy0 + 1, srcH)

                        val srcTile = Mat(srcMatFull, Rect(sx0, sy0, sx1 - sx0, sy1 - sy0))
                        val upTile = Mat()
                        val rgb = Mat()
                        val denoised = Mat()
                        val enhanced = Mat()
                        val outRgba = Mat()

                        try {
                            Imgproc.resize(srcTile, upTile, Size(padOw.toDouble(), padOh.toDouble()), 0.0, 0.0, Imgproc.INTER_LANCZOS4)
                            Imgproc.cvtColor(upTile, rgb, Imgproc.COLOR_RGBA2RGB)

                            if (denoiseStrength > 0.05f) {
                                val sigma = (18.0 + denoiseStrength * 28.0)
                                Imgproc.bilateralFilter(rgb, denoised, 5, sigma, sigma)
                            } else {
                                rgb.copyTo(denoised)
                            }

                            // Subtle CLAHE on L channel + adaptive unsharp mask
                            val lab = Mat()
                            val channels = ArrayList<Mat>(3)
                            val clahe = Imgproc.createCLAHE(1.4, Size(8.0, 8.0))
                            val lEnhanced = Mat()
                            val blurred = Mat()
                            try {
                                Imgproc.cvtColor(denoised, lab, Imgproc.COLOR_RGB2Lab)
                                Core.split(lab, channels)
                                clahe.apply(channels[0], lEnhanced)
                                Core.addWeighted(channels[0], 0.72, lEnhanced, 0.28, 0.0, channels[0])
                                Core.merge(channels, lab)
                                Imgproc.cvtColor(lab, enhanced, Imgproc.COLOR_Lab2RGB)

                                if (sharpenStrength > 0.02f) {
                                    Imgproc.GaussianBlur(enhanced, blurred, Size(0.0, 0.0), 1.35)
                                    val amt = (0.35 + sharpenStrength * 0.75)
                                    Core.addWeighted(enhanced, 1.0 + amt, blurred, -amt, 0.0, enhanced)
                                }
                            } finally {
                                lab.release(); lEnhanced.release(); blurred.release()
                                channels.forEach { it.release() }
                            }

                            if (hasAlpha) {
                                val alphaCh = Mat()
                                val rgbaCh = ArrayList<Mat>(4)
                                val rgbCh = ArrayList<Mat>(3)
                                try {
                                    Core.extractChannel(upTile, alphaCh, 3)
                                    Core.split(enhanced, rgbCh)
                                    rgbaCh.addAll(rgbCh)
                                    rgbaCh.add(alphaCh)
                                    Core.merge(rgbaCh, outRgba)
                                } finally {
                                    alphaCh.release()
                                    rgbCh.forEach { it.release() }
                                }
                            } else {
                                Imgproc.cvtColor(enhanced, outRgba, Imgproc.COLOR_RGB2RGBA)
                            }

                            val cropX = ox0 - padOx0
                            val cropY = oy0 - padOy0
                            val validCrop = Mat(outRgba, Rect(cropX, cropY, ow, oh))
                            val tileBmp = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
                            try {
                                Utils.matToBitmap(validCrop, tileBmp)
                                tileBmp.getPixels(rowBuf, 0, ow, 0, 0, ow, oh)
                                outBmp.setPixels(rowBuf, 0, ow, ox0, oy0, ow, oh)
                            } finally {
                                validCrop.release()
                                if (!tileBmp.isRecycled) tileBmp.recycle()
                            }
                        } finally {
                            srcTile.release(); upTile.release(); rgb.release(); denoised.release()
                            enhanced.release(); outRgba.release()
                        }

                        doneTiles++
                        onProgress(
                            (0.08f + 0.90f * (doneTiles.toFloat() / totalTiles.toFloat())).coerceIn(0f, 0.98f),
                            "Enhancing 4K tile $doneTiles/$totalTiles..."
                        )
                    }
                }
            } finally {
                srcMatFull.release()
            }

            onProgress(1f, "4K Upscale Ready (${outW}×${outH})")
            outBmp
        }
    }

    private fun tryRemoteUpscale(source: Bitmap, endpointUrl: String): Bitmap? = runCatching {
        val baos = ByteArrayOutputStream()
        source.compress(Bitmap.CompressFormat.PNG, 95, baos)
        val b64 = android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP)
        val payload = JSONObject().apply {
            put("data", org.json.JSONArray().put("data:image/png;base64,$b64"))
            put("image", b64)
        }.toString()

        val conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 45_000
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            conn.outputStream.use { it.write(payload.toByteArray()) }
            if (conn.responseCode !in 200..299) return null
            val resp = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(resp)
            val rawOut = json.optString("image").ifBlank {
                json.optJSONArray("data")?.optString(0).orEmpty()
            }.substringAfter("base64,")
            if (rawOut.isBlank()) return null
            val bytes = android.util.Base64.decode(rawOut, android.util.Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    suspend fun save4KToPictures(context: Context, bmp: Bitmap, baseName: String = "LumaLab_4K"): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val fname = "${baseName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}_${System.currentTimeMillis()}.png"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val cv = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fname)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LumaLab/4K")
                    }
                    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
                        ?: error("Cannot create MediaStore entry")
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                    } ?: error("Cannot write 4K image")
                    "Pictures/LumaLab/4K/$fname"
                } else {
                    val dir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                        "LumaLab/4K"
                    ).apply { mkdirs() }
                    val file = File(dir, fname)
                    FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
                    MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("image/png"), null)
                    file.absolutePath
                }
            }
        }
}
