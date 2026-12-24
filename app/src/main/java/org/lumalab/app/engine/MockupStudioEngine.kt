package org.lumalab.app.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lumalab.app.model.CanvasBackground
import org.lumalab.app.model.CanvasLayer
import org.lumalab.app.model.ProjectState
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class MockupCategory(val label: String) {
    LOGO("Logo"),
    PRODUCT("Product"),
    PRINT("Print"),
    DEVICE("Device")
}

enum class MockupSceneType(val label: String, val category: MockupCategory) {
    // Logo (8)
    EMBOSSED_PAPER("Embossed Paper", MockupCategory.LOGO),
    GOLD_FOIL_BLACK("Gold Foil Card", MockupCategory.LOGO),
    ACRYLIC_WALL_SIGN("Wall Signboard", MockupCategory.LOGO),
    FROSTED_GLASS("Office Glass", MockupCategory.LOGO),
    DEBOSSED_LEATHER("Leather Stamp", MockupCategory.LOGO),
    BRUSHED_METAL("Brushed Metal", MockupCategory.LOGO),
    COTTON_TSHIRT("Cotton T-Shirt", MockupCategory.LOGO),
    CANVAS_TOTE("Tote Bag", MockupCategory.LOGO),
    // Product (6)
    CERAMIC_MUG("Ceramic Mug", MockupCategory.PRODUCT),
    PACKAGING_BOX("Packaging Box", MockupCategory.PRODUCT),
    BOTTLE_LABEL("Bottle Wrap", MockupCategory.PRODUCT),
    COFFEE_CUP("Kraft Cup", MockupCategory.PRODUCT),
    CARRY_BAG("Carry Bag", MockupCategory.PRODUCT),
    METALLIC_TIN("Metal Tin Can", MockupCategory.PRODUCT),
    // Print (4)
    BUSINESS_CARD("Visiting Cards", MockupCategory.PRINT),
    TRIFOLD_BROCHURE("Tri-Fold Flyer", MockupCategory.PRINT),
    STREET_HOARDING("Billboard", MockupCategory.PRINT),
    FRAMED_POSTER("Framed Poster", MockupCategory.PRINT),
    // Device (2)
    PHONE_FRAME("Smartphone", MockupCategory.DEVICE),
    LAPTOP_SCREEN("Laptop Screen", MockupCategory.DEVICE)
}

data class MockupConfig(
    val scene: MockupSceneType = MockupSceneType.GOLD_FOIL_BLACK,
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val lightingStrength: Float = 0.7f,
    val bgColor: Int? = null,
    val useSelectedLayerOnly: Boolean = false
)

/**
 * Full Logo, Product, Print & Device Mockup Studio Engine:
 * Renders 20 realistic procedural mockups with perspective warp, cylindrical mesh wrap,
 * emboss/deboss shading, metallic gold foil, fabric multiply shading, and studio contact shadows.
 */
object MockupStudioEngine {

    suspend fun renderMockup(
        state: ProjectState,
        scene: MockupSceneType,
        outDim: Int = 1200
    ): Bitmap = renderMockup(state, MockupConfig(scene = scene), outDim)

