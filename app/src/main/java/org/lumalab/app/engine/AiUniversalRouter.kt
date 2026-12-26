package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.lumalab.app.model.CanvasLayer
import org.lumalab.app.model.FontEntry
import org.lumalab.app.model.ImageLayer
import org.lumalab.app.model.ProjectState
import org.lumalab.app.model.ShapeLayer
import org.lumalab.app.model.TextLayer
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class AiUniversalIntent {
    REMOVE_TEXT,
    DECOMPOSE_EDITABLE,
    UPSCALE_4K,
    REMOVE_BG,
    GENERATE_IMAGE,
    AI_IMAGE_EDIT,
    CREATE_POSTER,
    EDIT_CANVAS_LAYERS,
    CHAT
}

enum class UserScriptLang {
    ENGLISH,
    MALAYALAM,
    MANGLISH,
    URDU,
    ARABIC,
    HINDI
}

data class TextRemovalResult(
    val cleanedBitmap: Bitmap,
    val detectedRegions: Int
)

data class ExtractedGraphicItem(
    val name: String,
    val bitmap: Bitmap,
    val rectNorm: RectF
)

data class OfflineDecomposeResult(
    val cleanBackground: Bitmap,
    val subjectCutout: Bitmap?,
    val subjectRectNorm: RectF?,
    val shapes: List<AiDesignAction.AddShape>,
    val texts: List<AiDesignAction.AddText>,
    val summaryMessage: String,
    val graphicElements: List<ExtractedGraphicItem> = emptyList()
)

/**
 * Fast, multilingual plain-text intent router + 100% offline text removal & image decomposition.
 * Supports English, Malayalam (മലയാളം), Manglish, Urdu (اردو), Arabic (العربية), and Hindi (हिन्दी).
 * Zero blind 4-layer poster fallback!
 */
object AiUniversalRouter {

    fun detectUserScript(text: String): UserScriptLang {
        if (text.any { it in '\u0D00'..'\u0D7F' }) return UserScriptLang.MALAYALAM
        if (text.any { it in '\u0900'..'\u097F' }) return UserScriptLang.HINDI
        if (text.any { it in '\u0600'..'\u06FF' }) {
            val urduChars = setOf('ٹ', 'ڈ', 'ڑ', 'ے', 'ں', 'ہ', 'ھ', 'پ', 'چ', 'ژ', 'گ', 'ک', 'ی')
            val hasUrduChar = text.any { it in urduChars }
            val urduWords = listOf("ہٹا", "مٹا", "کریں", "بنائیں", "بیک گراؤنڈ", "ٹیکسٹ", "پوسٹر", "کوالٹی", "سارا", "ایڈیٹ")
            return if (hasUrduChar || urduWords.any { it in text }) UserScriptLang.URDU else UserScriptLang.ARABIC
        }
        val low = text.lowercase(Locale.US)
        val manglishMarkers = listOf(
            "akkuka", "aakkuka", "akk", "aakk", "cheyy", "kalay", "matt", "koott", "koot",
            "undakk", "ezhuth", "niram", "valuth", "cheruth", "edath", "valath", "mukal", "thazhe"
        )
        if (manglishMarkers.any { it in low }) return UserScriptLang.MANGLISH
        return UserScriptLang.ENGLISH
    }

