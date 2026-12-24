package org.lumalab.app.ui.components

import androidx.activity.compose.BackHandler
import android.util.LruCache
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.lumalab.app.R
import org.lumalab.app.engine.BitmapUtils
import org.lumalab.app.engine.CanvasRenderer
import org.lumalab.app.model.*
import org.lumalab.app.state.BatchToolMode
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.icons.PixelLabIcon
import org.lumalab.app.ui.theme.FlatHDivider
import org.lumalab.app.ui.theme.FlatVDivider
import org.lumalab.app.ui.theme.LumaColors
import org.lumalab.app.ui.theme.PixelLabDialogBox
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.roundToInt

private object LayerThumbCache {
    private val cache = LruCache<String, ImageBitmap>(400)
    @OptIn(ExperimentalCoroutinesApi::class)
    val decodeDispatcher = Dispatchers.IO.limitedParallelism(3)
    val semaphore = Semaphore(3)
    fun get(key: String): ImageBitmap? = cache.get(key)
    fun put(key: String, bmp: ImageBitmap) {
        cache.put(key, bmp)
    }
}

/**
 * PixelLab-faithful compact slide-out Layer Drawer (~47% screen width so canvas stays clearly visible):
 * - Slim Header: Blend Mode + Opacity slider & clickable numeric pill
 * - Exact PixelLab Layer Rows: 8-dot drag handle (::::), bordered preview card (Text snippet or
 *   checkerboard + thumbnail), right-side Lock (red when locked) + Eye + Edit Pencil, OR smooth
 *   22.dp white-outlined checkbox with red checkmark (#EF4444) in Multi-Select Mode.
 * - Clean Bottom Bar: Multi-Select toggle (☑) in Normal Mode; Exit Multi-Select, Merge [⇄] with
 *   confirmation dialog, and Batch Edit toolbar toggle (opening non-blocking full-canvas dock controls).
 */
