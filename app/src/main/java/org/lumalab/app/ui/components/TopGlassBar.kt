package org.lumalab.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.lumalab.app.R
import org.lumalab.app.model.RulerUnit
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.icons.PixelLabIcon
import org.lumalab.app.ui.theme.FlatHDivider
import org.lumalab.app.ui.theme.LumaColors

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TopGlassBar(
    hasSelection: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    isZoomMode: Boolean,
    autoResetZoomOnOff: Boolean,
    zoomPercent: Int,
    isRulerEnabled: Boolean,
    rulerUnit: RulerUnit,
    isGridEnabled: Boolean,
    isLayerDrawerOpen: Boolean,
    layerCount: Int,
    onAddText: () -> Unit,
    onAddDate: () -> Unit,
    onAddSticker: () -> Unit,
    onAddShape: () -> Unit,
    onAddImage: () -> Unit,
    onAddDraw: () -> Unit,
    currentProjectName: String? = null,
    onSaveCurrentProject: () -> Unit = {},
    onSaveProject: () -> Unit,
    onSaveAsPsd: () -> Unit = {},
    onExportImage: () -> Unit,
    onShare: () -> Unit,
    onOpenQuotes: () -> Unit,
    onUseGalleryBg: () -> Unit,
    onUseCameraBg: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenImageSize: () -> Unit,
    onRecoverAutosave: () -> Unit,
    onOpenStorageImporter: () -> Unit,
    onOpenAbout: () -> Unit,
    onCheckForUpdates: () -> Unit = {},
    onExitApp: () -> Unit,
    onQuickCopy: () -> Unit,
    onQuickToFront: () -> Unit,
    onQuickToBack: () -> Unit,
    onQuickEditText: () -> Unit,
    onDeleteSelected: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleZoom: () -> Unit,
    onResetZoom: () -> Unit,
    onToggleAutoResetZoom: () -> Unit,
    onToggleRuler: () -> Unit,
    onSelectRulerUnit: (RulerUnit) -> Unit,
    onToggleGrid: () -> Unit,
    onToggleLayers: () -> Unit,
    onOpenPages: () -> Unit = {},
    onOpenAiStudio: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showAddMenu by remember { mutableStateOf(false) }
    var showSaveMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showQuickEditMenu by remember { mutableStateOf(false) }
    var showRulerUnitPopup by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black)
    ) {
        // ROW 1 (48dp, #000000): 5 evenly spaced 22dp white vector icons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(Color.Black),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Box {
                TopFlatIconBtn(R.drawable.pl_ic_add, "Add", showAddMenu, iconSize = 22) { showAddMenu = true }
                DropdownMenu(
                    expanded = showAddMenu,
                    onDismissRequest = { showAddMenu = false },
                    containerColor = Color(0xFF222222)
                ) {
                    FlatMenuRow("Text", R.drawable.pl_text) { showAddMenu = false; onAddText() }
                    FlatMenuRow("Current Date", R.drawable.pl_controls_edit) { showAddMenu = false; onAddDate() }
                    FlatMenuRow("Stickers", R.drawable.pl_controls_add) { showAddMenu = false; onAddSticker() }
                    FlatMenuRow("Shapes", R.drawable.pl_shapes) { showAddMenu = false; onAddShape() }
                    FlatMenuRow("From Gallery", R.drawable.pl_controls_gallery) { showAddMenu = false; onAddImage() }
                    FlatMenuRow("Draw", R.drawable.pl_controls_draw) { showAddMenu = false; onAddDraw() }
                }
            }

            Box {
                TopFlatIconBtn(R.drawable.pl_action_save, "Save", showSaveMenu, iconSize = 22) { showSaveMenu = true }
                DropdownMenu(
                    expanded = showSaveMenu,
                    onDismissRequest = { showSaveMenu = false },
                    containerColor = Color(0xFF141414)
                ) {
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = if (!currentProjectName.isNullOrBlank()) "Save (Update)" else "Save",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (!currentProjectName.isNullOrBlank()) "Overwrite \"$currentProjectName\"" else "Save current project",
                                    color = Color(0xFF8FB8FF),
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        },
                        leadingIcon = {
                            PixelLabIcon(R.drawable.pl_action_save, "Save", Color(0xFF4FA3FF), Modifier.size(18.dp))
                        },
                        onClick = { showSaveMenu = false; onSaveCurrentProject() }
                    )
                    FlatHDivider()
                    FlatMenuRow("Save as project", R.drawable.pl_action_save) { showSaveMenu = false; onSaveProject() }
                    FlatMenuRow("Save as image", R.drawable.pl_controls_gallery) { showSaveMenu = false; onExportImage() }
                    FlatMenuRow("Save as PSD", R.drawable.pl_actions_layers) { showSaveMenu = false; onSaveAsPsd() }
                }
            }

            TopFlatIconBtn(R.drawable.pl_ic_share, "Share", false, iconSize = 22, onClick = onShare)
            TopFlatIconBtn(R.drawable.pl_controls_quote, "Quotes", false, iconSize = 22, onClick = onOpenQuotes)

            Box(
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF1D4ED8))
                    .border(1.dp, Color(0xFF60A5FA), RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenAiStudio)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("✦ AI", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
            }

            Box {
                TopFlatIconBtn(R.drawable.pl_action_menu, "More", showMoreMenu, iconSize = 22) { showMoreMenu = true }
                DropdownMenu(
                    expanded = showMoreMenu,
                    onDismissRequest = { showMoreMenu = false },
                    containerColor = Color(0xFF222222),
                    modifier = Modifier.widthIn(min = 190.dp, max = 236.dp)
                ) {
                    CompactOverflowRow("Use Image From Gallery", resId = R.drawable.pl_controls_gallery) {
                        showMoreMenu = false; onUseGalleryBg()
                    }
                    FlatHDivider()
                    CompactOverflowRow("Fullscreen", vectorIcon = LumaLabIcons.Fullscreen) {
                        showMoreMenu = false; onToggleFullscreen()
                    }
                    FlatHDivider()
                    CompactOverflowRow("Use Image From Camera", resId = R.drawable.pl_controls_camera) {
                        showMoreMenu = false; onUseCameraBg()
                    }
                    FlatHDivider()
                    CompactOverflowRow("Export Image", resId = R.drawable.pl_action_save) {
                        showMoreMenu = false; onExportImage()
                    }
                    FlatHDivider()
                    CompactOverflowRow("Image Size", resId = R.drawable.pl_resize_image) {
                        showMoreMenu = false; onOpenImageSize()
                    }
                    FlatHDivider()
                    CompactOverflowRow("Recover Autosave", resId = R.drawable.pl_reset_24) {
                        showMoreMenu = false; onRecoverAutosave()
                    }
                    FlatHDivider()
                    CompactOverflowRow("Open Project (.plp / .psd / .ai / .svg)", vectorIcon = LumaLabIcons.FolderIcon) {
                        showMoreMenu = false; onOpenStorageImporter()
                    }
                    FlatHDivider()
                    CompactOverflowRow("Pages (Multi-Page)", vectorIcon = LumaLabIcons.PagesIcon) {
                        showMoreMenu = false; onOpenPages()
                    }
                    FlatHDivider()
                    CompactOverflowRow(
                        title = "Auto-Reset Zoom",
                        vectorIcon = LumaLabIcons.Zoom,
                        tint = if (autoResetZoomOnOff) LumaColors.AccentBlue else Color.White,
                        trailingCheck = autoResetZoomOnOff
                    ) {
                        showMoreMenu = false; onToggleAutoResetZoom()
                    }
                    FlatHDivider()
                    CompactOverflowRow("Check for Updates", resId = R.drawable.pl_reset_24) {
                        showMoreMenu = false; onCheckForUpdates()
                    }
                    FlatHDivider()
                    CompactOverflowRow("About", vectorIcon = LumaLabIcons.Info) {
                        showMoreMenu = false; onOpenAbout()
                    }
                    FlatHDivider()
                    CompactOverflowRow("Exit", vectorIcon = LumaLabIcons.Exit) {
                        showMoreMenu = false; onExitApp()
                    }
                }
            }
        }

        FlatHDivider()

        // ROW 2 (44dp, #000000): Capsule [Edit|Trash] + Undo(long-press Redo), Zoom+%, Grid, Scale/Ruler(long-press Units), Layers
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .background(Color.Black)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Compact capsule [Edit Pencil | Delete Trash]
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF282828))
                    .border(0.8.dp, Color(0xFF3A3A3A), RoundedCornerShape(6.dp))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Box {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .alpha(if (hasSelection) 1f else 0.35f)
                            .clickable(enabled = hasSelection) { showQuickEditMenu = true },
                        contentAlignment = Alignment.Center
                    ) {
                        PixelLabIcon(R.drawable.pl_quick_edit, "Quick Edit", LumaColors.AccentBlue, Modifier.size(18.dp))
                    }
                    DropdownMenu(
                        expanded = showQuickEditMenu,
                        onDismissRequest = { showQuickEditMenu = false },
                        containerColor = Color(0xFF222222)
                    ) {
                        FlatMenuRow("Edit", R.drawable.pl_controls_edit) { showQuickEditMenu = false; onQuickEditText() }
                        FlatMenuRow("Copy", R.drawable.pl_controls_copy) { showQuickEditMenu = false; onQuickCopy() }
                        FlatMenuRow("To Front", R.drawable.pl_controls_object_front) { showQuickEditMenu = false; onQuickToFront() }
                        FlatMenuRow("To Back", R.drawable.pl_controls_object_back) { showQuickEditMenu = false; onQuickToBack() }
                    }
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(Color(0xFF3A3A3A))
                )

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .alpha(if (hasSelection) 1f else 0.35f)
                        .clickable(enabled = hasSelection, onClick = onDeleteSelected),
                    contentAlignment = Alignment.Center
                ) {
                    PixelLabIcon(R.drawable.pl_quick_delete, "Delete", LumaColors.AccentBlue, Modifier.size(18.dp))
                }
            }

            // Center spacer between quick actions and history/view controls
            Spacer(modifier = Modifier.weight(1f))

            // Right: Undo, Redo, Zoom+%, Grid, Scale/Ruler, Layers
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .alpha(if (canUndo) 1f else 0.35f)
                        .clickable(enabled = canUndo, onClick = onUndo),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LumaLabIcons.Undo,
                        contentDescription = "Undo",
                        tint = if (canUndo) Color.White else LumaColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .alpha(if (canRedo) 1f else 0.35f)
                        .clickable(enabled = canRedo, onClick = onRedo),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LumaLabIcons.Redo,
                        contentDescription = "Redo",
                        tint = if (canRedo) Color.White else LumaColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (isZoomMode) Color(0xFF162B4D) else Color.Transparent)
                        .border(
                            width = if (isZoomMode) 1.dp else 0.dp,
                            color = if (isZoomMode) Color(0xFF2680EB) else Color.Transparent,
                            shape = RoundedCornerShape(5.dp)
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .combinedClickable(
                                onClick = onToggleZoom,
                                onLongClick = onResetZoom
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        PixelLabIcon(
                            R.drawable.pl_action_zoom,
                            "Zoom",
                            if (isZoomMode) Color(0xFF2680EB) else Color.White,
                            Modifier.size(18.dp)
                        )
                    }
                    if (isZoomMode || zoomPercent != 100) {
                        Text(
                            text = "$zoomPercent%",
                            color = Color(0xFF2680EB),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier
                                .clickable(onClick = onResetZoom)
                                .padding(end = 5.dp, top = 5.dp, bottom = 5.dp)
                        )
                    }
                }

                TopFlatIconBtn(R.drawable.pl_grid24, "Grid", isGridEnabled, iconSize = 19, onClick = onToggleGrid)

                // Scale / Ruler icon right beside Grid: short tap toggles rulers, long press opens unit menu
                Box {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (isRulerEnabled) Color(0xFF162B4D) else Color.Transparent)
                            .combinedClickable(
                                onClick = onToggleRuler,
                                onLongClick = { showRulerUnitPopup = true }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = LumaLabIcons.Ruler,
                            contentDescription = "Scale / Ruler",
                            tint = if (isRulerEnabled) Color(0xFF2680EB) else Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = showRulerUnitPopup,
                        onDismissRequest = { showRulerUnitPopup = false },
                        containerColor = Color(0xFF222222)
                    ) {
                        RulerUnit.entries.forEach { u ->
                            val active = u == rulerUnit
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${u.label} (${u.shortLabel})",
                                        color = if (active) Color(0xFF2680EB) else Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = LumaLabIcons.Ruler,
                                        contentDescription = null,
                                        tint = if (active) Color(0xFF2680EB) else Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                trailingIcon = if (active) {
                                    {
                                        Icon(
                                            imageVector = LumaLabIcons.Check,
                                            contentDescription = "Active",
                                            tint = Color(0xFF2680EB),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                onClick = {
                                    showRulerUnitPopup = false
                                    onSelectRulerUnit(u)
                                }
                            )
                        }
                    }
                }

                TopFlatIconBtn(R.drawable.pl_actions_layers, "Layers", isLayerDrawerOpen, iconSize = 19, onClick = onToggleLayers)
            }
        }

        FlatHDivider()
    }
}