    suspend fun renderMockup(
        state: ProjectState,
        config: MockupConfig,
        outDim: Int = 1440
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = outDim
        val h = (outDim * 0.78f).roundToInt()
        val rawArt = renderArtworkBitmap(state, config.useSelectedLayerOnly, minOf(1024, outDim))
        val artwork = transformArtwork(rawArt, config.scale, config.offsetX, config.offsetY)
        if (rawArt !== artwork && !rawArt.isRecycled) rawArt.recycle()

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val light = config.lightingStrength.coerceIn(0f, 1f)
        val bgCol = config.bgColor

        when (config.scene) {
            MockupSceneType.EMBOSSED_PAPER -> drawEmbossedPaper(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.GOLD_FOIL_BLACK -> drawGoldFoilCard(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.ACRYLIC_WALL_SIGN -> drawWallSignboard(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.FROSTED_GLASS -> drawFrostedGlass(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.DEBOSSED_LEATHER -> drawDebossedLeather(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.BRUSHED_METAL -> drawBrushedMetal(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.COTTON_TSHIRT -> drawCottonTshirt(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.CANVAS_TOTE -> drawCanvasTote(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)

            MockupSceneType.CERAMIC_MUG -> drawCeramicMug(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.PACKAGING_BOX -> drawPackagingBox(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.BOTTLE_LABEL -> drawBottleWrap(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.COFFEE_CUP -> drawKraftCoffeeCup(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.CARRY_BAG -> drawCarryBag(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.METALLIC_TIN -> drawMetallicTin(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)

            MockupSceneType.BUSINESS_CARD -> drawBusinessCardMockup(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.TRIFOLD_BROCHURE -> drawTrifoldBrochure(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.STREET_HOARDING -> drawStreetHoardingMockup(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.FRAMED_POSTER -> drawFramedPoster(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)

            MockupSceneType.PHONE_FRAME -> drawPhoneFrameMockup(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
            MockupSceneType.LAPTOP_SCREEN -> drawLaptopScreen(c, artwork, w.toFloat(), h.toFloat(), light, bgCol)
        }

        if (!artwork.isRecycled) artwork.recycle()
        out
    }

    suspend fun saveMockupToPictures(
        context: Context,
        bmp: Bitmap,
        sceneLabel: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = sceneLabel.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val fname = "LumaLab_Mockup_${clean}_${System.currentTimeMillis()}.png"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val cv = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fname)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LumaLab/Mockups")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
                    ?: error("Cannot create MediaStore entry")
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                } ?: error("Cannot write mockup PNG")
                "Pictures/LumaLab/Mockups/$fname"
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "LumaLab/Mockups"
                ).apply { mkdirs() }
                val file = File(dir, fname)
                FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
                MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("image/png"), null)
                file.absolutePath
            }
        }
    }

    private fun renderArtworkBitmap(state: ProjectState, selectedOnly: Boolean, maxDim: Int): Bitmap {
        val sel = state.selectedLayer
        val targetState = if (selectedOnly && sel != null) {
            val box = (maxOf(sel.width * kotlin.math.abs(sel.scaleX), sel.height * kotlin.math.abs(sel.scaleY)) * 1.25f)
                .roundToInt().coerceIn(256, 2048)
            val centered = sel.withTransform(box / 2f, box / 2f, sel.scaleX, sel.scaleY, sel.rotation)
            state.copy(
                canvasWidth = box,
                canvasHeight = box,
                background = CanvasBackground.Transparent,
                layers = listOf(centered),
                selectedLayerId = centered.id
            )
        } else state

        val sc = minOf(1f, maxDim.toFloat() / maxOf(targetState.canvasWidth, targetState.canvasHeight).coerceAtLeast(1))
        val w = (targetState.canvasWidth * sc).roundToInt().coerceIn(64, maxDim)
        val h = (targetState.canvasHeight * sc).roundToInt().coerceIn(64, maxDim)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(w.toFloat() / targetState.canvasWidth.coerceAtLeast(1), h.toFloat() / targetState.canvasHeight.coerceAtLeast(1))
        CanvasRenderer.renderProject(c, targetState, maxDim, synchronous = true)
        return bmp
    }

    private fun transformArtwork(art: Bitmap, scale: Float, offsetX: Float, offsetY: Float): Bitmap {
        val s = scale.coerceIn(0.35f, 1.8f)
        if (kotlin.math.abs(s - 1f) < 0.01f && kotlin.math.abs(offsetX) < 1f && kotlin.math.abs(offsetY) < 1f) {
            return art
        }
        val out = Bitmap.createBitmap(art.width, art.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val m = Matrix().apply {
            postScale(s, s, art.width / 2f, art.height / 2f)
            postTranslate(offsetX * (art.width / 400f), offsetY * (art.height / 400f))
        }
        c.drawBitmap(art, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun drawStudioBackdrop(c: Canvas, w: Float, h: Float, bgCol: Int?, defTop: Int, defBot: Int) {
        if (bgCol != null) {
            val r = (bgCol shr 16) and 0xFF; val g = (bgCol shr 8) and 0xFF; val b = bgCol and 0xFF
            val dark = Color.rgb((r * 0.72f).roundToInt(), (g * 0.72f).roundToInt(), (b * 0.72f).roundToInt())
            c.drawRect(0f, 0f, w, h, Paint().apply {
                shader = RadialGradient(w * 0.5f, h * 0.4f, maxOf(w, h) * 0.75f, bgCol, dark, Shader.TileMode.CLAMP)
            })
        } else {
            c.drawRect(0f, 0f, w, h, Paint().apply {
                shader = LinearGradient(0f, 0f, w, h, defTop, defBot, Shader.TileMode.CLAMP)
            })
        }
    }

    // ======================== LOGO MOCKUPS (8) ========================

    private fun drawEmbossedPaper(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFFF4F1EA.toInt(), 0xFFD9D3C7.toInt())
        val card = RectF(w * 0.12f, h * 0.14f, w * 0.88f, h * 0.86f)
        c.drawRoundRect(RectF(card.left + 8f, card.top + 18f, card.right + 8f, card.bottom + 18f), 18f, 18f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33000000; maskFilter = BlurMaskFilter(24f, BlurMaskFilter.Blur.NORMAL) })
        c.drawRoundRect(card, 14f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(card.left, card.top, card.right, card.bottom, 0xFFFAF8F5.toInt(), 0xFFECE7DF.toInt(), Shader.TileMode.CLAMP)
        })
        // Paper grain lines
        val grainP = Paint().apply { color = 0x0A000000; strokeWidth = 1.2f }
        var gy = card.top + 8f
        while (gy < card.bottom) {
            c.drawLine(card.left + 8f, gy, card.right - 8f, gy, grainP)
            gy += 7f
        }
        val artBox = fitRect(art, RectF(card.left + card.width() * 0.16f, card.top + card.height() * 0.16f, card.right - card.width() * 0.16f, card.bottom - card.height() * 0.16f))
        // Emboss highlight (top-left) + shadow (bottom-right)
        val hiP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = PorterDuffColorFilter(0xCCFFFFFF.toInt(), PorterDuff.Mode.SRC_IN)
            alpha = (210 * light).roundToInt().coerceIn(60, 240)
        }
        val shP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = PorterDuffColorFilter(0xFF9C9486.toInt(), PorterDuff.Mode.SRC_IN)
            alpha = (180 * light).roundToInt().coerceIn(50, 220)
        }
        c.drawBitmap(art, null, RectF(artBox.left - 3f, artBox.top - 3f, artBox.right - 3f, artBox.bottom - 3f), hiP)
        c.drawBitmap(art, null, RectF(artBox.left + 4f, artBox.top + 4f, artBox.right + 4f, artBox.bottom + 4f), shP)
        val bodyP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = PorterDuffColorFilter(0xFFEAE5DC.toInt(), PorterDuff.Mode.SRC_IN)
        }
        c.drawBitmap(art, null, artBox, bodyP)
    }

    private fun drawGoldFoilCard(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFF141414.toInt(), 0xFF050505.toInt())
        val dst = floatArrayOf(w * 0.14f, h * 0.25f, w * 0.78f, h * 0.17f, w * 0.86f, h * 0.73f, w * 0.21f, h * 0.83f)
        c.save(); c.translate(10f, 22f)
        c.drawPath(quadPath(dst), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xAA000000.toInt(); maskFilter = BlurMaskFilter(28f, BlurMaskFilter.Blur.NORMAL) })
        c.restore()
        c.drawPath(quadPath(dst), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1A1A1A.toInt() })
        c.drawPath(quadPath(dst), Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = 0xFF3A3A3A.toInt() })

        // Render gold foil masked artwork
        val goldArt = Bitmap.createBitmap(art.width, art.height, Bitmap.Config.ARGB_8888)
        val gc = Canvas(goldArt)
        gc.drawBitmap(art, 0f, 0f, null)
        val foilP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            shader = LinearGradient(
                0f, 0f, art.width.toFloat(), art.height.toFloat(),
                intArrayOf(0xFF8F6B29.toInt(), 0xFFFDE08D.toInt(), 0xFFD4AF37.toInt(), 0xFFFFF2B2.toInt(), 0xFF9E7A2B.toInt()),
                floatArrayOf(0f, 0.25f, 0.52f, 0.76f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        gc.drawRect(0f, 0f, art.width.toFloat(), art.height.toFloat(), foilP)
        val padDst = insetQuad(dst, 0.16f)
        drawWarpedArtwork(c, goldArt, padDst)
        goldArt.recycle()

        if (light > 0.1f) {
            c.drawPath(quadPath(dst), Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(w * 0.15f, h * 0.2f, w * 0.85f, h * 0.8f,
                    Color.argb((42 * light).roundToInt(), 255, 255, 255), 0x00FFFFFF, Shader.TileMode.CLAMP)
            })
        }
    }

    private fun drawWallSignboard(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFF33363B.toInt(), 0xFF1E2024.toInt())
        // Architectural concrete horizontal joints
        val jointP = Paint().apply { color = 0x22000000; strokeWidth = 2f }
        c.drawLine(0f, h * 0.33f, w, h * 0.33f, jointP)
        c.drawLine(0f, h * 0.67f, w, h * 0.67f, jointP)
        val boardDst = floatArrayOf(w * 0.15f, h * 0.20f, w * 0.83f, h * 0.26f, w * 0.83f, h * 0.74f, w * 0.15f, h * 0.80f)
        c.save(); c.translate(16f, 22f)
        c.drawPath(quadPath(boardDst), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt(); maskFilter = BlurMaskFilter(24f, BlurMaskFilter.Blur.NORMAL) })
        c.restore()
        c.drawPath(quadPath(boardDst), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(w * 0.15f, h * 0.2f, w * 0.83f, h * 0.8f, 0xFF2B2B2B.toInt(), 0xFF141414.toInt(), Shader.TileMode.CLAMP)
        })
        drawWarpedArtwork(c, art, insetQuad(boardDst, 0.10f))
        // Corner metal standoffs
        val boltP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD4D4D8.toInt() }
        for (i in 0 until 4) {
            val bx = boardDst[i * 2] + if (i == 0 || i == 3) 20f else -20f
            val by = boardDst[i * 2 + 1] + if (i < 2) 20f else -20f
            c.drawCircle(bx, by, 7f, boltP)
        }
    }

