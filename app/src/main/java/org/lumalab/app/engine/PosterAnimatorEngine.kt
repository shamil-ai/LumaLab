package org.lumalab.app.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.lumalab.app.model.*
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Simple Poster Animation -> Native Android MediaCodec + MediaMuxer H.264 MP4 Exporter
 * (Zero FFmpeg dependency! Exports 720p / 1080p MP4 to /storage/emulated/0/Movies/LumaLab/).
 */
object PosterAnimatorEngine {

    fun computeAnimatedState(base: ProjectState, elapsedMs: Long): ProjectState {
        val updated = base.layers.mapIndexed { idx, layer ->
            val anim = layer.animEntrance
            if (anim == LayerAnimationType.NONE) {
                layer
            } else {
                val delay = layer.animDelayMs.coerceAtLeast(0).toLong()
                val dur = layer.animDurationMs.coerceIn(150, 5000).toLong()
                val rawT = ((elapsedMs - delay).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                val eased = 1f - (1f - rawT).pow(3) // smooth cubic ease-out

                when (anim) {
                    LayerAnimationType.NONE -> layer
                    LayerAnimationType.FADE_IN -> layer.withCommon(opacity = (layer.opacity * eased).coerceIn(0f, 1f))
                    LayerAnimationType.SLIDE_UP -> layer
                        .withTransform(y = layer.y + (1f - eased) * (base.canvasHeight * 0.14f))
                        .withCommon(opacity = (layer.opacity * eased).coerceIn(0f, 1f))
                    LayerAnimationType.SLIDE_DOWN -> layer
                        .withTransform(y = layer.y - (1f - eased) * (base.canvasHeight * 0.14f))
                        .withCommon(opacity = (layer.opacity * eased).coerceIn(0f, 1f))
                    LayerAnimationType.SLIDE_LEFT -> layer
                        .withTransform(x = layer.x + (1f - eased) * (base.canvasWidth * 0.18f))
                        .withCommon(opacity = (layer.opacity * eased).coerceIn(0f, 1f))
                    LayerAnimationType.SLIDE_RIGHT -> layer
                        .withTransform(x = layer.x - (1f - eased) * (base.canvasWidth * 0.18f))
                        .withCommon(opacity = (layer.opacity * eased).coerceIn(0f, 1f))
                    LayerAnimationType.POP_ZOOM -> {
                        val sFactor = (0.35f + 0.65f * eased)
                        layer.withTransform(
                            scaleX = layer.scaleX * sFactor,
                            scaleY = layer.scaleY * sFactor
                        ).withCommon(opacity = (layer.opacity * eased).coerceIn(0f, 1f))
                    }
                }
            }
        }
        return base.copy(layers = updated)
    }

    suspend fun exportMp4(
        context: Context,
        baseState: ProjectState,
        durationSec: Int = 5,
        longEdgePx: Int = 1280,
        fps: Int = 24,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<String> = withContext(Dispatchers.Default) {
        runCatching {
            val aspect = baseState.canvasWidth.toFloat() / baseState.canvasHeight.coerceAtLeast(1).toFloat()
            val rawW: Int
            val rawH: Int
            if (aspect >= 1f) {
                rawW = longEdgePx
                rawH = (longEdgePx / aspect).roundToInt()
            } else {
                rawH = longEdgePx
                rawW = (longEdgePx * aspect).roundToInt()
            }
            // H.264 requires even/16-aligned dimensions
            val w = ((rawW + 8) / 16 * 16).coerceIn(256, 1920)
            val h = ((rawH + 8) / 16 * 16).coerceIn(256, 1920)

            val tmpMp4 = File(context.cacheDir, "lumalab_anim_${System.currentTimeMillis()}.mp4")
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, if (longEdgePx >= 1920) 5_500_000 else 3_200_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val muxer = MediaMuxer(tmpMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var trackIndex = -1
            var muxerStarted = false

            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.start()

                val totalFrames = (durationSec.coerceIn(2, 15) * fps)
                val frameDurationUs = 1_000_000L / fps
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                val argb = IntArray(w * h)
                val yuv = ByteArray(w * h * 3 / 2)
                val info = MediaCodec.BufferInfo()

                fun drainEncoder(endOfStream: Boolean) {
                    if (endOfStream) codec.signalEndOfInputStream()
                    while (true) {
                        val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                        if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                            if (!endOfStream) break
                        } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                            trackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        } else if (outIdx >= 0) {
                            val outBuf: ByteBuffer = codec.getOutputBuffer(outIdx) ?: continue
                            if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                info.size = 0
                            }
                            if (info.size > 0 && muxerStarted) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                muxer.writeSampleData(trackIndex, outBuf, info)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }

                try {
                    for (f in 0 until totalFrames) {
                        currentCoroutineContext().ensureActive()
                        val elapsedMs = (f * 1000L) / fps
                        val frameState = computeAnimatedState(baseState, elapsedMs)
                        bmp.eraseColor(android.graphics.Color.BLACK)
                        val sc = canvas.save()
                        canvas.scale(w.toFloat() / frameState.canvasWidth.coerceAtLeast(1), h.toFloat() / frameState.canvasHeight.coerceAtLeast(1))
                        CanvasRenderer.renderProject(canvas, frameState, maxOf(w, h), synchronous = true)
                        canvas.restoreToCount(sc)

                        bmp.getPixels(argb, 0, w, 0, 0, w, h)
                        argbToNv12(argb, yuv, w, h)

                        val inIdx = codec.dequeueInputBuffer(20_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            inBuf?.clear()
                            inBuf?.put(yuv, 0, minOf(yuv.size, inBuf.capacity()))
                            codec.queueInputBuffer(inIdx, 0, yuv.size, f * frameDurationUs, 0)
                        }
                        drainEncoder(false)
                        if (f % 4 == 0 || f == totalFrames - 1) {
                            onProgress((f + 1f) / totalFrames, "Encoding MP4 frame ${f + 1}/$totalFrames...")
                        }
                    }
                    drainEncoder(true)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            } finally {
                runCatching { codec.stop() }
                runCatching { codec.release() }
                if (muxerStarted) runCatching { muxer.stop() }
                runCatching { muxer.release() }
            }

            // Save MP4 to /storage/emulated/0/Movies/LumaLab/
            val outName = "LumaLab_Anim_${System.currentTimeMillis()}.mp4"
            val savedPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val cv = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, outName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/LumaLab")
                }
                val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv)
                    ?: error("Cannot create Movies/LumaLab entry")
                context.contentResolver.openOutputStream(uri)?.use { outs ->
                    FileInputStream(tmpMp4).use { ins -> ins.copyTo(outs) }
                }
                "Movies/LumaLab/$outName"
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "LumaLab"
                ).apply { mkdirs() }
                val dest = File(dir, outName)
                tmpMp4.copyTo(dest, overwrite = true)
                MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf("video/mp4"), null)
                dest.absolutePath
            }
            tmpMp4.delete()
            savedPath
        }
    }

    private fun argbToNv12(argb: IntArray, yuv: ByteArray, w: Int, h: Int) {
        val frameSize = w * h
        var yIdx = 0
        var uvIdx = frameSize
        for (j in 0 until h) {
            for (i in 0 until w) {
                val px = argb[j * w + i]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                yuv[yIdx++] = y.coerceIn(0, 255).toByte()
                if ((j and 1) == 0 && (i and 1) == 0 && uvIdx + 1 < yuv.size) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    yuv[uvIdx++] = u.coerceIn(0, 255).toByte()
                    yuv[uvIdx++] = v.coerceIn(0, 255).toByte()
                }
            }
        }
    }
}