@Composable
private fun TopFlatIconBtn(
    @DrawableRes resId: Int,
    contentDescription: String,
    active: Boolean,
    enabled: Boolean = true,
    iconSize: Int = 20,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        PixelLabIcon(
            resId = resId,
            contentDescription = contentDescription,
            tint = if (active) Color(0xFF2680EB) else Color.White,
            modifier = Modifier.size(iconSize.dp)
        )
    }
}

@Composable
private fun FlatMenuRow(
    title: String,
    @DrawableRes iconRes: Int?,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = { Text(title, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = iconRes?.let { { PixelLabIcon(it, null, Color.White, Modifier.size(17.dp)) } },
        onClick = onClick
    )
}

@Composable
private fun CompactOverflowRow(
    title: String,
    @DrawableRes resId: Int? = null,
    vectorIcon: ImageVector? = null,
    tint: Color = Color.White,
    trailingCheck: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when {
            resId != null -> PixelLabIcon(resId, null, tint, Modifier.size(17.dp))
            vectorIcon != null -> Icon(vectorIcon, null, tint = tint, modifier = Modifier.size(17.dp))
        }
        Text(
            text = title,
            color = tint,
            fontSize = 14.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.weight(1f)
        )
        if (trailingCheck) {
            Icon(LumaLabIcons.Check, "Enabled", tint = Color(0xFF2680EB), modifier = Modifier.size(16.dp))
        }
    }
}