    /**
     * Ultra-fast (<1ms) deterministic multilingual intent classifier.
     */
    fun detectIntent(
        rawPrompt: String,
        hasCanvasImage: Boolean,
        hasCanvasText: Boolean,
        hasCanvasLayers: Boolean
    ): AiUniversalIntent {
        val raw = rawPrompt.trim()
        val low = raw.lowercase(Locale.US)
        if (raw.isBlank()) return AiUniversalIntent.CHAT

        // 1. REMOVE_TEXT (highest priority so "remove all text" NEVER creates a poster)
        val removeVerbs = listOf(
            "remove", "erase", "delete", "clear", "clean", "strip", "wipe",
            "മാറ്റ", "കള", "നീക്ക", "kalay", "matt", "neekk",
            "ہٹا", "مٹا", "ختم", "صاف", "إزالة", "ازالة", "حذف", "امسح", "हटा", "मिटा"
        )
        val textNouns = listOf(
            "text", "typography", "writing", "words", "word", "letter", "letters", "caption", "captions",
            "ടെക്സ്റ്റ്", "എഴുത്ത്", "എഴുത്തുകൾ", "അക്ഷര", "ezhuth",
            "ٹیکسٹ", "لکھائی", "تحریر", "الفاظ", "النص", "نصوص", "كتابة", "टेक्स्ट", "लिखावट", "शब्द"
        )
        if (removeVerbs.any { it in low || it in raw } && textNouns.any { it in low || it in raw }) {
            return AiUniversalIntent.REMOVE_TEXT
        }

        // 2. DECOMPOSE_EDITABLE (strictly requires editable/decompose/separate phrases — never bare "full")
        val decomposePhrases = listOf(
            "full editable", "fully editable", "make editable", "make it editable", "convert to editable",
            "convert image to editable", "editable layers", "separate layers", "split layers",
            "decompose", "extract layers", "separate text", "make poster editable",
            "ഫുൾ എഡിറ്റബിൾ", "എഡിറ്റബിൾ ആക്ക", "ലെയർ ആക്ക", "ലെയറുകളാക്ക", "വേർതിരിക്ക",
            "full editable akk", "editable akk", "editable aakk", "layer akk", "layer aakk",
            "ایڈیٹ ایبل", "فل ایڈیٹ ایبل", "قابل تدوین", "لیئرز الگ", "طبقات منفصلة",
            "फुल एडिटेबल", "एडिटेबल बना", "लेयर अलग"
        )
        if (decomposePhrases.any { it in low || it in raw }) {
            return AiUniversalIntent.DECOMPOSE_EDITABLE
        }

        // 3. UPSCALE_4K
        val upscalePhrases = listOf(
            "4k", "upscale", "hd quality", "increase quality", "enhance quality", "improve quality",
            "super resolution", "sharpen to 4k", "high resolution", "make hd",
            "ക്വാളിറ്റി കൂട്ട", "കോളിറ്റി കൂട്ട", "ക്വാളിറ്റി വർദ്ധ", "hd ആക്ക", "4k ആക്ക",
            "quality koott", "quality koot", "hd akk", "4k akk", "clear akk",
            "کوالٹی بڑھا", "کوالٹی بہتر", "4k کریں", "ایچ ڈی کریں", "رفع الدقة", "تحسين الجودة",
            "क्वालिटी बढ़ा", "4k कर"
        )
        if (upscalePhrases.any { it in low || it in raw }) {
            return AiUniversalIntent.UPSCALE_4K
        }

        // 4. REMOVE_BG
        val removeBgPhrases = listOf(
            "remove bg", "remove background", "erase background", "delete background",
            "cutout", "cut out", "transparent bg", "transparent background", "no background",
            "ബാക്ക്ഗ്രൗണ്ട് മാറ്റ", "ബാക്ക്ഗ്രൗണ്ട് കള", "ബാക്ക്ഗ്രൗണ്ട് റിമൂവ്", "bg മാറ്റ", "bg കള",
            "bg matt", "bg kalay", "bg remove", "background matt", "background kalay",
            "بیک گراؤنڈ ہٹا", "بیک گراؤنڈ ختم", "بیک گراؤنڈ مٹا", "پس منظر ہٹا",
            "إزالة الخلفية", "حذف الخلفية", "बैकग्राउंड हटा"
        )
        if (removeBgPhrases.any { it in low || it in raw }) {
            return AiUniversalIntent.REMOVE_BG
        }

        // 5. CREATE_POSTER (ONLY explicit poster/flyer/banner/card/thumbnail creation requests)
        val posterCreateVerbs = listOf(
            "create", "make", "design", "build", "generate", "draft",
            "ഉണ്ടാക്ക", "ഡിസൈൻ", "നിർമ്മ", "undakk", "akk", "design cheyy",
            "بنا", "ڈیزائن", "تخلیق", "تصميم", "إنشاء", "بना", "डिज़ाइन"
        )
        val posterNouns = listOf(
            "poster", "flyer", "banner", "thumbnail", "invitation", "brochure",
            "wedding card", "business card", "visiting card", "offer card", "layout", "ad design",
            "പോസ്റ്റർ", "ഫ്ലയർ", "ബാനർ", "കാർഡ്", "പരസ്യം",
            "پوسٹر", "بینر", "اشتہار", "کارڈ", "بوستر", "بانر", "पोस्टर", "बैनर", "फ्लायर"
        )
        if (posterNouns.any { it in low || it in raw } &&
            (posterCreateVerbs.any { it in low || it in raw } || low.startsWith("poster ") || "for " in low)
        ) {
            return AiUniversalIntent.CREATE_POSTER
        }

        // 6. GENERATE_IMAGE (pure image/photo/artwork generation)
        val genImgPhrases = listOf(
            "generate image", "create image", "draw a ", "draw an ", "draw me ",
            "paint a ", "illustration of", "photo of", "render a ", "make an image",
            "ഇമേജ് ഉണ്ടാക്ക", "ചിത്രം ഉണ്ടാക്ക", "ഫോട്ടോ ഉണ്ടാക്ക",
            "تصویر بنا", "امیج بنا", "توليد صورة", "إنشاء صورة", "इमेज बना", "फोटो बना"
        )
        if (genImgPhrases.any { it in low || it in raw }) {
            return AiUniversalIntent.GENERATE_IMAGE
        }

        // 7. AI_IMAGE_EDIT (only when an image exists AND user asks for visual AI restyle/transformation)
        val aiPhotoEditHints = listOf(
            "turn into", "restyle", "anime", "cartoon", "cyberpunk", "watercolor", "oil painting",
            "change background to", "replace background with", "add sunglasses", "sunset background",
            "remove person", "remove object", "change outfit", "change hair"
        )
        if (hasCanvasImage && aiPhotoEditHints.any { it in low }) {
            return AiUniversalIntent.AI_IMAGE_EDIT
        }

        // 8. EDIT_CANVAS_LAYERS (explicit direct layer/canvas commands)
        val directEditKeywords = listOf(
            "add text", "add heading", "change color", "change font", "move ", "resize", "bigger", "smaller",
            "rotate", "opacity", "transparent", "fade", "shadow", "stroke", "outline", "blur",
            "brightness", "exposure", "contrast", "saturation", "black and white", "b&w", "grayscale",
            "flip", "mirror", "circle crop", "duplicate", "bring to front", "send to back",
            "delete layer", "remove layer", "background color", "align center", "center it",
            "വലുതാക്ക", "ചെറുതാക്ക", "തിരിക്ക", "ബ്ലർ", "ഷാഡോ", "സ്ട്രോക്ക്", "നടുവിൽ", "ഇടത്തോട്ട്", "വലത്തോട്ട്",
            "മുകളിലേക്ക്", "താഴേക്ക്", "നിറം മാറ്റ", "ഫോണ്ട് മാറ്റ", "niram matt", "valuthakk", "cheruthakk",
            "رنگ تبدیل", "فونٹ تبدیل", "سائز بڑا", "سائز چھوٹا", "گھمائیں", "شیڈو", "بلر",
            "تغيير اللون", "تغيير الخط", "تدوير", "रंग बदल", "फॉन्ट बदल"
        )
        if (directEditKeywords.any { it in low || it in raw } ||
            (hasCanvasLayers && listOf("gold", "red", "white", "black", "blue", "green", "yellow").any {
                it in low && ("color" in low || "background" in low || "text" in low || "heading" in low)
            })
        ) {
            return AiUniversalIntent.EDIT_CANVAS_LAYERS
        }

        // 9. CHAT (questions, greetings, copywriting, translations, single unclear words like "full" / "hi")
        return AiUniversalIntent.CHAT
    }

