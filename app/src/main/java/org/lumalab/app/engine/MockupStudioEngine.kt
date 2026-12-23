package org.lumalab.app.engine

import android.content.Context
import android.graphics.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lumalab.app.model.ProjectState
import kotlin.math.roundToInt

enum class MockupSceneType(val label: String) {
    BUSINESS_CARD("Business Card"),
    STREET_HOARDING("Street Board"),
    CERAMIC_MUG("Ceramic Mug"),
    PHONE_FRAME("Phone Frame")
}

/**
 * Procedural Perspective Mockup Studio:
 * Renders the finished LumaLab canvas onto 4 clean commercial mockups with realistic perspective warp,
 * contact drop shadows, and specular sheen — zero bulky binary mockup assets in APK!
 */
object MockupStudioEngine {

    suspend fun renderMockup(
        state: ProjectState,
        scene: MockupSceneType,
        outDim: Int = 1200
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = outDim
        val h = (outDim * 0.78f).roundToInt()
        val artwork = renderArtworkBitmap(state, 960)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)

        when (scene) {
            MockupSceneType.BUSINESS_CARD -> drawBusinessCardMockup(c, artwork, w.toFloat(), h.toFloat())
            MockupSceneType.STREET_HOARDING -> drawStreetHoardingMockup(c, artwork, w.toFloat(), h.toFloat())
            MockupSceneType.CERAMIC_MUG -> drawCeramicMugMockup(c, artwork, w.toFloat(), h.toFloat())
            MockupSceneType.PHONE_FRAME -> drawPhoneFrameMockup(c, artwork, w.toFloat(), h.toFloat())
        }

