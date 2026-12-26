package org.lumalab.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import kotlinx.coroutines.delay
import org.lumalab.app.engine.CanvasRenderer
import org.lumalab.app.engine.TextWrapEngine
import org.lumalab.app.model.BezierLayer
import org.lumalab.app.model.CanvasLayer
import org.lumalab.app.model.GridConfig
import org.lumalab.app.model.ImageLayer
import org.lumalab.app.model.ShapeInTextConfig
import org.lumalab.app.model.ShapeLayer
import org.lumalab.app.model.ShapeType
import org.lumalab.app.model.StrokePoint
import org.lumalab.app.model.TextLayer
import org.lumalab.app.model.TextVerticalAlign
import org.lumalab.app.model.TextWrapMode
import org.lumalab.app.model.VectorLayer
import org.lumalab.app.model.WrapOutSide
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.icons.ProStudioIcons
import org.lumalab.app.ui.theme.PixelLabFlatButton
import kotlin.math.roundToInt

@Composable
private fun CompactSubTabBar(
    tabs: List<String>,
    selectedIdx: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF141414))
            .border(1.dp, Color(0xFF2E2E2E), RoundedCornerShape(6.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        tabs.forEachIndexed { idx, label ->
            val active = selectedIdx == idx
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (active) Color(0xFF262626) else Color.Transparent)
                    .border(1.dp, if (active) Color(0xFF737373) else Color.Transparent, RoundedCornerShape(4.dp))
                    .clickable { onSelect(idx) }
                    .padding(vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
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

@Composable
private fun LinkedSliderWithSideChips(
    label: String,
    sideLabels: List<String>,
    values: FloatArray,
    valueRange: ClosedFloatingPointRange<Float>,
    unitSuffix: String,
    resetValue: Float,
    isLinked: Boolean,
    onToggleLink: () -> Unit,
    selectedSide: Int,
    onSelectSide: (Int) -> Unit,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateValues: (FloatArray, Boolean) -> Unit
) {
    val activeVal = if (isLinked) values[0] else values[selectedSide.coerceIn(0, values.lastIndex)]
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                PixelLabSlider(
                    label = if (isLinked) label else "$label (${sideLabels[selectedSide.coerceIn(0, sideLabels.lastIndex)]})",
                    value = activeVal.coerceIn(valueRange.start, valueRange.endInclusive),
                    valueRange = valueRange,
                    displayValue = "${activeVal.roundToInt()} $unitSuffix",
                    nudgeStep = 1f,
                    resetValue = resetValue,
                    onValueChangeFinished = onEndGesture
                ) { v ->
                    onBeginGesture()
                    val next = values.copyOf()
                    if (isLinked) {
                        for (i in next.indices) next[i] = v
                    } else {
                        next[selectedSide.coerceIn(0, next.lastIndex)] = v
                    }
                    onUpdateValues(next, false)
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isLinked) Color(0xFF262626) else Color(0xFF141414))
                    .border(1.dp, if (isLinked) Color.White else Color(0xFF3A3A3A), RoundedCornerShape(6.dp))
                    .clickable(onClick = onToggleLink)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(if (isLinked) "🔗" else "🔓", fontSize = 12.sp)
            }
        }
        if (!isLinked) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                sideLabels.forEachIndexed { idx, sLbl ->
                    val active = selectedSide == idx
                    PixelLabFlatButton(
                        "$sLbl:${values[idx].roundToInt()}",
                        active,
                        Modifier.weight(1f)
                    ) {
                        onSelectSide(idx)
                    }
                }
            }
        }
    }
}

/**
 * Elements (⬡) -> Text Wrap (compact <= 30% height, 1-slider + 🔗 lock):
 * - Style: None | Jump | Square | Tight | Inside | Edge
 * - Wrap To: Both Sides | Largest
 * - Distance: 1 slider (0-60px) + 🔗 (L/R/T/B)
 */
