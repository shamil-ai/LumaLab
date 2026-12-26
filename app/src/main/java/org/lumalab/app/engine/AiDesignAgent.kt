package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.lumalab.app.model.FontEntry
import org.lumalab.app.model.ProjectState
import java.util.Locale
import kotlin.math.roundToInt

data class AiLayoutBlueprintOption(
    val id: String,
    val title: String,
    val subtitle: String,
    val planJson: String
)

data class AiDesignAgentRunResult(
    val success: Boolean,
    val projectState: ProjectState,
    val replyText: String,
    val steps: List<AiChatStep>,
    val previewBitmap: Bitmap?,
    val telemetry: AiExecutionTelemetry,
    val layoutOptions: List<AiLayoutBlueprintOption> = emptyList(),
    val errorMessage: String? = null
)

/**
 * Phase 2 & 4 Autonomous Editable-Layer Design Agent:
 * 1. Inspects installed Malayalam/Arabic/English fonts from FontManager & optional BrandKit.
 * 2. Splits up to 6 reference images into Photo (direct canvas placement) vs Style (vision mood reference).
 * 3. Instructs the active LLM (respecting Free | Paid billing guardrails) to output strict JSON tool calls ONLY.
 * 4. Executes tools deterministically + runs Layout Geometry Check (no overlaps, no off-canvas clipping).
 * 5. Runs 1 Vision Correction Pass on rendered compact preview to polish spacing & hierarchy.
 * 6. Optionally builds 3 distinct editable layout blueprints users can switch with 1 tap.
 */
object AiDesignAgent {