    private fun drawFrostedGlass(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFF64748B.toInt(), 0xFF334155.toInt())
        // Soft architectural mullion bars behind glass
        c.drawRect(w * 0.1f, h * 0.1f, w * 0.16f, h * 0.9f, Paint().apply { color = 0x33000000 })
        c.drawRect(w * 0.82f, h * 0.1f, w * 0.88f, h * 0.9f, Paint().apply { color = 0x33000000 })
        val panel = RectF(w * 0.12f, h * 0.14f, w * 0.88f, h * 0.86f)
        c.drawRoundRect(panel, 12f, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(panel.left, panel.top, panel.right, panel.bottom, 0x88E2E8F0.toInt(), 0x55CBD5E1.toInt(), Shader.TileMode.CLAMP)
        })
        c.drawRoundRect(panel, 12f, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = 0xAAFFFFFF.toInt() })
        val artBox = fitRect(art, RectF(panel.left + 60f, panel.top + 50f, panel.right - 60f, panel.bottom - 50f))
        val etchedP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (225 * (0.5f + 0.5f * light)).roundToInt().coerceIn(90, 255)
        }
        c.drawBitmap(art, null, artBox, etchedP)
    }

    private fun drawDebossedLeather(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFF3E2723.toInt(), 0xFF1F120E.toInt())
        val patch = RectF(w * 0.14f, h * 0.16f, w * 0.86f, h * 0.84f)
        c.drawRoundRect(patch, 22f, 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(w * 0.5f, h * 0.45f, w * 0.55f, 0xFF4E342E.toInt(), 0xFF281814.toInt(), Shader.TileMode.CLAMP)
        })
        // Stitched border
        c.drawRoundRect(RectF(patch.left + 16f, patch.top + 16f, patch.right - 16f, patch.bottom - 16f), 16f, 16f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 2.5f; color = 0xFFD7CCC8.toInt()
                pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
            })
        val artBox = fitRect(art, RectF(patch.left + 70f, patch.top + 60f, patch.right - 70f, patch.bottom - 60f))
        val debossDark = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = PorterDuffColorFilter(0xFF160B08.toInt(), PorterDuff.Mode.SRC_IN)
            alpha = (220 * light).roundToInt().coerceIn(80, 240)
        }
        val debossRim = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = PorterDuffColorFilter(0x66A1887F, PorterDuff.Mode.SRC_IN)
        }
        c.drawBitmap(art, null, RectF(artBox.left + 2f, artBox.top + 2f, artBox.right + 2f, artBox.bottom + 2f), debossRim)
        c.drawBitmap(art, null, artBox, debossDark)
    }

    private fun drawBrushedMetal(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFF1F242B.toInt(), 0xFF0D1015.toInt())
        val plate = RectF(w * 0.13f, h * 0.17f, w * 0.87f, h * 0.83f)
        c.drawRoundRect(RectF(plate.left + 8f, plate.top + 18f, plate.right + 8f, plate.bottom + 18f), 16f, 16f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x88000000.toInt(); maskFilter = BlurMaskFilter(22f, BlurMaskFilter.Blur.NORMAL) })
        c.drawRoundRect(plate, 14f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(plate.left, plate.top, plate.right, plate.bottom,
                intArrayOf(0xFF71717A.toInt(), 0xFFE4E4E7.toInt(), 0xFFA1A1AA.toInt(), 0xFF52525B.toInt()),
                floatArrayOf(0f, 0.32f, 0.65f, 1f), Shader.TileMode.CLAMP)
        })
        val brushLineP = Paint().apply { color = 0x16000000; strokeWidth = 1.2f }
        var y = plate.top + 4f
        while (y < plate.bottom) { c.drawLine(plate.left + 4f, y, plate.right - 4f, y, brushLineP); y += 4f }
        val artBox = fitRect(art, RectF(plate.left + 64f, plate.top + 52f, plate.right - 64f, plate.bottom - 52f))
        c.drawBitmap(art, null, artBox, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    }

    private fun drawCottonTshirt(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFFE4E4E7.toInt(), 0xFFA1A1AA.toInt())
        val tee = Path().apply {
            moveTo(w * 0.34f, h * 0.10f)
            quadTo(w * 0.50f, h * 0.19f, w * 0.66f, h * 0.10f)
            lineTo(w * 0.88f, h * 0.24f)
            lineTo(w * 0.80f, h * 0.44f)
            lineTo(w * 0.72f, h * 0.40f)
            lineTo(w * 0.72f, h * 0.90f)
            lineTo(w * 0.28f, h * 0.90f)
            lineTo(w * 0.28f, h * 0.40f)
            lineTo(w * 0.20f, h * 0.44f)
            lineTo(w * 0.12f, h * 0.24f)
            close()
        }
        c.save(); c.translate(6f, 16f)
        c.drawPath(tee, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55000000; maskFilter = BlurMaskFilter(24f, BlurMaskFilter.Blur.NORMAL) })
        c.restore()
        c.drawPath(tee, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(w * 0.25f, h * 0.1f, w * 0.75f, h * 0.9f, 0xFF262626.toInt(), 0xFF171717.toInt(), Shader.TileMode.CLAMP)
        })
        val printBox = fitRect(art, RectF(w * 0.35f, h * 0.28f, w * 0.65f, h * 0.64f))
        c.drawBitmap(art, null, printBox, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        if (light > 0.05f) {
            c.drawPath(tee, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(w * 0.28f, 0f, w * 0.72f, 0f,
                    intArrayOf(0x22000000, Color.argb((26 * light).roundToInt(), 255, 255, 255), 0x28000000),
                    floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
            })
        }
    }

    private fun drawCanvasTote(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFFF5F5F4.toInt(), 0xFFD6D3D1.toInt())
        val strapP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = w * 0.032f; color = 0xFFD6CFC2.toInt() }
        c.drawArc(RectF(w * 0.37f, h * 0.07f, w * 0.63f, h * 0.38f), 180f, 180f, false, strapP)
        val bag = floatArrayOf(w * 0.30f, h * 0.28f, w * 0.70f, h * 0.28f, w * 0.73f, h * 0.87f, w * 0.27f, h * 0.87f)
        c.save(); c.translate(8f, 18f)
        c.drawPath(quadPath(bag), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x44000000; maskFilter = BlurMaskFilter(20f, BlurMaskFilter.Blur.NORMAL) })
        c.restore()
        c.drawPath(quadPath(bag), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(w * 0.28f, h * 0.28f, w * 0.72f, h * 0.87f, 0xFFEDE8DF.toInt(), 0xFFD8D0C3.toInt(), Shader.TileMode.CLAMP)
        })
        val artBox = fitRect(art, RectF(w * 0.36f, h * 0.40f, w * 0.64f, h * 0.74f))
        c.drawBitmap(art, null, artBox, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = 228 })
    }

    // ======================== PRODUCT MOCKUPS (6) ========================

    private fun drawCeramicMug(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFFF1F5F9.toInt(), 0xFFCBD5E1.toInt())
        c.drawOval(w * 0.28f, h * 0.76f, w * 0.72f, h * 0.86f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x440F172A; maskFilter = BlurMaskFilter(22f, BlurMaskFilter.Blur.NORMAL)
        })
        c.drawArc(w * 0.60f, h * 0.31f, w * 0.80f, h * 0.64f, -85f, 170f, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = w * 0.045f; color = 0xFFF8FAFC.toInt(); strokeCap = Paint.Cap.ROUND
        })
        val bodyRect = RectF(w * 0.28f, h * 0.20f, w * 0.68f, h * 0.80f)
        c.drawRoundRect(bodyRect, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(bodyRect.left, 0f, bodyRect.right, 0f,
                intArrayOf(0xFFCBD5E1.toInt(), 0xFFFFFFFF.toInt(), 0xFFE2E8F0.toInt(), 0xFF94A3B8.toInt()),
                floatArrayOf(0f, 0.32f, 0.75f, 1f), Shader.TileMode.CLAMP)
        })
        drawCylindricalMesh(c, art, RectF(w * 0.32f, h * 0.29f, w * 0.64f, h * 0.71f), 14f)
        if (light > 0.05f) {
            c.drawRoundRect(bodyRect, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(bodyRect.left, 0f, bodyRect.right, 0f,
                    intArrayOf(0x33000000, Color.argb((38 * light).roundToInt(), 255, 255, 255), 0x00000000, 0x44000000),
                    floatArrayOf(0f, 0.28f, 0.65f, 1f), Shader.TileMode.CLAMP)
            })
        }
        c.drawOval(bodyRect.left, bodyRect.top - 14f, bodyRect.right, bodyRect.top + 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE2E8F0.toInt() })
        c.drawOval(bodyRect.left + 12f, bodyRect.top - 6f, bodyRect.right - 12f, bodyRect.top + 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF334155.toInt() })
    }

    private fun drawPackagingBox(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFF262626.toInt(), 0xFF121212.toInt())
        val front = floatArrayOf(w * 0.22f, h * 0.28f, w * 0.58f, h * 0.34f, w * 0.58f, h * 0.84f, w * 0.22f, h * 0.75f)
        val side = floatArrayOf(w * 0.58f, h * 0.34f, w * 0.78f, h * 0.25f, w * 0.78f, h * 0.74f, w * 0.58f, h * 0.84f)
        val top = floatArrayOf(w * 0.22f, h * 0.28f, w * 0.43f, h * 0.19f, w * 0.78f, h * 0.25f, w * 0.58f, h * 0.34f)
        c.drawOval(w * 0.20f, h * 0.72f, w * 0.80f, h * 0.89f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x77000000; maskFilter = BlurMaskFilter(26f, BlurMaskFilter.Blur.NORMAL)
        })
        c.drawPath(quadPath(top), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF4F4F5.toInt() })
        c.drawPath(quadPath(side), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB4B4BC.toInt() })
        c.drawPath(quadPath(front), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE4E4E7.toInt() })
        drawWarpedArtwork(c, art, insetQuad(front, 0.10f))
    }

    private fun drawBottleWrap(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFF1F2428.toInt(), 0xFF0E1012.toInt())
        c.drawOval(w * 0.32f, h * 0.80f, w * 0.68f, h * 0.89f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x77000000; maskFilter = BlurMaskFilter(22f, BlurMaskFilter.Blur.NORMAL)
        })
        // Cap + neck
        c.drawRoundRect(RectF(w * 0.43f, h * 0.10f, w * 0.57f, h * 0.22f), 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF18181B.toInt() })
        c.drawRoundRect(RectF(w * 0.36f, h * 0.22f, w * 0.64f, h * 0.85f), 46f, 46f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(w * 0.36f, 0f, w * 0.64f, 0f,
                intArrayOf(0xFF0F172A.toInt(), 0xFF475569.toInt(), 0xFF1E293B.toInt(), 0xFF090D16.toInt()),
                floatArrayOf(0f, 0.30f, 0.68f, 1f), Shader.TileMode.CLAMP)
        })
        drawCylindricalMesh(c, art, RectF(w * 0.37f, h * 0.36f, w * 0.63f, h * 0.76f), 10f)
        if (light > 0.05f) {
            c.drawRoundRect(RectF(w * 0.41f, h * 0.26f, w * 0.45f, h * 0.81f), 10f, 10f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb((60 * light).roundToInt(), 255, 255, 255) })
        }
    }

    private fun drawKraftCoffeeCup(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFFF3EFE8.toInt(), 0xFFDAD2C5.toInt())
        val cup = floatArrayOf(w * 0.35f, h * 0.24f, w * 0.65f, h * 0.24f, w * 0.60f, h * 0.86f, w * 0.40f, h * 0.86f)
        c.drawOval(w * 0.36f, h * 0.81f, w * 0.64f, h * 0.90f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x44000000; maskFilter = BlurMaskFilter(18f, BlurMaskFilter.Blur.NORMAL)
        })
        c.drawPath(quadPath(cup), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(w * 0.35f, 0f, w * 0.65f, 0f,
                intArrayOf(0xFF9C7A54.toInt(), 0xFFC8A67D.toInt(), 0xFFB0895F.toInt(), 0xFF7C5D3B.toInt()),
                floatArrayOf(0f, 0.35f, 0.7f, 1f), Shader.TileMode.CLAMP)
        })
        // Lid
        c.drawRoundRect(RectF(w * 0.33f, h * 0.16f, w * 0.67f, h * 0.25f), 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1F1F1F.toInt() })
        drawCylindricalMesh(c, art, RectF(w * 0.39f, h * 0.34f, w * 0.61f, h * 0.68f), 9f)
    }

    private fun drawCarryBag(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFFE5E7EB.toInt(), 0xFFCBD5E1.toInt())
        c.drawArc(RectF(w * 0.40f, h * 0.11f, w * 0.60f, h * 0.34f), 180f, 180f, false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 9f; color = 0xFF262626.toInt() })
        val front = floatArrayOf(w * 0.28f, h * 0.27f, w * 0.66f, h * 0.29f, w * 0.68f, h * 0.85f, w * 0.26f, h * 0.82f)
        val side = floatArrayOf(w * 0.66f, h * 0.29f, w * 0.76f, h * 0.25f, w * 0.77f, h * 0.78f, w * 0.68f, h * 0.85f)
        c.drawPath(quadPath(side), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF202024.toInt() })
        c.drawPath(quadPath(front), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2C2C32.toInt() })
        drawWarpedArtwork(c, art, insetQuad(front, 0.12f))
    }

    private fun drawMetallicTin(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFF18181B.toInt(), 0xFF09090B.toInt())
        val body = RectF(w * 0.33f, h * 0.22f, w * 0.67f, h * 0.82f)
        c.drawRoundRect(body, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(body.left, 0f, body.right, 0f,
                intArrayOf(0xFF52525B.toInt(), 0xFFF4F4F5.toInt(), 0xFFA1A1AA.toInt(), 0xFF3F3F46.toInt()),
                floatArrayOf(0f, 0.30f, 0.68f, 1f), Shader.TileMode.CLAMP)
        })
        drawCylindricalMesh(c, art, RectF(w * 0.35f, h * 0.30f, w * 0.65f, h * 0.74f), 11f)
        c.drawOval(body.left, body.top - 10f, body.right, body.top + 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD4D4D8.toInt() })
    }

    // ======================== PRINT & DEVICE MOCKUPS (6) ========================

    private fun drawBusinessCardMockup(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFFE2E8F0.toInt(), 0xFF94A3B8.toInt())
        val shadowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x550F172A; maskFilter = BlurMaskFilter(24f, BlurMaskFilter.Blur.NORMAL) }
        val dstBack = floatArrayOf(w * 0.28f, h * 0.16f, w * 0.84f, h * 0.24f, w * 0.78f, h * 0.66f, w * 0.22f, h * 0.56f)
        c.drawPath(quadPath(dstBack), shadowP)
        c.drawPath(quadPath(dstBack), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1F1F23.toInt() })

        val dstFront = floatArrayOf(w * 0.15f, h * 0.30f, w * 0.74f, h * 0.22f, w * 0.83f, h * 0.70f, w * 0.23f, h * 0.80f)
        c.save(); c.translate(6f, 18f); c.drawPath(quadPath(dstFront), shadowP); c.restore()
        drawWarpedArtwork(c, art, dstFront)
        if (light > 0.05f) {
            c.drawPath(quadPath(dstFront), Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(w * 0.15f, h * 0.2f, w * 0.75f, h * 0.8f, Color.argb((44 * light).roundToInt(), 255, 255, 255), 0x00FFFFFF, Shader.TileMode.CLAMP)
            })
        }
    }

    private fun drawTrifoldBrochure(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFFE5E5E5.toInt(), 0xFFA3A3A3.toInt())
        val p1 = floatArrayOf(w * 0.12f, h * 0.22f, w * 0.37f, h * 0.18f, w * 0.37f, h * 0.78f, w * 0.12f, h * 0.82f)
        val p2 = floatArrayOf(w * 0.37f, h * 0.18f, w * 0.63f, h * 0.24f, w * 0.63f, h * 0.84f, w * 0.37f, h * 0.78f)
        val p3 = floatArrayOf(w * 0.63f, h * 0.24f, w * 0.88f, h * 0.19f, w * 0.88f, h * 0.79f, w * 0.63f, h * 0.84f)
        listOf(p1, p2, p3).forEachIndexed { idx, quad ->
            drawWarpedArtwork(c, art, quad)
            if (idx == 1) c.drawPath(quadPath(quad), Paint().apply { color = 0x22000000 })
        }
    }

    private fun drawStreetHoardingMockup(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFF18181B.toInt(), 0xFF3F3F46.toInt())
        c.drawRect(0f, h * 0.72f, w, h, Paint().apply { color = 0xFF141416.toInt() })
        val polePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF52525B.toInt() }
        c.drawRect(w * 0.26f, h * 0.62f, w * 0.30f, h * 0.92f, polePaint)
        c.drawRect(w * 0.70f, h * 0.58f, w * 0.74f, h * 0.92f, polePaint)
        val frameDst = floatArrayOf(w * 0.11f, h * 0.15f, w * 0.89f, h * 0.19f, w * 0.89f, h * 0.65f, w * 0.11f, h * 0.70f)
        c.drawPath(quadPath(frameDst), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0A0A0C.toInt() })
        val artDst = floatArrayOf(w * 0.13f, h * 0.17f, w * 0.87f, h * 0.21f, w * 0.87f, h * 0.63f, w * 0.13f, h * 0.68f)
        drawWarpedArtwork(c, art, artDst)
    }

    private fun drawFramedPoster(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFFF4F4F5.toInt(), 0xFFD4D4D8.toInt())
        val frame = RectF(w * 0.24f, h * 0.10f, w * 0.76f, h * 0.90f)
        c.drawRect(RectF(frame.left + 12f, frame.top + 18f, frame.right + 12f, frame.bottom + 18f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x44000000; maskFilter = BlurMaskFilter(26f, BlurMaskFilter.Blur.NORMAL) })
        c.drawRect(frame, Paint().apply { color = 0xFF1A1A1A.toInt() })
        val mat = RectF(frame.left + 18f, frame.top + 18f, frame.right - 18f, frame.bottom - 18f)
        c.drawRect(mat, Paint().apply { color = 0xFFFAFAFA.toInt() })
        val artRect = fitRect(art, RectF(mat.left + 28f, mat.top + 28f, mat.right - 28f, mat.bottom - 28f))
        c.drawBitmap(art, null, artRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    }

    private fun drawPhoneFrameMockup(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFF18181B.toInt(), 0xFF09090B.toInt())
        val phoneW = h * 0.44f
        val phoneH = h * 0.84f
        val left = (w - phoneW) / 2f
        val top = (h - phoneH) / 2f
        val frameRect = RectF(left, top, left + phoneW, top + phoneH)
        c.drawRoundRect(RectF(left + 10f, top + 20f, frameRect.right + 10f, frameRect.bottom + 20f), 42f, 42f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x88000000.toInt(); maskFilter = BlurMaskFilter(28f, BlurMaskFilter.Blur.NORMAL) })
        c.drawRoundRect(frameRect, 40f, 40f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF090B10.toInt() })
        c.drawRoundRect(frameRect, 40f, 40f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = 0xFF52525B.toInt() })
        val screen = RectF(left + 14f, top + 16f, frameRect.right - 14f, frameRect.bottom - 16f)
        c.save()
        c.clipPath(Path().apply { addRoundRect(screen, 30f, 30f, Path.Direction.CW) })
        c.drawRect(screen, Paint().apply { color = 0xFF121214.toInt() })
        c.drawBitmap(art, null, fitRect(art, screen), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        c.restore()
        c.drawRoundRect(RectF(w / 2f - 36f, top + 24f, w / 2f + 36f, top + 38f), 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF090B10.toInt() })
    }

    private fun drawLaptopScreen(c: Canvas, art: Bitmap, w: Float, h: Float, light: Float, bgCol: Int?) {
        drawStudioBackdrop(c, w, h, bgCol, 0xFF27272A.toInt(), 0xFF141416.toInt())
        val lid = RectF(w * 0.17f, h * 0.15f, w * 0.83f, h * 0.72f)
        c.drawRoundRect(lid, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF09090B.toInt() })
        c.drawRoundRect(lid, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = 0xFF52525B.toInt() })
        val scr = RectF(lid.left + 16f, lid.top + 18f, lid.right - 16f, lid.bottom - 16f)
        c.drawRect(scr, Paint().apply { color = 0xFF141418.toInt() })
        c.drawBitmap(art, null, fitRect(art, scr), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        val base = floatArrayOf(w * 0.14f, h * 0.72f, w * 0.86f, h * 0.72f, w * 0.94f, h * 0.83f, w * 0.06f, h * 0.83f)
        c.drawPath(quadPath(base), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, h * 0.72f, 0f, h * 0.83f, 0xFFD4D4D8.toInt(), 0xFF71717A.toInt(), Shader.TileMode.CLAMP)
        })
    }

    // ======================== HELPERS ========================

    private fun drawCylindricalMesh(c: Canvas, art: Bitmap, artRect: RectF, arcPx: Float) {
        val cols = 12
        val verts = FloatArray((cols + 1) * 2 * 2)
        for (i in 0..cols) {
            val u = i.toFloat() / cols
            val x = artRect.left + artRect.width() * u
            val curve = sin(u * PI).toFloat() * arcPx
            verts[i * 2] = x
            verts[i * 2 + 1] = artRect.top + curve
            verts[(cols + 1 + i) * 2] = x
            verts[(cols + 1 + i) * 2 + 1] = artRect.bottom + curve
        }
        c.drawBitmapMesh(art, cols, 1, verts, 0, null, 0, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    }

    private fun fitRect(art: Bitmap, target: RectF): RectF {
        val sc = minOf(target.width() / art.width.coerceAtLeast(1), target.height() / art.height.coerceAtLeast(1))
        val dw = art.width * sc
        val dh = art.height * sc
        return RectF(target.centerX() - dw / 2f, target.centerY() - dh / 2f, target.centerX() + dw / 2f, target.centerY() + dh / 2f)
    }

    private fun insetQuad(dst: FloatArray, frac: Float): FloatArray {
        val cx = (dst[0] + dst[2] + dst[4] + dst[6]) * 0.25f
        val cy = (dst[1] + dst[3] + dst[5] + dst[7]) * 0.25f
        val s = 1f - frac * 2f
        return FloatArray(8) { i ->
            val v = dst[i]
            val c = if (i % 2 == 0) cx else cy
            c + (v - c) * s
        }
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