@Composable
fun DualObjectTextWrapPanel(
    layer: CanvasLayer,
    allLayers: List<CanvasLayer>,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateWrapOut: (TextWrapMode?, Float?, Boolean) -> Unit,
    onUpdateWrapAdvanced: (FloatArray?, WrapOutSide?, List<StrokePoint>?, Boolean) -> Unit = { _, _, _, _ -> },
    onUpdateShapeType: (ShapeType) -> Unit,
    onUpdateInShapeText: (Boolean, Boolean, (ShapeInTextConfig) -> ShapeInTextConfig) -> Unit,
    onEditInShapeText: () -> Unit,
    onOpenInShapeFontDialog: () -> Unit,
    onAddLinkedFrame: () -> Unit,
    onLinkShapesFlow: (Set<String>) -> Unit,
    onUnlinkFrameFlow: () -> Unit,
    onSelectLayer: (String) -> Unit
) {
    val curInCfg = TextWrapEngine.inShapeTextOf(layer) ?: ShapeInTextConfig()
    val rawOutMode = when (layer) {
        is ImageLayer -> layer.textWrapMode
        is ShapeLayer -> layer.textWrapMode
        is VectorLayer -> layer.textWrapMode
        is BezierLayer -> layer.textWrapMode
        else -> TextWrapMode.NONE
    }
    val curMode = if (curInCfg.enabled && rawOutMode == TextWrapMode.NONE) TextWrapMode.INSIDE else rawOutMode
    val curWrapTo = when (layer) {
        is ImageLayer -> layer.textWrapSide
        is ShapeLayer -> layer.textWrapSide
        is VectorLayer -> layer.textWrapSide
        is BezierLayer -> layer.textWrapSide
        else -> WrapOutSide.BOTH
    }
    val effM = remember(layer) { TextWrapEngine.effectiveMargins(layer) }
    var isLinked by remember(layer.id) {
        mutableStateOf(
            effM[0].roundToInt() == effM[1].roundToInt() &&
                effM[0].roundToInt() == effM[2].roundToInt() &&
                effM[0].roundToInt() == effM[3].roundToInt()
        )
    }
    var selectedSide by remember(layer.id) { mutableIntStateOf(0) } // 0=L, 1=R, 2=T, 3=B
    val fgid = TextWrapEngine.flowGroupIdOf(layer)
    val chain = remember(allLayers, fgid) {
        if (fgid != null) TextWrapEngine.resolveLinkedChain(allLayers, fgid) else emptyList()
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Style: None | Jump | Square | Tight | Inside | Edge
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            TextWrapMode.entries.forEach { mode ->
                val isInside = mode == TextWrapMode.INSIDE
                val active = if (isInside) curInCfg.enabled || curMode == TextWrapMode.INSIDE else (curMode == mode && !curInCfg.enabled)
                PixelLabFlatButton(mode.label, active) {
                    if (isInside) {
                        onUpdateWrapOut(TextWrapMode.INSIDE, null, false)
                        onUpdateInShapeText(true, true) { it.copy(enabled = true, showShape = false) }
                    } else {
                        if (curInCfg.enabled) {
                            onUpdateInShapeText(false, true) { it.copy(enabled = false) }
                        }
                        if (mode == TextWrapMode.EDGE) {
                            val hasPts = when (layer) {
                                is ImageLayer -> layer.textWrapEdgePoints.size >= 3
                                is ShapeLayer -> layer.textWrapEdgePoints.size >= 3
                                is VectorLayer -> layer.textWrapEdgePoints.size >= 3
                                is BezierLayer -> layer.textWrapEdgePoints.size >= 3
                                else -> false
                            }
                            if (!hasPts) {
                                onUpdateWrapAdvanced(null, null, TextWrapEngine.defaultEdgePoints(), false)
                            }
                        }
                        onUpdateWrapOut(mode, null, true)
                    }
                }
            }
        }

        if (curMode == TextWrapMode.INSIDE || curInCfg.enabled) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelLabFlatButton("Edit Text", true, icon = LumaLabIcons.Edit) {
                    if (!curInCfg.enabled) onUpdateInShapeText(true, true) { it.copy(enabled = true, showShape = false) }
                    onEditInShapeText()
                }
                PixelLabFlatButton("+ Link Box", false, icon = LumaLabIcons.Add) { onAddLinkedFrame() }
                if (fgid != null) {
                    PixelLabFlatButton("Unlink", false) { onUnlinkFrameFlow() }
                }
                PixelLabFlatButton(if (curInCfg.showShape) "Fill: On" else "Fill: Transp", curInCfg.showShape) {
                    onUpdateInShapeText(true, false) { it.copy(enabled = true, showShape = !it.showShape) }
                }
            }
            if (chain.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    chain.forEachIndexed { idx, f ->
                        PixelLabFlatButton("${idx + 1} · ${f.name.take(8)}", f.id == layer.id) { onSelectLayer(f.id) }
                    }
                }
            }
            PixelLabSlider(
                label = "Inner Inset",
                value = curInCfg.innerPadding,
                valueRange = 0f..60f,
                displayValue = "${curInCfg.innerPadding.roundToInt()} px",
                nudgeStep = 2f,
                resetValue = 18f,
                onValueChangeFinished = onEndGesture
            ) { pad ->
                onBeginGesture()
                onUpdateInShapeText(false, false) { it.copy(enabled = true, innerPadding = pad) }
            }
        } else if (curMode != TextWrapMode.NONE) {
            // Wrap To: Both Sides | Largest
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Wrap To:", color = Color(0xFFAAAAAA), fontSize = 10.sp)
                listOf(WrapOutSide.BOTH, WrapOutSide.LARGEST).forEach { side ->
                    PixelLabFlatButton(side.label, curWrapTo == side, Modifier.weight(1f)) {
                        onUpdateWrapAdvanced(null, side, null, true)
                    }
                }
                if (curMode == TextWrapMode.EDGE) {
                    PixelLabFlatButton("Reset Edge", false) {
                        onUpdateWrapAdvanced(null, null, TextWrapEngine.defaultEdgePoints(), true)
                    }
                }
            }

            // Distance: 1 slider (-20..60px) + 🔗 (L/R/T/B)
            LinkedSliderWithSideChips(
                label = "Distance",
                sideLabels = listOf("L", "R", "T", "B"),
                values = effM,
                valueRange = -20f..60f,
                unitSuffix = "px",
                resetValue = 16f,
                isLinked = isLinked,
                onToggleLink = { isLinked = !isLinked },
                selectedSide = selectedSide,
                onSelectSide = { selectedSide = it },
                onBeginGesture = onBeginGesture,
                onEndGesture = onEndGesture
            ) { nextArr, rec ->
                onUpdateWrapAdvanced(nextArr, null, null, rec)
            }
        }
    }
}

