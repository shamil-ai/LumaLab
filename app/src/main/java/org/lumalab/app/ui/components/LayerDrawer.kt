package org.lumalab.app.ui.components

import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.lumalab.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import org.lumalab.app.engine.BitmapUtils
import org.lumalab.app.engine.CanvasRenderer
import org.lumalab.app.model.*
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.icons.PixelLabIcon
import org.lumalab.app.ui.theme.FlatHDivider
import org.lumalab.app.ui.theme.FlatVDivider
import org.lumalab.app.ui.theme.LumaColors
import org.lumalab.app.ui.theme.PixelLabDialogBox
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

private enum class BatchActionPanel { NONE, ROTATE, REL_SIZE, REL_POS, POSITION }

/**
 * Adobe Photoshop-inspired slide-out Layers Panel:
 * - Compact Header: Blend Mode dropdown + Opacity slider + Lock toggle for active layer/group
 * - Clean Rows: Eye visibility toggle, compact drag-reorder grip, progressive right indentation
 *   (unlimited group nesting), expand/collapse chevron for groups, thumbnail/folder icon, title,
 *   and minimal lock indicator (only when locked).
 * - Compact Footer: New Group, Multi-Select, Clipping Mask, More (Rename/Move/Duplicate), Delete.
 */
@Composable
fun SlideOutLayerDrawer(
    visible: Boolean,
    layers: List<CanvasLayer>,
    selectedLayerId: String?,
    onSelectLayer: (String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onToggleClippingMask: (String) -> Unit,
    onDuplicateLayer: (String) -> Unit,
    onOpenLayerSize: (String) -> Unit,
    onOpenLayerRotate: (String) -> Unit,
    onDeleteLayer: (String) -> Unit,
    onBringToFront: (String) -> Unit,
    onSendToBack: (String) -> Unit,
    onMoveLayerOrder: (fromIndex: Int, toIndex: Int) -> Unit,
    onReorderLayerWithParent: (layerId: String, targetActualIndex: Int, newParentGroupId: String?) -> Unit = { _, _, _ -> },
    onMergeLayers: (Set<String>) -> Unit,
    onBatchDelete: (Set<String>) -> Unit,
    onBatchMove: (Set<String>, Float, Float) -> Unit,
    onBatchScale: (Set<String>, Float) -> Unit,
    onBatchRotate: (Set<String>, Float) -> Unit,
    onBatchAlignRelative: (Set<String>, Float?, Float?) -> Unit,
    onBatchToggleVisibility: (Set<String>) -> Unit,
    onBatchToggleLock: (Set<String>) -> Unit,
    onCreateGroup: (Set<String>) -> Unit = {},
    onToggleGroupExpanded: (String) -> Unit = {},
    onUngroupLayer: (String) -> Unit = {},
    onRenameLayer: (String, String) -> Unit = { _, _ -> },
    onMoveLayerToGroup: (String, String?) -> Unit = { _, _ -> },
    onUpdateLayerBlendMode: (String, LayerBlendMode) -> Unit = { _, _ -> },
    onUpdateLayerOpacity: (String, Float, Boolean) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    var multiSelectMode by remember { mutableStateOf(false) }
    var multiSelectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBatchActionsPopup by remember { mutableStateOf(false) }
    var activeBatchPanel by remember { mutableStateOf(BatchActionPanel.NONE) }
    var renameTargetLayer by remember { mutableStateOf<CanvasLayer?>(null) }
    var renameLayerText by remember { mutableStateOf("") }
    var showBlendMenu by remember { mutableStateOf(false) }
    var showFooterMoreMenu by remember { mutableStateOf(false) }

    val layerMap = remember(layers) { layers.associateBy { it.id } }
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

    // Build Photoshop-style hierarchical top-to-bottom list with unlimited nesting depth
    val displayRows = remember(layers, layerMap) {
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
                if (child is GroupLayer && child.isExpanded) {
                    emitChildren(child.id, depth + 1)
                }
            }
        }
        emitChildren(null, 0)
        out
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(initialOffsetX = { -it }),
        exit = slideOutHorizontally(targetOffsetX = { -it }),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(0.56f)
                .widthIn(min = 235.dp, max = 300.dp)
                .fillMaxHeight()
                .background(Color(0xF2141414))
                .border(1.dp, Color(0xFF2B2B2B))
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                // === PHOTOSHOP HEADER BAR: Blend Mode + Opacity + Lock ===
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF1B1B1B))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Layers", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        if (selectedLayer != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // Blend Mode Dropdown
                                Box {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF262626))
                                            .border(1.dp, Color(0xFF3A3A3A), RoundedCornerShape(4.dp))
                                            .clickable { showBlendMenu = true }
                                            .padding(horizontal = 7.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = selectedLayer.blendMode.label,
                                            color = Color(0xFFE2E8F0),
                                            fontSize = 10.sp,
                                            maxLines = 1
                                        )
                                        Icon(LumaLabIcons.ArrowDown, null, tint = Color(0xFF94A3B8), modifier = Modifier.size(11.dp))
                                    }
                                    DropdownMenu(
                                        expanded = showBlendMenu,
                                        onDismissRequest = { showBlendMenu = false },
                                        containerColor = Color(0xFF1A1A1A)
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

                                // Quick Lock Toggle
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (selectedLayer.isLocked) Color(0xFF3B1818) else Color(0xFF262626))
                                        .border(1.dp, if (selectedLayer.isLocked) Color(0xFFE53935) else Color(0xFF3A3A3A), RoundedCornerShape(4.dp))
                                        .clickable { onToggleLock(selectedLayer.id) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    PixelLabIcon(
                                        resId = R.drawable.pl_layers_lock,
                                        contentDescription = "Lock",
                                        tint = if (selectedLayer.isLocked) Color(0xFFEF4444) else Color(0xFFCBD5E1),
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (selectedLayer != null) {
                        var showOpacityInput by remember { mutableStateOf(false) }
                        Row(
                            modifier = Modifier.fillMaxWidth().height(22.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Opacity", color = Color(0xFF94A3B8), fontSize = 10.sp)
                            Slider(
                                value = selectedLayer.opacity,
                                onValueChange = { v -> onUpdateLayerOpacity(selectedLayer.id, v, false) },
                                onValueChangeFinished = {
                                    onUpdateLayerOpacity(selectedLayer.id, selectedLayer.opacity, true)
                                },
                                valueRange = 0f..1f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = Color(0xFF2680EB),
                                    inactiveTrackColor = Color(0xFF3A3A3A)
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(selectedLayer.opacity * 100f).roundToInt()}%",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFF262626))
                                    .pointerInput(selectedLayer.id, selectedLayer.opacity) {
                                        detectTapGestures(onDoubleTap = { showOpacityInput = true })
                                    }
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        if (showOpacityInput) {
                            NumericValueInputDialog(
                                title = "Layer Opacity (%)",
                                initialValue = selectedLayer.opacity * 100f,
                                minValue = 0f,
                                maxValue = 100f,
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

                // === CLEAN LAYER LIST (Photoshop Hierarchy) ===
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
                            val isChecked = layer.id in multiSelectedIds
                            val canClip = actualIndex > 0 && layer !is GroupLayer
                            val effVisible = LayerGroupUtils.isEffectivelyVisible(layer, layerMap)
                            val effLocked = LayerGroupUtils.isEffectivelyLocked(layer, layerMap)

                            PhotoshopLayerRow(
                                layer = layer,
                                depth = depth,
                                availableGroups = allGroups,
                                canClipToBelow = canClip,
                                isSelected = isSelected,
                                isEffectivelyVisible = effVisible,
                                isEffectivelyLocked = effLocked,
                                multiSelectMode = multiSelectMode,
                                isChecked = isChecked,
                                rowHeightPx = rowHeightPx,
                                onToggleCheck = {
                                    multiSelectedIds = if (isChecked) multiSelectedIds - layer.id else multiSelectedIds + layer.id
                                },
                                onSelect = { onSelectLayer(layer.id) },
                                onToggleGroupExpanded = { onToggleGroupExpanded(layer.id) },
                                onUngroup = { onUngroupLayer(layer.id) },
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
                                    if (displayIdx < 0) return@PhotoshopLayerRow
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
                                    val targetRow = displayRows.getOrNull(targetDisplayIdx)?.first ?: return@PhotoshopLayerRow
                                    if (targetRow.id in selfAndDescendants) return@PhotoshopLayerRow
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

                // === COMPACT PHOTOSHOP FOOTER BAR ===
                if (!multiSelectMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .background(Color(0xFF1B1B1B))
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 1. Multi-Select
                        DrawerBottomIconBtn(
                            resId = R.drawable.pl_layers_select_start,
                            desc = "Multi-Select",
                            tint = Color.White,
                            onClick = {
                                multiSelectMode = true
                                multiSelectedIds = emptySet()
                            }
                        )

                        // 2. New Group (📁+)
                        DrawerBottomVectorBtn(
                            icon = LumaLabIcons.FolderIcon,
                            desc = "New Group",
                            tint = Color(0xFFFBBF24)
                        ) {
                            onCreateGroup(emptySet())
                        }

                        // 3. Clipping Mask (↳)
                        val canClipSelected = selectedActualIndex > 0 && selectedLayer != null && selectedLayer !is GroupLayer
                        val isSelectedClipped = selectedLayer?.isClippedToBelow == true
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .alpha(if (canClipSelected) 1f else 0.35f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (isSelectedClipped) Color(0xFF162238) else Color.Transparent)
                                .border(1.dp, if (isSelectedClipped) LumaColors.AccentBlue else Color(0xFF333333), RoundedCornerShape(4.dp))
                                .clickable(enabled = canClipSelected) {
                                    selectedLayer?.let { onToggleClippingMask(it.id) }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = LumaLabIcons.ClippingMask,
                                contentDescription = "Clipping Mask",
                                tint = if (isSelectedClipped) LumaColors.AccentBlue else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        // 4. More Options (Rename, Duplicate, Move to Group, Size, Rotate, Order)
                        Box {
                            DrawerBottomIconBtn(
                                resId = R.drawable.pl_action_menu,
                                desc = "Layer Options",
                                tint = if (selectedLayer != null) Color.White else LumaColors.TextMuted,
                                enabled = selectedLayer != null
                            ) {
                                showFooterMoreMenu = true
                            }
                            if (selectedLayer != null) {
                                LayerContextMenu(
                                    expanded = showFooterMoreMenu,
                                    layer = selectedLayer,
                                    availableGroups = allGroups.filter { it.id != selectedLayer.id },
                                    canClipToBelow = selectedActualIndex > 0 && selectedLayer !is GroupLayer,
                                    onDismiss = { showFooterMoreMenu = false },
                                    onRequestRename = {
                                        renameTargetLayer = selectedLayer
                                        renameLayerText = selectedLayer.name
                                    },
                                    onUngroup = { onUngroupLayer(selectedLayer.id) },
                                    onMoveToGroup = { gid -> onMoveLayerToGroup(selectedLayer.id, gid) },
                                    onDuplicate = { onDuplicateLayer(selectedLayer.id) },
                                    onOpenSize = { onOpenLayerSize(selectedLayer.id) },
                                    onOpenRotate = { onOpenLayerRotate(selectedLayer.id) },
                                    onToFront = { onBringToFront(selectedLayer.id) },
                                    onToBack = { onSendToBack(selectedLayer.id) },
                                    onToggleClippingMask = { onToggleClippingMask(selectedLayer.id) },
                                    onDelete = { onDeleteLayer(selectedLayer.id) }
                                )
                            }
                        }

                        // 5. Delete Selected
                        DrawerBottomIconBtn(
                            resId = R.drawable.pl_controls_delete,
                            desc = "Delete Layer",
                            tint = if (selectedLayer != null) Color(0xFFEF4444) else LumaColors.TextMuted,
                            enabled = selectedLayer != null,
                            onClick = { selectedLayer?.let { onDeleteLayer(it.id) } }
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .background(Color(0xFF1B1B1B))
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val hasAny = multiSelectedIds.isNotEmpty()
                        val canMerge = multiSelectedIds.size >= 2
                        val allSelected = layers.isNotEmpty() && multiSelectedIds.size == layers.size

                        DrawerBottomIconBtn(
                            resId = R.drawable.pl_layers_select_delete,
                            desc = "Delete Selected",
                            tint = if (hasAny) Color(0xFFE53935) else LumaColors.TextMuted,
                            enabled = hasAny
                        ) {
                            onBatchDelete(multiSelectedIds)
                            multiSelectedIds = emptySet()
                            multiSelectMode = false
                        }

                        DrawerBottomIconBtn(
                            resId = R.drawable.pl_layers_select_merge,
                            desc = "Merge Selected",
                            tint = if (canMerge) Color.White else LumaColors.TextMuted,
                            enabled = canMerge
                        ) {
                            onMergeLayers(multiSelectedIds)
                            multiSelectedIds = emptySet()
                            multiSelectMode = false
                        }

                        DrawerBottomVectorBtn(
                            icon = LumaLabIcons.FolderIcon,
                            desc = "Group Selected",
                            tint = if (hasAny) Color(0xFFFBBF24) else LumaColors.TextMuted
                        ) {
                            if (hasAny) {
                                onCreateGroup(multiSelectedIds)
                                multiSelectedIds = emptySet()
                                multiSelectMode = false
                            }
                        }

                        DrawerBottomVectorBtn(
                            icon = LumaLabIcons.SelectAll,
                            desc = "Select All",
                            tint = if (allSelected) LumaColors.AccentBlue else Color.White
                        ) {
                            multiSelectedIds = if (allSelected) emptySet() else layers.map { it.id }.toSet()
                        }

                        DrawerBottomVectorBtn(
                            icon = LumaLabIcons.Check,
                            desc = "Exit Multi-Select",
                            tint = LumaColors.AccentBlue
                        ) {
                            multiSelectMode = false
                            multiSelectedIds = emptySet()
                            showBatchActionsPopup = false
                        }

                        Box {
                            DrawerBottomIconBtn(
                                resId = R.drawable.pl_controls_position,
                                desc = "Batch Actions",
                                tint = if (hasAny) Color.White else LumaColors.TextMuted,
                                enabled = hasAny
                            ) {
                                showBatchActionsPopup = true
                            }

                            DropdownMenu(
                                expanded = showBatchActionsPopup,
                                onDismissRequest = { showBatchActionsPopup = false },
                                containerColor = Color(0xFF1A1A1A)
                            ) {
                                Column(
                                    modifier = Modifier.padding(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        BatchGridPopupBtn(R.drawable.pl_controls_rotate, "Rotate") {
                                            showBatchActionsPopup = false
                                            activeBatchPanel = BatchActionPanel.ROTATE
                                        }
                                        BatchGridPopupBtn(R.drawable.pl_controls_relative_size, "Rel Size") {
                                            showBatchActionsPopup = false
                                            activeBatchPanel = BatchActionPanel.REL_SIZE
                                        }
                                        BatchGridPopupBtn(R.drawable.pl_controls_relative_position, "Rel Pos") {
                                            showBatchActionsPopup = false
                                            activeBatchPanel = BatchActionPanel.REL_POS
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        BatchGridPopupBtn(R.drawable.pl_controls_position, "Position") {
                                            showBatchActionsPopup = false
                                            activeBatchPanel = BatchActionPanel.POSITION
                                        }
                                        BatchGridPopupBtn(R.drawable.pl_visible_24, "Hide/Show") {
                                            showBatchActionsPopup = false
                                            onBatchToggleVisibility(multiSelectedIds)
                                        }
                                        BatchGridPopupBtn(R.drawable.pl_layers_lock, "Lock/Unlock") {
                                            showBatchActionsPopup = false
                                            onBatchToggleLock(multiSelectedIds)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            FlatVDivider()
        }
    }

    if (activeBatchPanel != BatchActionPanel.NONE && multiSelectedIds.isNotEmpty()) {
        BatchTransformMiniDialog(
            panel = activeBatchPanel,
            onDismiss = { activeBatchPanel = BatchActionPanel.NONE },
            onMove = { dx, dy -> onBatchMove(multiSelectedIds, dx, dy) },
            onScale = { f -> onBatchScale(multiSelectedIds, f) },
            onRotate = { deg -> onBatchRotate(multiSelectedIds, deg) },
            onAlignRelative = { h, v -> onBatchAlignRelative(multiSelectedIds, h, v) }
        )
    }

    renameTargetLayer?.let { target ->
        Dialog(onDismissRequest = { renameTargetLayer = null }) {
            PixelLabDialogBox {
                Text(
                    text = if (target is GroupLayer) "Rename Group" else "Rename Layer",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(12.dp)
                )
                FlatHDivider()
                androidx.compose.foundation.text.BasicTextField(
                    value = renameLayerText,
                    onValueChange = { renameLayerText = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 13.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(LumaColors.AccentBlue),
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoshopLayerRow(
    layer: CanvasLayer,
    depth: Int,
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
    val thumbKey = remember(layer) {
        when (layer) {
            is ImageLayer -> "img_${layer.id}_${layer.imagePath}_${layer.cropRect.hashCode()}_${layer.colorOverlay}_${layer.adjustments.hashCode()}_${layer.psFilter.hashCode()}_${layer.eraseColorEnabled}"
            is TextLayer -> "txt_${layer.id}_${layer.text.hashCode()}_${layer.fontKey}_${layer.color}_${layer.gradient?.hashCode()}_${layer.isBold}_${layer.isItalic}"
            is ShapeLayer -> "shp_${layer.id}_${layer.shapeType}_${layer.fillColor}_${layer.fillGradient?.hashCode()}_${layer.texturePath}_${layer.cornerRadius}"
            is VectorLayer -> "vec_${layer.id}_${layer.paths.size}_${layer.fillColorOverride}"
            is DrawingLayer -> "drw_${layer.id}_${layer.strokes.size}"
            is BezierLayer -> "bez_${layer.id}_${layer.nodes.size}_${layer.fillColor}_${layer.pathText}"
            is ArrowLayer -> "arr_${layer.id}_${layer.headStyle}_${layer.tailStyle}_${layer.fillColor}"
            is GroupLayer -> "grp_${layer.id}"
        }
    }
    val thumbBitmap by produceState<ImageBitmap?>(
        initialValue = if (layer is GroupLayer) null else LayerThumbCache.get(thumbKey),
        key1 = thumbKey
    ) {
        if (layer is GroupLayer) {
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
        isDragging -> Color(0xFF2B2222)
        isSelected -> Color(0xFF283548)
        layer is GroupLayer -> Color(0xFF1F1F1F)
        else -> Color(0xFF181818)
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(rowBg)
                .border(
                    width = if (isSelected) 1.dp else 0.5.dp,
                    color = if (isSelected) LumaColors.AccentBlue else Color(0xFF252525)
                )
                .combinedClickable(
                    onClick = {
                        if (multiSelectMode) onToggleCheck()
                        else if (isSelected) onRequestRename()
                        else onSelect()
                    },
                    onLongClick = { showContextMenu = true }
                )
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. Left: Visibility Eye Toggle
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clickable(onClick = onToggleVisibility),
                contentAlignment = Alignment.Center
            ) {
                PixelLabIcon(
                    resId = if (layer.isVisible) R.drawable.pl_visible_24 else R.drawable.pl_layers_hide,
                    contentDescription = "Visibility",
                    tint = if (isEffectivelyVisible) Color.White else LumaColors.TextMuted,
                    modifier = Modifier.size(15.dp)
                )
            }

            // 2. Comfortable drag-to-reorder handle (⋮⋮)
            Box(
                modifier = Modifier
                    .width(30.dp)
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
                Canvas(modifier = Modifier.size(width = 8.dp, height = 20.dp)) {
                    val r = 1.2.dp.toPx()
                    val x1 = size.width * 0.28f
                    val x2 = size.width * 0.72f
                    val dotColor = if (isDragging) Color(0xFF38BDF8) else Color(0xFF6B7280)
                    for (row in 0 until 3) {
                        val cy = size.height * (0.2f + row * 0.3f)
                        drawCircle(dotColor, r, Offset(x1, cy))
                        drawCircle(dotColor, r, Offset(x2, cy))
                    }
                }
            }

            // 3. Progressive Right Indentation for Unlimited Nested Groups
            if (depth > 0) {
                Row(
                    modifier = Modifier.padding(end = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    repeat(depth) {
                        Box(
                            modifier = Modifier
                                .width(1.5.dp)
                                .height(34.dp)
                                .background(Color(0xFF3A4454))
                        )
                    }
                }
            }

            if (layer.isClippedToBelow) {
                Icon(
                    imageVector = LumaLabIcons.ClippingMask,
                    contentDescription = "Clipped",
                    tint = LumaColors.AccentBlue,
                    modifier = Modifier.padding(end = 3.dp).size(12.dp)
                )
            }

            // 4. Expand/Collapse Chevron + Folder Icon (Group) OR Thumbnail (Layer)
            if (layer is GroupLayer) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { onToggleGroupExpanded() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (layer.isExpanded) "▼" else "▶",
                        color = Color(0xFFCBD5E1),
                        fontSize = 10.sp
                    )
                }
                Icon(
                    imageVector = LumaLabIcons.FolderIcon,
                    contentDescription = "Group",
                    tint = Color(0xFFFBBF24),
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clipToBounds()
                        .border(1.dp, if (isSelected) LumaColors.AccentBlue else Color(0xFF3A3A3A))
                        .alpha(if (isEffectivelyVisible) 1f else 0.35f),
                    contentAlignment = Alignment.Center
                ) {
                    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF24262B)))
                    val tb = thumbBitmap
                    if (tb != null) {
                        Image(bitmap = tb, contentDescription = layer.name, modifier = Modifier.fillMaxSize())
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // 5. Layer / Group Title (tap when selected to rename)
            val displayTitle = when (layer) {
                is TextLayer -> layer.name.takeIf { it.isNotBlank() && !it.startsWith("Text ") }
                    ?: layer.text.replace('\n', ' ').ifBlank { layer.name }
                else -> layer.name
            }
            Text(
                text = displayTitle,
                color = if (isSelected) Color.White else if (isEffectivelyVisible) Color(0xFFD6D6D6) else LumaColors.TextMuted,
                fontSize = 11.5.sp,
                fontWeight = if (layer is GroupLayer || isSelected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            // 6. Right: Minimal Lock indicator (ONLY when locked) OR Multi-Select checkbox
            if (multiSelectMode) {
                Box(
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .size(26.dp)
                        .background(if (isChecked) LumaColors.SliderBlue else Color(0xFF161616))
                        .border(1.5.dp, if (isChecked) Color.White else Color(0xFF666666))
                        .clickable(onClick = onToggleCheck),
                    contentAlignment = Alignment.Center
                ) {
                    if (isChecked) {
                        Icon(LumaLabIcons.Check, "Selected", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            } else if (isEffectivelyLocked) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clickable(onClick = onToggleLock),
                    contentAlignment = Alignment.Center
                ) {
                    PixelLabIcon(
                        resId = R.drawable.pl_layers_lock,
                        contentDescription = "Locked",
                        tint = if (layer.isLocked) Color(0xFFEF4444) else Color(0xFF94A3B8),
                        modifier = Modifier.size(13.dp)
                    )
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

@Composable
private fun LayerContextMenu(
    expanded: Boolean,
    layer: CanvasLayer,
    availableGroups: List<GroupLayer>,
    canClipToBelow: Boolean,
    onDismiss: () -> Unit,
    onRequestRename: () -> Unit,
    onUngroup: () -> Unit,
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
                text = { Text("Ungroup", color = Color(0xFFFBBF24), fontSize = 12.sp) },
                leadingIcon = { Icon(LumaLabIcons.FolderIcon, null, tint = Color(0xFFFBBF24), modifier = Modifier.size(16.dp)) },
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
                text = { Text("Move into ${grp.name}", color = Color(0xFF93C5FD), fontSize = 12.sp) },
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
private fun BatchGridPopupBtn(
    @DrawableRes resId: Int,
    desc: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .background(Color(0xFF242424))
            .border(1.dp, Color(0xFF3A3A3A))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        PixelLabIcon(resId, desc, Color.White, Modifier.size(20.dp))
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

@Composable
private fun BatchTransformMiniDialog(
    panel: BatchActionPanel,
    onDismiss: () -> Unit,
    onMove: (Float, Float) -> Unit,
    onScale: (Float) -> Unit,
    onRotate: (Float) -> Unit,
    onAlignRelative: (Float?, Float?) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(modifier = Modifier.heightIn(max = 520.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val title = when (panel) {
                        BatchActionPanel.ROTATE -> "Batch Rotate"
                        BatchActionPanel.REL_SIZE -> "Batch Relative Size"
                        BatchActionPanel.REL_POS -> "Batch Relative Position"
                        BatchActionPanel.POSITION -> "Batch Position"
                        else -> ""
                    }
                    Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Box(modifier = Modifier.size(26.dp).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                        PixelLabIcon(R.drawable.pl_cancel, "Close", Color.White, Modifier.size(14.dp))
                    }
                }
                FlatHDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    when (panel) {
                        BatchActionPanel.ROTATE -> {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                BatchIconTextChip(LumaLabIcons.Undo, "-15°") { onRotate(-15f) }
                                BatchIconTextChip(LumaLabIcons.Undo, "-5°") { onRotate(-5f) }
                                BatchIconTextChip(LumaLabIcons.Redo, "+5°") { onRotate(5f) }
                                BatchIconTextChip(LumaLabIcons.Redo, "+15°") { onRotate(15f) }
                            }
                        }
                        BatchActionPanel.REL_SIZE -> {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                BatchIconTextChip(LumaLabIcons.Minus, "-10%") { onScale(0.9f) }
                                BatchIconTextChip(LumaLabIcons.Minus, "-2%") { onScale(0.98f) }
                                BatchIconTextChip(LumaLabIcons.Add, "+2%") { onScale(1.02f) }
                                BatchIconTextChip(LumaLabIcons.Add, "+10%") { onScale(1.1f) }
                            }
                        }
                        BatchActionPanel.POSITION -> {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                BatchIconBtn(LumaLabIcons.ArrowLeft, "Left") { onMove(-20f, 0f) }
                                BatchIconBtn(LumaLabIcons.ArrowUp, "Up") { onMove(0f, -20f) }
                                BatchIconBtn(LumaLabIcons.ArrowDown, "Down") { onMove(0f, 20f) }
                                BatchIconBtn(LumaLabIcons.ArrowRight, "Right") { onMove(20f, 0f) }
                            }
                        }
                        BatchActionPanel.REL_POS -> {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                BatchIconBtn(LumaLabIcons.AlignLeft, "Align Left") { onAlignRelative(0f, null) }
                                BatchIconBtn(LumaLabIcons.AlignCenter, "Center H") { onAlignRelative(0.5f, null) }
                                BatchIconBtn(LumaLabIcons.AlignRight, "Align Right") { onAlignRelative(1f, null) }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                BatchIconBtn(LumaLabIcons.ArrowUp, "Align Top") { onAlignRelative(null, 0f) }
                                BatchIconBtn(LumaLabIcons.AlignJustify, "Center V") { onAlignRelative(null, 0.5f) }
                                BatchIconBtn(LumaLabIcons.ArrowDown, "Align Bottom") { onAlignRelative(null, 1f) }
                            }
                        }
                        BatchActionPanel.NONE -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchIconBtn(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .background(LumaColors.SubtleBox)
            .border(1.dp, LumaColors.Divider)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun BatchIconTextChip(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .background(LumaColors.SubtleBox)
            .border(1.dp, LumaColors.Divider)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(14.dp))
        Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