        if (!artwork.isRecycled) artwork.recycle()
        out
    }

    private fun renderArtworkBitmap(state: ProjectState, maxDim: Int): Bitmap {
        val sc = minOf(1f, maxDim.toFloat() / maxOf(state.canvasWidth, state.canvasHeight).coerceAtLeast(1))
        val w = (state.canvasWidth * sc).roundToInt().coerceAtLeast(64)
        val h = (state.canvasHeight * sc).roundToInt().coerceAtLeast(64)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(w.toFloat() / state.canvasWidth.coerceAtLeast(1), h.toFloat() / state.canvasHeight.coerceAtLeast(1))
        CanvasRenderer.renderProject(c, state, maxDim, synchronous = true)
        return bmp
    }

    private fun drawBusinessCardMockup(c: Canvas, art: Bitmap, w: Float, h: Float) {
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, w, h, 0xFFE2E8F0.toInt(), 0xFF94A3B8.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w, h, bg)

        // Back stacked card shadow + slate card
        val shadowP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x550F172A
            maskFilter = BlurMaskFilter(24f, BlurMaskFilter.Blur.NORMAL)
        }
        val dstBack = floatArrayOf(w * 0.28f, h * 0.16f, w * 0.84f, h * 0.24f, w * 0.78f, h * 0.66f, w * 0.22f, h * 0.56f)
        val backPath = quadPath(dstBack)
        c.drawPath(backPath, shadowP)
        c.drawPath(backPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E293B.toInt() })

        // Front perspective card with user's artwork
        val dstFront = floatArrayOf(w * 0.15f, h * 0.30f, w * 0.74f, h * 0.22f, w * 0.83f, h * 0.70f, w * 0.23f, h * 0.80f)
        c.save()
        c.translate(6f, 18f)
        c.drawPath(quadPath(dstFront), shadowP)
        c.restore()

        drawWarpedArtwork(c, art, dstFront)
        // Subtle glossy sheen
        val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(w * 0.15f, h * 0.2f, w * 0.75f, h * 0.8f, 0x26FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        }
        c.drawPath(quadPath(dstFront), sheen)
    }

    private fun drawStreetHoardingMockup(c: Canvas, art: Bitmap, w: Float, h: Float) {
        val sky = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, h * 0.72f, 0xFF0F172A.toInt(), 0xFF334155.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w, h, sky)
        c.drawRect(0f, h * 0.72f, w, h, Paint().apply { color = 0xFF1E293B.toInt() })

        // Steel poles
        val polePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF475569.toInt() }
        c.drawRect(w * 0.26f, h * 0.62f, w * 0.30f, h * 0.92f, polePaint)
        c.drawRect(w * 0.70f, h * 0.58f, w * 0.74f, h * 0.92f, polePaint)

        // Frame backing
        val frameDst = floatArrayOf(w * 0.11f, h * 0.15f, w * 0.89f, h * 0.19f, w * 0.89f, h * 0.65f, w * 0.11f, h * 0.70f)
        c.drawPath(quadPath(frameDst), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0B0E14.toInt() })

        val artDst = floatArrayOf(w * 0.13f, h * 0.17f, w * 0.87f, h * 0.21f, w * 0.87f, h * 0.63f, w * 0.13f, h * 0.68f)
        drawWarpedArtwork(c, art, artDst)
    }

    private fun drawCeramicMugMockup(c: Canvas, art: Bitmap, w: Float, h: Float) {
        c.drawRect(0f, 0f, w, h, Paint().apply {
            shader = RadialGradient(w * 0.5f, h * 0.45f, w * 0.65f, 0xFFF1F5F9.toInt(), 0xFFCBD5E1.toInt(), Shader.TileMode.CLAMP)
        })

        // Ground shadow
        c.drawOval(w * 0.28f, h * 0.76f, w * 0.72f, h * 0.86f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x440F172A
            maskFilter = BlurMaskFilter(22f, BlurMaskFilter.Blur.NORMAL)
        })

        // Mug handle
        c.drawArc(
            w * 0.60f, h * 0.31f, w * 0.80f, h * 0.64f,
            -85f, 170f, false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = w * 0.045f
                color = 0xFFF8FAFC.toInt()
                strokeCap = Paint.Cap.ROUND
            }
        )

        // Mug body
        val bodyRect = RectF(w * 0.28f, h * 0.20f, w * 0.68f, h * 0.80f)
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(bodyRect.left, 0f, bodyRect.right, 0f,
                intArrayOf(0xFFCBD5E1.toInt(), 0xFFFFFFFF.toInt(), 0xFFE2E8F0.toInt(), 0xFF94A3B8.toInt()),
                floatArrayOf(0f, 0.32f, 0.75f, 1f), Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(bodyRect, 28f, 28f, bodyPaint)

        // Cylindrical wrap artwork across mug face (mesh warp)
        val artRect = RectF(w * 0.32f, h * 0.29f, w * 0.64f, h * 0.71f)
        val cols = 12
        val verts = FloatArray((cols + 1) * 2 * 2)
        for (i in 0..cols) {
            val u = i.toFloat() / cols
            val x = artRect.left + artRect.width() * u
            val curve = kotlin.math.sin(u * Math.PI).toFloat() * 12f
            verts[i * 2] = x
            verts[i * 2 + 1] = artRect.top + curve
            verts[(cols + 1 + i) * 2] = x
            verts[(cols + 1 + i) * 2 + 1] = artRect.bottom + curve
        }
        c.drawBitmapMesh(art, cols, 1, verts, 0, null, 0, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        // Rim & cylindrical shading overlay
        c.drawRoundRect(bodyRect, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(bodyRect.left, 0f, bodyRect.right, 0f,
                intArrayOf(0x33000000, 0x18FFFFFF, 0x00000000, 0x44000000),
                floatArrayOf(0f, 0.28f, 0.65f, 1f), Shader.TileMode.CLAMP)
        })
        c.drawOval(bodyRect.left, bodyRect.top - 14f, bodyRect.right, bodyRect.top + 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE2E8F0.toInt()
        })
        c.drawOval(bodyRect.left + 12f, bodyRect.top - 6f, bodyRect.right - 12f, bodyRect.top + 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF334155.toInt()
        })
    }

    private fun drawPhoneFrameMockup(c: Canvas, art: Bitmap, w: Float, h: Float) {
        c.drawRect(0f, 0f, w, h, Paint().apply {
            shader = LinearGradient(0f, 0f, w, h, 0xFF0F172A.toInt(), 0xFF1E1B4B.toInt(), Shader.TileMode.CLAMP)
        })
        val phoneW = h * 0.44f
        val phoneH = h * 0.84f
        val left = (w - phoneW) / 2f
        val top = (h - phoneH) / 2f
        val frameRect = RectF(left, top, left + phoneW, top + phoneH)

        c.drawRoundRect(RectF(left + 10f, top + 20f, frameRect.right + 10f, frameRect.bottom + 20f), 42f, 42f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x88000000.toInt()
                maskFilter = BlurMaskFilter(28f, BlurMaskFilter.Blur.NORMAL)
            }
        )
        c.drawRoundRect(frameRect, 40f, 40f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF090B10.toInt() })
        c.drawRoundRect(frameRect, 40f, 40f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 3f; color = 0xFF475569.toInt()
        })

        val screen = RectF(left + 14f, top + 16f, frameRect.right - 14f, frameRect.bottom - 16f)
        c.save()
        val clip = Path().apply { addRoundRect(screen, 30f, 30f, Path.Direction.CW) }
        c.clipPath(clip)
        c.drawRect(screen, Paint().apply { color = 0xFF0F172A.toInt() })
        val sc = minOf(screen.width() / art.width, screen.height() / art.height)
        val dw = art.width * sc; val dh = art.height * sc
        val dl = screen.centerX() - dw / 2f; val dt = screen.centerY() - dh / 2f
        c.drawBitmap(art, null, RectF(dl, dt, dl + dw, dt + dh), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        c.restore()

        // Dynamic pill notch
        c.drawRoundRect(RectF(w / 2f - 36f, top + 24f, w / 2f + 36f, top + 38f), 8f, 8f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF090B10.toInt() })
    }

    private fun drawWarpedArtwork(c: Canvas, art: Bitmap, dst8: FloatArray) {
        val m = Matrix()
        val src8 = floatArrayOf(0f, 0f, art.width.toFloat(), 0f, art.width.toFloat(), art.height.toFloat(), 0f, art.height.toFloat())
        if (m.setPolyToPoly(src8, 0, dst8, 0, 4)) {
            c.drawBitmap(art, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
    }

    private fun quadPath(pts: FloatArray): Path = Path().apply {
        moveTo(pts[0], pts[1])
        lineTo(pts[2], pts[3])
        lineTo(pts[4], pts[5])
        lineTo(pts[6], pts[7])
        close()
    }
}