/**
 * Text (A) -> Text Wrap (clean Wrap Around Objects only; broken Wrap In / Shape Silhouette removed).
 */
@Composable
fun TextWrapDrawerContent(
    layer: TextLayer,
    allLayers: List<CanvasLayer>,
    onEditText: () -> Unit = {},
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateText: (Boolean, (TextLayer) -> TextLayer) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
            label = "Distance",
            value = layer.textWrapMargin.coerceIn(0f, 60f),
            valueRange = 0f..60f,
            displayValue = "${layer.textWrapMargin.roundToInt()} px",
            nudgeStep = 2f,
            resetValue = 14f,
            onValueChangeFinished = onEndGesture
        ) { m ->
            onBeginGesture()
            onUpdateText(false) { it.copy(wrapOutActive = true, textWrapOptIn = true, textWrapMargin = m) }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(WrapOutSide.BOTH, WrapOutSide.LARGEST).forEach { side ->
                PixelLabFlatButton(side.label, layer.wrapOutSide == side, Modifier.weight(1f)) {
                    onUpdateText(true) { it.copy(wrapOutActive = true, textWrapOptIn = true, wrapOutSide = side) }
                }
            }
        }
    }
}

/**
 * Text (A) -> Columns & Flow (3 compact sub-tabs <= 30% height):
 * 1. Columns: 1..6, Gutter, Balance Columns, Column Rules, Vertical Align (Top|Center|Bottom|Justify)
 * 2. Link & Break: + Link Box, Unlink, Column Break, Box Break
 * 3. Inset & Rules: Inset + 🔗 (T/B/L/R), Ignore Text Wrap, Auto-Size Height
 */