    /**
     * 100% Offline Baked-In Text Removal on a Raster Image:
     * 1. Detects text regions via bundled Tesseract OCR (`mal+eng+ara`) + OpenCV morphological text strokes.
     * 2. Expands mask safely for outlines/shadows.
     * 3. Runs multi-scale OpenCV TELEA inpainting bounded to live device RAM.
     */
    suspend fun removeBakedTextOffline(
        context: Context,
        source: Bitmap,
        effortLevel: String = "High"
    ): Result<TextRemovalResult> = withContext(Dispatchers.Default) {
        runCatching {
            currentCoroutineContext().ensureActive()
            val budget = DeviceTierManager.queryLiveMemoryBudget(context)
            val safeMaxEdge = when (budget.ramClass) {
                RamSafetyClass.LOW_3GB -> 768
                RamSafetyClass.MID_4GB -> 1024
                RamSafetyClass.UPPER_6GB -> 1280
                RamSafetyClass.HIGH_8GB, RamSafetyClass.ULTRA_12GB -> 1440
            }
            val origW = source.width.coerceAtLeast(1)
            val origH = source.height.coerceAtLeast(1)
            val sc = min(1f, safeMaxEdge.toFloat() / max(origW, origH).toFloat())
            val workW = (origW * sc).roundToInt().coerceAtLeast(32)
            val workH = (origH * sc).roundToInt().coerceAtLeast(32)
            val work = if (sc < 0.99f) Bitmap.createScaledBitmap(source, workW, workH, true) else source.copy(Bitmap.Config.ARGB_8888, false)
            try {
                val boxes = LocalPosterDecomposer.detectTextBoxesForRemoval(context, work, effortLevel)
                if (boxes.isEmpty()) {
                    return@runCatching TextRemovalResult(work, 0)
                }
                val cleaned = LocalPosterDecomposer.inpaintPosterBackgroundWithOpenCv(
                    source = work,
                    boxesNorm = boxes,
                    maxSide = safeMaxEdge
                )
                if (cleaned !== work && !work.isRecycled) work.recycle()
                TextRemovalResult(cleaned, boxes.size)
            } catch (t: Throwable) {
                if (!work.isRecycled) work.recycle()
                throw t
            }
        }
    }