    suspend fun runEditablePosterAgent(
        context: Context,
        prompt: String,
        config: AiConfig,
        initialProject: ProjectState,
        installedFonts: List<FontEntry>,
        attachments: List<AiReferenceAttachment> = emptyList(),
        brandKit: BrandKitProfile? = null,
        generateThreeLayouts: Boolean = false,
        onChecklistUpdate: (List<AiChatStep>, String) -> Unit = { _, _ -> }
    ): AiDesignAgentRunResult = withContext(Dispatchers.Default) {
        val t0 = System.currentTimeMillis()
        val steps = mutableListOf(
            AiChatStep("Selecting Fonts", "...", done = false),
            AiChatStep("Generating Background/Images", "...", done = false),
            AiChatStep("Placing Layers", "...", done = false),
            AiChatStep("Checking Alignment", "...", done = false)
        )
        fun markStep(idx: Int, elapsedMs: Long, statusMsg: String) {
            val sec = String.format(Locale.US, "%.1fs", elapsedMs / 1000f)
            steps[idx] = steps[idx].copy(durationSec = sec, done = true)
            onChecklistUpdate(steps.toList(), statusMsg)
        }

        // Step 1: Fonts catalog (Unicode-safe Malayalam, Arabic, Hindi & English shortlist from font_index_v2.json)
        onChecklistUpdate(steps.toList(), "Selecting Fonts (${installedFonts.size} indexed)...")
        val shortlist = FontManager.buildAiInstalledFontShortlist(context, installedFonts)
        markStep(0, System.currentTimeMillis() - t0, "Selected fonts (${installedFonts.size} indexed)")
        currentCoroutineContext().ensureActive()

        // Step 2: Process up to 6 tagged References + BrandKit
        val clippedRefs = attachments.take(6)
        val photoRefs = clippedRefs.filter { it.tag == AiRefTag.PHOTO }
        val styleRefs = clippedRefs.filter { it.tag == AiRefTag.STYLE }
        val styleB64 = styleRefs.mapNotNull { ref ->
            runCatching { AiStudioEngine.bitmapToJpegB64(ref.bitmap, 512f, 80) }.getOrNull()
        }

        // Request structured JSON tool-call plan from Cloud LLM in active Free | Paid mode
        val brandJson = if (brandKit != null && brandKit.injectIntoAi) {
            JSONObject().apply {
                put("brandName", brandKit.brandName)
                put("primaryColor", String.format("#%06X", brandKit.primaryColor and 0xFFFFFF))
                put("secondaryColor", String.format("#%06X", brandKit.secondaryColor and 0xFFFFFF))
                put("accentColor", String.format("#%06X", brandKit.accentColor and 0xFFFFFF))
                if (brandKit.phoneNumber.isNotBlank()) put("phone", brandKit.phoneNumber)
                if (brandKit.instagramHandle.isNotBlank()) put("instagram", brandKit.instagramHandle)
            }.toString()
        } else "none"

        val sysPrompt = buildAgentSystemPrompt(
            installedMalayalam = shortlist.malayalamUnicode,
            installedEnglish = shortlist.english,
            installedArabic = shortlist.arabic,
            installedHindi = shortlist.hindi,
            photoCount = photoRefs.size,
            styleCount = styleRefs.size,
            brandJson = brandJson,
            existingWidth = initialProject.canvasWidth,
            existingHeight = initialProject.canvasHeight
        )

        onChecklistUpdate(steps.toList(), "Generating Background/Images & Layout Plan...")
        val isAutoMode = config.provider == AiProvider.AUTO
        val isLocalMode = config.provider == AiProvider.LOCAL

        if (isLocalMode) {
            val localFile = AiModelDownloader.downloadedFileFor(context, config.model)
            if (localFile == null) {
                return@withContext AiDesignAgentRunResult(
                    success = false,
                    projectState = initialProject,
                    replyText = "${config.model} (Local) is not downloaded yet.",
                    steps = steps.toList(),
                    previewBitmap = null,
                    telemetry = AiExecutionTelemetry("Local", config.model, config.billingMode),
                    errorMessage = "Offline model '${config.model}' is not downloaded. Open AI Settings → Local AI to download it, or select Auto Chain / a Cloud model."
                )
            }
        }

        val llmResp = if (!isLocalMode) {
            AiStudioEngine.executeStructuredPrompt(
                context = context,
                config = config,
                systemPrompt = sysPrompt,
                userPrompt = prompt,
                imageB64List = styleB64,
                requireVision = styleB64.isNotEmpty()
            )
        } else {
            AiStudioEngine.RawStructuredResponse(
                success = true,
                rawText = "",
                telemetry = AiExecutionTelemetry("Local", "${config.model} (Local)", config.billingMode)
            )
        }
        currentCoroutineContext().ensureActive()

        // ZERO SILENT FALLBACK when user explicitly selected a Cloud model OR when Auto Chain ran online and returned invalid output:
        val hasNetwork = GitHubAutoUpdater.isNetworkAvailable(context)
        if (!isLocalMode) {
            if (!llmResp.success && (hasNetwork || !isAutoMode)) {
                return@withContext AiDesignAgentRunResult(
                    success = false,
                    projectState = initialProject,
                    replyText = llmResp.errorMessage ?: "${config.provider.displayName} (${config.model}) failed.",
                    steps = steps.toList(),
                    previewBitmap = null,
                    telemetry = llmResp.telemetry,
                    errorMessage = "${config.model} failed: ${llmResp.errorMessage ?: "Request failed"}"
                )
            }
            if (llmResp.success && !hasValidToolCalls(llmResp.rawText)) {
                return@withContext AiDesignAgentRunResult(
                    success = false,
                    projectState = initialProject,
                    replyText = "${config.model} returned non-tool JSON.",
                    steps = steps.toList(),
                    previewBitmap = null,
                    telemetry = llmResp.telemetry,
                    errorMessage = "${config.model} returned invalid layout JSON (no toolCalls): ${llmResp.rawText.take(180)}"
                )
            }
        }

        val chosenPlanJson = if (!isLocalMode && llmResp.success && hasValidToolCalls(llmResp.rawText)) {
            llmResp.rawText
        } else {
            // Only used when explicitly in Offline/Local mode (verified downloaded) or offline Auto CREATE_POSTER
            synthesizeStructuredPosterJson(
                prompt = prompt,
                initialW = initialProject.canvasWidth,
                initialH = initialProject.canvasHeight,
                photoCount = photoRefs.size,
                brandKit = brandKit,
                variantIndex = 0
            )
        }

        // Execute strict validated JSON tool calls cleanly (including real zero-text image generation for addBackground/addImage)
        onChecklistUpdate(steps.toList(), "Placing Layers (Background, Images & Text)...")
        val exec1 = AiToolExecutor.executePlanJson(
            context = context,
            initialProject = initialProject,
            planJsonText = chosenPlanJson,
            installedFonts = installedFonts,
            photoRefs = photoRefs,
            billingConfig = config,
            allowImageGeneration = true,
            pinnedHeadingFontKey = config.pinnedHeadingFontKey,
            pinnedBodyFontKey = config.pinnedBodyFontKey
        )
        markStep(1, System.currentTimeMillis() - t0, "Background/Images ready")
        markStep(2, System.currentTimeMillis() - t0, "Layers placed (${exec1.createdLayerIds.size})")
        currentCoroutineContext().ensureActive()

        var finalState = exec1.state
        var totalInTok = llmResp.telemetry.inputTokens
        var totalOutTok = llmResp.telemetry.outputTokens
        var totalCost = llmResp.telemetry.estimatedCostUsd

        // Step 4: Render compact preview & run 1 Vision Correction Pass (only if active model supports Vision)
        val modelSupportsVision = isAutoMode || AiRouter.modelRegistry.any {
            it.provider == config.provider &&
                it.modelId == config.model &&
                AiCapability.VISION in it.capabilities
        }
        onChecklistUpdate(steps.toList(), "Checking Alignment & Contrast...")
        val previewBeforeVision = if (modelSupportsVision) renderCompactPreview(finalState, maxEdge = 512) else null
        if (previewBeforeVision != null && !isLocalMode && GitHubAutoUpdater.isNetworkAvailable(context)) {
            val previewB64 = AiStudioEngine.bitmapToJpegB64(previewBeforeVision, 512f, 80)
            val layerSummary = finalState.layers.joinToString("\n") { l ->
                val r = AiToolExecutor.worldRectOf(l)
                "- id=${l.id} name='${l.name}' type=${l.javaClass.simpleName} xPct=${((l.x / finalState.canvasWidth) * 100).roundToInt()} yPct=${((l.y / finalState.canvasHeight) * 100).roundToInt()} box=[${r.left.roundToInt()},${r.top.roundToInt()}..${r.right.roundToInt()},${r.bottom.roundToInt()}]"
            }
            val visionSys = """
                You are reviewing a rendered graphic design canvas (${finalState.canvasWidth}x${finalState.canvasHeight}).
                Check spacing, visual hierarchy, text contrast, and alignment.
                Output STRICT JSON ONLY with key "toolCalls" containing ONLY adjustment calls from:
                move, resize, align, setStyle. Never output addText, createCanvas, or addBackground here.
                If the layout already looks clean, return {"toolCalls": []}.
            """.trimIndent()
            val visionUser = "Original user request: $prompt\nCurrent layers:\n$layerSummary"
            val visionResp = AiStudioEngine.executeStructuredPrompt(
                context = context,
                config = config,
                systemPrompt = visionSys,
                userPrompt = visionUser,
                imageB64List = listOf(previewB64),
                requireVision = true
            )
            if (visionResp.success && hasValidToolCalls(visionResp.rawText)) {
                val filteredCorrection = filterCorrectionToolsOnly(visionResp.rawText)
                val execCorr = AiToolExecutor.executePlanJson(
                    context = context,
                    initialProject = finalState,
                    planJsonText = filteredCorrection,
                    installedFonts = installedFonts,
                    photoRefs = emptyList(),
                    billingConfig = config,
                    allowImageGeneration = false
                )
                if (execCorr.validToolCount > 0) {
                    finalState = execCorr.state
                }
                totalInTok += visionResp.telemetry.inputTokens
                totalOutTok += visionResp.telemetry.outputTokens
                totalCost += visionResp.telemetry.estimatedCostUsd
            }
            if (!previewBeforeVision.isRecycled) previewBeforeVision.recycle()
        }

        // Guarantee programmatic overlap & boundary safety after Vision pass
        finalState = AiToolExecutor.enforceLayoutGeometry(finalState)
        val finalThumb = renderCompactPreview(finalState, maxEdge = 360)
        markStep(3, System.currentTimeMillis() - t0, "Alignment & layout verified")

        val fulfilledProvider = when {
            isLocalMode -> "Local"
            llmResp.success -> llmResp.telemetry.fulfilledBy
            else -> "Local Blueprint (Auto Fallback)"
        }
        val fulfilledModel = when {
            isLocalMode -> config.model.ifBlank { "local" }
            llmResp.success -> llmResp.telemetry.modelUsed
            else -> "deterministic-json"
        }
        val finalTelemetry = AiExecutionTelemetry(
            fulfilledBy = fulfilledProvider,
            modelUsed = fulfilledModel,
            billingMode = config.billingMode,
            inputTokens = totalInTok,
            outputTokens = totalOutTok,
            estimatedCostUsd = totalCost
        )

        val threeLayouts = if (generateThreeLayouts) {
            listOf(
                AiLayoutBlueprintOption(
                    id = "classic_poster",
                    title = "1. Classic Poster",
                    subtitle = "Bold top heading, centered photo, clean footer",
                    planJson = if (llmResp.success && hasValidToolCalls(llmResp.rawText)) llmResp.rawText
                    else synthesizeStructuredPosterJson(prompt, finalState.canvasWidth, finalState.canvasHeight, photoRefs.size, brandKit, 0)
                ),
                AiLayoutBlueprintOption(
                    id = "bold_offer_card",
                    title = "2. Bold Offer Card",
                    subtitle = "High-contrast warm card accent & prominent price pill",
                    planJson = synthesizeStructuredPosterJson(prompt, finalState.canvasWidth, finalState.canvasHeight, photoRefs.size, brandKit, 1)
                ),
                AiLayoutBlueprintOption(
                    id = "minimal_editorial",
                    title = "3. Minimal Editorial",
                    subtitle = "Clean monochrome editorial typography & balanced margins",
                    planJson = synthesizeStructuredPosterJson(prompt, finalState.canvasWidth, finalState.canvasHeight, photoRefs.size, brandKit, 2)
                )
            )
        } else emptyList()

        val textCount = finalState.layers.count { it is org.lumalab.app.model.TextLayer }
        val imgCount = finalState.layers.count { it is org.lumalab.app.model.ImageLayer }
        val rateNote = if (!llmResp.success && llmResp.rateLimitedFree && !llmResp.errorMessage.isNullOrBlank()) {
            "\nNote: ${llmResp.errorMessage} Used offline editable poster layout instead."
        } else ""

        AiDesignAgentRunResult(
            success = true,
            projectState = finalState,
            replyText = "Created editable layout (${finalState.canvasWidth}×${finalState.canvasHeight}) with $textCount editable Text layer(s) and $imgCount Image layer(s). Tap Undo once to revert.$rateNote",
            steps = steps.toList(),
            previewBitmap = finalThumb,
            telemetry = finalTelemetry,
            layoutOptions = threeLayouts
        )
    }

