package org.lumalab.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.lumalab.app.engine.CanvasRenderer
import org.lumalab.app.engine.TextWrapEngine
import org.lumalab.app.model.BezierLayer
import org.lumalab.app.model.CanvasLayer
import org.lumalab.app.model.ImageLayer
import org.lumalab.app.model.ShadowConfig
import org.lumalab.app.model.ShapeInTextConfig
import org.lumalab.app.model.ShapeLayer
import org.lumalab.app.model.ShapeType
import org.lumalab.app.model.StrokeConfig
import org.lumalab.app.model.TextAlignMode
import org.lumalab.app.model.TextLayer
import org.lumalab.app.model.TextWrapMode
import org.lumalab.app.model.VectorLayer
import org.lumalab.app.model.WrapInShapeType
import org.lumalab.app.model.WrapOutContour
import org.lumalab.app.model.WrapOutSide
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.icons.ProStudioIcons
import org.lumalab.app.ui.theme.PixelLabFlatButton
import kotlin.math.roundToInt

@Composable
fun DualObjectTextWrapPanel(
    layer: CanvasLayer,
    allLayers: List<CanvasLayer>,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateWrapOut: (TextWrapMode?, Float?, Boolean) -> Unit,
    onUpdateShapeType: (ShapeType) -> Unit,
    onUpdateInShapeText: (Boolean, Boolean, (ShapeInTextConfig) -> ShapeInTextConfig) -> Unit,
    onEditInShapeText: () -> Unit,
    onOpenInShapeFontDialog: () -> Unit,
    onAddLinkedFrame: () -> Unit,
    onLinkShapesFlow: (Set<String>) -> Unit,
    onUnlinkFrameFlow: () -> Unit,
    onSelectLayer: (String) -> Unit
) {
    val supportsInShape = layer is ShapeLayer || layer is BezierLayer || layer is ImageLayer
    val curOutMode = when (layer) {
        is ImageLayer -> layer.textWrapMode
        is ShapeLayer -> layer.textWrapMode
        is VectorLayer -> layer.textWrapMode
        is BezierLayer -> layer.textWrapMode
        else -> TextWrapMode.NONE
    }
    val curOutMargin = when (layer) {
        is ImageLayer -> layer.textWrapMargin
        is ShapeLayer -> layer.textWrapMargin
        is VectorLayer -> layer.textWrapMargin
        is BezierLayer -> layer.textWrapMargin
        else -> 16f
    }
    val curInCfg = TextWrapEngine.inShapeTextOf(layer) ?: ShapeInTextConfig()
    val fgid = TextWrapEngine.flowGroupIdOf(layer)
    val chain = remember(allLayers, fgid) {
        if (fgid != null) TextWrapEngine.resolveLinkedChain(allLayers, fgid) else emptyList()
    }
    val masterCfg = remember(chain, curInCfg, layer) {
        if (chain.isNotEmpty()) TextWrapEngine.resolveChainMasterConfig(chain, layer) else curInCfg
    }
    var activeTab by remember(layer.id) {
        mutableIntStateOf(if (supportsInShape && (curInCfg.enabled || fgid != null)) 1 else 0)
    }
    var showLinkPicker by remember(layer.id) { mutableStateOf(false) }
    var pickedIds by remember(layer.id) { mutableStateOf(setOf(layer.id)) }

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if (supportsInShape) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color(0xFF141414))
                    .border(1.dp, Color(0xFF2E2E2E), RoundedCornerShape(7.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    Triple(0, "Out (Wrap Outside)", ProStudioIcons.TextWrapOut),
                    Triple(1, "In (Flow Inside)", ProStudioIcons.TextWrapIn)
                ).forEach { (idx, label, icon) ->
                    val active = activeTab == idx
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (active) Color(0xFF262626) else Color.Transparent)
                            .border(1.dp, if (active) Color(0xFF737373) else Color.Transparent, RoundedCornerShape(5.dp))
                            .clickable { activeTab = idx }
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(icon, label, tint = Color.White, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = label,
                            color = if (active) Color.White else Color(0xFFAAAAAA),
                            fontSize = 10.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (activeTab == 0 || !supportsInShape) {
            Text("Wrap External Text Around Object", color = Color(0xFFCBD5E1), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextWrapMode.entries.forEach { mode ->
                    PixelLabFlatButton(mode.label, curOutMode == mode, icon = ProStudioIcons.TextWrapOut) {
                        onUpdateWrapOut(mode, null, true)
                    }
                }
            }
            if (curOutMode != TextWrapMode.NONE) {
                PixelLabSlider(
                    label = "Wrap Padding / Margin",
                    value = curOutMargin,
                    valueRange = 0f..120f,
                    displayValue = "${curOutMargin.roundToInt()} px",
                    nudgeStep = 2f,
                    resetValue = 16f,
                    onValueChangeFinished = onEndGesture
                ) { m ->
                    onBeginGesture()
                    onUpdateWrapOut(null, m, false)
                }
            }
        } else {
            PixelLabToggleRow("Write / Flow Text Inside Shape", curInCfg.enabled) { en ->
                onUpdateInShapeText(true, true) { it.copy(enabled = en) }
            }

            // Linked Multi-Shape Flow Controls (1 -> 2 -> 3)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelLabFlatButton("Edit Text", true, icon = LumaLabIcons.Edit) {
                    if (!curInCfg.enabled) onUpdateInShapeText(true, true) { it.copy(enabled = true) }
                    onEditInShapeText()
                }
                PixelLabFlatButton("+ Linked Frame", false, icon = LumaLabIcons.Add) {
                    onAddLinkedFrame()
                }
                val otherShapes = allLayers.filter {
                    it.id != layer.id && (it is ShapeLayer || it is BezierLayer || it is ImageLayer)
                }
                if (otherShapes.isNotEmpty()) {
                    PixelLabFlatButton("Link Flow (1->2->3)", showLinkPicker, icon = LumaLabIcons.Link) {
                        pickedIds = if (fgid != null) chain.map { it.id }.toSet() else setOf(layer.id)
                        showLinkPicker = !showLinkPicker
                    }
                }
                if (fgid != null) {
                    PixelLabFlatButton("Unlink", false) { onUnlinkFrameFlow() }
                }
            }

            if (chain.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Flow Chain:", color = Color(0xFF94A3B8), fontSize = 10.sp)
                    chain.forEachIndexed { idx, f ->
                        val isCur = f.id == layer.id
                        PixelLabFlatButton("${idx + 1} · ${f.name.take(10)}", isCur) {
                            onSelectLayer(f.id)
                        }
                    }
                }
            }

            if (showLinkPicker) {
                val linkCandidates = allLayers.filter { it is ShapeLayer || it is BezierLayer || it is ImageLayer }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0xFF141414))
                        .border(1.dp, Color(0xFF333333), RoundedCornerShape(7.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Pick 2+ shapes to link text flow:", color = Color(0xFFCBD5E1), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        linkCandidates.forEach { cand ->
                            val sel = cand.id in pickedIds
                            PixelLabFlatButton(cand.name.take(12), sel) {
                                pickedIds = if (sel && cand.id != layer.id) pickedIds - cand.id else pickedIds + cand.id
                            }
                        }
                    }
                    PixelLabFlatButton("Apply Link Flow (${pickedIds.size} shapes)", pickedIds.size >= 2, Modifier.fillMaxWidth()) {
                        if (pickedIds.size >= 2) {
                            onLinkShapesFlow(pickedIds)
                            showLinkPicker = false
                        }
                    }
                }
            }

            if (layer is ShapeLayer) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    listOf(
                        ShapeType.RECTANGLE,
                        ShapeType.ROUNDED_RECT,
                        ShapeType.CIRCLE,
                        ShapeType.QUARTER_CIRCLE,
                        ShapeType.HEXAGON,
                        ShapeType.ARCH,
                        ShapeType.HEART
                    ).forEach { st ->
                        PixelLabFlatButton(st.displayName, layer.shapeType == st) {
                            onUpdateShapeType(st)
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.weight(1f)) {
                    PixelLabToggleRow("Fill / Show Shape", curInCfg.showShape) { show ->
                        onUpdateInShapeText(true, false) { it.copy(enabled = true, showShape = show) }
                    }
                }
            }

            PixelLabSlider(
                label = "Inner Padding",
                value = curInCfg.innerPadding,
                valueRange = 0f..80f,
                displayValue = "${curInCfg.innerPadding.roundToInt()} px",
                nudgeStep = 2f,
                resetValue = 18f,
                onValueChangeFinished = onEndGesture
            ) { pad ->
                onBeginGesture()
                onUpdateInShapeText(false, false) { it.copy(enabled = true, innerPadding = pad) }
            }

            // Full Text Styling Controls
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelLabFlatButton("Font (Multi)", false, icon = LumaLabIcons.Font) {
                    if (!curInCfg.enabled) onUpdateInShapeText(true, true) { it.copy(enabled = true) }
                    onOpenInShapeFontDialog()
                }
                PixelLabFlatButton("B", masterCfg.isBold) {
                    onUpdateInShapeText(true, true) { it.copy(enabled = true, isBold = !masterCfg.isBold) }
                }
                PixelLabFlatButton("I", masterCfg.isItalic) {
                    onUpdateInShapeText(true, true) { it.copy(enabled = true, isItalic = !masterCfg.isItalic) }
                }
                listOf(
                    TextAlignMode.LEFT to "Left",
                    TextAlignMode.CENTER to "Center",
                    TextAlignMode.RIGHT to "Right",
                    TextAlignMode.JUSTIFY to "Justify"
                ).forEach { (al, lbl) ->
                    PixelLabFlatButton(lbl, masterCfg.alignment == al) {
                        onUpdateInShapeText(true, true) { it.copy(enabled = true, alignment = al) }
                    }
                }
            }

            PixelLabSlider(
                label = "Text Size",
                value = masterCfg.fontSize,
                valueRange = 10f..140f,
                displayValue = "${masterCfg.fontSize.roundToInt()} px",
                nudgeStep = 1f,
                resetValue = 26f,
                onValueChangeFinished = onEndGesture
            ) { fs ->
                onBeginGesture()
                onUpdateInShapeText(false, true) { it.copy(enabled = true, fontSize = fs) }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Color:", color = Color(0xFFCCCCCC), fontSize = 10.sp)
                listOf(
                    0xFFFFFFFF.toInt(),
                    0xFF111111.toInt(),
                    0xFFD4D4D4.toInt(),
                    0xFFF59E0B.toInt(),
                    0xFFEF4444.toInt(),
                    0xFF22C55E.toInt(),
                    0xFF38BDF8.toInt()
                ).forEach { col ->
                    val sel = masterCfg.color == col
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(col))
                            .border(if (sel) 2.dp else 1.dp, if (sel) Color.White else Color(0xFF555555), CircleShape)
                            .clickable {
                                onUpdateInShapeText(true, true) { it.copy(enabled = true, color = col) }
                            }
                    )
                }
            }

            PixelLabSlider(
                label = "Line Spacing",
                value = masterCfg.lineSpacing,
                valueRange = 0.7f..2.5f,
                displayValue = String.format(java.util.Locale.US, "%.2fx", masterCfg.lineSpacing),
                nudgeStep = 0.05f,
                resetValue = 1.18f,
                onValueChangeFinished = onEndGesture
            ) { ls ->
                onBeginGesture()
                onUpdateInShapeText(false, true) { it.copy(enabled = true, lineSpacing = ls) }
            }

            PixelLabSlider(
                label = "Letter Spacing",
                value = masterCfg.letterSpacing * 100f,
                valueRange = -10f..40f,
                displayValue = "${(masterCfg.letterSpacing * 100f).roundToInt()}",
                nudgeStep = 1f,
                resetValue = 0f,
                onValueChangeFinished = onEndGesture
            ) { sp ->
                onBeginGesture()
                onUpdateInShapeText(false, true) { it.copy(enabled = true, letterSpacing = sp / 100f) }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.weight(1f)) {
                    PixelLabToggleRow("Shadow", masterCfg.shadow.enabled) { en ->
                        onUpdateInShapeText(true, true) {
                            it.copy(
                                enabled = true,
                                shadow = if (en) ShadowConfig(enabled = true, blurRadius = 6f, offsetX = 0f, offsetY = 2f, color = 0xCC000000.toInt())
                                else it.shadow.copy(enabled = false)
                            )
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f)) {
                    PixelLabToggleRow("Stroke", masterCfg.stroke.enabled) { en ->
                        onUpdateInShapeText(true, true) {
                            it.copy(
                                enabled = true,
                                stroke = if (en) StrokeConfig(enabled = true, color = 0xFF000000.toInt(), width = 2f)
                                else it.stroke.copy(enabled = false)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TextWrapDrawerContent(
    layer: TextLayer,
    allLayers: List<CanvasLayer>,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateText: (Boolean, (TextLayer) -> TextLayer) -> Unit
) {
    var tab by remember(layer.id) { mutableIntStateOf(if (layer.wrapInEnabled) 1 else 0) }
    val shapeTargets = remember(allLayers) {
        allLayers.filter { (it is ShapeLayer || it is BezierLayer) && it.id != layer.id }
    }

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        // Explicit Mode Selector: Wrap Out vs Wrap In
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xFF141414))
                .border(1.dp, Color(0xFF2E2E2E), RoundedCornerShape(7.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                Triple(0, "Wrap Out", ProStudioIcons.TextWrapOut),
                Triple(1, "Wrap In", ProStudioIcons.TextWrapIn)
            ).forEach { (idx, label, icon) ->
                val active = tab == idx
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (active) Color(0xFF262626) else Color.Transparent)
                        .border(1.dp, if (active) Color(0xFF737373) else Color.Transparent, RoundedCornerShape(5.dp))
                        .clickable { tab = idx }
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(icon, label, tint = Color.White, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = label,
                        color = if (active) Color.White else Color(0xFFAAAAAA),
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        if (tab == 0) {
            PixelLabToggleRow("Wrap Around Objects", layer.wrapOutActive) { en ->
                onUpdateText(true) {
                    it.copy(
                        wrapOutActive = en,
                        textWrapOptIn = if (en) true else it.textWrapOptIn,
                        textWrapMargin = if (en && it.textWrapMargin < 1f) 14f else it.textWrapMargin
                    )
                }
            }
            PixelLabSlider(
                label = "Padding / Margin",
                value = layer.textWrapMargin,
                valueRange = 0f..60f,
                displayValue = "${layer.textWrapMargin.roundToInt()} dp",
                nudgeStep = 2f,
                resetValue = 14f,
                onValueChangeFinished = onEndGesture
            ) { m ->
                onBeginGesture()
                onUpdateText(false) { it.copy(wrapOutActive = true, textWrapOptIn = true, textWrapMargin = m) }
            }

            Text("Wrap Side", color = Color(0xFFCCCCCC), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WrapOutSide.entries.forEach { side ->
                    PixelLabFlatButton(side.label, layer.wrapOutSide == side, Modifier.weight(1f)) {
                        onUpdateText(true) { it.copy(wrapOutActive = true, textWrapOptIn = true, wrapOutSide = side) }
                    }
                }
            }

            Text("Contour Mode", color = Color(0xFFCCCCCC), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WrapOutContour.entries.forEach { c ->
                    PixelLabFlatButton(c.label, layer.wrapOutContour == c, Modifier.weight(1f)) {
                        onUpdateText(true) { it.copy(wrapOutActive = true, textWrapOptIn = true, wrapOutContour = c) }
                    }
                }
            }
        } else {
            PixelLabToggleRow("Wrap Inside Shape", layer.wrapInEnabled) { en ->
                onUpdateText(true) { l ->
                    val nextH = if (en && l.areaHeight <= 0f) maxOf(l.width * 0.85f, CanvasRenderer.measureTextLayerHeight(l)) else l.areaHeight
                    val u = l.copy(wrapInEnabled = en, areaHeight = nextH)
                    u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                }
            }

            Text("Shape Silhouette", color = Color(0xFFCCCCCC), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                WrapInShapeType.entries.forEach { shp ->
                    val ico = when (shp) {
                        WrapInShapeType.CIRCLE, WrapInShapeType.OVAL -> LumaLabIcons.ShapeCircle
                        WrapInShapeType.HEART -> LumaLabIcons.ShapeHeart
                        WrapInShapeType.CUSTOM_LAYER -> LumaLabIcons.VectorPenNodes
                        else -> LumaLabIcons.ShapeRect
                    }
                    PixelLabFlatButton(shp.label, layer.wrapInEnabled && layer.wrapInShape == shp, icon = ico) {
                        onUpdateText(true) { l ->
                            val nextH = if (l.areaHeight <= 0f) maxOf(l.width * 0.85f, CanvasRenderer.measureTextLayerHeight(l)) else l.areaHeight
                            val u = l.copy(wrapInEnabled = true, wrapInShape = shp, areaHeight = nextH)
                            u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                        }
                    }
                }
            }

            if (layer.wrapInShape == WrapInShapeType.CUSTOM_LAYER) {
                Text("Pick Canvas Shape / Bezier", color = Color(0xFFCCCCCC), fontSize = 10.sp)
                if (shapeTargets.isEmpty()) {
                    Text("Add a Shape or Bezier layer on canvas to pick it.", color = Color(0xFF888888), fontSize = 10.sp)
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        shapeTargets.forEach { tgt ->
                            PixelLabFlatButton(tgt.name.take(14), layer.wrapInTargetLayerId == tgt.id) {
                                onUpdateText(true) { it.copy(wrapInEnabled = true, wrapInTargetLayerId = tgt.id) }
                            }
                        }
                    }
                }
            }

            PixelLabSlider(
                label = "Inner Padding",
                value = layer.wrapInPadding,
                valueRange = 0f..80f,
                displayValue = "${layer.wrapInPadding.roundToInt()} dp",
                nudgeStep = 2f,
                resetValue = 16f,
                onValueChangeFinished = onEndGesture
            ) { pad ->
                onBeginGesture()
                onUpdateText(false) { it.copy(wrapInEnabled = true, wrapInPadding = pad) }
            }

            PixelLabToggleRow("Show Shape Border", layer.wrapInShowBorder) { show ->
                onUpdateText(true) { it.copy(wrapInShowBorder = show) }
            }
            if (layer.wrapInShowBorder) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Border:", color = Color(0xFFCCCCCC), fontSize = 10.5.sp)
                    listOf(
                        0xFFFFFFFF.toInt(),
                        0xFFD4D4D4.toInt(),
                        0xFF262626.toInt(),
                        0xFFF59E0B.toInt(),
                        0xFFEF4444.toInt(),
                        0xFF22C55E.toInt()
                    ).forEach { col ->
                        val sel = layer.wrapInBorderColor == col
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(col))
                                .border(if (sel) 2.dp else 1.dp, if (sel) Color.White else Color(0xFF555555), CircleShape)
                                .clickable { onUpdateText(true) { it.copy(wrapInBorderColor = col) } }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TextColumnsDrawerContent(
    layer: TextLayer,
    allLayers: List<CanvasLayer>,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateText: (Boolean, (TextLayer) -> TextLayer) -> Unit,
    onAutoFitFontSize: () -> Unit
) {
    val isOverflowing = remember(layer, allLayers) { TextWrapEngine.isLayerOverflowing(layer.id) }
    val curAreaH = if (layer.areaHeight > 0f) layer.areaHeight else CanvasRenderer.measureTextLayerHeight(layer)

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Magazine Multi-Column & Area Box", color = Color(0xFFE5E5E5), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            if (isOverflowing) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xFF262626))
                        .border(1.dp, Color(0xFFEF4444), RoundedCornerShape(5.dp))
                        .clickable(onClick = onAutoFitFontSize)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("+ Overflow · Auto-Fit", color = Color(0xFFFCA5A5), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Column Count: 1 | 2 | 3 | 4
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Columns", color = Color(0xFFCCCCCC), fontSize = 10.5.sp, modifier = Modifier.padding(end = 4.dp))
            (1..4).forEach { cols ->
                val active = layer.columnCount == cols
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (active) Color(0xFF262626) else Color(0xFF141414))
                        .border(1.dp, if (active) Color.White else Color(0xFF333333), RoundedCornerShape(6.dp))
                        .clickable {
                            onUpdateText(true) { l ->
                                val nextAreaH = if (cols > 1 && l.areaHeight <= 0f) {
                                    maxOf(CanvasRenderer.measureTextLayerHeight(l) / cols * 1.35f, l.fontSize * 3f)
                                } else l.areaHeight
                                val u = l.copy(columnCount = cols, areaHeight = nextAreaH)
                                u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                            }
                        }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("$cols Col", color = Color.White, fontSize = 11.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }

        // Area Frame Width & Fixed Height (plus 1-tap Auto Height reset)
        PixelLabSlider(
            label = "Frame Width",
            value = layer.width,
            valueRange = 120f..1600f,
            displayValue = "${layer.width.roundToInt()} px",
            nudgeStep = 8f,
            onValueChangeFinished = onEndGesture
        ) { nw ->
            onBeginGesture()
            onUpdateText(false) { l ->
                val u = l.copy(width = nw)
                u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                PixelLabSlider(
                    label = if (layer.areaHeight > 0f) "Area Height (Fixed)" else "Area Height (Auto)",
                    value = curAreaH.coerceIn(48f, 1800f),
                    valueRange = 48f..1800f,
                    displayValue = "${curAreaH.roundToInt()} px",
                    nudgeStep = 8f,
                    onValueChangeFinished = onEndGesture
                ) { nh ->
                    onBeginGesture()
                    onUpdateText(false) { l ->
                        l.copy(areaHeight = nh, height = nh)
                    }
                }
            }
            if (layer.areaHeight > 0f) {
                PixelLabFlatButton("Auto", false) {
                    onUpdateText(true) { l ->
                        val u = l.copy(areaHeight = 0f)
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                }
            }
        }

        if (layer.columnCount > 1) {
            PixelLabSlider(
                label = "Gutter / Gap",
                value = layer.columnGap,
                valueRange = 4f..60f,
                displayValue = "${layer.columnGap.roundToInt()} dp",
                nudgeStep = 2f,
                resetValue = 24f,
                onValueChangeFinished = onEndGesture
            ) { g ->
                onBeginGesture()
                onUpdateText(false) { it.copy(columnGap = g) }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.weight(1f)) {
                    PixelLabToggleRow("Divider Line", layer.columnDivider) { en ->
                        onUpdateText(true) { it.copy(columnDivider = en) }
                    }
                }
                Box(modifier = Modifier.weight(1f)) {
                    PixelLabToggleRow("Balance", layer.balanceColumns) { en ->
                        onUpdateText(true) { it.copy(balanceColumns = en) }
                    }
                }
            }
        }
    }
}