    /**
     * 100% Offline-First Full-Editable Image Decomposition:
     * 1. Extracts real TextLayers via Tesseract OCR (`mal+eng+ara`) + ink sampling + script font matching.
     * 2. Separates foreground Subject Cutout via BestQualityEngineSelector (only when 3%..85% coverage).
     * 3. Produces clean inpainted Base Background ImageLayer with text & separated subject cleanly removed.
     */
    suspend fun decomposeImageOfflineFirst(
        context: Context,
        source: Bitmap,
        canvasW: Int,
        canvasH: Int,
        effortLevel: String = "Medium",
        lang: UserScriptLang = UserScriptLang.ENGLISH
    ): Result<OfflineDecomposeResult> = withContext(Dispatchers.Default) {
        runCatching {
            currentCoroutineContext().ensureActive()
            val budget = DeviceTierManager.queryLiveMemoryBudget(context)
            val safeEdge = when (budget.ramClass) {
                RamSafetyClass.LOW_3GB -> 768
                RamSafetyClass.MID_4GB -> 1024
                RamSafetyClass.UPPER_6GB -> 1280
                RamSafetyClass.HIGH_8GB, RamSafetyClass.ULTRA_12GB -> 1440
            }
            val origW = source.width.coerceAtLeast(1)
            val origH = source.height.coerceAtLeast(1)
            val sc = min(1f, safeEdge.toFloat() / max(origW, origH).toFloat())
            val w = (origW * sc).roundToInt().coerceAtLeast(32)
            val h = (origH * sc).roundToInt().coerceAtLeast(32)
            val work = if (sc < 0.99f) Bitmap.createScaledBitmap(source, w, h, true) else source.copy(Bitmap.Config.ARGB_8888, false)

            try {
                // 1. Extract text blocks via bundled Tesseract OCR
                val (textActions, textBoxes) = LocalPosterDecomposer.detectOfflineTextsPublic(
                    context = context,
                    source = work,
                    canvasH = canvasH,
                    effortLevel = effortLevel
                )

                // 2. Separate foreground subject cutout + keep full-frame alpha mask for exact silhouette inpainting
                var subjBitmap: Bitmap? = null
                var subjRectNorm: RectF? = null
                var subjAlphaMask: ByteArray? = null
                var subjMaskW = 0
                var subjMaskH = 0
                val cutRes = BestQualityEngineSelector.removeBackgroundBestQuality(
                    context = context,
                    source = work,
                    mode = AiCutoutMode.AUTO_SUBJECT,
                    edgeRefine = 2
                ).getOrNull()
                if (cutRes != null && !cutRes.bitmap.isRecycled) {
                    val cw = cutRes.bitmap.width
                    val ch = cutRes.bitmap.height
                    val px = IntArray(cw * ch).also { cutRes.bitmap.getPixels(it, 0, cw, 0, 0, cw, ch) }
                    val alphaArr = ByteArray(cw * ch)
                    var minX = cw; var minY = ch; var maxX = -1; var maxY = -1; var fg = 0
                    for (y in 0 until ch) {
                        val row = y * cw
                        for (x in 0 until cw) {
                            val a = (px[row + x] ushr 24) and 0xFF
                            alphaArr[row + x] = a.toByte()
                            if (a > 90) {
                                fg++
                                if (x < minX) minX = x
                                if (x > maxX) maxX = x
                                if (y < minY) minY = y
                                if (y > maxY) maxY = y
                            }
                        }
                    }
                    val cov = fg.toFloat() / (cw * ch).coerceAtLeast(1).toFloat()
                    if (maxX > minX && maxY > minY && cov in 0.03f..0.85f) {
                        val croppedSubj = Bitmap.createBitmap(
                            cutRes.bitmap,
                            minX,
                            minY,
                            (maxX - minX + 1).coerceIn(1, cw - minX),
                            (maxY - minY + 1).coerceIn(1, ch - minY)
                        )
                        if (cutRes.bitmap !== croppedSubj && !cutRes.bitmap.isRecycled) cutRes.bitmap.recycle()
                        subjBitmap = croppedSubj
                        subjRectNorm = RectF(
                            minX.toFloat() / cw,
                            minY.toFloat() / ch,
                            (maxX + 1).toFloat() / cw,
                            (maxY + 1).toFloat() / ch
                        )
                        subjAlphaMask = alphaArr
                        subjMaskW = cw
                        subjMaskH = ch
                    } else if (!cutRes.bitmap.isRecycled) {
                        cutRes.bitmap.recycle()
                    }
                }

                // 3. Detect editable Shape layers + their exact bounding rects
                val (shapes, shapeBoxes) = LocalPosterDecomposer.detectOfflineShapesWithBoxesPublic(work, subjRectNorm)
                val keptShapes = shapes.take(8)
                val keptShapeBoxes = shapeBoxes.take(8)

                // 4. Detect distinct remaining graphic elements / icons / badges / illustrations
                val occupied = ArrayList<RectF>(textBoxes.size + keptShapeBoxes.size + 1)
                occupied.addAll(textBoxes)
                occupied.addAll(keptShapeBoxes)
                if (subjRectNorm != null) occupied.add(subjRectNorm)
                val extractedGraphics = LocalPosterDecomposer.detectOfflineGraphicElementsPublic(
                    source = work,
                    occupiedBoxes = occupied,
                    maxElements = 6
                ).map { ExtractedGraphicItem(it.name, it.bitmap, it.rectNorm) }

                // 5. Inpaint ALL detected text, shapes, graphic elements & exact subject silhouette from base background
                val eraseBoxes = ArrayList<RectF>(textBoxes.size + keptShapeBoxes.size + extractedGraphics.size + 4)
                eraseBoxes.addAll(textBoxes)
                eraseBoxes.addAll(LocalPosterDecomposer.detectTextBoxesForRemoval(context, work, effortLevel))
                eraseBoxes.addAll(keptShapeBoxes)
                extractedGraphics.forEach { eraseBoxes.add(it.rectNorm) }
                if (subjRectNorm != null && subjAlphaMask == null) {
                    eraseBoxes.add(subjRectNorm)
                }
                val cleanBg = if (eraseBoxes.isNotEmpty() || subjAlphaMask != null) {
                    LocalPosterDecomposer.inpaintPosterBackgroundWithOpenCv(
                        source = work,
                        boxesNorm = eraseBoxes,
                        maxSide = safeEdge,
                        extraAlphaMask = subjAlphaMask,
                        extraMaskW = subjMaskW,
                        extraMaskH = subjMaskH
                    )
                } else {
                    work.copy(Bitmap.Config.ARGB_8888, false)
                }

                val subjCount = if (subjBitmap != null) 1 else 0
                val gfxCount = extractedGraphics.size
                val summary = when (lang) {
                    UserScriptLang.MALAYALAM -> "ഇമേജ് എഡിറ്റബിൾ ലെയറുകളാക്കി: 1 ക്ലീൻ ബാക്ക്ഗ്രൗണ്ട്" +
                        (if (subjCount > 0) " + 1 സബ്ജക്റ്റ് കട്ടൗട്ട്" else "") +
                        (if (gfxCount > 0) " + $gfxCount ഗ്രാഫിക്സ്" else "") +
                        (if (keptShapes.isNotEmpty()) " + ${keptShapes.size} ഷേപ്പ്" else "") +
                        " + ${textActions.size} എഡിറ്റബിൾ ടെക്സ്റ്റ് ലെയറുകൾ."
                    UserScriptLang.URDU -> "تصویر کو ایڈیٹ ایبل لیئرز میں تبدیل کر دیا گیا: 1 کلین بیک گراؤنڈ" +
                        (if (subjCount > 0) " + 1 سبجیکٹ کٹ آؤٹ" else "") +
                        (if (gfxCount > 0) " + $gfxCount گرافکس" else "") +
                        (if (keptShapes.isNotEmpty()) " + ${keptShapes.size} شیپس" else "") +
                        " + ${textActions.size} ایڈیٹ ایبل ٹیکسٹ لیئرز۔"
                    else -> "Converted into editable layers: 1 clean background" +
                        (if (subjCount > 0) " + 1 subject cutout" else "") +
                        (if (gfxCount > 0) " + $gfxCount graphic(s)" else "") +
                        (if (keptShapes.isNotEmpty()) " + ${keptShapes.size} shape(s)" else "") +
                        " + ${textActions.size} editable Text layer(s)."
                }
                OfflineDecomposeResult(
                    cleanBackground = cleanBg,
                    subjectCutout = subjBitmap,
                    subjectRectNorm = subjRectNorm,
                    shapes = keptShapes,
                    texts = textActions,
                    summaryMessage = summary,
                    graphicElements = extractedGraphics
                )
            } finally {
                if (!work.isRecycled) work.recycle()
            }
        }
    }