    fun buildAgentSystemPrompt(
        installedMalayalam: List<String>,
        installedEnglish: List<String>,
        installedArabic: List<String> = emptyList(),
        installedHindi: List<String> = emptyList(),
        photoCount: Int,
        styleCount: Int,
        brandJson: String,
        existingWidth: Int,
        existingHeight: Int
    ): String = """
        You are LumaLab's Autonomous Layered Design Agent.
        NEVER paint text into an image! Every headline, offer, price, phone number, and Instagram handle MUST be an editable addText layer.
        Output STRICT JSON ONLY of shape: {"toolCalls": [ { "tool": "...", "args": { ... } } ]}.
        Allowed tools:
        - createCanvas(width, height, name, clearExisting)
        - addBackground(type="solid"|"gradient"|"image", color, startColor, endColor, angle, imagePrompt?)
        - addImage(refIndex?, imagePrompt?, name, xPercent, yPercent, widthPercent, heightPercent, removeBg, cornerRadius)
        - addText(text, name, xPercent, yPercent, widthPercent, fontSize, color, gradientEndColor?, fontHint?, bold, italic, underline, alignment, strokeColor?, strokeWidth?, shadowEnabled, textBgColor?, textBgRadius?)
        - addShape(shapeType="ROUNDED_RECT"|"CIRCLE"|"RECTANGLE", name, xPercent, yPercent, widthPercent, heightPercent, fillColor, cornerRadius, opacity)
        - setStyle, move, resize, align, group, renameLayer.
        Rules:
        - Current canvas: ${existingWidth}x${existingHeight}. Resize via createCanvas only if prompt specifies dimensions or format.
        - Attached Photo refs (0..${(photoCount - 1).coerceAtLeast(-1)}): place every attached Photo via addImage(refIndex=i, removeBg=true when subject/person/Santa). Style refs count: $styleCount.
        - For poster backgrounds, scenes, illustrations, or product art when helpful, emit addBackground(type="image", imagePrompt="...") or addImage(imagePrompt="..."). Every imagePrompt MUST describe clean artwork/background ONLY with ZERO text, ZERO letters, ZERO words, ZERO numbers, ZERO watermarks.
        - Keep generous padding so no layer overlaps or clips outside 4%..96% bounds.
        - Preserve exact spelling of Malayalam / Arabic / Hindi / English strings from the user's prompt.
        - Pick fontHint from the user's REAL installed fonts below matching script & style:
          • Installed Malayalam (Unicode): ${installedMalayalam.joinToString(", ").ifBlank { "NotoSansMalayalam" }}
          • Installed English: ${installedEnglish.joinToString(", ").ifBlank { "Poppins, Montserrat" }}
          • Installed Arabic: ${installedArabic.joinToString(", ").ifBlank { "Amiri, Cairo" }}
          • Installed Hindi: ${installedHindi.joinToString(", ").ifBlank { "NotoSansDevanagari" }}
        - Active Brand Kit: $brandJson
    """.trimIndent()

