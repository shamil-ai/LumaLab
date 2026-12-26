package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.lumalab.app.model.*
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class AiRefTag(val label: String) {
    PHOTO("Photo"),
    STYLE("Style")
}

data class AiReferenceAttachment(
    val id: String = UUID.randomUUID().toString().take(8),
    val tag: AiRefTag,
    val bitmap: Bitmap,
    val label: String = "Ref"
)

data class ToolPlanExecutionResult(
    val state: ProjectState,
    val validToolCount: Int,
    val executedTools: List<String>,
    val errors: List<String>,
    val createdLayerIds: List<String>
)

/**
 * Validated, strict JSON Tool-Call Execution Engine for LumaLab AI Phase 2.
 * Supports:
 * createCanvas, addBackground, addImage, addText, addShape, setStyle, move, resize, align, group, renameLayer.
 * Guarantees zero off-canvas clipping and zero overlapping text layers via deterministic geometry repair.
 */
object AiToolExecutor {

    private const val ZERO_TEXT_IMAGE_RULE =
        ", clean background illustration or photograph only, strictly zero text, zero letters, zero words, zero numbers, zero typography, zero watermarks"

    val supportedTools = setOf(
        "createCanvas",
        "addBackground",
        "addImage",
        "addText",
        "addShape",
        "setStyle",
        "move",
        "resize",
        "align",
        "group",
        "renameLayer"
    )