    /**
     * Compact live canvas state summary for fast LLM chat/layer-edit prompting.
     */
    fun buildCompactCanvasSummary(state: ProjectState): String {
        val selId = state.selectedLayerId
        val sb = StringBuilder()
        sb.append("Canvas=").append(state.canvasWidth).append('x').append(state.canvasHeight)
            .append(", layers=").append(state.layers.size).append(": ")
        state.layers.takeLast(14).forEach { l ->
            val mark = if (l.id == selId) "*" else ""
            sb.append('[').append(mark).append(l.name.take(16))
            when (l) {
                is TextLayer -> sb.append(" Text='").append(l.text.take(28).replace('\n', ' ')).append('\'')
                is ImageLayer -> sb.append(" Img")
                is ShapeLayer -> sb.append(" Shape")
                else -> sb.append(' ').append(l.javaClass.simpleName)
            }
            sb.append(']')
        }
        return sb.toString()
    }

    fun buildOfflineConversationalReply(prompt: String, lang: UserScriptLang, project: ProjectState): String {
        val hasImg = project.layers.any { it is ImageLayer }
        val hasTxt = project.layers.any { it is TextLayer }
        val statusHint = buildString {
            if (hasImg) append("image layer")
            if (hasImg && hasTxt) append(" & ")
            if (hasTxt) append("text layer(s)")
            if (!hasImg && !hasTxt) append("blank canvas (${project.canvasWidth}×${project.canvasHeight})")
        }
        return when (lang) {
            UserScriptLang.MALAYALAM -> "നിങ്ങളുടെ ക്യാൻവാസിൽ ഇപ്പോൾ $statusHint ഉണ്ട്. " +
                "\"എല്ലാ ടെക്സ്റ്റും മാറ്റുക\", \"ഫുൾ എഡിറ്റബിൾ ആക്കുക\", \"ബാക്ക്ഗ്രൗണ്ട് മാറ്റുക\", \"ക്വാളിറ്റി കൂട്ടുക\", " +
                "അല്ലെങ്കിൽ \"ഒരു പോസ്റ്റർ ഉണ്ടാക്കുക\" എന്ന് ടൈപ്പ് ചെയ്യാം."
            UserScriptLang.URDU -> "آپ کے کینوس پر اس وقت $statusHint موجود ہے۔ " +
                "آپ ٹائپ کر سکتے ہیں: \"سارا ٹیکسٹ ہٹا دیں\"، \"فل ایڈیٹ ایبل بنائیں\"، \"بیک گراؤنڈ ہٹائیں\"، \"کوالٹی بڑھائیں\"، یا \"ایک پوسٹر بنائیں\"۔"
            UserScriptLang.ARABIC -> "مساحة العمل تحتوي حالياً على $statusHint. يمكنك كتابة طلب مثل: إزالة النص، إزالة الخلفية، تحسين الجودة 4K، أو تصميم بوستر."
            UserScriptLang.HINDI -> "आपके कैनवास पर अभी $statusHint है। आप लिख सकते हैं: \"सारा टेक्स्ट हटाएं\", \"फुल एडिटेबल बनाएं\", \"बैकग्राउंड हटाएं\", या \"पोस्टर बनाएं\"।"
            else -> "Your canvas currently has $statusHint (left unchanged). " +
                "Try typing plain commands like \"remove all text\", \"make this fully editable\", \"remove background\", \"4K upscale\", or \"create a poster for ...\". " +
                "For general AI chat, select a Cloud model with an API key in AI Settings (or download Gemma 4 in Local AI)."
        }
    }

    fun formatLocalScriptError(msg: String, lang: UserScriptLang): String = when (lang) {
        UserScriptLang.MALAYALAM -> "പിശക്: $msg"
        UserScriptLang.URDU -> "خرابی: $msg"
        else -> msg
    }
}