@Composable
fun SlideOutLayerDrawer(
    visible: Boolean,
    layers: List<CanvasLayer>,
    selectedLayerId: String?,
    multiSelectedIds: Set<String> = emptySet(),
    isMultiSelectMode: Boolean = false,
    isBatchMenuExpanded: Boolean = false,
    onEnterMultiSelect: () -> Unit = {},
    onExitMultiSelect: () -> Unit = {},
    onToggleBatchMenu: () -> Unit = {},
    onUpdateMultiSelectedIds: (Set<String>) -> Unit = {},
    onOpenBatchTool: (BatchToolMode) -> Unit = {},
    onSelectLayer: (String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onToggleClippingMask: (String) -> Unit,
    onUpdateLayerClipAdjust: (String, Float, Float, Float, Boolean) -> Unit = { _, _, _, _, _ -> },
    onDuplicateLayer: (String) -> Unit,
    onOpenLayerSize: (String) -> Unit,
    onOpenLayerRotate: (String) -> Unit,
    onDeleteLayer: (String) -> Unit,
    onBringToFront: (String) -> Unit,
    onSendToBack: (String) -> Unit,
    onMoveLayerOrder: (fromIndex: Int, toIndex: Int) -> Unit,
    onReorderLayerWithParent: (layerId: String, targetActualIndex: Int, newParentGroupId: String?) -> Unit = { _, _, _ -> },
    onGroupLayers: (Set<String>) -> Unit = {},
    onAddLayersToGroup: (Set<String>, String) -> Unit = { _, _ -> },
    onRemoveFromFolder: (String) -> Unit = {},
    onMergeLayers: (Set<String>) -> Unit,
    onEditInsideGroup: (String) -> Unit = {},
    onBatchDelete: (Set<String>) -> Unit,
    onBatchMove: (Set<String>, Float, Float, Boolean) -> Unit,
    onBatchScale: (Set<String>, Float, Boolean) -> Unit,
    onBatchRotate: (Set<String>, Float, Boolean) -> Unit,
    onBatchAlignRelative: (Set<String>, Float?, Float?) -> Unit,
    onBatchToggleVisibility: (Set<String>) -> Unit,
    onBatchToggleLock: (Set<String>) -> Unit,
    onBatchDuplicate: (Set<String>) -> Unit = {},
    onBatchCopyToClipboard: (Set<String>) -> Unit = {},
    onBatchOpacity: (Set<String>, Float, Boolean) -> Unit = { _, _, _ -> },
    onBeginGesture: () -> Unit = {},
    onEndGesture: () -> Unit = {},
    onCreateGroup: (Set<String>) -> Unit = {},
    onToggleGroupExpanded: (String) -> Unit = {},
    onUngroupLayer: (String) -> Unit = {},
    onRenameLayer: (String, String) -> Unit = { _, _ -> },
    onMoveLayerToGroup: (String, String?) -> Unit = { _, _ -> },
    onUpdateLayerBlendMode: (String, LayerBlendMode) -> Unit = { _, _ -> },
    onUpdateLayerOpacity: (String, Float, Boolean) -> Unit = { _, _, _ -> },
    onLinkTextFrames: (Set<String>) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showMergeConfirm by remember { mutableStateOf(false) }
    var showFolderActionDialog by remember { mutableStateOf(false) }
    var showGroupMergePopup by remember { mutableStateOf(false) }
    var showMultiBackConfirm by remember { mutableStateOf(false) }
    var renameTargetLayer by remember { mutableStateOf<CanvasLayer?>(null) }
    var renameLayerText by remember { mutableStateOf("") }
    var showRenameBackConfirm by remember { mutableStateOf(false) }
    var showBlendMenu by remember { mutableStateOf(false) }
    val expandedGroupState = remember { mutableStateMapOf<String, Boolean>() }

    BackHandler(enabled = visible && (isMultiSelectMode || isBatchMenuExpanded)) {
        showMultiBackConfirm = true
    }

    val layerMap = remember(layers) { layers.associateBy { it.id } }
    val validMultiIds by remember(multiSelectedIds, layerMap) {
        derivedStateOf { multiSelectedIds.filter { layerMap.containsKey(it) }.toSet() }
    }
    val layerIndexMap = remember(layers) {
        HashMap<String, Int>(layers.size).apply {
            layers.forEachIndexed { idx, l -> put(l.id, idx) }
        }
    }
    val allGroups = remember(layers) { layers.filterIsInstance<GroupLayer>() }
    val selectedActualIndex = remember(layers, selectedLayerId) {
        layers.indexOfFirst { it.id == selectedLayerId }
    }
    val selectedLayer = remember(layers, selectedLayerId) {
        layers.firstOrNull { it.id == selectedLayerId }
    }

    val expandedSnapshot = expandedGroupState.toMap()
    val displayRows = remember(layers, layerMap, expandedSnapshot) {
        val out = ArrayList<Pair<CanvasLayer, Int>>(layers.size)
        val visited = HashSet<String>(layers.size)
        val childrenByParent = HashMap<String?, MutableList<CanvasLayer>>()
        for (l in layers.asReversed()) {
            val pid = if (l.parentGroupId != null && layerMap.containsKey(l.parentGroupId)) l.parentGroupId else null
            childrenByParent.getOrPut(pid) { ArrayList() }.add(l)
        }
        fun emitChildren(parentId: String?, depth: Int) {
            val children = childrenByParent[parentId] ?: return
            for (child in children) {
                if (!visited.add(child.id)) continue
                out.add(child to depth)
                if (child is GroupLayer && (expandedSnapshot[child.id] ?: child.isExpanded)) {
                    emitChildren(child.id, depth + 1)
                }
            }
        }
        emitChildren(null, 0)
        out
    }

    fun guardSelection(block: (Set<String>) -> Unit) {
        val valid = multiSelectedIds.filter { layerMap.containsKey(it) }.toSet()
        if (valid.isEmpty()) {
            Toast.makeText(context, "You haven't selected anything!", Toast.LENGTH_SHORT).show()
        } else {
            block(valid)
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween(190)),
        exit = slideOutHorizontally(targetOffsetX = { -it }, animationSpec = tween(170)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(0.47f)
                .widthIn(min = 212.dp, max = 276.dp)
                .fillMaxHeight()
                .background(Color(0xF5101012))
                .border(1.dp, Color(0xFF242428))
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                // Slim Header: Layers + Active Blend/Opacity
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF151518))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isMultiSelectMode) "Select (${validMultiIds.size})" else "Layers (${layers.size})",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (isMultiSelectMode) {
                            val hasValidMulti = validMultiIds.isNotEmpty()
                            val allSelected = layers.isNotEmpty() && validMultiIds.size == layers.size
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF222227))
                                        .border(1.dp, Color(0xFF3A3A44), RoundedCornerShape(4.dp))
                                        .clickable(enabled = layers.isNotEmpty()) {
                                            if (allSelected) onUpdateMultiSelectedIds(emptySet())
                                            else onUpdateMultiSelectedIds(layers.map { it.id }.toSet())
                                        }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (allSelected) "Clear" else "All",
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (hasValidMulti) Color(0xFF262626) else Color(0xFF222227))
                                        .border(1.dp, if (hasValidMulti) Color(0xFF737373) else Color(0xFF33333B), RoundedCornerShape(4.dp))
                                        .clickable {
                                            guardSelection { ids -> onBatchCopyToClipboard(ids) }
                                        }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = LumaLabIcons.Copy,
                                        contentDescription = "Copy",
                                        tint = if (hasValidMulti) Color.White else Color(0xFF94A3B8),
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = "Copy",
                                        color = if (hasValidMulti) Color.White else Color(0xFF94A3B8),
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        } else if (selectedLayer != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val canClipSel = selectedActualIndex > 0 && selectedLayer !is GroupLayer
                                if (canClipSel || selectedLayer.isClippedToBelow) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(if (selectedLayer.isClippedToBelow) Color(0xFF262626) else Color(0xFF222227))
                                            .border(
                                                1.dp,
                                                if (selectedLayer.isClippedToBelow) Color(0xFF737373) else Color(0xFF33333B),
                                                RoundedCornerShape(4.dp)
                                            )
                                            .clickable { onToggleClippingMask(selectedLayer.id) }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = LumaLabIcons.ClippingMask,
                                            contentDescription = "Clip Mask",
                                            tint = if (selectedLayer.isClippedToBelow) Color.White else Color(0xFFCBD5E1),
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Text(
                                            text = if (selectedLayer.isClippedToBelow) "Unclip" else "Clip",
                                            color = if (selectedLayer.isClippedToBelow) Color.White else Color(0xFFE2E8F0),
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Box {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF222227))
                                            .border(1.dp, Color(0xFF33333B), RoundedCornerShape(4.dp))
                                            .clickable { showBlendMenu = true }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = selectedLayer.blendMode.label,
                                            color = Color(0xFFE2E8F0),
                                            fontSize = 9.5.sp,
                                            maxLines = 1
                                        )
                                        Icon(LumaLabIcons.ArrowDown, null, tint = Color(0xFF94A3B8), modifier = Modifier.size(10.dp))
                                    }
                                    DropdownMenu(
                                        expanded = showBlendMenu,
                                        onDismissRequest = { showBlendMenu = false },
                                        containerColor = Color(0xFF18181B)
                                    ) {
                                        LayerBlendMode.entries.forEach { bm ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        bm.label,
                                                        color = if (selectedLayer.blendMode == bm) LumaColors.AccentBlue else Color.White,
                                                        fontSize = 12.sp
                                                    )
                                                },
                                                onClick = {
                                                    showBlendMenu = false
                                                    onUpdateLayerBlendMode(selectedLayer.id, bm)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (selectedLayer != null && !isMultiSelectMode) {
                        var showOpacityInput by remember { mutableStateOf(false) }
                        Row(
                            modifier = Modifier.fillMaxWidth().height(20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text("Opacity", color = Color(0xFF94A3B8), fontSize = 9.5.sp)
                            Slider(
                                value = selectedLayer.opacity,
                                onValueChange = { v -> onUpdateLayerOpacity(selectedLayer.id, v, false) },
                                onValueChangeFinished = {
                                    onUpdateLayerOpacity(selectedLayer.id, selectedLayer.opacity, true)
                                },
                                valueRange = 0f..1f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = Color(0xFFE5E5E5),
                                    inactiveTrackColor = Color(0xFF262626)
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(selectedLayer.opacity * 100f).roundToInt()}%",
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFF222227))
                                    .border(0.8.dp, Color(0xFF33333B), RoundedCornerShape(4.dp))
                                    .clickable { showOpacityInput = true }
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        if (selectedLayer.isClippedToBelow) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF1A1A1A))
                                    .border(0.8.dp, Color(0xFF3D3D3D), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 7.dp, vertical = 5.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Clip Mask Pan & Zoom", color = Color(0xFFE5E5E5), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Reset",
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.clickable {
                                            onUpdateLayerClipAdjust(selectedLayer.id, 0f, 0f, 1f, true)
                                        }
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("Zoom", color = Color(0xFF94A3B8), fontSize = 8.5.sp, modifier = Modifier.width(30.dp))
                                    Slider(
                                        value = selectedLayer.clipZoom.coerceIn(0.3f, 3f),
                                        onValueChange = { z -> onUpdateLayerClipAdjust(selectedLayer.id, selectedLayer.clipPanX, selectedLayer.clipPanY, z, false) },
                                        onValueChangeFinished = { onUpdateLayerClipAdjust(selectedLayer.id, selectedLayer.clipPanX, selectedLayer.clipPanY, selectedLayer.clipZoom, true) },
                                        valueRange = 0.3f..3f,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text("${(selectedLayer.clipZoom * 100f).roundToInt()}%", color = Color.White, fontSize = 8.5.sp)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("Pan X", color = Color(0xFF94A3B8), fontSize = 8.5.sp, modifier = Modifier.width(30.dp))
                                    Slider(
                                        value = selectedLayer.clipPanX.coerceIn(-300f, 300f),
                                        onValueChange = { px -> onUpdateLayerClipAdjust(selectedLayer.id, px, selectedLayer.clipPanY, selectedLayer.clipZoom, false) },
                                        onValueChangeFinished = { onUpdateLayerClipAdjust(selectedLayer.id, selectedLayer.clipPanX, selectedLayer.clipPanY, selectedLayer.clipZoom, true) },
                                        valueRange = -300f..300f,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text("${selectedLayer.clipPanX.roundToInt()}", color = Color.White, fontSize = 8.5.sp)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("Pan Y", color = Color(0xFF94A3B8), fontSize = 8.5.sp, modifier = Modifier.width(30.dp))
                                    Slider(
                                        value = selectedLayer.clipPanY.coerceIn(-300f, 300f),
                                        onValueChange = { py -> onUpdateLayerClipAdjust(selectedLayer.id, selectedLayer.clipPanX, py, selectedLayer.clipZoom, false) },
                                        onValueChangeFinished = { onUpdateLayerClipAdjust(selectedLayer.id, selectedLayer.clipPanX, selectedLayer.clipPanY, selectedLayer.clipZoom, true) },
                                        valueRange = -300f..300f,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text("${selectedLayer.clipPanY.roundToInt()}", color = Color.White, fontSize = 8.5.sp)
                                }
                            }
                        }
                        if (showOpacityInput) {
                            NumericValueInputDialog(
                                title = "Layer Opacity (%)",
                                initialValue = selectedLayer.opacity * 100f,
                                minValue = -1_000_000f,
                                maxValue = 1_000_000f,
                                onDismiss = { showOpacityInput = false },
                                onConfirm = { pct ->
                                    showOpacityInput = false
                                    onUpdateLayerOpacity(selectedLayer.id, (pct / 100f).coerceIn(0f, 1f), true)
                                }
                            )
                        }
                    }
                }
                FlatHDivider()

                // Compact PixelLab Layer List
                if (displayRows.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f, fill = true)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No layers yet.", color = LumaColors.TextMuted, fontSize = 12.sp)
                    }
                } else {
                    val rowHeightPx = with(LocalDensity.current) { 52.dp.toPx() }
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f, fill = true)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        items(
                            items = displayRows,
                            key = { it.first.id },
                            contentType = { if (it.first is GroupLayer) "group_row" else "layer_row" }
                        ) { (layer, depth) ->
                            val actualIndex = layerIndexMap[layer.id] ?: 0
                            val isSelected = layer.id == selectedLayerId
                            val isChecked = layer.id in validMultiIds
                            val canClip = actualIndex > 0 && layer !is GroupLayer
                            val effVisible = LayerGroupUtils.isEffectivelyVisible(layer, layerMap)
                            val effLocked = LayerGroupUtils.isEffectivelyLocked(layer, layerMap)
                            val groupChildCount = if (layer is GroupLayer) {
                                layers.count { it.parentGroupId == layer.id }
                            } else 0
                            val isGroupExpanded = if (layer is GroupLayer) {
                                expandedGroupState[layer.id] ?: layer.isExpanded
                            } else false

                            PixelLabLayerRow(
                                layer = layer,
                                allLayers = layers,
                                depth = depth,
                                groupChildCount = groupChildCount,
                                isGroupExpanded = isGroupExpanded,
                                availableGroups = allGroups,
                                canClipToBelow = canClip,
                                isSelected = isSelected,
                                isEffectivelyVisible = effVisible,
                                isEffectivelyLocked = effLocked,
                                multiSelectMode = isMultiSelectMode,
                                isChecked = isChecked,
                                rowHeightPx = rowHeightPx,
                                onToggleCheck = {
                                    val next = if (isChecked) validMultiIds - layer.id else validMultiIds + layer.id
                                    onUpdateMultiSelectedIds(next)
                                },
                                onSelect = { onSelectLayer(layer.id) },
                                onToggleGroupExpanded = {
                                    if (layer is GroupLayer) {
                                        expandedGroupState[layer.id] = !isGroupExpanded
                                        onToggleGroupExpanded(layer.id)
                                    }
                                },
                                onUngroup = { onUngroupLayer(layer.id) },
                                onEditInsideGroup = { onEditInsideGroup(layer.id) },
                                onRemoveFromFolder = { onRemoveFromFolder(layer.id) },
                                onRequestRename = {
                                    renameTargetLayer = layer
                                    renameLayerText = layer.name
                                },
                                onMoveToGroup = { gid -> onMoveLayerToGroup(layer.id, gid) },
                                onToggleVisibility = { onToggleVisibility(layer.id) },
                                onToggleLock = { onToggleLock(layer.id) },
                                onToggleClippingMask = { onToggleClippingMask(layer.id) },
                                onDuplicate = { onDuplicateLayer(layer.id) },
                                onOpenSize = { onOpenLayerSize(layer.id) },
                                onOpenRotate = { onOpenLayerRotate(layer.id) },
                                onDelete = { onDeleteLayer(layer.id) },
                                onToFront = { onBringToFront(layer.id) },
                                onToBack = { onSendToBack(layer.id) },
                                onDragStep = { deltaSteps ->
                                    val displayIdx = displayRows.indexOfFirst { it.first.id == layer.id }
                                    if (displayIdx < 0) return@PixelLabLayerRow
                                    val dir = if (deltaSteps > 0) 1 else -1
                                    val selfAndDescendants = if (layer is GroupLayer) {
                                        LayerGroupUtils.collectDescendantIds(layer.id, layers) + layer.id
                                    } else {
                                        setOf(layer.id)
                                    }
                                    var targetDisplayIdx = (displayIdx + deltaSteps).coerceIn(0, displayRows.lastIndex)
                                    while (targetDisplayIdx in displayRows.indices &&
                                        displayRows[targetDisplayIdx].first.id in selfAndDescendants
                                    ) {
                                        val nextIdx = targetDisplayIdx + dir
                                        if (nextIdx !in displayRows.indices) break
                                        targetDisplayIdx = nextIdx
                                    }
                                    val targetRow = displayRows.getOrNull(targetDisplayIdx)?.first ?: return@PixelLabLayerRow
                                    if (targetRow.id in selfAndDescendants) return@PixelLabLayerRow
                                    val targetActual = layers.indexOfFirst { it.id == targetRow.id }.coerceIn(0, layers.lastIndex)
                                    val newParent = when {
                                        targetRow is GroupLayer && layer !is GroupLayer -> {
                                            if (layer.parentGroupId == targetRow.id && dir < 0) targetRow.parentGroupId
                                            else targetRow.id
                                        }
                                        targetRow is GroupLayer && targetRow.isExpanded && dir > 0 -> targetRow.id
                                        else -> targetRow.parentGroupId
                                    }
                                    if (targetActual != actualIndex || newParent != layer.parentGroupId) {
                                        onReorderLayerWithParent(layer.id, targetActual, newParent)
                                    }
                                }
                            )
                        }
                    }
                }

                FlatHDivider()

                // Upward 3x3 Batch Actions Grid in Multi-Select Mode (no horizontal scrolling)
                AnimatedVisibility(visible = isMultiSelectMode && isBatchMenuExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF141418))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                BatchCompactChip(R.drawable.pl_controls_position, "Position", modifier = Modifier.weight(1f)) {
                                    guardSelection { onOpenBatchTool(BatchToolMode.POSITION) }
                                }
                                BatchCompactChip(R.drawable.pl_controls_relative_position, "Rel Pos", modifier = Modifier.weight(1f)) {
                                    guardSelection { onOpenBatchTool(BatchToolMode.REL_POS) }
                                }
                                BatchCompactChip(R.drawable.pl_controls_rotate, "Rotate", modifier = Modifier.weight(1f)) {
                                    guardSelection { onOpenBatchTool(BatchToolMode.ROTATE) }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                BatchCompactChip(R.drawable.pl_controls_relative_size, "Rel Size", modifier = Modifier.weight(1f)) {
                                    guardSelection { onOpenBatchTool(BatchToolMode.REL_SIZE) }
                                }
                                BatchCompactChip(R.drawable.pl_controls_opacity, "Opacity", modifier = Modifier.weight(1f)) {
                                    guardSelection { onOpenBatchTool(BatchToolMode.OPACITY) }
                                }
                                BatchCompactChip(R.drawable.pl_controls_copy, "Copy", modifier = Modifier.weight(1f)) {
                                    guardSelection { ids -> onBatchCopyToClipboard(ids) }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                BatchCompactChip(R.drawable.pl_visible_24, "Hide/Show", modifier = Modifier.weight(1f)) {
                                    guardSelection { ids -> onBatchToggleVisibility(ids) }
                                }
                                BatchCompactChip(R.drawable.pl_layers_lock, "Lock", modifier = Modifier.weight(1f)) {
                                    guardSelection { ids -> onBatchToggleLock(ids) }
                                }
                                BatchCompactChip(R.drawable.pl_controls_delete, "Delete", tint = Color(0xFFEF4444), modifier = Modifier.weight(1f)) {
                                    guardSelection { ids ->
                                        onBatchDelete(ids)
                                        onExitMultiSelect()
                                    }
                                }
                            }
                            val linkableCount = validMultiIds.count { id ->
                                val l = layerMap[id]
                                l is ShapeLayer || l is BezierLayer || l is ImageLayer
                            }
                            if (linkableCount >= 2) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF262626))
                                        .border(1.dp, Color.White, RoundedCornerShape(6.dp))
                                        .clickable {
                                            guardSelection { ids ->
                                                onLinkTextFrames(ids)
                                                onExitMultiSelect()
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(LumaLabIcons.Link, null, tint = Color.White, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Link Flow (1->2->3)", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        FlatHDivider()
                    }
                }

                // Bottom Bar of Layer Drawer
                if (!isMultiSelectMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .background(Color(0xFF151518))
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // PixelLab Multi-Select Toggle
                        DrawerBottomIconBtn(
                            resId = R.drawable.pl_layers_select_start,
                            desc = "Multi-Select",
                            tint = Color.White,
                            onClick = { onEnterMultiSelect() }
                        )

                        // New Group
                        DrawerBottomVectorBtn(
                            icon = LumaLabIcons.FolderIcon,
                            desc = "New Group",
                            tint = Color(0xFFFBBF24)
                        ) {
                            onCreateGroup(emptySet())
                        }

                        // Clipping Mask
                        val canClipSelected = selectedActualIndex > 0 && selectedLayer != null && selectedLayer !is GroupLayer
                        val isSelectedClipped = selectedLayer?.isClippedToBelow == true
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .alpha(if (canClipSelected) 1f else 0.35f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (isSelectedClipped) Color(0xFF162238) else Color.Transparent)
                                .border(1.dp, if (isSelectedClipped) LumaColors.AccentBlue else Color(0xFF2D2D34), RoundedCornerShape(4.dp))
                                .clickable(enabled = canClipSelected) {
                                    selectedLayer?.let { onToggleClippingMask(it.id) }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = LumaLabIcons.ClippingMask,
                                contentDescription = "Clipping Mask",
                                tint = if (isSelectedClipped) LumaColors.AccentBlue else Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        // Select All shortcut or Quick Delete
                        DrawerBottomIconBtn(
                            resId = R.drawable.pl_controls_delete,
                            desc = "Delete Selected",
                            tint = if (selectedLayer != null) Color(0xFFEF4444) else LumaColors.TextMuted,
                            enabled = selectedLayer != null,
                            onClick = { selectedLayer?.let { onDeleteLayer(it.id) } }
                        )
                    }
                } else {
                    // Stacked Two-Box Color-Coded Group / Merge Popup directly above Select (N) bar
                    val validCount = validMultiIds.size
                    AnimatedVisibility(visible = isMultiSelectMode && showGroupMergePopup) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            // Top Box: Group (Amber/Gold #F59E0B)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF231B0E))
                                    .border(1.1.dp, Color(0xFFF59E0B), RoundedCornerShape(8.dp))
                                    .clickable {
                                        showGroupMergePopup = false
                                        guardSelection { ids ->
                                            val selectedGroups = ids.mapNotNull { layerMap[it] as? GroupLayer }
                                            val otherGroups = allGroups.filter { it.id !in ids }
                                            if (selectedGroups.isEmpty() && otherGroups.isEmpty()) {
                                                onGroupLayers(ids)
                                            } else {
                                                showFolderActionDialog = true
                                            }
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = LumaLabIcons.FolderIcon,
                                    contentDescription = "Group",
                                    tint = Color(0xFFF59E0B),
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Group", color = Color(0xFFFDE68A), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text("Editable folder", color = Color(0xFF94A3B8), fontSize = 9.5.sp, maxLines = 1)
                                }
                            }

                            // Bottom Box: Merge (Cyan #06B6D4)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (validCount >= 2) 1f else 0.45f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0E2026))
                                    .border(1.1.dp, Color(0xFF06B6D4), RoundedCornerShape(8.dp))
                                    .clickable {
                                        showGroupMergePopup = false
                                        when {
                                            validCount == 0 -> Toast.makeText(context, "You haven't selected anything!", Toast.LENGTH_SHORT).show()
                                            validCount == 1 -> Toast.makeText(context, "Select at least 2 layers to merge!", Toast.LENGTH_SHORT).show()
                                            else -> showMergeConfirm = true
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PixelLabIcon(
                                    resId = R.drawable.pl_layers_select_merge,
                                    contentDescription = "Merge",
                                    tint = Color(0xFF22D3EE),
                                    modifier = Modifier.size(17.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Merge", color = Color(0xFF67E8F9), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text("Flatten layers", color = Color(0xFF94A3B8), fontSize = 9.5.sp, maxLines = 1)
                                }
                            }
                        }
                    }

                    // 4-Action Clean Multi-Select Footer: Done | Delete | Group | Batch
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .background(Color(0xFF151518))
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 1. Done / Exit Multi-Select
                        MultiBarCompactBtn(
                            icon = LumaLabIcons.Check,
                            label = "Done",
                            tint = Color.White,
                            modifier = Modifier.weight(1f)
                        ) {
                            showGroupMergePopup = false
                            onExitMultiSelect()
                        }

                        // 2. Delete Selected
                        MultiBarCompactResBtn(
                            resId = R.drawable.pl_controls_delete,
                            label = "Delete",
                            tint = if (validCount >= 1) Color(0xFFEF4444) else LumaColors.TextMuted,
                            enabled = validCount >= 1,
                            modifier = Modifier.weight(1f)
                        ) {
                            showGroupMergePopup = false
                            guardSelection { ids ->
                                onBatchDelete(ids)
                                onExitMultiSelect()
                            }
                        }

                        // 3. Group (opens stacked two-box Group / Merge popup)
                        MultiBarCompactBtn(
                            icon = LumaLabIcons.FolderIcon,
                            label = "Group",
                            tint = if (validCount >= 1) Color(0xFFF59E0B) else LumaColors.TextMuted,
                            activeBg = showGroupMergePopup,
                            enabled = validCount >= 1,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (validCount == 0) {
                                Toast.makeText(context, "You haven't selected anything!", Toast.LENGTH_SHORT).show()
                            } else {
                                showGroupMergePopup = !showGroupMergePopup
                            }
                        }

                        // 4. Batch Edit Toolbar Toggle (manual open only)
                        MultiBarCompactBtn(
                            icon = LumaLabIcons.GridView,
                            label = "Batch",
                            tint = Color.White,
                            activeBg = isBatchMenuExpanded,
                            modifier = Modifier.weight(1f)
                        ) {
                            showGroupMergePopup = false
                            if (validCount == 0) {
                                Toast.makeText(context, "You haven't selected anything!", Toast.LENGTH_SHORT).show()
                            } else {
                                onToggleBatchMenu()
                            }
                        }
                    }
                }
            }
            FlatVDivider()
        }
    }

    if (showFolderActionDialog) {
        val selectedTargets = validMultiIds
        val selectedGroups = selectedTargets.mapNotNull { layerMap[it] as? GroupLayer }
        val otherGroups = allGroups.filter { it.id !in selectedTargets }
        val targetExistingGroups = (selectedGroups + otherGroups).distinctBy { it.id }
        Dialog(
            onDismissRequest = { showFolderActionDialog = false },
            properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF14161D))
                    .border(1.dp, Color(0xFF2D3342), RoundedCornerShape(14.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Folder / Group Box",
                        color = Color.White,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${selectedTargets.size} selected",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.5.sp
                    )
                }

                // If an existing group + other layers are selected, highlight Add to <GroupName> first!
                val primaryTargetGroup = selectedGroups.firstOrNull()?.takeIf { gid ->
                    selectedTargets.any { it != gid.id }
                }
                val addTargets = if (primaryTargetGroup != null) listOf(primaryTargetGroup) + targetExistingGroups.filter { it.id != primaryTargetGroup.id } else targetExistingGroups

                if (addTargets.isNotEmpty() && selectedTargets.any { tid -> addTargets.any { it.id != tid } }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        addTargets.forEach { grp ->
                            val movable = selectedTargets.filter { it != grp.id }.toSet()
                            if (movable.isNotEmpty()) {
                                val childCount = layers.count { it.parentGroupId == grp.id }
                                val grpLabel = grp.name.ifBlank { "Folder ($childCount)" }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (grp.id == primaryTargetGroup?.id) Color(0xFF262626) else Color(0xFF1A1A1A))
                                        .border(
                                            1.dp,
                                            if (grp.id == primaryTargetGroup?.id) Color.White else Color(0xFF3D3D3D),
                                            RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            showFolderActionDialog = false
                                            expandedGroupState[grp.id] = true
                                            onAddLayersToGroup(movable, grp.id)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = LumaLabIcons.FolderOpen,
                                        contentDescription = "Add to Folder",
                                        tint = Color(0xFFFBBF24),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Add to \"$grpLabel\"",
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Move ${movable.size} item(s) into this folder (keeps exact position)",
                                            color = Color(0xFF94A3B8),
                                            fontSize = 10.5.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Create New Folder option
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF262626))
                        .border(1.2.dp, Color(0xFF737373), RoundedCornerShape(10.dp))
                        .clickable {
                            showFolderActionDialog = false
                            onGroupLayers(selectedTargets)
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = LumaLabIcons.FolderIcon,
                        contentDescription = "Create New Folder",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Create New Folder",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Wrap ${selectedTargets.size} item(s) into a new editable Folder Box",
                            color = Color(0xFFCBD5E1),
                            fontSize = 10.5.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { showFolderActionDialog = false }) {
                        Text("Cancel", color = Color(0xFF94A3B8), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    if (showMergeConfirm) {
        val selectedTargets = validMultiIds
        Dialog(
            onDismissRequest = { showMergeConfirm = false },
            properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF14161D))
                    .border(1.dp, Color(0xFF2D3342), RoundedCornerShape(14.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Merge (Flatten) Layers?",
                        color = Color.White,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${selectedTargets.size} layers",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Text(
                    text = "This permanently combines the selected layers into one flat image layer. Use the Folder button instead if you want to keep layers editable.",
                    color = Color(0xFFCBD5E1),
                    fontSize = 12.sp,
                    lineHeight = 16.5.sp
                )

                // Merge (Flatten) Confirm Card
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF251A1C))
                        .border(1.2.dp, Color(0xFFEF4444), RoundedCornerShape(10.dp))
                        .clickable {
                            showMergeConfirm = false
                            onExitMultiSelect()
                            if (selectedTargets.size >= 2) {
                                onMergeLayers(selectedTargets)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x33EF4444)),
                        contentAlignment = Alignment.Center
                    ) {
                        PixelLabIcon(
                            resId = R.drawable.pl_layers_select_merge,
                            contentDescription = "Merge",
                            tint = Color(0xFFFCA5A5),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Merge (Flatten)",
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Flatten ${selectedTargets.size} layers into a single bitmap.",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            lineHeight = 14.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { showMergeConfirm = false }) {
                        Text("Cancel", color = Color(0xFF94A3B8), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    renameTargetLayer?.let { target ->
        Dialog(
            onDismissRequest = { showRenameBackConfirm = true },
            properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false)
        ) {
            PixelLabDialogBox {
                Text(
                    text = if (target is GroupLayer) "Rename Group" else "Rename Layer",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(12.dp)
                )
                FlatHDivider()
                BasicTextField(
                    value = renameLayerText,
                    onValueChange = { renameLayerText = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                    cursorBrush = SolidColor(LumaColors.AccentBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                        .background(Color(0xFF1A1A1A))
                        .border(1.dp, LumaColors.Divider)
                        .padding(10.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        "CANCEL",
                        color = LumaColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { renameTargetLayer = null }.padding(8.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "OK",
                        color = LumaColors.AccentBlue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            val next = renameLayerText.trim()
                            renameTargetLayer = null
                            if (next.isNotBlank()) onRenameLayer(target.id, next)
                        }.padding(8.dp)
                    )
                }
            }
        }
    }

    if (showMultiBackConfirm) {
        BackConfirmAlertDialog(
            onDismissCancel = { showMultiBackConfirm = false },
            onConfirmBack = {
                showMultiBackConfirm = false
                onExitMultiSelect()
            }
        )
    }

    if (showRenameBackConfirm) {
        BackConfirmAlertDialog(
            onDismissCancel = { showRenameBackConfirm = false },
            onConfirmBack = {
                showRenameBackConfirm = false
                renameTargetLayer = null
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PixelLabLayerRow(
    layer: CanvasLayer,
    allLayers: List<CanvasLayer>,
    depth: Int,
    groupChildCount: Int,
    isGroupExpanded: Boolean,
    availableGroups: List<GroupLayer>,
    canClipToBelow: Boolean,
    isSelected: Boolean,
    isEffectivelyVisible: Boolean,
    isEffectivelyLocked: Boolean,
    multiSelectMode: Boolean,
    isChecked: Boolean,
    rowHeightPx: Float,
    onToggleCheck: () -> Unit,
    onSelect: () -> Unit,
    onToggleGroupExpanded: () -> Unit,
    onUngroup: () -> Unit,
    onEditInsideGroup: () -> Unit,
    onRemoveFromFolder: () -> Unit,
    onRequestRename: () -> Unit,
    onMoveToGroup: (String?) -> Unit,
    onToggleVisibility: () -> Unit,
    onToggleLock: () -> Unit,
    onToggleClippingMask: () -> Unit,
    onDuplicate: () -> Unit,
    onOpenSize: () -> Unit,
    onOpenRotate: () -> Unit,
    onDelete: () -> Unit,
    onToFront: () -> Unit,
    onToBack: () -> Unit,
    onDragStep: (Int) -> Unit
) {
    val groupDescKey = remember(layer, allLayers) {
        if (layer is GroupLayer) {
            val descIds = LayerGroupUtils.collectDescendantIds(layer.id, allLayers)
            allLayers.filter { it.id in descIds }.joinToString("|") {
                "${it.id}:${it.isVisible}:${it.opacity}:${it.x.toInt()}:${it.y.toInt()}:${it.scaleX}:${it.scaleY}:${it.rotation}"
            }
        } else ""
    }
    val thumbKey = remember(layer, groupDescKey) {
        when (layer) {
            is ImageLayer -> "img_${layer.id}_${layer.imagePath}_${layer.cropRect.hashCode()}_${layer.colorOverlay}_${layer.adjustments.hashCode()}_${layer.psFilter.hashCode()}_${layer.eraseColorEnabled}"
            is TextLayer -> "txt_${layer.id}_${layer.text.hashCode()}_${layer.fontKey}_${layer.color}_${layer.gradient?.hashCode()}_${layer.isBold}_${layer.isItalic}"
            is ShapeLayer -> "shp_${layer.id}_${layer.shapeType}_${layer.fillColor}_${layer.fillGradient?.hashCode()}_${layer.texturePath}_${layer.cornerRadius}"
            is VectorLayer -> "vec_${layer.id}_${layer.paths.size}_${layer.fillColorOverride}"
            is DrawingLayer -> "drw_${layer.id}_${layer.strokes.size}"
            is BezierLayer -> "bez_${layer.id}_${layer.nodes.size}_${layer.fillColor}_${layer.pathText}"
            is ArrowLayer -> "arr_${layer.id}_${layer.headStyle}_${layer.tailStyle}_${layer.fillColor}"
            is GroupLayer -> "grp_${layer.id}_${groupDescKey.hashCode()}"
        }
    }
    val thumbBitmap by produceState<ImageBitmap?>(
        initialValue = if (layer is TextLayer) null else LayerThumbCache.get(thumbKey),
        key1 = thumbKey
    ) {
        if (layer is TextLayer) {
            value = null
            return@produceState
        }
        if (layer is GroupLayer && groupChildCount == 0 && LayerGroupUtils.collectDescendantIds(layer.id, allLayers).isEmpty()) {
            value = null
            return@produceState
        }
        val cached = LayerThumbCache.get(thumbKey)
        if (cached != null) {
            value = cached
        } else {
            val rendered = LayerThumbCache.semaphore.withPermit {
                coroutineContext.ensureActive()
                LayerThumbCache.get(thumbKey)?.let { return@withPermit it }
                withContext(LayerThumbCache.decodeDispatcher) {
                    coroutineContext.ensureActive()
                    if (layer is GroupLayer) {
                        return@withContext runCatching {
                            CanvasRenderer.renderGroupThumbnail(layer, allLayers, 72).asImageBitmap()
                        }.getOrNull()
                    }
                    if (layer is ImageLayer && layer.colorOverlay == null && layer.colorOverlayGradient == null &&
                        layer.adjustments.isIdentity() && !layer.psFilter.isActive() && !layer.eraseColorEnabled &&
                        layer.cropRect.left <= 0.01f && layer.cropRect.top <= 0.01f && layer.cropRect.right >= 0.99f && layer.cropRect.bottom >= 0.99f
                    ) {
                        val fast = BitmapUtils.decodeFileSafe(layer.imagePath, 72)
                            ?: if (layer.imagePath.startsWith(BitmapUtils.ASSET_PREFIX)) BitmapUtils.decodeAssetSafe(layer.imagePath.removePrefix(BitmapUtils.ASSET_PREFIX), 72) else null
                        if (fast != null && !fast.isRecycled) return@withContext fast.asImageBitmap()
                    }
                    runCatching { CanvasRenderer.renderLayerThumbnail(layer, 72).asImageBitmap() }.getOrNull()
                }
            }
            if (rendered != null) LayerThumbCache.put(thumbKey, rendered)
            value = rendered
        }
    }
    val currentOnDragStep by rememberUpdatedState(onDragStep)
    var dragAccum by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var showContextMenu by remember { mutableStateOf(false) }

    val rowBg = when {
        isDragging -> Color(0xFF282024)
        multiSelectMode && isChecked -> Color(0xFF152942)
        isSelected -> Color(0xFF1D283A)
        layer is GroupLayer -> Color(0xFF161A23)
        else -> Color(0xFF121215)
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .background(if (multiSelectMode && isChecked) Color(0xFF262626) else rowBg)
                .border(
                    width = if (multiSelectMode && isChecked) 1.dp else 0.5.dp,
                    color = if (multiSelectMode && isChecked) Color(0xFF737373) else Color(0xFF222228)
                )
                .combinedClickable(
                    onClick = {
                        if (multiSelectMode) onToggleCheck()
                        else onSelect()
                    },
                    onLongClick = { showContextMenu = true }
                )
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: 8-dot (2x4) PixelLab drag-to-reorder handle
            Box(
                modifier = Modifier
                    .width(22.dp)
                    .fillMaxHeight()
                    .pointerInput(layer.id) {
                        detectVerticalDragGestures(
                            onDragStart = { dragAccum = 0f; isDragging = true },
                            onDragEnd = { dragAccum = 0f; isDragging = false },
                            onDragCancel = { dragAccum = 0f; isDragging = false },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                dragAccum += dragAmount
                                val steps = (dragAccum / (rowHeightPx * 0.65f)).roundToInt()
                                if (steps != 0) {
                                    dragAccum -= steps * (rowHeightPx * 0.65f)
                                    currentOnDragStep(steps)
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(width = 8.dp, height = 22.dp)) {
                    val r = 1.15.dp.toPx()
                    val x1 = size.width * 0.25f
                    val x2 = size.width * 0.75f
                    val dotColor = if (isDragging) Color.White else Color(0xFF7A808D)
                    for (row in 0 until 4) {
                        val cy = size.height * (0.14f + row * 0.24f)
                        drawCircle(dotColor, r, Offset(x1, cy))
                        drawCircle(dotColor, r, Offset(x2, cy))
                    }
                }
            }

            if (depth > 0) {
                Row(
                    modifier = Modifier.padding(end = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    repeat(depth) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(34.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(Color(0xFF737373))
                        )
                    }
                }
            }

            if (layer.isClippedToBelow) {
                Icon(
                    imageVector = LumaLabIcons.ClippingMask,
                    contentDescription = "Clipped to below",
                    tint = Color.White,
                    modifier = Modifier
                        .padding(start = 2.dp, end = 4.dp)
                        .size(13.dp)
                )
            }

            // Middle: Dark bordered preview card (Folder Box OR Text snippet OR checkerboard + thumbnail)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (layer is GroupLayer) Color(0xFF1F1F1F) else Color(0xFF1A1B1F))
                    .border(
                        width = if (isSelected || layer is GroupLayer) 1.2.dp else 1.dp,
                        color = when {
                            isSelected -> Color.White
                            layer is GroupLayer -> Color(0xFF4D4D4D)
                            else -> Color(0xFF30323A)
                        },
                        shape = RoundedCornerShape(4.dp)
                    )
                    .clipToBounds()
                    .alpha(if (isEffectivelyVisible) 1f else 0.38f)
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                when (layer) {
                    is GroupLayer -> {
                        val grpThumb = thumbBitmap
                        val displayName = layer.name.takeIf { it.isNotBlank() } ?: "Folder ($groupChildCount)"
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFF262626))
                                    .clickable { onToggleGroupExpanded() },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isGroupExpanded) "▾" else "▸",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFF141414))
                                    .border(0.8.dp, Color(0xFF3D3D3D), RoundedCornerShape(4.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (grpThumb != null) {
                                    Image(
                                        bitmap = grpThumb,
                                        contentDescription = displayName,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().padding(2.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .clip(RoundedCornerShape(topStart = 4.dp))
                                            .background(Color(0xDD0F172A))
                                            .padding(2.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isGroupExpanded) LumaLabIcons.FolderOpen else LumaLabIcons.FolderIcon,
                                            contentDescription = "Folder",
                                            tint = Color(0xFFFBBF24),
                                            modifier = Modifier.size(10.dp)
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = if (isGroupExpanded) LumaLabIcons.FolderOpen else LumaLabIcons.FolderIcon,
                                        contentDescription = "Folder",
                                        tint = Color(0xFFFBBF24),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayName,
                                    color = Color.White,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$groupChildCount item${if (groupChildCount == 1) "" else "s"}",
                                    color = Color(0xFFD4D4D4),
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                            if (!multiSelectMode) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF252833))
                                        .clickable { onUngroup() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = LumaLabIcons.UngroupWorkspaces,
                                        contentDescription = "Ungroup",
                                        tint = Color(0xFFFBBF24),
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }
                    is TextLayer -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (layer.isClippedToBelow) {
                                Icon(
                                    imageVector = LumaLabIcons.ClippingMask,
                                    contentDescription = "Clipped",
                                    tint = LumaColors.AccentBlue,
                                    modifier = Modifier.padding(end = 3.dp).size(11.dp)
                                )
                            }
                            Text(
                                text = layer.text.replace('\n', ' ').trim().ifBlank { layer.name },
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = if (layer.isBold) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    else -> {
                        Canvas(modifier = Modifier.matchParentSize()) {
                            val cell = 6.dp.toPx()
                            val cols = ((size.width / cell).toInt() + 1).coerceAtLeast(1)
                            val rows = ((size.height / cell).toInt() + 1).coerceAtLeast(1)
                            for (r in 0 until rows) {
                                for (c in 0 until cols) {
                                    if ((r + c) and 1 == 0) {
                                        drawRect(
                                            color = Color(0xFF23252C),
                                            topLeft = Offset(c * cell, r * cell),
                                            size = Size(cell, cell)
                                        )
                                    }
                                }
                            }
                        }
                        val tb = thumbBitmap
                        if (tb != null) {
                            Image(
                                bitmap = tb,
                                contentDescription = layer.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(2.dp)
                            )
                        } else {
                            Text(
                                text = layer.name,
                                color = Color(0xFFD6DAE2),
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                    }
                }
                if (!layer.linkUrl.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xCC262626))
                            .border(0.6.dp, Color(0xFF737373), RoundedCornerShape(4.dp))
                            .padding(2.dp)
                    ) {
                        Icon(
                            imageVector = LumaLabIcons.Link,
                            contentDescription = "Linked",
                            tint = Color.White,
                            modifier = Modifier.size(9.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            // Right: Normal Mode -> (Remove from Folder if child) + Lock + Eye + Pencil OR Multi-Select -> Bright Blue Checkbox
            if (multiSelectMode) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .fillMaxHeight()
                        .clickable(onClick = onToggleCheck),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (isChecked) Color(0xFF262626) else Color(0xFF141418))
                            .border(
                                width = 1.6.dp,
                                color = if (isChecked) Color.White else Color(0xFF737373),
                                shape = RoundedCornerShape(5.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isChecked) {
                            Icon(
                                imageVector = LumaLabIcons.Check,
                                contentDescription = "Selected",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxHeight(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    if (layer.parentGroupId != null) {
                        Box(
                            modifier = Modifier
                                .width(26.dp)
                                .fillMaxHeight()
                                .clickable(onClick = onRemoveFromFolder),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = LumaLabIcons.EjectFromFolder,
                                contentDescription = "Remove from Folder",
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                    // 1. Lock button (Bright Red #EF4444 when locked)
                    Box(
                        modifier = Modifier
                            .width(26.dp)
                            .fillMaxHeight()
                            .clickable(onClick = onToggleLock),
                        contentAlignment = Alignment.Center
                    ) {
                        PixelLabIcon(
                            resId = R.drawable.pl_layers_lock,
                            contentDescription = "Lock",
                            tint = if (layer.isLocked || isEffectivelyLocked) Color(0xFFEF4444) else Color(0xFFCBD5E1),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    // 2. Visibility Eye
                    Box(
                        modifier = Modifier
                            .width(26.dp)
                            .fillMaxHeight()
                            .clickable(onClick = onToggleVisibility),
                        contentAlignment = Alignment.Center
                    ) {
                        PixelLabIcon(
                            resId = if (layer.isVisible) R.drawable.pl_visible_24 else R.drawable.pl_layers_hide,
                            contentDescription = "Visibility",
                            tint = if (isEffectivelyVisible) Color.White else LumaColors.TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    // 3. Edit (Pencil) -> compact popover menu
                    Box(
                        modifier = Modifier
                            .width(26.dp)
                            .fillMaxHeight()
                            .clickable { showContextMenu = true },
                        contentAlignment = Alignment.Center
                    ) {
                        PixelLabIcon(
                            resId = R.drawable.pl_controls_edit,
                            contentDescription = "Edit Layer",
                            tint = Color(0xFFE2E8F0),
                            modifier = Modifier.size(13.5.dp)
                        )
                    }
                }
            }
        }

        LayerContextMenu(
            expanded = showContextMenu,
            layer = layer,
            availableGroups = availableGroups,
            canClipToBelow = canClipToBelow,
            onDismiss = { showContextMenu = false },
            onRequestRename = onRequestRename,
            onUngroup = onUngroup,
            onEditInsideGroup = onEditInsideGroup,
            onMoveToGroup = onMoveToGroup,
            onDuplicate = onDuplicate,
            onOpenSize = onOpenSize,
            onOpenRotate = onOpenRotate,
            onToFront = onToFront,
            onToBack = onToBack,
            onToggleClippingMask = onToggleClippingMask,
            onDelete = onDelete
        )
    }
}

/**
 * PixelLab-style non-blocking Live Batch Bottom Dock bar (height ~118-136.dp, #000000 background,
 * right vertical divider + large white ✓ confirm button). Keeps 100% of the canvas bright & visible!
 */
@Composable
fun PixelLabBatchBottomBar(
    mode: BatchToolMode,
    layers: List<CanvasLayer>,
    selectedIds: Set<String>,
    onSwitchMode: (BatchToolMode) -> Unit,
    onMove: (dx: Float, dy: Float) -> Unit,
    onScale: (scaleFactor: Float) -> Unit,
    onScaleTotal: ((totalScaleFactor: Float) -> Unit)? = null,
    onRotate: (deltaDeg: Float) -> Unit,
    onAlignElements: (h: Float?, v: Float?) -> Unit = { _, _ -> },
    onAlignRelative: (h: Float?, v: Float?) -> Unit,
    onOpacity: (opacity: Float) -> Unit,
    canUndoStep: Boolean = false,
    onUndoStep: () -> Unit = {},
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val avgOpacity = remember(layers, selectedIds) {
        val sel = layers.filter { it.id in selectedIds && it !is GroupLayer }
        if (sel.isEmpty()) 1f else sel.map { it.opacity }.average().toFloat()
    }
    var moveStep by remember { mutableFloatStateOf(10f) }
    var rotateDeg by remember(mode) { mutableFloatStateOf(0f) }
    var scalePct by remember(mode) { mutableFloatStateOf(100f) }
    var opacityPct by remember(mode) { mutableFloatStateOf((avgOpacity * 100f).coerceIn(0f, 100f)) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black)
            .navigationBarsPadding()
            .animateContentSize()
    ) {
        FlatHDivider()
        // Slim batch tool switcher strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0C0C0E))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                BatchToolMode.POSITION to "Position",
                BatchToolMode.REL_POS to "Rel Pos",
                BatchToolMode.ROTATE to "Rotate",
                BatchToolMode.REL_SIZE to "Rel Size",
                BatchToolMode.OPACITY to "Opacity"
            ).forEach { (tab, lbl) ->
                val active = mode == tab
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (active) Color(0xFF262626) else Color(0xFF1A1B20))
                        .border(1.dp, if (active) Color(0xFF737373) else Color(0xFF2D2F38), RoundedCornerShape(5.dp))
                        .clickable { onSwitchMode(tab) }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = lbl,
                        color = Color.White,
                        fontSize = 10.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
            Text(
                text = "${selectedIds.size} selected",
                color = Color(0xFF94A3B8),
                fontSize = 10.sp,
                modifier = Modifier.padding(start = 4.dp)
            )
            if (canUndoStep) {
                Row(
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xFF262626))
                        .border(1.dp, Color(0xFF737373), RoundedCornerShape(5.dp))
                        .clickable(onClick = onUndoStep)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(LumaLabIcons.Undo, "Undo Step", tint = Color.White, modifier = Modifier.size(12.dp))
                    Text("Undo", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        FlatHDivider()

        val isRelPos = mode == BatchToolMode.REL_POS
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isRelPos) Modifier.height(168.dp) else Modifier.heightIn(min = 104.dp, max = 148.dp)
                )
                .background(Color.Black),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (isRelPos) Modifier.fillMaxHeight().verticalScroll(rememberScrollState()) else Modifier
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (mode) {
                    BatchToolMode.ROTATE -> {
                        PixelLabSlider(
                            label = "Angle",
                            value = rotateDeg,
                            valueRange = -180f..180f,
                            displayValue = "${rotateDeg.roundToInt()}°",
                            nudgeStep = 1f,
                            resetValue = 0f,
                            allowUnboundedInput = true
                        ) { nextDeg ->
                            val delta = nextDeg - rotateDeg
                            rotateDeg = nextDeg
                            if (abs(delta) > 0.001f) {
                                onRotate(delta)
                            }
                        }
                    }
                    BatchToolMode.REL_SIZE -> {
                        PixelLabSlider(
                            label = "size",
                            value = scalePct,
                            valueRange = 10f..300f,
                            displayValue = "${scalePct.roundToInt()}%",
                            nudgeStep = 2f,
                            resetValue = 100f,
                            allowUnboundedInput = true
                        ) { nextPct ->
                            val safeNext = nextPct.coerceAtLeast(1f)
                            val ratio = safeNext / scalePct.coerceAtLeast(1f)
                            scalePct = safeNext
                            if (onScaleTotal != null) {
                                onScaleTotal(safeNext / 100f)
                            } else if (abs(ratio - 1f) > 0.0005f) {
                                onScale(ratio)
                            }
                        }
                    }
                    BatchToolMode.POSITION -> {
                        PixelLabSlider(
                            label = "move by",
                            value = moveStep,
                            valueRange = 1f..50f,
                            displayValue = "${moveStep.roundToInt()}px",
                            nudgeStep = 1f,
                            resetValue = 10f,
                            allowUnboundedInput = true
                        ) { moveStep = it.coerceAtLeast(0.5f) }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RepeatArrowButton(LumaLabIcons.ArrowLeft, "Left", Modifier.weight(1f)) {
                                onMove(-moveStep, 0f)
                            }
                            RepeatArrowButton(LumaLabIcons.ArrowRight, "Right", Modifier.weight(1f)) {
                                onMove(moveStep, 0f)
                            }
                            RepeatArrowButton(LumaLabIcons.ArrowUp, "Up", Modifier.weight(1f)) {
                                onMove(0f, -moveStep)
                            }
                            RepeatArrowButton(LumaLabIcons.ArrowDown, "Down", Modifier.weight(1f)) {
                                onMove(0f, moveStep)
                            }
                        }
                    }
                    BatchToolMode.REL_POS -> {
                        // Section 1 (TOP): Canva-style Element-to-Element Alignment
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = "Align Elements",
                                color = Color(0xFFE2E8F0),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Align selected items with each other (Canva style)",
                                color = Color(0xFF94A3B8),
                                fontSize = 9.5.sp
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BatchAlignTileBtn(LumaLabIcons.AlignObjLeft, "Left", Modifier.weight(1f)) { onAlignElements(0f, null) }
                            BatchAlignTileBtn(LumaLabIcons.AlignObjHCenter, "Center", Modifier.weight(1f)) { onAlignElements(0.5f, null) }
                            BatchAlignTileBtn(LumaLabIcons.AlignObjRight, "Right", Modifier.weight(1f)) { onAlignElements(1f, null) }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BatchAlignTileBtn(LumaLabIcons.AlignObjTop, "Top", Modifier.weight(1f)) { onAlignElements(null, 0f) }
                            BatchAlignTileBtn(LumaLabIcons.AlignObjVCenter, "Middle", Modifier.weight(1f)) { onAlignElements(null, 0.5f) }
                            BatchAlignTileBtn(LumaLabIcons.AlignObjBottom, "Bottom", Modifier.weight(1f)) { onAlignElements(null, 1f) }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                                .height(1.dp)
                                .background(Color(0xFF262B38))
                        )

                        // Section 2 (BOTTOM): PixelLab-style Page/Canvas Alignment
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = "Align to Page",
                                color = Color(0xFFE2E8F0),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Move selection to page edges (PixelLab style)",
                                color = Color(0xFF94A3B8),
                                fontSize = 9.5.sp
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BatchAlignTileBtn(LumaLabIcons.AlignObjLeft, "Left", Modifier.weight(1f)) { onAlignRelative(0f, null) }
                            BatchAlignTileBtn(LumaLabIcons.AlignObjHCenter, "Center", Modifier.weight(1f)) { onAlignRelative(0.5f, null) }
                            BatchAlignTileBtn(LumaLabIcons.AlignObjRight, "Right", Modifier.weight(1f)) { onAlignRelative(1f, null) }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BatchAlignTileBtn(LumaLabIcons.AlignObjTop, "Top", Modifier.weight(1f)) { onAlignRelative(null, 0f) }
                            BatchAlignTileBtn(LumaLabIcons.AlignObjVCenter, "Middle", Modifier.weight(1f)) { onAlignRelative(null, 0.5f) }
                            BatchAlignTileBtn(LumaLabIcons.AlignObjBottom, "Bottom", Modifier.weight(1f)) { onAlignRelative(null, 1f) }
                        }
                    }
                    BatchToolMode.OPACITY -> {
                        PixelLabSlider(
                            label = "Opacity",
                            value = opacityPct,
                            valueRange = 0f..100f,
                            displayValue = "${opacityPct.roundToInt()}%",
                            nudgeStep = 2f,
                            resetValue = 100f,
                            allowUnboundedInput = true
                        ) { pct ->
                            opacityPct = pct
                            onOpacity((pct / 100f).coerceIn(0f, 1f))
                        }
                    }
                    BatchToolMode.NONE -> Unit
                }
            }

            FlatVDivider()
            // Right-side vertical column: Large white ✓ confirm + compact ✕ cancel
            Column(
                modifier = Modifier
                    .width(58.dp)
                    .fillMaxHeight()
                    .background(Color.Black),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clickable(onClick = onConfirm),
                    contentAlignment = Alignment.Center
                ) {
                    PixelLabIcon(R.drawable.pl_done, "Confirm", Color.White, Modifier.size(24.dp))
                }
                FlatHDivider()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clickable(onClick = onCancel),
                    contentAlignment = Alignment.Center
                ) {
                    PixelLabIcon(R.drawable.pl_cancel, "Cancel", Color(0xFF94A3B8), Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun RepeatArrowButton(
    icon: ImageVector,
    desc: String,
    modifier: Modifier = Modifier,
    onStep: () -> Unit
) {
    val curStep by rememberUpdatedState(onStep)
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF1A1B20))
            .border(1.dp, Color(0xFF2E303A), RoundedCornerShape(6.dp))
            .pointerInput(Unit) {
                coroutineScope {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        curStep()
                        val job = launch {
                            delay(240L)
                            while (true) {
                                curStep()
                                delay(55L)
                            }
                        }
                        waitForUpOrCancellation()
                        job.cancel()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun LayerContextMenu(
    expanded: Boolean,
    layer: CanvasLayer,
    availableGroups: List<GroupLayer>,
    canClipToBelow: Boolean,
    onDismiss: () -> Unit,
    onRequestRename: () -> Unit,
    onUngroup: () -> Unit,
    onEditInsideGroup: () -> Unit,
    onMoveToGroup: (String?) -> Unit,
    onDuplicate: () -> Unit,
    onOpenSize: () -> Unit,
    onOpenRotate: () -> Unit,
    onToFront: () -> Unit,
    onToBack: () -> Unit,
    onToggleClippingMask: () -> Unit,
    onDelete: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = LumaColors.PureBlack
    ) {
        LayerPopupItem("Rename", resId = R.drawable.pl_controls_edit) {
            onDismiss(); onRequestRename()
        }
        if (layer is GroupLayer) {
            DropdownMenuItem(
                text = { Text("Edit Inside Group", color = Color.White, fontSize = 12.sp) },
                leadingIcon = { Icon(LumaLabIcons.GroupWorkspaces, null, tint = Color.White, modifier = Modifier.size(16.dp)) },
                onClick = { onDismiss(); onEditInsideGroup() }
            )
            DropdownMenuItem(
                text = { Text("Ungroup", color = Color(0xFFFBBF24), fontSize = 12.sp) },
                leadingIcon = { Icon(LumaLabIcons.UngroupWorkspaces, null, tint = Color(0xFFFBBF24), modifier = Modifier.size(16.dp)) },
                onClick = { onDismiss(); onUngroup() }
            )
        }
        if (layer.parentGroupId != null) {
            DropdownMenuItem(
                text = { Text("Remove from Group", color = Color.White, fontSize = 12.sp) },
                onClick = { onDismiss(); onMoveToGroup(null) }
            )
        }
        availableGroups.asSequence().filter { it.id != layer.id && it.id != layer.parentGroupId }.take(8).forEach { grp ->
            DropdownMenuItem(
                text = { Text("Move into ${grp.name}", color = Color(0xFFE5E5E5), fontSize = 12.sp) },
                leadingIcon = { Icon(LumaLabIcons.FolderIcon, null, tint = Color(0xFFFBBF24), modifier = Modifier.size(15.dp)) },
                onClick = { onDismiss(); onMoveToGroup(grp.id) }
            )
        }
        LayerPopupItem("Duplicate", resId = R.drawable.pl_controls_copy) {
            onDismiss(); onDuplicate()
        }
        LayerPopupItem("Size", resId = R.drawable.pl_controls_size) {
            onDismiss(); onOpenSize()
        }
        LayerPopupItem("Rotate", resId = R.drawable.pl_controls_rotate) {
            onDismiss(); onOpenRotate()
        }
        LayerPopupItem("To Front", resId = R.drawable.pl_controls_object_front) {
            onDismiss(); onToFront()
        }
        LayerPopupItem("To Back", resId = R.drawable.pl_controls_object_back) {
            onDismiss(); onToBack()
        }
        DropdownMenuItem(
            text = {
                Text(
                    text = if (layer.isClippedToBelow) "Release Clipping Mask" else "Clipping Mask",
                    color = if (!canClipToBelow) LumaColors.TextMuted else if (layer.isClippedToBelow) LumaColors.AccentBlue else Color.White,
                    fontSize = 12.sp
                )
            },
            leadingIcon = {
                Icon(
                    LumaLabIcons.ClippingMask,
                    null,
                    tint = if (!canClipToBelow) LumaColors.TextMuted else if (layer.isClippedToBelow) LumaColors.AccentBlue else Color.White,
                    modifier = Modifier.size(16.dp)
                )
            },
            enabled = canClipToBelow,
            onClick = { onDismiss(); onToggleClippingMask() }
        )
        LayerPopupItem("Delete", resId = R.drawable.pl_controls_delete, tint = Color(0xFFE53935)) {
            onDismiss(); onDelete()
        }
    }
}

@Composable
private fun MultiBarCompactBtn(
    icon: ImageVector,
    label: String,
    tint: Color,
    enabled: Boolean = true,
    activeBg: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(if (activeBg) Color(0xFF262626) else Color.Transparent)
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(15.dp))
        Text(label, color = tint, fontSize = 8.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun MultiBarCompactResBtn(
    @DrawableRes resId: Int,
    label: String,
    tint: Color,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(5.dp))
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        PixelLabIcon(resId, label, tint, Modifier.size(15.dp))
        Text(label, color = tint, fontSize = 8.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun DrawerBottomIconBtn(
    @DrawableRes resId: Int,
    desc: String,
    tint: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        PixelLabIcon(resId, desc, tint, Modifier.size(18.dp))
    }
}

@Composable
private fun DrawerBottomVectorBtn(
    icon: ImageVector,
    desc: String,
    tint: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun BatchCompactChip(
    @DrawableRes resId: Int,
    label: String,
    tint: Color = Color.White,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF1F2026))
            .border(1.dp, Color(0xFF2E303B), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        PixelLabIcon(resId, label, tint, Modifier.size(15.dp))
        Text(label, color = tint, fontSize = 9.sp, maxLines = 1)
    }
}

@Composable
private fun BatchIconBtn(icon: ImageVector, desc: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(38.dp)
            .widthIn(min = 42.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(Color(0xFF1A1B20))
            .border(1.dp, Color(0xFF2E303A), RoundedCornerShape(5.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun BatchAlignTileBtn(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier
            .height(39.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF1A1B20))
            .border(1.dp, Color(0xFF2E303A), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, color = Color(0xFFE2E8F0), fontSize = 9.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun LayerPopupItem(
    title: String,
    @DrawableRes resId: Int,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = { Text(title, color = tint, fontSize = 12.sp) },
        leadingIcon = { PixelLabIcon(resId, null, tint, Modifier.size(16.dp)) },
        onClick = onClick
    )
}