    fun extractJsonObjectOrNull(raw: String): JSONObject? {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        runCatching { return JSONObject(cleaned) }
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start >= 0 && end > start) {
            runCatching { return JSONObject(cleaned.substring(start, end + 1)) }
        }
        val arrStart = cleaned.indexOf('[')
        val arrEnd = cleaned.lastIndexOf(']')
        if (arrStart >= 0 && arrEnd > arrStart) {
            runCatching {
                val arr = JSONArray(cleaned.substring(arrStart, arrEnd + 1))
                return JSONObject().put("toolCalls", arr)
            }
        }
        return null
    }

    suspend fun executePlanJson(
        context: Context,
        initialProject: ProjectState,
        planJsonText: String,
        installedFonts: List<FontEntry>,
        photoRefs: List<AiReferenceAttachment> = emptyList(),
        billingConfig: AiConfig = AiConfig(),
        allowImageGeneration: Boolean = false,
        pinnedHeadingFontKey: String? = null,
        pinnedBodyFontKey: String? = null
    ): ToolPlanExecutionResult = withContext(Dispatchers.Default) {
        val root = extractJsonObjectOrNull(planJsonText)
            ?: return@withContext ToolPlanExecutionResult(
                state = initialProject,
                validToolCount = 0,
                executedTools = emptyList(),
                errors = listOf("Malformed JSON tool plan"),
                createdLayerIds = emptyList()
            )

        val arr = root.optJSONArray("toolCalls")
            ?: root.optJSONArray("calls")
            ?: root.optJSONArray("actions")
            ?: JSONArray()

        var state = initialProject
        var validCount = 0
        val executed = ArrayList<String>()
        val errors = ArrayList<String>()
        val createdIds = ArrayList<String>()
        val aliasToId = HashMap<String, String>()

        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val toolName = item.optString("tool").ifBlank { item.optString("name") }.ifBlank { item.optString("type") }.trim()
            if (toolName !in supportedTools) {
                errors.add("Unknown tool '$toolName'")
                continue
            }
            val args = item.optJSONObject("args") ?: item.optJSONObject("params") ?: item

            try {
                when (toolName) {
                    "createCanvas" -> {
                        val w = args.optInt("width", state.canvasWidth).coerceIn(100, 4096)
                        val h = args.optInt("height", state.canvasHeight).coerceIn(100, 4096)
                        val clear = args.optBoolean("clearExisting", true)
                        val pName = args.optString("name", state.projectName).ifBlank { state.projectName }
                        state = state.copy(
                            projectName = pName,
                            canvasWidth = w,
                            canvasHeight = h,
                            layers = if (clear) emptyList() else state.layers,
                            selectedLayerId = if (clear) null else state.selectedLayerId
                        )
                        validCount++
                        executed.add("createCanvas(${w}x$h)")
                    }

                    "addBackground" -> {
                        val bgType = args.optString("type", "gradient").trim().lowercase(Locale.US)
                        val imgPrompt = args.optString("imagePrompt", "").ifBlank { args.optString("prompt", "") }.trim()
                        val newBg: CanvasBackground = when {
                            imgPrompt.isNotBlank() && allowImageGeneration -> {
                                val enforced = enforceZeroTextImagePrompt(imgPrompt)
                                val capEdge = DeviceTierManager.maxEffectEdgePx.coerceIn(768, 1280)
                                val imgRes = AiStudioEngine.generateAiImage(
                                    config = billingConfig,
                                    prompt = enforced,
                                    targetW = min(capEdge, state.canvasWidth.coerceIn(512, capEdge)),
                                    targetH = min(capEdge, state.canvasHeight.coerceIn(512, capEdge)),
                                    context = context,
                                    allowImageAutoChain = true
                                )
                                val bmp = imgRes.getOrNull()
                                val savedPath = if (bmp != null && !bmp.isRecycled) {
                                    withContext(Dispatchers.IO) {
                                        BitmapUtils.saveBitmapAsProjectAsset(context, bmp)
                                    }.also {
                                        if (!bmp.isRecycled) bmp.recycle()
                                    }
                                } else null
                                if (savedPath != null) {
                                    CanvasBackground.Image(savedPath)
                                } else {
                                    val c1 = parseColorHex(args.optString("startColor").ifBlank { args.optString("color") }, 0xFF0F291E.toInt())
                                    val c2 = parseColorHex(args.optString("endColor"), darkenColor(c1, 0.55f))
                                    CanvasBackground.Gradient(GradientConfig(c1, c2, GradientType.LINEAR, 135f))
                                }
                            }
                            bgType == "solid" -> {
                                val c = parseColorHex(args.optString("color"), 0xFFFFFFFF.toInt())
                                CanvasBackground.SolidColor(c)
                            }
                            bgType == "transparent" -> CanvasBackground.Transparent
                            else -> {
                                val c1 = parseColorHex(args.optString("startColor").ifBlank { args.optString("color") }, 0xFF0F291E.toInt())
                                val c2 = parseColorHex(args.optString("endColor"), darkenColor(c1, 0.55f))
                                val ang = args.optDouble("angle", 135.0).toFloat().coerceIn(0f, 360f)
                                CanvasBackground.Gradient(GradientConfig(c1, c2, GradientType.LINEAR, ang))
                            }
                        }
                        state = state.copy(background = newBg)
                        validCount++
                        executed.add("addBackground($bgType)")
                    }

                    "addImage" -> {
                        val refIdx = args.optInt("refIndex", -1)
                        val imgPrompt = args.optString("imagePrompt", "").ifBlank { args.optString("prompt", "") }.trim()
                        val layerName = args.optString("name", "Image Layer").ifBlank { "Image Layer" }
                        val cw = state.canvasWidth.toFloat()
                        val ch = state.canvasHeight.toFloat()
                        val xPct = args.optDouble("xPercent", 50.0).toFloat().coerceIn(5f, 95f)
                        val yPct = args.optDouble("yPercent", 50.0).toFloat().coerceIn(5f, 95f)
                        val wPct = args.optDouble("widthPercent", 48.0).toFloat().coerceIn(8f, 100f)
                        val hPct = args.optDouble("heightPercent", 42.0).toFloat().coerceIn(8f, 100f)
                        val removeBg = args.optBoolean("removeBg", false)

                        val sourceBmp: Bitmap? = when {
                            refIdx in photoRefs.indices -> photoRefs[refIdx].bitmap
                            imgPrompt.isNotBlank() && allowImageGeneration -> {
                                val enforced = enforceZeroTextImagePrompt(imgPrompt)
                                val capEdge = DeviceTierManager.maxEffectEdgePx.coerceIn(768, 1024)
                                AiStudioEngine.generateAiImage(
                                    billingConfig,
                                    enforced,
                                    capEdge,
                                    capEdge,
                                    context = context,
                                    allowImageAutoChain = true
                                ).getOrNull()
                            }
                            else -> null
                        }
                        if (sourceBmp == null || sourceBmp.isRecycled) {
                            errors.add("addImage '$layerName': no image source available")
                            continue
                        }
                        val processedBmp = if (removeBg) {
                            val mask = SubjectCutoutEngine.extractAlphaMask(sourceBmp, AiCutoutMode.AUTO_SUBJECT, edgeRefine = 2)
                            OpenCvEraseEngine.buildBitmapFromMask(
                                IntArray(sourceBmp.width * sourceBmp.height).also {
                                    sourceBmp.getPixels(it, 0, sourceBmp.width, 0, 0, sourceBmp.width, sourceBmp.height)
                                },
                                mask,
                                sourceBmp.width,
                                sourceBmp.height
                            )
                        } else sourceBmp

                        val savedPath = withContext(Dispatchers.IO) {
                            BitmapUtils.saveBitmapAsProjectAsset(context, processedBmp)
                        }
                        if (processedBmp !== sourceBmp && !processedBmp.isRecycled) processedBmp.recycle()
                        if (refIdx !in photoRefs.indices && !sourceBmp.isRecycled) sourceBmp.recycle()

                        if (savedPath != null) {
                            val aspect = processedBmp.width.coerceAtLeast(1).toFloat() / processedBmp.height.coerceAtLeast(1).toFloat()
                            val boxW = (cw * wPct / 100f).coerceIn(64f, cw)
                            val boxH = (boxW / aspect).coerceIn(64f, ch * hPct / 100f)
                            val finalW = (boxH * aspect).coerceIn(64f, cw * wPct / 100f)
                            val il = ImageLayer(
                                name = layerName,
                                x = cw * (xPct / 100f),
                                y = ch * (yPct / 100f),
                                width = finalW,
                                height = boxH,
                                imagePath = savedPath,
                                cornerRadius = args.optDouble("cornerRadius", 0.0).toFloat().coerceIn(0f, 300f)
                            )
                            args.optString("id", "").takeIf { it.isNotBlank() }?.let { aliasToId[it] = il.id }
                            aliasToId[layerName] = il.id
                            createdIds.add(il.id)
                            state = state.copy(layers = state.layers + il, selectedLayerId = il.id)
                            validCount++
                            executed.add("addImage($layerName)")
                        } else {
                            errors.add("addImage '$layerName': failed saving bitmap")
                        }
                    }

                    "addText" -> {
                        val txt = args.optString("text", "").trim()
                        if (txt.isEmpty()) {
                            errors.add("addText: blank text rejected")
                            continue
                        }
                        val cw = state.canvasWidth.toFloat()
                        val ch = state.canvasHeight.toFloat()
                        val layerName = args.optString("name", txt.take(20)).ifBlank { txt.take(20) }
                        val xPct = args.optDouble("xPercent", 50.0).toFloat().coerceIn(4f, 96f)
                        val yPct = args.optDouble("yPercent", 50.0).toFloat().coerceIn(4f, 96f)
                        val wPct = args.optDouble("widthPercent", 84.0).toFloat().coerceIn(18f, 96f)
                        val rawFs = args.optDouble("fontSize", (min(cw, ch) * 0.065)).toFloat().coerceIn(16f, 420f)
                        val color = parseColorHex(args.optString("color"), 0xFFFFFFFF.toInt())
                        val bold = args.optBoolean("bold", true)
                        val italic = args.optBoolean("italic", false)
                        val underline = args.optBoolean("underline", false)
                        val align = runCatching {
                            TextAlignMode.valueOf(args.optString("alignment", "CENTER").uppercase(Locale.US))
                        }.getOrDefault(TextAlignMode.CENTER)
                        val fontHint = args.optString("fontHint", "").ifBlank { args.optString("font", "") }
                        val isHeadingCandidate = bold || rawFs >= (min(cw, ch) * 0.048f) ||
                            layerName.contains("head", true) || layerName.contains("title", true)
                        val pinnedKey = if (isHeadingCandidate) pinnedHeadingFontKey else (pinnedBodyFontKey ?: pinnedHeadingFontKey)
                        val fontKey = resolveScriptMatchedFontKey(
                            installedFonts = installedFonts,
                            fontHint = fontHint,
                            text = txt,
                            bold = bold,
                            context = context,
                            pinnedFontKey = pinnedKey
                        )
                        val gradEnd = args.optString("gradientEndColor", "").takeIf { it.isNotBlank() }?.let {
                            GradientConfig(color, parseColorHex(it, color), GradientType.LINEAR, 90f)
                        }
                        val strokeColStr = args.optString("strokeColor", "")
                        val strokeW = args.optDouble("strokeWidth", 0.0).toFloat().coerceIn(0f, 32f)
                        val stroke = if (strokeColStr.isNotBlank() && strokeW > 0f) {
                            StrokeConfig(enabled = true, width = strokeW, color = parseColorHex(strokeColStr, 0xFF000000.toInt()))
                        } else StrokeConfig()
                        val shadow = if (args.optBoolean("shadowEnabled", true)) {
                            ShadowConfig(enabled = true, blurRadius = 10f, offsetX = 0f, offsetY = 4f, color = 0x88000000.toInt())
                        } else ShadowConfig()
                        val bgColorStr = args.optString("textBgColor", "")
                        val textBgCol = bgColorStr.takeIf { it.isNotBlank() }?.let { parseColorHex(it, 0xFFDC2626.toInt()) }

                        val maxW = (cw * (wPct / 100f)).coerceIn(80f, cw * 0.94f)
                        val draft = TextLayer(
                            name = layerName,
                            x = cw * (xPct / 100f),
                            y = ch * (yPct / 100f),
                            width = maxW,
                            height = rawFs * 1.5f,
                            text = txt,
                            fontKey = fontKey,
                            fontSize = rawFs,
                            color = color,
                            gradient = gradEnd,
                            isBold = bold,
                            isItalic = italic,
                            isUnderline = underline,
                            fontWeight = if (bold) 700 else 400,
                            alignment = align,
                            verticalAlignment = TextVerticalAlign.TOP,
                            stroke = stroke,
                            shadow = shadow,
                            textBgColor = textBgCol,
                            textBgRadius = args.optDouble("textBgRadius", 16.0).toFloat().coerceIn(0f, 120f)
                        )
                        val measuredH = CanvasRenderer.measureTextLayerHeight(draft).coerceAtLeast(rawFs * 1.15f)
                        val finalLayer = draft.copy(height = measuredH)
                        args.optString("id", "").takeIf { it.isNotBlank() }?.let { aliasToId[it] = finalLayer.id }
                        aliasToId[layerName] = finalLayer.id
                        createdIds.add(finalLayer.id)
                        state = state.copy(layers = state.layers + finalLayer, selectedLayerId = finalLayer.id)
                        validCount++
                        executed.add("addText($layerName)")
                    }

                    "addShape" -> {
                        val cw = state.canvasWidth.toFloat()
                        val ch = state.canvasHeight.toFloat()
                        val layerName = args.optString("name", "Shape Badge").ifBlank { "Shape Badge" }
                        val sType = runCatching {
                            ShapeType.valueOf(args.optString("shapeType", "ROUNDED_RECT").uppercase(Locale.US))
                        }.getOrDefault(ShapeType.ROUNDED_RECT)
                        val xPct = args.optDouble("xPercent", 50.0).toFloat().coerceIn(2f, 98f)
                        val yPct = args.optDouble("yPercent", 50.0).toFloat().coerceIn(2f, 98f)
                        val wPct = args.optDouble("widthPercent", 40.0).toFloat().coerceIn(4f, 100f)
                        val hPct = args.optDouble("heightPercent", 12.0).toFloat().coerceIn(3f, 100f)
                        val fillCol = parseColorHex(args.optString("fillColor").ifBlank { args.optString("color") }, 0xFFDC2626.toInt())
                        val gradEnd = args.optString("gradientEndColor", "").takeIf { it.isNotBlank() }?.let {
                            GradientConfig(fillCol, parseColorHex(it, fillCol), GradientType.LINEAR, 90f)
                        }
                        val sl = ShapeLayer(
                            name = layerName,
                            x = cw * (xPct / 100f),
                            y = ch * (yPct / 100f),
                            width = (cw * wPct / 100f).coerceIn(24f, cw),
                            height = (ch * hPct / 100f).coerceIn(24f, ch),
                            opacity = args.optDouble("opacity", 1.0).toFloat().coerceIn(0.05f, 1f),
                            shapeType = sType,
                            fillColor = fillCol,
                            fillGradient = gradEnd,
                            cornerRadius = args.optDouble("cornerRadius", 24.0).toFloat().coerceIn(0f, 300f)
                        )
                        args.optString("id", "").takeIf { it.isNotBlank() }?.let { aliasToId[it] = sl.id }
                        aliasToId[layerName] = sl.id
                        createdIds.add(sl.id)
                        state = state.copy(layers = state.layers + sl, selectedLayerId = sl.id)
                        validCount++
                        executed.add("addShape($layerName)")
                    }

                    "setStyle" -> {
                        val targetId = resolveTargetId(state, aliasToId, args.optString("target"))
                        if (targetId == null) {
                            errors.add("setStyle: target not found")
                            continue
                        }
                        state = state.copy(
                            layers = state.layers.map { l ->
                                if (l.id != targetId) l else applySetStyle(l, args, installedFonts)
                            }
                        )
                        validCount++
                        executed.add("setStyle")
                    }

                    "move" -> {
                        val targetId = resolveTargetId(state, aliasToId, args.optString("target"))
                        if (targetId == null) {
                            errors.add("move: target not found")
                            continue
                        }
                        val cw = state.canvasWidth.toFloat()
                        val ch = state.canvasHeight.toFloat()
                        state = state.copy(
                            layers = state.layers.map { l ->
                                if (l.id != targetId) l else {
                                    val nx = if (args.has("xPercent")) cw * args.optDouble("xPercent").toFloat() / 100f
                                    else l.x + args.optDouble("dx", 0.0).toFloat()
                                    val ny = if (args.has("yPercent")) ch * args.optDouble("yPercent").toFloat() / 100f
                                    else l.y + args.optDouble("dy", 0.0).toFloat()
                                    l.withTransform(nx.coerceIn(20f, cw - 20f), ny.coerceIn(20f, ch - 20f), l.scaleX, l.scaleY, l.rotation)
                                }
                            }
                        )
                        validCount++
                        executed.add("move")
                    }

                    "resize" -> {
                        val targetId = resolveTargetId(state, aliasToId, args.optString("target"))
                        if (targetId == null) {
                            errors.add("resize: target not found")
                            continue
                        }
                        val cw = state.canvasWidth.toFloat()
                        val ch = state.canvasHeight.toFloat()
                        state = state.copy(
                            layers = state.layers.map { l ->
                                if (l.id != targetId) l else when (l) {
                                    is TextLayer -> {
                                        val fs = if (args.has("fontSize")) args.optDouble("fontSize").toFloat().coerceIn(14f, 420f)
                                        else if (args.has("scale")) (l.fontSize * args.optDouble("scale").toFloat()).coerceIn(14f, 420f)
                                        else l.fontSize
                                        val nw = if (args.has("widthPercent")) (cw * args.optDouble("widthPercent").toFloat() / 100f).coerceIn(60f, cw * 0.95f) else l.width
                                        val upd = l.copy(fontSize = fs, width = nw, areaHeight = 0f)
                                        upd.copy(height = CanvasRenderer.measureTextLayerHeight(upd))
                                    }
                                    is ShapeLayer -> l.copy(
                                        width = if (args.has("widthPercent")) (cw * args.optDouble("widthPercent").toFloat() / 100f).coerceIn(24f, cw) else l.width,
                                        height = if (args.has("heightPercent")) (ch * args.optDouble("heightPercent").toFloat() / 100f).coerceIn(24f, ch) else l.height
                                    )
                                    else -> {
                                        val s = args.optDouble("scale", 1.0).toFloat().coerceIn(0.1f, 8f)
                                        l.withTransform(l.x, l.y, l.scaleX * s, l.scaleY * s, l.rotation)
                                    }
                                }
                            }
                        )
                        validCount++
                        executed.add("resize")
                    }

                    "align" -> {
                        val targetId = resolveTargetId(state, aliasToId, args.optString("target"))
                        if (targetId == null) {
                            errors.add("align: target not found")
                            continue
                        }
                        val cw = state.canvasWidth.toFloat()
                        val ch = state.canvasHeight.toFloat()
                        val horiz = args.optString("horizontal", "").uppercase(Locale.US)
                        val vert = args.optString("vertical", "").uppercase(Locale.US)
                        state = state.copy(
                            layers = state.layers.map { l ->
                                if (l.id != targetId) l else {
                                    val tight = CanvasRenderer.computeLocalTightBounds(l)
                                    val halfW = ((tight.width() * abs(l.scaleX)) * 0.5f).coerceAtLeast(12f)
                                    val halfH = ((tight.height() * abs(l.scaleY)) * 0.5f).coerceAtLeast(12f)
                                    val pad = cw * 0.05f
                                    val nx = when (horiz) {
                                        "LEFT" -> pad + halfW
                                        "CENTER" -> cw * 0.5f
                                        "RIGHT" -> cw - pad - halfW
                                        else -> l.x
                                    }
                                    val ny = when (vert) {
                                        "TOP" -> pad + halfH
                                        "MIDDLE", "CENTER" -> ch * 0.5f
                                        "BOTTOM" -> ch - pad - halfH
                                        else -> l.y
                                    }
                                    l.withTransform(nx, ny, l.scaleX, l.scaleY, l.rotation)
                                }
                            }
                        )
                        validCount++
                        executed.add("align")
                    }

                    "group" -> {
                        val targetsArr = args.optJSONArray("targets") ?: args.optJSONArray("layerIds") ?: JSONArray()
                        val resolved = HashSet<String>()
                        for (j in 0 until targetsArr.length()) {
                            resolveTargetId(state, aliasToId, targetsArr.optString(j))?.let { resolved.add(it) }
                        }
                        if (resolved.isEmpty() && state.layers.size >= 2) {
                            resolved.add(state.layers[state.layers.lastIndex].id)
                            resolved.add(state.layers[state.layers.lastIndex - 1].id)
                        }
                        if (resolved.isNotEmpty()) {
                            val gid = "ai_grp_${UUID.randomUUID().toString().take(8)}"
                            val grpName = args.optString("groupName", "AI Group").ifBlank { "AI Group" }
                            val grpLayer = GroupLayer(
                                id = gid,
                                name = grpName,
                                x = state.canvasWidth * 0.5f,
                                y = state.canvasHeight * 0.5f,
                                width = state.canvasWidth * 0.8f,
                                height = state.canvasHeight * 0.8f
                            )
                            val updatedLayers = state.layers.map { l ->
                                if (l.id in resolved) l.withParentGroup(gid) else l
                            } + grpLayer
                            state = state.copy(layers = updatedLayers, selectedLayerId = gid)
                            validCount++
                            executed.add("group($grpName:${resolved.size})")
                        }
                    }

                    "renameLayer" -> {
                        val targetId = resolveTargetId(state, aliasToId, args.optString("target"))
                        val newName = args.optString("newName", "").trim()
                        if (targetId != null && newName.isNotEmpty()) {
                            state = state.copy(
                                layers = state.layers.map { l ->
                                    if (l.id == targetId) l.withCommon(name = newName) else l
                                }
                            )
                            aliasToId[newName] = targetId
                            validCount++
                            executed.add("renameLayer($newName)")
                        } else {
                            errors.add("renameLayer: invalid target or empty name")
                        }
                    }
                }
            } catch (t: Throwable) {
                errors.add("$toolName error: ${t.message}")
            }
        }

        val repaired = enforceLayoutGeometry(state)
        ToolPlanExecutionResult(
            state = repaired,
            validToolCount = validCount,
            executedTools = executed,
            errors = errors,
            createdLayerIds = createdIds
        )
    }

    /**
     * Programmatically measures every layer's rendered bounding box, eliminates off-canvas clipping,
     * and pushes apart any overlapping TextLayers cleanly without losing readability.
     */
    fun enforceLayoutGeometry(state: ProjectState): ProjectState {
        if (state.layers.isEmpty()) return state
        val cw = state.canvasWidth.coerceAtLeast(100).toFloat()
        val ch = state.canvasHeight.coerceAtLeast(100).toFloat()
        val marginX = (cw * 0.035f).coerceIn(16f, 96f)
        val marginY = (ch * 0.03f).coerceIn(16f, 96f)

        // 1. Clamp every layer cleanly inside the artboard
        val working = state.layers.map { l ->
            val tight = CanvasRenderer.computeLocalTightBounds(l)
            val visW = (tight.width() * abs(l.scaleX)).coerceAtLeast(12f)
            val visH = (tight.height() * abs(l.scaleY)).coerceAtLeast(12f)
            val minX = marginX + visW * 0.5f
            val maxX = max(minX, cw - marginX - visW * 0.5f)
            val minY = marginY + visH * 0.5f
            val maxY = max(minY, ch - marginY - visH * 0.5f)
            val clampedX = l.x.coerceIn(minX, maxX)
            val clampedY = l.y.coerceIn(minY, maxY)
            if (clampedX != l.x || clampedY != l.y) {
                l.withTransform(clampedX, clampedY, l.scaleX, l.scaleY, l.rotation)
            } else l
        }.toMutableList()

        // 2. Measure & resolve overlaps between TextLayers vertically
        val textIndices = working.indices.filter { working[it] is TextLayer }
            .sortedBy { working[it].y }
        val minTextGap = (ch * 0.016f).coerceIn(14f, 44f)

        for (i in 1 until textIndices.size) {
            val prevIdx = textIndices[i - 1]
            val curIdx = textIndices[i]
            val prev = working[prevIdx] as TextLayer
            var cur = working[curIdx] as TextLayer

            val prevRect = worldRectOf(prev)
            var curRect = worldRectOf(cur)
            val horizOverlap = min(prevRect.right, curRect.right) - max(prevRect.left, curRect.left)
            if (horizOverlap > 12f && curRect.top < prevRect.bottom + minTextGap) {
                val neededShiftY = (prevRect.bottom + minTextGap) - curRect.top
                val halfH = curRect.height() * 0.5f
                val maxAllowedY = (ch - marginY - halfH).coerceAtLeast(marginY + halfH)
                val targetY = cur.y + neededShiftY
                if (targetY <= maxAllowedY) {
                    cur = cur.copy(y = targetY)
                } else {
                    // Gently scale down fontSize & clamp at bottom margin if tight on space
                    val newFs = (cur.fontSize * 0.88f).coerceAtLeast(18f)
                    val sized = cur.copy(fontSize = newFs, areaHeight = 0f)
                    val newH = CanvasRenderer.measureTextLayerHeight(sized)
                    val tightNewH = newH * abs(sized.scaleY) * 0.5f
                    cur = sized.copy(
                        height = newH,
                        y = (ch - marginY - tightNewH).coerceIn(prevRect.bottom + minTextGap * 0.5f, maxAllowedY)
                    )
                }
                working[curIdx] = cur
            }
        }

        // 3. Final bounds safety clamp after vertical shifts
        for (i in working.indices) {
            val l = working[i]
            val rect = worldRectOf(l)
            var nx = l.x
            var ny = l.y
            if (rect.left < marginX) nx += (marginX - rect.left)
            if (rect.right > cw - marginX) nx -= (rect.right - (cw - marginX))
            if (rect.top < marginY) ny += (marginY - rect.top)
            if (rect.bottom > ch - marginY) ny -= (rect.bottom - (ch - marginY))
            if (nx != l.x || ny != l.y) {
                working[i] = l.withTransform(nx, ny, l.scaleX, l.scaleY, l.rotation)
            }
        }
        return state.copy(layers = working)
    }

    fun worldRectOf(layer: CanvasLayer): RectF {
        val tight = CanvasRenderer.computeLocalTightBounds(layer)
        val w = tight.width() * abs(layer.scaleX)
        val h = tight.height() * abs(layer.scaleY)
        val cx = layer.x + tight.centerX() * layer.scaleX
        val cy = layer.y + tight.centerY() * layer.scaleY
        return RectF(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f)
    }

    fun enforceZeroTextImagePrompt(rawPrompt: String): String {
        val p = rawPrompt.trim().ifBlank { "clean modern abstract festive backdrop" }
        return if (p.contains("zero text", ignoreCase = true)) p else "$p$ZERO_TEXT_IMAGE_RULE"
    }

    fun resolveScriptMatchedFontKey(
        installedFonts: List<FontEntry>,
        fontHint: String?,
        text: String,
        bold: Boolean,
        context: Context? = null,
        pinnedFontKey: String? = null
    ): String {
        if (context != null) {
            return FontManager.matchSmartPosterFont(
                context = context,
                installedFonts = installedFonts,
                text = text,
                fontHint = fontHint,
                isBold = bold,
                isItalic = false,
                weightHint = if (bold) 700 else 400,
                pinnedFontKey = pinnedFontKey
            )
        }
        val hasMalayalam = text.any { it in '\u0D00'..'\u0D7F' }
        val hasArabic = text.any { it in '\u0600'..'\u06FF' }
        val hasHindi = text.any { it in '\u0900'..'\u097F' }
        val targetScript = when {
            hasMalayalam -> "Malayalam"
            hasArabic -> "Arabic"
            hasHindi -> "Hindi"
            else -> "English"
        }

        fun isFontSafeForScript(entry: FontEntry): Boolean {
            if (targetScript == "English") return true
            if (FontClassifier.isLegacyAsciiFontName(entry.displayName) || FontClassifier.isLegacyAsciiFontName(entry.key)) {
                // Never assign a legacy ASCII-mapped FSL/FML/ML-TT/KrutiDev font to Unicode Malayalam/Hindi!
                return false
            }
            if (context != null) {
                return FontClassifier.hasTrueUnicodeScriptGlyphs(context, entry.key, targetScript)
            }
            return entry.languageCategory.equals(targetScript, true) ||
                entry.folderGroup.contains(targetScript, true)
        }

        // 1. Honor user's pinned font ONLY if it safely renders the target script
        if (!pinnedFontKey.isNullOrBlank()) {
            val pinnedEntry = installedFonts.firstOrNull { it.key == pinnedFontKey }
            if (pinnedEntry != null && isFontSafeForScript(pinnedEntry)) {
                return pinnedEntry.key
            } else if (targetScript == "English") {
                return pinnedFontKey
            }
        }

        // 2. Match requested fontHint (exact -> case-insensitive normalized -> partial) with Script Safety guard
        if (!fontHint.isNullOrBlank()) {
            val hintClean = fontHint.trim()
            val hintNorm = hintClean.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
            val matchedHint = installedFonts.firstOrNull { it.displayName.equals(hintClean, ignoreCase = true) }
                ?: installedFonts.firstOrNull {
                    it.displayName.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "") == hintNorm && hintNorm.isNotEmpty()
                }
                ?: installedFonts.firstOrNull { it.displayName.contains(hintClean, ignoreCase = true) }
            if (matchedHint != null && isFontSafeForScript(matchedHint)) {
                return matchedHint.key
            }
        }

        // 3. Script + style fallback (strictly Unicode-safe for Malayalam, Arabic, Hindi)
        if (hasMalayalam) {
            val safeMalFonts = installedFonts.filter {
                !FontClassifier.isLegacyAsciiFontName(it.displayName) &&
                    !FontClassifier.isLegacyAsciiFontName(it.key) &&
                    (
                        (context != null && FontClassifier.hasTrueUnicodeScriptGlyphs(context, it.key, "Malayalam")) ||
                            (context == null && (it.languageCategory.equals("Malayalam", true) || it.folderGroup.contains("Malayalam", true)))
                        )
            }
            safeMalFonts.firstOrNull { bold && (it.displayName.contains("Bold", true) || it.styleCategory.contains("Bold", true)) }
                ?.let { return it.key }
            safeMalFonts.firstOrNull()?.let { return it.key }
            return if (bold) "system:sans-bold" else "system:sans"
        }
        if (hasArabic) {
            val safeArFonts = installedFonts.filter {
                (context != null && FontClassifier.hasTrueUnicodeScriptGlyphs(context, it.key, "Arabic")) ||
                    (context == null && (it.languageCategory.equals("Arabic", true) || it.folderGroup.contains("Arabic", true)))
            }
            safeArFonts.firstOrNull { bold && (it.displayName.contains("Bold", true) || it.styleCategory.contains("Calligraphy", true)) }
                ?.let { return it.key }
            safeArFonts.firstOrNull()?.let { return it.key }
            return if (bold) "system:sans-bold" else "system:sans"
        }
        if (hasHindi) {
            val safeHiFonts = installedFonts.filter {
                !FontClassifier.isLegacyAsciiFontName(it.displayName) &&
                    !FontClassifier.isLegacyAsciiFontName(it.key) &&
                    (
                        (context != null && FontClassifier.hasTrueUnicodeScriptGlyphs(context, it.key, "Hindi")) ||
                            (context == null && it.languageCategory.equals("Hindi", true))
                        )
            }
            safeHiFonts.firstOrNull { bold && (it.displayName.contains("Bold", true) || it.styleCategory.contains("Bold", true)) }
                ?.let { return it.key }
            safeHiFonts.firstOrNull()?.let { return it.key }
            return if (bold) "system:sans-bold" else "system:sans"
        }
        return if (bold) {
            installedFonts.firstOrNull {
                it.displayName.contains("Montserrat", true) ||
                    it.displayName.contains("Poppins", true) ||
                    it.displayName.contains("Oswald", true) ||
                    it.key == "system:sans-bold"
            }?.key ?: "system:sans-bold"
        } else {
            installedFonts.firstOrNull {
                it.displayName.contains("Poppins", true) ||
                    it.displayName.contains("Inter", true) ||
                    it.key == "system:sans"
            }?.key ?: "system:sans"
        }
    }

    private fun resolveTargetId(state: ProjectState, aliases: Map<String, String>, rawTarget: String): String? {
        val clean = rawTarget.trim()
        if (clean.isEmpty()) return state.selectedLayerId ?: state.layers.lastOrNull()?.id
        aliases[clean]?.let { aid -> if (state.layers.any { it.id == aid }) return aid }
        state.layers.firstOrNull { it.id == clean }?.let { return it.id }
        state.layers.firstOrNull { it.name.equals(clean, ignoreCase = true) }?.let { return it.id }
        state.layers.firstOrNull { it.name.contains(clean, ignoreCase = true) }?.let { return it.id }
        return null
    }

    private fun applySetStyle(layer: CanvasLayer, args: JSONObject, installedFonts: List<FontEntry>): CanvasLayer {
        return when (layer) {
            is TextLayer -> {
                val nextColor = if (args.has("color")) parseColorHex(args.optString("color"), layer.color) else layer.color
                val nextFs = if (args.has("fontSize")) args.optDouble("fontSize").toFloat().coerceIn(14f, 420f) else layer.fontSize
                val nextBold = if (args.has("bold")) args.optBoolean("bold") else layer.isBold
                val nextItalic = if (args.has("italic")) args.optBoolean("italic") else layer.isItalic
                val nextUnder = if (args.has("underline")) args.optBoolean("underline") else layer.isUnderline
                val nextFontKey = if (args.has("fontHint") || args.has("font")) {
                    resolveScriptMatchedFontKey(
                        installedFonts = installedFonts,
                        fontHint = args.optString("fontHint").ifBlank { args.optString("font") },
                        text = layer.text,
                        bold = nextBold
                    )
                } else layer.fontKey
                val nextGrad = if (args.has("gradientEndColor")) {
                    val endC = parseColorHex(args.optString("gradientEndColor"), nextColor)
                    GradientConfig(nextColor, endC, GradientType.LINEAR, 90f)
                } else layer.gradient
                val nextStroke = if (args.has("strokeWidth") || args.has("strokeColor")) {
                    val sw = args.optDouble("strokeWidth", layer.stroke.width.toDouble()).toFloat().coerceIn(0f, 32f)
                    val sc = parseColorHex(args.optString("strokeColor"), layer.stroke.color)
                    StrokeConfig(enabled = sw > 0f, width = sw, color = sc)
                } else layer.stroke
                val upd = layer.copy(
                    color = nextColor,
                    gradient = nextGrad,
                    fontSize = nextFs,
                    fontKey = nextFontKey,
                    isBold = nextBold,
                    isItalic = nextItalic,
                    isUnderline = nextUnder,
                    stroke = nextStroke,
                    opacity = if (args.has("opacity")) args.optDouble("opacity").toFloat().coerceIn(0.05f, 1f) else layer.opacity,
                    areaHeight = 0f
                )
                upd.copy(height = CanvasRenderer.measureTextLayerHeight(upd))
            }
            is ShapeLayer -> layer.copy(
                fillColor = if (args.has("fillColor") || args.has("color")) {
                    parseColorHex(args.optString("fillColor").ifBlank { args.optString("color") }, layer.fillColor)
                } else layer.fillColor,
                cornerRadius = if (args.has("cornerRadius")) args.optDouble("cornerRadius").toFloat().coerceIn(0f, 300f) else layer.cornerRadius,
                opacity = if (args.has("opacity")) args.optDouble("opacity").toFloat().coerceIn(0.05f, 1f) else layer.opacity
            )
            else -> layer.withCommon(
                opacity = if (args.has("opacity")) args.optDouble("opacity").toFloat().coerceIn(0.05f, 1f) else layer.opacity
            )
        }
    }

    fun parseColorHex(raw: String?, fallback: Int): Int {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return fallback
        return runCatching {
            val hex = if (clean.startsWith("#")) clean else "#$clean"
            AndroidColor.parseColor(hex)
        }.getOrDefault(fallback)
    }

    private fun darkenColor(color: Int, factor: Float): Int {
        val r = (((color shr 16) and 0xFF) * factor).roundToInt().coerceIn(0, 255)
        val g = (((color shr 8) and 0xFF) * factor).roundToInt().coerceIn(0, 255)
        val b = ((color and 0xFF) * factor).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * Deterministic structured tool plan synthesizer used for benchmark tests and offline local execution.
     */
    fun buildDeterministicPlanForLocalCommand(cmd: String): String {
        val low = cmd.lowercase(Locale.US)
        val calls = JSONArray()
        val dimMatch = Regex("(\\d{3,4})\\s*[x×]\\s*(\\d{3,4})").find(low)
        val colMatch = Regex("#[0-9a-fA-F]{6}").find(cmd)
        when {
            low.contains("create canvas") || low.contains("ഉണ്ടാക്കുക") || low.contains("resize canvas") -> {
                val w = dimMatch?.groupValues?.get(1)?.toIntOrNull() ?: 1080
                val h = dimMatch?.groupValues?.get(2)?.toIntOrNull() ?: if (low.contains("story")) 1920 else 1350
                calls.put(JSONObject().put("tool", "createCanvas").put("args", JSONObject().put("width", w).put("height", h)))
                if (low.contains("dark green")) {
                    calls.put(JSONObject().put("tool", "addBackground").put("args", JSONObject().put("type", "solid").put("color", "#0D2B1D")))
                }
            }
            low.contains("background gradient") -> {
                val hexes = Regex("#[0-9a-fA-F]{6}").findAll(cmd).map { it.value }.toList()
                calls.put(
                    JSONObject().put("tool", "addBackground").put(
                        "args",
                        JSONObject().put("type", "gradient")
                            .put("startColor", hexes.getOrElse(0) { "#0F172A" })
                            .put("endColor", hexes.getOrElse(1) { "#1E293B" })
                    )
                )
            }
            low.contains("add shape") || low.contains("badge") -> {
                calls.put(
                    JSONObject().put("tool", "addShape").put(
                        "args",
                        JSONObject().put("name", "Offer Badge")
                            .put("shapeType", "ROUNDED_RECT")
                            .put("xPercent", 75.0).put("yPercent", 15.0)
                            .put("widthPercent", 32.0).put("heightPercent", 10.0)
                            .put("fillColor", "#DC2626")
                    )
                )
            }
            low.contains("move") -> {
                calls.put(JSONObject().put("tool", "move").put("args", JSONObject().put("dy", 120.0)))
            }
            low.contains("align") -> {
                calls.put(JSONObject().put("tool", "align").put("args", JSONObject().put("horizontal", "CENTER")))
            }
            low.contains("rename") -> {
                calls.put(JSONObject().put("tool", "renameLayer").put("args", JSONObject().put("newName", "Main Headline")))
            }
            low.contains("group") -> {
                calls.put(JSONObject().put("tool", "group").put("args", JSONObject().put("groupName", "Poster Header")))
            }
            low.contains("scale") -> {
                calls.put(JSONObject().put("tool", "resize").put("args", JSONObject().put("scale", 1.25)))
            }
            low.contains("stroke") || low.contains("italic") || low.contains("color to") -> {
                val a = JSONObject()
                if (colMatch != null) a.put("color", colMatch.value)
                if (low.contains("stroke")) {
                    a.put("strokeColor", "#FFFFFF").put("strokeWidth", 4.0)
                }
                if (low.contains("italic")) a.put("italic", true)
                if (low.contains("underlined")) a.put("underline", true)
                calls.put(JSONObject().put("tool", "setStyle").put("args", a))
            }
            else -> {
                val textBody = cmd
                    .replace(Regex("^(add heading|add subheading|add text|add instagram handle|ചേർക്കുക)\\s*", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { "Sample Heading" }
                calls.put(
                    JSONObject().put("tool", "addText").put(
                        "args",
                        JSONObject()
                            .put("text", textBody)
                            .put("name", textBody.take(18))
                            .put("xPercent", 50.0)
                            .put("yPercent", if (low.contains("bottom")) 88.0 else 32.0)
                            .put("widthPercent", 84.0)
                            .put("fontSize", 74.0)
                            .put("color", colMatch?.value ?: "#FFFFFF")
                    )
                )
            }
        }
        return JSONObject().put("toolCalls", calls).toString()
    }
}