    /**
     * Synthesizes a clean, multi-layer structured JSON tool plan directly from natural-language prompts
     * (covering Malayalam headings, pricing like ₹500, canvas sizes like 2160x2700, contact footers & Photo refs).
     */
    fun synthesizeStructuredPosterJson(
        prompt: String,
        initialW: Int,
        initialH: Int,
        photoCount: Int,
        brandKit: BrandKitProfile?,
        variantIndex: Int
    ): String {
        val dimMatch = Regex("(\\d{3,4})\\s*[x×]\\s*(\\d{3,4})").find(prompt)
        val cw = dimMatch?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(320, 4096) ?: initialW.coerceIn(320, 4096)
        val ch = dimMatch?.groupValues?.get(2)?.toIntOrNull()?.coerceIn(320, 4096) ?: initialH.coerceIn(320, 4096)

        val low = prompt.lowercase(Locale.US)
        val isChristmas = low.contains("christmas") || prompt.contains("ക്രിസ്മസ്") || low.contains("santa")
        val isMalayalam = prompt.any { it in '\u0D00'..'\u0D7F' }

        // Extract heading cleanly (supports "heading <text>," / "heading: <text>" / quotes / Malayalam span)
        val headingExtract = Regex("heading\\s*:?\\s*([^,\\n.]+)", RegexOption.IGNORE_CASE).find(prompt)?.groupValues?.get(1)?.trim()
            ?: Regex("\"([^\"]{2,90})\"").find(prompt)?.groupValues?.get(1)?.trim()
            ?: Regex("([\\u0D00-\\u0D7F][\\u0D00-\\u0D7F\\s!?.,]{2,70})").find(prompt)?.groupValues?.get(1)?.trim()
            ?: if (isChristmas) "Season's Greetings" else prompt.take(44).trim()

        // Extract offer / price phrase (e.g. "Posters starting at ₹500")
        val offerExtract = Regex("([^,\\n]*starting at[^,\\n]+|[^,\\n]*₹\\s*\\d+[^,\\n]*)", RegexOption.IGNORE_CASE)
            .find(prompt)?.groupValues?.get(1)?.trim()
            ?: if (low.contains("offer") || isChristmas) "Special Festive Offer" else "Limited Time Offer"

        val wantsBottomContact = low.contains("instagram") || low.contains("phone") || low.contains("contact") || (brandKit?.injectIntoAi == true)
        val phoneText = brandKit?.phoneNumber?.takeIf { it.isNotBlank() } ?: "+91 62389 86403"
        val igText = brandKit?.instagramHandle?.takeIf { it.isNotBlank() } ?: "@lumalab.studio"

        val (bgStart, bgEnd, badgeColor, headingColor, accentColor) = when (variantIndex) {
            1 -> listOf("#7F1D1D", "#1C0A0A", "#FACC15", "#FFFFFF", "#121212") // Bold Offer Card
            2 -> listOf("#18181B", "#09090B", "#262626", "#FFFFFF", "#F4F4F5") // Minimal Editorial
            else -> if (isChristmas) {
                listOf("#0F3D2E", "#061A13", "#DC2626", "#FDE047", "#FFFFFF") // Classic Festive Christmas
            } else {
                listOf("#1E293B", "#090D16", "#262626", "#FFFFFF", "#FFFFFF")
            }
        }

        val calls = JSONArray()
        calls.put(
            JSONObject().put("tool", "createCanvas").put(
                "args",
                JSONObject().put("width", cw).put("height", ch).put("name", headingExtract.take(24)).put("clearExisting", true)
            )
        )
        calls.put(
            JSONObject().put("tool", "addBackground").put(
                "args",
                JSONObject().put("type", "gradient").put("startColor", bgStart).put("endColor", bgEnd).put("angle", 145.0)
            )
        )

        // Subtle decorative frame card
        calls.put(
            JSONObject().put("tool", "addShape").put(
                "args",
                JSONObject()
                    .put("name", "Card Frame")
                    .put("shapeType", "ROUNDED_RECT")
                    .put("xPercent", 50.0)
                    .put("yPercent", 50.0)
                    .put("widthPercent", 90.0)
                    .put("heightPercent", 90.0)
                    .put("fillColor", if (variantIndex == 2) "#1E1E22" else "#000000")
                    .put("opacity", if (variantIndex == 2) 0.55 else 0.18)
                    .put("cornerRadius", 44.0)
            )
        )

        // Place attached Photo references cleanly in the hero focal area
        val hasPhoto = photoCount > 0
        for (i in 0 until photoCount.coerceAtMost(3)) {
            val xp = when (photoCount) {
                1 -> 50.0
                2 -> if (i == 0) 34.0 else 66.0
                else -> 28.0 + i * 22.0
            }
            calls.put(
                JSONObject().put("tool", "addImage").put(
                    "args",
                    JSONObject()
                        .put("refIndex", i)
                        .put("name", if (isChristmas && i == 0) "Santa Photo" else "Subject Photo ${i + 1}")
                        .put("xPercent", xp)
                        .put("yPercent", if (variantIndex == 1) 46.0 else 47.0)
                        .put("widthPercent", if (photoCount == 1) 58.0 else 36.0)
                        .put("heightPercent", 38.0)
                        .put("removeBg", false)
                        .put("cornerRadius", 28.0)
                )
            )
        }

        // Editable Main Heading (with script-matched Malayalam / English font!)
        val baseFs = (minOf(cw, ch) * 0.056f).coerceIn(48f, 156f)
        calls.put(
            JSONObject().put("tool", "addText").put(
                "args",
                JSONObject()
                    .put("name", "Heading")
                    .put("text", headingExtract)
                    .put("xPercent", 50.0)
                    .put("yPercent", if (hasPhoto) 15.0 else 25.0)
                    .put("widthPercent", 84.0)
                    .put("fontSize", baseFs.toDouble())
                    .put("color", headingColor)
                    .put("bold", true)
                    .put("alignment", "CENTER")
                    .put("shadowEnabled", true)
                    .put("fontHint", if (isMalayalam) "Malayalam" else "Montserrat")
            )
        )

        // Editable Offer Pill Shape + Offer Text
        val offerY = if (hasPhoto) 73.0 else 58.0
        calls.put(
            JSONObject().put("tool", "addShape").put(
                "args",
                JSONObject()
                    .put("name", "Offer Badge")
                    .put("shapeType", "ROUNDED_RECT")
                    .put("xPercent", 50.0)
                    .put("yPercent", offerY)
                    .put("widthPercent", 74.0)
                    .put("heightPercent", 9.0)
                    .put("fillColor", badgeColor)
                    .put("cornerRadius", 40.0)
                    .put("opacity", 0.96)
            )
        )
        calls.put(
            JSONObject().put("tool", "addText").put(
                "args",
                JSONObject()
                    .put("name", "Offer Price Text")
                    .put("text", offerExtract)
                    .put("xPercent", 50.0)
                    .put("yPercent", offerY)
                    .put("widthPercent", 70.0)
                    .put("fontSize", (baseFs * 0.56f).coerceIn(32f, 92f).toDouble())
                    .put("color", if (variantIndex == 1) "#121212" else accentColor)
                    .put("bold", true)
                    .put("alignment", "CENTER")
                    .put("shadowEnabled", false)
            )
        )

        // Bottom Contact Footer (Instagram & Phone as crisp editable TextLayers)
        if (wantsBottomContact) {
            calls.put(
                JSONObject().put("tool", "addText").put(
                    "args",
                    JSONObject()
                        .put("name", "Instagram Handle")
                        .put("text", "IG: $igText")
                        .put("xPercent", 28.0)
                        .put("yPercent", 89.0)
                        .put("widthPercent", 40.0)
                        .put("fontSize", (baseFs * 0.36f).coerceIn(22f, 56f).toDouble())
                        .put("color", "#F1F5F9")
                        .put("bold", false)
                        .put("alignment", "LEFT")
                        .put("shadowEnabled", true)
                )
            )
            calls.put(
                JSONObject().put("tool", "addText").put(
                    "args",
                    JSONObject()
                        .put("name", "Phone Contact")
                        .put("text", "Tel: $phoneText")
                        .put("xPercent", 72.0)
                        .put("yPercent", 89.0)
                        .put("widthPercent", 40.0)
                        .put("fontSize", (baseFs * 0.36f).coerceIn(22f, 56f).toDouble())
                        .put("color", "#F1F5F9")
                        .put("bold", false)
                        .put("alignment", "RIGHT")
                        .put("shadowEnabled", true)
                )
            )
        }
        return JSONObject().put("toolCalls", calls).toString()
    }