@Composable
fun TextColumnsDrawerContent(
    layer: TextLayer,
    allLayers: List<CanvasLayer>,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateText: (Boolean, (TextLayer) -> TextLayer) -> Unit,
    onAutoFitFontSize: () -> Unit,
    onAddLinkedTextBox: () -> Unit = {},
    onUnlinkTextBox: () -> Unit = {},
    onInsertColumnBreak: () -> Unit = {},
    onInsertBoxBreak: () -> Unit = {},
    onSelectLayer: (String) -> Unit = {}
) {
    var subTab by remember(layer.id) { mutableIntStateOf(0) } // 0=Columns, 1=Link & Break, 2=Inset & Rules
    var insetLinked by remember(layer.id) {
        mutableStateOf(
            layer.paddingTop.roundToInt() == layer.paddingBottom.roundToInt() &&
                layer.paddingTop.roundToInt() == layer.paddingLeft.roundToInt() &&
                layer.paddingTop.roundToInt() == layer.paddingRight.roundToInt()
        )
    }
    var selectedInsetSide by remember(layer.id) { mutableIntStateOf(0) } // 0=T, 1=B, 2=L, 3=R
    val isOverflowing = remember(layer, allLayers) { TextWrapEngine.isLayerOverflowing(layer.id) }
    val chain = remember(allLayers, layer.flowGroupId) {
        layer.flowGroupId?.let { TextWrapEngine.resolveLinkedTextChain(allLayers, it) } ?: emptyList()
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CompactSubTabBar(
            tabs = listOf("Columns", "Link & Break", "Inset & Rules"),
            selectedIdx = subTab,
            onSelect = { subTab = it }
        )

        when (subTab) {
            0 -> {
                var showCustomStepper by remember(layer.id) { mutableStateOf(layer.columnCount > 6) }
                var pendingColumnTarget by remember(layer.id) { mutableStateOf<Int?>(null) }
                LaunchedEffect(pendingColumnTarget) {
                    val cols = pendingColumnTarget ?: return@LaunchedEffect
                    delay(55L)
                    onUpdateText(true) { l ->
                        val nextAreaH = if (cols > 1) 0f else l.areaHeight
                        val u = l.copy(
                            columnCount = cols,
                            areaHeight = nextAreaH,
                            verticalAlignment = TextVerticalAlign.TOP
                        )
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                    pendingColumnTarget = null
                }
                val displayedCols = pendingColumnTarget ?: layer.columnCount

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    (1..6).forEach { cols ->
                        val active = displayedCols == cols
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (active) Color(0xFF262626) else Color(0xFF141414))
                                .border(1.dp, if (active) Color.White else Color(0xFF333333), RoundedCornerShape(5.dp))
                                .clickable {
                                    showCustomStepper = false
                                    pendingColumnTarget = cols
                                }
                                .padding(vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("$cols", color = Color.White, fontSize = 11.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                    val customActive = displayedCols > 6 || showCustomStepper
                    Box(
                        modifier = Modifier
                            .weight(1.1f)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (customActive) Color(0xFF262626) else Color(0xFF141414))
                            .border(1.dp, if (customActive) Color.White else Color(0xFF333333), RoundedCornerShape(5.dp))
                            .clickable {
                                showCustomStepper = !showCustomStepper
                                if (showCustomStepper && displayedCols <= 6) {
                                    pendingColumnTarget = 7
                                }
                            }
                            .padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (displayedCols > 6) "$displayedCols +" else "+",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (showCustomStepper || displayedCols > 6) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF141414))
                            .border(1.dp, Color(0xFF2B2B2B), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Columns (1–20)", color = Color(0xFFCCCCCC), fontSize = 10.5.sp)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0xFF262626))
                                    .border(1.dp, Color(0xFF404040), RoundedCornerShape(5.dp))
                                    .clickable {
                                        val next = (displayedCols - 1).coerceIn(1, 20)
                                        pendingColumnTarget = next
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("−", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = "$displayedCols",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0xFF262626))
                                    .border(1.dp, Color(0xFF404040), RoundedCornerShape(5.dp))
                                    .clickable {
                                        val next = (displayedCols + 1).coerceIn(1, 20)
                                        pendingColumnTarget = next
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("+", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                if (displayedCols > 1) {
                    PixelLabSlider(
                        label = "Gutter",
                        value = layer.columnGap,
                        valueRange = 4f..60f,
                        displayValue = "${layer.columnGap.roundToInt()} px",
                        nudgeStep = 2f,
                        resetValue = 24f,
                        onValueChangeFinished = onEndGesture
                    ) { g ->
                        onBeginGesture()
                        onUpdateText(false) { it.copy(columnGap = g) }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(modifier = Modifier.weight(1f)) {
                            PixelLabToggleRow("Balance", layer.balanceColumns) { en ->
                                onUpdateText(true) { it.copy(balanceColumns = en) }
                            }
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            PixelLabToggleRow("Rules", layer.columnDivider) { en ->
                                onUpdateText(true) { it.copy(columnDivider = en) }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        TextVerticalAlign.TOP to "Top",
                        TextVerticalAlign.MIDDLE to "Center",
                        TextVerticalAlign.BOTTOM to "Bottom",
                        TextVerticalAlign.JUSTIFY_ALL to "Justify"
                    ).forEach { (va, lbl) ->
                        PixelLabFlatButton(lbl, layer.verticalAlignment == va, Modifier.weight(1f)) {
                            onUpdateText(true) { it.copy(verticalAlignment = va) }
                        }
                    }
                }
            }
            1 -> {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PixelLabFlatButton("+ Link Box", false, icon = LumaLabIcons.Add) {
                        onAddLinkedTextBox()
                    }
                    PixelLabFlatButton("Auto-Expand", layer.areaHeight <= 0f) {
                        onUpdateText(true) { l ->
                            if (l.areaHeight <= 0f) {
                                val hNow = CanvasRenderer.measureTextLayerHeight(l)
                                l.copy(areaHeight = hNow, height = hNow, verticalAlignment = TextVerticalAlign.TOP)
                            } else {
                                val u = l.copy(areaHeight = 0f, verticalAlignment = TextVerticalAlign.TOP)
                                u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                            }
                        }
                    }
                    if (!layer.flowGroupId.isNullOrBlank()) {
                        PixelLabFlatButton("Unlink", false) { onUnlinkTextBox() }
                    }
                    PixelLabFlatButton("Col Break", false) { onInsertColumnBreak() }
                    PixelLabFlatButton("Box Break", false) { onInsertBoxBreak() }
                    if (isOverflowing) {
                        PixelLabFlatButton("Auto-Fit", false) { onAutoFitFontSize() }
                    }
                }
                if (chain.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Flow:", color = Color(0xFF94A3B8), fontSize = 10.sp)
                        chain.forEachIndexed { idx, box ->
                            PixelLabFlatButton("${idx + 1} · ${box.name.take(9)}", box.id == layer.id) {
                                onSelectLayer(box.id)
                            }
                        }
                    }
                } else {
                    Text(
                        text = if (isOverflowing) "Text overflows box. Tap + Link Box to flow into another box." else "Tap + Link Box to flow text across boxes (1→2→3).",
                        color = Color(0xFF94A3B8),
                        fontSize = 10.sp
                    )
                }
            }
            else -> {
                val insetArr = floatArrayOf(
                    layer.paddingTop.coerceIn(0f, 60f),
                    layer.paddingBottom.coerceIn(0f, 60f),
                    layer.paddingLeft.coerceIn(0f, 60f),
                    layer.paddingRight.coerceIn(0f, 60f)
                )
                LinkedSliderWithSideChips(
                    label = "Inset",
                    sideLabels = listOf("T", "B", "L", "R"),
                    values = insetArr,
                    valueRange = 0f..60f,
                    unitSuffix = "px",
                    resetValue = 8f,
                    isLinked = insetLinked,
                    onToggleLink = { insetLinked = !insetLinked },
                    selectedSide = selectedInsetSide,
                    onSelectSide = { selectedInsetSide = it },
                    onBeginGesture = onBeginGesture,
                    onEndGesture = onEndGesture
                ) { nextArr, rec ->
                    onUpdateText(rec) { l ->
                        val avgH = (nextArr[2] + nextArr[3]) * 0.5f
                        val avgV = (nextArr[0] + nextArr[1]) * 0.5f
                        val u = l.copy(
                            paddingTop = nextArr[0],
                            paddingBottom = nextArr[1],
                            paddingLeft = nextArr[2],
                            paddingRight = nextArr[3],
                            paddingH = avgH,
                            paddingV = avgV
                        )
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(modifier = Modifier.weight(1f)) {
                        PixelLabToggleRow("Ignore Wrap", layer.ignoreTextWrap) { en ->
                            onUpdateText(true) { it.copy(ignoreTextWrap = en) }
                        }
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        PixelLabToggleRow("Auto-Size H", layer.areaHeight <= 0f) { auto ->
                            onUpdateText(true) { l ->
                                if (auto) {
                                    val u = l.copy(areaHeight = 0f)
                                    u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                                } else {
                                    val hNow = CanvasRenderer.measureTextLayerHeight(l)
                                    l.copy(areaHeight = hNow, height = hNow)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Canvas (❏) / Pages -> Page Layout (3 compact sub-tabs <= 30% height):
 * 1. Spread: Single | Facing Pages, Preview Mode (👁)
 * 2. Margins & Guides: Page Columns (1-6) + Gutter, Margins (5mm + 🔗 T/B/In/Out)
 * 3. Bleed & Slug: Red Bleed (0|3|5mm + 🔗), collapsible Slug (0mm + 🔗)
 */
@Composable
fun PageLayoutDrawerContent(
    gridConfig: GridConfig,
    isPreviewMode: Boolean,
    onTogglePreviewMode: () -> Unit,
    onUpdateGridConfig: ((GridConfig) -> GridConfig) -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) } // 0=Spread, 1=Margins & Guides, 2=Bleed & Slug
    var marginLinked by remember { mutableStateOf(true) }
    var selectedMarginSide by remember { mutableIntStateOf(0) } // 0=T, 1=B, 2=In, 3=Out
    var bleedLinked by remember { mutableStateOf(true) }
    var selectedBleedSide by remember { mutableIntStateOf(0) } // 0=T, 1=B, 2=L, 3=R
    var slugExpanded by remember { mutableStateOf(false) }
    var slugLinked by remember { mutableStateOf(true) }
    var selectedSlugSide by remember { mutableIntStateOf(0) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CompactSubTabBar(
            tabs = listOf("Spread", "Margins & Guides", "Bleed & Slug"),
            selectedIdx = subTab,
            onSelect = { subTab = it }
        )

        when (subTab) {
            0 -> {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PixelLabFlatButton("Single Page", !gridConfig.facingPagesEnabled, Modifier.weight(1f)) {
                        onUpdateGridConfig { it.copy(facingPagesEnabled = false) }
                    }
                    PixelLabFlatButton("Facing Pages", gridConfig.facingPagesEnabled, Modifier.weight(1f)) {
                        onUpdateGridConfig { it.copy(facingPagesEnabled = true) }
                    }
                }
                PixelLabToggleRow("👁 Preview Mode (Hide Guides)", isPreviewMode) {
                    onTogglePreviewMode()
                }
            }
            1 -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Cols:", color = Color(0xFFAAAAAA), fontSize = 10.sp)
                    (1..6).forEach { cols ->
                        PixelLabFlatButton("$cols", gridConfig.pageColumnCount == cols, Modifier.weight(1f)) {
                            onUpdateGridConfig { it.copy(pageColumnCount = cols) }
                        }
                    }
                }
                if (gridConfig.pageColumnCount > 1) {
                    PixelLabSlider(
                        label = "Col Gutter",
                        value = gridConfig.pageColumnGutterPx,
                        valueRange = 4f..80f,
                        displayValue = "${gridConfig.pageColumnGutterPx.roundToInt()} px",
                        nudgeStep = 2f,
                        resetValue = 24f
                    ) { g ->
                        onUpdateGridConfig { it.copy(pageColumnGutterPx = g) }
                    }
                }
                val mVals = floatArrayOf(
                    gridConfig.marginTopMm,
                    gridConfig.marginBottomMm,
                    gridConfig.marginInsideMm,
                    gridConfig.marginOutsideMm
                )
                LinkedSliderWithSideChips(
                    label = "Margins",
                    sideLabels = listOf("T", "B", "In", "Out"),
                    values = mVals,
                    valueRange = 0f..30f,
                    unitSuffix = "mm",
                    resetValue = 5f,
                    isLinked = marginLinked,
                    onToggleLink = { marginLinked = !marginLinked },
                    selectedSide = selectedMarginSide,
                    onSelectSide = { selectedMarginSide = it },
                    onBeginGesture = {},
                    onEndGesture = {}
                ) { nextArr, _ ->
                    onUpdateGridConfig {
                        it.copy(
                            marginTopMm = nextArr[0],
                            marginBottomMm = nextArr[1],
                            marginInsideMm = nextArr[2],
                            marginOutsideMm = nextArr[3]
                        )
                    }
                }
            }
            else -> {
                // Red Bleed (0 | 3 | 5mm + 1 slider + 🔗)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Bleed:", color = Color(0xFFEF4444), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    listOf(0f, 3f, 5f).forEach { mm ->
                        val active = (mm == 0f && !gridConfig.showPrintBleed) ||
                            (mm > 0f && gridConfig.showPrintBleed && gridConfig.bleedTopMm.roundToInt() == mm.roundToInt())
                        PixelLabFlatButton("${mm.roundToInt()}mm", active, Modifier.weight(1f)) {
                            onUpdateGridConfig {
                                it.copy(
                                    showPrintBleed = mm > 0f,
                                    bleedTopMm = mm,
                                    bleedBottomMm = mm,
                                    bleedLeftMm = mm,
                                    bleedRightMm = mm
                                )
                            }
                        }
                    }
                    PixelLabFlatButton(if (slugExpanded) "Slug ▲" else "Slug ▼", slugExpanded) {
                        slugExpanded = !slugExpanded
                    }
                }
                val bVals = floatArrayOf(
                    gridConfig.bleedTopMm,
                    gridConfig.bleedBottomMm,
                    gridConfig.bleedLeftMm,
                    gridConfig.bleedRightMm
                )
                LinkedSliderWithSideChips(
                    label = "Bleed",
                    sideLabels = listOf("T", "B", "L", "R"),
                    values = bVals,
                    valueRange = 0f..15f,
                    unitSuffix = "mm",
                    resetValue = 3f,
                    isLinked = bleedLinked,
                    onToggleLink = { bleedLinked = !bleedLinked },
                    selectedSide = selectedBleedSide,
                    onSelectSide = { selectedBleedSide = it },
                    onBeginGesture = {},
                    onEndGesture = {}
                ) { nextArr, _ ->
                    val anyOn = nextArr.any { it > 0.1f }
                    onUpdateGridConfig {
                        it.copy(
                            showPrintBleed = anyOn,
                            bleedTopMm = nextArr[0],
                            bleedBottomMm = nextArr[1],
                            bleedLeftMm = nextArr[2],
                            bleedRightMm = nextArr[3]
                        )
                    }
                }
                if (slugExpanded) {
                    val sVals = floatArrayOf(
                        gridConfig.slugTopMm,
                        gridConfig.slugBottomMm,
                        gridConfig.slugLeftMm,
                        gridConfig.slugRightMm
                    )
                    LinkedSliderWithSideChips(
                        label = "Slug",
                        sideLabels = listOf("T", "B", "L", "R"),
                        values = sVals,
                        valueRange = 0f..25f,
                        unitSuffix = "mm",
                        resetValue = 0f,
                        isLinked = slugLinked,
                        onToggleLink = { slugLinked = !slugLinked },
                        selectedSide = selectedSlugSide,
                        onSelectSide = { selectedSlugSide = it },
                        onBeginGesture = {},
                        onEndGesture = {}
                    ) { nextArr, _ ->
                        onUpdateGridConfig {
                            it.copy(
                                slugTopMm = nextArr[0],
                                slugBottomMm = nextArr[1],
                                slugLeftMm = nextArr[2],
                                slugRightMm = nextArr[3]
                            )
                        }
                    }
                }
            }
        }
    }
}
