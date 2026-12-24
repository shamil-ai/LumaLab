package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.lumalab.app.model.*
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Stateful execution session for multi-turn Gemini Function Calling.
 * Mutates a local ProjectState copy across multiple tool calls so the entire AI prompt
 * can be committed in ONE atomic Undo step!
 */
class AiToolSession(
    private val context: Context,
    initialProject: ProjectState,
    private val installedFonts: List<FontEntry>,
    private val recentFontKeys: List<String>,
    private val apiKey: String,
    private val baseUrl: String,
    private val fallbackAiConfig: AiConfig
) {
    var projectState: ProjectState = initialProject
        private set
    var mutatedCanvas: Boolean = false
        private set
    var generatedUpscalePath: String? = null
        private set
    var generatedUpscaleTargetLayerId: String? = null
        private set
    var generatedUpscaleThumb: Bitmap? = null
        private set
    var lastPreviewBitmap: Bitmap? = null
        private set

    fun buildLiveCanvasContextJson(): String {
        val st = projectState
        val cw = st.canvasWidth.coerceAtLeast(1).toFloat()
        val ch = st.canvasHeight.coerceAtLeast(1).toFloat()
        val bgObj = when (val b = st.background) {
            is CanvasBackground.SolidColor -> JSONObject().put("type", "solid").put("color", colorToHex(b.color))
            is CanvasBackground.Gradient -> JSONObject().put("type", "gradient").put("start", colorToHex(b.config.startColor)).put("end", colorToHex(b.config.endColor)).put("angle", b.config.angleDegrees)
            is CanvasBackground.Image -> JSONObject().put("type", "image").put("path", b.imagePath)
            CanvasBackground.Transparent -> JSONObject().put("type", "transparent")
        }
        val layersArr = JSONArray()
        st.layers.takeLast(40).forEach { l ->
            val obj = JSONObject()
                .put("id", l.id)
                .put("type", l.javaClass.simpleName)
                .put("name", l.name)
                .put("xPercent", ((l.x / cw) * 100f).roundToInt())
                .put("yPercent", ((l.y / ch) * 100f).roundToInt())
                .put("width", l.width.roundToInt())
                .put("height", l.height.roundToInt())
                .put("scale", String.format(Locale.US, "%.2f", l.scaleX))
                .put("rotation", l.rotation.roundToInt())
                .put("opacity", String.format(Locale.US, "%.2f", l.opacity))
                .put("visible", l.isVisible)
            when (l) {
                is TextLayer -> {
                    obj.put("text", l.text.take(160))
                    obj.put("fontName", installedFonts.firstOrNull { it.key == l.fontKey }?.displayName ?: l.fontKey)
                    obj.put("fontSize", l.fontSize.roundToInt())
                    obj.put("color", colorToHex(l.color))
                    obj.put("align", l.alignment.name)
                }
                is ShapeLayer -> {
                    obj.put("shapeType", l.shapeType.name)
                    obj.put("fillColor", colorToHex(l.fillColor))
                }
                is ImageLayer -> {
                    obj.put("imagePath", l.imagePath.takeLast(32))
                }
                else -> {}
            }
            layersArr.put(obj)
        }
        return JSONObject()
            .put("canvasWidth", st.canvasWidth)
            .put("canvasHeight", st.canvasHeight)
            .put("background", bgObj)
            .put("selectedLayerId", st.selectedLayerId ?: "")
            .put("layers", layersArr)
            .toString()
    }

    fun buildFontCatalogPromptLine(): String {
        val recentNames = recentFontKeys.mapNotNull { k -> installedFonts.firstOrNull { it.key == k }?.displayName }.distinct()
        val malNames = installedFonts.filter {
            it.languageCategory.equals("Malayalam", true) || it.folderGroup.contains("Malayalam", true) || it.displayName.startsWith("FKL", true) || it.displayName.startsWith("ML", true)
        }.map { it.displayName }.distinct().take(45)
        val otherNames = installedFonts.filterNot { it.displayName in malNames }.map { it.displayName }.distinct().take(45)
        return buildString {
            if (recentNames.isNotEmpty()) append("RECENT: ${recentNames.joinToString(", ")}. ")
            if (malNames.isNotEmpty()) append("MALAYALAM FONTS: ${malNames.joinToString(", ")}. ")
            append("OTHER INSTALLED FONTS: ${otherNames.joinToString(", ")}")
        }
    }

    suspend fun executeTool(name: String, args: JSONObject): JSONObject = withContext(Dispatchers.Default) {
        runCatching {
            when (name) {
                "set_canvas_size" -> execSetCanvasSize(args)
                "set_background" -> execSetBackground(args)
                "add_text_layer" -> execAddTextLayer(args)
                "update_layer" -> execUpdateLayer(args)
                "delete_layer" -> execDeleteLayer(args)
                "duplicate_layer" -> execDuplicateLayer(args)
                "reorder_layer" -> execReorderLayer(args)
                "align_layer" -> execAlignLayer(args)
                "add_shape_layer" -> execAddShapeLayer(args)
                "apply_color_palette" -> execApplyPalette(args)
                "generate_ai_image" -> execGenerateAiImage(args)
                "edit_selected_image" -> execEditSelectedImage(args)
                "remove_layer_background" -> execRemoveLayerBg(args)
                "upscale_4k" -> execUpscale4K(args)
                "extract_poster_background" -> execExtractPosterBg(args)
                "list_installed_fonts" -> execListInstalledFonts(args)
                else -> JSONObject().put("ok", false).put("error", "Unknown tool: $name")
            }
        }.getOrElse { err ->
            JSONObject().put("ok", false).put("error", err.message ?: "Tool error").put("_chipLabel", "Failed: $name")
        }
    }

    private fun resolveTargetLayerIndex(layerId: String?): Int {
        val list = projectState.layers
        val idClean = layerId?.trim().orEmpty()
        if (idClean.isNotEmpty()) {
            val exact = list.indexOfFirst { it.id == idClean }
            if (exact >= 0) return exact
            val byName = list.indexOfLast { it.name.contains(idClean, ignoreCase = true) }
            if (byName >= 0) return byName
        }
        val sel = projectState.selectedLayerId
        if (!sel.isNullOrBlank()) {
            val idx = list.indexOfFirst { it.id == sel }
            if (idx >= 0) return idx
        }
        return list.lastIndex
    }

    private fun resolveFontKeyByName(fontName: String?, text: String, bold: Boolean): Pair<String, String> {
        val requested = fontName?.trim().orEmpty()
        if (requested.isNotEmpty()) {
            // 1. Exact displayName or key match
            installedFonts.firstOrNull {
                it.displayName.equals(requested, ignoreCase = true) ||
                    it.displayName.replace("-", " ").equals(requested.replace("-", " "), ignoreCase = true)
            }?.let { return it.key to it.displayName }

            // 2. Substring token match (handles FKL-Ghanam / FKL Ghanam / ML-TTKarthika)
            val normReq = requested.lowercase().replace(Regex("[^a-z0-9]"), "")
            installedFonts.firstOrNull {
                val n = it.displayName.lowercase().replace(Regex("[^a-z0-9]"), "")
                n == normReq || (normReq.length >= 3 && (n.contains(normReq) || normReq.contains(n)))
            }?.let { return it.key to it.displayName }

            // 3. FontManager built-in fuzzy index
            FontManager.resolveFontKeyFuzzy(context, requested)?.let { k ->
                return k to FontManager.resolveFontDisplayName(k)
            }
        }
        val fallback = FontManager.resolveFallbackFontForText(context, text, bold)
        return fallback to FontManager.resolveFontDisplayName(fallback)
    }

    private fun resolveMaterial3D(name: String?): Material3DType? {
        val q = name?.trim().orEmpty()
        if (q.isBlank()) return null
        val norm = q.lowercase().replace(Regex("[^a-z0-9]"), "")
        return Material3DType.entries.firstOrNull {
            it.name.lowercase().replace("_", "") == norm ||
                it.label.lowercase().replace(Regex("[^a-z0-9]"), "").contains(norm)
        } ?: when {
            "gold" in norm -> Material3DType.GOLD_24K
            "silver" in norm || "chrome" in norm -> Material3DType.CHROME_MIRROR
            "rose" in norm -> Material3DType.ROSE_GOLD
            "wood" in norm -> Material3DType.WOOD_POLISHED_MAHOGANY
            "marble" in norm -> Material3DType.MARBLE_BLACK_GOLD
            "fire" in norm || "lava" in norm -> Material3DType.VOLCANIC_MAGMA_LAVA
            else -> null
        }
    }

    private fun parseHex(hex: String?, fallback: Int): Int {
        if (hex.isNullOrBlank()) return fallback
        return runCatching {
            val clean = hex.trim().let { if (it.startsWith("#")) it else "#$it" }
            AndroidColor.parseColor(clean)
        }.getOrDefault(fallback)
    }

    private fun colorToHex(color: Int): String = String.format("#%06X", color and 0xFFFFFF)

    private fun execSetCanvasSize(args: JSONObject): JSONObject {
        val nw = args.optInt("width", projectState.canvasWidth).coerceIn(120, 4096)
        val nh = args.optInt("height", projectState.canvasHeight).coerceIn(120, 4096)
        projectState = projectState.copy(canvasWidth = nw, canvasHeight = nh)
        mutatedCanvas = true
        return JSONObject().put("ok", true).put("width", nw).put("height", nh).put("_chipLabel", "Canvas ${nw}×${nh}")
    }

    private fun execSetBackground(args: JSONObject): JSONObject {
        val gradStart = args.optString("gradientStartHex", "").trim()
        val gradEnd = args.optString("gradientEndHex", "").trim()
        val solidHex = args.optString("colorHex", "").trim()
        val angle = args.optDouble("gradientAngle", 90.0).toFloat()

        val nextBg = if (gradStart.isNotEmpty() && gradEnd.isNotEmpty()) {
            CanvasBackground.Gradient(
                GradientConfig(
                    startColor = parseHex(gradStart, 0xFF1F2937.toInt()),
                    endColor = parseHex(gradEnd, 0xFF111827.toInt()),
                    angleDegrees = angle
                )
            )
        } else {
            CanvasBackground.SolidColor(parseHex(solidHex.ifBlank { "#1A1A1A" }, 0xFF1A1A1A.toInt()))
        }
        projectState = projectState.copy(background = nextBg)
        mutatedCanvas = true
        val lbl = if (gradStart.isNotEmpty()) "BG Gradient" else "BG $solidHex"
        return JSONObject().put("ok", true).put("_chipLabel", lbl)
    }

    private fun execAddTextLayer(args: JSONObject): JSONObject {
        val text = args.optString("text", "New Text").ifBlank { "New Text" }
        val fontName = args.optString("fontName", "")
        val fontSize = args.optDouble("fontSize", 54.0).toFloat().coerceIn(12f, 360f)
        val colorHex = args.optString("colorHex", "#FFFFFF")
        val xPct = args.optDouble("xPercent", 50.0).toFloat().coerceIn(2f, 98f)
        val yPct = args.optDouble("yPercent", 50.0).toFloat().coerceIn(2f, 98f)
        val alignStr = args.optString("align", "CENTER").uppercase()
        val bold = args.optBoolean("bold", false)
        val italic = args.optBoolean("italic", false)
        val maxWPct = args.optDouble("maxWidthPercent", 86.0).toFloat().coerceIn(12f, 98f)
        val shadowHex = args.optString("shadowColorHex", "")
        val strokeHex = args.optString("strokeColorHex", "")
        val strokeW = args.optDouble("strokeWidth", 0.0).toFloat().coerceIn(0f, 32f)

        val (resolvedKey, resolvedName) = resolveFontKeyByName(fontName, text, bold)
        FontManager.recordRecentFont(context, resolvedKey)

        val align = when (alignStr) {
            "LEFT" -> TextAlignMode.LEFT
            "RIGHT" -> TextAlignMode.RIGHT
            "JUSTIFY" -> TextAlignMode.JUSTIFY
            else -> TextAlignMode.CENTER
        }
        val cw = projectState.canvasWidth.toFloat()
        val ch = projectState.canvasHeight.toFloat()
        val draft = TextLayer(
            name = text.lineSequence().firstOrNull()?.take(24) ?: "Text",
            x = (xPct / 100f) * cw,
            y = (yPct / 100f) * ch,
            width = (maxWPct / 100f) * cw,
            height = 120f,
            text = text,
            fontKey = resolvedKey,
            fontSize = fontSize,
            color = parseHex(colorHex, 0xFFFFFFFF.toInt()),
            isBold = bold,
            isItalic = italic,
            alignment = align,
            shadow = if (shadowHex.isNotBlank()) ShadowConfig(enabled = true, blurRadius = 10f, offsetX = 0f, offsetY = 4f, color = parseHex(shadowHex, 0xAA000000.toInt())) else ShadowConfig(),
            stroke = if (strokeHex.isNotBlank() && strokeW > 0.3f) StrokeConfig(enabled = true, color = parseHex(strokeHex, 0xFF000000.toInt()), width = strokeW) else StrokeConfig()
        )
        val measured = draft.copy(height = CanvasRenderer.measureTextLayerHeight(draft))
        projectState = projectState.copy(
            layers = projectState.layers + measured,
            selectedLayerId = measured.id
        )
        mutatedCanvas = true
        return JSONObject()
            .put("ok", true)
            .put("layerId", measured.id)
            .put("fontUsed", resolvedName)
            .put("_chipLabel", "✓ Font: $resolvedName • Added '${text.take(18)}'")
    }

    private fun execUpdateLayer(args: JSONObject): JSONObject {
        val idx = resolveTargetLayerIndex(args.optString("layerId", ""))
        if (idx < 0) return JSONObject().put("ok", false).put("error", "No matching layer found")
        var layer = projectState.layers[idx]
        val cw = projectState.canvasWidth.toFloat()
        val ch = projectState.canvasHeight.toFloat()
        val changedNotes = ArrayList<String>()

        if (layer is TextLayer) {
            var nextText = layer.text
            if (args.has("text")) {
                nextText = args.optString("text", layer.text)
                changedNotes.add("Text")
            }
            var nextFontKey = layer.fontKey
            if (args.has("fontName") && args.optString("fontName").isNotBlank()) {
                val (fk, fn) = resolveFontKeyByName(args.optString("fontName"), nextText, layer.isBold)
                nextFontKey = fk
                FontManager.recordRecentFont(context, fk)
                changedNotes.add("Font: $fn")
            }
            val nextFontSize = if (args.has("fontSize")) {
                args.optDouble("fontSize", layer.fontSize.toDouble()).toFloat().coerceIn(10f, 360f).also { changedNotes.add("Size ${it.roundToInt()}") }
            } else layer.fontSize
            val nextColor = if (args.has("colorHex") && args.optString("colorHex").isNotBlank()) {
                parseHex(args.optString("colorHex"), layer.color).also { changedNotes.add("Color") }
            } else layer.color
            val nextAlign = if (args.has("align") && args.optString("align").isNotBlank()) {
                when (args.optString("align").uppercase()) {
                    "LEFT" -> TextAlignMode.LEFT
                    "RIGHT" -> TextAlignMode.RIGHT
                    "JUSTIFY" -> TextAlignMode.JUSTIFY
                    else -> TextAlignMode.CENTER
                }
            } else layer.alignment

            var nextPsFilter = layer.psFilter
            if (args.has("material3DName") && args.optString("material3DName").isNotBlank()) {
                val matName = args.optString("material3DName")
                val matType = resolveMaterial3D(matName)
                if (matType != null) {
                    nextPsFilter = nextPsFilter.copy(
                        material3d = Material3DConfig(
                            enabled = true,
                            material = matType,
                            bevelDepth = matType.defaultBevel,
                            extrusionDepth = matType.defaultExtrusion,
                            glossShine = matType.defaultGloss,
                            surfaceRoughness = matType.defaultRoughness,
                            textureScale = matType.defaultScale
                        )
                    )
                    changedNotes.add("3D ${matType.label}")
                }
            }

            var updatedTextLayer = layer.copy(
                text = nextText,
                fontKey = nextFontKey,
                fontSize = nextFontSize,
                color = nextColor,
                alignment = nextAlign,
                psFilter = nextPsFilter
            )
            updatedTextLayer = updatedTextLayer.copy(height = CanvasRenderer.measureTextLayerHeight(updatedTextLayer))
            layer = updatedTextLayer
        } else if (layer is ShapeLayer && args.has("colorHex") && args.optString("colorHex").isNotBlank()) {
            layer = layer.copy(fillColor = parseHex(args.optString("colorHex"), layer.fillColor))
            changedNotes.add("Fill Color")
        }

        val nx = if (args.has("xPercent")) (args.optDouble("xPercent").toFloat().coerceIn(0f, 100f) / 100f) * cw else layer.x
        val ny = if (args.has("yPercent")) (args.optDouble("yPercent").toFloat().coerceIn(0f, 100f) / 100f) * ch else layer.y
        val nScale = if (args.has("scale")) args.optDouble("scale", layer.scaleX.toDouble()).toFloat().coerceIn(0.1f, 8f) else null
        val nRot = if (args.has("rotation")) args.optDouble("rotation", layer.rotation.toDouble()).toFloat() else layer.rotation
        layer = layer.withTransform(
            x = nx,
            y = ny,
            scaleX = nScale ?: layer.scaleX,
            scaleY = nScale ?: layer.scaleY,
            rotation = nRot
        )

        val nextOpacity = if (args.has("opacity")) args.optDouble("opacity", layer.opacity.toDouble()).toFloat().coerceIn(0f, 1f) else layer.opacity
        val nextVis = if (args.has("visible")) args.optBoolean("visible", layer.isVisible) else layer.isVisible
        val nextLink = if (args.has("linkUrl")) args.optString("linkUrl").ifBlank { null } else layer.linkUrl
        val nextShadow = if (args.has("shadow") && args.optBoolean("shadow", false)) {
            layer.shadow.copy(enabled = true, blurRadius = 10f, offsetY = 4f, color = 0xAA000000.toInt())
        } else if (args.has("shadow") && !args.optBoolean("shadow", true)) {
            layer.shadow.copy(enabled = false)
        } else layer.shadow
        val nextStroke = if (args.has("stroke") && args.optBoolean("stroke", false)) {
            layer.stroke.copy(enabled = true, width = layer.stroke.width.coerceAtLeast(3f))
        } else if (args.has("stroke") && !args.optBoolean("stroke", true)) {
            layer.stroke.copy(enabled = false)
        } else layer.stroke

        layer = layer.withCommon(
            opacity = nextOpacity,
            isVisible = nextVis,
            shadow = nextShadow,
            stroke = nextStroke,
            linkUrl = nextLink
        )

        val list = projectState.layers.toMutableList()
        list[idx] = layer
        projectState = projectState.copy(layers = list, selectedLayerId = layer.id)
        mutatedCanvas = true
        val chip = if (changedNotes.isNotEmpty()) "✓ ${changedNotes.joinToString(", ")}" else "✓ Updated ${layer.name}"
        return JSONObject().put("ok", true).put("layerId", layer.id).put("_chipLabel", chip)
    }

    private fun execDeleteLayer(args: JSONObject): JSONObject {
        val idx = resolveTargetLayerIndex(args.optString("layerId", ""))
        if (idx < 0) return JSONObject().put("ok", false).put("error", "Layer not found")
        val removed = projectState.layers[idx]
        val list = projectState.layers.toMutableList().apply { removeAt(idx) }
        projectState = projectState.copy(layers = list, selectedLayerId = list.lastOrNull()?.id)
        mutatedCanvas = true
        return JSONObject().put("ok", true).put("_chipLabel", "✓ Deleted ${removed.name}")
    }

    private fun execDuplicateLayer(args: JSONObject): JSONObject {
        val idx = resolveTargetLayerIndex(args.optString("layerId", ""))
        if (idx < 0) return JSONObject().put("ok", false).put("error", "Layer not found")
        val orig = projectState.layers[idx]
        val copy = orig.duplicateLayer().withTransform(x = orig.x + 24f, y = orig.y + 24f)
        val list = projectState.layers.toMutableList().apply { add(idx + 1, copy) }
        projectState = projectState.copy(layers = list, selectedLayerId = copy.id)
        mutatedCanvas = true
        return JSONObject().put("ok", true).put("newLayerId", copy.id).put("_chipLabel", "✓ Duplicated ${orig.name}")
    }

    private fun execReorderLayer(args: JSONObject): JSONObject {
        val idx = resolveTargetLayerIndex(args.optString("layerId", ""))
        if (idx < 0) return JSONObject().put("ok", false).put("error", "Layer not found")
        val pos = args.optString("position", "front").lowercase()
        val list = projectState.layers.toMutableList()
        val item = list.removeAt(idx)
        val targetIdx = when (pos) {
            "front", "top" -> list.size
            "back", "bottom" -> 0
            "forward", "up" -> (idx + 1).coerceAtMost(list.size)
            "backward", "down" -> (idx - 1).coerceAtLeast(0)
            else -> pos.toIntOrNull()?.coerceIn(0, list.size) ?: list.size
        }
        list.add(targetIdx, item)
        projectState = projectState.copy(layers = list, selectedLayerId = item.id)
        mutatedCanvas = true
        return JSONObject().put("ok", true).put("_chipLabel", "✓ Moved ${item.name} -> $pos")
    }

    private fun execAlignLayer(args: JSONObject): JSONObject {
        val idx = resolveTargetLayerIndex(args.optString("layerId", ""))
        if (idx < 0) return JSONObject().put("ok", false).put("error", "Layer not found")
        val layer = projectState.layers[idx]
        val cw = projectState.canvasWidth.toFloat()
        val ch = projectState.canvasHeight.toFloat()
        val wScaled = abs(layer.width * layer.scaleX)
        val hScaled = abs(layer.height * layer.scaleY)
        val hAlign = args.optString("horizontal", "").lowercase()
        val vAlign = args.optString("vertical", "").lowercase()
        val nx = when (hAlign) {
            "left" -> wScaled * 0.5f + cw * 0.04f
            "center" -> cw * 0.5f
            "right" -> cw - wScaled * 0.5f - cw * 0.04f
            else -> layer.x
        }
        val ny = when (vAlign) {
            "top" -> hScaled * 0.5f + ch * 0.04f
            "center" -> ch * 0.5f
            "bottom" -> ch - hScaled * 0.5f - ch * 0.04f
            else -> layer.y
        }
        val list = projectState.layers.toMutableList()
        list[idx] = layer.withTransform(x = nx, y = ny)
        projectState = projectState.copy(layers = list, selectedLayerId = layer.id)
        mutatedCanvas = true
        return JSONObject().put("ok", true).put("_chipLabel", "✓ Aligned ${listOf(hAlign, vAlign).filter { it.isNotBlank() }.joinToString("/")}")
    }

    private fun execAddShapeLayer(args: JSONObject): JSONObject {
        val stName = args.optString("shapeType", "RECTANGLE").uppercase()
        val shapeType = runCatching { ShapeType.valueOf(stName) }.getOrDefault(ShapeType.RECTANGLE)
        val fill = parseHex(args.optString("fillHex", "#262626"), 0xFF262626.toInt())
        val strokeHex = args.optString("strokeHex", "")
        val strokeW = args.optDouble("strokeWidth", 0.0).toFloat().coerceIn(0f, 36f)
        val xPct = args.optDouble("xPercent", 50.0).toFloat().coerceIn(0f, 100f)
        val yPct = args.optDouble("yPercent", 50.0).toFloat().coerceIn(0f, 100f)
        val wPct = args.optDouble("widthPercent", 40.0).toFloat().coerceIn(4f, 120f)
        val hPct = args.optDouble("heightPercent", 16.0).toFloat().coerceIn(4f, 120f)
        val corner = args.optDouble("cornerRadius", 12.0).toFloat().coerceIn(0f, 200f)
        val opacity = args.optDouble("opacity", 1.0).toFloat().coerceIn(0.05f, 1f)

        val cw = projectState.canvasWidth.toFloat()
        val ch = projectState.canvasHeight.toFloat()
        val sl = ShapeLayer(
            name = shapeType.displayName,
            x = (xPct / 100f) * cw,
            y = (yPct / 100f) * ch,
            width = (wPct / 100f) * cw,
            height = (hPct / 100f) * ch,
            opacity = opacity,
            shapeType = shapeType,
            fillColor = fill,
            cornerRadius = corner,
            stroke = if (strokeHex.isNotBlank() && strokeW > 0.3f) StrokeConfig(enabled = true, color = parseHex(strokeHex, 0xFFFFFFFF.toInt()), width = strokeW) else StrokeConfig()
        )
        projectState = projectState.copy(layers = projectState.layers + sl, selectedLayerId = sl.id)
        mutatedCanvas = true
        return JSONObject().put("ok", true).put("layerId", sl.id).put("_chipLabel", "✓ Added ${shapeType.displayName}")
    }

    private fun execApplyPalette(args: JSONObject): JSONObject {
        val bgHex = args.optString("backgroundHex", "")
        val priHex = args.optString("primaryTextHex", "#FFFFFF")
        val secHex = args.optString("secondaryTextHex", "#D4D4D4")
        val accHex = args.optString("accentHex", "#F59E0B")
        val priCol = parseHex(priHex, 0xFFFFFFFF.toInt())
        val secCol = parseHex(secHex, 0xFFD4D4D4.toInt())
        val accCol = parseHex(accHex, 0xFFF59E0B.toInt())

        val nextBg = if (bgHex.isNotBlank()) CanvasBackground.SolidColor(parseHex(bgHex, 0xFF181818.toInt())) else projectState.background
        val updated = projectState.layers.mapIndexed { _, l ->
            when (l) {
                is TextLayer -> {
                    val col = if (l.fontSize >= 42f) priCol else secCol
                    l.copy(color = col)
                }
                is ShapeLayer -> l.copy(fillColor = accCol)
                else -> l
            }
        }
        projectState = projectState.copy(background = nextBg, layers = updated)
        mutatedCanvas = true
        return JSONObject().put("ok", true).put("_chipLabel", "✓ Applied Palette")
    }

    private suspend fun execGenerateAiImage(args: JSONObject): JSONObject {
        val prompt = args.optString("prompt", "").trim()
        if (prompt.isBlank()) return JSONObject().put("ok", false).put("error", "Missing prompt")
        val transparent = args.optBoolean("transparentBackground", false)
        val aspectRatio = args.optString("aspectRatio", "").ifBlank { null }
        val resolution = args.optString("resolution", "").ifBlank { null }
        val role = args.optString("targetRole", "layer").lowercase()

        val nativeRes = GeminiApiClient.generateOrEditImageNative(
            apiKey = apiKey,
            prompt = prompt,
            transparentBackground = transparent,
            aspectRatio = aspectRatio,
            resolution = resolution,
            baseUrl = baseUrl
        )
        val bmp = nativeRes.getOrNull() ?: AiStudioEngine.generateAiImage(
            fallbackAiConfig,
            prompt,
            projectState.canvasWidth.coerceIn(512, 1280),
            projectState.canvasHeight.coerceIn(512, 1280)
        ).getOrNull()

        if (bmp == null || bmp.isRecycled) {
            return JSONObject().put("ok", false).put("error", nativeRes.exceptionOrNull()?.message ?: "Image generation failed")
        }

        val savedPath = BitmapUtils.saveBitmapAsProjectAsset(context, bmp)
            ?: return JSONObject().put("ok", false).put("error", "Failed to save generated image")
        lastPreviewBitmap = Bitmap.createScaledBitmap(bmp, minOf(320, bmp.width).coerceAtLeast(1), minOf(320, bmp.height).coerceAtLeast(1), true)

        if (role == "background") {
            projectState = projectState.copy(background = CanvasBackground.Image(savedPath))
        } else {
            val cw = projectState.canvasWidth.toFloat()
            val ch = projectState.canvasHeight.toFloat()
            val sc = minOf((cw * 0.72f) / bmp.width.coerceAtLeast(1), (ch * 0.72f) / bmp.height.coerceAtLeast(1))
            val imgLayer = ImageLayer(
                name = "AI Image",
                x = cw * 0.5f,
                y = ch * 0.5f,
                width = (bmp.width * sc).coerceAtLeast(48f),
                height = (bmp.height * sc).coerceAtLeast(48f),
                imagePath = savedPath
            )
            projectState = projectState.copy(layers = projectState.layers + imgLayer, selectedLayerId = imgLayer.id)
        }
        if (!bmp.isRecycled) bmp.recycle()
        mutatedCanvas = true
        return JSONObject().put("ok", true).put("_chipLabel", "✓ Generated Image")
    }

    private suspend fun execEditSelectedImage(args: JSONObject): JSONObject {
        val instruction = args.optString("instruction", "").trim()
        if (instruction.isBlank()) return JSONObject().put("ok", false).put("error", "Missing instruction")
        val selImg = projectState.selectedLayer as? ImageLayer
            ?: projectState.layers.lastOrNull { it is ImageLayer } as? ImageLayer
            ?: return JSONObject().put("ok", false).put("error", "No Image layer selected")
        val src = withContext(Dispatchers.IO) {
            BitmapUtils.getCachedBitmap(selImg.imagePath, 1440, allowSyncDecode = true)
        } ?: return JSONObject().put("ok", false).put("error", "Could not decode image layer")

        val editedRes = GeminiApiClient.generateOrEditImageNative(
            apiKey = apiKey,
            prompt = instruction,
            sourceBitmap = src,
            baseUrl = baseUrl
        )
        val outBmp = editedRes.getOrNull()
            ?: return JSONObject().put("ok", false).put("error", editedRes.exceptionOrNull()?.message ?: "Image edit failed")
        val savedPath = BitmapUtils.saveBitmapAsProjectAsset(context, outBmp)
            ?: return JSONObject().put("ok", false).put("error", "Save failed")
        lastPreviewBitmap = Bitmap.createScaledBitmap(outBmp, minOf(320, outBmp.width).coerceAtLeast(1), minOf(320, outBmp.height).coerceAtLeast(1), true)
        if (!outBmp.isRecycled) outBmp.recycle()

        val list = projectState.layers.map { if (it.id == selImg.id) selImg.copy(imagePath = savedPath) else it }
        projectState = projectState.copy(layers = list, selectedLayerId = selImg.id)
        mutatedCanvas = true
        return JSONObject().put("ok", true).put("_chipLabel", "✓ Edited ${selImg.name}")
    }

    private suspend fun execRemoveLayerBg(args: JSONObject): JSONObject {
        val idx = resolveTargetLayerIndex(args.optString("layerId", ""))
        val img = projectState.layers.getOrNull(idx) as? ImageLayer
            ?: projectState.layers.lastOrNull { it is ImageLayer } as? ImageLayer
            ?: return JSONObject().put("ok", false).put("error", "No image layer found")
        val src = withContext(Dispatchers.IO) {
            BitmapUtils.getCachedBitmap(img.imagePath, 1600, allowSyncDecode = true)
        } ?: return JSONObject().put("ok", false).put("error", "Could not decode image")

        val modeArg = args.optString("mode", "auto_subject").lowercase()
        val cutoutMode = if ("logo" in modeArg || "solid" in modeArg) AiCutoutMode.LOGO_SOLID_BG else AiCutoutMode.AUTO_SUBJECT
        val px = IntArray(src.width * src.height).also { src.getPixels(it, 0, src.width, 0, 0, src.width, src.height) }
        val mask = SubjectCutoutEngine.extractAlphaMask(src, cutoutMode, edgeRefine = 2)
        val cut = OpenCvEraseEngine.buildBitmapFromMask(px, mask, src.width, src.height)
        val saved = BitmapUtils.saveBitmapAsProjectAsset(context, cut)
        if (cut !== src && !cut.isRecycled) cut.recycle()
        if (saved == null) return JSONObject().put("ok", false).put("error", "Failed to save cutout")

        projectState = projectState.copy(
            layers = projectState.layers.map { if (it.id == img.id) img.copy(imagePath = saved) else it },
            selectedLayerId = img.id
        )
        mutatedCanvas = true
        return JSONObject().put("ok", true).put("_chipLabel", "✓ Removed BG (${img.name})")
    }

    private suspend fun execUpscale4K(args: JSONObject): JSONObject {
        val target = args.optString("target", "selected_layer").lowercase()
        val selImg = if (target != "canvas") projectState.selectedLayer as? ImageLayer else null
        val srcBmp: Bitmap? = withContext(Dispatchers.IO) {
            if (selImg != null) {
                BitmapUtils.getCachedBitmap(selImg.imagePath, 2048, allowSyncDecode = true)
            } else {
                val cw = projectState.canvasWidth.coerceIn(256, 1600)
                val ch = ((cw.toFloat() * projectState.canvasHeight) / projectState.canvasWidth.coerceAtLeast(1)).roundToInt().coerceIn(256, 1600)
                val snap = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
                val c = android.graphics.Canvas(snap)
                c.scale(cw.toFloat() / projectState.canvasWidth.coerceAtLeast(1), ch.toFloat() / projectState.canvasHeight.coerceAtLeast(1))
                CanvasRenderer.renderProject(c, projectState, maxOf(cw, ch), synchronous = true)
                snap
            }
        }
        if (srcBmp == null || srcBmp.isRecycled) return JSONObject().put("ok", false).put("error", "No image source to upscale")
        val upRes = Tiled4KUpscaler.upscaleTo4K(context, srcBmp, 3840) { _, _ -> }
        val outBmp = upRes.getOrNull() ?: return JSONObject().put("ok", false).put("error", "Upscale failed")
        val outFile = withContext(Dispatchers.IO) {
            File(context.cacheDir, "ai_4k_${System.currentTimeMillis()}.png").also { f ->
                FileOutputStream(f).use { outBmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
            }
        }
        val sc = minOf(1f, 260f / maxOf(outBmp.width, outBmp.height).coerceAtLeast(1))
        generatedUpscaleThumb = Bitmap.createScaledBitmap(outBmp, (outBmp.width * sc).roundToInt().coerceAtLeast(1), (outBmp.height * sc).roundToInt().coerceAtLeast(1), true)
        generatedUpscalePath = outFile.absolutePath
        generatedUpscaleTargetLayerId = selImg?.id
        if (!outBmp.isRecycled) outBmp.recycle()
        return JSONObject().put("ok", true).put("_chipLabel", "✓ Upscaled 4K")
    }

    private suspend fun execExtractPosterBg(args: JSONObject): JSONObject {
        val idx = resolveTargetLayerIndex(args.optString("layerId", ""))
        val img = projectState.layers.getOrNull(idx) as? ImageLayer
            ?: projectState.layers.lastOrNull { it is ImageLayer } as? ImageLayer
            ?: return JSONObject().put("ok", false).put("error", "No poster image layer found")
        val src = withContext(Dispatchers.IO) {
            BitmapUtils.getCachedBitmap(img.imagePath, 1440, allowSyncDecode = true)
        } ?: return JSONObject().put("ok", false).put("error", "Could not decode image")

        val extRes = PosterBgExtractor.extractCleanBackground(context, src)
        val clean = extRes.getOrNull()?.cleanedBg
            ?: return JSONObject().put("ok", false).put("error", "Poster BG extraction failed")
        val saved = BitmapUtils.saveBitmapAsProjectAsset(context, clean)
        if (clean !== src && !clean.isRecycled) clean.recycle()
        if (saved == null) return JSONObject().put("ok", false).put("error", "Failed to save cleaned background")

        projectState = projectState.copy(background = CanvasBackground.Image(saved))
        mutatedCanvas = true
        return JSONObject().put("ok", true).put("_chipLabel", "✓ Extracted Poster BG")
    }

    private fun execListInstalledFonts(args: JSONObject): JSONObject {
        val filter = args.optString("languageFilter", "").trim().lowercase()
        val matched = installedFonts.filter {
            filter.isBlank() ||
                it.languageCategory.lowercase().contains(filter) ||
                it.folderGroup.lowercase().contains(filter) ||
                it.displayName.lowercase().contains(filter)
        }.map { it.displayName }.distinct().take(60)
        return JSONObject()
            .put("ok", true)
            .put("fonts", JSONArray(matched))
            .put("_chipLabel", "Listed ${matched.size} fonts")
    }

    companion object {
        fun buildFunctionDeclarations(): JSONArray = JSONArray().apply {
            put(decl("set_canvas_size", "Resize canvas artboard dimensions in pixels.", obj(
                prop("width", "INTEGER", "Target width in pixels (120..4096)"),
                prop("height", "INTEGER", "Target height in pixels (120..4096)")
            ), listOf("width", "height")))

            put(decl("set_background", "Set solid color or gradient canvas background.", obj(
                prop("colorHex", "STRING", "Hex color like #FFF8E7"),
                prop("gradientStartHex", "STRING", "Optional gradient start hex"),
                prop("gradientEndHex", "STRING", "Optional gradient end hex"),
                prop("gradientAngle", "NUMBER", "Gradient angle degrees")
            ), emptyList()))

            put(decl("add_text_layer", "Add a styled text layer using any installed Malayalam/Arabic/English font.", obj(
                prop("text", "STRING", "Text content"),
                prop("fontName", "STRING", "Exact or partial installed font name (e.g. FKL-Ghanam)"),
                prop("fontSize", "NUMBER", "Font size in canvas pixels"),
                prop("colorHex", "STRING", "Hex color e.g. #FFFFFF"),
                prop("xPercent", "NUMBER", "Horizontal center 0..100"),
                prop("yPercent", "NUMBER", "Vertical center 0..100"),
                prop("align", "STRING", "LEFT, CENTER, RIGHT, or JUSTIFY"),
                prop("bold", "BOOLEAN", "Bold weight"),
                prop("italic", "BOOLEAN", "Italic style"),
                prop("maxWidthPercent", "NUMBER", "Max text box width percent 12..98"),
                prop("shadowColorHex", "STRING", "Optional drop shadow hex color"),
                prop("strokeColorHex", "STRING", "Optional outline stroke hex color"),
                prop("strokeWidth", "NUMBER", "Outline width")
            ), listOf("text")))

            put(decl("update_layer", "Modify an existing layer's text, font, size, color, 3D material, position, scale, rotation, opacity, or linkUrl.", obj(
                prop("layerId", "STRING", "Layer ID or name; omit for currently selected layer"),
                prop("text", "STRING", "New text"),
                prop("fontName", "STRING", "Installed font name"),
                prop("fontSize", "NUMBER", "Font size"),
                prop("colorHex", "STRING", "Hex color"),
                prop("xPercent", "NUMBER", "Horizontal center 0..100"),
                prop("yPercent", "NUMBER", "Vertical center 0..100"),
                prop("scale", "NUMBER", "Uniform scale multiplier"),
                prop("rotation", "NUMBER", "Rotation in degrees"),
                prop("opacity", "NUMBER", "Opacity 0.0..1.0"),
                prop("visible", "BOOLEAN", "Visibility"),
                prop("align", "STRING", "LEFT, CENTER, RIGHT, JUSTIFY"),
                prop("shadow", "BOOLEAN", "Enable/disable drop shadow"),
                prop("stroke", "BOOLEAN", "Enable/disable stroke outline"),
                prop("material3DName", "STRING", "3D material name like 24K Luxury Gold, Mirror Chrome, Rose Gold"),
                prop("linkUrl", "STRING", "Clickable URL annotation for PDF/Canva link")
            ), emptyList()))

            put(decl("delete_layer", "Delete a layer by ID/name or selected layer.", obj(
                prop("layerId", "STRING", "Layer ID or name")
            ), emptyList()))

            put(decl("duplicate_layer", "Duplicate a layer.", obj(
                prop("layerId", "STRING", "Layer ID or name")
            ), emptyList()))

            put(decl("reorder_layer", "Move layer z-order to front, back, forward, or backward.", obj(
                prop("layerId", "STRING", "Layer ID or name"),
                prop("position", "STRING", "front, back, forward, or backward")
            ), listOf("position")))

            put(decl("align_layer", "Align a layer cleanly on the canvas.", obj(
                prop("layerId", "STRING", "Layer ID or name"),
                prop("horizontal", "STRING", "left, center, right"),
                prop("vertical", "STRING", "top, center, bottom")
            ), emptyList()))

            put(decl("add_shape_layer", "Add a geometric shape / banner / badge layer.", obj(
                prop("shapeType", "STRING", "RECTANGLE, ROUNDED_RECTANGLE, CIRCLE, STAR, HEXAGON, PILL"),
                prop("fillHex", "STRING", "Fill hex color"),
                prop("strokeHex", "STRING", "Stroke hex color"),
                prop("strokeWidth", "NUMBER", "Stroke width"),
                prop("xPercent", "NUMBER", "Center X 0..100"),
                prop("yPercent", "NUMBER", "Center Y 0..100"),
                prop("widthPercent", "NUMBER", "Width percent"),
                prop("heightPercent", "NUMBER", "Height percent"),
                prop("cornerRadius", "NUMBER", "Corner radius px"),
                prop("opacity", "NUMBER", "Opacity 0..1")
            ), listOf("shapeType")))

            put(decl("apply_color_palette", "Restyle canvas background, primary/secondary text, and accent shapes.", obj(
                prop("backgroundHex", "STRING", "Background hex"),
                prop("primaryTextHex", "STRING", "Primary/headline text hex"),
                prop("secondaryTextHex", "STRING", "Secondary/body text hex"),
                prop("accentHex", "STRING", "Accent/shape hex")
            ), emptyList()))

            put(decl("generate_ai_image", "Generate an AI illustration, product photo, or background using Nano Banana.", obj(
                prop("prompt", "STRING", "Detailed visual description"),
                prop("transparentBackground", "BOOLEAN", "Isolate object with transparent cutout"),
                prop("aspectRatio", "STRING", "1:1, 4:5, 16:9, 9:16"),
                prop("resolution", "STRING", "1K, 2K, or 4K"),
                prop("targetRole", "STRING", "layer or background")
            ), listOf("prompt")))

            put(decl("edit_selected_image", "Edit, restyle, or relight the selected image layer using Nano Banana.", obj(
                prop("instruction", "STRING", "Editing instruction")
            ), listOf("instruction")))

            put(decl("remove_layer_background", "Remove background cleanly from an image or logo layer.", obj(
                prop("layerId", "STRING", "Layer ID or name"),
                prop("mode", "STRING", "auto_subject or logo_solid_bg")
            ), emptyList()))

            put(decl("upscale_4k", "Upscale selected image layer or full canvas to crisp 4K.", obj(
                prop("target", "STRING", "selected_layer or canvas")
            ), emptyList()))

            put(decl("extract_poster_background", "Extract clean background from a poster image using OCR + Inpaint.", obj(
                prop("layerId", "STRING", "Poster image layer ID")
            ), emptyList()))

            put(decl("list_installed_fonts", "List available installed Malayalam, Arabic, or English fonts.", obj(
                prop("languageFilter", "STRING", "Optional filter like malayalam, arabic, english, fkl")
            ), emptyList()))
        }

        private fun decl(name: String, desc: String, properties: JSONObject, required: List<String>): JSONObject =
            JSONObject()
                .put("name", name)
                .put("description", desc)
                .put(
                    "parameters",
                    JSONObject()
                        .put("type", "OBJECT")
                        .put("properties", properties)
                        .apply { if (required.isNotEmpty()) put("required", JSONArray(required)) }
                )

        private fun prop(name: String, type: String, desc: String): Pair<String, JSONObject> =
            name to JSONObject().put("type", type).put("description", desc)

        private fun obj(vararg entries: Pair<String, JSONObject>): JSONObject =
            JSONObject().apply { entries.forEach { (k, v) -> put(k, v) } }
    }
}
