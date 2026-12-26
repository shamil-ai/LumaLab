package org.lumalab.app.ui.components

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Build
import android.view.Surface
import android.view.TextureView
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
    multiSelectCount: Int = 0,
    clipboardCount: Int = 0,
    canUndo: Boolean,
    canRedo: Boolean,
    isZoomMode: Boolean,
    autoResetZoomOnOff: Boolean,
    zoomPercent: Int,
    zoomPercentFlow: kotlinx.coroutines.flow.StateFlow<Int>? = null,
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
    onImportFile: () -> Unit = {},
    currentProjectName: String? = null,
    onSaveCurrentProject: () -> Unit = {},
    onSaveProject: () -> Unit,
    onSaveAsLlp: () -> Unit = {},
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
    autoCheckUpdatesEnabled: Boolean = true,
    isCheckingUpdates: Boolean = false,
    updateCheckStatusText: String = "",
    onToggleAutoCheckUpdates: () -> Unit = {},
    isPrintBleedEnabled: Boolean = false,
    onTogglePrintBleed: () -> Unit = {},
    onOpenQrGenerator: () -> Unit = {},
    onOpenBrandKit: () -> Unit = {},
    onOpenTemplateStore: () -> Unit = {},
    onOpenBulkGenerator: () -> Unit = {},
    onOpenMagicResize: () -> Unit = {},
    onExitApp: () -> Unit,
    onQuickCopy: () -> Unit,
    onCopyToClipboard: () -> Unit = {},
    onPasteFromClipboard: () -> Unit = {},
    onPasteInPlace: () -> Unit = {},
    onPasteCentered: () -> Unit = {},
    onClearClipboard: () -> Unit = {},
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
    var showPasteMenu by remember { mutableStateOf(false) }
    var showClearClipConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black)
    ) {
        // ROW 1 (48dp, #000000): +, Save, Copy, Paste(badge), Share, ✦ AI, ⋮
        val canCopyNow = hasSelection || multiSelectCount > 0
        val hasClipboard = clipboardCount > 0
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(Color.Black)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Box {
                TopFlatIconBtn(R.drawable.pl_ic_add, "Add", showAddMenu, iconSize = 21) { showAddMenu = true }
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
                    FlatHDivider()
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text("Import File", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(".llp, .plp, .pptx, .docx, .pdf, .psd, .svg...", color = Color(0xFFA1A1AA), fontSize = 10.sp)
                            }
                        },
                        leadingIcon = { Icon(LumaLabIcons.FolderIcon, null, tint = Color.White, modifier = Modifier.size(17.dp)) },
                        onClick = { showAddMenu = false; onImportFile() }
                    )
                    FlatHDivider()
                    FlatMenuRow("Quotes", R.drawable.pl_controls_quote) { showAddMenu = false; onOpenQuotes() }
                }
            }

            Box {
                TopFlatIconBtn(R.drawable.pl_action_save, "Save", showSaveMenu, iconSize = 21) { showSaveMenu = true }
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
                    FlatHDivider()
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text("Save as .llp", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text("Save & share LumaLab project (.llp)", color = Color(0xFFA1A1AA), fontSize = 11.sp, maxLines = 1)
                            }
                        },
                        leadingIcon = {
                            PixelLabIcon(R.drawable.pl_ic_share, "Save as .llp", Color.White, Modifier.size(18.dp))
                        },
                        onClick = { showSaveMenu = false; onSaveAsLlp() }
                    )
                }
            }

            // Global Cross-Canvas/Project Copy
            Box(
                modifier = Modifier
                    .size(width = 30.dp, height = 32.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (canCopyNow) Color(0xFF1A1B20) else Color.Transparent)
                    .border(0.8.dp, if (canCopyNow) Color(0xFF333642) else Color.Transparent, RoundedCornerShape(6.dp))
                    .alpha(if (canCopyNow) 1f else 0.42f)
                    .clickable(onClick = onCopyToClipboard),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = LumaLabIcons.Copy,
                    contentDescription = "Copy",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Global Cross-Canvas/Project Paste with live count badge
            Box {
                Box(
                    modifier = Modifier
                        .height(32.dp)
                        .widthIn(min = 32.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (hasClipboard) Color(0xFF262626) else Color.Transparent)
                        .border(
                            width = if (hasClipboard) 1.dp else 0.8.dp,
                            color = if (hasClipboard) Color(0xFF737373) else Color(0xFF2A2A30),
                            shape = RoundedCornerShape(6.dp)
                        )
                        .alpha(if (hasClipboard) 1f else 0.42f)
                        .combinedClickable(
                            onClick = onPasteFromClipboard,
                            onLongClick = { if (hasClipboard) showPasteMenu = true }
                        )
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = LumaLabIcons.Paste,
                            contentDescription = "Paste",
                            tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                        if (hasClipboard) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color(0xFF262626))
                                    .border(0.8.dp, Color(0xFF737373), CircleShape)
                                    .padding(horizontal = 4.dp, vertical = 0.5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$clipboardCount",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    lineHeight = 10.sp
                                )
                            }
                        }
                    }
                }

                DropdownMenu(
                    expanded = showPasteMenu,
                    onDismissRequest = { showPasteMenu = false },
                    containerColor = Color(0xFF222222)
                ) {
                    DropdownMenuItem(
                        text = { Text("Paste Here", color = Color.White, fontSize = 13.sp) },
                        leadingIcon = { Icon(LumaLabIcons.Paste, null, tint = Color.White, modifier = Modifier.size(16.dp)) },
                        onClick = { showPasteMenu = false; onPasteInPlace() }
                    )
                    DropdownMenuItem(
                        text = { Text("Paste Centered", color = Color.White, fontSize = 13.sp) },
                        leadingIcon = { Icon(LumaLabIcons.Paste, null, tint = Color.White, modifier = Modifier.size(16.dp)) },
                        onClick = { showPasteMenu = false; onPasteCentered() }
                    )
                    FlatHDivider()
                    DropdownMenuItem(
                        text = { Text("Clear Clipboard", color = Color(0xFFF87171), fontSize = 13.sp) },
                        leadingIcon = { Icon(LumaLabIcons.Delete, null, tint = Color(0xFFF87171), modifier = Modifier.size(16.dp)) },
                        onClick = { showPasteMenu = false; showClearClipConfirm = true }
                    )
                }
            }

            TopFlatIconBtn(R.drawable.pl_ic_share, "Share", false, iconSize = 21, onClick = onShare)

            Box(
                modifier = Modifier
                    .height(27.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF262626))
                    .border(1.dp, Color(0xFF737373), RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenAiStudio)
                    .padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("✦ AI", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            }

            Box {
                TopFlatIconBtn(R.drawable.pl_action_menu, "More", showMoreMenu, iconSize = 21) { showMoreMenu = true }
                    DropdownMenu(
                    expanded = showMoreMenu,
                    onDismissRequest = { showMoreMenu = false },
                    containerColor = Color(0xFF222222),
                    modifier = Modifier.widthIn(min = 210.dp, max = 260.dp)
                ) {
                    CompactOverflowRow("Use Image From Gallery", resId = R.drawable.pl_controls_gallery) {
                        showMoreMenu = false; onUseGalleryBg()
                    }
                    FlatHDivider()
                    CompactOverflowRow("Fullscreen", vectorIcon = LumaLabIcons.Fullscreen) {
                        showMoreMenu = false; onToggleFullscreen()
                    }
                    FlatHDivider()
                    CompactOverflowRow("Quotes", resId = R.drawable.pl_controls_quote) {
                        showMoreMenu = false; onOpenQuotes()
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
                    CompactOverflowRow("Open / Import File", vectorIcon = LumaLabIcons.FolderIcon) {
                        showMoreMenu = false; onOpenStorageImporter()
                    }
                    FlatHDivider()
                    CompactOverflowRow("Pages (Multi-Page)", vectorIcon = LumaLabIcons.PagesIcon) {
                        showMoreMenu = false; onOpenPages()
                    }
                    FlatHDivider()
                    CompactOverflowRow(
                        title = "Print Bleed (3mm)",
                        vectorIcon = LumaLabIcons.PrintBleed,
                        tint = if (isPrintBleedEnabled) LumaColors.AccentBlue else Color.White,
                        trailingCheck = isPrintBleedEnabled
                    ) {
                        onTogglePrintBleed()
                    }
                    FlatHDivider()
                    CompactOverflowRow("QR & UPI Code", vectorIcon = LumaLabIcons.QrCode) {
                        showMoreMenu = false; onOpenQrGenerator()
                    }
                    FlatHDivider()
                    CompactOverflowRow("Bulk Export (CSV)", vectorIcon = LumaLabIcons.PagesIcon) {
                        showMoreMenu = false; onOpenBulkGenerator()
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
                    CompactOverflowRow(
                        title = if (isCheckingUpdates) "Checking for Updates…" else "Check for Updates",
                        subtitle = updateCheckStatusText.ifBlank { "v${org.lumalab.app.BuildConfig.VERSION_NAME}" },
                        resId = R.drawable.pl_reset_24,
                        tint = if (isCheckingUpdates) LumaColors.AccentBlue else Color.White
                    ) {
                        showMoreMenu = false; onCheckForUpdates()
                    }
                    FlatHDivider()
                    CompactOverflowRow(
                        title = "Auto-Check Updates",
                        vectorIcon = LumaLabIcons.Info,
                        tint = if (autoCheckUpdatesEnabled) LumaColors.AccentBlue else Color.White,
                        trailingCheck = autoCheckUpdatesEnabled
                    ) {
                        onToggleAutoCheckUpdates()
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
                        PixelLabIcon(R.drawable.pl_quick_edit, "Quick Edit", Color.White, Modifier.size(18.dp))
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
                        .size(30.dp)
                        .alpha(if (hasSelection) 1f else 0.35f)
                        .clickable(enabled = hasSelection, onClick = onDeleteSelected),
                    contentAlignment = Alignment.Center
                ) {
                    PixelLabIcon(R.drawable.pl_quick_delete, "Delete", Color.White, Modifier.size(17.dp))
                }
            }

            // Center pixel-fitted 1.0x looping logo video between quick actions and history/view controls
            ToolbarLogoLoopView(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .padding(horizontal = 6.dp)
            )

            // Right: Undo, Redo, Zoom+%, Grid, Scale/Ruler, Layers
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(min = 34.dp)
                        .fillMaxHeight()
                        .alpha(if (canUndo) 1f else 0.35f)
                        .clickable(enabled = canUndo, onClick = onUndo),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LumaLabIcons.Undo,
                        contentDescription = "Undo",
                        tint = if (canUndo) Color.White else LumaColors.TextSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .widthIn(min = 34.dp)
                        .fillMaxHeight()
                        .alpha(if (canRedo) 1f else 0.35f)
                        .clickable(enabled = canRedo, onClick = onRedo),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LumaLabIcons.Redo,
                        contentDescription = "Redo",
                        tint = if (canRedo) Color.White else LumaColors.TextSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                }

                TopZoomControl(
                    isZoomMode = isZoomMode,
                    fallbackZoomPercent = zoomPercent,
                    zoomPercentFlow = zoomPercentFlow,
                    onToggleZoom = onToggleZoom,
                    onResetZoom = onResetZoom
                )

                TopFlatIconBtn(R.drawable.pl_grid24, "Grid", isGridEnabled, iconSize = 18, onClick = onToggleGrid)

                // Scale / Ruler icon right beside Grid: short tap toggles rulers, long press opens unit menu
                Box {
                    Box(
                        modifier = Modifier
                            .size(29.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (isRulerEnabled) Color(0xFF262626) else Color.Transparent)
                            .border(
                                width = if (isRulerEnabled) 1.dp else 0.dp,
                                color = if (isRulerEnabled) Color(0xFF737373) else Color.Transparent,
                                shape = RoundedCornerShape(5.dp)
                            )
                            .combinedClickable(
                                onClick = onToggleRuler,
                                onLongClick = { showRulerUnitPopup = true }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = LumaLabIcons.Ruler,
                            contentDescription = "Scale / Ruler",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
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
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = LumaLabIcons.Ruler,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                trailingIcon = if (active) {
                                    {
                                        Icon(
                                            imageVector = LumaLabIcons.Check,
                                            contentDescription = "Active",
                                            tint = Color.White,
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

    if (showClearClipConfirm) {
        BackConfirmAlertDialog(
            title = "Confirmation :",
            message = "Clear copied layers from the clipboard?",
            confirmLabel = "CLEAR",
            cancelLabel = "CANCEL",
            onDismissCancel = { showClearClipConfirm = false },
            onConfirmBack = {
                showClearClipConfirm = false
                onClearClipboard()
            }
        )
    }
}

@Composable
private fun ToolbarLogoLoopView(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val mediaPlayerRef = remember { mutableStateOf<MediaPlayer?>(null) }
    val surfaceRef = remember { mutableStateOf<Surface?>(null) }
    val isPrepared = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val isResumed = remember { java.util.concurrent.atomic.AtomicBoolean(true) }
    var videoAspectRatio by remember { mutableFloatStateOf(214f / 140f) }

    fun releasePlayer() {
        isPrepared.set(false)
        runCatching { mediaPlayerRef.value?.setSurface(null) }
        runCatching { mediaPlayerRef.value?.stop() }
        runCatching { mediaPlayerRef.value?.release() }
        mediaPlayerRef.value = null
        runCatching { surfaceRef.value?.release() }
        surfaceRef.value = null
    }

    fun startLoopOnSurface(st: SurfaceTexture) {
        releasePlayer()
        runCatching {
            val surface = Surface(st)
            surfaceRef.value = surface
            val afd = context.resources.openRawResourceFd(R.raw.logo_toolbar_loop)
            val mp = MediaPlayer().apply {
                isLooping = true
                setVolume(0f, 0f)
                setSurface(surface)
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                setOnVideoSizeChangedListener { _, w, h ->
                    if (w > 0 && h > 0) {
                        videoAspectRatio = (w.toFloat() / h.toFloat()).coerceIn(0.5f, 3.0f)
                    }
                }
                setOnPreparedListener { player ->
                    val vw = player.videoWidth
                    val vh = player.videoHeight
                    if (vw > 0 && vh > 0) {
                        videoAspectRatio = (vw.toFloat() / vh.toFloat()).coerceIn(0.5f, 3.0f)
                    }
                    isPrepared.set(true)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        runCatching { player.playbackParams = player.playbackParams.setSpeed(1.0f) }
                    }
                    if (isResumed.get()) {
                        runCatching { player.start() }
                    }
                }
                setOnErrorListener { _, _, _ -> true }
                prepareAsync()
            }
            mediaPlayerRef.value = mp
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isResumed.set(true)
                    val mp = mediaPlayerRef.value
                    if (mp != null && isPrepared.get()) {
                        runCatching { if (!mp.isPlaying) mp.start() }
                    }
                }
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> {
                    isResumed.set(false)
                    val mp = mediaPlayerRef.value
                    if (mp != null) {
                        runCatching { if (mp.isPlaying) mp.pause() }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            releasePlayer()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .background(Color.Black)
            .clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        val maxW = maxWidth
        val maxH = maxHeight
        if (maxW > 16.dp && maxH > 12.dp) {
            val maxWPx = with(density) { maxW.toPx() }
            val maxHPx = with(density) { maxH.toPx() }
            val fitWByHeightPx = maxHPx * videoAspectRatio
            val targetWPx = minOf(maxWPx, fitWByHeightPx)
            val targetHPx = targetWPx / videoAspectRatio
            val targetWDp = with(density) { targetWPx.toDp() }
            val targetHDp = with(density) { targetHPx.toDp() }

            AndroidView(
                modifier = Modifier
                    .size(width = targetWDp, height = targetHDp)
                    .background(Color.Black),
                factory = { ctx ->
                    TextureView(ctx).apply {
                        isOpaque = true
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                                startLoopOnSurface(st)
                            }

                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit

                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                releasePlayer()
                                return true
                            }

                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                        }
                        if (isAvailable) {
                            surfaceTexture?.let { startLoopOnSurface(it) }
                        }
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopZoomControl(
    isZoomMode: Boolean,
    fallbackZoomPercent: Int,
    zoomPercentFlow: kotlinx.coroutines.flow.StateFlow<Int>?,
    onToggleZoom: () -> Unit,
    onResetZoom: () -> Unit
) {
    val zoomPercent by (zoomPercentFlow?.collectAsState() ?: remember(fallbackZoomPercent) { mutableIntStateOf(fallbackZoomPercent) })
    if (isZoomMode) {
        Row(
            modifier = Modifier
                .height(30.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .widthIn(min = 26.dp)
                    .fillMaxHeight()
                    .combinedClickable(
                        onClick = onToggleZoom,
                        onDoubleClick = onResetZoom,
                        onLongClick = onResetZoom
                    ),
                contentAlignment = Alignment.Center
            ) {
                PixelLabIcon(
                    R.drawable.pl_action_zoom,
                    "Zoom Mode ON",
                    Color(0xFF111111),
                    Modifier.size(16.dp)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .combinedClickable(
                        onClick = onResetZoom,
                        onDoubleClick = onResetZoom
                    )
                    .padding(end = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$zoomPercent%",
                    color = Color(0xFF111111),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    } else {
        Row(
            modifier = Modifier
                .height(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1E1E1E)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .widthIn(min = 32.dp)
                    .fillMaxHeight()
                    .combinedClickable(
                        onClick = onToggleZoom,
                        onDoubleClick = onResetZoom,
                        onLongClick = onResetZoom
                    ),
                contentAlignment = Alignment.Center
            ) {
                PixelLabIcon(
                    R.drawable.pl_action_zoom,
                    "Zoom",
                    Color(0xFFC4C8D0),
                    Modifier.size(16.dp)
                )
            }
            if (zoomPercent != 100) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .combinedClickable(
                            onClick = onResetZoom,
                            onDoubleClick = onResetZoom
                        )
                        .padding(start = 1.dp, end = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$zoomPercent%",
                        color = Color(0xFFE2E8F0),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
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
            .widthIn(min = 36.dp)
            .fillMaxHeight()
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(29.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(if (active) Color(0xFF262626) else Color.Transparent)
                .border(
                    width = if (active) 1.dp else 0.dp,
                    color = if (active) Color(0xFF737373) else Color.Transparent,
                    shape = RoundedCornerShape(5.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            PixelLabIcon(
                resId = resId,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(iconSize.dp)
            )
        }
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
    subtitle: String? = null,
    @DrawableRes resId: Int? = null,
    vectorIcon: ImageVector? = null,
    tint: Color = Color.White,
    trailingCheck: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = if (subtitle != null) 5.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when {
            resId != null -> PixelLabIcon(resId, null, tint, Modifier.size(17.dp))
            vectorIcon != null -> Icon(vectorIcon, null, tint = tint, modifier = Modifier.size(17.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = tint,
                fontSize = 14.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = Color(0xFF94A3B8),
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailingCheck) {
            Icon(LumaLabIcons.Check, "Enabled", tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}