    private fun hasValidToolCalls(raw: String): Boolean {
        val obj = AiToolExecutor.extractJsonObjectOrNull(raw) ?: return false
        val arr = obj.optJSONArray("toolCalls") ?: obj.optJSONArray("calls") ?: obj.optJSONArray("actions")
        return arr != null && arr.length() > 0
    }

    private fun filterCorrectionToolsOnly(raw: String): String {
        val allowed = setOf("move", "resize", "align", "setStyle", "renameLayer")
        val obj = AiToolExecutor.extractJsonObjectOrNull(raw) ?: return "{\"toolCalls\":[]}"
        val arr = obj.optJSONArray("toolCalls") ?: JSONArray()
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val tool = item.optString("tool", "").ifBlank { item.optString("name", "") }
            if (tool in allowed) out.put(item)
        }
        return JSONObject().put("toolCalls", out).toString()
    }

    private fun renderCompactPreview(state: ProjectState, maxEdge: Int): Bitmap? = runCatching {
        val maxS = maxOf(state.canvasWidth, state.canvasHeight).coerceAtLeast(1)
        val sc = minOf(1f, maxEdge.toFloat() / maxS.toFloat())
        val w = (state.canvasWidth * sc).roundToInt().coerceIn(64, maxEdge)
        val h = (state.canvasHeight * sc).roundToInt().coerceIn(64, maxEdge)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(w.toFloat() / state.canvasWidth.coerceAtLeast(1), h.toFloat() / state.canvasHeight.coerceAtLeast(1))
        CanvasRenderer.renderProject(c, state, maxEdge, synchronous = true)
        bmp
    }.getOrNull()
}
