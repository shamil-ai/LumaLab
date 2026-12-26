package org.lumalab.app.ui.components
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyRowItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.*
import org.lumalab.app.R
import org.lumalab.app.engine.CustomAssetLibrary
import org.lumalab.app.engine.CustomBrushPreset
import org.lumalab.app.engine.AssetMediaItem
import org.lumalab.app.engine.BitmapUtils
import org.lumalab.app.engine.BuiltInPresets
import org.lumalab.app.engine.CanvasRenderer
import org.lumalab.app.engine.LumaAnalytics
import org.lumalab.app.engine.OfflineBgRemover
import org.lumalab.app.engine.PlabPreset
import org.lumalab.app.engine.PosterPreset
import org.lumalab.app.engine.ProAdjustmentEngine
import org.lumalab.app.model.*
import org.lumalab.app.state.LiveTransformPreview
import org.lumalab.app.state.LumaUiState
import org.lumalab.app.state.ToolKey
import org.lumalab.app.engine.MaskRenderer
import org.lumalab.app.engine.MetalGlass3DEngine
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.icons.ProStudioIcons
import org.lumalab.app.ui.icons.PixelLabIcon
import org.lumalab.app.ui.theme.FlatHDivider
import org.lumalab.app.ui.theme.FlatVDivider
import org.lumalab.app.ui.theme.LumaColors
import org.lumalab.app.ui.theme.PixelLabFlatButton
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun BottomGlassDock(
    project: ProjectState,
    ui: LumaUiState,
    selectedBezierIndex: Int?,
    onSelectBezierIndex: (Int?) -> Unit,
    onSelectTab: (BottomTab) -> Unit,
    onToggleTool: (ToolKey) -> Unit,
    onApplyToolDrawer: () -> Unit,
    onCancelToolDrawer: () -> Unit,
    onAddText: () -> Unit,
    onEditText: (String) -> Unit,
    onOpenProjectBrowser: () -> Unit,
    onStartDefaultProject: () -> Unit = {},
    onOpenProAdjust: (forLayer: Boolean) -> Unit,
    onOpenEraseEditor: () -> Unit,
    onOpenModernErase: () -> Unit,
    onOpenMaskMode: (Boolean) -> Unit,
    onOpenEraseColorLoupe: (ruleIndex: Int) -> Unit = {},
    onCloseMaskMode: () -> Unit,
    onSelectMaskTab: (Int) -> Unit = {},
    onUpdateShapeMask: (ShapeMaskConfig, Boolean) -> Unit,
    onUpdateBezierMask: (BezierMaskConfig, Boolean) -> Unit,
    onUpdateRasterMask: (RasterMaskConfig) -> Unit = {},
    onUpdateMaskBrush: (size: Float?, hardness: Float?, reveal: Boolean?) -> Unit = { _, _, _ -> },
    onClearRasterMask: () -> Unit = {},
    onToggleFilterBrush: (isGlobal: Boolean) -> Unit = {},
    onUpdateFilterBrush: (size: Float?, eraser: Boolean?) -> Unit = { _, _ -> },
    onClearFilterBrush: (isGlobal: Boolean) -> Unit = {},
    onPickTexture: () -> Unit,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateText: (recordHistory: Boolean, (TextLayer) -> TextLayer) -> Unit,
    onUpdateLayer: (recordHistory: Boolean, (CanvasLayer) -> CanvasLayer) -> Unit,
    onUpdateShape: (recordHistory: Boolean, (ShapeLayer) -> ShapeLayer) -> Unit,
    onUpdateImage: (recordHistory: Boolean, (ImageLayer) -> ImageLayer) -> Unit,
    onUpdateTransform: (x: Float?, y: Float?, scaleX: Float?, scaleY: Float?, rotation: Float?, recordHistory: Boolean) -> Unit,
    liveTransform: LiveTransformPreview? = null,
    liveTransformFlow: kotlinx.coroutines.flow.StateFlow<LiveTransformPreview?>? = null,
    onUpdateLiveTransform: (layerId: String, x: Float, y: Float, scaleX: Float, scaleY: Float, rotation: Float, pendingTextFontSize: Float?) -> Unit = { _, _, _, _, _, _, _ -> },
    onCommitLiveTransform: () -> Unit = {},
    onDuplicateSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onToFrontSelected: () -> Unit,
    onToBackSelected: () -> Unit,
    onAlignRelative: (Float?, Float?, Int) -> Unit,
    onDistributeLayers: (Int, Int, Float?) -> Unit = { _, _, _ -> },
    onImportImage: () -> Unit,
    onReselectImage: () -> Unit,
    onOpenCrop: () -> Unit,
    onAddShape: (ShapeType) -> Unit,
    onOpenStickers: () -> Unit,
    onAddStickerItem: (AssetMediaItem) -> Unit,
    onAddCustomSticker: (String, String) -> Unit = { _, _ -> },
    onOpenBezierCreator: () -> Unit,
    onSetBezierEditMode: (Int) -> Unit,
    onToggleBezierTextMode: () -> Unit = {},
    onOpenBezierFontDialog: () -> Unit = {},
    onSelectBezierNode: (Int?) -> Unit,
    onUpdateBezierLayer: (recordHistory: Boolean, (BezierLayer) -> BezierLayer) -> Unit,
    onOpenArrowCreator: () -> Unit,
    onUpdateArrowLayer: (recordHistory: Boolean, (ArrowLayer) -> ArrowLayer) -> Unit,
    onUpdateVectorLayer: (recordHistory: Boolean, (VectorLayer) -> VectorLayer) -> Unit = { _, _ -> },
    onOpenImageTrace: (isColor: Boolean) -> Unit = {},
    onUpdateVectorizeParams: (VectorizeMode?, Int?, Float?, Boolean?, Float?, Boolean?, Float?, Boolean?, Boolean?, Float?) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onApplyVectorize: () -> Unit = {},
    onApplyVectorizeAndEditNodes: () -> Unit = {},
    onConvertLayerToEditNodes: (String) -> Unit = {},
    onSelectSiblingBezier: (Int) -> Unit = {},
    onSaveVectorSvg: (ExportFormat) -> Unit = {},
    onEnterDrawMode: () -> Unit,
    onExitDrawMode: (commit: Boolean) -> Unit,
    onUpdateBrush: (
        color: Int?,
        size: Float?,
        isEraser: Boolean?,
        smoothness: Float?,
        fillInside: Boolean?,
        isDashed: Boolean?,
        isNeon: Boolean?,
        neonRadius: Float?
    ) -> Unit,
    onUndoDrawStroke: () -> Unit,
    onSetBackground: (CanvasBackground) -> Unit,
    onOpenImageSize: () -> Unit,
    onOpenBgCrop: () -> Unit = {},
    onOpenBgGallery: () -> Unit,
    onPickBgFromGallery: () -> Unit,
    onPickBgFromCamera: () -> Unit,
    onRotateCanvas90: () -> Unit = {},
    onUpdateEffects: (recordHistory: Boolean, (GlobalEffects) -> GlobalEffects) -> Unit,
    onApplyPreset: (PosterPreset) -> Unit,
    onApplyPlabPreset: (PlabPreset) -> Unit,
    onResizeCanvas: (Int, Int) -> Unit = { _, _ -> },
    onOpenTextStylesBrowser: () -> Unit = {},
    onSaveTextStyle: () -> Unit = {},
    onUngroupLayer: (String) -> Unit = {},
    onEditInsideGroup: (String) -> Unit = {},
    onSelectParentGroup: (String) -> Unit = {},
    onOpenProSuiteDialog: (org.lumalab.app.ui.dialogs.ProSuiteDialogType) -> Unit = {},
    onAutoFitTextFontSize: () -> Unit = {},
    onPickDesignerIcon: (org.lumalab.app.assets.DesignerVectorIcon) -> Unit = {},
    onCommitEditedImageBitmap: (String, Bitmap) -> Unit = { _, _ -> },
    onOpenTextFrame: () -> Unit = {},
    onAddLinkedTextFrame: () -> Unit = {},
    onLinkFramesFlow: (Set<String>) -> Unit = {},
    onUnlinkFrameFlow: () -> Unit = {},
    onUpdateInShapeText: (Boolean, Boolean, (ShapeInTextConfig) -> ShapeInTextConfig) -> Unit = { _, _, _ -> },
    onOpenInShapeFontDialog: () -> Unit = {},
    onSelectLayerById: (String) -> Unit = {},
    onTogglePreviewMode: () -> Unit = {},
    onUpdateGridConfig: ((GridConfig) -> GridConfig) -> Unit = {},
    onInsertColumnBreak: () -> Unit = {},
    onInsertBoxBreak: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val selectedLayer = project.selectedLayer
    val currentProject by rememberUpdatedState(project)

    // Hoisted horizontal strip scroll states so opening/closing ANY tool NEVER resets toolbar scroll position!
    val presetsStripState = rememberScrollState()
    val textStripState = rememberScrollState()
    val elementsUnselectedStripState = rememberScrollState()
    val imageStripState = rememberScrollState()
    val shapeStripState = rememberScrollState()
    val otherElementStripState = rememberScrollState()
    val groupStripState = rememberScrollState()
    var showStickerDownloadsManager by remember { mutableStateOf(false) }
    var showStickerAssetSettings by remember { mutableStateOf(false) }
    var stickerNavRequest by remember { mutableStateOf<AssetNavigateRequest?>(null) }
    val bgStripState = rememberScrollState()
    val fxStripState = rememberScrollState()

    val renderEyedropperBitmap: () -> Bitmap? = remember {
        {
            val proj = currentProject
            runCatching {
                val maxSide = maxOf(proj.canvasWidth, proj.canvasHeight).coerceAtLeast(1)
                val s = (640f / maxSide).coerceAtMost(1f)
                val w = (proj.canvasWidth * s).roundToInt().coerceAtLeast(32)
                val h = (proj.canvasHeight * s).roundToInt().coerceAtLeast(32)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = AndroidCanvas(bmp)
                c.scale(w.toFloat() / proj.canvasWidth, h.toFloat() / proj.canvasHeight)
                CanvasRenderer.renderProject(c, proj, 640)
                bmp
            }.getOrNull()
        }
    }

    val buildEyedropperSources: () -> List<EyedropperSource> = remember {
        {
            val proj = currentProject
            buildList {
                add(
                    EyedropperSource("bg", "BG") {
                        runCatching { CanvasRenderer.renderBackgroundBitmap(proj, 720) }.getOrNull()
                    }
                )
                proj.layers.forEach { layer ->
                    add(
                        EyedropperSource(layer.id, layer.name) {
                            runCatching {
                                CanvasRenderer.renderLayerToBitmap(layer, proj.canvasWidth, proj.canvasHeight, 720)
                            }.getOrNull()
                        }
                    )
                }
            }
        }
    }

    val isLightroomDockAdjust = (ui.activeTool == ToolKey.FX_ADJUST) ||
        (ui.activeTool == ToolKey.LAYER_ADJUST && UniversalLayerToolHelper.supportsLayerAdjust(selectedLayer))

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(LumaColors.PureBlack)
            .padding(bottom = if (isLightroomDockAdjust) 0.dp else 4.dp)
    ) {
        FlatHDivider()
        when {
            // 0A. Lightroom-Style Expandable Dock Adjust Panel
            isLightroomDockAdjust -> {
                val isLayerAdj = ui.activeTool == ToolKey.LAYER_ADJUST &&
                    UniversalLayerToolHelper.supportsLayerAdjust(selectedLayer)
                val currentAdj = if (isLayerAdj) {
                    UniversalLayerToolHelper.getAdjustments(selectedLayer)
                } else {
                    project.globalEffects.proAdjustments
                }
                LightroomAdjustDockPanel(
                    title = if (isLayerAdj) "Layer Adjust" else "Adjust",
                    adjustments = currentAdj,
                    onRequestSampleBitmap = {
                        if (isLayerAdj) {
                            runCatching { CanvasRenderer.prepareAdjustmentPreviewBitmap(project, true) }.getOrNull()
                        } else {
                            renderEyedropperBitmap()
                        }
                    },
                    onBeginGesture = onBeginGesture,
                    onEndGesture = onEndGesture,
                    onUpdateAdjustments = { next ->
                        if (isLayerAdj && selectedLayer != null) {
                            onUpdateLayer(false) { l -> UniversalLayerToolHelper.setAdjustments(l, next) }
                        } else {
                            onUpdateEffects(false) { it.copy(proAdjustments = next) }
                        }
                    },
                    onOpenFullScreenPro = { onOpenProAdjust(isLayerAdj) },
                    onApply = onApplyToolDrawer,
                    onCancel = onCancelToolDrawer
                )
            }
            // 0. 3-Mode Masking Panel (Shape Mask | Bezier Mask | Brush Mask) - Locked 168dp height
            ui.isMaskEditMode && (selectedLayer != null && selectedLayer !is GroupLayer) -> {
                val shapeMask = UniversalLayerToolHelper.getShapeMask(selectedLayer)
                val bezierMask = UniversalLayerToolHelper.getBezierMask(selectedLayer)
                val rasterMask = UniversalLayerToolHelper.getRasterMask(selectedLayer)
                DualMaskPanel(
                    shapeMask = shapeMask,
                    bezierMask = bezierMask,
                    rasterMask = rasterMask,
                    maskTab = ui.maskEditMode,
                    maskBrushSize = ui.maskBrushSize,
                    maskBrushHardness = ui.maskBrushHardness,
                    maskBrushReveal = ui.maskBrushReveal,
                    selectedBezierIndex = selectedBezierIndex,
                    onSwitchTab = { tab -> onSelectMaskTab(tab) },
                    onUpdateShapeMask = onUpdateShapeMask,
                    onUpdateBezierMask = onUpdateBezierMask,
                    onUpdateRasterMask = onUpdateRasterMask,
                    onUpdateMaskBrush = onUpdateMaskBrush,
                    onClearRasterMask = onClearRasterMask,
                    onSelectBezierIndex = onSelectBezierIndex,
                    onBeginGesture = onBeginGesture,
                    onEndGesture = onEndGesture,
                    onDone = onCloseMaskMode
                )
            }
            // 1. Draw Mode Toolbar - Locked 168dp height
            ui.isDrawMode -> {
                DrawModeFlatStrip(
                    ui = ui,
                    renderEyedropperBitmap = renderEyedropperBitmap,
                    buildEyedropperSources = buildEyedropperSources,
                    onUpdateBrush = onUpdateBrush,
                    onUndoStroke = onUndoDrawStroke,
                    onApply = { onExitDrawMode(true) },
                    onCancel = { onExitDrawMode(false) }
                )
            }
            // 2. Active Sub-Tool Panel (smoothly expands upward for multi-slider tools)
            ui.activeTool != ToolKey.NONE -> {
                val expandedMaxHeight = when (ui.activeTool) {
                    ToolKey.TEXT_FORMAT -> 240.dp
                    ToolKey.TEXT_COLOR -> 310.dp
                    ToolKey.LAYER_TEXT_WRAP, ToolKey.TEXT_WRAP, ToolKey.TEXT_COLUMNS, ToolKey.BG_PAGE_LAYOUT -> 225.dp
                    ToolKey.LAYER_LINK -> 285.dp
                    ToolKey.TEXT_ALIGN,
                    ToolKey.LAYER_RELATIVE_POS,
                    ToolKey.TEXT_FILTER,
                    ToolKey.LAYER_FILTER,
                    ToolKey.TEXT_3D_DEPTH,
                    ToolKey.TEXT_3D_SHADOW,
                    ToolKey.TEXT_STROKE,
                    ToolKey.LAYER_STROKE,
                    ToolKey.TEXT_SHADOW,
                    ToolKey.LAYER_SHADOW,
                    ToolKey.TEXT_INNER_SHADOW,
                    ToolKey.LAYER_INNER_SHADOW,
                    ToolKey.TEXT_EMBOSS,
                    ToolKey.LAYER_EMBOSS,
                    ToolKey.LAYER_BLENDING,
                    ToolKey.IMAGE_TO_VECTOR,
                    ToolKey.BEZIER_EDITOR,
                    ToolKey.SHAPE_PICKER,
                    ToolKey.FX_VIGNETTE,
                    ToolKey.FX_NOISE,
                    ToolKey.FX_STRIPES -> 335.dp
                    else -> 230.dp
                }
                DrawerWithConfirmColumn(
                    fixedHeight = 72.dp,
                    maxHeight = expandedMaxHeight,
                    confirmWidth = 48.dp,
                    leftContent = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (ui.activeTool == ToolKey.STICKER_PICKER) Modifier.height(210.dp).padding(horizontal = 8.dp, vertical = 4.dp)
                                    else Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp)
                                ),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            key(selectedLayer?.id ?: "bg", ui.activeTool) {
                            ToolParameterContent(
                                tool = ui.activeTool,
                                ui = ui,
                                project = project,
                                renderEyedropperBitmap = renderEyedropperBitmap,
                                buildEyedropperSources = buildEyedropperSources,
                                onBeginGesture = onBeginGesture,
                                onEndGesture = onEndGesture,
                                onUpdateText = onUpdateText,
                                onUpdateLayer = onUpdateLayer,
                                onUpdateShape = onUpdateShape,
                                onUpdateImage = onUpdateImage,
                                onUpdateBezierLayer = onUpdateBezierLayer,
                                onUpdateArrowLayer = onUpdateArrowLayer,
                                onUpdateVectorLayer = onUpdateVectorLayer,
                                onUpdateVectorizeParams = onUpdateVectorizeParams,
                                onApplyVectorize = onApplyVectorize,
                                onApplyVectorizeAndEditNodes = onApplyVectorizeAndEditNodes,
                                onSelectSiblingBezier = onSelectSiblingBezier,
                                onSaveVectorSvg = onSaveVectorSvg,
                                onSetBezierEditMode = onSetBezierEditMode,
                                onToggleBezierTextMode = onToggleBezierTextMode,
                                onEditBezierText = {
                                    (selectedLayer as? BezierLayer)?.let { onEditText(it.id) }
                                },
                                onOpenBezierFontDialog = onOpenBezierFontDialog,
                                onSelectBezierNode = onSelectBezierNode,
                                onAddStickerItem = onAddStickerItem,
                                onUpdateTransform = onUpdateTransform,
                                liveTransform = liveTransform,
                                liveTransformFlow = liveTransformFlow,
                                onUpdateLiveTransform = onUpdateLiveTransform,
                                onCommitLiveTransform = onCommitLiveTransform,
                                onAlignRelative = onAlignRelative,
                                onDistributeLayers = onDistributeLayers,
                                onAddShape = onAddShape,
                                onPickTexture = onPickTexture,
                                onSetBackground = onSetBackground,
                                onRotateCanvas90 = onRotateCanvas90,
                                onUpdateEffects = onUpdateEffects,
                                onOpenTextStylesBrowser = onOpenTextStylesBrowser,
                                onSaveTextStyle = onSaveTextStyle,
                                onApplyToolDrawer = onApplyToolDrawer,
                                onSwitchTool = onToggleTool,
                                onOpenEraseColorLoupe = onOpenEraseColorLoupe,
                                onToggleFilterBrush = onToggleFilterBrush,
                                onUpdateFilterBrush = onUpdateFilterBrush,
                                onClearFilterBrush = onClearFilterBrush,
                        onAddCustomSticker = onAddCustomSticker,
                        onPickDesignerIcon = onPickDesignerIcon,
                        onOpenProSuiteDialog = onOpenProSuiteDialog,
                        onAutoFitTextFontSize = onAutoFitTextFontSize,
                        onCommitEditedImageBitmap = onCommitEditedImageBitmap,
                        onEditInShapeText = { selectedLayer?.let { onEditText(it.id) } },
                        onOpenInShapeFontDialog = onOpenInShapeFontDialog,
                        onAddLinkedTextFrame = onAddLinkedTextFrame,
                        onLinkFramesFlow = onLinkFramesFlow,
                        onUnlinkFrameFlow = onUnlinkFrameFlow,
                        onUpdateInShapeText = onUpdateInShapeText,
                        onSelectLayerById = onSelectLayerById,
                        onTogglePreviewMode = onTogglePreviewMode,
                        onUpdateGridConfig = onUpdateGridConfig,
                        onInsertColumnBreak = onInsertColumnBreak,
                        onInsertBoxBreak = onInsertBoxBreak,
                        stickerNavRequest = stickerNavRequest,
                        onOpenDownloadsManager = { showStickerDownloadsManager = true },
                        onOpenAssetSettings = { showStickerAssetSettings = true }
                    )
                            }
                        }
                    },
                    rightContent = {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(LumaColors.PureBlack)
                                .padding(vertical = 2.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .clickable(
                                        onClick = {
                                            if (ui.activeTool == ToolKey.IMAGE_TO_VECTOR) onApplyVectorize()
                                            else onApplyToolDrawer()
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                PixelLabIcon(R.drawable.pl_done, "Apply", Color.White, Modifier.size(18.dp))
                            }
                            if (ui.activeTool == ToolKey.STICKER_PICKER) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .background(if (showStickerDownloadsManager) Color(0xFF262626) else Color.Transparent)
                                        .clickable(onClick = { showStickerDownloadsManager = true }),
                                    contentAlignment = Alignment.Center
                                ) {
                                    androidx.compose.material3.Icon(
                                        imageVector = LumaLabIcons.Download,
                                        contentDescription = "Downloads Manager",
                                        tint = Color.White,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                            if (ui.activeTool == ToolKey.BEZIER_EDITOR && selectedLayer is BezierLayer) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .background(if (ui.bezierTextMode) Color(0xFF262626) else Color.Transparent)
                                        .clickable(onClick = onToggleBezierTextMode),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "T",
                                        color = if (ui.bezierTextMode) Color.White else Color(0xFFD4D4D4),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .clickable(onClick = onCancelToolDrawer),
                                contentAlignment = Alignment.Center
                            ) {
                                PixelLabIcon(R.drawable.pl_cancel, "Cancel", Color.White, Modifier.size(16.dp))
                            }
                        }
                    }
                )
            }
            // 3. Horizontal Tool Strip (72dp, pure #000000)
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .background(LumaColors.PureBlack)
                ) {
                    when (ui.activeTab) {
                        BottomTab.PRESETS -> PresetsTabStrip(
                            scrollState = presetsStripState,
                            currentWidth = project.canvasWidth,
                            currentHeight = project.canvasHeight,
                            onResizeCanvas = onResizeCanvas,
                            onOpenProjectBrowser = onOpenProjectBrowser,
                            onStartDefaultProject = onStartDefaultProject
                        )
                        BottomTab.TEXT -> TextToolsStrip(
                            scrollState = textStripState,
                            selectedText = selectedLayer as? TextLayer,
                            activeTool = ui.activeTool,
                            onAddText = onAddText,
                            onOpenTextFrame = onOpenTextFrame,
                            onEditText = onEditText,
                            onToggleTool = onToggleTool,
                            onOpenMask = { onOpenMaskMode(false) },
                            onSelectParentGroup = onSelectParentGroup,
                            onDuplicate = onDuplicateSelected,
                            onDelete = onDeleteSelected,
                            onToFront = onToFrontSelected,
                            onToBack = onToBackSelected
                        )
                        BottomTab.ELEMENTS -> ElementToolsStrip(
                            unselectedScrollState = elementsUnselectedStripState,
                            imageScrollState = imageStripState,
                            shapeScrollState = shapeStripState,
                            otherScrollState = otherElementStripState,
                            groupScrollState = groupStripState,
                            selectedLayer = selectedLayer,
                            groupHasVectorNodes = (selectedLayer as? GroupLayer)?.let { grp ->
                                project.layers.any { it.parentGroupId == grp.id && (it is VectorLayer || it is BezierLayer) }
                            } ?: false,
                            activeTool = ui.activeTool,
                            activeVectorizeMode = ui.vectorizeMode,
                            onOpenStickers = onOpenStickers,
                            onImportImage = onImportImage,
                            onReselectImage = onReselectImage,
                            onOpenCrop = onOpenCrop,
                            onToggleTool = onToggleTool,
                            onOpenImageTrace = onOpenImageTrace,
                            onConvertLayerToEditNodes = onConvertLayerToEditNodes,
                            onEnterDrawMode = onEnterDrawMode,
                            onOpenBezierCreator = onOpenBezierCreator,
                            onOpenArrowCreator = onOpenArrowCreator,
                            onOpenTextFrame = onOpenTextFrame,
                            onEditInShapeText = { selectedLayer?.let { onEditText(it.id) } },
                            onOpenProAdjust = { onOpenProAdjust(true) },
                            onOpenEraseEditor = onOpenEraseEditor,
                            onOpenModernErase = onOpenModernErase,
                            onOpenMask = { onOpenMaskMode(false) },
                            onUngroupLayer = onUngroupLayer,
                            onEditInsideGroup = onEditInsideGroup,
                            onSelectParentGroup = onSelectParentGroup,
                            onOpenProSuiteDialog = onOpenProSuiteDialog,
                            onDuplicate = onDuplicateSelected,
                            onDelete = onDeleteSelected,
                            onToFront = onToFrontSelected,
                            onToBack = onToBackSelected
                        )
                        BottomTab.BACKGROUND -> BackgroundToolsStrip(
                            scrollState = bgStripState,
                            activeTool = ui.activeTool,
                            hasBgImage = project.background is CanvasBackground.Image,
                            onToggleTool = onToggleTool,
                            onSetTransparent = { onSetBackground(CanvasBackground.Transparent) },
                            onOpenImageSize = onOpenImageSize,
                            onOpenBgCrop = onOpenBgCrop,
                            onOpenBgGallery = onOpenBgGallery,
                            onPickGallery = onPickBgFromGallery,
                            onPickCamera = onPickBgFromCamera,
                            onOpenProSuiteDialog = onOpenProSuiteDialog
                        )
                        BottomTab.EFFECTS -> EffectsToolsStrip(
                            scrollState = fxStripState,
                            activeTool = ui.activeTool,
                            effects = project.globalEffects,
                            onToggleTool = onToggleTool,
                            onRotateCanvas90 = onRotateCanvas90,
                            onOpenProAdjust = { onOpenProAdjust(false) }
                        )
                    }
                }
            }
        }

        // 4. Bottom Primary 5-Tab Bar (hidden while fullscreen-footer tool like Lightroom Adjust is active)
        if (!isLightroomDockAdjust) {
            FlatHDivider()
            LiquidGlassTabBar(
                activeTab = ui.activeTab,
                onSelectTab = onSelectTab
            )
        }
    }

    if (showStickerDownloadsManager) {
        DownloadedAssetsManagerDialog(
            onNavigateToFolder = { catId, segs ->
                stickerNavRequest = AssetNavigateRequest(catId, segs)
                showStickerDownloadsManager = false
            },
            onOpenSettings = {
                showStickerDownloadsManager = false
                showStickerAssetSettings = true
            },
            onDismiss = { showStickerDownloadsManager = false }
        )
    }

    if (showStickerAssetSettings) {
        AssetCacheSettingsDialog(
            onOpenDownloadsManager = {
                showStickerAssetSettings = false
                showStickerDownloadsManager = true
            },
            onDismiss = { showStickerAssetSettings = false }
        )
    }
}

@Composable
private fun DualMaskPanel(
    shapeMask: ShapeMaskConfig,
    bezierMask: BezierMaskConfig,
    rasterMask: RasterMaskConfig,
    maskTab: Int,
    maskBrushSize: Float,
    maskBrushHardness: Float,
    maskBrushReveal: Boolean,
    selectedBezierIndex: Int?,
    onSwitchTab: (Int) -> Unit,
    onUpdateShapeMask: (ShapeMaskConfig, Boolean) -> Unit,
    onUpdateBezierMask: (BezierMaskConfig, Boolean) -> Unit,
    onUpdateRasterMask: (RasterMaskConfig) -> Unit,
    onUpdateMaskBrush: (size: Float?, hardness: Float?, reveal: Boolean?) -> Unit,
    onClearRasterMask: () -> Unit,
    onSelectBezierIndex: (Int?) -> Unit,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onDone: () -> Unit
) {
    DrawerWithConfirmColumn(
        fixedHeight = 72.dp,
        confirmWidth = 48.dp,
        leftContent = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PixelLabFlatButton("Shape", maskTab == 0, iconRes = R.drawable.pl_controls_shape_mask) { onSwitchTab(0) }
                        PixelLabFlatButton("Bezier", maskTab == 1, icon = LumaLabIcons.NodePoint) {
                            onUpdateBezierMask(bezierMask.copy(enabled = true), true)
                            onSwitchTab(1)
                        }
                        PixelLabFlatButton("Brush", maskTab == 2, iconRes = R.drawable.pl_controls_draw) {
                            onSwitchTab(2)
                        }
                    }
                }

                when (maskTab) {
                    0 -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ShapeMaskType.entries.forEach { t ->
                                val maskIcon = when (t) {
                                    ShapeMaskType.NONE -> LumaLabIcons.Close
                                    ShapeMaskType.SPLIT -> LumaLabIcons.MaskSplit
                                    ShapeMaskType.MIRROR -> LumaLabIcons.SwapHoriz
                                    ShapeMaskType.CIRCLE -> LumaLabIcons.ShapeCircle
                                    ShapeMaskType.RECTANGLE -> LumaLabIcons.ShapeRect
                                    ShapeMaskType.HEART -> LumaLabIcons.ShapeHeart
                                    ShapeMaskType.STAR -> LumaLabIcons.Sticker
                                    ShapeMaskType.PILL, ShapeMaskType.ARCH, ShapeMaskType.DROP -> LumaLabIcons.ShapeCircle
                                    else -> LumaLabIcons.ShapeRect
                                }
                                PixelLabFlatButton(t.label, shapeMask.type == t, icon = maskIcon) {
                                    onUpdateShapeMask(shapeMask.copy(type = t), true)
                                }
                            }
                        }
                        if (shapeMask.type != ShapeMaskType.NONE) {
                            PixelLabSlider("Feather", shapeMask.feather * 100f, 0f..100f, "${(shapeMask.feather * 100).roundToInt()}%", resetValue = 0f, onValueChangeFinished = onEndGesture) {
                                onBeginGesture()
                                onUpdateShapeMask(shapeMask.copy(feather = it / 100f), false)
                            }
                            if (shapeMask.type == ShapeMaskType.RECTANGLE) {
                                PixelLabSlider("Radius", shapeMask.cornerRadius * 100f, 0f..50f, resetValue = 0f, onValueChangeFinished = onEndGesture) {
                                    onBeginGesture()
                                    onUpdateShapeMask(shapeMask.copy(cornerRadius = it / 100f), false)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PixelLabFlatButton("Invert", shapeMask.invert, icon = LumaLabIcons.InvertIcon) {
                                    onUpdateShapeMask(shapeMask.copy(invert = !shapeMask.invert), true)
                                }
                                PixelLabFlatButton("Reset Mask", false, iconRes = R.drawable.pl_reset_24) {
                                    onUpdateShapeMask(ShapeMaskConfig(type = shapeMask.type), true)
                                }
                            }
                        }
                    }
                    1 -> {
                        PixelLabToggleRow("Enabled", bezierMask.enabled) { en ->
                            onUpdateBezierMask(bezierMask.copy(enabled = en), true)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PixelLabFlatButton(if (bezierMask.invert) "Out Mode" else "In Mode", true, icon = LumaLabIcons.InvertIcon) {
                                onUpdateBezierMask(bezierMask.copy(enabled = true, invert = !bezierMask.invert), true)
                            }
                            PixelLabFlatButton("Add Pt", false, icon = LumaLabIcons.Add) {
                                val pts = bezierMask.points
                                val newPt = if (pts.size >= 2) {
                                    val idx = (selectedBezierIndex ?: 0).coerceIn(0, pts.lastIndex)
                                    val nextIdx = (idx + 1) % pts.size
                                    StrokePoint((pts[idx].x + pts[nextIdx].x) / 2f, (pts[idx].y + pts[nextIdx].y) / 2f)
                                } else StrokePoint(0.5f, 0.5f)
                                val insertAt = ((selectedBezierIndex ?: pts.lastIndex) + 1).coerceIn(0, pts.size)
                                val next = pts.toMutableList().apply { add(insertAt, newPt) }
                                onUpdateBezierMask(bezierMask.copy(enabled = true, points = next), true)
                                onSelectBezierIndex(insertAt)
                            }
                            PixelLabFlatButton("Del Pt", false, icon = LumaLabIcons.Minus) {
                                if (bezierMask.points.size > 3 && selectedBezierIndex != null && selectedBezierIndex in bezierMask.points.indices) {
                                    val next = bezierMask.points.toMutableList().apply { removeAt(selectedBezierIndex) }
                                    onUpdateBezierMask(bezierMask.copy(points = next), true)
                                    onSelectBezierIndex(null)
                                }
                            }
                            PixelLabFlatButton("Clear", false, iconRes = R.drawable.pl_controls_delete) {
                                onUpdateBezierMask(bezierMask.copy(enabled = false), true)
                            }
                        }
                        PixelLabSlider("Feather", bezierMask.feather * 100f, 0f..40f, "${(bezierMask.feather * 100).roundToInt()}%", resetValue = 0f, onValueChangeFinished = onEndGesture) {
                            onBeginGesture()
                            onUpdateBezierMask(bezierMask.copy(enabled = true, feather = it / 100f), false)
                        }
                    }
                    else -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PixelLabFlatButton("Hide", !maskBrushReveal, iconRes = R.drawable.pl_controls_eraser) {
                                onUpdateMaskBrush(null, null, false)
                            }
                            PixelLabFlatButton("Reveal", maskBrushReveal, iconRes = R.drawable.pl_controls_draw) {
                                onUpdateMaskBrush(null, null, true)
                            }
                            PixelLabFlatButton("Invert", rasterMask.invert, icon = LumaLabIcons.InvertIcon) {
                                onUpdateRasterMask(rasterMask.copy(enabled = true, invert = !rasterMask.invert))
                            }
                            PixelLabFlatButton("Clear", false, iconRes = R.drawable.pl_reset_24) {
                                onClearRasterMask()
                            }
                        }
                        PixelLabSlider("Brush Size", maskBrushSize, 6f..160f, "${maskBrushSize.roundToInt()} px", nudgeStep = 4f) {
                            onUpdateMaskBrush(it, null, null)
                        }
                        PixelLabSlider("Hardness", maskBrushHardness * 100f, 0f..100f, "${(maskBrushHardness * 100).roundToInt()}%") {
                            onUpdateMaskBrush(null, it / 100f, null)
                        }
                    }
                }
            }
        },
        rightContent = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LumaColors.PureBlack)
                    .padding(vertical = 6.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clickable(onClick = onDone),
                    contentAlignment = Alignment.Center
                ) {
                    PixelLabIcon(R.drawable.pl_done, "Done", Color.White, Modifier.size(21.dp))
                }
            }
        }
    )
}

@Composable
private fun DrawerWithConfirmColumn(
    fixedHeight: Dp = 72.dp,
    maxHeight: Dp = 230.dp,
    confirmWidth: Dp = 48.dp,
    leftContent: @Composable () -> Unit,
    rightContent: @Composable () -> Unit
) {
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = fixedHeight, max = maxHeight)
            .background(LumaColors.PureBlack),
        content = {
            Box(modifier = Modifier.fillMaxWidth()) { leftContent() }
            Row(modifier = Modifier.fillMaxSize()) {
                FlatVDivider()
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) { rightContent() }
            }
        }
    ) { measurables, constraints ->
        val confirmPx = confirmWidth.roundToPx()
        val dividerPx = 1.dp.roundToPx()
        val rightTotalW = confirmPx + dividerPx
        val minH = fixedHeight.roundToPx()
        val maxH = maxHeight.roundToPx().coerceAtLeast(minH)
        val leftW = (constraints.maxWidth - rightTotalW).coerceAtLeast(1)
        val leftPlaceable = measurables[0].measure(
            Constraints(minWidth = leftW, maxWidth = leftW, minHeight = minH, maxHeight = maxH)
        )
        val actualH = leftPlaceable.height.coerceIn(minH, maxH)
        val rightPlaceable = measurables[1].measure(
            Constraints.fixed(rightTotalW, actualH)
        )
        layout(constraints.maxWidth, actualH) {
            leftPlaceable.placeRelative(0, 0)
            rightPlaceable.placeRelative(leftW, 0)
        }
    }
}

@Composable
private fun LiquidGlassTabBar(
    activeTab: BottomTab,
    onSelectTab: (BottomTab) -> Unit
) {
    val tabs = remember {
        listOf(
            Triple(BottomTab.PRESETS, R.drawable.pl_themes, "Presets"),
            Triple(BottomTab.TEXT, R.drawable.pl_text, "Text"),
            Triple(BottomTab.ELEMENTS, R.drawable.pl_shapes, "Shapes"),
            Triple(BottomTab.BACKGROUND, R.drawable.pl_bg, "BG"),
            Triple(BottomTab.EFFECTS, R.drawable.pl_effects, "Effects")
        )
    }
    val activeIdx = tabs.indexOfFirst { it.first == activeTab }.coerceIn(0, tabs.lastIndex)
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current

    // Underdamped spring position in tab-index units (0f..4f)
    val bubblePos = remember { Animatable(activeIdx.toFloat()) }
    var isScrubbing by remember { mutableStateOf(false) }

    // Continuous velocity & slosh impact physics state updated per frame
    var velPxPerSec by remember { mutableFloatStateOf(0f) }
    var sloshWobble by remember { mutableFloatStateOf(0f) }
    var sloshDirection by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(activeIdx, isScrubbing) {
        if (!isScrubbing) {
            bubblePos.animateTo(
                targetValue = activeIdx.toFloat(),
                animationSpec = spring(dampingRatio = 0.46f, stiffness = 240f)
            )
        }
    }

    // Track velocity & impact slosh physics cleanly at display refresh rate
    LaunchedEffect(barSize) {
        if (barSize.width <= 0) return@LaunchedEffect
        var prevX = bubblePos.value
        var prevVel = 0f
        var prevNanos = System.nanoTime()
        var impactAmp = 0f
        var impactTime = 0f
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - prevNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                prevNanos = now
                val tabW = barSize.width.toFloat() / tabs.size.toFloat()
                val curX = bubblePos.value
                val rawVel = ((curX - prevX) * tabW) / dt
                val smoothedVel = prevVel * 0.55f + rawVel * 0.45f
                val accel = (smoothedVel - prevVel) / dt
                prevX = curX

                // Detect braking / impact deceleration when droplet decelerates into target
                if (abs(smoothedVel) > 60f && abs(accel) > 900f && sign(accel) != sign(smoothedVel)) {
                    impactAmp = (impactAmp + (abs(smoothedVel) * 0.00075f).coerceAtMost(0.35f)).coerceAtMost(0.45f)
                    sloshDirection = sign(smoothedVel)
                    impactTime = 0f
                } else if (abs(prevVel) > 85f && abs(smoothedVel) < 35f && impactAmp < 0.1f) {
                    impactAmp = 0.28f
                    sloshDirection = sign(prevVel)
                    impactTime = 0f
                }

                prevVel = smoothedVel
                velPxPerSec = smoothedVel

                if (impactAmp > 0.004f) {
                    impactTime += dt
                    val phase = impactTime * 22f
                    val decay = exp(-5.2f * impactTime)
                    sloshWobble = impactAmp * sin(phase) * decay
                    if (decay < 0.02f) {
                        impactAmp = 0f
                        sloshWobble = 0f
                    }
                } else {
                    sloshWobble = 0f
                }
            }
        }
    }

    val scope = rememberCoroutineScope()
    val dropletPath = remember { Path() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(LumaColors.PureBlack)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .onSizeChanged { barSize = it }
            .pointerInput(tabs.size) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val totalW = size.width.toFloat().coerceAtLeast(1f)
                    val tabW = totalW / tabs.size.toFloat()
                    var dragged = false

                    fun idxAt(px: Float): Int = (px / tabW).toInt().coerceIn(0, tabs.lastIndex)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        if (change.positionChanged()) {
                            val dx = abs(change.position.x - down.position.x)
                            if (dx > 8f) {
                                dragged = true
                                isScrubbing = true
                                change.consume()
                                val continuousIdx = ((change.position.x / tabW) - 0.5f).coerceIn(0f, tabs.lastIndex.toFloat())
                                scope.launch { bubblePos.snapTo(continuousIdx) }
                                val targetTab = tabs[idxAt(change.position.x)].first
                                if (targetTab != activeTab) onSelectTab(targetTab)
                            }
                        }
                    }
                    if (!dragged) {
                        val tappedTab = tabs[idxAt(down.position.x)].first
                        onSelectTab(tappedTab)
                    }
                    isScrubbing = false
                }
            }
    ) {
        // Dark pill track underneath
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(23.dp))
                .background(Color(0xFF181818))
                .border(0.8.dp, Color(0xFF282828), RoundedCornerShape(23.dp))
        )

        // Liquid Glass Water-Droplet Sloshing Bubble
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            val tabW = w / tabs.size.toFloat()
            val curCenterX = (bubblePos.value + 0.5f) * tabW
            val centerY = h / 2f

            // Stretch horizontally during fast transit, squash & wobble on impact
            val transitStretch = (abs(velPxPerSec) * 0.00038f).coerceAtMost(0.42f)
            val impactSquashX = -abs(sloshWobble) * 0.24f
            val stretchX = (1f + transitStretch + impactSquashX).coerceIn(0.82f, 1.42f)
            val squashY = (1f / sqrt(stretchX)).coerceIn(0.76f, 1.16f)

            val basePillW = (tabW * 0.90f).coerceAtLeast(48.dp.toPx())
            val basePillH = (h * 0.86f).coerceAtLeast(34.dp.toPx())
            val pillW = basePillW * stretchX
            val pillH = (basePillH * squashY).coerceAtMost(h * 0.96f)

            // Asymmetric organic water lean in direction of motion / slosh rebound
            val lean = (velPxPerSec * 0.006f).coerceIn(-8.dp.toPx(), 8.dp.toPx()) +
                (sloshWobble * 12.dp.toPx() * if (sloshDirection == 0f) 1f else sloshDirection)

            val left = curCenterX - pillW / 2f
            val right = curCenterX + pillW / 2f
            val top = centerY - pillH / 2f
            val bottom = centerY + pillH / 2f
            val r = pillH / 2f

            // Organic cubic Bezier capsule path (reused zero-allocation Path)
            val k = 0.55228f * r
            dropletPath.reset()
            dropletPath.apply {
                moveTo(left + r, top)
                lineTo(right - r, top)
                cubicTo(right - r + k + lean * 0.25f, top, right + lean * 0.35f, centerY - k, right + lean * 0.22f, centerY)
                cubicTo(right + lean * 0.35f, centerY + k, right - r + k - lean * 0.12f, bottom, right - r, bottom)
                lineTo(left + r, bottom)
                cubicTo(left + r - k - lean * 0.12f, bottom, left + lean * 0.35f, centerY + k, left + lean * 0.22f, centerY)
                cubicTo(left + lean * 0.35f, centerY - k, left + r - k + lean * 0.25f, top, left + r, top)
                close()
            }

            // Crisp flat monochrome #262626 capsule with subtle 1dp #3A3A3A border (zero live blur / zero shader overdraw)
            drawPath(path = dropletPath, color = Color(0xFF262626))
            drawPath(
                path = dropletPath,
                color = Color(0xFF3A3A3A),
                style = Stroke(width = 1.dp.toPx())
            )
        }

        // Tab icons sitting cleanly above the capsule; read bubblePos.value inside graphicsLayer for zero recompositions
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { idx, (tab, iconRes, desc) ->
                val isSelectedTab = idx == activeIdx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    PixelLabIcon(
                        resId = iconRes,
                        contentDescription = desc,
                        tint = if (isSelectedTab) Color.White else LumaColors.TextMuted,
                        modifier = Modifier
                            .size(21.dp)
                            .graphicsLayer {
                                val focus = (1f - abs(bubblePos.value - idx.toFloat())).coerceIn(0f, 1f)
                                val iconScale = 1f + 0.14f * focus
                                scaleX = iconScale
                                scaleY = iconScale
                            }
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomTabItem(
    @DrawableRes iconRes: Int,
    desc: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .background(LumaColors.PureBlack)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        PixelLabIcon(
            resId = iconRes,
            contentDescription = desc,
            tint = if (selected) Color.White else LumaColors.TextMuted,
            modifier = Modifier.size(22.dp)
        )
    }
}

private val ToolStripIconBoxShape = RoundedCornerShape(8.dp)
private val ToolStripTileBg = Color(0xFF141414)
private val ToolStripTileActiveBg = Color(0xFF262626)
private val ToolStripLabelColor = Color(0xFFD6DAE2)

@Composable
private fun ToolStripButton(
    label: String,
    @DrawableRes iconRes: Int,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .widthIn(min = 52.dp)
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(ToolStripIconBoxShape)
                .background(if (active) ToolStripTileActiveBg else ToolStripTileBg)
                .border(
                    width = if (active) 1.dp else 0.dp,
                    color = if (active) LumaColors.AccentBlue else Color.Transparent,
                    shape = ToolStripIconBoxShape
                ),
            contentAlignment = Alignment.Center
        ) {
            PixelLabIcon(
                resId = iconRes,
                contentDescription = label,
                tint = if (active) LumaColors.AccentBlue else Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = if (active) LumaColors.AccentBlue else ToolStripLabelColor,
            fontSize = 9.5.sp,
            lineHeight = 10.5.sp,
            maxLines = 1
        )
    }
}


private enum class ElementTileKind {
    STICKERS, IMPORT, DRAW, SHAPES, BEZIER, ARROW, TEXT_FRAME
}

@Composable
private fun ElementTileButton(
    label: String,
    kind: ElementTileKind,
    active: Boolean = false,
    onClick: () -> Unit
) {
    val bgColor = if (active) ToolStripTileActiveBg else ToolStripTileBg
    val fgColor = if (active) LumaColors.AccentBlue else Color.White
    val tilePath = remember(kind) { Path() }

    Column(
        modifier = Modifier
            .widthIn(min = 52.dp)
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(ToolStripIconBoxShape)
                .background(bgColor)
                .border(
                    width = if (active) 1.dp else 0.dp,
                    color = if (active) LumaColors.AccentBlue else Color.Transparent,
                    shape = ToolStripIconBoxShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(24.dp)) {
                val s = size.minDimension / 24f
                when (kind) {
                    ElementTileKind.STICKERS -> {
                        val starCx = 10.5f * s
                        val starCy = 11.2f * s
                        val outerR = 9.2f * s
                        val innerR = 4.3f * s
                        tilePath.reset()
                        for (i in 0 until 10) {
                            val r = if (i % 2 == 0) outerR else innerR
                            val deg = -90.0 + i * 36.0
                            val rad = Math.toRadians(deg)
                            val px = starCx + (r * kotlin.math.cos(rad)).toFloat()
                            val py = starCy + (r * kotlin.math.sin(rad)).toFloat()
                            if (i == 0) tilePath.moveTo(px, py) else tilePath.lineTo(px, py)
                        }
                        tilePath.close()
                        drawPath(tilePath, color = fgColor)

                        val badgeCenter = Offset(17.6f * s, 17.6f * s)
                        drawCircle(color = bgColor, radius = 5.4f * s, center = badgeCenter)
                        drawCircle(color = fgColor, radius = 4.2f * s, center = badgeCenter)
                        val arm = 2.1f * s
                        val plusStroke = 1.5f * s
                        drawLine(
                            color = bgColor,
                            start = Offset(badgeCenter.x - arm, badgeCenter.y),
                            end = Offset(badgeCenter.x + arm, badgeCenter.y),
                            strokeWidth = plusStroke,
                            cap = StrokeCap.Butt
                        )
                        drawLine(
                            color = bgColor,
                            start = Offset(badgeCenter.x, badgeCenter.y - arm),
                            end = Offset(badgeCenter.x, badgeCenter.y + arm),
                            strokeWidth = plusStroke,
                            cap = StrokeCap.Butt
                        )
                    }
                    ElementTileKind.IMPORT -> {
                        // Back tilted photo card protruding below & right
                        rotate(14f, pivot = Offset(12.2f * s, 12.2f * s)) {
                            drawRoundRect(
                                color = fgColor,
                                topLeft = Offset(7.2f * s, 5.2f * s),
                                size = Size(13.8f * s, 13.0f * s),
                                cornerRadius = CornerRadius(2.2f * s, 2.2f * s),
                                style = Stroke(width = 1.6f * s)
                            )
                        }
                        // Crisp dark separation gap + front rounded card
                        drawRoundRect(
                            color = bgColor,
                            topLeft = Offset(2.2f * s, 2.6f * s),
                            size = Size(16.4f * s, 15.2f * s),
                            cornerRadius = CornerRadius(2.9f * s, 2.9f * s)
                        )
                        drawRoundRect(
                            color = fgColor,
                            topLeft = Offset(3.2f * s, 3.6f * s),
                            size = Size(14.4f * s, 13.2f * s),
                            cornerRadius = CornerRadius(2.4f * s, 2.4f * s)
                        )
                        // Sharp 2-peak mountain silhouette cutout inside front card
                        val mountains = Path().apply {
                            moveTo(4.6f * s, 15.2f * s)
                            lineTo(7.4f * s, 11.4f * s)
                            lineTo(9.8f * s, 14.0f * s)
                            lineTo(13.2f * s, 9.4f * s)
                            lineTo(16.2f * s, 15.2f * s)
                            close()
                        }
                        drawPath(mountains, color = bgColor)
                    }
                    ElementTileKind.DRAW -> {
                        // Diagonal rounded brush handle
                        drawLine(
                            color = fgColor,
                            start = Offset(20.2f * s, 3.8f * s),
                            end = Offset(10.6f * s, 13.4f * s),
                            strokeWidth = 3.4f * s,
                            cap = StrokeCap.Round
                        )
                        // Clean ferrule divider gap between handle & brush bristles
                        drawLine(
                            color = bgColor,
                            start = Offset(8.8f * s, 11.6f * s),
                            end = Offset(12.2f * s, 15.0f * s),
                            strokeWidth = 1.35f * s,
                            cap = StrokeCap.Butt
                        )
                        // Curved teardrop/flame brush tip pointing bottom-left
                        val tipPath = Path().apply {
                            moveTo(10.0f * s, 14.0f * s)
                            cubicTo(
                                11.2f * s, 16.5f * s,
                                9.4f * s, 20.6f * s,
                                3.4f * s, 19.6f * s
                            )
                            cubicTo(
                                5.8f * s, 18.6f * s,
                                6.2f * s, 14.6f * s,
                                9.1f * s, 13.3f * s
                            )
                            close()
                        }
                        drawPath(tipPath, color = fgColor)
                    }
                    ElementTileKind.SHAPES -> {
                        val sw = 1.9f * s
                        // 1. Back top-left sharp square
                        drawRect(
                            color = fgColor,
                            topLeft = Offset(2.8f * s, 2.6f * s),
                            size = Size(9.2f * s, 9.2f * s),
                            style = Stroke(width = sw)
                        )
                        // 2. Middle rounded square with clean occlusion fill
                        drawRoundRect(
                            color = bgColor,
                            topLeft = Offset(6.6f * s, 6.6f * s),
                            size = Size(9.6f * s, 9.6f * s),
                            cornerRadius = CornerRadius(2.6f * s, 2.6f * s)
                        )
                        drawRoundRect(
                            color = fgColor,
                            topLeft = Offset(6.6f * s, 6.6f * s),
                            size = Size(9.6f * s, 9.6f * s),
                            cornerRadius = CornerRadius(2.6f * s, 2.6f * s),
                            style = Stroke(width = sw)
                        )
                        // 3. Front bottom-right circle with clean occlusion fill
                        val circleCenter = Offset(15.8f * s, 15.8f * s)
                        drawCircle(color = bgColor, radius = 5.4f * s, center = circleCenter)
                        drawCircle(
                            color = fgColor,
                            radius = 5.4f * s,
                            center = circleCenter,
                            style = Stroke(width = sw)
                        )
                    }
                    ElementTileKind.BEZIER -> {
                        // Horizontal tangent handlebar line + knobs
                        drawLine(
                            color = fgColor,
                            start = Offset(4.6f * s, 6.2f * s),
                            end = Offset(19.4f * s, 6.2f * s),
                            strokeWidth = 1.6f * s,
                            cap = StrokeCap.Round
                        )
                        drawCircle(color = fgColor, radius = 1.55f * s, center = Offset(4.4f * s, 6.2f * s))
                        drawCircle(color = fgColor, radius = 1.55f * s, center = Offset(19.6f * s, 6.2f * s))

                        // Symmetrical smooth cubic Bezier arch
                        val archPath = Path().apply {
                            moveTo(6.2f * s, 17.2f * s)
                            cubicTo(
                                6.4f * s, 10.2f * s,
                                8.6f * s, 6.2f * s,
                                12.0f * s, 6.2f * s
                            )
                            cubicTo(
                                15.4f * s, 6.2f * s,
                                17.6f * s, 10.2f * s,
                                17.8f * s, 17.2f * s
                            )
                        }
                        drawPath(archPath, color = fgColor, style = Stroke(width = 2.1f * s, cap = StrokeCap.Round))

                        // 3 solid square anchor nodes (top center + bottom left/right)
                        val nodeSize = 3.6f * s
                        val halfN = nodeSize * 0.5f
                        drawRect(
                            color = bgColor,
                            topLeft = Offset(12.0f * s - halfN - 0.8f * s, 6.2f * s - halfN - 0.8f * s),
                            size = Size(nodeSize + 1.6f * s, nodeSize + 1.6f * s)
                        )
                        listOf(
                            Offset(12.0f * s, 6.2f * s),
                            Offset(6.2f * s, 17.8f * s),
                            Offset(17.8f * s, 17.8f * s)
                        ).forEach { pt ->
                            drawRect(
                                color = fgColor,
                                topLeft = Offset(pt.x - halfN, pt.y - halfN),
                                size = Size(nodeSize, nodeSize)
                            )
                        }
                    }
                    ElementTileKind.ARROW -> {
                        val arrowPath = Path().apply {
                            moveTo(12.0f * s, 3.0f * s)
                            lineTo(18.0f * s, 11.4f * s)
                            lineTo(14.2f * s, 11.4f * s)
                            lineTo(14.2f * s, 21.0f * s)
                            lineTo(9.8f * s, 21.0f * s)
                            lineTo(9.8f * s, 11.4f * s)
                            lineTo(6.0f * s, 11.4f * s)
                            close()
                        }
                        drawPath(arrowPath, color = fgColor)
                    }
                    ElementTileKind.TEXT_FRAME -> {
                        val sw = 1.65f * s
                        // Frame 1 (top-left)
                        drawRoundRect(
                            color = fgColor,
                            topLeft = Offset(2.6f * s, 3.0f * s),
                            size = Size(10.0f * s, 10.5f * s),
                            cornerRadius = CornerRadius(1.8f * s, 1.8f * s),
                            style = Stroke(width = sw)
                        )
                        drawLine(fgColor, Offset(4.8f * s, 6.3f * s), Offset(10.4f * s, 6.3f * s), strokeWidth = 1.4f * s, cap = StrokeCap.Round)
                        drawLine(fgColor, Offset(4.8f * s, 9.2f * s), Offset(9.2f * s, 9.2f * s), strokeWidth = 1.4f * s, cap = StrokeCap.Round)
                        // Frame 2 (bottom-right)
                        drawRoundRect(
                            color = bgColor,
                            topLeft = Offset(10.8f * s, 10.0f * s),
                            size = Size(10.6f * s, 11.0f * s),
                            cornerRadius = CornerRadius(1.8f * s, 1.8f * s)
                        )
                        drawRoundRect(
                            color = fgColor,
                            topLeft = Offset(11.4f * s, 10.5f * s),
                            size = Size(10.0f * s, 10.5f * s),
                            cornerRadius = CornerRadius(1.8f * s, 1.8f * s),
                            style = Stroke(width = sw)
                        )
                        drawLine(fgColor, Offset(13.6f * s, 13.8f * s), Offset(19.2f * s, 13.8f * s), strokeWidth = 1.4f * s, cap = StrokeCap.Round)
                        drawLine(fgColor, Offset(13.6f * s, 16.7f * s), Offset(18.0f * s, 16.7f * s), strokeWidth = 1.4f * s, cap = StrokeCap.Round)
                        // Tiny flow arrow link between Frame 1 and Frame 2
                        drawCircle(color = bgColor, radius = 2.6f * s, center = Offset(12.0f * s, 11.2f * s))
                        drawCircle(color = fgColor, radius = 1.6f * s, center = Offset(12.0f * s, 11.2f * s))
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = if (active) LumaColors.AccentBlue else Color(0xFFD6DAE2),
            fontSize = 9.5.sp,
            lineHeight = 10.5.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun ToolStripVectorButton(
    label: String,
    icon: ImageVector,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .widthIn(min = 52.dp)
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(ToolStripIconBoxShape)
                .background(if (active) ToolStripTileActiveBg else ToolStripTileBg)
                .border(
                    width = if (active) 1.dp else 0.dp,
                    color = if (active) LumaColors.AccentBlue else Color.Transparent,
                    shape = ToolStripIconBoxShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) LumaColors.AccentBlue else Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = if (active) LumaColors.AccentBlue else ToolStripLabelColor,
            fontSize = 9.5.sp,
            lineHeight = 10.5.sp,
            maxLines = 1
        )
    }
}

private data class AspectRatioPreset(
    val label: String,
    val sub: String,
    val width: Int,
    val height: Int,
    val isDefaultReset: Boolean = false
)

private val CleanAspectRatioPresets = listOf(
    AspectRatioPreset("New Project", "1:1", 1080, 1080, isDefaultReset = true),
    AspectRatioPreset("1:1", "Square", 1080, 1080),
    AspectRatioPreset("16:9", "Wide", 1920, 1080),
    AspectRatioPreset("9:16", "Story", 1080, 1920),
    AspectRatioPreset("1:2", "Tall", 1080, 2160),
    AspectRatioPreset("3:2", "Photo", 1620, 1080),
    AspectRatioPreset("3:4", "Portrait", 1080, 1440),
    AspectRatioPreset("2:3", "Poster", 1080, 1620),
    AspectRatioPreset("4:3", "Classic", 1440, 1080),
    AspectRatioPreset("4:5", "IG Post", 1080, 1350),
    AspectRatioPreset("2:1", "Banner", 2000, 1000),
    AspectRatioPreset("3:1", "Header", 2100, 700),
    AspectRatioPreset("19:6", "Strip", 1900, 600),
    AspectRatioPreset("40:21", "Link", 1600, 840),
    AspectRatioPreset("205:78", "FB Cover", 1640, 624),
    AspectRatioPreset("A4", "Print", 1754, 2480),
    AspectRatioPreset("A5", "Print", 1240, 1754),
    AspectRatioPreset("Business Card", "3.5×2 in", 1050, 600),
    AspectRatioPreset("Certificate", "A4 Land", 2480, 1754),
    AspectRatioPreset("ID Card", "CR80", 638, 1011)
)

@Composable
private fun PresetsTabStrip(
    scrollState: ScrollState,
    currentWidth: Int,
    currentHeight: Int,
    onResizeCanvas: (Int, Int) -> Unit,
    onOpenProjectBrowser: () -> Unit,
    onStartDefaultProject: () -> Unit = {}
) {
    val curAspect = currentWidth.toFloat() / currentHeight.coerceAtLeast(1).toFloat()
    Row(
        modifier = Modifier
            .fillMaxSize()
            .horizontalScroll(scrollState)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // My Projects Card
        Column(
            modifier = Modifier
                .width(74.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF1A1D26))
                .border(1.dp, Color(0xFF334155), RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenProjectBrowser)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            PixelLabIcon(R.drawable.pl_actions_layers, "My Projects", Color.White, Modifier.size(18.dp))
            Spacer(Modifier.height(4.dp))
            Text(
                text = "My Projects",
                color = Color.White,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        CleanAspectRatioPresets.forEach { preset ->
            val targetAspect = preset.width.toFloat() / preset.height.toFloat()
            val isMatch = !preset.isDefaultReset &&
                kotlin.math.abs(curAspect - targetAspect) < 0.015f &&
                currentWidth == preset.width && currentHeight == preset.height
            val cardW = if (preset.label.length > 7) 86.dp else 72.dp
            Column(
                modifier = Modifier
                    .width(cardW)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        when {
                            preset.isDefaultReset -> Color(0xFF262626)
                            isMatch -> Color(0xFF262626)
                            else -> Color(0xFF16181E)
                        }
                    )
                    .border(
                        width = if (isMatch || preset.isDefaultReset) 1.3.dp else 1.dp,
                        color = when {
                            isMatch -> Color.White
                            preset.isDefaultReset -> Color(0xFF737373)
                            else -> Color(0xFF2B2F3A)
                        },
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable {
                        if (preset.isDefaultReset) onStartDefaultProject()
                        else onResizeCanvas(preset.width, preset.height)
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                val boxW = if (targetAspect >= 1f) 24.dp else (24f * targetAspect).coerceAtLeast(10f).dp
                val boxH = if (targetAspect >= 1f) (24f / targetAspect).coerceAtLeast(9f).dp else 22.dp
                Box(
                    modifier = Modifier
                        .size(width = boxW, height = boxH)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (isMatch) Color(0x33FFFFFF) else Color(0x18FFFFFF))
                        .border(
                            1.3.dp,
                            if (isMatch || preset.isDefaultReset) Color.White else Color(0xFFCBD5E1),
                            RoundedCornerShape(2.dp)
                        )
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = preset.label,
                    color = Color.White,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = preset.sub,
                    color = if (preset.isDefaultReset) Color(0xFF7DD3FC) else LumaColors.TextMuted,
                    fontSize = 7.8.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun TextToolsStrip(
    scrollState: ScrollState,
    selectedText: TextLayer?,
    activeTool: ToolKey,
    onAddText: () -> Unit,
    onOpenTextFrame: () -> Unit,
    onEditText: (String) -> Unit,
    onToggleTool: (ToolKey) -> Unit,
    onOpenMask: () -> Unit,
    onSelectParentGroup: (String) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onToFront: () -> Unit,
    onToBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .horizontalScroll(scrollState)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToolStripButton("+ text", R.drawable.pl_ic_add, onClick = onAddText)
        if (selectedText != null) {
            if (selectedText.parentGroupId != null) {
                ToolStripVectorButton("parent grp", LumaLabIcons.GroupWorkspaces, false) {
                    onSelectParentGroup(selectedText.id)
                }
            }
            ToolStripButton("styles", R.drawable.pl_controls_text_styles, activeTool == ToolKey.TEXT_STYLES) { onToggleTool(ToolKey.TEXT_STYLES) }
            ToolStripButton("edit", R.drawable.pl_controls_edit) { onEditText(selectedText.id) }
            ToolStripButton("delete", R.drawable.pl_controls_delete, onClick = onDelete)
            ToolStripButton("copy", R.drawable.pl_controls_copy, onClick = onDuplicate)
            ToolStripButton("to front", R.drawable.pl_controls_object_front, onClick = onToFront)
            ToolStripButton("to back", R.drawable.pl_controls_object_back, onClick = onToBack)
            ToolStripButton("position", R.drawable.pl_controls_position, activeTool == ToolKey.LAYER_POSITION) { onToggleTool(ToolKey.LAYER_POSITION) }
            ToolStripButton("rel pos", R.drawable.pl_controls_relative_position, activeTool == ToolKey.LAYER_RELATIVE_POS) { onToggleTool(ToolKey.LAYER_RELATIVE_POS) }
            ToolStripVectorButton("link", LumaLabIcons.Link, activeTool == ToolKey.LAYER_LINK || !selectedText.linkUrl.isNullOrBlank()) { onToggleTool(ToolKey.LAYER_LINK) }
            ToolStripButton("size", R.drawable.pl_controls_size, activeTool == ToolKey.TEXT_SIZE) { onToggleTool(ToolKey.TEXT_SIZE) }
            ToolStripButton("padding", R.drawable.pl_controls_text_padding, activeTool == ToolKey.TEXT_PADDING) { onToggleTool(ToolKey.TEXT_PADDING) }
            ToolStripButton("color", R.drawable.pl_controls_color, activeTool == ToolKey.TEXT_COLOR) { onToggleTool(ToolKey.TEXT_COLOR) }
            ToolStripButton("texture", R.drawable.pl_controls_texture, activeTool == ToolKey.TEXT_TEXTURE) { onToggleTool(ToolKey.TEXT_TEXTURE) }
            ToolStripButton("opacity", R.drawable.pl_controls_opacity, activeTool == ToolKey.TEXT_OPACITY) { onToggleTool(ToolKey.TEXT_OPACITY) }
            ToolStripVectorButton("blending", LumaLabIcons.BlendCircles, activeTool == ToolKey.LAYER_BLENDING || selectedText.blendMode != LayerBlendMode.NORMAL) { onToggleTool(ToolKey.LAYER_BLENDING) }
            ToolStripButton("rotate", R.drawable.pl_controls_rotate, activeTool == ToolKey.TEXT_ROTATE) { onToggleTool(ToolKey.TEXT_ROTATE) }
            ToolStripButton("mask", R.drawable.pl_controls_text_mask, onClick = onOpenMask)
            ToolStripButton("font", R.drawable.pl_controls_font, false) { onToggleTool(ToolKey.TEXT_FONT) }
            ToolStripButton("format", R.drawable.pl_controls_style, activeTool == ToolKey.TEXT_FORMAT) { onToggleTool(ToolKey.TEXT_FORMAT) }
            ToolStripButton("curve", R.drawable.pl_controls_text_curve, activeTool == ToolKey.TEXT_CURVE) { onToggleTool(ToolKey.TEXT_CURVE) }
            ToolStripButton("background", R.drawable.pl_controls_text_bg, activeTool == ToolKey.TEXT_BACKGROUND) { onToggleTool(ToolKey.TEXT_BACKGROUND) }
            ToolStripVectorButton("align", LumaLabIcons.AlignCenter, activeTool == ToolKey.TEXT_ALIGN) { onToggleTool(ToolKey.TEXT_ALIGN) }
            ToolStripButton("spacing", R.drawable.pl_controls_letter_spacing, activeTool == ToolKey.TEXT_SPACING) { onToggleTool(ToolKey.TEXT_SPACING) }
            ToolStripButton("line sp", R.drawable.pl_controls_line_spacing, activeTool == ToolKey.TEXT_LINE_SPACING) { onToggleTool(ToolKey.TEXT_LINE_SPACING) }
            ToolStripButton("stroke", R.drawable.pl_controls_stroke, activeTool == ToolKey.TEXT_STROKE) { onToggleTool(ToolKey.TEXT_STROKE) }
            ToolStripButton("shadow", R.drawable.pl_controls_shadow, activeTool == ToolKey.TEXT_SHADOW) { onToggleTool(ToolKey.TEXT_SHADOW) }
            ToolStripButton("inner sh", R.drawable.pl_controls_shadow_inner, activeTool == ToolKey.TEXT_INNER_SHADOW) { onToggleTool(ToolKey.TEXT_INNER_SHADOW) }
            ToolStripButton("emboss", R.drawable.pl_controls_emboss, activeTool == ToolKey.TEXT_EMBOSS || selectedText.emboss.enabled) { onToggleTool(ToolKey.TEXT_EMBOSS) }
            ToolStripButton("adjust", R.drawable.pl_control_color_filters, activeTool == ToolKey.LAYER_ADJUST || !selectedText.adjustments.isIdentity()) { onToggleTool(ToolKey.LAYER_ADJUST) }
            ToolStripVectorButton("filter", LumaLabIcons.SparkleFilter, activeTool == ToolKey.TEXT_FILTER || selectedText.psFilter.isActive()) { onToggleTool(ToolKey.TEXT_FILTER) }
            ToolStripButton("persp", R.drawable.pl_controls_shape_perspective, activeTool == ToolKey.TEXT_PERSPECTIVE) { onToggleTool(ToolKey.TEXT_PERSPECTIVE) }
            ToolStripButton("3d rotate", R.drawable.pl_controls_rotation_3d, activeTool == ToolKey.TEXT_3D_ROTATE) { onToggleTool(ToolKey.TEXT_3D_ROTATE) }
            ToolStripButton("3d text", R.drawable.pl_controls_3d, activeTool == ToolKey.TEXT_3D_DEPTH || selectedText.is3dTextEnabled) { onToggleTool(ToolKey.TEXT_3D_DEPTH) }
            ToolStripButton("3d shadow", R.drawable.pl_shadow_3d, activeTool == ToolKey.TEXT_3D_SHADOW || selectedText.shadow3dEnabled) { onToggleTool(ToolKey.TEXT_3D_SHADOW) }
            ToolStripButton("reflection", R.drawable.pl_controls_reflection, activeTool == ToolKey.TEXT_REFLECTION || selectedText.reflectionEnabled) { onToggleTool(ToolKey.TEXT_REFLECTION) }
            ToolStripVectorButton("columns", LumaLabIcons.PagesIcon, activeTool == ToolKey.TEXT_COLUMNS || selectedText.columnCount > 1 || !selectedText.flowGroupId.isNullOrBlank()) { onToggleTool(ToolKey.TEXT_COLUMNS) }
        }
    }
}

/**
 * Tab 3 (Image/Shape selected) exact order:
 * edit/reselect, delete, crop, copy, to front, to back, position, relative position,
 * relative size, color, texture, opacity, color filters, stroke, eraser, mask,
 * erase color, rotate, 3d rotate, 3d shape, perspective, shadow, inner shadow, emboss
 */
@Composable
private fun ElementToolsStrip(
    unselectedScrollState: ScrollState,
    imageScrollState: ScrollState,
    shapeScrollState: ScrollState,
    otherScrollState: ScrollState,
    groupScrollState: ScrollState,
    selectedLayer: CanvasLayer?,
    groupHasVectorNodes: Boolean = false,
    activeTool: ToolKey,
    activeVectorizeMode: VectorizeMode,
    onOpenStickers: () -> Unit,
    onImportImage: () -> Unit,
    onReselectImage: () -> Unit,
    onOpenCrop: () -> Unit,
    onToggleTool: (ToolKey) -> Unit,
    onOpenImageTrace: (isColor: Boolean) -> Unit,
    onConvertLayerToEditNodes: (String) -> Unit,
    onEnterDrawMode: () -> Unit,
    onOpenBezierCreator: () -> Unit,
    onOpenArrowCreator: () -> Unit,
    onOpenTextFrame: () -> Unit,
    onEditInShapeText: () -> Unit,
    onOpenProAdjust: () -> Unit,
    onOpenEraseEditor: () -> Unit,
    onOpenModernErase: () -> Unit,
    onOpenMask: () -> Unit,
    onUngroupLayer: (String) -> Unit,
    onEditInsideGroup: (String) -> Unit,
    onSelectParentGroup: (String) -> Unit,
    onOpenProSuiteDialog: (org.lumalab.app.ui.dialogs.ProSuiteDialogType) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onToFront: () -> Unit,
    onToBack: () -> Unit
) {
    val isGroupSelected = selectedLayer is GroupLayer
    val isElementSelected = selectedLayer is ImageLayer || selectedLayer is ShapeLayer ||
        selectedLayer is DrawingLayer || selectedLayer is BezierLayer || selectedLayer is ArrowLayer ||
        selectedLayer is VectorLayer
    val activeScrollState = when (selectedLayer) {
        is GroupLayer -> groupScrollState
        is ImageLayer -> imageScrollState
        is ShapeLayer -> shapeScrollState
        is DrawingLayer, is BezierLayer, is ArrowLayer, is VectorLayer -> otherScrollState
        else -> unselectedScrollState
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .horizontalScroll(activeScrollState)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isGroupSelected && selectedLayer is GroupLayer) {
            ToolStripVectorButton("ungroup", LumaLabIcons.UngroupWorkspaces, false) { onUngroupLayer(selectedLayer.id) }
            ToolStripVectorButton("edit inside", LumaLabIcons.GroupWorkspaces, false) { onEditInsideGroup(selectedLayer.id) }
            if (groupHasVectorNodes) {
                ToolStripVectorButton("edit nodes", LumaLabIcons.VectorPenNodes, false) {
                    onConvertLayerToEditNodes(selectedLayer.id)
                }
            }
            ToolStripButton("delete", R.drawable.pl_controls_delete, onClick = onDelete)
            ToolStripButton("copy", R.drawable.pl_controls_copy, onClick = onDuplicate)
            ToolStripButton("to front", R.drawable.pl_controls_object_front, onClick = onToFront)
            ToolStripButton("to back", R.drawable.pl_controls_object_back, onClick = onToBack)
            ToolStripButton("position", R.drawable.pl_controls_position, activeTool == ToolKey.LAYER_POSITION) { onToggleTool(ToolKey.LAYER_POSITION) }
            ToolStripButton("rel pos", R.drawable.pl_controls_relative_position, activeTool == ToolKey.LAYER_RELATIVE_POS) { onToggleTool(ToolKey.LAYER_RELATIVE_POS) }
            ToolStripButton("rel size", R.drawable.pl_controls_relative_size, activeTool == ToolKey.LAYER_SIZE) { onToggleTool(ToolKey.LAYER_SIZE) }
            ToolStripButton("opacity", R.drawable.pl_controls_opacity, activeTool == ToolKey.LAYER_OPACITY) { onToggleTool(ToolKey.LAYER_OPACITY) }
            ToolStripButton("rotate", R.drawable.pl_controls_rotate, activeTool == ToolKey.LAYER_ROTATE) { onToggleTool(ToolKey.LAYER_ROTATE) }
            ToolStripVectorButton("link", LumaLabIcons.Link, activeTool == ToolKey.LAYER_LINK || !selectedLayer.linkUrl.isNullOrBlank()) { onToggleTool(ToolKey.LAYER_LINK) }
        } else if (!isElementSelected) {
            // Exact Tab 3 unselected order: stickers, import, draw, shapes, bezier, arrow
            ElementTileButton(
                label = "stickers",
                kind = ElementTileKind.STICKERS,
                active = activeTool == ToolKey.STICKER_PICKER,
                onClick = onOpenStickers
            )
            ElementTileButton(
                label = "import",
                kind = ElementTileKind.IMPORT,
                active = false,
                onClick = onImportImage
            )
            ElementTileButton(
                label = "draw",
                kind = ElementTileKind.DRAW,
                active = false,
                onClick = onEnterDrawMode
            )
            ElementTileButton(
                label = "shapes",
                kind = ElementTileKind.SHAPES,
                active = activeTool == ToolKey.SHAPE_PICKER,
                onClick = { onToggleTool(ToolKey.SHAPE_PICKER) }
            )
            ElementTileButton(
                label = "bezier",
                kind = ElementTileKind.BEZIER,
                active = activeTool == ToolKey.BEZIER_EDITOR,
                onClick = onOpenBezierCreator
            )
            ElementTileButton(
                label = "arrow",
                kind = ElementTileKind.ARROW,
                active = activeTool == ToolKey.ARROW_EDITOR,
                onClick = onOpenArrowCreator
            )
        } else {
            if (selectedLayer != null && selectedLayer.parentGroupId != null) {
                ToolStripVectorButton("parent grp", LumaLabIcons.GroupWorkspaces, false) {
                    onSelectParentGroup(selectedLayer.id)
                }
            }
            when (selectedLayer) {
                is ImageLayer -> ToolStripButton("reselect", R.drawable.pl_controls_reselect, onClick = onReselectImage)
                is ShapeLayer -> {
                    ToolStripButton("edit", R.drawable.pl_controls_edit, activeTool == ToolKey.SHAPE_PICKER) { onToggleTool(ToolKey.SHAPE_PICKER) }
                    if (selectedLayer.inShapeText.enabled || selectedLayer.flowGroupId != null) {
                        ToolStripVectorButton("edit text", LumaLabIcons.Edit, false, onClick = onEditInShapeText)
                    }
                    ToolStripVectorButton("edit nodes", LumaLabIcons.VectorPenNodes, false) {
                        onConvertLayerToEditNodes(selectedLayer.id)
                    }
                }
                is VectorLayer -> ToolStripVectorButton("edit nodes", LumaLabIcons.VectorPenNodes, activeTool == ToolKey.BEZIER_EDITOR) {
                    onConvertLayerToEditNodes(selectedLayer.id)
                }
                is DrawingLayer -> ToolStripButton("edit", R.drawable.pl_controls_draw, onClick = onEnterDrawMode)
                is BezierLayer -> {
                    ToolStripButton("edit", R.drawable.pl_controls_bezier, activeTool == ToolKey.BEZIER_EDITOR, onClick = onOpenBezierCreator)
                    ToolStripVectorButton("edit nodes", LumaLabIcons.VectorPenNodes, activeTool == ToolKey.BEZIER_EDITOR) {
                        onConvertLayerToEditNodes(selectedLayer.id)
                    }
                }
                is ArrowLayer -> ToolStripButton("edit", R.drawable.ic_arrow_up, activeTool == ToolKey.ARROW_EDITOR, onClick = onOpenArrowCreator)
                else -> Unit
            }
            ToolStripButton("delete", R.drawable.pl_controls_delete, onClick = onDelete)
            if (selectedLayer is ImageLayer) {
                ToolStripButton("crop", R.drawable.pl_controls_crop, onClick = onOpenCrop)
                val isLineTraceActive = activeTool == ToolKey.IMAGE_TO_VECTOR && activeVectorizeMode != VectorizeMode.COLOR_VECTOR
                ToolStripVectorButton("line trace", LumaLabIcons.VecLineArt, isLineTraceActive) {
                    onOpenImageTrace(false)
                }
            }
            if (selectedLayer is ImageLayer || selectedLayer is ShapeLayer) {
                val hasRadius = (selectedLayer as? ImageLayer)?.cornerRadius?.let { it > 0.5f }
                    ?: (selectedLayer as? ShapeLayer)?.cornerRadius?.let { it > 0.5f } ?: false
                ToolStripVectorButton("corners", LumaLabIcons.RoundedCorner, activeTool == ToolKey.LAYER_CORNERS || hasRadius) {
                    onToggleTool(ToolKey.LAYER_CORNERS)
                }
            }
            ToolStripButton("copy", R.drawable.pl_controls_copy, onClick = onDuplicate)
            ToolStripButton("to front", R.drawable.pl_controls_object_front, onClick = onToFront)
            ToolStripButton("to back", R.drawable.pl_controls_object_back, onClick = onToBack)
            ToolStripButton("position", R.drawable.pl_controls_position, activeTool == ToolKey.LAYER_POSITION) { onToggleTool(ToolKey.LAYER_POSITION) }
            ToolStripButton("rel pos", R.drawable.pl_controls_relative_position, activeTool == ToolKey.LAYER_RELATIVE_POS) { onToggleTool(ToolKey.LAYER_RELATIVE_POS) }
            if (selectedLayer is ImageLayer || selectedLayer is ShapeLayer || selectedLayer is VectorLayer || selectedLayer is BezierLayer) {
                val wrapActive = (selectedLayer as? ImageLayer)?.let { it.textWrapMode != TextWrapMode.NONE || it.inShapeText.enabled }
                    ?: (selectedLayer as? ShapeLayer)?.let { it.textWrapMode != TextWrapMode.NONE || it.inShapeText.enabled }
                    ?: (selectedLayer as? VectorLayer)?.textWrapMode?.let { it != TextWrapMode.NONE }
                    ?: (selectedLayer as? BezierLayer)?.let { it.textWrapMode != TextWrapMode.NONE || it.inShapeText.enabled } ?: false
                ToolStripVectorButton("text wrap", ProStudioIcons.TextWrapOut, activeTool == ToolKey.LAYER_TEXT_WRAP || wrapActive) {
                    onToggleTool(ToolKey.LAYER_TEXT_WRAP)
                }
            }
            ToolStripButton("rel size", R.drawable.pl_controls_relative_size, activeTool == ToolKey.LAYER_SIZE) { onToggleTool(ToolKey.LAYER_SIZE) }
            ToolStripVectorButton("link", LumaLabIcons.Link, activeTool == ToolKey.LAYER_LINK || !selectedLayer.linkUrl.isNullOrBlank()) { onToggleTool(ToolKey.LAYER_LINK) }
            if (selectedLayer is ShapeLayer || selectedLayer is BezierLayer || selectedLayer is ArrowLayer || selectedLayer is VectorLayer) {
                ToolStripButton("color", R.drawable.pl_controls_color, activeTool == ToolKey.LAYER_COLOR) { onToggleTool(ToolKey.LAYER_COLOR) }
                ToolStripVectorButton("tint overlay", LumaLabIcons.Palette, activeTool == ToolKey.LAYER_COLOR_OVERLAY) { onToggleTool(ToolKey.LAYER_COLOR_OVERLAY) }
            } else if (selectedLayer is ImageLayer || selectedLayer is DrawingLayer) {
                ToolStripButton("color", R.drawable.pl_controls_color, activeTool == ToolKey.LAYER_COLOR_OVERLAY) { onToggleTool(ToolKey.LAYER_COLOR_OVERLAY) }
            }
            if (UniversalLayerToolHelper.supportsUniversalVisualTools(selectedLayer)) {
                ToolStripButton("texture", R.drawable.pl_controls_texture, activeTool == ToolKey.LAYER_TEXTURE) { onToggleTool(ToolKey.LAYER_TEXTURE) }
            }
            ToolStripButton("opacity", R.drawable.pl_controls_opacity, activeTool == ToolKey.LAYER_OPACITY) { onToggleTool(ToolKey.LAYER_OPACITY) }
            ToolStripVectorButton("blending", LumaLabIcons.BlendCircles, activeTool == ToolKey.LAYER_BLENDING || selectedLayer.blendMode != LayerBlendMode.NORMAL) {
                onToggleTool(ToolKey.LAYER_BLENDING)
            }
            if (UniversalLayerToolHelper.supportsLayerAdjust(selectedLayer)) {
                val adj = UniversalLayerToolHelper.getAdjustments(selectedLayer)
                val flt = UniversalLayerToolHelper.getFilter(selectedLayer)
                ToolStripButton("adjust", R.drawable.pl_control_color_filters, activeTool == ToolKey.LAYER_ADJUST || !adj.isIdentity()) {
                    onToggleTool(ToolKey.LAYER_ADJUST)
                }
                ToolStripVectorButton("filter", LumaLabIcons.SparkleFilter, activeTool == ToolKey.LAYER_FILTER || flt.isActive()) {
                    onToggleTool(ToolKey.LAYER_FILTER)
                }
            }
            if (selectedLayer is ImageLayer) {
                val stickerSaveCtx = androidx.compose.ui.platform.LocalContext.current
                ToolStripVectorButton("save sticker", LumaLabIcons.Sticker, false) {
                    val saved = org.lumalab.app.engine.CustomAssetLibrary.saveStickerFromFilePath(
                        stickerSaveCtx, selectedLayer.imagePath, selectedLayer.name.ifBlank { "Sticker" }, "canvas"
                    )
                    android.widget.Toast.makeText(
                        stickerSaveCtx,
                        if (saved != null) "Saved to My Stickers!" else "Could not save sticker",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
            ToolStripButton("stroke", R.drawable.pl_controls_stroke, activeTool == ToolKey.LAYER_STROKE) { onToggleTool(ToolKey.LAYER_STROKE) }
            if (selectedLayer is ImageLayer) {
                val isColorTraceActive = activeTool == ToolKey.IMAGE_TO_VECTOR && activeVectorizeMode == VectorizeMode.COLOR_VECTOR
                ToolStripVectorButton("color trace", LumaLabIcons.VecColorPalette, isColorTraceActive) {
                    onOpenImageTrace(true)
                }
                ToolStripButton("eraser", R.drawable.pl_controls_eraser, onClick = onOpenEraseEditor)
                ToolStripVectorButton("patch", ProStudioIcons.SpotHealingBrush, onClick = onOpenModernErase)
            }
            if (UniversalLayerToolHelper.supportsUniversalVisualTools(selectedLayer)) {
                ToolStripButton("mask", R.drawable.pl_controls_shape_mask, onClick = onOpenMask)
                val eraseOn = UniversalLayerToolHelper.getEraseColor(selectedLayer).first
                ToolStripButton("erase color", R.drawable.pl_controls_remove_color, activeTool == ToolKey.LAYER_ERASE_COLOR || eraseOn) { onToggleTool(ToolKey.LAYER_ERASE_COLOR) }
            }
            ToolStripButton("rotate", R.drawable.pl_controls_rotate, activeTool == ToolKey.LAYER_ROTATE) { onToggleTool(ToolKey.LAYER_ROTATE) }
            ToolStripButton("3d rotate", R.drawable.pl_controls_rotation_3d, activeTool == ToolKey.LAYER_3D_ROTATE) { onToggleTool(ToolKey.LAYER_3D_ROTATE) }
            if (UniversalLayerToolHelper.getLayer3D(selectedLayer) != null) {
                val active3d = UniversalLayerToolHelper.getLayer3D(selectedLayer)?.enabled == true
                ToolStripButton("3d shape", R.drawable.pl_shape_3d, activeTool == ToolKey.LAYER_3D_SHAPE || active3d) { onToggleTool(ToolKey.LAYER_3D_SHAPE) }
            }
            ToolStripButton("perspective", R.drawable.pl_controls_shape_perspective, activeTool == ToolKey.LAYER_PERSPECTIVE) { onToggleTool(ToolKey.LAYER_PERSPECTIVE) }
            ToolStripButton("shadow", R.drawable.pl_controls_shadow, activeTool == ToolKey.LAYER_SHADOW) { onToggleTool(ToolKey.LAYER_SHADOW) }
            ToolStripButton("inner shadow", R.drawable.pl_controls_shadow_inner, activeTool == ToolKey.LAYER_INNER_SHADOW) { onToggleTool(ToolKey.LAYER_INNER_SHADOW) }
            ToolStripButton("emboss", R.drawable.pl_controls_emboss, activeTool == ToolKey.LAYER_EMBOSS) { onToggleTool(ToolKey.LAYER_EMBOSS) }
        }
    }
}

@Composable
private fun BackgroundToolsStrip(
    scrollState: ScrollState,
    activeTool: ToolKey,
    hasBgImage: Boolean,
    onToggleTool: (ToolKey) -> Unit,
    onSetTransparent: () -> Unit,
    onOpenImageSize: () -> Unit,
    onOpenBgCrop: () -> Unit,
    onOpenBgGallery: () -> Unit,
    onPickGallery: () -> Unit,
    onPickCamera: () -> Unit,
    onOpenProSuiteDialog: (org.lumalab.app.ui.dialogs.ProSuiteDialogType) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .horizontalScroll(scrollState)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToolStripButton("color", R.drawable.pl_controls_color, activeTool == ToolKey.BG_COLOR) { onToggleTool(ToolKey.BG_COLOR) }
        ToolStripButton("transparent", R.drawable.pl_controls_bg_transparent, onClick = onSetTransparent)
        ToolStripButton("image size", R.drawable.pl_resize_image, onClick = onOpenImageSize)
        Box(modifier = Modifier.alpha(if (hasBgImage) 1f else 0.35f)) {
            ToolStripButton("crop", R.drawable.pl_controls_crop, false) {
                if (hasBgImage) onOpenBgCrop()
            }
        }
        ToolStripButton("image", R.drawable.pl_controls_bg_image, onClick = onOpenBgGallery)
        ToolStripButton("from gallery", R.drawable.pl_controls_gallery, onClick = onPickGallery)
        ToolStripButton("from camera", R.drawable.pl_controls_camera, onClick = onPickCamera)
        ToolStripVectorButton("page layout", LumaLabIcons.PagesIcon, activeTool == ToolKey.BG_PAGE_LAYOUT) { onToggleTool(ToolKey.BG_PAGE_LAYOUT) }
    }
}

/**
 * Tab 5 (Effects) exact items:
 * pro adjust, rotate (90° step), vignette, noise, stripes, brightness, contrast, hue, saturation
 */
@Composable
private fun EffectsToolsStrip(
    scrollState: ScrollState,
    activeTool: ToolKey,
    effects: GlobalEffects,
    onToggleTool: (ToolKey) -> Unit,
    onRotateCanvas90: () -> Unit,
    onOpenProAdjust: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .horizontalScroll(scrollState)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToolStripButton("adjust", R.drawable.pl_control_color_filters, activeTool == ToolKey.FX_ADJUST || !effects.proAdjustments.isIdentity()) {
            onToggleTool(ToolKey.FX_ADJUST)
        }
        ToolStripButton("rotate", R.drawable.pl_controls_effect_rotate, effects.canvasRotation != 0f, onClick = onRotateCanvas90)
        ToolStripButton("vignette", R.drawable.pl_controls_effect_vignette, activeTool == ToolKey.FX_VIGNETTE || effects.vignetteEnabled) { onToggleTool(ToolKey.FX_VIGNETTE) }
        ToolStripButton("noise", R.drawable.pl_controls_effect_noise, activeTool == ToolKey.FX_NOISE || effects.noiseEnabled) { onToggleTool(ToolKey.FX_NOISE) }
        ToolStripButton("stripes", R.drawable.pl_controls_effect_stripes, activeTool == ToolKey.FX_STRIPES || effects.stripesEnabled) { onToggleTool(ToolKey.FX_STRIPES) }
        ToolStripButton("brightness", R.drawable.pl_controls_brightness, activeTool == ToolKey.FX_BRIGHTNESS || effects.proAdjustments.exposure != 0f) { onToggleTool(ToolKey.FX_BRIGHTNESS) }
        ToolStripButton("contrast", R.drawable.pl_controls_contrast, activeTool == ToolKey.FX_CONTRAST || effects.proAdjustments.contrast != 0f) { onToggleTool(ToolKey.FX_CONTRAST) }
        ToolStripButton("hue", R.drawable.pl_controls_hue, activeTool == ToolKey.FX_HUE || effects.proAdjustments.hue != 0f) { onToggleTool(ToolKey.FX_HUE) }
        ToolStripButton("saturation", R.drawable.pl_controls_saturation, activeTool == ToolKey.FX_SATURATION || effects.proAdjustments.saturation != 0f) { onToggleTool(ToolKey.FX_SATURATION) }
    }
}

@Composable
private fun DrawModeFlatStrip(
    ui: LumaUiState,
    renderEyedropperBitmap: () -> Bitmap?,
    buildEyedropperSources: () -> List<EyedropperSource>,
    onUpdateBrush: (
        color: Int?,
        size: Float?,
        isEraser: Boolean?,
        smoothness: Float?,
        fillInside: Boolean?,
        isDashed: Boolean?,
        isNeon: Boolean?,
        neonRadius: Float?
    ) -> Unit,
    onUndoStroke: () -> Unit,
    onApply: () -> Unit,
    onCancel: () -> Unit
) {
    DrawerWithConfirmColumn(
        fixedHeight = 72.dp,
        confirmWidth = 48.dp,
        leftContent = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val brushCtx = LocalContext.current
                var savedBrushes by remember { mutableStateOf(CustomAssetLibrary.listBrushes(brushCtx)) }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PixelLabFlatButton("Brush", !ui.drawIsEraser, iconRes = R.drawable.pl_controls_draw) { onUpdateBrush(null, null, false, null, null, null, null, null) }
                    PixelLabFlatButton("Eraser", ui.drawIsEraser, iconRes = R.drawable.pl_controls_eraser) { onUpdateBrush(null, null, true, null, null, null, null, null) }
                    PixelLabFlatButton("Undo", false, iconRes = R.drawable.pl_action_undo, onClick = onUndoStroke)
                    PixelLabFlatButton("+ Add Brush", false, icon = LumaLabIcons.Add) {
                        val preset = CustomBrushPreset(
                            id = java.util.UUID.randomUUID().toString().take(8),
                            name = "Brush ${savedBrushes.size + 1}",
                            size = ui.drawSize,
                            smoothness = ui.drawSmoothness,
                            isDashed = ui.drawIsDashed,
                            isNeon = ui.drawIsNeon,
                            neonRadius = ui.drawNeonRadius,
                            color = ui.drawColor
                        )
                        savedBrushes = CustomAssetLibrary.saveBrush(brushCtx, preset)
                    }
                    savedBrushes.forEach { bp ->
                        PixelLabFlatButton(bp.name, false) {
                            onUpdateBrush(bp.color, bp.size, false, bp.smoothness, null, bp.isDashed, bp.isNeon, bp.neonRadius)
                        }
                    }
                }
            }

            if (!ui.drawIsEraser) {
                ColorSwatchStrip(
                    selectedColor = ui.drawColor,
                    onRequestEyedropperBitmap = renderEyedropperBitmap,
                    onRequestEyedropperSources = buildEyedropperSources
                ) {
                    onUpdateBrush(it, null, false, null, null, null, null, null)
                }
            }

            PixelLabSlider("pen size", ui.drawSize, 2f..72f, "${ui.drawSize.roundToInt()}", nudgeStep = 1f) {
                onUpdateBrush(null, it, null, null, null, null, null, null)
            }
            PixelLabSlider("smoothness", ui.drawSmoothness * 100f, 0f..100f, "${(ui.drawSmoothness * 100).roundToInt()}", nudgeStep = 2f) {
                onUpdateBrush(null, null, null, it / 100f, null, null, null, null)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PixelLabFlatButton("Fill Inside", ui.drawFillInside, icon = LumaLabIcons.ShapeCircle) {
                    onUpdateBrush(null, null, null, null, !ui.drawFillInside, null, null, null)
                }
                PixelLabFlatButton("Dashed", ui.drawIsDashed, icon = LumaLabIcons.MoreHoriz) {
                    onUpdateBrush(null, null, null, null, null, !ui.drawIsDashed, null, null)
                }
                PixelLabFlatButton("Neon / Blur", ui.drawIsNeon, icon = LumaLabIcons.EffectsTab) {
                    onUpdateBrush(null, null, null, null, null, null, !ui.drawIsNeon, null)
                }
            }

            if (ui.drawIsNeon) {
                PixelLabSlider("blur radius", ui.drawNeonRadius, 2f..36f, "${ui.drawNeonRadius.roundToInt()}", nudgeStep = 1f) {
                    onUpdateBrush(null, null, null, null, null, null, null, it)
                }
            }
            }
        },
        rightContent = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LumaColors.PureBlack)
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clickable(onClick = onApply),
                    contentAlignment = Alignment.Center
                ) {
                    PixelLabIcon(R.drawable.pl_done, "Apply", Color.White, Modifier.size(22.dp))
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clickable(onClick = onCancel),
                    contentAlignment = Alignment.Center
                ) {
                    PixelLabIcon(R.drawable.pl_cancel, "Cancel", Color.White, Modifier.size(20.dp))
                }
            }
        }
    )
}

@Composable
private fun ToolParameterContent(
    tool: ToolKey,
    ui: LumaUiState,
    project: ProjectState,
    renderEyedropperBitmap: () -> Bitmap?,
    buildEyedropperSources: () -> List<EyedropperSource>,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateText: (Boolean, (TextLayer) -> TextLayer) -> Unit,
    onUpdateLayer: (Boolean, (CanvasLayer) -> CanvasLayer) -> Unit,
    onUpdateShape: (Boolean, (ShapeLayer) -> ShapeLayer) -> Unit,
    onUpdateImage: (Boolean, (ImageLayer) -> ImageLayer) -> Unit,
    onUpdateBezierLayer: (Boolean, (BezierLayer) -> BezierLayer) -> Unit,
    onUpdateArrowLayer: (Boolean, (ArrowLayer) -> ArrowLayer) -> Unit,
    onUpdateVectorLayer: (Boolean, (VectorLayer) -> VectorLayer) -> Unit,
    onUpdateVectorizeParams: (VectorizeMode?, Int?, Float?, Boolean?, Float?, Boolean?, Float?, Boolean?, Boolean?, Float?) -> Unit,
    onApplyVectorize: () -> Unit,
    onApplyVectorizeAndEditNodes: () -> Unit,
    onSelectSiblingBezier: (Int) -> Unit,
    onSaveVectorSvg: (ExportFormat) -> Unit,
    onSetBezierEditMode: (Int) -> Unit,
    onToggleBezierTextMode: () -> Unit,
    onEditBezierText: () -> Unit,
    onOpenBezierFontDialog: () -> Unit,
    onSelectBezierNode: (Int?) -> Unit,
    onAddStickerItem: (AssetMediaItem) -> Unit,
    onUpdateTransform: (Float?, Float?, Float?, Float?, Float?, Boolean) -> Unit,
    liveTransform: LiveTransformPreview? = null,
    liveTransformFlow: kotlinx.coroutines.flow.StateFlow<LiveTransformPreview?>? = null,
    onUpdateLiveTransform: (String, Float, Float, Float, Float, Float, Float?) -> Unit = { _, _, _, _, _, _, _ -> },
    onCommitLiveTransform: () -> Unit = {},
    onAlignRelative: (Float?, Float?, Int) -> Unit,
    onDistributeLayers: (Int, Int, Float?) -> Unit = { _, _, _ -> },
    onAddShape: (ShapeType) -> Unit,
    onPickTexture: () -> Unit,
    onSetBackground: (CanvasBackground) -> Unit,
    onRotateCanvas90: () -> Unit,
    onUpdateEffects: (Boolean, (GlobalEffects) -> GlobalEffects) -> Unit,
    onOpenTextStylesBrowser: () -> Unit,
    onSaveTextStyle: () -> Unit,
    onApplyToolDrawer: () -> Unit,
    onSwitchTool: (ToolKey) -> Unit = {},
    onOpenEraseColorLoupe: (Int) -> Unit = {},
    onToggleFilterBrush: (isGlobal: Boolean) -> Unit = {},
    onUpdateFilterBrush: (size: Float?, eraser: Boolean?) -> Unit = { _, _ -> },
    onClearFilterBrush: (isGlobal: Boolean) -> Unit = {},
    onAddCustomSticker: (String, String) -> Unit = { _, _ -> },
    onPickDesignerIcon: (org.lumalab.app.assets.DesignerVectorIcon) -> Unit = {},
    onOpenProSuiteDialog: (org.lumalab.app.ui.dialogs.ProSuiteDialogType) -> Unit = {},
    onAutoFitTextFontSize: () -> Unit = {},
    onCommitEditedImageBitmap: (String, Bitmap) -> Unit = { _, _ -> },
    onEditInShapeText: () -> Unit = {},
    onOpenInShapeFontDialog: () -> Unit = {},
    onAddLinkedTextFrame: () -> Unit = {},
    onLinkFramesFlow: (Set<String>) -> Unit = {},
    onUnlinkFrameFlow: () -> Unit = {},
    onUpdateInShapeText: (Boolean, Boolean, (ShapeInTextConfig) -> ShapeInTextConfig) -> Unit = { _, _, _ -> },
    onSelectLayerById: (String) -> Unit = {},
    onTogglePreviewMode: () -> Unit = {},
    onUpdateGridConfig: ((GridConfig) -> GridConfig) -> Unit = {},
    onInsertColumnBreak: () -> Unit = {},
    onInsertBoxBreak: () -> Unit = {},
    stickerNavRequest: AssetNavigateRequest? = null,
    onOpenDownloadsManager: (() -> Unit)? = null,
    onOpenAssetSettings: (() -> Unit)? = null,
) {
    val selected = project.selectedLayer
    val textLayer = selected as? TextLayer

    when (tool) {
        ToolKey.TEXT_STYLES, ToolKey.TEXT_SIZE, ToolKey.TEXT_PADDING, ToolKey.TEXT_COLOR,
        ToolKey.TEXT_STYLE, ToolKey.TEXT_FORMAT, ToolKey.TEXT_ALIGN, ToolKey.TEXT_SPACING,
        ToolKey.TEXT_LINE_SPACING, ToolKey.TEXT_BACKGROUND, ToolKey.TEXT_3D_DEPTH,
        ToolKey.TEXT_3D_SHADOW, ToolKey.TEXT_REFLECTION, ToolKey.TEXT_CURVE -> if (textLayer != null) {
            ToolTextParameterContent(
                tool = tool,
                textLayer = textLayer,
                renderEyedropperBitmap = renderEyedropperBitmap,
                buildEyedropperSources = buildEyedropperSources,
                onBeginGesture = onBeginGesture,
                onEndGesture = onEndGesture,
                onUpdateText = onUpdateText,
                liveTransform = liveTransform,
                liveTransformFlow = liveTransformFlow,
                onUpdateLiveTransform = onUpdateLiveTransform,
                onCommitLiveTransform = onCommitLiveTransform,
                onAlignRelative = onAlignRelative,
                onDistributeLayers = onDistributeLayers,
                onOpenTextStylesBrowser = onOpenTextStylesBrowser,
                onSaveTextStyle = onSaveTextStyle,
                onApplyToolDrawer = onApplyToolDrawer,
                onSwitchTool = onSwitchTool
            )
        }
        ToolKey.TEXT_WRAP, ToolKey.TEXT_COLUMNS, ToolKey.LAYER_TEXT_WRAP, ToolKey.BG_PAGE_LAYOUT -> ToolPublishingParameterContent(
            tool = tool,
            ui = ui,
            project = project,
            selected = selected,
            textLayer = textLayer,
            onBeginGesture = onBeginGesture,
            onEndGesture = onEndGesture,
            onUpdateText = onUpdateText,
            onAutoFitTextFontSize = onAutoFitTextFontSize,
            onUpdateImage = onUpdateImage,
            onUpdateShape = onUpdateShape,
            onUpdateVectorLayer = onUpdateVectorLayer,
            onUpdateBezierLayer = onUpdateBezierLayer,
            onUpdateInShapeText = onUpdateInShapeText,
            onEditInShapeText = onEditInShapeText,
            onOpenInShapeFontDialog = onOpenInShapeFontDialog,
            onAddLinkedTextFrame = onAddLinkedTextFrame,
            onLinkFramesFlow = onLinkFramesFlow,
            onUnlinkFrameFlow = onUnlinkFrameFlow,
            onInsertColumnBreak = onInsertColumnBreak,
            onInsertBoxBreak = onInsertBoxBreak,
            onSelectLayerById = onSelectLayerById,
            onTogglePreviewMode = onTogglePreviewMode,
            onUpdateGridConfig = onUpdateGridConfig
        )
        ToolKey.TEXT_TEXTURE, ToolKey.LAYER_TEXTURE,
        ToolKey.TEXT_STROKE, ToolKey.LAYER_STROKE,
        ToolKey.TEXT_SHADOW, ToolKey.LAYER_SHADOW,
        ToolKey.TEXT_INNER_SHADOW, ToolKey.LAYER_INNER_SHADOW,
        ToolKey.TEXT_EMBOSS, ToolKey.LAYER_EMBOSS,
        ToolKey.TEXT_FILTER, ToolKey.LAYER_FILTER,
        ToolKey.TEXT_OPACITY, ToolKey.LAYER_OPACITY,
        ToolKey.TEXT_ROTATE, ToolKey.LAYER_ROTATE,
        ToolKey.TEXT_3D_ROTATE, ToolKey.LAYER_3D_ROTATE,
        ToolKey.LAYER_3D_SHAPE,
        ToolKey.TEXT_PERSPECTIVE, ToolKey.LAYER_PERSPECTIVE -> if (selected != null) {
            ToolLayerEffectParameterContent(
                tool = tool,
                ui = ui,
                project = project,
                selected = selected,
                renderEyedropperBitmap = renderEyedropperBitmap,
                buildEyedropperSources = buildEyedropperSources,
                onBeginGesture = onBeginGesture,
                onEndGesture = onEndGesture,
                onUpdateLayer = onUpdateLayer,
                onUpdateTransform = onUpdateTransform,
                liveTransform = liveTransform,
                liveTransformFlow = liveTransformFlow,
                onUpdateLiveTransform = onUpdateLiveTransform,
                onCommitLiveTransform = onCommitLiveTransform,
                onPickTexture = onPickTexture,
                onToggleFilterBrush = onToggleFilterBrush,
                onUpdateFilterBrush = onUpdateFilterBrush,
                onClearFilterBrush = onClearFilterBrush
            )
        }
        ToolKey.STICKER_PICKER, ToolKey.BEZIER_EDITOR, ToolKey.ARROW_EDITOR,
        ToolKey.IMAGE_TO_VECTOR, ToolKey.LAYER_CORNERS, ToolKey.LAYER_BLENDING,
        ToolKey.SHAPE_PICKER, ToolKey.LAYER_COLOR, ToolKey.LAYER_COLOR_OVERLAY,
        ToolKey.LAYER_ERASE_COLOR, ToolKey.LAYER_SIZE, ToolKey.LAYER_POSITION,
        ToolKey.LAYER_RELATIVE_POS, ToolKey.LAYER_LINK, ToolKey.BG_COLOR -> ToolShapeAndMiscParameterContent(
            tool = tool,
            ui = ui,
            project = project,
            selected = selected,
            renderEyedropperBitmap = renderEyedropperBitmap,
            buildEyedropperSources = buildEyedropperSources,
            onBeginGesture = onBeginGesture,
            onEndGesture = onEndGesture,
            onUpdateLayer = onUpdateLayer,
            onUpdateShape = onUpdateShape,
            onUpdateImage = onUpdateImage,
            onUpdateBezierLayer = onUpdateBezierLayer,
            onUpdateArrowLayer = onUpdateArrowLayer,
            onUpdateVectorLayer = onUpdateVectorLayer,
            onUpdateVectorizeParams = onUpdateVectorizeParams,
            onApplyVectorize = onApplyVectorize,
            onApplyVectorizeAndEditNodes = onApplyVectorizeAndEditNodes,
            onSelectSiblingBezier = onSelectSiblingBezier,
            onSaveVectorSvg = onSaveVectorSvg,
            onSetBezierEditMode = onSetBezierEditMode,
            onToggleBezierTextMode = onToggleBezierTextMode,
            onEditBezierText = onEditBezierText,
            onOpenBezierFontDialog = onOpenBezierFontDialog,
            onSelectBezierNode = onSelectBezierNode,
            onAddStickerItem = onAddStickerItem,
            onAddCustomSticker = onAddCustomSticker,
            onPickDesignerIcon = onPickDesignerIcon,
            stickerNavRequest = stickerNavRequest,
            onOpenDownloadsManager = onOpenDownloadsManager,
            onOpenAssetSettings = onOpenAssetSettings,
            onUpdateTransform = onUpdateTransform,
            liveTransform = liveTransform,
            liveTransformFlow = liveTransformFlow,
            onUpdateLiveTransform = onUpdateLiveTransform,
            onCommitLiveTransform = onCommitLiveTransform,
            onAlignRelative = onAlignRelative,
            onDistributeLayers = onDistributeLayers,
            onAddShape = onAddShape,
            onSetBackground = onSetBackground,
            onApplyToolDrawer = onApplyToolDrawer,
            onOpenEraseColorLoupe = onOpenEraseColorLoupe,
            onOpenProSuiteDialog = onOpenProSuiteDialog,
            onCommitEditedImageBitmap = onCommitEditedImageBitmap
        )
        ToolKey.FX_ROTATE, ToolKey.FX_VIGNETTE, ToolKey.FX_NOISE, ToolKey.FX_STRIPES,
        ToolKey.FX_BRIGHTNESS, ToolKey.FX_CONTRAST, ToolKey.FX_HUE, ToolKey.FX_SATURATION -> ToolFxParameterContent(
            tool = tool,
            ui = ui,
            project = project,
            onBeginGesture = onBeginGesture,
            onEndGesture = onEndGesture,
            onRotateCanvas90 = onRotateCanvas90,
            onUpdateEffects = onUpdateEffects,
            onToggleFilterBrush = onToggleFilterBrush,
            onUpdateFilterBrush = onUpdateFilterBrush,
            onClearFilterBrush = onClearFilterBrush
        )
        else -> Unit
    }
}

@Composable
private fun ToolTextParameterContent(
    tool: ToolKey,
    textLayer: TextLayer,
    renderEyedropperBitmap: () -> Bitmap?,
    buildEyedropperSources: () -> List<EyedropperSource>,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateText: (Boolean, (TextLayer) -> TextLayer) -> Unit,
    liveTransform: LiveTransformPreview?,
    liveTransformFlow: kotlinx.coroutines.flow.StateFlow<LiveTransformPreview?>?,
    onUpdateLiveTransform: (String, Float, Float, Float, Float, Float, Float?) -> Unit,
    onCommitLiveTransform: () -> Unit,
    onAlignRelative: (Float?, Float?, Int) -> Unit,
    onDistributeLayers: (Int, Int, Float?) -> Unit,
    onOpenTextStylesBrowser: () -> Unit,
    onSaveTextStyle: () -> Unit,
    onApplyToolDrawer: () -> Unit,
    onSwitchTool: (ToolKey) -> Unit
) {
    when (tool) {
        ToolKey.TEXT_STYLES -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PixelLabFlatButton(
                        text = "Browse",
                        active = false,
                        modifier = Modifier.weight(1f),
                        iconRes = R.drawable.pl_controls_text_styles
                    ) {
                        onApplyToolDrawer()
                        onOpenTextStylesBrowser()
                    }
                    PixelLabFlatButton(
                        text = "Save",
                        active = false,
                        modifier = Modifier.weight(1f),
                        iconRes = R.drawable.pl_action_save
                    ) {
                        onSaveTextStyle()
                        onApplyToolDrawer()
                    }
                }
                QuickMetalGlassPresetBar(
                    activeType = textLayer.psFilter.activeEditEntry()?.filterType,
                    activeMaterial = textLayer.psFilter.material3d.takeIf { it.enabled }?.material,
                    onSelectMaterial = { mat ->
                        LumaAnalytics.trackEvent("use_3d_material", mat?.label ?: "none")
                        onBeginGesture()
                        onUpdateText(false) { l -> l.copy(psFilter = l.psFilter.withMaterial3D(mat)) }
                        onEndGesture()
                    },
                    onApplyPreset = { fType ->
                        onBeginGesture()
                        onUpdateText(false) { l ->
                            if (fType == null) {
                                l.copy(psFilter = PhotoshopFilterConfig())
                            } else {
                                l.copy(
                                    psFilter = PhotoshopFilterConfig().toggleEffect(fType),
                                    color = if (fType.name.startsWith("GOLD_")) 0xFFFFD760.toInt()
                                    else if (fType.name.startsWith("CHROME_") || fType.name.startsWith("SILVER_")) 0xFFE2E8F0.toInt()
                                    else l.color,
                                    shadow = if (!l.shadow.enabled) l.shadow.copy(enabled = true, blurRadius = 10f, offsetY = 5f, color = 0xAA000000.toInt()) else l.shadow
                                )
                            }
                        }
                        onEndGesture()
                    }
                )
            }
        }
        ToolKey.TEXT_SIZE -> if (textLayer != null) {
            val flowLive by (liveTransformFlow?.collectAsState() ?: remember { mutableStateOf(null) })
            val live = (flowLive ?: liveTransform)?.takeIf { it.layerId == textLayer.id }
            val effFs = live?.pendingTextFontSize ?: textLayer.fontSize
            PixelLabSlider("size", effFs.coerceIn(8f, 350f), 8f..350f, "${effFs.roundToInt()}", nudgeStep = 1f, allowUnboundedInput = true, onValueChangeFinished = onCommitLiveTransform) { nextFsRaw ->
                val nextFs = if (nextFsRaw in 8f..350f) nextFsRaw.roundToInt().toFloat() else nextFsRaw.coerceAtLeast(8f)
                val ratio = if (textLayer.fontSize > 1f) nextFs / textLayer.fontSize else 1f
                val nextSx = CanvasRenderer.clampSignedScale(textLayer.scaleX * ratio)
                val nextSy = CanvasRenderer.clampSignedScale(textLayer.scaleY * ratio)
                val (nextX, nextY) = CanvasRenderer.computeTopLeftAnchoredPosition(
                    layer = textLayer,
                    newScaleX = nextSx,
                    newScaleY = nextSy
                )
                onUpdateLiveTransform(
                    textLayer.id,
                    nextX,
                    nextY,
                    nextSx,
                    nextSy,
                    textLayer.rotation,
                    nextFs
                )
            }
            PixelLabToggleRow("Auto-fit inside Box", textLayer.autoFitBox) { autoEn ->
                onUpdateText(true) { l ->
                    val updated = l.copy(autoFitBox = autoEn)
                    if (autoEn) updated.copy(fontSize = CanvasRenderer.autoFitFontSizeForTextLayer(updated))
                    else updated
                }
            }
        }
        ToolKey.TEXT_PADDING -> if (textLayer != null) {
            PixelLabSlider("left/right padding", textLayer.paddingH, 0f..80f, onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdateText(false) { l -> l.copy(paddingH = it) }
            }
            PixelLabSlider("top/bottom padding", textLayer.paddingV, 0f..80f, onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdateText(false) { l -> l.copy(paddingV = it) }
            }
        }
        ToolKey.TEXT_COLOR -> if (textLayer != null) {
            var selStart by remember(textLayer.id, textLayer.text) { mutableIntStateOf(0) }
            var selEnd by remember(textLayer.id, textLayer.text) { mutableIntStateOf(textLayer.text.length) }
            val isFullSelection = selStart <= 0 && selEnd >= textLayer.text.length
            val previewAlign = when (textLayer.alignment) {
                TextAlignMode.CENTER, TextAlignMode.JUSTIFY_CENTER -> TextAlign.Center
                TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> TextAlign.Right
                TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL -> TextAlign.Justify
                TextAlignMode.LEFT -> TextAlign.Left
            }
            val previewDir = when (textLayer.textDirection) {
                TextDirectionMode.LTR -> TextDirection.Ltr
                TextDirectionMode.RTL -> TextDirection.Rtl
                TextDirectionMode.AUTO -> TextDirection.Content
            }
            val previewFontKeys = remember(textLayer.fontKey, textLayer.fontSpans) {
                (listOf(textLayer.fontKey) + textLayer.fontSpans.map { it.fontKey }).distinct()
            }
            val loadedPreviewFamilies by produceState<Map<String, FontFamily>>(
                initialValue = buildMap {
                    for (k in previewFontKeys) {
                        org.lumalab.app.engine.FontManager.getCachedBaseTypefaceOrNull(k)?.let { put(k, FontFamily(it)) }
                    }
                },
                key1 = previewFontKeys
            ) {
                val map = HashMap<String, FontFamily>(previewFontKeys.size)
                for (k in previewFontKeys) {
                    val tf = org.lumalab.app.engine.FontManager.getCachedBaseTypefaceOrNull(k)
                        ?: org.lumalab.app.engine.FontManager.loadTypefaceAsync(k)
                    map[k] = FontFamily(tf)
                }
                value = map
            }
            val baseFontFamily = loadedPreviewFamilies[textLayer.fontKey] ?: FontFamily.Default
            val spanFontFamilies = remember(textLayer.fontSpans, loadedPreviewFamilies) {
                textLayer.fontSpans.mapNotNull { sp ->
                    loadedPreviewFamilies[sp.fontKey]?.let { ff -> Triple(sp.start, sp.end, ff) }
                }
            }

            fun mergeColorSpan(existing: List<TextColorSpan>, incoming: TextColorSpan): List<TextColorSpan> {
                val s = minOf(incoming.start, incoming.end)
                val e = maxOf(incoming.start, incoming.end)
                if (s >= e) return existing
                val out = ArrayList<TextColorSpan>(existing.size + 2)
                for (sp in existing) {
                    if (sp.end <= s || sp.start >= e) {
                        out.add(sp)
                    } else {
                        if (sp.start < s) out.add(sp.copy(end = s))
                        if (sp.end > e) out.add(sp.copy(start = e))
                    }
                }
                out.add(incoming.copy(start = s, end = e))
                return out
            }

            val wrapBreaks = remember(
                textLayer.text, textLayer.width, textLayer.fontSize, textLayer.fontKey,
                textLayer.fontWeight, textLayer.isBold, textLayer.isItalic, textLayer.letterSpacing,
                textLayer.horizontalScale, textLayer.lineSpacing, textLayer.allCaps, textLayer.hyphenate,
                textLayer.paddingH, textLayer.indentLeft, textLayer.indentRight, textLayer.columnCount,
                textLayer.fontSpans, textLayer.alignment, textLayer.textDirection
            ) {
                CanvasRenderer.getCanvasSoftWrapBreaks(textLayer).toList()
            }

            ColorOrGradientSelector(
                selectedColor = textLayer.color,
                selectedGradient = textLayer.gradient,
                textForSelection = textLayer.text,
                selStart = selStart,
                selEnd = selEnd,
                textAlign = previewAlign,
                textDirection = previewDir,
                fontFamily = baseFontFamily,
                spanFontFamilies = spanFontFamilies,
                canvasSoftWrapBreaks = wrapBreaks,
                onSelectionRangeChange = { s, e -> selStart = s; selEnd = e },
                onResetSpans = { onUpdateText(false) { it.copy(colorSpans = emptyList()) } },
                onRequestEyedropperBitmap = renderEyedropperBitmap,
                onRequestEyedropperSources = buildEyedropperSources,
                onSelectSolid = { c ->
                    if (isFullSelection) {
                        onUpdateText(false) { it.copy(color = c, gradient = null, colorSpans = emptyList()) }
                    } else {
                        val span = TextColorSpan(selStart, selEnd, color = c, gradient = null)
                        onUpdateText(false) { it.copy(colorSpans = mergeColorSpan(it.colorSpans, span)) }
                    }
                },
                onSelectGradient = { g ->
                    if (isFullSelection) {
                        onUpdateText(false) { it.copy(gradient = g, colorSpans = emptyList()) }
                    } else {
                        val span = TextColorSpan(selStart, selEnd, color = null, gradient = g)
                        onUpdateText(false) { it.copy(colorSpans = mergeColorSpan(it.colorSpans, span)) }
                    }
                }
            )
        }
        ToolKey.TEXT_STYLE -> if (textLayer != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PixelLabFlatButton("B", textLayer.isBold, icon = LumaLabIcons.FormatBold) { onUpdateText(false) { it.copy(isBold = !it.isBold) } }
                PixelLabFlatButton("I", textLayer.isItalic, icon = LumaLabIcons.FormatItalic) { onUpdateText(false) { it.copy(isItalic = !it.isItalic) } }
                PixelLabFlatButton("U", textLayer.isUnderline, icon = LumaLabIcons.FormatUnderline) { onUpdateText(false) { it.copy(isUnderline = !it.isUnderline) } }
                PixelLabFlatButton("S", textLayer.isStrikethrough, icon = LumaLabIcons.FormatStrike) { onUpdateText(false) { it.copy(isStrikethrough = !it.isStrikethrough) } }
            }
        }
        ToolKey.TEXT_FORMAT -> if (textLayer != null) {
            TextFormatPanelContent(
                layer = textLayer,
                onBeginGesture = onBeginGesture,
                onEndGesture = onEndGesture,
                onUpdateText = onUpdateText,
                onAlignRelative = onAlignRelative,
                onDistributeLayers = onDistributeLayers,
                onOpenFontPicker = { onSwitchTool(ToolKey.TEXT_FONT) },
                onOpenColorPicker = { onSwitchTool(ToolKey.TEXT_COLOR) }
            )
        }
        ToolKey.TEXT_ALIGN -> if (textLayer != null) {
            // PixelLab 2x3 Alignment Grid FIRST: Top Row (Left | Center | Right) + Bottom Row (Top | Middle | Bottom)
            Text("Align (Horizontal & Vertical)", color = Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                FormatIconBtn(LumaLabIcons.AlignLeft, "Left", textLayer.alignment == TextAlignMode.LEFT, Modifier.weight(1f)) {
                    onUpdateText(true) { it.copy(alignment = TextAlignMode.LEFT) }
                }
                FormatIconBtn(LumaLabIcons.AlignCenter, "Center", textLayer.alignment == TextAlignMode.CENTER, Modifier.weight(1f)) {
                    onUpdateText(true) { it.copy(alignment = TextAlignMode.CENTER) }
                }
                FormatIconBtn(LumaLabIcons.AlignRight, "Right", textLayer.alignment == TextAlignMode.RIGHT, Modifier.weight(1f)) {
                    onUpdateText(true) { it.copy(alignment = TextAlignMode.RIGHT) }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                PixelLabFlatButton("Top", textLayer.verticalAlignment == TextVerticalAlign.TOP, Modifier.weight(1f)) {
                    onUpdateText(true) { it.copy(verticalAlignment = TextVerticalAlign.TOP) }
                }
                PixelLabFlatButton("Middle", textLayer.verticalAlignment == TextVerticalAlign.MIDDLE, Modifier.weight(1f)) {
                    onUpdateText(true) { it.copy(verticalAlignment = TextVerticalAlign.MIDDLE) }
                }
                PixelLabFlatButton("Bottom", textLayer.verticalAlignment == TextVerticalAlign.BOTTOM, Modifier.weight(1f)) {
                    onUpdateText(true) { it.copy(verticalAlignment = TextVerticalAlign.BOTTOM) }
                }
            }
            // Text Direction & Advanced Paragraph Controls below
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Dir:", color = Color(0xFFB5A98A), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                PixelLabFlatButton("Horizontal", !textLayer.isVerticalText) {
                    onUpdateText(true) {
                        val updated = it.copy(isVerticalText = false)
                        updated.copy(height = CanvasRenderer.measureTextLayerHeight(updated))
                    }
                }
                PixelLabFlatButton("Vertical", textLayer.isVerticalText) {
                    onUpdateText(true) {
                        val updated = it.copy(isVerticalText = true)
                        updated.copy(height = CanvasRenderer.measureTextLayerHeight(updated))
                    }
                }
            }
            if (textLayer.isVerticalText) {
                Text("Vertical Justify (Always Active)", color = Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    listOf(
                        TextVerticalAlign.JUSTIFY_TOP to "V Justify Top",
                        TextVerticalAlign.JUSTIFY_CENTER to "V Justify C",
                        TextVerticalAlign.JUSTIFY_BOTTOM to "V Justify Bot",
                        TextVerticalAlign.JUSTIFY_ALL to "V Justify All"
                    ).forEach { (mode, lbl) ->
                        PixelLabFlatButton(lbl, textLayer.verticalAlignment == mode) {
                            onUpdateText(true) { it.copy(verticalAlignment = mode) }
                        }
                    }
                }
            }
            Text("Justify (Always Active)", color = Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                listOf(
                    TextAlignMode.JUSTIFY to "Justify Last L",
                    TextAlignMode.JUSTIFY_CENTER to "Justify Last C",
                    TextAlignMode.JUSTIFY_RIGHT to "Justify Last R",
                    TextAlignMode.JUSTIFY_ALL to "Justify All"
                ).forEach { (mode, label) ->
                    PixelLabFlatButton(label, textLayer.alignment == mode, icon = LumaLabIcons.AlignJustify) {
                        onUpdateText(true) { it.copy(alignment = mode) }
                    }
                }
            }
            PixelLabSlider("Left Indent", textLayer.indentLeft, 0f..160f, "${textLayer.indentLeft.roundToInt()} px", onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdateText(false) { l -> l.copy(indentLeft = it) }
            }
            PixelLabSlider("Right Indent", textLayer.indentRight, 0f..160f, "${textLayer.indentRight.roundToInt()} px", onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdateText(false) { l -> l.copy(indentRight = it) }
            }
            PixelLabSlider("First-Line Indent", textLayer.indentFirstLine, 0f..160f, "${textLayer.indentFirstLine.roundToInt()} px", onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdateText(false) { l -> l.copy(indentFirstLine = it) }
            }
            PixelLabSlider("Space Before", textLayer.spaceBefore, 0f..120f, "${textLayer.spaceBefore.roundToInt()} px", onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdateText(false) { l ->
                    val u = l.copy(spaceBefore = it)
                    u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                }
            }
            PixelLabSlider("Space After", textLayer.spaceAfter, 0f..120f, "${textLayer.spaceAfter.roundToInt()} px", onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdateText(false) { l ->
                    val u = l.copy(spaceAfter = it)
                    u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                }
            }
            PixelLabToggleRow("Hyphenate", textLayer.hyphenate) { en ->
                onUpdateText(true) { l -> l.copy(hyphenate = en) }
            }
        }
        ToolKey.TEXT_SPACING -> if (textLayer != null) {
            PixelLabSlider("spacing", textLayer.letterSpacing * 100f, -10f..60f, "${(textLayer.letterSpacing * 100).roundToInt()}", nudgeStep = 1f, resetValue = 0f, onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdateText(false) { l ->
                    val u = l.copy(letterSpacing = it / 100f)
                    if (u.areaHeight <= 0f) u.copy(height = CanvasRenderer.measureTextLayerHeight(u)) else u
                }
            }
        }
        ToolKey.TEXT_LINE_SPACING -> if (textLayer != null) {
            val effLeadingNow = if (textLayer.autoLeading) 1.15f else textLayer.lineSpacing
            PixelLabSlider("line spacing", effLeadingNow * 100f, 70f..240f, "${(effLeadingNow * 100).roundToInt()}", nudgeStep = 2f, resetValue = 115f, onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdateText(false) { l ->
                    val u = l.copy(autoLeading = false, lineSpacing = it / 100f)
                    if (u.areaHeight <= 0f) u.copy(height = CanvasRenderer.measureTextLayerHeight(u)) else u
                }
            }
        }
        ToolKey.TEXT_BACKGROUND -> if (textLayer != null) {
            val isEnabled = textLayer.textBgColor != null || textLayer.textBgGradient != null
            PixelLabToggleRow("Enabled", isEnabled) { en ->
                onUpdateText(false) {
                    if (en) it.copy(textBgColor = 0xCC000000.toInt(), textBgGradient = null)
                    else it.copy(textBgColor = null, textBgGradient = null)
                }
            }
            if (isEnabled) {
                ColorOrGradientSelector(
                    selectedColor = textLayer.textBgColor ?: 0xCC000000.toInt(),
                    selectedGradient = textLayer.textBgGradient,
                    onRequestEyedropperBitmap = renderEyedropperBitmap,
                    onRequestEyedropperSources = buildEyedropperSources,
                    onSelectSolid = { c -> onUpdateText(false) { it.copy(textBgColor = c, textBgGradient = null) } },
                    onSelectGradient = { g -> onUpdateText(false) { it.copy(textBgColor = null, textBgGradient = g) } }
                )
                PixelLabSlider("Left Padding", textLayer.paddingLeft, -500f..500f, "${textLayer.paddingLeft.roundToInt()}", resetValue = 0f, allowUnboundedInput = true, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateText(false) { l -> l.copy(paddingLeft = it) }
                }
                PixelLabSlider("Right Padding", textLayer.paddingRight, -500f..500f, "${textLayer.paddingRight.roundToInt()}", resetValue = 0f, allowUnboundedInput = true, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateText(false) { l -> l.copy(paddingRight = it) }
                }
                PixelLabSlider("Top Padding", textLayer.paddingTop, -500f..500f, "${textLayer.paddingTop.roundToInt()}", resetValue = 0f, allowUnboundedInput = true, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateText(false) { l -> l.copy(paddingTop = it) }
                }
                PixelLabSlider("Bottom Padding", textLayer.paddingBottom, -500f..500f, "${textLayer.paddingBottom.roundToInt()}", resetValue = 0f, allowUnboundedInput = true, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateText(false) { l -> l.copy(paddingBottom = it) }
                }
                PixelLabSlider("Radius", textLayer.textBgRadius, 0f..100f, "${textLayer.textBgRadius.roundToInt()}", resetValue = 0f, allowUnboundedInput = true, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateText(false) { l -> l.copy(textBgRadius = it.coerceAtLeast(0f)) }
                }
            }
        }
        ToolKey.TEXT_3D_DEPTH -> {
            PixelLabLayer3DEditor(
                cfg = textLayer.toLayer3DConfig(),
                renderEyedropperBitmap = renderEyedropperBitmap,
                buildEyedropperSources = buildEyedropperSources,
                onBeginGesture = onBeginGesture,
                onEndGesture = onEndGesture
            ) { nextCfg ->
                onUpdateText(false) { it.withLayer3DConfig(nextCfg) }
            }
        }
        ToolKey.TEXT_3D_SHADOW -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PixelLabToggleRow("Enabled", textLayer.shadow3dEnabled) { en ->
                    onUpdateText(false) { it.copy(shadow3dEnabled = en) }
                }
                if (textLayer.shadow3dEnabled) {
                    ColorSwatchStrip(
                        selectedColor = textLayer.shadow3dColor,
                        onRequestEyedropperBitmap = renderEyedropperBitmap,
                        onRequestEyedropperSources = buildEyedropperSources
                    ) { c -> onUpdateText(false) { it.copy(shadow3dColor = c) } }
                    PixelLabSlider("opacity", textLayer.shadow3dOpacity, 0f..100f, "${textLayer.shadow3dOpacity.roundToInt()}%", onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateText(false) { l -> l.copy(shadow3dOpacity = it) }
                    }
                    PixelLabSlider("blur radius", textLayer.shadow3dBlur, 0f..25f, "${textLayer.shadow3dBlur.roundToInt()}", onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateText(false) { l -> l.copy(shadow3dBlur = it) }
                    }
                    PixelLabSlider("expand by", textLayer.shadow3dExpand, 0f..100f, "${textLayer.shadow3dExpand.roundToInt()}%", onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateText(false) { l -> l.copy(shadow3dExpand = it) }
                    }
                }
            }
        }
        ToolKey.TEXT_REFLECTION -> {
            PixelLabToggleRow("Enabled", textLayer.reflectionEnabled) { en ->
                onUpdateText(false) { it.copy(reflectionEnabled = en) }
            }
            if (textLayer.reflectionEnabled) {
                PixelLabSlider("vertical offset", textLayer.reflectionOffsetY, -100f..100f, "${textLayer.reflectionOffsetY.roundToInt()}", resetValue = 0f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateText(false) { l -> l.copy(reflectionOffsetY = it) }
                }
                PixelLabSlider("opacity", textLayer.reflectionOpacity * 100f, 0f..100f, "${(textLayer.reflectionOpacity * 100f).roundToInt()}%", onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateText(false) { l -> l.copy(reflectionOpacity = it / 100f) }
                }
            }
        }
        ToolKey.TEXT_CURVE -> {
            var lastCurveAngle by remember(textLayer.id) {
                mutableFloatStateOf(if (kotlin.math.abs(textLayer.curveAngle) > 0.5f) textLayer.curveAngle else 60f)
            }
            if (kotlin.math.abs(textLayer.curveAngle) > 0.5f) {
                lastCurveAngle = textLayer.curveAngle
            }
            val curveEnabled = kotlin.math.abs(textLayer.curveAngle) > 0.5f
            val curvePct = ((textLayer.curveAngle / 360f) * 100f).roundToInt()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    PixelLabToggleRow("Enabled", curveEnabled) { en ->
                        onUpdateText(true) { l ->
                            l.copy(curveAngle = if (en) lastCurveAngle else 0f)
                        }
                    }
                }
                PixelLabFlatButton("Reset", false, iconRes = R.drawable.pl_reset_24) {
                    onUpdateText(true) { l -> l.copy(curveAngle = 0f) }
                }
            }
            PixelLabSlider(
                "bending",
                textLayer.curveAngle,
                -360f..360f,
                "${curvePct}%",
                resetValue = 0f,
                onValueChangeFinished = onEndGesture
            ) {
                onBeginGesture(); onUpdateText(false) { l -> l.copy(curveAngle = it) }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                TextPathPreset.entries.forEach { preset ->
                    PixelLabFlatButton(preset.label, textLayer.textPathPreset == preset) {
                        onUpdateText(true) { l -> l.copy(textPathPreset = preset) }
                    }
                }
            }
            if (textLayer.textPathPreset != TextPathPreset.NONE) {
                PixelLabSlider(
                    "path depth",
                    textLayer.textPathIntensity,
                    -100f..100f,
                    "${textLayer.textPathIntensity.roundToInt()}%",
                    resetValue = 50f,
                    onValueChangeFinished = onEndGesture
                ) {
                    onBeginGesture(); onUpdateText(false) { l -> l.copy(textPathIntensity = it) }
                }
                PixelLabSlider(
                    "path offset",
                    textLayer.textPathOffset,
                    -100f..100f,
                    "${textLayer.textPathOffset.roundToInt()}%",
                    resetValue = 0f,
                    onValueChangeFinished = onEndGesture
                ) {
                    onBeginGesture(); onUpdateText(false) { l -> l.copy(textPathOffset = it) }
                }
            }
        }
        else -> Unit
    }
}

@Composable
private fun ToolLayerEffectParameterContent(
    tool: ToolKey,
    ui: LumaUiState,
    project: ProjectState,
    selected: CanvasLayer,
    renderEyedropperBitmap: () -> Bitmap?,
    buildEyedropperSources: () -> List<EyedropperSource>,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateLayer: (Boolean, (CanvasLayer) -> CanvasLayer) -> Unit,
    onUpdateTransform: (Float?, Float?, Float?, Float?, Float?, Boolean) -> Unit,
    liveTransform: LiveTransformPreview?,
    liveTransformFlow: kotlinx.coroutines.flow.StateFlow<LiveTransformPreview?>?,
    onUpdateLiveTransform: (String, Float, Float, Float, Float, Float, Float?) -> Unit,
    onCommitLiveTransform: () -> Unit,
    onPickTexture: () -> Unit,
    onToggleFilterBrush: (isGlobal: Boolean) -> Unit,
    onUpdateFilterBrush: (size: Float?, eraser: Boolean?) -> Unit,
    onClearFilterBrush: (isGlobal: Boolean) -> Unit
) {
    when (tool) {
        ToolKey.TEXT_TEXTURE, ToolKey.LAYER_TEXTURE -> {
            val (curTex, curScale, curMaintain) = UniversalLayerToolHelper.getTexture(selected)
            val texBmp by produceState<Bitmap?>(initialValue = null, key1 = curTex) {
                value = if (curTex.isNullOrBlank()) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    BitmapUtils.getCachedBitmap(curTex, 256, allowSyncDecode = true)
                }
            }

            // PixelLab Texture UI: preview thumbnail + [Pick/Change] & [Delete] icons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(LumaColors.RowBg)
                        .border(1.dp, LumaColors.Divider)
                        .clickable(onClick = onPickTexture),
                    contentAlignment = Alignment.Center
                ) {
                    val loadedTex = texBmp
                    if (loadedTex != null && !loadedTex.isRecycled) {
                        Image(
                            bitmap = loadedTex.asImageBitmap(),
                            contentDescription = "Texture",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        PixelLabIcon(R.drawable.pl_controls_gallery, "Pick Texture", LumaColors.TextMuted, Modifier.size(24.dp))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(LumaColors.SubtleBox)
                            .border(1.dp, LumaColors.Divider)
                            .clickable(onClick = onPickTexture),
                        contentAlignment = Alignment.Center
                    ) {
                        PixelLabIcon(R.drawable.pl_controls_gallery, "Change", Color.White, Modifier.size(20.dp))
                    }
                    if (curTex != null) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(LumaColors.SubtleBox)
                                .border(1.dp, LumaColors.Divider)
                                .clickable {
                                    onUpdateLayer(false) { l -> UniversalLayerToolHelper.setTexture(l, path = null) }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            PixelLabIcon(R.drawable.pl_controls_delete, "Remove", LumaColors.Danger, Modifier.size(20.dp))
                        }
                    }
                }
            }
            if (curTex != null) {
                PixelLabToggleRow("Maintain ratio", curMaintain) { en ->
                    onUpdateLayer(false) { l -> UniversalLayerToolHelper.setTexture(l, maintainRatio = en) }
                }
                PixelLabSlider("Scale", curScale * 100f, 25f..300f, "${(curScale * 100).roundToInt()}%", nudgeStep = 5f, onValueChangeFinished = onEndGesture) { sc ->
                    onBeginGesture()
                    onUpdateLayer(false) { l -> UniversalLayerToolHelper.setTexture(l, scale = sc / 100f) }
                }
            }
        }
        ToolKey.TEXT_STROKE, ToolKey.LAYER_STROKE -> if (selected != null) {
            PixelLabToggleRow("Enabled", selected.stroke.enabled) { en ->
                onUpdateLayer(false) { it.withCommon(stroke = it.stroke.copy(enabled = en)) }
            }
            if (selected.stroke.enabled) {
                val strokeAlphaPct = (((selected.stroke.color ushr 24) and 0xFF) / 255f) * 100f
                PixelLabSlider("stroke width", selected.stroke.width, 1f..64f, "${selected.stroke.width.roundToInt()} px", onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateLayer(false) { l -> l.withCommon(stroke = l.stroke.copy(width = it)) }
                }
                PixelLabSlider("stroke opacity", strokeAlphaPct, 5f..100f, "${strokeAlphaPct.roundToInt()}%", resetValue = 100f, onValueChangeFinished = onEndGesture) { pct ->
                    onBeginGesture()
                    onUpdateLayer(false) { l ->
                        val a = ((pct / 100f).coerceIn(0.05f, 1f) * 255f).roundToInt()
                        val col = (a shl 24) or (l.stroke.color and 0x00FFFFFF)
                        l.withCommon(stroke = l.stroke.copy(color = col))
                    }
                }
                ColorSwatchStrip(
                    selected.stroke.color,
                    onRequestEyedropperBitmap = renderEyedropperBitmap,
                    onRequestEyedropperSources = buildEyedropperSources
                ) { c ->
                    onUpdateLayer(false) { it.withCommon(stroke = it.stroke.copy(color = c)) }
                }
            }
        }
        ToolKey.TEXT_SHADOW, ToolKey.LAYER_SHADOW -> if (selected != null) {
            PixelLabToggleRow("Enabled", selected.shadow.enabled) { en ->
                onUpdateLayer(false) { it.withCommon(shadow = it.shadow.copy(enabled = en)) }
            }
            if (selected.shadow.enabled) {
                val shadAlphaPct = (((selected.shadow.color ushr 24) and 0xFF) / 255f) * 100f
                PixelLabSlider("blur radius", selected.shadow.blurRadius, 0f..56f, "${selected.shadow.blurRadius.roundToInt()} px", onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateLayer(false) { l -> l.withCommon(shadow = l.shadow.copy(blurRadius = it)) }
                }
                PixelLabSlider("opacity", shadAlphaPct, 5f..100f, "${shadAlphaPct.roundToInt()}%", resetValue = 67f, onValueChangeFinished = onEndGesture) { pct ->
                    onBeginGesture()
                    onUpdateLayer(false) { l ->
                        val a = ((pct / 100f).coerceIn(0.05f, 1f) * 255f).roundToInt()
                        l.withCommon(shadow = l.shadow.copy(color = (a shl 24) or (l.shadow.color and 0x00FFFFFF)))
                    }
                }
                PixelLabSlider("offset x", selected.shadow.offsetX, -40f..40f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateLayer(false) { l -> l.withCommon(shadow = l.shadow.copy(offsetX = it)) }
                }
                PixelLabSlider("offset y", selected.shadow.offsetY, -40f..40f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateLayer(false) { l -> l.withCommon(shadow = l.shadow.copy(offsetY = it)) }
                }
                ColorSwatchStrip(
                    selected.shadow.color,
                    onRequestEyedropperBitmap = renderEyedropperBitmap,
                    onRequestEyedropperSources = buildEyedropperSources
                ) { c ->
                    onUpdateLayer(false) { it.withCommon(shadow = it.shadow.copy(color = c)) }
                }
            }
        }
        ToolKey.TEXT_INNER_SHADOW, ToolKey.LAYER_INNER_SHADOW -> if (selected != null) {
            val cur = UniversalLayerToolHelper.getInnerShadow(selected)
            if (cur != null) {
                fun setInner(s: ShadowConfig) {
                    onUpdateLayer(false) { l -> UniversalLayerToolHelper.setInnerShadow(l, s) }
                }
                PixelLabToggleRow("Enabled", cur.enabled) { en -> setInner(cur.copy(enabled = en)) }
                if (cur.enabled) {
                    val innerAlphaPct = (((cur.color ushr 24) and 0xFF) / 255f) * 100f
                    PixelLabSlider("blur radius", cur.blurRadius, 0f..36f, "${cur.blurRadius.roundToInt()} px", onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); setInner(cur.copy(blurRadius = it))
                    }
                    PixelLabSlider("opacity", innerAlphaPct, 5f..100f, "${innerAlphaPct.roundToInt()}%", resetValue = 67f, onValueChangeFinished = onEndGesture) { pct ->
                        onBeginGesture()
                        val a = ((pct / 100f).coerceIn(0.05f, 1f) * 255f).roundToInt()
                        setInner(cur.copy(color = (a shl 24) or (cur.color and 0x00FFFFFF)))
                    }
                    PixelLabSlider("offset x", cur.offsetX, -30f..30f, "${cur.offsetX.roundToInt()} px", resetValue = 4f, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); setInner(cur.copy(offsetX = it))
                    }
                    PixelLabSlider("offset y", cur.offsetY, -30f..30f, "${cur.offsetY.roundToInt()} px", resetValue = 6f, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); setInner(cur.copy(offsetY = it))
                    }
                    ColorSwatchStrip(
                        cur.color,
                        onRequestEyedropperBitmap = renderEyedropperBitmap,
                        onRequestEyedropperSources = buildEyedropperSources
                    ) { c ->
                        setInner(cur.copy(color = c))
                    }
                }
            }
        }
        ToolKey.TEXT_EMBOSS, ToolKey.LAYER_EMBOSS -> if (selected != null) {
            PixelLabToggleRow("Enabled", selected.emboss.enabled) { en ->
                onUpdateLayer(false) { it.withCommon(emboss = it.emboss.copy(enabled = en)) }
            }
            if (selected.emboss.enabled) {
                EmbossLightDial(selected.emboss.lightAngle) { ang ->
                    onUpdateLayer(false) { l -> l.withCommon(emboss = l.emboss.copy(lightAngle = ang)) }
                }
                PixelLabSlider("Intensity", selected.emboss.intensity * 100f, 0f..100f, "${(selected.emboss.intensity * 100).roundToInt()}", onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateLayer(false) { l -> l.withCommon(emboss = l.emboss.copy(intensity = it / 100f)) }
                }
                PixelLabSlider("Ambient Light", selected.emboss.ambient * 100f, 0f..100f, "${(selected.emboss.ambient * 100).roundToInt()}", onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateLayer(false) { l -> l.withCommon(emboss = l.emboss.copy(ambient = it / 100f)) }
                }
                PixelLabSlider("Specular Hardness", selected.emboss.specular * 100f, 0f..100f, "${(selected.emboss.specular * 100).roundToInt()}", onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateLayer(false) { l -> l.withCommon(emboss = l.emboss.copy(specular = it / 100f)) }
                }
                PixelLabSlider("Bevel", selected.emboss.bevel * 100f, 0f..100f, "${(selected.emboss.bevel * 100).roundToInt()}", onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateLayer(false) { l -> l.withCommon(emboss = l.emboss.copy(bevel = it / 100f)) }
                }
            }
        }
        ToolKey.TEXT_FILTER, ToolKey.LAYER_FILTER -> if (UniversalLayerToolHelper.supportsLayerFilter(selected) && selected != null) {
            val curFilter = UniversalLayerToolHelper.getFilter(selected)
            val ctxLocal = LocalContext.current
            val scopeLocal = rememberCoroutineScope()
            PhotoshopFilterDrawerContent(
                config = curFilter,
                isImageLayer = selected !is TextLayer,
                brushActive = ui.filterBrushActive && curFilter.brushMaskEnabled,
                brushSize = ui.filterBrushSize,
                brushEraser = ui.filterBrushEraser,
                onToggleBrush = { onToggleFilterBrush(false) },
                onUpdateBrush = onUpdateFilterBrush,
                onClearBrush = { onClearFilterBrush(false) },
                onApplySmartMask = { mType, invert ->
                    scopeLocal.launch(kotlinx.coroutines.Dispatchers.Default) {
                        val sampleBmp = runCatching {
                            CanvasRenderer.renderLayerToBitmap(selected, project.canvasWidth, project.canvasHeight, 512)
                        }.getOrNull() ?: return@launch
                        val alpha = MaskRenderer.computeLightroomMaskAlpha(sampleBmp, LocalMaskAdjustment(type = mType, invert = invert))
                        val w = sampleBmp.width.coerceAtLeast(1)
                        val h = sampleBmp.height.coerceAtLeast(1)
                        val fname = "lfilter_smart_${selected.id}_${System.currentTimeMillis()}.png"
                        val (maskPath, maskBmp) = MaskRenderer.getOrCreateMaskBitmap(ctxLocal, fname, w.toFloat(), h.toFloat(), android.graphics.Color.TRANSPARENT)
                        val mw = maskBmp.width; val mh = maskBmp.height
                        val mPx = IntArray(mw * mh)
                        for (my in 0 until mh) {
                            val sy = (my * h / mh).coerceIn(0, h - 1)
                            val row = my * mw
                            for (mx in 0 until mw) {
                                val sx = (mx * w / mw).coerceIn(0, w - 1)
                                val a = (alpha[sy * w + sx] * 255f).roundToInt().coerceIn(0, 255)
                                mPx[row + mx] = (a shl 24) or 0x00FFFFFF
                            }
                        }
                        maskBmp.setPixels(mPx, 0, mw, 0, 0, mw, mh)
                        MaskRenderer.persistMaskBitmapAsync(maskPath, maskBmp)
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                            onUpdateLayer(true) { l ->
                                val f = UniversalLayerToolHelper.getFilter(l)
                                UniversalLayerToolHelper.setFilter(
                                    l,
                                    f.copy(brushMaskEnabled = true, brushMaskPath = maskPath, brushMaskVersion = f.brushMaskVersion + 1)
                                )
                            }
                        }
                    }
                },
                onBeginGesture = onBeginGesture,
                onEndGesture = onEndGesture,
                onUpdateConfig = { next ->
                    onUpdateLayer(false) { l -> UniversalLayerToolHelper.setFilter(l, next) }
                }
            )
        }
        ToolKey.TEXT_OPACITY, ToolKey.LAYER_OPACITY -> if (selected != null) {
            PixelLabSlider("opacity", selected.opacity * 100f, 5f..100f, "${(selected.opacity * 100).roundToInt()}%", onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdateLayer(false) { l -> l.withCommon(opacity = it / 100f) }
            }
        }
        ToolKey.TEXT_ROTATE, ToolKey.LAYER_ROTATE -> if (selected != null) {
            val flowLive by (liveTransformFlow?.collectAsState() ?: remember { mutableStateOf(null) })
            val curLive = flowLive ?: liveTransform
            if (selected !is GroupLayer) {
                val live = curLive?.takeIf { it.layerId == selected.id }
                val effRot = live?.rotation ?: selected.rotation
                PixelLabSlider("angle", effRot, -180f..180f, "${effRot.roundToInt()}°", resetValue = 0f, onValueChangeFinished = onCommitLiveTransform) { deg ->
                    onUpdateLiveTransform(selected.id, selected.x, selected.y, selected.scaleX, selected.scaleY, deg, null)
                }
                if (kotlin.math.abs(effRot) > 0.1f) {
                    PixelLabFlatButton("↺ Reset 0°", false) {
                        onBeginGesture(); onUpdateTransform(null, null, null, null, 0f, false); onEndGesture()
                    }
                }
            } else {
                PixelLabSlider("angle", selected.rotation, -180f..180f, "${selected.rotation.roundToInt()}°", resetValue = 0f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateTransform(null, null, null, null, it, false)
                }
                if (kotlin.math.abs(selected.rotation) > 0.1f) {
                    PixelLabFlatButton("↺ Reset 0°", false) {
                        onBeginGesture(); onUpdateTransform(null, null, null, null, 0f, false); onEndGesture()
                    }
                }
            }
        }
        ToolKey.TEXT_3D_ROTATE, ToolKey.LAYER_3D_ROTATE -> if (selected != null) {
            PixelLabSlider("X axis", selected.rotateX, -180f..180f, "${selected.rotateX.roundToInt()}°", resetValue = 0f, onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdateLayer(false) { l -> l.withCommon(rotateX = it) }
            }
            PixelLabSlider("Y axis", selected.rotateY, -180f..180f, "${selected.rotateY.roundToInt()}°", resetValue = 0f, onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdateLayer(false) { l -> l.withCommon(rotateY = it) }
            }
            if (kotlin.math.abs(selected.rotateX) > 0.1f || kotlin.math.abs(selected.rotateY) > 0.1f) {
                PixelLabFlatButton("↺ Reset 3D Rotate", false) {
                    onBeginGesture(); onUpdateLayer(false) { l -> l.withCommon(rotateX = 0f, rotateY = 0f) }; onEndGesture()
                }
            }
        }
        ToolKey.LAYER_3D_SHAPE -> {
            val cur3d = UniversalLayerToolHelper.getLayer3D(selected)
            if (cur3d != null) {
                PixelLabLayer3DEditor(
                    cfg = cur3d,
                    renderEyedropperBitmap = renderEyedropperBitmap,
                    buildEyedropperSources = buildEyedropperSources,
                    onBeginGesture = onBeginGesture,
                    onEndGesture = onEndGesture
                ) { nextCfg ->
                    onUpdateLayer(false) { l -> UniversalLayerToolHelper.setLayer3D(l, nextCfg) }
                }
            }
        }
        ToolKey.TEXT_PERSPECTIVE, ToolKey.LAYER_PERSPECTIVE -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    PixelLabToggleRow("Enabled", selected.perspective.enabled) { en ->
                        onUpdateLayer(false) { l -> l.withCommon(perspective = l.perspective.copy(enabled = en)) }
                    }
                }
                PixelLabFlatButton("Reset", false, iconRes = R.drawable.pl_reset_24) {
                    onUpdateLayer(true) { l ->
                        l.withCommon(perspectiveX = 0f, perspectiveY = 0f, perspective = PerspectiveConfig(mode = l.perspective.mode))
                    }
                }
            }
            // 4 Switchable Free-Transform Modes: Free Distort | Perspective | Skew | Free Warp
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PerspectiveMode.entries.forEach { pm ->
                    PixelLabFlatButton(pm.label, selected.perspective.mode == pm) {
                        onUpdateLayer(false) { l ->
                            val nextMesh = if (pm == PerspectiveMode.FREE_WARP) {
                                l.perspective.resolvedMeshPoints()
                            } else {
                                emptyList()
                            }
                            l.withCommon(
                                perspective = l.perspective.copy(
                                    enabled = true,
                                    mode = pm,
                                    meshPoints = nextMesh
                                )
                            )
                        }
                    }
                }
            }
            val hint = when (selected.perspective.mode) {
                PerspectiveMode.FREE_DISTORT -> "Drag any corner pin freely anywhere (pinch with 2 fingers to zoom)."
                PerspectiveMode.PERSPECTIVE -> "Drag corners symmetrically for 3D tilt, or adjust H/V sliders below."
                PerspectiveMode.SKEW -> "Drag the 4 edge diamond handles or corners to slant smoothly."
                PerspectiveMode.FREE_WARP -> "Drag any of the 16 mesh vertices to curve, arch, or bend smoothly."
            }
            Text(hint, color = Color(0xFFE5E5E5), fontSize = 10.5.sp)

            if (selected.perspective.mode == PerspectiveMode.PERSPECTIVE) {
                fun buildSymPerspective(px: Float, py: Float): PerspectiveConfig {
                    val xTop = (px * 0.5f).coerceIn(-0.45f, 0.45f)
                    val xBot = (-px * 0.5f).coerceIn(-0.45f, 0.45f)
                    val yLeft = (py * 0.5f).coerceIn(-0.45f, 0.45f)
                    val yRight = (-py * 0.5f).coerceIn(-0.45f, 0.45f)
                    return PerspectiveConfig(
                        enabled = true,
                        mode = PerspectiveMode.PERSPECTIVE,
                        tlX = xTop.coerceAtLeast(0f),
                        tlY = yLeft.coerceAtLeast(0f),
                        trX = 1f - xTop.coerceAtLeast(0f),
                        trY = yRight.coerceAtLeast(0f),
                        brX = 1f - xBot.coerceAtLeast(0f),
                        brY = 1f - yRight.coerceAtLeast(0f),
                        blX = xBot.coerceAtLeast(0f),
                        blY = 1f - yLeft.coerceAtLeast(0f)
                    )
                }
                val pCfg = selected.perspective
                val livePx = if (pCfg.enabled) {
                    val topInset = (pCfg.tlX + (1f - pCfg.trX)) * 0.5f
                    val botInset = (pCfg.blX + (1f - pCfg.brX)) * 0.5f
                    ((topInset - botInset) * 2f).coerceIn(-0.6f, 0.6f)
                } else selected.perspectiveX
                val livePy = if (pCfg.enabled) {
                    val leftInset = (pCfg.tlY + (1f - pCfg.blY)) * 0.5f
                    val rightInset = (pCfg.trY + (1f - pCfg.brY)) * 0.5f
                    ((leftInset - rightInset) * 2f).coerceIn(-0.6f, 0.6f)
                } else selected.perspectiveY
                PixelLabSlider("horiz", livePx * 100f, -60f..60f, "${(livePx * 100f).roundToInt()}%", resetValue = 0f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture()
                    val px = it / 100f
                    onUpdateLayer(false) { l ->
                        l.withCommon(perspectiveX = px, perspectiveY = livePy, perspective = buildSymPerspective(px, livePy))
                    }
                }
                PixelLabSlider("vert", livePy * 100f, -60f..60f, "${(livePy * 100f).roundToInt()}%", resetValue = 0f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture()
                    val py = it / 100f
                    onUpdateLayer(false) { l ->
                        l.withCommon(perspectiveX = livePx, perspectiveY = py, perspective = buildSymPerspective(livePx, py))
                    }
                }
            }
        }
        else -> Unit
    }
}

@Composable
private fun ToolShapeAndMiscParameterContent(
    tool: ToolKey,
    ui: LumaUiState,
    project: ProjectState,
    selected: CanvasLayer?,
    renderEyedropperBitmap: () -> Bitmap?,
    buildEyedropperSources: () -> List<EyedropperSource>,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateLayer: (Boolean, (CanvasLayer) -> CanvasLayer) -> Unit,
    onUpdateShape: (Boolean, (ShapeLayer) -> ShapeLayer) -> Unit,
    onUpdateImage: (Boolean, (ImageLayer) -> ImageLayer) -> Unit,
    onUpdateBezierLayer: (Boolean, (BezierLayer) -> BezierLayer) -> Unit,
    onUpdateArrowLayer: (Boolean, (ArrowLayer) -> ArrowLayer) -> Unit,
    onUpdateVectorLayer: (Boolean, (VectorLayer) -> VectorLayer) -> Unit,
    onUpdateVectorizeParams: (VectorizeMode?, Int?, Float?, Boolean?, Float?, Boolean?, Float?, Boolean?, Boolean?, Float?) -> Unit,
    onApplyVectorize: () -> Unit,
    onApplyVectorizeAndEditNodes: () -> Unit,
    onSelectSiblingBezier: (Int) -> Unit,
    onSaveVectorSvg: (ExportFormat) -> Unit,
    onSetBezierEditMode: (Int) -> Unit,
    onToggleBezierTextMode: () -> Unit,
    onEditBezierText: () -> Unit,
    onOpenBezierFontDialog: () -> Unit,
    onSelectBezierNode: (Int?) -> Unit,
    onAddStickerItem: (AssetMediaItem) -> Unit,
    onAddCustomSticker: (String, String) -> Unit,
    onPickDesignerIcon: (org.lumalab.app.assets.DesignerVectorIcon) -> Unit,
    stickerNavRequest: AssetNavigateRequest?,
    onOpenDownloadsManager: (() -> Unit)?,
    onOpenAssetSettings: (() -> Unit)?,
    onUpdateTransform: (Float?, Float?, Float?, Float?, Float?, Boolean) -> Unit,
    liveTransform: LiveTransformPreview?,
    liveTransformFlow: kotlinx.coroutines.flow.StateFlow<LiveTransformPreview?>?,
    onUpdateLiveTransform: (String, Float, Float, Float, Float, Float, Float?) -> Unit,
    onCommitLiveTransform: () -> Unit,
    onAlignRelative: (Float?, Float?, Int) -> Unit,
    onDistributeLayers: (Int, Int, Float?) -> Unit,
    onAddShape: (ShapeType) -> Unit,
    onSetBackground: (CanvasBackground) -> Unit,
    onApplyToolDrawer: () -> Unit,
    onOpenEraseColorLoupe: (Int) -> Unit,
    onOpenProSuiteDialog: (org.lumalab.app.ui.dialogs.ProSuiteDialogType) -> Unit,
    onCommitEditedImageBitmap: (String, Bitmap) -> Unit
) {
    when (tool) {
        ToolKey.STICKER_PICKER -> {
            StickerEmojiDrawerContent(
                typography = ui.typography,
                stickers = ui.stickers,
                proStickers = ui.proStickers,
                onPickItem = onAddStickerItem,
                selectedImagePath = (project.selectedLayer as? ImageLayer)?.imagePath,
                selectedImageName = (project.selectedLayer as? ImageLayer)?.name,
                onPickCustomSticker = onAddCustomSticker,
                onPickDesignerIcon = onPickDesignerIcon,
                externalNavigateRequest = stickerNavRequest,
                onOpenDownloadsManager = onOpenDownloadsManager,
                onOpenAssetSettings = onOpenAssetSettings
            )
        }
        ToolKey.BEZIER_EDITOR -> if (selected is BezierLayer) {
            val siblingBeziers = if (selected.parentGroupId != null) {
                project.layers.filter { it is BezierLayer && it.parentGroupId == selected.parentGroupId }
            } else emptyList()
            val sibIdx = siblingBeziers.indexOfFirst { it.id == selected.id }.coerceAtLeast(0)
            BezierEditorDrawerContent(
                layer = selected,
                editMode = ui.bezierEditMode,
                textMode = ui.bezierTextMode,
                selectedNodeIdx = ui.selectedBezierNodeIdx,
                siblingIndex = sibIdx,
                siblingCount = siblingBeziers.size,
                onStepSibling = onSelectSiblingBezier,
                buildEyedropperSources = buildEyedropperSources,
                renderEyedropperBitmap = renderEyedropperBitmap,
                onSetEditMode = onSetBezierEditMode,
                onSetTextMode = { wantText ->
                    if (wantText != ui.bezierTextMode) onToggleBezierTextMode()
                },
                onEditBezierText = onEditBezierText,
                onOpenBezierFontDialog = onOpenBezierFontDialog,
                onSelectNode = onSelectBezierNode,
                onBeginGesture = onBeginGesture,
                onEndGesture = onEndGesture,
                onUpdateBezier = { fn -> onUpdateBezierLayer(false, fn) }
            )
        }
        ToolKey.ARROW_EDITOR -> if (selected is ArrowLayer) {
            ArrowEditorDrawerContent(
                layer = selected,
                buildEyedropperSources = buildEyedropperSources,
                renderEyedropperBitmap = renderEyedropperBitmap,
                onBeginGesture = onBeginGesture,
                onEndGesture = onEndGesture,
                onUpdateArrow = { fn -> onUpdateArrowLayer(false, fn) }
            )
        }
        ToolKey.IMAGE_TO_VECTOR -> if (selected is ImageLayer) {
            ImageToVectorDrawerContent(
                ui = ui,
                onUpdateParams = onUpdateVectorizeParams,
                onApplyToCanvas = onApplyVectorize,
                onApplyAndEditNodes = onApplyVectorizeAndEditNodes,
                onSaveSvg = onSaveVectorSvg
            )
        }
        ToolKey.LAYER_CORNERS -> if (selected is ImageLayer || selected is ShapeLayer) {
            val maxR = (minOf(selected.width, selected.height) / 2f).coerceAtLeast(10f)
            val curR = (selected as? ImageLayer)?.cornerRadius ?: (selected as? ShapeLayer)?.effectiveCornerRadiusPx() ?: 0f
            PixelLabSlider(
                label = "Corner rounding",
                value = curR.coerceIn(0f, maxR),
                valueRange = 0f..maxR,
                displayValue = "${curR.roundToInt()} px",
                nudgeStep = 2f,
                resetValue = 0f,
                onValueChangeFinished = onEndGesture
            ) { r ->
                onBeginGesture()
                when (selected) {
                    is ImageLayer -> onUpdateImage(false) { it.copy(cornerRadius = r) }
                    is ShapeLayer -> onUpdateShape(false) {
                        val sMaxR = (minOf(it.width, it.height) / 2f).coerceAtLeast(1f)
                        val pct = ((r / sMaxR) * 100f).coerceIn(0f, 100f)
                        it.copy(
                            shapeType = if (r > 0.5f) ShapeType.ROUNDED_RECT else ShapeType.RECTANGLE,
                            cornerRadius = r,
                            cornerRadiusPercent = pct
                        )
                    }
                    else -> Unit
                }
            }
        }
        ToolKey.LAYER_BLENDING -> if (selected != null) {
            BlendingModesPanelContent(
                layer = selected,
                onBeginGesture = onBeginGesture,
                onEndGesture = onEndGesture,
                onUpdateLayer = onUpdateLayer
            )
        }
        ToolKey.SHAPE_PICKER -> {
            val shp = selected as? ShapeLayer
            var showShapeGrid by remember { mutableStateOf(false) }

            fun iconForShape(s: ShapeType) = when (s) {
                ShapeType.RECTANGLE -> LumaLabIcons.ShapeRect
                ShapeType.ROUNDED_RECT -> LumaLabIcons.RoundedCorner
                ShapeType.CIRCLE, ShapeType.SEMI_CIRCLE, ShapeType.QUARTER_CIRCLE, ShapeType.CRESCENT, ShapeType.ARCH -> LumaLabIcons.ShapeCircle
                ShapeType.TRIANGLE, ShapeType.RIGHT_TRIANGLE -> LumaLabIcons.ShapeTriangle
                ShapeType.STAR, ShapeType.STAR_6, ShapeType.STARBURST -> LumaLabIcons.Sticker
                ShapeType.HEART -> LumaLabIcons.ShapeHeart
                ShapeType.ARROW, ShapeType.DOUBLE_ARROW -> LumaLabIcons.ArrowRight
                ShapeType.CROSS -> LumaLabIcons.Add
                else -> LumaLabIcons.ShapesTab
            }

            // 1. Top Shape Preview Selector Button (PixelLab-style dropdown box -> 3-column Shape Grid)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF161A24))
                    .border(1.dp, Color(0xFF2B3245), RoundedCornerShape(8.dp))
                    .clickable { showShapeGrid = !showShapeGrid }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = iconForShape(shp?.shapeType ?: ShapeType.RECTANGLE),
                        contentDescription = "Shape",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = shp?.shapeType?.displayName ?: "Choose Shape",
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = if (showShapeGrid) "▲" else "▼",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp
                )
            }

            if (showShapeGrid || shp == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF11141C))
                        .border(1.dp, Color(0xFF252B3B), RoundedCornerShape(8.dp))
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ShapeType.entries.chunked(3).forEach { rowShapes ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowShapes.forEach { s ->
                                val isCur = shp?.shapeType == s
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (isCur) LumaColors.AccentBlue else Color(0xFF1A1F2E))
                                        .border(1.dp, if (isCur) LumaColors.AccentBlue else Color(0xFF2A3142), RoundedCornerShape(7.dp))
                                        .clickable {
                                            if (shp != null) {
                                                onUpdateShape(false) {
                                                    it.copy(
                                                        shapeType = s,
                                                        cornerRadius = if (s == ShapeType.ROUNDED_RECT && it.cornerRadius < 1f) 36f else if (s == ShapeType.RECTANGLE) 0f else it.cornerRadius
                                                    )
                                                }
                                            } else {
                                                onAddShape(s)
                                            }
                                            showShapeGrid = false
                                        }
                                        .padding(vertical = 8.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(iconForShape(s), s.displayName, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Text(s.displayName, color = Color.White, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            repeat(3 - rowShapes.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }

            if (shp != null) {
                // 2. Radius % (0% = sharp square, 100% = full pill/circle)
                if (shp.shapeType == ShapeType.RECTANGLE || shp.shapeType == ShapeType.ROUNDED_RECT) {
                    val maxRadPx = (minOf(shp.width, shp.height) / 2f).coerceAtLeast(1f)
                    val radPct = shp.effectiveCornerRadiusPercent()
                    PixelLabSlider("radius", radPct, 0f..100f, "${radPct.roundToInt()}%", resetValue = 0f, onValueChangeFinished = onEndGesture) { pct ->
                        onBeginGesture()
                        val px = (pct / 100f) * maxRadPx
                        onUpdateShape(false) {
                            it.copy(
                                shapeType = if (pct > 0.5f) ShapeType.ROUNDED_RECT else ShapeType.RECTANGLE,
                                cornerRadius = px,
                                cornerRadiusPercent = pct.coerceIn(0f, 100f)
                            )
                        }
                    }
                }

                // 3. Fill Opacity (0% = Hollow shape while Stroke stays 100% visible!)
                PixelLabSlider("opacity", shp.fillOpacity * 100f, 0f..100f, "${(shp.fillOpacity * 100f).roundToInt()}%", resetValue = 100f, onValueChangeFinished = onEndGesture) { op ->
                    onBeginGesture()
                    onUpdateShape(false) { it.copy(fillOpacity = (op / 100f).coerceIn(0f, 1f)) }
                }

                // 4. Fill Color / Gradient
                Text("Fill color", color = Color(0xFF94A3B8), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                ColorOrGradientSelector(
                    selectedColor = shp.fillColor,
                    selectedGradient = shp.fillGradient,
                    onRequestEyedropperBitmap = renderEyedropperBitmap,
                    onRequestEyedropperSources = buildEyedropperSources,
                    onSelectSolid = { c -> onUpdateShape(false) { it.copy(fillColor = c, fillGradient = null) } },
                    onSelectGradient = { g -> onUpdateShape(false) { it.copy(fillGradient = g) } }
                )

                FlatHDivider()

                // 5. Stroke Width
                val stW = if (shp.stroke.enabled) shp.stroke.width else 0f
                PixelLabSlider("stroke width", stW, 0f..60f, "${stW.roundToInt()} px", resetValue = 0f, onValueChangeFinished = onEndGesture) { sw ->
                    onBeginGesture()
                    onUpdateShape(false) {
                        it.copy(stroke = it.stroke.copy(enabled = sw > 0.4f, width = sw.coerceAtLeast(0f)))
                    }
                }

                // 6. Stroke Opacity (Independent from Fill Opacity)
                PixelLabSlider("stroke opacity", shp.strokeOpacity * 100f, 0f..100f, "${(shp.strokeOpacity * 100f).roundToInt()}%", resetValue = 100f, onValueChangeFinished = onEndGesture) { op ->
                    onBeginGesture()
                    onUpdateShape(false) { it.copy(strokeOpacity = (op / 100f).coerceIn(0f, 1f)) }
                }

                // 7. Stroke Color / Gradient
                Text("Stroke color", color = Color(0xFF94A3B8), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                ColorOrGradientSelector(
                    selectedColor = shp.stroke.color,
                    selectedGradient = shp.strokeGradient,
                    onRequestEyedropperBitmap = renderEyedropperBitmap,
                    onRequestEyedropperSources = buildEyedropperSources,
                    onSelectSolid = { c ->
                        onUpdateShape(false) {
                            it.copy(
                                stroke = it.stroke.copy(enabled = true, color = c, width = it.stroke.width.coerceAtLeast(4f)),
                                strokeGradient = null
                            )
                        }
                    },
                    onSelectGradient = { g ->
                        onUpdateShape(false) {
                            it.copy(
                                stroke = it.stroke.copy(enabled = true, width = it.stroke.width.coerceAtLeast(4f)),
                                strokeGradient = g
                            )
                        }
                    }
                )

                // 8. 3 Cap / Join Styles (Round | Sharp | Bevel)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0 to "∩ Round", 1 to "⊓ Sharp", 2 to "⌷ Bevel").forEach { (mode, lbl) ->
                        val active = shp.strokeCapMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (active) LumaColors.AccentBlue else Color(0xFF1A1F2E))
                                .border(1.dp, if (active) LumaColors.AccentBlue else Color(0xFF2B3245), RoundedCornerShape(6.dp))
                                .clickable { onUpdateShape(false) { it.copy(strokeCapMode = mode) } }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(lbl, color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // 9. Blur Radius (Glowing / Neon Border Effect)
                PixelLabSlider("blur radius", shp.strokeBlurRadius, 0f..40f, "${shp.strokeBlurRadius.roundToInt()}", resetValue = 0f, onValueChangeFinished = onEndGesture) { br ->
                    onBeginGesture()
                    onUpdateShape(false) {
                        it.copy(
                            strokeBlurRadius = br.coerceAtLeast(0f),
                            stroke = if (br > 0.5f && (!it.stroke.enabled || it.stroke.width < 1f)) it.stroke.copy(enabled = true, width = 6f) else it.stroke
                        )
                    }
                }

                FlatHDivider()
                QuickMetalGlassPresetBar(
                    activeType = shp.psFilter.activeEditEntry()?.filterType,
                    activeMaterial = shp.psFilter.material3d.takeIf { it.enabled }?.material,
                    onSelectMaterial = { mat ->
                        LumaAnalytics.trackEvent("use_3d_material", mat?.label ?: "none")
                        onBeginGesture()
                        onUpdateShape(false) { it.copy(psFilter = it.psFilter.withMaterial3D(mat)) }
                        onEndGesture()
                    },
                    onApplyPreset = { fType ->
                        onBeginGesture()
                        onUpdateShape(false) {
                            if (fType == null) {
                                it.copy(psFilter = PhotoshopFilterConfig())
                            } else {
                                it.copy(
                                    psFilter = PhotoshopFilterConfig().toggleEffect(fType),
                                    fillColor = if (fType.name.startsWith("GOLD_")) 0xFFFFD760.toInt()
                                    else if (fType.name.startsWith("CHROME_") || fType.name.startsWith("SILVER_")) 0xFFE2E8F0.toInt()
                                    else it.fillColor
                                )
                            }
                        }
                        onEndGesture()
                    }
                )
            }
        }
        ToolKey.LAYER_COLOR -> when (selected) {
            is ShapeLayer -> ColorOrGradientSelector(
                selectedColor = selected.fillColor,
                selectedGradient = selected.fillGradient,
                onRequestEyedropperBitmap = renderEyedropperBitmap,
                onRequestEyedropperSources = buildEyedropperSources,
                onSelectSolid = { c -> onUpdateShape(false) { it.copy(fillColor = c, fillGradient = null) } },
                onSelectGradient = { g -> onUpdateShape(false) { it.copy(fillGradient = g) } }
            )
            is BezierLayer -> ColorOrGradientSelector(
                selectedColor = selected.fillColor,
                selectedGradient = selected.fillGradient,
                onRequestEyedropperBitmap = renderEyedropperBitmap,
                onRequestEyedropperSources = buildEyedropperSources,
                onSelectSolid = { c -> onUpdateBezierLayer(false) { it.copy(fillEnabled = true, fillColor = c, fillGradient = null) } },
                onSelectGradient = { g -> onUpdateBezierLayer(false) { it.copy(fillEnabled = true, fillGradient = g) } }
            )
            is ArrowLayer -> ColorOrGradientSelector(
                selectedColor = selected.fillColor,
                selectedGradient = selected.fillGradient,
                onRequestEyedropperBitmap = renderEyedropperBitmap,
                onRequestEyedropperSources = buildEyedropperSources,
                onSelectSolid = { c -> onUpdateArrowLayer(false) { it.copy(fillColor = c, fillGradient = null) } },
                onSelectGradient = { g -> onUpdateArrowLayer(false) { it.copy(fillGradient = g) } }
            )
            is VectorLayer -> ColorOrGradientSelector(
                selectedColor = selected.fillColorOverride ?: (selected.paths.firstOrNull()?.fillColor ?: 0xFFFFFFFF.toInt()),
                selectedGradient = null,
                onRequestEyedropperBitmap = renderEyedropperBitmap,
                onRequestEyedropperSources = buildEyedropperSources,
                onSelectSolid = { c -> onUpdateVectorLayer(false) { it.copy(fillColorOverride = c) } },
                onSelectGradient = { _ -> }
            )
            else -> Unit
        }
        ToolKey.LAYER_COLOR_OVERLAY -> if (UniversalLayerToolHelper.supportsUniversalVisualTools(selected) && selected != null) {
            val (curSolid, curGrad) = UniversalLayerToolHelper.getColorOverlay(selected)
            val isEnabled = curSolid != null || curGrad != null
            PixelLabToggleRow("Enabled", isEnabled) { en ->
                onUpdateLayer(false) { l ->
                    if (en) UniversalLayerToolHelper.setColorOverlay(l, 0xFF2196F3.toInt(), null)
                    else UniversalLayerToolHelper.setColorOverlay(l, null, null)
                }
            }
            if (isEnabled) {
                ColorOrGradientSelector(
                    selectedColor = curSolid ?: 0xFF2196F3.toInt(),
                    selectedGradient = curGrad,
                    onRequestEyedropperBitmap = renderEyedropperBitmap,
                    onRequestEyedropperSources = buildEyedropperSources,
                    onSelectSolid = { c -> onUpdateLayer(false) { l -> UniversalLayerToolHelper.setColorOverlay(l, c, null) } },
                    onSelectGradient = { g -> onUpdateLayer(false) { l -> UniversalLayerToolHelper.setColorOverlay(l, null, g) } }
                )
            }
        }
        ToolKey.LAYER_ERASE_COLOR -> if (UniversalLayerToolHelper.supportsUniversalVisualTools(selected) && selected != null) {
            EraseColorDrawerContent(
                layer = selected,
                renderEyedropperBitmap = renderEyedropperBitmap,
                buildEyedropperSources = buildEyedropperSources,
                onOpenCanvasLoupe = onOpenEraseColorLoupe,
                onUpdateLayer = onUpdateLayer,
                onOpenAutoBgRefineDialog = { onOpenProSuiteDialog(org.lumalab.app.ui.dialogs.ProSuiteDialogType.OFFLINE_BG_REMOVE) },
                onCommitEditedImageBitmap = onCommitEditedImageBitmap
            )
        }
        ToolKey.LAYER_SIZE -> if (selected != null) {
            var maintainRatio by remember(selected.id) { mutableStateOf(true) }
            val cw = project.canvasWidth.toFloat().coerceAtLeast(1f)
            val ch = project.canvasHeight.toFloat().coerceAtLeast(1f)
            val baseW = selected.width.coerceAtLeast(1f)
            val baseH = (if (selected is TextLayer) maxOf(selected.height, CanvasRenderer.measureTextLayerHeight(selected)) else selected.height).coerceAtLeast(1f)
            val signX = if (selected.scaleX < 0f) -1f else 1f
            val signY = if (selected.scaleY < 0f) -1f else 1f
            val flowLive by (liveTransformFlow?.collectAsState() ?: remember { mutableStateOf(null) })
            val live = (flowLive ?: liveTransform)?.takeIf { it.layerId == selected.id }
            val effScaleX = live?.scaleX ?: selected.scaleX
            val effScaleY = live?.scaleY ?: selected.scaleY
            val curWPct = ((baseW * abs(effScaleX)) / cw * 100f).coerceAtLeast(1f)
            val curHPct = ((baseH * abs(effScaleY)) / ch * 100f).coerceAtLeast(1f)
            val isSliderIdle = live == null
            val maxWPct = remember(selected.id, isSliderIdle) { maxOf(100f, curWPct * 1.4f) }
            val maxHPct = remember(selected.id, isSliderIdle) { maxOf(100f, curHPct * 1.4f) }
            PixelLabToggleRow("maintain ratio", maintainRatio) { maintainRatio = it }
            PixelLabSlider("width", curWPct, 1f..maxWPct, "${curWPct.roundToInt()}%", resetValue = 100f, allowUnboundedInput = true, onValueChangeFinished = onCommitLiveTransform) { wPct ->
                val targetW = (wPct / 100f) * cw
                val nextAbsSx = (targetW / baseW).coerceAtLeast(0.02f)
                val sx = signX * nextAbsSx
                val absBaseSx = abs(selected.scaleX).coerceAtLeast(0.02f)
                val absBaseSy = abs(selected.scaleY).coerceAtLeast(0.02f)
                val scaleRatio = (absBaseSy / absBaseSx).coerceIn(0.05f, 20f)
                val sy = if (maintainRatio) signY * (nextAbsSx * scaleRatio).coerceAtLeast(0.02f) else effScaleY
                val (nextX, nextY) = CanvasRenderer.computeTopLeftAnchoredPosition(selected, sx, sy)
                onUpdateLiveTransform(selected.id, nextX, nextY, sx, sy, selected.rotation, null)
            }
            PixelLabSlider("height", curHPct, 1f..maxHPct, "${curHPct.roundToInt()}%", resetValue = 100f, allowUnboundedInput = true, onValueChangeFinished = onCommitLiveTransform) { hPct ->
                val targetH = (hPct / 100f) * ch
                val nextAbsSy = (targetH / baseH).coerceAtLeast(0.02f)
                val sy = signY * nextAbsSy
                val absBaseSx = abs(selected.scaleX).coerceAtLeast(0.02f)
                val absBaseSy = abs(selected.scaleY).coerceAtLeast(0.02f)
                val scaleRatio = (absBaseSx / absBaseSy).coerceIn(0.05f, 20f)
                val sx = if (maintainRatio) signX * (nextAbsSy * scaleRatio).coerceAtLeast(0.02f) else effScaleX
                val (nextX, nextY) = CanvasRenderer.computeTopLeftAnchoredPosition(selected, sx, sy)
                onUpdateLiveTransform(selected.id, nextX, nextY, sx, sy, selected.rotation, null)
            }
        }
        ToolKey.LAYER_POSITION -> if (selected != null) {
            var moveStep by remember { mutableFloatStateOf(10f) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PosArrowBtn(LumaLabIcons.ArrowLeft, "Left") { onUpdateTransform(selected.x - moveStep, null, null, null, null, false) }
                PosArrowBtn(LumaLabIcons.ArrowUp, "Up") { onUpdateTransform(null, selected.y - moveStep, null, null, null, false) }
                PosArrowBtn(LumaLabIcons.ArrowDown, "Down") { onUpdateTransform(null, selected.y + moveStep, null, null, null, false) }
                PosArrowBtn(LumaLabIcons.ArrowRight, "Right") { onUpdateTransform(selected.x + moveStep, null, null, null, null, false) }
            }
            PixelLabSlider("Move by", moveStep, 1f..40f, "${moveStep.roundToInt()} px", nudgeStep = 1f) {
                moveStep = it
            }
            if (selected.isClippedToBelow) {
                PixelLabSlider("Clip Zoom", selected.clipZoom * 100f, 30f..300f, "${(selected.clipZoom * 100).roundToInt()}%", resetValue = 100f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture()
                    onUpdateLayer(false) { l -> UniversalLayerToolHelper.setClipAdjust(l, l.clipPanX, l.clipPanY, it / 100f) }
                }
                PixelLabSlider("Clip Pan X", selected.clipPanX, -300f..300f, "${selected.clipPanX.roundToInt()}", resetValue = 0f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture()
                    onUpdateLayer(false) { l -> UniversalLayerToolHelper.setClipAdjust(l, it, l.clipPanY, l.clipZoom) }
                }
                PixelLabSlider("Clip Pan Y", selected.clipPanY, -300f..300f, "${selected.clipPanY.roundToInt()}", resetValue = 0f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture()
                    onUpdateLayer(false) { l -> UniversalLayerToolHelper.setClipAdjust(l, l.clipPanX, it, l.clipZoom) }
                }
            }
        }
        ToolKey.LAYER_RELATIVE_POS -> {
            var alignToMode by remember { mutableIntStateOf(0) } // 0=Canvas, 1=Selection, 2=Key Object
            PhotoshopAlignPanelContent(
                alignToMode = alignToMode,
                onAlignToChange = { alignToMode = it },
                onAlignRelative = onAlignRelative,
                onDistributeLayers = onDistributeLayers
            )
        }
        ToolKey.LAYER_LINK -> if (selected != null) {
            LayerLinkDrawerContent(
                layer = selected,
                onUpdateLink = { newUrl ->
                    onUpdateLayer(false) { l -> l.withCommon(linkUrl = newUrl) }
                },
                onApplyDone = onApplyToolDrawer
            )
        }
        ToolKey.BG_COLOR -> {
            val bgColor = (project.background as? CanvasBackground.SolidColor)?.color ?: 0xFF000000.toInt()
            val bgGrad = (project.background as? CanvasBackground.Gradient)?.config
            ColorOrGradientSelector(
                selectedColor = bgColor,
                selectedGradient = bgGrad,
                onRequestEyedropperBitmap = renderEyedropperBitmap,
                onRequestEyedropperSources = buildEyedropperSources,
                onSelectSolid = { c -> onSetBackground(CanvasBackground.SolidColor(c)) },
                onSelectGradient = { g -> onSetBackground(CanvasBackground.Gradient(g)) }
            )
        }
        else -> Unit
    }
}

@Composable
private fun ToolPublishingParameterContent(
    tool: ToolKey,
    ui: LumaUiState,
    project: ProjectState,
    selected: CanvasLayer?,
    textLayer: TextLayer?,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateText: (Boolean, (TextLayer) -> TextLayer) -> Unit,
    onAutoFitTextFontSize: () -> Unit,
    onUpdateImage: (Boolean, (ImageLayer) -> ImageLayer) -> Unit,
    onUpdateShape: (Boolean, (ShapeLayer) -> ShapeLayer) -> Unit,
    onUpdateVectorLayer: (Boolean, (VectorLayer) -> VectorLayer) -> Unit,
    onUpdateBezierLayer: (Boolean, (BezierLayer) -> BezierLayer) -> Unit,
    onUpdateInShapeText: (Boolean, Boolean, (ShapeInTextConfig) -> ShapeInTextConfig) -> Unit,
    onEditInShapeText: () -> Unit,
    onOpenInShapeFontDialog: () -> Unit,
    onAddLinkedTextFrame: () -> Unit,
    onLinkFramesFlow: (Set<String>) -> Unit,
    onUnlinkFrameFlow: () -> Unit,
    onInsertColumnBreak: () -> Unit,
    onInsertBoxBreak: () -> Unit,
    onSelectLayerById: (String) -> Unit,
    onTogglePreviewMode: () -> Unit,
    onUpdateGridConfig: ((GridConfig) -> GridConfig) -> Unit
) {
    when (tool) {
        ToolKey.TEXT_WRAP -> if (textLayer != null) {
            TextWrapDrawerContent(
                layer = textLayer,
                allLayers = project.layers,
                onEditText = onEditInShapeText,
                onBeginGesture = onBeginGesture,
                onEndGesture = onEndGesture,
                onUpdateText = onUpdateText
            )
        }
        ToolKey.TEXT_COLUMNS -> if (textLayer != null) {
            TextColumnsDrawerContent(
                layer = textLayer,
                allLayers = project.layers,
                onBeginGesture = onBeginGesture,
                onEndGesture = onEndGesture,
                onUpdateText = onUpdateText,
                onAutoFitFontSize = onAutoFitTextFontSize,
                onAddLinkedTextBox = onAddLinkedTextFrame,
                onUnlinkTextBox = onUnlinkFrameFlow,
                onInsertColumnBreak = onInsertColumnBreak,
                onInsertBoxBreak = onInsertBoxBreak,
                onSelectLayer = onSelectLayerById
            )
        }
        ToolKey.LAYER_TEXT_WRAP -> if (selected is ImageLayer || selected is ShapeLayer || selected is VectorLayer || selected is BezierLayer) {
            DualObjectTextWrapPanel(
                layer = selected,
                allLayers = project.layers,
                onBeginGesture = onBeginGesture,
                onEndGesture = onEndGesture,
                onUpdateWrapOut = { mode, margin, rec ->
                    when (selected) {
                        is ImageLayer -> onUpdateImage(rec) { it.copy(textWrapMode = mode ?: it.textWrapMode, textWrapMargin = margin ?: it.textWrapMargin) }
                        is ShapeLayer -> onUpdateShape(rec) { it.copy(textWrapMode = mode ?: it.textWrapMode, textWrapMargin = margin ?: it.textWrapMargin) }
                        is VectorLayer -> onUpdateVectorLayer(rec) { it.copy(textWrapMode = mode ?: it.textWrapMode, textWrapMargin = margin ?: it.textWrapMargin) }
                        is BezierLayer -> onUpdateBezierLayer(rec) { it.copy(textWrapMode = mode ?: it.textWrapMode, textWrapMargin = margin ?: it.textWrapMargin) }
                        else -> Unit
                    }
                },
                onUpdateWrapAdvanced = { margins, side, edgePts, rec ->
                    when (selected) {
                        is ImageLayer -> onUpdateImage(rec) { l ->
                            l.copy(
                                textWrapMargin = margins?.let { it.average().toFloat() } ?: l.textWrapMargin,
                                textWrapMarginL = margins?.get(0) ?: l.textWrapMarginL,
                                textWrapMarginR = margins?.get(1) ?: l.textWrapMarginR,
                                textWrapMarginT = margins?.get(2) ?: l.textWrapMarginT,
                                textWrapMarginB = margins?.get(3) ?: l.textWrapMarginB,
                                textWrapSide = side ?: l.textWrapSide,
                                textWrapEdgePoints = edgePts ?: l.textWrapEdgePoints
                            )
                        }
                        is ShapeLayer -> onUpdateShape(rec) { l ->
                            l.copy(
                                textWrapMargin = margins?.let { it.average().toFloat() } ?: l.textWrapMargin,
                                textWrapMarginL = margins?.get(0) ?: l.textWrapMarginL,
                                textWrapMarginR = margins?.get(1) ?: l.textWrapMarginR,
                                textWrapMarginT = margins?.get(2) ?: l.textWrapMarginT,
                                textWrapMarginB = margins?.get(3) ?: l.textWrapMarginB,
                                textWrapSide = side ?: l.textWrapSide,
                                textWrapEdgePoints = edgePts ?: l.textWrapEdgePoints
                            )
                        }
                        is VectorLayer -> onUpdateVectorLayer(rec) { l ->
                            l.copy(
                                textWrapMargin = margins?.let { it.average().toFloat() } ?: l.textWrapMargin,
                                textWrapMarginL = margins?.get(0) ?: l.textWrapMarginL,
                                textWrapMarginR = margins?.get(1) ?: l.textWrapMarginR,
                                textWrapMarginT = margins?.get(2) ?: l.textWrapMarginT,
                                textWrapMarginB = margins?.get(3) ?: l.textWrapMarginB,
                                textWrapSide = side ?: l.textWrapSide,
                                textWrapEdgePoints = edgePts ?: l.textWrapEdgePoints
                            )
                        }
                        is BezierLayer -> onUpdateBezierLayer(rec) { l ->
                            l.copy(
                                textWrapMargin = margins?.let { it.average().toFloat() } ?: l.textWrapMargin,
                                textWrapMarginL = margins?.get(0) ?: l.textWrapMarginL,
                                textWrapMarginR = margins?.get(1) ?: l.textWrapMarginR,
                                textWrapMarginT = margins?.get(2) ?: l.textWrapMarginT,
                                textWrapMarginB = margins?.get(3) ?: l.textWrapMarginB,
                                textWrapSide = side ?: l.textWrapSide,
                                textWrapEdgePoints = edgePts ?: l.textWrapEdgePoints
                            )
                        }
                        else -> Unit
                    }
                },
                onUpdateShapeType = { st ->
                    if (selected is ShapeLayer) onUpdateShape(true) { it.copy(shapeType = st) }
                },
                onUpdateInShapeText = onUpdateInShapeText,
                onEditInShapeText = onEditInShapeText,
                onOpenInShapeFontDialog = onOpenInShapeFontDialog,
                onAddLinkedFrame = onAddLinkedTextFrame,
                onLinkShapesFlow = onLinkFramesFlow,
                onUnlinkFrameFlow = onUnlinkFrameFlow,
                onSelectLayer = onSelectLayerById
            )
        }
        ToolKey.BG_PAGE_LAYOUT -> {
            PageLayoutDrawerContent(
                gridConfig = ui.gridConfig,
                isPreviewMode = ui.isPreviewMode,
                onTogglePreviewMode = onTogglePreviewMode,
                onUpdateGridConfig = onUpdateGridConfig
            )
        }
        else -> Unit
    }
}

@Composable
private fun ToolFxParameterContent(
    tool: ToolKey,
    ui: LumaUiState,
    project: ProjectState,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onRotateCanvas90: () -> Unit,
    onUpdateEffects: (Boolean, (GlobalEffects) -> GlobalEffects) -> Unit,
    onToggleFilterBrush: (isGlobal: Boolean) -> Unit,
    onUpdateFilterBrush: (size: Float?, eraser: Boolean?) -> Unit,
    onClearFilterBrush: (isGlobal: Boolean) -> Unit
) {
    when (tool) {
        ToolKey.FX_ROTATE -> {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PixelLabFlatButton("+90° CW", false, Modifier.weight(1f), icon = LumaLabIcons.Rotate) {
                    onRotateCanvas90()
                }
                PixelLabFlatButton("Reset 0°", project.globalEffects.canvasRotation == 0f, Modifier.weight(1f), iconRes = R.drawable.pl_reset_24) {
                    onUpdateEffects(true) { it.copy(canvasRotation = 0f) }
                }
            }
        }
        ToolKey.FX_VIGNETTE -> {
            val fx = project.globalEffects
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f)) {
                    PixelLabToggleRow("Enabled", fx.vignetteEnabled) { en -> onUpdateEffects(true) { it.copy(vignetteEnabled = en) } }
                }
                if (fx.vignetteEnabled) {
                    PixelLabFlatButton("Reset", false, iconRes = R.drawable.pl_reset_24) {
                        onUpdateEffects(true) { it.copy(vignetteEnabled = false, vignetteIntensity = 0.45f, vignetteRadius = 0.72f, vignetteFeather = 50f) }
                    }
                }
            }
            if (fx.vignetteEnabled) {
                PixelLabSlider("Amount", fx.vignetteIntensity * 100f, 0f..100f, "${(fx.vignetteIntensity * 100f).roundToInt()}%", resetValue = 45f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateEffects(false) { e -> e.copy(vignetteIntensity = it / 100f) }
                }
                PixelLabSlider("Radius", fx.vignetteRadius * 100f, 20f..100f, "${(fx.vignetteRadius * 100f).roundToInt()}%", resetValue = 72f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateEffects(false) { e -> e.copy(vignetteRadius = it / 100f) }
                }
                PixelLabSlider("Feather", fx.vignetteFeather, 0f..100f, "${fx.vignetteFeather.roundToInt()}%", resetValue = 50f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateEffects(false) { e -> e.copy(vignetteFeather = it) }
                }
                GlobalFilterBrushBar(ui, fx.filterBrushEnabled, onToggleFilterBrush, onUpdateFilterBrush, onClearFilterBrush)
            }
        }
        ToolKey.FX_NOISE -> {
            val fx = project.globalEffects
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f)) {
                    PixelLabToggleRow("Enabled", fx.noiseEnabled) { en -> onUpdateEffects(true) { it.copy(noiseEnabled = en) } }
                }
                if (fx.noiseEnabled) {
                    PixelLabFlatButton("Reset", false, iconRes = R.drawable.pl_reset_24) {
                        onUpdateEffects(true) { it.copy(noiseEnabled = false, noiseIntensity = 0.18f, noiseSize = 25f) }
                    }
                }
            }
            if (fx.noiseEnabled) {
                PixelLabSlider("Amount", fx.noiseIntensity * 100f, 0f..100f, "${(fx.noiseIntensity * 100f).roundToInt()}%", resetValue = 18f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateEffects(false) { e -> e.copy(noiseIntensity = it / 100f) }
                }
                PixelLabSlider("Grain Size", fx.noiseSize, 1f..100f, "${fx.noiseSize.roundToInt()} px", resetValue = 25f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateEffects(false) { e -> e.copy(noiseSize = it) }
                }
                GlobalFilterBrushBar(ui, fx.filterBrushEnabled, onToggleFilterBrush, onUpdateFilterBrush, onClearFilterBrush)
            }
        }
        ToolKey.FX_STRIPES -> {
            val fx = project.globalEffects
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f)) {
                    PixelLabToggleRow("Enabled", fx.stripesEnabled) { en -> onUpdateEffects(true) { it.copy(stripesEnabled = en) } }
                }
                if (fx.stripesEnabled) {
                    PixelLabFlatButton("Reset", false, iconRes = R.drawable.pl_reset_24) {
                        onUpdateEffects(true) { it.copy(stripesEnabled = false, stripesIntensity = 0.20f, stripesSpacing = 14f, stripesAngle = 0f) }
                    }
                }
            }
            if (fx.stripesEnabled) {
                PixelLabSlider("alpha", fx.stripesIntensity * 100f, 0f..100f, "${(fx.stripesIntensity * 100f).roundToInt()}%", resetValue = 20f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateEffects(false) { e -> e.copy(stripesIntensity = it / 100f) }
                }
                PixelLabSlider("repeat", fx.stripesSpacing, 6f..48f, "${fx.stripesSpacing.roundToInt()} px", resetValue = 14f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateEffects(false) { e -> e.copy(stripesSpacing = it) }
                }
                PixelLabSlider("angle", fx.stripesAngle, 0f..180f, "${fx.stripesAngle.roundToInt()}°", nudgeStep = 5f, resetValue = 0f, onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdateEffects(false) { e -> e.copy(stripesAngle = it) }
                }
                GlobalFilterBrushBar(ui, fx.filterBrushEnabled, onToggleFilterBrush, onUpdateFilterBrush, onClearFilterBrush)
            }
        }
        ToolKey.FX_BRIGHTNESS -> {
            val adj = project.globalEffects.proAdjustments
            val ev = adj.exposure / 50f
            val evStr = if (ev >= 0f) String.format(Locale.US, "+%.2fEV", ev) else String.format(Locale.US, "%.2fEV", ev)
            PixelLabSlider("brightness", adj.exposure, -100f..100f, evStr, nudgeStep = 2.5f, resetValue = 0f, onValueChangeFinished = onEndGesture) { v ->
                onBeginGesture(); onUpdateEffects(false) { it.copy(proAdjustments = it.proAdjustments.copy(exposure = v)) }
            }
            GlobalFilterBrushBar(ui, project.globalEffects.filterBrushEnabled, onToggleFilterBrush, onUpdateFilterBrush, onClearFilterBrush)
        }
        ToolKey.FX_CONTRAST -> {
            val adj = project.globalEffects.proAdjustments
            PixelLabSlider("contrast", adj.contrast, -100f..100f, resetValue = 0f, onValueChangeFinished = onEndGesture) { v ->
                onBeginGesture(); onUpdateEffects(false) { it.copy(proAdjustments = it.proAdjustments.copy(contrast = v)) }
            }
            GlobalFilterBrushBar(ui, project.globalEffects.filterBrushEnabled, onToggleFilterBrush, onUpdateFilterBrush, onClearFilterBrush)
        }
        ToolKey.FX_HUE -> {
            val adj = project.globalEffects.proAdjustments
            PixelLabSlider("hue", adj.hue, -180f..180f, "${adj.hue.roundToInt()}°", resetValue = 0f, onValueChangeFinished = onEndGesture) { v ->
                onBeginGesture(); onUpdateEffects(false) { it.copy(proAdjustments = it.proAdjustments.copy(hue = v)) }
            }
            GlobalFilterBrushBar(ui, project.globalEffects.filterBrushEnabled, onToggleFilterBrush, onUpdateFilterBrush, onClearFilterBrush)
        }
        ToolKey.FX_SATURATION -> {
            val adj = project.globalEffects.proAdjustments
            PixelLabSlider("saturation", adj.saturation, -100f..100f, resetValue = 0f, onValueChangeFinished = onEndGesture) { v ->
                onBeginGesture(); onUpdateEffects(false) { it.copy(proAdjustments = it.proAdjustments.copy(saturation = v)) }
            }
            GlobalFilterBrushBar(ui, project.globalEffects.filterBrushEnabled, onToggleFilterBrush, onUpdateFilterBrush, onClearFilterBrush)
        }
        else -> Unit
    }
}

/**
 * Exact PixelLab Erase Color Drawer:
 * - Enabled switch at top
 * - Horizontal control row: [ + | < | 1 (blue active circle) | picked color box | eyedropper | > | - ]
 * - PixelLabSliders: `tolerance : 10` and `smooth edges : 0`
 */
@Composable
private fun StickerEmojiDrawerContent(
    typography: List<AssetMediaItem>,
    stickers: List<AssetMediaItem>,
    proStickers: List<AssetMediaItem>,
    onPickItem: (AssetMediaItem) -> Unit,
    selectedImagePath: String? = null,
    selectedImageName: String? = null,
    onPickCustomSticker: (String, String) -> Unit = { _, _ -> },
    onPickDesignerIcon: (org.lumalab.app.assets.DesignerVectorIcon) -> Unit = {},
    externalNavigateRequest: AssetNavigateRequest? = null,
    onOpenDownloadsManager: (() -> Unit)? = null,
    onOpenAssetSettings: (() -> Unit)? = null
) {
    var expandedFullSheet by remember { mutableStateOf(false) }
    AssetLibraryBrowserBody(
        typography = typography,
        stickers = stickers,
        proStickers = proStickers,
        onPickItem = onPickItem,
        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp),
        selectedImagePath = selectedImagePath,
        selectedImageName = selectedImageName,
        onPickCustomSticker = onPickCustomSticker,
        onPickDesignerIcon = onPickDesignerIcon,
        compactMode = true,
        onRequestExpandFull = { expandedFullSheet = true },
        externalNavigateRequest = externalNavigateRequest,
        onOpenDownloadsManager = onOpenDownloadsManager,
        onOpenAssetSettings = onOpenAssetSettings
    )
    if (expandedFullSheet) {
        StickerEmojiBrowserDialog(
            typography = typography,
            stickers = stickers,
            proStickers = proStickers,
            onPickItem = onPickItem,
            onDismiss = { expandedFullSheet = false },
            selectedImagePath = selectedImagePath,
            selectedImageName = selectedImageName,
            onPickCustomSticker = { path, name ->
                onPickCustomSticker(path, name)
                expandedFullSheet = false
            },
            onPickDesignerIcon = {
                onPickDesignerIcon(it)
                expandedFullSheet = false
            },
            initialFraction = 0.96f,
            externalNavigateRequest = externalNavigateRequest,
            onOpenDownloadsManager = onOpenDownloadsManager,
            onOpenAssetSettings = onOpenAssetSettings
        )
    }
}

@Composable
private fun BezierEditorDrawerContent(
    layer: BezierLayer,
    editMode: Int,
    textMode: Boolean,
    selectedNodeIdx: Int?,
    siblingIndex: Int = 0,
    siblingCount: Int = 0,
    onStepSibling: (Int) -> Unit = {},
    buildEyedropperSources: () -> List<EyedropperSource>,
    renderEyedropperBitmap: () -> Bitmap?,
    onSetEditMode: (Int) -> Unit,
    onSetTextMode: (Boolean) -> Unit,
    onEditBezierText: () -> Unit,
    onOpenBezierFontDialog: () -> Unit,
    onSelectNode: (Int?) -> Unit,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateBezier: ((BezierLayer) -> BezierLayer) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Prominent 2-mode switch: Path | Text on Path
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PixelLabFlatButton(
                text = "Pen Tool",
                active = !textMode,
                modifier = Modifier.weight(1f),
                icon = ProStudioIcons.PenTool
            ) { onSetTextMode(false) }

            PixelLabFlatButton(
                text = "Text on Path",
                active = textMode,
                modifier = Modifier.weight(1f),
                icon = LumaLabIcons.TextPathIcon
            ) {
                if (!layer.textOnPathEnabled) {
                    onUpdateBezier {
                        it.copy(
                            textOnPathEnabled = true,
                            pathText = it.pathText.ifBlank { "Your Text Here" }
                        )
                    }
                }
                onSetTextMode(true)
            }
        }

        if (textMode) {
            PixelLabToggleRow("Enable Path Text", layer.textOnPathEnabled) { en ->
                onUpdateBezier {
                    it.copy(
                        textOnPathEnabled = en,
                        pathText = if (en && it.pathText.isBlank()) "Your Text Here" else it.pathText
                    )
                }
            }

            // Editable Text Box + full TextEditDialog button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(LumaColors.RowBg)
                        .border(1.dp, LumaColors.Divider)
                        .clickable { onEditBezierText() }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = layer.pathText.ifBlank { "Tap to edit path text..." },
                        color = if (layer.pathText.isBlank()) LumaColors.TextMuted else Color.White,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                PixelLabFlatButton("Edit", false, icon = LumaLabIcons.Edit) {
                    onEditBezierText()
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelLabFlatButton("Font", false, icon = LumaLabIcons.Font, onClick = onOpenBezierFontDialog)
                PixelLabFlatButton("B", layer.pathTextBold, icon = LumaLabIcons.FormatBold) {
                    onUpdateBezier { it.copy(textOnPathEnabled = true, pathTextBold = !it.pathTextBold) }
                }
                PixelLabFlatButton("I", layer.pathTextItalic, icon = LumaLabIcons.FormatItalic) {
                    onUpdateBezier { it.copy(textOnPathEnabled = true, pathTextItalic = !it.pathTextItalic) }
                }
                PixelLabFlatButton(
                    text = if (layer.pathReverse) "Reversed" else "Reverse",
                    active = layer.pathReverse,
                    icon = LumaLabIcons.SwapHoriz
                ) {
                    onUpdateBezier { it.copy(textOnPathEnabled = true, pathReverse = !it.pathReverse) }
                }
                if (layer.isClosed) {
                    PixelLabFlatButton(
                        text = "Inside",
                        active = layer.pathTextInsideClosed,
                        icon = LumaLabIcons.ShapeCircle
                    ) {
                        onUpdateBezier { it.copy(textOnPathEnabled = true, pathTextInsideClosed = !it.pathTextInsideClosed) }
                    }
                }
            }

            Text("Text Color", color = LumaColors.TextSecondary, fontSize = 11.sp)
            ColorSwatchStrip(
                selectedColor = layer.pathTextColor,
                onRequestEyedropperBitmap = renderEyedropperBitmap,
                onRequestEyedropperSources = buildEyedropperSources
            ) { c ->
                onUpdateBezier { it.copy(textOnPathEnabled = true, pathTextColor = c) }
            }

            PixelLabSlider("Text Size", layer.pathTextSize, 12f..180f, "${layer.pathTextSize.roundToInt()}", nudgeStep = 1f, onValueChangeFinished = onEndGesture) { sz ->
                onBeginGesture(); onUpdateBezier { it.copy(textOnPathEnabled = true, pathTextSize = sz) }
            }
            PixelLabSlider("Letter Spacing", layer.pathLetterSpacing, -0.1f..1.0f, String.format(Locale.US, "%.2f", layer.pathLetterSpacing), nudgeStep = 0.02f, onValueChangeFinished = onEndGesture) { sp ->
                onBeginGesture(); onUpdateBezier { it.copy(textOnPathEnabled = true, pathLetterSpacing = sp) }
            }
            PixelLabSlider("H Offset", layer.pathHOffset, -100f..100f, "${layer.pathHOffset.roundToInt()}%", resetValue = 0f, nudgeStep = 2f, onValueChangeFinished = onEndGesture) { hx ->
                onBeginGesture(); onUpdateBezier { it.copy(textOnPathEnabled = true, pathHOffset = hx) }
            }
            PixelLabSlider("V Offset", layer.pathVOffset, -100f..100f, "${layer.pathVOffset.roundToInt()}", resetValue = 0f, nudgeStep = 2f, onValueChangeFinished = onEndGesture) { vy ->
                onBeginGesture(); onUpdateBezier { it.copy(textOnPathEnabled = true, pathVOffset = vy) }
            }

            PixelLabToggleRow("Show Curve / Ribbon", layer.pathShowRibbon) { show ->
                onUpdateBezier { it.copy(pathShowRibbon = show) }
            }
            if (layer.pathShowRibbon) {
                PixelLabSlider("Ribbon Width", layer.pathRibbonWidth, 0f..120f, "${layer.pathRibbonWidth.roundToInt()}px", resetValue = 0f, nudgeStep = 2f, onValueChangeFinished = onEndGesture) { rw ->
                    onBeginGesture(); onUpdateBezier { it.copy(textOnPathEnabled = true, pathRibbonWidth = rw) }
                }
                if (layer.pathRibbonWidth > 0.5f) {
                    Text("Ribbon Color", color = LumaColors.TextSecondary, fontSize = 11.sp)
                    ColorSwatchStrip(
                        selectedColor = layer.pathRibbonColor ?: layer.stroke.color,
                        onRequestEyedropperBitmap = renderEyedropperBitmap,
                        onRequestEyedropperSources = buildEyedropperSources
                    ) { c ->
                        onUpdateBezier { it.copy(pathRibbonColor = c) }
                    }
                }
            }
        } else {
            var showPenMenu by remember { mutableStateOf(false) }
            val penTools = remember {
                listOf(
                    Triple(1, "Pen Tool", Pair(ProStudioIcons.PenTool, "P")),
                    Triple(3, "Freeform Pen Tool", Pair(ProStudioIcons.FreeformPen, "P")),
                    Triple(4, "Add Anchor Point Tool", Pair(ProStudioIcons.AddAnchorPoint, "+")),
                    Triple(2, "Delete Anchor Point Tool", Pair(ProStudioIcons.DeleteAnchorPoint, "-")),
                    Triple(5, "Convert Point Tool", Pair(ProStudioIcons.ConvertPoint, "Alt")),
                    Triple(0, "Direct Selection Tool", Pair(ProStudioIcons.DirectSelect, "A"))
                )
            }
            val activePenTool = penTools.firstOrNull { it.first == editMode } ?: penTools.first()

            // Photoshop-style Pen Tool Dropdown Selector + Close / Fill quick actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF26262A))
                            .border(1.dp, Color(0xFF3E3E46), RoundedCornerShape(6.dp))
                            .clickable { showPenMenu = true }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(activePenTool.third.first, activePenTool.second, tint = Color.White, modifier = Modifier.size(16.dp))
                            Text(activePenTool.second, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("▾", color = Color(0xFFAAAAAA), fontSize = 11.sp)
                    }
                    androidx.compose.material3.DropdownMenu(
                        expanded = showPenMenu,
                        onDismissRequest = { showPenMenu = false },
                        modifier = Modifier.background(Color(0xFF333338)).width(250.dp)
                    ) {
                        penTools.forEach { (mId, mName, iconAndKey) ->
                            val isSel = editMode == mId
                            androidx.compose.material3.DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                            Box(modifier = Modifier.size(5.dp).background(if (isSel) Color.White else Color.Transparent))
                                            Icon(iconAndKey.first, mName, tint = Color.White, modifier = Modifier.size(18.dp))
                                            Text(mName, color = Color.White, fontSize = 12.5.sp, fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal)
                                        }
                                        Text(iconAndKey.second, color = Color(0xFFCCCCCC), fontSize = 11.sp)
                                    }
                                },
                                onClick = {
                                    onSetEditMode(mId)
                                    showPenMenu = false
                                }
                            )
                        }
                    }
                }
                PixelLabFlatButton(if (layer.isClosed) "Closed" else "Open", layer.isClosed, icon = LumaLabIcons.ShapeCircle) {
                    onUpdateBezier { it.copy(isClosed = !it.isClosed) }
                }
                PixelLabFlatButton("Fill", layer.fillEnabled, icon = LumaLabIcons.Palette) {
                    onUpdateBezier { it.copy(fillEnabled = !it.fillEnabled) }
                }
                val penCtx = LocalContext.current
                var savedPens by remember { mutableStateOf(CustomAssetLibrary.listPenPresets(penCtx)) }
                PixelLabFlatButton("+ Pen", false, icon = LumaLabIcons.Add) {
                    if (layer.nodes.size >= 2) {
                        savedPens = CustomAssetLibrary.savePenPreset(penCtx, "Pen ${savedPens.size + 1}", layer.isClosed, layer.nodes)
                    }
                }
            }

            // 1-Tap Photoshop Pen Tool Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelLabFlatButton("Pen", editMode == 1, icon = ProStudioIcons.PenTool) { onSetEditMode(1) }
                PixelLabFlatButton("Freeform", editMode == 3, icon = ProStudioIcons.FreeformPen) { onSetEditMode(3) }
                PixelLabFlatButton("Add Pt", editMode == 4, icon = ProStudioIcons.AddAnchorPoint) { onSetEditMode(4) }
                PixelLabFlatButton("Del Pt", editMode == 2, icon = ProStudioIcons.DeleteAnchorPoint) { onSetEditMode(2) }
                PixelLabFlatButton("Convert", editMode == 5, icon = ProStudioIcons.ConvertPoint) { onSetEditMode(5) }
                PixelLabFlatButton("Select", editMode == 0, icon = ProStudioIcons.DirectSelect) { onSetEditMode(0) }
                if (selectedNodeIdx != null && selectedNodeIdx in layer.nodes.indices) {
                    val node = layer.nodes[selectedNodeIdx]
                    PixelLabFlatButton(if (node.isSmooth) "Smooth" else "Corner", node.isSmooth, icon = LumaLabIcons.Curve) {
                        val nextNodes = layer.nodes.toMutableList()
                        nextNodes[selectedNodeIdx] = node.copy(isSmooth = !node.isSmooth)
                        onUpdateBezier { it.copy(nodes = nextNodes) }
                    }
                    if (layer.nodes.size > 2) {
                        PixelLabFlatButton("Del Node", false, icon = ProStudioIcons.DeleteAnchorPoint) {
                            onUpdateBezier { bl ->
                                bl.copy(nodes = bl.nodes.filterIndexed { i, _ -> i != selectedNodeIdx })
                            }
                            onSelectNode(null)
                        }
                    }
                }
            }

            if (siblingCount > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PixelLabFlatButton("< Prev Path", false, modifier = Modifier.weight(1f)) {
                        onStepSibling(-1)
                    }
                    Text(
                        text = "Path ${siblingIndex + 1}/$siblingCount",
                        color = Color(0xFFD4D4D4),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    PixelLabFlatButton("Next Path >", false, modifier = Modifier.weight(1f)) {
                        onStepSibling(1)
                    }
                }
            }

            PixelLabToggleRow("Stroke", layer.stroke.enabled) { en ->
                onUpdateBezier {
                    it.copy(
                        stroke = it.stroke.copy(
                            enabled = en,
                            width = if (en && it.stroke.width < 1f) 6f else it.stroke.width
                        )
                    )
                }
            }
            if (layer.stroke.enabled) {
                PixelLabSlider("stroke width", layer.stroke.width, 1f..32f, "${layer.stroke.width.roundToInt()}", nudgeStep = 1f, onValueChangeFinished = onEndGesture) { w ->
                    onBeginGesture(); onUpdateBezier { it.copy(stroke = it.stroke.copy(enabled = true, width = w)) }
                }
                Text("Stroke Color", color = LumaColors.TextSecondary, fontSize = 11.sp)
                ColorSwatchStrip(
                    selectedColor = layer.stroke.color,
                    onRequestEyedropperBitmap = renderEyedropperBitmap,
                    onRequestEyedropperSources = buildEyedropperSources
                ) { c ->
                    onUpdateBezier { it.copy(stroke = it.stroke.copy(enabled = true, color = c)) }
                }
            }

            if (layer.fillEnabled) {
                Text("Fill Color", color = LumaColors.TextSecondary, fontSize = 11.sp)
                ColorOrGradientSelector(
                    selectedColor = layer.fillColor,
                    selectedGradient = layer.fillGradient,
                    onRequestEyedropperBitmap = renderEyedropperBitmap,
                    onRequestEyedropperSources = buildEyedropperSources,
                    onSelectSolid = { c -> onUpdateBezier { it.copy(fillColor = c, fillGradient = null) } },
                    onSelectGradient = { g -> onUpdateBezier { it.copy(fillGradient = g) } }
                )
            }

            PixelLabSlider("opacity", layer.opacity * 100f, 5f..100f, "${(layer.opacity * 100).roundToInt()}%", onValueChangeFinished = onEndGesture) { op ->
                onBeginGesture(); onUpdateBezier { it.copy(opacity = op / 100f) }
            }
        }
    }
}

@Composable
private fun ArrowEditorDrawerContent(
    layer: ArrowLayer,
    buildEyedropperSources: () -> List<EyedropperSource>,
    renderEyedropperBitmap: () -> Bitmap?,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateArrow: ((ArrowLayer) -> ArrowLayer) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Head Style", color = LumaColors.TextSecondary, fontSize = 11.sp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ArrowHeadStyle.entries.forEach { st ->
                PixelLabFlatButton(st.label, layer.headStyle == st, icon = LumaLabIcons.ArrowRight) {
                    onUpdateArrow { it.copy(headStyle = st) }
                }
            }
        }

        Text("Tail Style", color = LumaColors.TextSecondary, fontSize = 11.sp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ArrowTailStyle.entries.forEach { st ->
                PixelLabFlatButton(st.label, layer.tailStyle == st, icon = LumaLabIcons.ArrowLeft) {
                    onUpdateArrow { it.copy(tailStyle = st) }
                }
            }
        }

        PixelLabSlider("arrow size", layer.headSize, 20f..160f, "${layer.headSize.roundToInt()}", onValueChangeFinished = onEndGesture) {
            onBeginGesture(); onUpdateArrow { l -> l.copy(headSize = it) }
        }
        PixelLabSlider("shaft thickness", layer.shaftThickness, 4f..90f, "${layer.shaftThickness.roundToInt()}", onValueChangeFinished = onEndGesture) {
            onBeginGesture(); onUpdateArrow { l -> l.copy(shaftThickness = it) }
        }

        ColorOrGradientSelector(
            selectedColor = layer.fillColor,
            selectedGradient = layer.fillGradient,
            onRequestEyedropperBitmap = renderEyedropperBitmap,
            onRequestEyedropperSources = buildEyedropperSources,
            onSelectSolid = { c -> onUpdateArrow { it.copy(fillColor = c, fillGradient = null) } },
            onSelectGradient = { g -> onUpdateArrow { it.copy(fillGradient = g) } }
        )

        PixelLabToggleRow("Stroke", layer.stroke.enabled) { en ->
            onUpdateArrow { it.copy(stroke = it.stroke.copy(enabled = en)) }
        }
        if (layer.stroke.enabled) {
            PixelLabSlider("stroke width", layer.stroke.width, 1f..28f, "${layer.stroke.width.roundToInt()}", onValueChangeFinished = onEndGesture) { w ->
                onBeginGesture(); onUpdateArrow { it.copy(stroke = it.stroke.copy(width = w)) }
            }
            ColorSwatchStrip(
                selectedColor = layer.stroke.color,
                onRequestEyedropperBitmap = renderEyedropperBitmap,
                onRequestEyedropperSources = buildEyedropperSources
            ) { c ->
                onUpdateArrow { it.copy(stroke = it.stroke.copy(color = c)) }
            }
        }

        PixelLabSlider("opacity", layer.opacity * 100f, 5f..100f, "${(layer.opacity * 100).roundToInt()}%", onValueChangeFinished = onEndGesture) { op ->
            onBeginGesture(); onUpdateArrow { it.copy(opacity = op / 100f) }
        }
    }
}

@Composable
private fun LayerLinkDrawerContent(
    layer: CanvasLayer,
    onUpdateLink: (String?) -> Unit,
    onApplyDone: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var urlDraft by remember(layer.id) { mutableStateOf(layer.linkUrl.orEmpty()) }

    fun normalizeLink(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(java.util.Locale.US)
        return when {
            lower.startsWith("https://") ||
                lower.startsWith("http://") ||
                lower.startsWith("mailto:") ||
                lower.startsWith("tel:") ||
                lower.startsWith("whatsapp:") -> trimmed
            else -> "https://$trimmed"
        }
    }

    fun applyPrefix(prefix: String) {
        val cur = urlDraft.trim()
        val next = when {
            cur.isEmpty() -> prefix
            cur.lowercase(java.util.Locale.US).startsWith(prefix.lowercase(java.util.Locale.US)) -> cur
            prefix == "https://wa.me/" -> {
                val digits = cur.filter { it.isDigit() }
                if (digits.isNotEmpty() && cur.all { it.isDigit() || it == '+' || it == ' ' || it == '-' }) {
                    "https://wa.me/$digits"
                } else {
                    "https://wa.me/${cur.removePrefix("https://").removePrefix("http://")}"
                }
            }
            else -> prefix + cur.removePrefix("https://").removePrefix("http://").removePrefix("tel:").removePrefix("mailto:")
        }
        urlDraft = next
        onUpdateLink(normalizeLink(next))
    }

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = LumaLabIcons.Link,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Layer Link (Clickable in PDF)",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = layer.name.take(18),
                color = Color(0xFF94A3B8),
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF12141B))
                .border(1.dp, Color(0xFF2B3242), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 9.dp)
        ) {
            if (urlDraft.isEmpty()) {
                Text(
                    text = "https://wa.me/91... or https://example.com",
                    color = Color(0xFF64748B),
                    fontSize = 12.sp
                )
            }
            androidx.compose.foundation.text.BasicTextField(
                value = urlDraft,
                onValueChange = { next ->
                    urlDraft = next
                    onUpdateLink(normalizeLink(next))
                },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(
                    color = Color.White,
                    fontSize = 12.sp
                ),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                "https://" to "https://",
                "WhatsApp (wa.me)" to "https://wa.me/",
                "Call (tel:)" to "tel:",
                "Email (mailto:)" to "mailto:"
            ).forEach { (label, prefix) ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF1E2430))
                        .border(1.dp, Color(0xFF30384A), RoundedCornerShape(6.dp))
                        .clickable { applyPrefix(prefix) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(label, color = Color(0xFFCBD5E1), fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF262626))
                    .border(1.dp, Color(0xFF737373), RoundedCornerShape(6.dp))
                    .clickable {
                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                        if (pasted.isNotEmpty()) {
                            urlDraft = pasted
                            onUpdateLink(normalizeLink(pasted))
                        } else {
                            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text("Paste", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val normalizedPreview = normalizeLink(urlDraft)
            if (normalizedPreview != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF262626))
                        .border(1.dp, Color(0xFF737373), RoundedCornerShape(6.dp))
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse(normalizedPreview))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }.onFailure {
                                Toast.makeText(context, "Cannot open link", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("Test Link", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (!layer.linkUrl.isNullOrBlank() || urlDraft.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF3B151B))
                        .border(1.dp, Color(0xFFEF4444), RoundedCornerShape(6.dp))
                        .clickable {
                            urlDraft = ""
                            onUpdateLink(null)
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("Remove Link", color = Color(0xFFFCA5A5), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF262626))
                    .border(1.dp, Color(0xFF737373), RoundedCornerShape(6.dp))
                    .clickable {
                        val norm = normalizeLink(urlDraft)
                        urlDraft = norm.orEmpty()
                        onUpdateLink(norm)
                        onApplyDone()
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("Apply ✓", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun EraseColorDrawerContent(
    layer: CanvasLayer,
    renderEyedropperBitmap: () -> Bitmap?,
    buildEyedropperSources: () -> List<EyedropperSource>,
    onOpenCanvasLoupe: (Int) -> Unit,
    onUpdateLayer: (Boolean, (CanvasLayer) -> CanvasLayer) -> Unit,
    onOpenAutoBgRefineDialog: () -> Unit = {},
    onCommitEditedImageBitmap: (String, Bitmap) -> Unit = { _, _ -> }
) {
    val isImgLayer = layer is ImageLayer
    var eraseTab by remember(layer.id) { mutableIntStateOf(0) } // 0 = Manual Color, 1 = Auto Remove BG
    val scope = rememberCoroutineScope()
    val dockCtx = LocalContext.current
    var autoBgSoftness by remember(layer.id) { mutableFloatStateOf(2.5f) }
    var autoBgBusy by remember(layer.id) { mutableStateOf(false) }
    var autoBgResult by remember(layer.id) { mutableStateOf<Bitmap?>(null) }
    var autoBgEngineBadge by remember(layer.id) { mutableStateOf<String?>(null) }
    var autoBgUndoStack by remember(layer.id) { mutableStateOf<List<Bitmap>>(emptyList()) }

    fun triggerAutoRemoveBg(img: ImageLayer) {
        if (autoBgBusy) return
        scope.launch {
            autoBgBusy = true
            val src = withContext(Dispatchers.IO) {
                BitmapUtils.getCachedBitmap(img.imagePath, 1440, allowSyncDecode = true)
            }
            if (src != null && !src.isRecycled) {
                val prev = autoBgResult
                val refine = (autoBgSoftness / 2f).roundToInt().coerceIn(0, 5)
                val res = org.lumalab.app.engine.BestQualityEngineSelector.removeBackgroundBestQuality(
                    context = dockCtx,
                    source = src,
                    edgeRefine = refine,
                    featherPx = autoBgSoftness
                )
                res.onSuccess { bgRes ->
                    if (prev != null && !prev.isRecycled) {
                        autoBgUndoStack = (autoBgUndoStack + prev).takeLast(5)
                    } else {
                        autoBgUndoStack = (autoBgUndoStack + src).takeLast(5)
                    }
                    autoBgResult = bgRes.bitmap
                    autoBgEngineBadge = bgRes.engineLabel
                }
            }
            autoBgBusy = false
        }
    }

    val (eraseEnabled, curRules) = UniversalLayerToolHelper.getEraseColor(layer)
    val rules = curRules.ifEmpty {
        listOf(EraseColorRule(color = 0xFFFFFFFF.toInt(), tolerance = 10f, smoothEdges = 0f))
    }
    var activeIdx by remember(layer.id) { mutableIntStateOf(0) }
    val safeIdx = activeIdx.coerceIn(0, rules.lastIndex)
    val activeRule = rules[safeIdx]

    var showColorDialog by remember { mutableStateOf(false) }

    fun updateRule(fn: (EraseColorRule) -> EraseColorRule) {
        val next = rules.toMutableList()
        next[safeIdx] = fn(activeRule)
        onUpdateLayer(false) { UniversalLayerToolHelper.setEraseColor(it, true, next) }
    }

    val plBlue = Color(0xFF262626)
    val swatchOpaque = Color((0xFF shl 24) or (activeRule.color and 0x00FFFFFF))

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isImgLayer) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF141722))
                    .border(1.dp, Color(0xFF293042), RoundedCornerShape(10.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Manual Erase" to 0, "Auto Remove BG" to 1).forEach { (label, idx) ->
                    val active = eraseTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (active) plBlue else Color.Transparent)
                            .clickable {
                                eraseTab = idx
                                if (idx == 1 && autoBgResult == null && !autoBgBusy) {
                                    triggerAutoRemoveBg(layer as ImageLayer)
                                }
                            }
                            .padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (active) Color.White else Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (isImgLayer && eraseTab == 1) {
            val imgLayer = layer as ImageLayer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF141722))
                        .border(1.dp, Color(0xFF2C3448), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val preview = autoBgResult
                    if (preview != null && !preview.isRecycled) {
                        Image(
                            bitmap = preview.asImageBitmap(),
                            contentDescription = "Cutout Preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(4.dp)
                        )
                    } else if (!autoBgBusy) {
                        Text("BG", color = Color(0xFF64748B), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    if (autoBgBusy) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    autoBgEngineBadge?.let { badge ->
                        Text(
                            text = badge,
                            color = Color.White,
                            fontSize = 8.sp,
                            maxLines = 1,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color(0xAA000000))
                                .padding(horizontal = 3.dp, vertical = 1.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        PixelLabFlatButton(
                            text = if (autoBgBusy) "Running..." else "Auto Cut",
                            active = !autoBgBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            triggerAutoRemoveBg(imgLayer)
                        }
                        PixelLabFlatButton(
                            text = "Keep/Erase",
                            active = false,
                            modifier = Modifier.weight(1f)
                        ) {
                            onOpenAutoBgRefineDialog()
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        PixelLabFlatButton(
                            text = "Undo",
                            active = autoBgUndoStack.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (autoBgUndoStack.isNotEmpty()) {
                                autoBgResult = autoBgUndoStack.last()
                                autoBgUndoStack = autoBgUndoStack.dropLast(1)
                            }
                        }
                        PixelLabFlatButton(
                            text = "Apply ✓",
                            active = autoBgResult != null && !autoBgBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            val cutout = autoBgResult ?: return@PixelLabFlatButton
                            if (!cutout.isRecycled && !autoBgBusy) {
                                onCommitEditedImageBitmap(imgLayer.id, cutout)
                            }
                        }
                    }
                }
            }
            PixelLabSlider(
                label = "Edge Softness",
                value = autoBgSoftness,
                valueRange = 0f..10f,
                displayValue = String.format(Locale.US, "%.1f px", autoBgSoftness),
                nudgeStep = 0.5f,
                resetValue = 2.5f,
                onValueChangeFinished = { triggerAutoRemoveBg(imgLayer) }
            ) { s ->
                autoBgSoftness = s.coerceIn(0f, 10f)
            }
        } else {
        // Row 1 — PixelLab Enable Toggle (centered clean row: "Enabled :" + Material Switch)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Enabled :",
                color = Color(0xFFCBD5E1),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = eraseEnabled,
                onCheckedChange = { en ->
                    val initRules = if (en && curRules.isEmpty()) {
                        listOf(EraseColorRule(color = 0xFFFFFFFF.toInt(), tolerance = 10f, smoothEdges = 0f))
                    } else {
                        rules
                    }
                    onUpdateLayer(false) { UniversalLayerToolHelper.setEraseColor(it, en, initRules) }
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = plBlue,
                    uncheckedThumbColor = Color(0xFF94A3B8),
                    uncheckedTrackColor = Color(0xFF262A34),
                    uncheckedBorderColor = Color(0xFF3F4554)
                )
            )
        }

        if (eraseEnabled) {
            // Row 2 — PixelLab Multi-Rule Color Bar: [ + ] [ < ] ( 1 ) [ Pipette ] [ Color Swatch ] [ > ] [ - ]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF14161D))
                        .border(1.dp, Color(0xFF2B303C), RoundedCornerShape(22.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // [ + ] Add rule
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(plBlue)
                            .clickable {
                                val next = rules + EraseColorRule(color = 0xFFFFFFFF.toInt(), tolerance = 10f, smoothEdges = 0f)
                                activeIdx = next.lastIndex
                                onUpdateLayer(false) { UniversalLayerToolHelper.setEraseColor(it, true, next) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(LumaLabIcons.Add, "Add Rule", tint = Color.White, modifier = Modifier.size(16.dp))
                    }

                    // [ < ] Previous rule
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1B2B44))
                            .alpha(if (safeIdx > 0) 1f else 0.35f)
                            .clickable(enabled = safeIdx > 0) { activeIdx = safeIdx - 1 },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(LumaLabIcons.ChevronLeft, "Previous Rule", tint = plBlue, modifier = Modifier.size(16.dp))
                    }

                    // ( 1 ) Crisp white circular badge
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${safeIdx + 1}",
                            color = Color(0xFF0F172A),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    // [ Pipette ] On-canvas magnifying loupe
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(plBlue)
                            .clickable { onOpenCanvasLoupe(safeIdx) },
                        contentAlignment = Alignment.Center
                    ) {
                        PixelLabIcon(R.drawable.ic_pipette, "Pick Color", Color.White, Modifier.size(17.dp))
                    }

                    // [ Color Swatch Circle ] Opens Color Picker wheel/hex dialog
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(swatchOpaque)
                            .border(1.8.dp, Color.White, CircleShape)
                            .clickable { showColorDialog = true }
                    )

                    // [ > ] Next rule
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1B2B44))
                            .alpha(if (safeIdx < rules.lastIndex) 1f else 0.35f)
                            .clickable(enabled = safeIdx < rules.lastIndex) { activeIdx = safeIdx + 1 },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(LumaLabIcons.ChevronRight, "Next Rule", tint = plBlue, modifier = Modifier.size(16.dp))
                    }

                    // [ - ] Remove rule (if > 1 rule exists)
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(plBlue)
                            .alpha(if (rules.size > 1) 1f else 0.38f)
                            .clickable(enabled = rules.size > 1) {
                                val next = rules.toMutableList().apply { removeAt(safeIdx) }
                                activeIdx = safeIdx.coerceIn(0, next.lastIndex)
                                onUpdateLayer(false) { UniversalLayerToolHelper.setEraseColor(it, eraseEnabled, next) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(LumaLabIcons.Minus, "Remove Rule", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Row 3 — Tolerance Slider (PixelLab 0..70 scale)
            PixelLabSlider(
                label = "tolerance",
                value = activeRule.tolerance.coerceIn(0f, 70f),
                valueRange = 0f..70f,
                displayValue = "${activeRule.tolerance.roundToInt()}",
                nudgeStep = 1f,
                resetValue = 10f,
                allowUnboundedInput = false
            ) { t ->
                updateRule { it.copy(tolerance = t.coerceIn(0f, 70f)) }
            }

            // Row 4 — Smooth Edges Slider (PixelLab 0..10 scale)
            PixelLabSlider(
                label = "smooth edges",
                value = activeRule.smoothEdges.coerceIn(0f, 10f),
                valueRange = 0f..10f,
                displayValue = "${activeRule.smoothEdges.roundToInt()}",
                nudgeStep = 1f,
                resetValue = 0f,
                allowUnboundedInput = false
            ) { s ->
                updateRule { it.copy(smoothEdges = s.coerceIn(0f, 10f)) }
            }
        }
        }
    }

    if (showColorDialog) {
        CustomColorPickerDialog(
            initialColor = activeRule.color,
            onRequestEyedropperBitmap = {
                (layer as? ImageLayer)?.let { BitmapUtils.getCachedBitmap(it.imagePath, 720) } ?: renderEyedropperBitmap()
            },
            onRequestEyedropperSources = buildEyedropperSources,
            onDismiss = { showColorDialog = false },
            onConfirm = { picked ->
                val solid = (0xFF shl 24) or (picked and 0x00FFFFFF)
                updateRule { it.copy(color = solid) }
                showColorDialog = false
            }
        )
    }
}

@Composable
private fun TextFormatPanelContent(
    layer: TextLayer,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateText: (Boolean, (TextLayer) -> TextLayer) -> Unit,
    onAlignRelative: (Float?, Float?, Int) -> Unit,
    onDistributeLayers: (Int, Int, Float?) -> Unit,
    onOpenFontPicker: () -> Unit,
    onOpenColorPicker: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0=Character, 1=Paragraph, 2=Align
    var styleMenuOpen by remember { mutableStateOf(false) }
    var kernMenuOpen by remember { mutableStateOf(false) }
    var alignToMode by remember { mutableIntStateOf(0) } // 0=Canvas, 1=Selection, 2=Key Object

    val fontTitle = remember(layer.fontKey) {
        org.lumalab.app.engine.FontManager.resolveFontDisplayName(layer.fontKey)
    }
    val styleLabel = when {
        layer.isBold && layer.isItalic -> "Bold Italic"
        layer.fontWeight <= 350 && !layer.isBold && !layer.isItalic -> "Light"
        layer.fontWeight in 450..550 && !layer.isBold && !layer.isItalic -> "Medium"
        layer.fontWeight in 551..650 && !layer.isItalic -> "SemiBold"
        layer.fontWeight >= 850 && !layer.isItalic -> "Black"
        layer.isBold -> "Bold"
        layer.isItalic -> "Italic"
        else -> "Regular"
    }

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        // Compact 3-Panel Header: Character | Paragraph | Align
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF141414))
                .border(1.dp, Color(0xFF282828))
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            listOf(0 to "Character", 1 to "Paragraph", 2 to "Align").forEach { (idx, title) ->
                val selected = activeTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .background(if (selected) LumaColors.StudioActive else Color(0xFF1E1E1E))
                        .border(1.dp, if (selected) LumaColors.StudioActiveBorder else Color(0xFF2C2C2C))
                        .clickable { activeTab = idx },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        color = if (selected) Color.White else Color(0xFFD6DAE2),
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        when (activeTab) {
            // ======================== 1. PHOTOSHOP CHARACTER PANEL ========================
            0 -> {
                // Row 1: Font Family dropdown (left) + Font Style dropdown (right)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1.45f)
                            .height(38.dp)
                            .background(Color(0xFF191919))
                            .border(1.dp, Color(0xFF3A3A3A))
                            .clickable(onClick = onOpenFontPicker)
                            .padding(horizontal = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = fontTitle,
                            color = Color.White,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text("▾", color = Color(0xFFCBD5E1), fontSize = 13.sp)
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp)
                                .background(Color(0xFF191919))
                                .border(1.dp, Color(0xFF3A3A3A))
                                .clickable { styleMenuOpen = true }
                                .padding(horizontal = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(styleLabel, color = Color.White, fontSize = 12.sp, maxLines = 1)
                            Text("▾", color = Color(0xFFCBD5E1), fontSize = 13.sp)
                        }
                        DropdownMenu(
                            expanded = styleMenuOpen,
                            onDismissRequest = { styleMenuOpen = false },
                            modifier = Modifier.background(Color(0xFF1F1F1F))
                        ) {
                            listOf(
                                Triple("Regular", false to false, 400),
                                Triple("Bold", true to false, 700),
                                Triple("Italic", false to true, 400),
                                Triple("Bold Italic", true to true, 700),
                                Triple("Light", false to false, 300),
                                Triple("Medium", false to false, 500),
                                Triple("SemiBold", true to false, 600),
                                Triple("Black", true to false, 900)
                            ).forEach { (lbl, bi, wt) ->
                                DropdownMenuItem(
                                    text = { Text(lbl, color = Color.White, fontSize = 11.sp) },
                                    onClick = {
                                        styleMenuOpen = false
                                        onUpdateText(false) { l ->
                                            val u = l.copy(isBold = bi.first, isItalic = bi.second, fontWeight = wt)
                                            u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // Row 2: TT Font Size | A/A Leading (Auto / numeric)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    PhotoshopMetricField(
                        icon = LumaLabIcons.CharSizeTT,
                        contentDesc = "Font Size",
                        valueText = "${layer.fontSize.roundToInt()} pt",
                        onDecrement = {
                            onUpdateText(false) { l ->
                                val nextFs = (l.fontSize - 2f).coerceAtLeast(6f)
                                val ratio = if (l.fontSize > 1f) nextFs / l.fontSize else 1f
                                val temp = l.copy(fontSize = nextFs)
                                val nw = maxOf(l.width * ratio, nextFs * 0.9f, 36f)
                                val u = temp.copy(width = nw)
                                u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                            }
                        },
                        onIncrement = {
                            onUpdateText(false) { l ->
                                val nextFs = (l.fontSize + 2f).coerceAtLeast(6f)
                                val ratio = if (l.fontSize > 1f) nextFs / l.fontSize else 1f
                                val temp = l.copy(fontSize = nextFs)
                                val nw = maxOf(l.width * ratio, nextFs * 0.9f, 36f)
                                val u = temp.copy(width = nw)
                                u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                            }
                        },
                        editValue = layer.fontSize,
                        editRange = 6f..600f,
                        onValueEdit = { nextFsRaw ->
                            onUpdateText(false) { l ->
                                val nextFs = nextFsRaw.coerceAtLeast(6f)
                                val ratio = if (l.fontSize > 1f) nextFs / l.fontSize else 1f
                                val temp = l.copy(fontSize = nextFs)
                                val nw = maxOf(l.width * ratio, nextFs * 0.9f, 36f)
                                val u = temp.copy(width = nw)
                                u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PhotoshopMetricField(
                        icon = LumaLabIcons.CharLeadingAA,
                        contentDesc = "Leading",
                        valueText = if (layer.autoLeading) "Auto" else "${(layer.lineSpacing * 100).roundToInt()}%",
                        onDecrement = {
                            onUpdateText(false) { l ->
                                val next = ((if (l.autoLeading) 1.15f else l.lineSpacing) - 0.05f).coerceIn(0.6f, 2.8f)
                                val u = l.copy(autoLeading = false, lineSpacing = next)
                                u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                            }
                        },
                        onIncrement = {
                            onUpdateText(false) { l ->
                                val next = ((if (l.autoLeading) 1.15f else l.lineSpacing) + 0.05f).coerceIn(0.6f, 2.8f)
                                val u = l.copy(autoLeading = false, lineSpacing = next)
                                u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                            }
                        },
                        onIconClick = {
                            onUpdateText(false) { l ->
                                val u = l.copy(autoLeading = !l.autoLeading)
                                u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                            }
                        },
                        editValue = (if (layer.autoLeading) 1.15f else layer.lineSpacing) * 100f,
                        editRange = 60f..280f,
                        editTitle = "Leading (%)",
                        onValueEdit = { pct ->
                            onUpdateText(false) { l ->
                                val u = l.copy(autoLeading = false, lineSpacing = (pct / 100f).coerceIn(0.6f, 2.8f))
                                u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Row 3: V/A Kerning (Metrics/Optical/0 dropdown + step) | VA Tracking
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    val kernText = if (layer.kerningValue == 0f) {
                        when (layer.kerningMode) {
                            KerningMode.OPTICAL -> "Optical"
                            KerningMode.NONE -> "0"
                            KerningMode.METRICS -> "Metrics"
                        }
                    } else {
                        "${layer.kerningValue.roundToInt()}"
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        PhotoshopMetricField(
                            icon = LumaLabIcons.CharKerningVA,
                            contentDesc = "Kerning",
                            valueText = kernText,
                            onDecrement = { onUpdateText(false) { it.copy(kerningValue = (it.kerningValue - 5f).coerceIn(-100f, 200f)) } },
                            onIncrement = { onUpdateText(false) { it.copy(kerningValue = (it.kerningValue + 5f).coerceIn(-100f, 200f)) } },
                            onIconClick = { kernMenuOpen = true },
                            onLabelClick = { kernMenuOpen = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                        DropdownMenu(
                            expanded = kernMenuOpen,
                            onDismissRequest = { kernMenuOpen = false },
                            modifier = Modifier.background(Color(0xFF1F1F1F))
                        ) {
                            listOf(
                                KerningMode.METRICS to "Metrics",
                                KerningMode.OPTICAL to "Optical",
                                KerningMode.NONE to "0 (None)"
                            ).forEach { (km, lbl) ->
                                DropdownMenuItem(
                                    text = { Text(lbl, color = Color.White, fontSize = 11.sp) },
                                    onClick = {
                                        kernMenuOpen = false
                                        onUpdateText(false) { it.copy(kerningMode = km, kerningValue = 0f) }
                                    }
                                )
                            }
                        }
                    }
                    PhotoshopMetricField(
                        icon = LumaLabIcons.CharTrackingVA,
                        contentDesc = "Tracking",
                        valueText = "${(layer.letterSpacing * 1000f).roundToInt()}",
                        onDecrement = { onUpdateText(false) { it.copy(letterSpacing = (it.letterSpacing - 0.02f).coerceIn(-0.25f, 1.5f)) } },
                        onIncrement = { onUpdateText(false) { it.copy(letterSpacing = (it.letterSpacing + 0.02f).coerceIn(-0.25f, 1.5f)) } },
                        onIconClick = { onUpdateText(false) { it.copy(letterSpacing = 0f) } },
                        editValue = layer.letterSpacing * 1000f,
                        editRange = -250f..1500f,
                        onValueEdit = { emThousand ->
                            onUpdateText(false) { it.copy(letterSpacing = (emThousand / 1000f).coerceIn(-0.25f, 1.5f)) }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Row 4: Vertical Scale (100%) | Horizontal Scale (100%)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    PhotoshopMetricField(
                        icon = LumaLabIcons.CharScaleV,
                        contentDesc = "Vertical Scale",
                        valueText = "${(layer.verticalScale * 100f).roundToInt()}%",
                        onDecrement = {
                            onUpdateText(false) { l ->
                                val u = l.copy(verticalScale = (l.verticalScale - 0.05f).coerceIn(0.25f, 2.5f))
                                u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                            }
                        },
                        onIncrement = {
                            onUpdateText(false) { l ->
                                val u = l.copy(verticalScale = (l.verticalScale + 0.05f).coerceIn(0.25f, 2.5f))
                                u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                            }
                        },
                        onIconClick = {
                            onUpdateText(false) { l ->
                                val u = l.copy(verticalScale = 1f)
                                u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                            }
                        },
                        editValue = layer.verticalScale * 100f,
                        editRange = 25f..250f,
                        editTitle = "Vertical Scale (%)",
                        onValueEdit = { pct ->
                            onUpdateText(false) { l ->
                                val u = l.copy(verticalScale = (pct / 100f).coerceIn(0.25f, 2.5f))
                                u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PhotoshopMetricField(
                        icon = LumaLabIcons.CharScaleH,
                        contentDesc = "Horizontal Scale",
                        valueText = "${(layer.horizontalScale * 100f).roundToInt()}%",
                        onDecrement = { onUpdateText(false) { it.copy(horizontalScale = (it.horizontalScale - 0.05f).coerceIn(0.25f, 2.5f)) } },
                        onIncrement = { onUpdateText(false) { it.copy(horizontalScale = (it.horizontalScale + 0.05f).coerceIn(0.25f, 2.5f)) } },
                        onIconClick = { onUpdateText(false) { it.copy(horizontalScale = 1f) } },
                        editValue = layer.horizontalScale * 100f,
                        editRange = 25f..250f,
                        editTitle = "Horizontal Scale (%)",
                        onValueEdit = { pct ->
                            onUpdateText(false) { it.copy(horizontalScale = (pct / 100f).coerceIn(0.25f, 2.5f)) }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Row 5: Baseline Shift (0 pt) | Color Swatch box
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    PhotoshopMetricField(
                        icon = LumaLabIcons.CharBaselineShift,
                        contentDesc = "Baseline Shift",
                        valueText = "${layer.baselineShift.roundToInt()} pt",
                        onDecrement = { onUpdateText(false) { it.copy(baselineShift = (it.baselineShift - 1f).coerceIn(-80f, 80f)) } },
                        onIncrement = { onUpdateText(false) { it.copy(baselineShift = (it.baselineShift + 1f).coerceIn(-80f, 80f)) } },
                        onIconClick = { onUpdateText(false) { it.copy(baselineShift = 0f) } },
                        editValue = layer.baselineShift,
                        editRange = -80f..80f,
                        editTitle = "Baseline Shift (pt)",
                        onValueEdit = { v ->
                            onUpdateText(false) { it.copy(baselineShift = v.coerceIn(-80f, 80f)) }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .background(Color(0xFF191919))
                            .border(1.dp, Color(0xFF3A3A3A))
                            .clickable(onClick = onOpenColorPicker)
                            .padding(horizontal = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Color", color = Color(0xFFCBD5E1), fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(22.dp)
                                .background(Color(layer.color))
                                .border(1.dp, Color(0xFFE2E8F0))
                        )
                    }
                }

                // Row 6: Compact 8-Square Style Toggle Bar (NO text labels below):
                // Faux Bold | Faux Italic | All Caps | Small Caps | Superscript | Subscript | Underline | Strikethrough
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    CharSquareToggleTile("T", layer.fauxBold, Modifier.weight(1f), fontWeight = FontWeight.Black) {
                        onUpdateText(false) { it.copy(fauxBold = !it.fauxBold) }
                    }
                    CharSquareToggleTile("T", layer.fauxItalic, Modifier.weight(1f), fontStyle = FontStyle.Italic) {
                        onUpdateText(false) { it.copy(fauxItalic = !it.fauxItalic) }
                    }
                    CharSquareToggleTile("TT", layer.allCaps, Modifier.weight(1f), fontWeight = FontWeight.Bold) {
                        onUpdateText(false) { it.copy(allCaps = !it.allCaps, smallCaps = if (!it.allCaps) false else it.smallCaps) }
                    }
                    CharSquareToggleTile("Tᴛ", layer.smallCaps, Modifier.weight(1f), fontWeight = FontWeight.Bold) {
                        onUpdateText(false) { it.copy(smallCaps = !it.smallCaps, allCaps = if (!it.smallCaps) false else it.allCaps) }
                    }
                    CharSquareToggleTile("T¹", layer.isSuperscript, Modifier.weight(1f)) {
                        onUpdateText(false) {
                            val u = it.copy(isSuperscript = !it.isSuperscript, isSubscript = if (!it.isSuperscript) false else it.isSubscript)
                            u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                        }
                    }
                    CharSquareToggleTile("T₁", layer.isSubscript, Modifier.weight(1f)) {
                        onUpdateText(false) {
                            val u = it.copy(isSubscript = !it.isSubscript, isSuperscript = if (!it.isSubscript) false else it.isSuperscript)
                            u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                        }
                    }
                    CharSquareToggleTile("T", layer.isUnderline, Modifier.weight(1f), decoration = TextDecoration.Underline) {
                        onUpdateText(false) { it.copy(isUnderline = !it.isUnderline) }
                    }
                    CharSquareToggleTile("T", layer.isStrikethrough, Modifier.weight(1f), decoration = TextDecoration.LineThrough) {
                        onUpdateText(false) { it.copy(isStrikethrough = !it.isStrikethrough) }
                    }
                }

                // Row 7: Compact OpenType 8-Icon Bar:
                // Std Ligatures (fi) | Contextual Alt | Disc Ligatures | Swash | Stylistic Alt | Titling Alt | Ordinals | Fractions
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    CharSquareToggleTile("fi", layer.ligaturesEnabled, Modifier.weight(1f)) {
                        onUpdateText(false) { it.copy(ligaturesEnabled = !it.ligaturesEnabled) }
                    }
                    CharSquareToggleTile("O", layer.contextualAlternates, Modifier.weight(1f)) {
                        onUpdateText(false) { it.copy(contextualAlternates = !it.contextualAlternates) }
                    }
                    CharSquareToggleTile("st", layer.discretionaryLigatures, Modifier.weight(1f), fontStyle = FontStyle.Italic) {
                        onUpdateText(false) { it.copy(discretionaryLigatures = !it.discretionaryLigatures) }
                    }
                    CharSquareToggleTile("Sw", layer.swashEnabled, Modifier.weight(1f), fontStyle = FontStyle.Italic) {
                        onUpdateText(false) { it.copy(swashEnabled = !it.swashEnabled) }
                    }
                    CharSquareToggleTile("a*", layer.stylisticAlternates, Modifier.weight(1f)) {
                        onUpdateText(false) { it.copy(stylisticAlternates = !it.stylisticAlternates) }
                    }
                    CharSquareToggleTile("TL", layer.titlingAlternates, Modifier.weight(1f)) {
                        onUpdateText(false) { it.copy(titlingAlternates = !it.titlingAlternates) }
                    }
                    CharSquareToggleTile("1ˢᵗ", layer.ordinalsEnabled, Modifier.weight(1f)) {
                        onUpdateText(false) { it.copy(ordinalsEnabled = !it.ordinalsEnabled) }
                    }
                    CharSquareToggleTile("½", layer.fractionsEnabled, Modifier.weight(1f)) {
                        onUpdateText(false) { it.copy(fractionsEnabled = !it.fractionsEnabled) }
                    }
                }

                // Row 8: Anti-Aliasing compact selector: Crisp | Sharp | Smooth | Strong
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("aa", color = Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 3.dp))
                    listOf(
                        TextAntiAliasMode.CRISP to "Crisp",
                        TextAntiAliasMode.SHARP to "Sharp",
                        TextAntiAliasMode.SMOOTH to "Smooth",
                        TextAntiAliasMode.STRONG to "Strong"
                    ).forEach { (mode, lbl) ->
                        val active = layer.antiAliasMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .background(if (active) Color(0xFF262626) else Color(0xFF181818))
                                .border(1.dp, if (active) Color.White else Color(0xFF343434))
                                .clickable { onUpdateText(false) { it.copy(antiAliasMode = mode) } },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = lbl,
                                color = if (active) Color.White else Color(0xFFCBD5E1),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // ======================== 2. PHOTOSHOP PARAGRAPH PANEL ========================
            1 -> {
                // Top Row: LTR/RTL Direction Toggle + H/V Writing Mode Toggle + 7 Crisp Line-Bar Vector Align Icons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // LTR <-> RTL Bidi toggle button
                    val effRtl = layer.textDirection == TextDirectionMode.RTL ||
                        (layer.textDirection == TextDirectionMode.AUTO && CanvasRenderer.isParagraphRtl(layer.text))
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(44.dp)
                            .background(if (layer.textDirection != TextDirectionMode.AUTO) Color(0xFF262626) else Color(0xFF181818))
                            .border(1.dp, if (layer.textDirection != TextDirectionMode.AUTO) Color.White else Color(0xFF3A3A3A))
                            .clickable {
                                onUpdateText(false) { l ->
                                    val nextDir = if (effRtl) TextDirectionMode.LTR else TextDirectionMode.RTL
                                    val u = l.copy(textDirection = nextDir)
                                    u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (effRtl) "RTL" else "LTR",
                            color = if (layer.textDirection != TextDirectionMode.AUTO) LumaColors.AccentBlue else Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Horizontal / Vertical direction toggle icon button
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(if (layer.isVerticalText) Color(0xFF262626) else Color(0xFF181818))
                            .border(1.dp, if (layer.isVerticalText) Color.White else Color(0xFF3A3A3A))
                            .clickable {
                                onUpdateText(false) {
                                    val u = it.copy(isVerticalText = !it.isVerticalText)
                                    u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (layer.isVerticalText) LumaLabIcons.TextDirVertical else LumaLabIcons.TextDirHorizontal,
                            contentDescription = "Text Direction",
                            tint = if (layer.isVerticalText) LumaColors.AccentBlue else Color.White,
                            modifier = Modifier.size(25.dp)
                        )
                    }

                    // 7 Crisp Vector Align / Justify Line-Bar Buttons (swap H <-> V icons cleanly)
                    if (!layer.isVerticalText) {
                        listOf(
                            TextAlignMode.LEFT to LumaLabIcons.ParaLeft,
                            TextAlignMode.CENTER to LumaLabIcons.ParaCenter,
                            TextAlignMode.RIGHT to LumaLabIcons.ParaRight,
                            TextAlignMode.JUSTIFY to LumaLabIcons.ParaJustifyLastL,
                            TextAlignMode.JUSTIFY_CENTER to LumaLabIcons.ParaJustifyLastC,
                            TextAlignMode.JUSTIFY_RIGHT to LumaLabIcons.ParaJustifyLastR,
                            TextAlignMode.JUSTIFY_ALL to LumaLabIcons.ParaJustifyAll
                        ).forEach { (mode, ico) ->
                            FormatIconBtn(ico, mode.name, layer.alignment == mode, Modifier.weight(1f).height(44.dp)) {
                                onUpdateText(false) {
                                    val u = it.copy(alignment = mode)
                                    u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                                }
                            }
                        }
                    } else {
                        listOf(
                            TextVerticalAlign.TOP to LumaLabIcons.ParaVTop,
                            TextVerticalAlign.MIDDLE to LumaLabIcons.ParaVMiddle,
                            TextVerticalAlign.BOTTOM to LumaLabIcons.ParaVBottom,
                            TextVerticalAlign.JUSTIFY_TOP to LumaLabIcons.ParaVJustifyLastT,
                            TextVerticalAlign.JUSTIFY_CENTER to LumaLabIcons.ParaVJustifyLastC,
                            TextVerticalAlign.JUSTIFY_BOTTOM to LumaLabIcons.ParaVJustifyLastB,
                            TextVerticalAlign.JUSTIFY_ALL to LumaLabIcons.ParaVJustifyAll
                        ).forEach { (mode, ico) ->
                            FormatIconBtn(ico, mode.name, layer.verticalAlignment == mode, Modifier.weight(1f).height(32.dp)) {
                                onUpdateText(false) {
                                    val u = it.copy(verticalAlignment = mode)
                                    u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                                }
                            }
                        }
                    }
                }

                // Compact 2-Column Icon + Numeric Stepper Grid for Indents & Paragraph Spacing
                ParagraphSpacingControls(
                    layer = layer,
                    onUpdateText = onUpdateText
                )
            }

            // ======================== 3. PHOTOSHOP ALIGN PANEL ========================
            else -> {
                PhotoshopAlignPanelContent(
                    alignToMode = alignToMode,
                    onAlignToChange = { alignToMode = it },
                    onAlignRelative = onAlignRelative,
                    onDistributeLayers = onDistributeLayers
                )
            }
        }
    }
}

@Composable
private fun CharSquareToggleTile(
    glyph: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Medium,
    fontStyle: FontStyle = FontStyle.Normal,
    decoration: TextDecoration = TextDecoration.None,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .background(if (active) Color(0xFF262626) else Color(0xFF171717))
            .border(1.dp, if (active) Color.White else Color(0xFF343434))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = glyph,
            color = if (active) Color.White else Color(0xFFD6DAE2),
            fontSize = 14.sp,
            fontWeight = fontWeight,
            fontStyle = fontStyle,
            textDecoration = decoration,
            maxLines = 1
        )
    }
}

@Composable
private fun PhotoshopMetricField(
    icon: ImageVector,
    contentDesc: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
    onIconClick: (() -> Unit)? = null,
    onLabelClick: (() -> Unit)? = null,
    editValue: Float? = null,
    editRange: ClosedFloatingPointRange<Float> = -1000f..10000f,
    editTitle: String = contentDesc,
    onValueEdit: ((Float) -> Unit)? = null
) {
    var showEditDialog by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .height(40.dp)
            .background(Color(0xFF191919))
            .border(1.dp, Color(0xFF3A3A3A))
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDesc,
            tint = Color(0xFFCBD5E1),
            modifier = Modifier
                .size(24.dp)
                .then(if (onIconClick != null) Modifier.clickable(onClick = onIconClick) else Modifier)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .then(
                    when {
                        onLabelClick != null -> Modifier.clickable(onClick = onLabelClick)
                        onValueEdit != null && editValue != null -> Modifier.clickable { showEditDialog = true }
                        else -> Modifier
                    }
                ),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = valueText,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(Color(0xFF262626))
                .clickable(onClick = onDecrement),
            contentAlignment = Alignment.Center
        ) {
            Text("-", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(Color(0xFF262626))
                .clickable(onClick = onIncrement),
            contentAlignment = Alignment.Center
        ) {
            Text("+", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }

    if (showEditDialog && onValueEdit != null && editValue != null) {
        NumericValueInputDialog(
            title = editTitle,
            initialValue = editValue,
            minValue = editRange.start,
            maxValue = editRange.endInclusive,
            onDismiss = { showEditDialog = false },
            onConfirm = { v ->
                showEditDialog = false
                onValueEdit(v)
            }
        )
    }
}

@Composable
private fun ParagraphSpacingControls(
    layer: TextLayer,
    onUpdateText: (Boolean, (TextLayer) -> TextLayer) -> Unit
) {
    var activeCaseMode by remember(layer.id) { mutableStateOf<Int?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            PhotoshopMetricField(
                icon = LumaLabIcons.ParaIndentLeft,
                contentDesc = "Left Indent",
                valueText = "${layer.indentLeft.roundToInt()} pt",
                onDecrement = {
                    onUpdateText(false) { l ->
                        val u = l.copy(indentLeft = (l.indentLeft - 4f).coerceIn(0f, 160f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                onIncrement = {
                    onUpdateText(false) { l ->
                        val u = l.copy(indentLeft = (l.indentLeft + 4f).coerceIn(0f, 160f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                editValue = layer.indentLeft,
                editRange = 0f..160f,
                editTitle = "Left Indent (pt)",
                onValueEdit = { v ->
                    onUpdateText(false) { l ->
                        val u = l.copy(indentLeft = v.coerceIn(0f, 160f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                modifier = Modifier.weight(1f)
            )
            PhotoshopMetricField(
                icon = LumaLabIcons.ParaIndentRight,
                contentDesc = "Right Indent",
                valueText = "${layer.indentRight.roundToInt()} pt",
                onDecrement = {
                    onUpdateText(false) { l ->
                        val u = l.copy(indentRight = (l.indentRight - 4f).coerceIn(0f, 160f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                onIncrement = {
                    onUpdateText(false) { l ->
                        val u = l.copy(indentRight = (l.indentRight + 4f).coerceIn(0f, 160f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                editValue = layer.indentRight,
                editRange = 0f..160f,
                editTitle = "Right Indent (pt)",
                onValueEdit = { v ->
                    onUpdateText(false) { l ->
                        val u = l.copy(indentRight = v.coerceIn(0f, 160f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            PhotoshopMetricField(
                icon = LumaLabIcons.ParaIndentFirstLine,
                contentDesc = "First Line Indent",
                valueText = "${layer.indentFirstLine.roundToInt()} pt",
                onDecrement = {
                    onUpdateText(false) { l ->
                        val u = l.copy(indentFirstLine = (l.indentFirstLine - 4f).coerceIn(0f, 160f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                onIncrement = {
                    onUpdateText(false) { l ->
                        val u = l.copy(indentFirstLine = (l.indentFirstLine + 4f).coerceIn(0f, 160f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                editValue = layer.indentFirstLine,
                editRange = 0f..160f,
                editTitle = "First Line Indent (pt)",
                onValueEdit = { v ->
                    onUpdateText(false) { l ->
                        val u = l.copy(indentFirstLine = v.coerceIn(0f, 160f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                modifier = Modifier.weight(1f)
            )
            PhotoshopMetricField(
                icon = LumaLabIcons.ParaSpaceBefore,
                contentDesc = "Space Before",
                valueText = "${layer.spaceBefore.roundToInt()} pt",
                onDecrement = {
                    onUpdateText(false) { l ->
                        val u = l.copy(spaceBefore = (l.spaceBefore - 4f).coerceIn(0f, 120f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                onIncrement = {
                    onUpdateText(false) { l ->
                        val u = l.copy(spaceBefore = (l.spaceBefore + 4f).coerceIn(0f, 120f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                editValue = layer.spaceBefore,
                editRange = 0f..120f,
                editTitle = "Space Before (pt)",
                onValueEdit = { v ->
                    onUpdateText(false) { l ->
                        val u = l.copy(spaceBefore = v.coerceIn(0f, 120f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            PhotoshopMetricField(
                icon = LumaLabIcons.ParaSpaceAfter,
                contentDesc = "Space After",
                valueText = "${layer.spaceAfter.roundToInt()} pt",
                onDecrement = {
                    onUpdateText(false) { l ->
                        val u = l.copy(spaceAfter = (l.spaceAfter - 4f).coerceIn(0f, 120f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                onIncrement = {
                    onUpdateText(false) { l ->
                        val u = l.copy(spaceAfter = (l.spaceAfter + 4f).coerceIn(0f, 120f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                editValue = layer.spaceAfter,
                editRange = 0f..120f,
                editTitle = "Space After (pt)",
                onValueEdit = { v ->
                    onUpdateText(false) { l ->
                        val u = l.copy(spaceAfter = v.coerceIn(0f, 120f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                modifier = Modifier.weight(1f)
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .background(if (layer.hyphenate) Color(0xFF262626) else Color(0xFF191919))
                    .border(1.dp, if (layer.hyphenate) Color.White else Color(0xFF3A3A3A))
                    .clickable {
                        onUpdateText(false) { l ->
                            val u = l.copy(hyphenate = !l.hyphenate)
                            u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                        }
                    }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Hyphenate", color = Color(0xFFD6DAE2), fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                Text(if (layer.hyphenate) "ON" else "OFF", color = if (layer.hyphenate) LumaColors.AccentBlue else Color(0xFF94A3B8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Assignment Case Formatting: Sentence case | Title Case | UPPERCASE | lowercase
        Text("Case Formatting", color = Color(0xFF94A3B8), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            fun toSentenceCase(src: String): String {
                val sb = StringBuilder(src.length)
                var capNext = true
                for (ch in src) {
                    if (capNext && ch.isLetter()) {
                        sb.append(ch.uppercaseChar())
                        capNext = false
                    } else {
                        sb.append(ch.lowercaseChar())
                    }
                    if (ch == '.' || ch == '!' || ch == '?' || ch == '\n') capNext = true
                }
                return sb.toString()
            }
            fun toTitleCase(src: String): String {
                val sb = StringBuilder(src.length)
                var capNext = true
                for (ch in src) {
                    if (capNext && ch.isLetter()) {
                        sb.append(ch.uppercaseChar())
                        capNext = false
                    } else {
                        sb.append(ch.lowercaseChar())
                    }
                    if (ch.isWhitespace() || ch == '-' || ch == '/') capNext = true
                }
                return sb.toString()
            }
            PixelLabFlatButton("Sentence", activeCaseMode == 0, Modifier.weight(1f)) {
                activeCaseMode = 0
                onUpdateText(false) { it.copy(text = toSentenceCase(it.text), allCaps = false) }
            }
            PixelLabFlatButton("Title", activeCaseMode == 1, Modifier.weight(1f)) {
                activeCaseMode = 1
                onUpdateText(false) { it.copy(text = toTitleCase(it.text), allCaps = false) }
            }
            PixelLabFlatButton("UPPER", activeCaseMode == 2, Modifier.weight(1f)) {
                activeCaseMode = 2
                onUpdateText(false) { it.copy(text = it.text.uppercase(Locale.getDefault()), allCaps = false) }
            }
            PixelLabFlatButton("lower", activeCaseMode == 3, Modifier.weight(1f)) {
                activeCaseMode = 3
                onUpdateText(false) { it.copy(text = it.text.lowercase(Locale.getDefault()), allCaps = false) }
            }
        }

        // List Style & Hanging Indent
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            TextListStyle.entries.forEach { st ->
                PixelLabFlatButton(st.label, layer.listStyle == st, Modifier.weight(1f)) {
                    onUpdateText(false) { l ->
                        val u = l.copy(listStyle = st)
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            PhotoshopMetricField(
                icon = LumaLabIcons.ParaIndentFirstLine,
                contentDesc = "Hanging Indent",
                valueText = "${layer.hangingIndent.roundToInt()} pt",
                onDecrement = {
                    onUpdateText(false) { l ->
                        val u = l.copy(hangingIndent = (l.hangingIndent - 4f).coerceIn(0f, 160f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                onIncrement = {
                    onUpdateText(false) { l ->
                        val u = l.copy(hangingIndent = (l.hangingIndent + 4f).coerceIn(0f, 160f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                editValue = layer.hangingIndent,
                editRange = 0f..160f,
                editTitle = "Hanging Indent (pt)",
                onValueEdit = { v ->
                    onUpdateText(false) { l ->
                        val u = l.copy(hangingIndent = v.coerceIn(0f, 160f))
                        u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                    }
                },
                modifier = Modifier.weight(1f)
            )
            PhotoshopMetricField(
                icon = LumaLabIcons.ParaIndentLeft,
                contentDesc = "Wrap Margin",
                valueText = "${layer.textWrapMargin.roundToInt()} pt",
                onDecrement = { onUpdateText(false) { it.copy(textWrapMargin = (it.textWrapMargin - 2f).coerceIn(0f, 120f)) } },
                onIncrement = { onUpdateText(false) { it.copy(textWrapMargin = (it.textWrapMargin + 2f).coerceIn(0f, 120f)) } },
                editValue = layer.textWrapMargin,
                editRange = 0f..120f,
                editTitle = "Text Wrap Margin (pt)",
                onValueEdit = { v ->
                    onUpdateText(false) { it.copy(textWrapMargin = v.coerceIn(0f, 120f)) }
                },
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .background(if (layer.textWrapOptIn) Color(0xFF262626) else Color(0xFF191919))
                .border(1.dp, if (layer.textWrapOptIn) Color.White else Color(0xFF3A3A3A))
                .clickable { onUpdateText(false) { it.copy(textWrapOptIn = !it.textWrapOptIn) } }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Text Wrap", color = Color(0xFFD6DAE2), fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
            Text(if (layer.textWrapOptIn) "ON" else "OFF", color = if (layer.textWrapOptIn) LumaColors.AccentBlue else Color(0xFF94A3B8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }

        // Magazine Drop Cap Controls
        PixelLabToggleRow("Magazine Drop Cap", layer.dropCapEnabled) { en ->
            onUpdateText(false) { l ->
                val u = l.copy(dropCapEnabled = en)
                u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
            }
        }
        if (layer.dropCapEnabled) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PhotoshopMetricField(
                    icon = LumaLabIcons.CharSizeTT,
                    contentDesc = "Drop Lines",
                    valueText = "${layer.dropCapLines} Lines",
                    onDecrement = { onUpdateText(false) { it.copy(dropCapLines = (it.dropCapLines - 1).coerceIn(2, 6)) } },
                    onIncrement = { onUpdateText(false) { it.copy(dropCapLines = (it.dropCapLines + 1).coerceIn(2, 6)) } },
                    modifier = Modifier.weight(1f)
                )
                PhotoshopMetricField(
                    icon = LumaLabIcons.CharTrackingVA,
                    contentDesc = "Drop Chars",
                    valueText = "${layer.dropCapChars} Ch",
                    onDecrement = { onUpdateText(false) { it.copy(dropCapChars = (it.dropCapChars - 1).coerceIn(1, 3)) } },
                    onIncrement = { onUpdateText(false) { it.copy(dropCapChars = (it.dropCapChars + 1).coerceIn(1, 3)) } },
                    modifier = Modifier.weight(1f)
                )
            }
            PhotoshopMetricField(
                icon = LumaLabIcons.ParaIndentLeft,
                contentDesc = "Drop Cap Gap",
                valueText = "Gap: ${layer.dropCapGap.roundToInt()} pt",
                onDecrement = { onUpdateText(false) { it.copy(dropCapGap = (it.dropCapGap - 2f).coerceIn(0f, 48f)) } },
                onIncrement = { onUpdateText(false) { it.copy(dropCapGap = (it.dropCapGap + 2f).coerceIn(0f, 48f)) } },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun PhotoshopAlignPanelContent(
    alignToMode: Int,
    onAlignToChange: (Int) -> Unit,
    onAlignRelative: (Float?, Float?, Int) -> Unit,
    onDistributeLayers: (Int, Int, Float?) -> Unit
) {
    var alignMenuOpen by remember { mutableStateOf(false) }
    var gapText by remember { mutableStateOf("") }
    val parsedGap = gapText.trim().toFloatOrNull()
    val alignToLabel = when (alignToMode) {
        1 -> "Selection"
        2 -> "Key Object"
        else -> "Canvas"
    }

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        // PixelLab 2x3 Relative Position Grid FIRST (3-top + 3-bottom)
        Text("Relative Position:", color = Color(0xFF94A3B8), fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AlignVectorTile(LumaLabIcons.AlignObjLeft, "Align Left", Modifier.weight(1f)) { onAlignRelative(0f, null, alignToMode) }
            AlignVectorTile(LumaLabIcons.AlignObjHCenter, "Align Horizontal Center", Modifier.weight(1f)) { onAlignRelative(0.5f, null, alignToMode) }
            AlignVectorTile(LumaLabIcons.AlignObjRight, "Align Right", Modifier.weight(1f)) { onAlignRelative(1f, null, alignToMode) }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AlignVectorTile(LumaLabIcons.AlignObjTop, "Align Top", Modifier.weight(1f)) { onAlignRelative(null, 0f, alignToMode) }
            AlignVectorTile(LumaLabIcons.AlignObjVCenter, "Align Vertical Center", Modifier.weight(1f)) { onAlignRelative(null, 0.5f, alignToMode) }
            AlignVectorTile(LumaLabIcons.AlignObjBottom, "Align Bottom", Modifier.weight(1f)) { onAlignRelative(null, 1f, alignToMode) }
        }

        // Distribute Objects (6 crisp Adobe vector icons in 1 row: Vertical Top/Center/Bottom + Horizontal Left/Center/Right)
        Text("Distribute Objects:", color = Color(0xFF94A3B8), fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            AlignVectorTile(LumaLabIcons.DistVTop, "Distribute Top Edges", Modifier.weight(1f)) { onDistributeLayers(4, alignToMode, null) }
            AlignVectorTile(LumaLabIcons.DistVCenter, "Distribute Vertical Centers", Modifier.weight(1f)) { onDistributeLayers(1, alignToMode, null) }
            AlignVectorTile(LumaLabIcons.DistVBottom, "Distribute Bottom Edges", Modifier.weight(1f)) { onDistributeLayers(5, alignToMode, null) }
            AlignVectorTile(LumaLabIcons.DistHLeft, "Distribute Left Edges", Modifier.weight(1f)) { onDistributeLayers(2, alignToMode, null) }
            AlignVectorTile(LumaLabIcons.DistHCenter, "Distribute Horizontal Centers", Modifier.weight(1f)) { onDistributeLayers(0, alignToMode, null) }
            AlignVectorTile(LumaLabIcons.DistHRight, "Distribute Right Edges", Modifier.weight(1f)) { onDistributeLayers(3, alignToMode, null) }
        }

        // Distribute Spacing + Align To dropdown
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Distribute Spacing:", color = Color(0xFF94A3B8), fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    AlignVectorTile(LumaLabIcons.DistVSpace, "Vertical Distribute Space", Modifier.width(38.dp)) { onDistributeLayers(7, alignToMode, parsedGap) }
                    AlignVectorTile(LumaLabIcons.DistHSpace, "Horizontal Distribute Space", Modifier.width(38.dp)) { onDistributeLayers(6, alignToMode, parsedGap) }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .background(Color(0xFF191919))
                            .border(1.dp, Color(0xFF313131))
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (gapText.isEmpty()) Text("Auto", color = Color(0xFF64748B), fontSize = 9.5.sp)
                        BasicTextField(
                            value = gapText,
                            onValueChange = { s -> gapText = s.filter { ch -> ch.isDigit() || ch == '.' || ch == '-' } },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = TextStyle(color = Color.White, fontSize = 10.sp),
                            cursorBrush = SolidColor(Color.White),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Align To:", color = Color(0xFF94A3B8), fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .background(Color(0xFF191919))
                            .border(1.dp, Color(0xFF313131))
                            .clickable { alignMenuOpen = true }
                            .padding(horizontal = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(LumaLabIcons.AlignToTarget, "Align To", tint = LumaColors.AccentBlue, modifier = Modifier.size(18.dp))
                        Text(alignToLabel, color = Color.White, fontSize = 10.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        Text("▾", color = Color(0xFF94A3B8), fontSize = 10.sp)
                    }
                    DropdownMenu(
                        expanded = alignMenuOpen,
                        onDismissRequest = { alignMenuOpen = false },
                        modifier = Modifier.background(Color(0xFF1F1F1F))
                    ) {
                        listOf(0 to "Align to Canvas", 1 to "Align to Selection", 2 to "Align to Key Object").forEach { (m, lbl) ->
                            DropdownMenuItem(
                                text = { Text(lbl, color = Color.White, fontSize = 10.5.sp) },
                                onClick = { alignMenuOpen = false; onAlignToChange(m) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlignVectorTile(
    icon: ImageVector,
    desc: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .background(Color(0xFF181818))
            .border(1.dp, Color(0xFF383838))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun FormatIconBtn(
    icon: ImageVector,
    desc: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .background(if (active) LumaColors.StudioActive else LumaColors.SubtleBox)
            .border(1.dp, if (active) LumaColors.StudioActiveBorder else LumaColors.Divider)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun BlendingModesPanelContent(
    layer: CanvasLayer,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateLayer: (Boolean, (CanvasLayer) -> CanvasLayer) -> Unit
) {
    val categoryPairs = remember {
        BlendCategory.entries.map { cat ->
            cat to LayerBlendMode.entries.filter { it.category == cat }
        }.chunked(2)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PixelLabSlider(
            label = "Blend Opacity",
            value = layer.opacity * 100f,
            valueRange = 0f..100f,
            displayValue = "${(layer.opacity * 100).roundToInt()}%",
            nudgeStep = 2f,
            resetValue = 100f,
            onValueChangeFinished = onEndGesture
        ) { pct ->
            onBeginGesture()
            onUpdateLayer(false) { it.withCommon(opacity = pct / 100f) }
        }

        // 2-column grid of bordered category cards (3 rows total)
        categoryPairs.forEach { rowCards ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                rowCards.forEach { (category, modes) ->
                    val catColor = Color(category.accentColor)
                    val catIcon = LumaLabIcons.blendCategoryIcon(category)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(Color(0xFF141414), RoundedCornerShape(6.dp))
                            .border(1.dp, catColor.copy(alpha = 0.28f), RoundedCornerShape(6.dp))
                            .padding(6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(catIcon, null, tint = catColor, modifier = Modifier.size(12.dp))
                            Text(
                                text = category.label.uppercase(),
                                color = catColor,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        modes.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                pair.forEach { mode ->
                                    val active = layer.blendMode == mode
                                    val glowColor = if (active) catColor else Color(0xFF282828)
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(54.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(if (active) catColor.copy(alpha = 0.16f) else Color(0xFF1B1B1B))
                                            .border(
                                                width = if (active) 1.5.dp else 0.8.dp,
                                                color = glowColor,
                                                shape = RoundedCornerShape(5.dp)
                                            )
                                            .clickable {
                                                onUpdateLayer(false) { it.withCommon(blendMode = mode) }
                                            }
                                            .padding(horizontal = 3.dp, vertical = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = LumaLabIcons.blendModeIcon(mode),
                                            contentDescription = mode.label,
                                            tint = if (active) catColor else Color(0xFFE2E8F0),
                                            modifier = Modifier.size(29.dp)
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = mode.label.replace(" (Add)", ""),
                                            color = if (active) Color.White else Color(0xFFAEB6C2),
                                            fontSize = 9.sp,
                                            lineHeight = 9.5.sp,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1
                                        )
                                    }
                                }
                                if (pair.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PosArrowBtn(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = 52.dp, height = 44.dp)
            .background(LumaColors.SubtleBox)
            .border(1.dp, LumaColors.Divider)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun RelPosIconBtn(mode: Int, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .background(LumaColors.SubtleBox)
            .border(1.dp, LumaColors.Divider)
            .clickable(onClick = onClick)
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val barStroke = 2.dp.toPx()
            when (mode) {
                0 -> { // Align Left
                    drawLine(Color.White, Offset(w * 0.12f, h * 0.1f), Offset(w * 0.12f, h * 0.9f), barStroke)
                    drawRect(Color.White, Offset(w * 0.24f, h * 0.24f), Size(w * 0.62f, h * 0.2f))
                    drawRect(Color.White, Offset(w * 0.24f, h * 0.56f), Size(w * 0.42f, h * 0.2f))
                }
                1 -> { // Align Horizontal Center
                    drawLine(Color.White, Offset(w * 0.5f, h * 0.08f), Offset(w * 0.5f, h * 0.92f), barStroke)
                    drawRect(Color.White, Offset(w * 0.16f, h * 0.24f), Size(w * 0.68f, h * 0.2f))
                    drawRect(Color.White, Offset(w * 0.26f, h * 0.56f), Size(w * 0.48f, h * 0.2f))
                }
                2 -> { // Align Right
                    drawLine(Color.White, Offset(w * 0.88f, h * 0.1f), Offset(w * 0.88f, h * 0.9f), barStroke)
                    drawRect(Color.White, Offset(w * 0.14f, h * 0.24f), Size(w * 0.62f, h * 0.2f))
                    drawRect(Color.White, Offset(w * 0.34f, h * 0.56f), Size(w * 0.42f, h * 0.2f))
                }
                3 -> { // Align Top
                    drawLine(Color.White, Offset(w * 0.1f, h * 0.12f), Offset(w * 0.9f, h * 0.12f), barStroke)
                    drawRect(Color.White, Offset(w * 0.24f, h * 0.24f), Size(w * 0.2f, h * 0.62f))
                    drawRect(Color.White, Offset(w * 0.56f, h * 0.24f), Size(w * 0.2f, h * 0.42f))
                }
                4 -> { // Align Vertical Center
                    drawLine(Color.White, Offset(w * 0.08f, h * 0.5f), Offset(w * 0.92f, h * 0.5f), barStroke)
                    drawRect(Color.White, Offset(w * 0.24f, h * 0.16f), Size(w * 0.2f, h * 0.68f))
                    drawRect(Color.White, Offset(w * 0.56f, h * 0.26f), Size(w * 0.2f, h * 0.48f))
                }
                else -> { // Align Bottom
                    drawLine(Color.White, Offset(w * 0.1f, h * 0.88f), Offset(w * 0.9f, h * 0.88f), barStroke)
                    drawRect(Color.White, Offset(w * 0.24f, h * 0.14f), Size(w * 0.2f, h * 0.62f))
                    drawRect(Color.White, Offset(w * 0.56f, h * 0.34f), Size(w * 0.2f, h * 0.42f))
                }
            }
        }
    }
}

@Composable
private fun PixelLabLayer3DEditor(
    cfg: Layer3DConfig,
    renderEyedropperBitmap: () -> Bitmap?,
    buildEyedropperSources: () -> List<EyedropperSource>,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdate: (Layer3DConfig) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PixelLabToggleRow("Enabled :", cfg.enabled) { en ->
            onUpdate(cfg.copy(enabled = en, depth = if (en && cfg.depth < 1f) 16f else cfg.depth))
        }
        if (cfg.enabled) {
            Text("view type :", color = Color(0xFFCCCCCC), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(210.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .border(1.dp, Color(0xFF555555), RoundedCornerShape(4.dp))
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(if (!cfg.isOblique) Color(0xFF8E8E8E) else Color(0xFF0E0E0E))
                        .clickable { onUpdate(cfg.copy(isOblique = false)) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "perspective",
                        color = if (!cfg.isOblique) Color.White else Color(0xFF888888),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(Color(0xFF555555)))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(if (cfg.isOblique) Color(0xFF8E8E8E) else Color(0xFF0E0E0E))
                        .clickable { onUpdate(cfg.copy(isOblique = true)) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "oblique",
                        color = if (cfg.isOblique) Color.White else Color(0xFF888888),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Text("Depth", color = Color(0xFFE0CE60), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            PixelLabSlider("depth", cfg.depth, 0f..100f, "${cfg.depth.roundToInt()}", onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdate(cfg.copy(depth = it))
            }
            if (cfg.isOblique) {
                PixelLabSlider("oblique angle", cfg.obliqueAngle, 0f..360f, "${cfg.obliqueAngle.roundToInt()}°", onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdate(cfg.copy(obliqueAngle = it))
                }
            }
            PixelLabSlider("darken", cfg.darken, 0f..100f, "${cfg.darken.roundToInt()}%", onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdate(cfg.copy(darken = it))
            }
            Text("3D Color", color = Color(0xFFE0CE60), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PixelLabFlatButton("Auto", cfg.colorMode == 0, Modifier.weight(1f), icon = LumaLabIcons.SparkleFilter) {
                    onUpdate(cfg.copy(colorMode = 0))
                }
                PixelLabFlatButton("Color", cfg.colorMode == 1, Modifier.weight(1f), icon = LumaLabIcons.Palette) {
                    onUpdate(cfg.copy(colorMode = 1))
                }
                PixelLabFlatButton("Gradient", cfg.colorMode == 2, Modifier.weight(1f), icon = LumaLabIcons.GradientRamp) {
                    onUpdate(cfg.copy(colorMode = 2))
                }
            }
            if (cfg.colorMode == 1) {
                ColorSwatchStrip(
                    selectedColor = cfg.color,
                    onRequestEyedropperBitmap = renderEyedropperBitmap,
                    onRequestEyedropperSources = buildEyedropperSources
                ) { c -> onUpdate(cfg.copy(color = c)) }
            } else if (cfg.colorMode == 2) {
                ColorOrGradientSelector(
                    selectedColor = cfg.color,
                    selectedGradient = cfg.gradient,
                    onRequestEyedropperBitmap = renderEyedropperBitmap,
                    onRequestEyedropperSources = buildEyedropperSources,
                    onSelectSolid = { c -> onUpdate(cfg.copy(colorMode = 1, color = c, gradient = null)) },
                    onSelectGradient = { g -> onUpdate(cfg.copy(colorMode = 2, gradient = g)) }
                )
            }
            PixelLabSlider("x rotation", cfg.rotateX, -180f..180f, "${cfg.rotateX.roundToInt()}°", resetValue = 0f, onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdate(cfg.copy(rotateX = it))
            }
            PixelLabSlider("y rotation", cfg.rotateY, -180f..180f, "${cfg.rotateY.roundToInt()}°", resetValue = 0f, onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdate(cfg.copy(rotateY = it))
            }
            PixelLabSlider("z rotation", cfg.rotateZ, -180f..180f, "${cfg.rotateZ.roundToInt()}°", resetValue = 0f, onValueChangeFinished = onEndGesture) {
                onBeginGesture(); onUpdate(cfg.copy(rotateZ = it))
            }
            PixelLabToggleRow("Simulate Lighting", cfg.lightEnabled) { en ->
                onUpdate(cfg.copy(lightEnabled = en))
            }
            if (cfg.lightEnabled) {
                EmbossLightDial(cfg.lightAngle) { ang ->
                    onUpdate(cfg.copy(lightAngle = ang))
                }
                PixelLabSlider("intensity", cfg.lightIntensity, 0f..100f, "${cfg.lightIntensity.roundToInt()}%", onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdate(cfg.copy(lightIntensity = it))
                }
                PixelLabSlider("shadow", cfg.lightShadow, 0f..100f, "${cfg.lightShadow.roundToInt()}%", onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdate(cfg.copy(lightShadow = it))
                }
                PixelLabSlider("specular hardness", cfg.lightSpecular, 0f..100f, "${cfg.lightSpecular.roundToInt()}%", onValueChangeFinished = onEndGesture) {
                    onBeginGesture(); onUpdate(cfg.copy(lightSpecular = it))
                }
            }
        }
    }
}

@Composable
private fun EraseCtrlBox(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .background(LumaColors.SubtleBox)
            .border(1.dp, LumaColors.Divider)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun ImageToVectorDrawerContent(
    ui: LumaUiState,
    onUpdateParams: (VectorizeMode?, Int?, Float?, Boolean?, Float?, Boolean?, Float?, Boolean?, Boolean?, Float?) -> Unit,
    onApplyToCanvas: () -> Unit,
    onApplyAndEditNodes: () -> Unit,
    onSaveSvg: (ExportFormat) -> Unit
) {
    var saveFormat by remember { mutableStateOf(ExportFormat.SVG) }
    val isColorMode = ui.vectorizeMode == VectorizeMode.COLOR_VECTOR
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    if (isColorMode) LumaLabIcons.VecColorPalette else LumaLabIcons.VecLineArt,
                    null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    if (isColorMode) "Color Trace" else "Line / B&W Trace",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (ui.isVectorizing) {
                Text("Tracing paths...", color = Color(0xFFFBBF24), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            } else if (ui.vectorizePathCount > 0) {
                Text("${ui.vectorizePathCount} paths (live preview)", color = Color(0xFFE5E5E5), fontSize = 10.5.sp)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            VectorizeMode.entries.forEach { mode ->
                val icon = when (mode) {
                    VectorizeMode.COLOR_VECTOR -> LumaLabIcons.VecColorPalette
                    VectorizeMode.LOGO_BW -> LumaLabIcons.VecLogoBw
                    VectorizeMode.SILHOUETTE -> LumaLabIcons.ShapesTab
                    VectorizeMode.LINE_ART -> LumaLabIcons.VecLineArt
                }
                PixelLabFlatButton(mode.label, ui.vectorizeMode == mode, icon = icon) {
                    onUpdateParams(mode, null, null, null, null, null, null, null, null, null)
                }
            }
            PixelLabFlatButton("Sketch", false, icon = LumaLabIcons.VecLineArt) {
                onUpdateParams(VectorizeMode.LINE_ART, null, 35f, false, 108f, false, 20f, null, null, 75f)
            }
        }

        if (isColorMode) {
            // Quick Color Trace Presets (3 / 6 / 16 / High Fidelity 24 / Grayscale)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(3 to "3 Colors", 6 to "6 Colors", 16 to "16 Colors", 24 to "High Fidelity").forEach { (c, lbl) ->
                    PixelLabFlatButton(lbl, !ui.vectorizeGrayscale && ui.vectorizeColors == c) {
                        onUpdateParams(null, c, null, null, null, null, null, false, null, null)
                    }
                }
                PixelLabFlatButton("Grayscale", ui.vectorizeGrayscale) {
                    onUpdateParams(null, null, null, null, null, null, null, !ui.vectorizeGrayscale, null, null)
                }
            }
            PixelLabSlider(
                label = "Colors",
                value = ui.vectorizeColors.toFloat(),
                valueRange = 2f..32f,
                displayValue = "${ui.vectorizeColors}",
                nudgeStep = 1f,
                resetValue = 8f
            ) { v ->
                onUpdateParams(null, v.roundToInt(), null, null, null, null, null, null, null, null)
            }
        } else {
            PixelLabSlider(
                label = "Threshold",
                value = ui.vectorizeThreshold,
                valueRange = 0f..255f,
                displayValue = "${ui.vectorizeThreshold.roundToInt()}",
                nudgeStep = 5f,
                resetValue = 128f
            ) { v ->
                onUpdateParams(null, null, null, null, v, null, null, null, null, null)
            }
        }

        PixelLabSlider(
            label = "Smoothness",
            value = ui.vectorizeSmoothness,
            valueRange = 1f..100f,
            displayValue = "${ui.vectorizeSmoothness.roundToInt()}%",
            nudgeStep = 2f,
            resetValue = 45f
        ) { v ->
            onUpdateParams(null, null, v, null, null, null, null, null, null, null)
        }

        PixelLabSlider(
            label = "Corner Fidelity",
            value = ui.vectorizeCornerFidelity,
            valueRange = 0f..100f,
            displayValue = "${ui.vectorizeCornerFidelity.roundToInt()}%",
            nudgeStep = 5f,
            resetValue = 60f
        ) { v ->
            onUpdateParams(null, null, null, null, null, null, null, null, null, v)
        }

        PixelLabSlider(
            label = "Despeckle",
            value = ui.vectorizeDespeckle,
            valueRange = 0f..100f,
            displayValue = "${ui.vectorizeDespeckle.roundToInt()}%",
            nudgeStep = 5f,
            resetValue = 15f
        ) { v ->
            onUpdateParams(null, null, null, null, null, null, v, null, null, null)
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PixelLabFlatButton("Ignore White", ui.vectorizeRemoveBg) {
                onUpdateParams(null, null, null, !ui.vectorizeRemoveBg, null, null, null, null, null, null)
            }
            if (!isColorMode) {
                PixelLabFlatButton("Invert", ui.vectorizeInvert) {
                    onUpdateParams(null, null, null, null, null, !ui.vectorizeInvert, null, null, null, null)
                }
            } else {
                PixelLabFlatButton("Split to Color Group", ui.vectorizeSplitGroups) {
                    onUpdateParams(null, null, null, null, null, null, null, null, !ui.vectorizeSplitGroups, null)
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(ExportFormat.SVG, ExportFormat.EPS, ExportFormat.AI).forEach { fmt ->
                PixelLabFlatButton(
                    text = ".${fmt.label}",
                    active = saveFormat == fmt,
                    modifier = Modifier.weight(1f),
                    icon = LumaLabIcons.VectorPenNodes
                ) { saveFormat = fmt }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PixelLabFlatButton(
                text = "Apply Vector",
                active = true,
                modifier = Modifier.weight(1f),
                iconRes = R.drawable.pl_done,
                onClick = onApplyToCanvas
            )
            PixelLabFlatButton(
                text = "Edit Nodes",
                active = false,
                modifier = Modifier.weight(1f),
                icon = LumaLabIcons.VectorPenNodes,
                onClick = onApplyAndEditNodes
            )
            PixelLabFlatButton(
                text = ".${saveFormat.label}",
                active = false,
                modifier = Modifier.weight(0.65f),
                icon = LumaLabIcons.Save,
                onClick = { onSaveSvg(saveFormat) }
            )
        }
    }
}

@Composable
private fun GlobalFilterBrushBar(
    ui: LumaUiState,
    brushMaskEnabled: Boolean,
    onToggleFilterBrush: (Boolean) -> Unit,
    onUpdateFilterBrush: (Float?, Boolean?) -> Unit,
    onClearFilterBrush: (Boolean) -> Unit
) {
    val active = ui.filterBrushActive && brushMaskEnabled
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PixelLabFlatButton("Brush", active, iconRes = R.drawable.pl_controls_draw) {
            onToggleFilterBrush(true)
        }
        if (active) {
            PixelLabFlatButton("Paint", !ui.filterBrushEraser, iconRes = R.drawable.pl_controls_draw) {
                onUpdateFilterBrush(null, false)
            }
            PixelLabFlatButton("Erase", ui.filterBrushEraser, iconRes = R.drawable.pl_controls_eraser) {
                onUpdateFilterBrush(null, true)
            }
            PixelLabFlatButton("Clear", false, iconRes = R.drawable.pl_reset_24) {
                onClearFilterBrush(true)
            }
        }
    }
    if (active) {
        PixelLabSlider("Brush Size", ui.filterBrushSize, 8f..180f, "${ui.filterBrushSize.roundToInt()} px", nudgeStep = 4f) {
            onUpdateFilterBrush(it, null)
        }
    }
}

@Composable
private fun PhotoshopFilterDrawerContent(
    config: PhotoshopFilterConfig,
    isImageLayer: Boolean = false,
    brushActive: Boolean = false,
    brushSize: Float = 48f,
    brushEraser: Boolean = false,
    onToggleBrush: () -> Unit = {},
    onUpdateBrush: (Float?, Boolean?) -> Unit = { _, _ -> },
    onClearBrush: () -> Unit = {},
    onApplySmartMask: (LrMaskType, Boolean) -> Unit = { _, _ -> },
    onBeginGesture: () -> Unit = {},
    onEndGesture: () -> Unit = {},
    onUpdateConfig: (PhotoshopFilterConfig) -> Unit
) {
    var showFilterMaskMenu by remember { mutableStateOf(false) }
    var filterMaskInvert by remember { mutableStateOf(false) }
    val visibleCategories = remember { FilterCategory.entries.toList() }
    var selectedCategory by remember {
        mutableStateOf(
            if (config.material3d.enabled) FilterCategory.METAL_GLASS_3D
            else config.activeEditEntry()?.filterType?.category ?: FilterCategory.METAL_GLASS_3D
        )
    }
    val stack = config.resolvedStack()
    val activeEntry = config.activeEditEntry()

    val subFilters = remember(selectedCategory) {
        PhotoshopFilterType.entries.filter {
            it.category == selectedCategory &&
                it != PhotoshopFilterType.CHROMATIC_ABERRATION &&
                it != PhotoshopFilterType.MATERIAL_3D
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Header + Selective Filter Brush toggle + Reset button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(LumaLabIcons.SparkleFilter, null, tint = Color.White, modifier = Modifier.size(15.dp))
                Text(
                    text = if (config.material3d.enabled && selectedCategory == FilterCategory.METAL_GLASS_3D) {
                        "3D Material • ${config.material3d.material.label}"
                    } else {
                        activeEntry?.let { "${it.filterType.category.label} • ${it.filterType.label}" }
                            ?: "Photoshop Filter & 3D Studio"
                    },
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                PixelLabFlatButton("Mask", showFilterMaskMenu || config.brushMaskEnabled, icon = ProStudioIcons.MaskButtonIcon) {
                    showFilterMaskMenu = !showFilterMaskMenu
                }
                PixelLabFlatButton("Brush", brushActive, iconRes = R.drawable.pl_controls_draw) {
                    onToggleBrush()
                }
                if (config.isActive()) {
                    PixelLabFlatButton("Reset", false, iconRes = R.drawable.pl_reset_24) {
                        onUpdateConfig(PhotoshopFilterConfig())
                    }
                }
            }
        }

        // Active Multi-Effect Stack Bar (includes 3D Material chip + stacked filters)
        if (stack.isNotEmpty() || config.material3d.enabled) {
            val totalCount = stack.size + if (config.material3d.enabled) 1 else 0
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Active ($totalCount):", color = Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                if (config.material3d.enabled) {
                    val isEditingMat = selectedCategory == FilterCategory.METAL_GLASS_3D
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isEditingMat) Color(0xFF262626) else Color(0xFF181818))
                            .border(1.dp, if (isEditingMat) Color.White else Color(0xFF333333), RoundedCornerShape(6.dp))
                            .clickable { selectedCategory = FilterCategory.METAL_GLASS_3D }
                            .padding(horizontal = 7.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text("3D: ${config.material3d.material.label}", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "✕",
                            color = Color(0xFFE2E8F0),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                onUpdateConfig(config.withMaterial3D(null))
                            }
                        )
                    }
                }
                stack.forEach { entry ->
                    val isEditing = activeEntry?.filterType == entry.filterType
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isEditing) Color(0xFF262626) else Color(0xFF181818))
                            .border(1.dp, if (isEditing) Color.White else Color(0xFF333333), RoundedCornerShape(6.dp))
                            .clickable {
                                selectedCategory = entry.filterType.category
                                onUpdateConfig(config.selectForEditing(entry.filterType))
                            }
                            .padding(horizontal = 7.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(entry.filterType.label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "✕",
                            color = Color(0xFFE2E8F0),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                onUpdateConfig(config.toggleEffect(entry.filterType))
                            }
                        )
                    }
                }
            }
        }

        if (showFilterMaskMenu) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF1A1A1A))
                    .border(1.dp, Color(0xFF333333), RoundedCornerShape(6.dp))
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Add New Mask (Filter):", color = Color(0xFFD6DAE2), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        PixelLabFlatButton(if (filterMaskInvert) "Inverted" else "Invert", filterMaskInvert, icon = LumaLabIcons.InvertIcon) {
                            filterMaskInvert = !filterMaskInvert
                        }
                        if (config.brushMaskEnabled) {
                            PixelLabFlatButton("Clear", false, iconRes = R.drawable.pl_reset_24) {
                                onClearBrush()
                                onUpdateConfig(config.copy(brushMaskEnabled = false, brushMaskPath = null))
                                showFilterMaskMenu = false
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        LrMaskType.SELECT_SUBJECT to ProStudioIcons.SelectSubject,
                        LrMaskType.SELECT_SKY to ProStudioIcons.SelectSky,
                        LrMaskType.BRUSH to ProStudioIcons.MaskBrush,
                        LrMaskType.LINEAR_GRADIENT to ProStudioIcons.LinearGradient,
                        LrMaskType.RADIAL_GRADIENT to ProStudioIcons.RadialGradient,
                        LrMaskType.COLOR_RANGE to ProStudioIcons.ColorRange,
                        LrMaskType.LUMINANCE_RANGE to ProStudioIcons.LuminanceRange,
                        LrMaskType.DEPTH_RANGE to ProStudioIcons.DepthRange
                    ).forEach { (mType, mIcon) ->
                        PixelLabFlatButton(mType.label, false, icon = mIcon) {
                            if (mType == LrMaskType.BRUSH) {
                                showFilterMaskMenu = false
                                if (!brushActive) onToggleBrush()
                            } else {
                                onApplySmartMask(mType, filterMaskInvert)
                                showFilterMaskMenu = false
                            }
                        }
                    }
                }
            }
        }

        if (brushActive) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PixelLabFlatButton("Paint Filter", !brushEraser, iconRes = R.drawable.pl_controls_draw) {
                    onUpdateBrush(null, false)
                }
                PixelLabFlatButton("Eraser", brushEraser, iconRes = R.drawable.pl_controls_eraser) {
                    onUpdateBrush(null, true)
                }
                PixelLabFlatButton("Clear Brush", false, iconRes = R.drawable.pl_reset_24) {
                    onClearBrush()
                }
            }
            PixelLabSlider("Brush Size", brushSize, 8f..180f, "${brushSize.roundToInt()} px", nudgeStep = 4f) {
                onUpdateBrush(it, null)
            }
        }

        // Level 1: Pure-Black Filter Categories
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            visibleCategories.forEach { cat ->
                val activeCat = selectedCategory == cat
                val hasActiveChild = (cat == FilterCategory.METAL_GLASS_3D && config.material3d.enabled) ||
                    stack.any { it.filterType.category == cat }
                PixelLabFlatButton(
                    text = cat.label,
                    active = activeCat || hasActiveChild,
                    icon = LumaLabIcons.filterCategoryIcon(cat)
                ) {
                    selectedCategory = cat
                }
            }
        }

        // Level 2: When 3D Materials is selected, show Visual 71-Material Studio Browser + Sliders; otherwise classic strip
        if (selectedCategory == FilterCategory.METAL_GLASS_3D) {
            Material3DStudioSection(
                matConfig = config.material3d,
                isImageLayer = isImageLayer,
                onSelectMaterial = { mat ->
                    LumaAnalytics.trackEvent("use_3d_material", mat?.label ?: "none")
                    onBeginGesture()
                    onUpdateConfig(config.withMaterial3D(mat))
                    onEndGesture()
                },
                onBeginGesture = onBeginGesture,
                onEndGesture = onEndGesture,
                onUpdateMaterialConfig = { nextMat -> onUpdateConfig(config.copy(material3d = nextMat)) }
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                subFilters.forEach { fType ->
                    val active = config.isEffectActive(fType)
                    PixelLabFlatButton(
                        text = fType.label,
                        active = active,
                        icon = LumaLabIcons.filterTypeIcon(fType)
                    ) {
                        onUpdateConfig(config.toggleEffect(fType))
                    }
                }
            }
        }

        // Live Parameter Sliders for currently edited effect in the stack (skip duplicate controls when browsing 3D Materials)
        val activeFilter = activeEntry?.filterType
        if (activeEntry != null && activeFilter != null && selectedCategory != FilterCategory.METAL_GLASS_3D) {
            if (activeFilter.category == FilterCategory.LIQUIFY) {
                Text(
                    text = "Drag directly on the canvas to warp (${activeFilter.label}). Ops: ${config.liquifyOps.size}",
                    color = Color(0xFFE5E5E5),
                    fontSize = 11.sp
                )
            }
            if (activeFilter == PhotoshopFilterType.RADIAL_BLUR) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PixelLabFlatButton("Spin", !activeEntry.radialZoom, icon = LumaLabIcons.Rotate) {
                        onUpdateConfig(config.updateActiveEntry { it.copy(radialZoom = false) })
                    }
                    PixelLabFlatButton("Zoom", activeEntry.radialZoom, icon = LumaLabIcons.Zoom) {
                        onUpdateConfig(config.updateActiveEntry { it.copy(radialZoom = true) })
                    }
                }
            }
            if (activeFilter.category == FilterCategory.GLASS_LIQUID) {
                val isBeveled = activeFilter == PhotoshopFilterType.BEVELED_GLASS_CARD
                val isRibbed = activeFilter == PhotoshopFilterType.RIBBED_FLUTED_GLASS
                PixelLabSlider(
                    if (isRibbed) "Refraction Shift" else "Refraction",
                    activeEntry.param1, 0f..100f, "${activeEntry.param1.roundToInt()}%", resetValue = activeFilter.defaultP1
                ) { v ->
                    onUpdateConfig(config.updateActiveEntry { it.copy(param1 = v) })
                }
                PixelLabSlider(
                    "Frost Blur",
                    activeEntry.param2, 0f..100f, "${activeEntry.param2.roundToInt()} px", resetValue = activeFilter.defaultP2
                ) { v ->
                    onUpdateConfig(config.updateActiveEntry { it.copy(param2 = v) })
                }
                PixelLabSlider(
                    when {
                        isBeveled -> "Bevel Rim"
                        isRibbed -> "Edge Highlight"
                        else -> "Specular Gloss"
                    },
                    activeEntry.param3, 0f..100f, "${activeEntry.param3.roundToInt()}%", resetValue = 55f
                ) { v ->
                    onUpdateConfig(config.updateActiveEntry { it.copy(param3 = v) })
                }
                PixelLabSlider(
                    if (isBeveled) "Prism Glow" else "Dispersion (Prism)",
                    activeEntry.param4, 0f..100f, "${activeEntry.param4.roundToInt()}%", resetValue = 25f
                ) { v ->
                    onUpdateConfig(config.updateActiveEntry { it.copy(param4 = v) })
                }
                GlassTintSwatchRow(activeEntry.tintColor) { c ->
                    onUpdateConfig(config.updateActiveEntry { it.copy(tintColor = c) })
                }
                PixelLabSlider("Tint / Opacity", activeEntry.tintOpacity, 0f..100f, "${activeEntry.tintOpacity.roundToInt()}%", resetValue = 16f) { v ->
                    onUpdateConfig(config.updateActiveEntry { it.copy(tintOpacity = v) })
                }
                PixelLabSlider(
                    when {
                        isRibbed -> "Slat Width"
                        isBeveled -> "Corner / Scale"
                        else -> "Scale / Edge"
                    },
                    activeEntry.scaleVal, 1f..100f, "${activeEntry.scaleVal.roundToInt()}", resetValue = 36f
                ) { v ->
                    onUpdateConfig(config.updateActiveEntry { it.copy(scaleVal = v) })
                }
                PixelLabSlider("Angle", activeEntry.angleDeg, 0f..360f, "${activeEntry.angleDeg.roundToInt()}°", nudgeStep = 5f, resetValue = 0f) { v ->
                    onUpdateConfig(config.updateActiveEntry { it.copy(angleDeg = v) })
                }
            } else if (activeFilter.category == FilterCategory.METAL_GLASS_3D) {
                val isGlass3d = activeFilter.name.startsWith("GLASS_3D_")
                PixelLabSlider(
                    "Depth / Bevel",
                    activeEntry.param1, 0f..100f, "${activeEntry.param1.roundToInt()}%", resetValue = activeFilter.defaultP1
                ) { v ->
                    onUpdateConfig(config.updateActiveEntry { it.copy(param1 = v) })
                }
                PixelLabSlider(
                    "Shine / Gloss",
                    activeEntry.param2, 0f..100f, "${activeEntry.param2.roundToInt()}%", resetValue = activeFilter.defaultP2
                ) { v ->
                    onUpdateConfig(config.updateActiveEntry { it.copy(param2 = v) })
                }
                PixelLabSlider(
                    "Reflection Contrast",
                    activeEntry.param3, 0f..100f, "${activeEntry.param3.roundToInt()}%", resetValue = 68f
                ) { v ->
                    onUpdateConfig(config.updateActiveEntry { it.copy(param3 = v) })
                }
                PixelLabSlider(
                    if (isGlass3d) "Dispersion / Prism" else "Surface / Tint",
                    activeEntry.param4, 0f..100f, "${activeEntry.param4.roundToInt()}%", resetValue = if (activeFilter == PhotoshopFilterType.GLASS_3D_HOLO_PRISM) 75f else 32f
                ) { v ->
                    onUpdateConfig(config.updateActiveEntry { it.copy(param4 = v) })
                }
                PixelLabSlider(
                    "Light Angle",
                    activeEntry.angleDeg, 0f..360f, "${activeEntry.angleDeg.roundToInt()}°", nudgeStep = 5f, resetValue = 45f
                ) { v ->
                    onUpdateConfig(config.updateActiveEntry { it.copy(angleDeg = v) })
                }
                if (isGlass3d) {
                    GlassTintSwatchRow(activeEntry.tintColor) { c ->
                        onUpdateConfig(config.updateActiveEntry { it.copy(tintColor = c) })
                    }
                    PixelLabSlider(
                        "Tint / Opacity",
                        activeEntry.tintOpacity, 0f..100f, "${activeEntry.tintOpacity.roundToInt()}%", resetValue = 28f
                    ) { v ->
                        onUpdateConfig(config.updateActiveEntry { it.copy(tintOpacity = v) })
                    }
                }
            } else {
                activeFilter.param1Label?.let { lbl ->
                    val unit1 = when {
                        activeFilter == PhotoshopFilterType.IRIS_BLUR || activeFilter == PhotoshopFilterType.TILT_SHIFT -> " px"
                        lbl.contains("Radius", true) || lbl.contains("Distance", true) || lbl.contains("Shift", true) || lbl.contains("Cell", true) || lbl.contains("Dot", true) || lbl.contains("Block", true) -> " px"
                        lbl.contains("Angle", true) -> "°"
                        else -> "%"
                    }
                    PixelLabSlider(
                        label = lbl,
                        value = activeEntry.param1,
                        valueRange = 0f..100f,
                        displayValue = "${activeEntry.param1.roundToInt()}$unit1",
                        nudgeStep = 2f,
                        resetValue = activeFilter.defaultP1
                    ) { v ->
                        onUpdateConfig(config.updateActiveEntry { it.copy(param1 = v) })
                    }
                }
                activeFilter.param2Label?.let { lbl ->
                    if (activeFilter == PhotoshopFilterType.MOTION_BLUR || activeFilter == PhotoshopFilterType.CHROMATIC_ABERRATION) {
                        PixelLabSlider(
                            label = "Angle",
                            value = activeEntry.angleDeg,
                            valueRange = 0f..360f,
                            displayValue = "${activeEntry.angleDeg.roundToInt()}°",
                            nudgeStep = 5f,
                            resetValue = activeFilter.defaultP2 * 3.6f
                        ) { v ->
                            onUpdateConfig(config.updateActiveEntry { it.copy(angleDeg = v, param2 = (v / 3.6f)) })
                        }
                    } else if (activeFilter == PhotoshopFilterType.EMBOSS_FILTER) {
                        val embDeg = (activeEntry.param2 * 3.6f).coerceIn(0f, 360f)
                        PixelLabSlider(
                            label = "Angle",
                            value = embDeg,
                            valueRange = 0f..360f,
                            displayValue = "${embDeg.roundToInt()}°",
                            nudgeStep = 5f,
                            resetValue = activeFilter.defaultP2 * 3.6f
                        ) { v ->
                            onUpdateConfig(config.updateActiveEntry { it.copy(param2 = (v / 3.6f).coerceIn(0f, 100f)) })
                        }
                    } else {
                        val unit2 = when {
                            activeFilter == PhotoshopFilterType.IRIS_BLUR -> "%"
                            lbl.contains("Radius", true) || lbl.contains("Size", true) || lbl.contains("Frost", true) -> " px"
                            lbl.contains("Angle", true) -> "°"
                            else -> "%"
                        }
                        PixelLabSlider(
                            label = lbl,
                            value = activeEntry.param2,
                            valueRange = 0f..100f,
                            displayValue = "${activeEntry.param2.roundToInt()}$unit2",
                            nudgeStep = 2f,
                            resetValue = activeFilter.defaultP2
                        ) { v ->
                            onUpdateConfig(config.updateActiveEntry { it.copy(param2 = v) })
                        }
                    }
                }
                if (activeFilter == PhotoshopFilterType.RADIAL_BLUR) {
                    PixelLabSlider(
                        label = "Center Y",
                        value = activeEntry.param3,
                        valueRange = 0f..100f,
                        displayValue = "${activeEntry.param3.roundToInt()}%",
                        nudgeStep = 2f,
                        resetValue = 50f
                    ) { v ->
                        onUpdateConfig(config.updateActiveEntry { it.copy(param3 = v) })
                    }
                }
                if (activeFilter.category == FilterCategory.BLUR || activeFilter.category == FilterCategory.BLUR_GALLERY) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Focus:", color = Color(0xFFB5A98A), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        listOf(0 to "None", 1 to "Rect Strip", 2 to "Circle", 3 to "Invert").forEach { (m, lbl) ->
                            PixelLabFlatButton(lbl, activeEntry.focusWindowMode == m) {
                                onUpdateConfig(config.updateActiveEntry { it.copy(focusWindowMode = m) })
                            }
                        }
                    }
                    if (activeEntry.focusWindowMode != 0) {
                        PixelLabSlider("Window Feather", activeEntry.focusWindowFeather, 0f..100f, "${activeEntry.focusWindowFeather.roundToInt()}%", resetValue = 18f) { v ->
                            onUpdateConfig(config.updateActiveEntry { it.copy(focusWindowFeather = v) })
                        }
                        PixelLabSlider("Window X", activeEntry.focusWindowX * 100f, 0f..100f, "${(activeEntry.focusWindowX * 100f).roundToInt()}%", resetValue = 50f) { v ->
                            onUpdateConfig(config.updateActiveEntry { it.copy(focusWindowX = (v / 100f).coerceIn(0f, 1f)) })
                        }
                        PixelLabSlider("Window Y", activeEntry.focusWindowY * 100f, 0f..100f, "${(activeEntry.focusWindowY * 100f).roundToInt()}%", resetValue = 42f) { v ->
                            onUpdateConfig(config.updateActiveEntry { it.copy(focusWindowY = (v / 100f).coerceIn(0f, 1f)) })
                        }
                        PixelLabSlider("Window Width", activeEntry.focusWindowW * 100f, 8f..100f, "${(activeEntry.focusWindowW * 100f).roundToInt()}%", resetValue = 72f) { v ->
                            onUpdateConfig(config.updateActiveEntry { it.copy(focusWindowW = (v / 100f).coerceIn(0.08f, 1f)) })
                        }
                        PixelLabSlider("Window Height", activeEntry.focusWindowH * 100f, 8f..100f, "${(activeEntry.focusWindowH * 100f).roundToInt()}%", resetValue = 24f) { v ->
                            onUpdateConfig(config.updateActiveEntry { it.copy(focusWindowH = (v / 100f).coerceIn(0.08f, 1f)) })
                        }
                    }
                }
            }
        }
    }
}

private val GlassTintPresets = listOf(
    0xFFFFFFFF.toInt() to "Clear",
    0xFF38BDF8.toInt() to "Ice",
    0xFF2680EB.toInt() to "Cobalt",
    0xFF34D399.toInt() to "Mint",
    0xFFFBBF24.toInt() to "Amber",
    0xFFF472B6.toInt() to "Rose",
    0xFF1E293B.toInt() to "Smoke"
)

private val MaterialSwatchGradients: Map<Material3DType, Pair<Brush, Color>> by lazy {
    fun grad(vararg hex: Int): Brush = Brush.linearGradient(hex.map { Color(it.toInt() or 0xFF000000.toInt()) })
    mapOf(
        Material3DType.GOLD_24K to (grad(0xFFE37E, 0xD49B27, 0xFFF6C4, 0x8A5A12) to Color(0xFF6E4909)),
        Material3DType.GOLD_GLITTER to (grad(0xFFF7CE, 0xFFD966, 0xD29622, 0xFFE37E) to Color(0xFF6E4909)),
        Material3DType.GOLD_ROYAL_BEVEL to (grad(0xFFFFFF, 0xF6C958, 0xDFAA34, 0x6D450B) to Color(0xFF4A2B04)),
        Material3DType.GOLD_MOLTEN to (grad(0xFFF9D8, 0xFFBB33, 0xE6971C, 0xB86E10) to Color(0xFF6A3A06)),
        Material3DType.ROSE_GOLD to (grad(0xFFF0EC, 0xE8A095, 0xC9766D, 0x9E5754) to Color(0xFF7A3D3B)),
        Material3DType.ANTIQUE_BRASS to (grad(0xE6D399, 0xB89A50, 0x6B5627, 0xC6A75B) to Color(0xFF4A3C19)),
        Material3DType.CHROME_MIRROR to (grad(0xFFFFFF, 0xB8CBE0, 0x4E617A, 0xDFEAF6) to Color(0xFF2B3647)),
        Material3DType.SILVER_BRUSHED to (grad(0xF4F7FA, 0xD2D8DF, 0x7A838E, 0x929AA4) to Color(0xFF333B44)),
        Material3DType.LIQUID_MERCURY to (grad(0xF8FBFF, 0x7C8A9E, 0xDCE6F2, 0x2E3744) to Color(0xFF1E2530)),
        Material3DType.DARK_TITANIUM to (grad(0xC6CFD9, 0x747E8C, 0x363C46, 0x8A94A3) to Color(0xFF111317)),
        Material3DType.ENGRAVED_SILVER to (grad(0xF2F4F7, 0xB9BFC8, 0x5A5F68, 0xC8CDD5) to Color(0xFF1E2024)),
        Material3DType.PIANO_BLACK_3D to (grad(0xE5E9F0, 0x272A33, 0x121318, 0x0A0B0F) to Color(0xFF000000)),
        Material3DType.COPPER_BRONZE to (grad(0xFFB899, 0xCE6A43, 0x7B351C, 0xDB7B52) to Color(0xFF5B2311)),
        Material3DType.ESPORTS_RED_CHROME to (grad(0xFFE4E6, 0xF43F5E, 0x8F0B1A, 0xE11D38) to Color(0xFF7A0918)),
        Material3DType.ESPORTS_BLUE_CHROME to (grad(0xE0F2FE, 0x38BDF8, 0x0D47A1, 0x2563EB) to Color(0xFF0B2C6E)),
        Material3DType.PORCELAIN_GOLD_RIM to (grad(0xFFFFFF, 0xF1F5F9, 0xFFE37E, 0xD49B27) to Color(0xFF949CA6)),
        Material3DType.WOOD_NATURAL_OAK to (grad(0xDDA36A, 0xB57941, 0x84522A, 0xC98D54) to Color(0xFF5C3A1E)),
        Material3DType.WOOD_DARK_WALNUT to (grad(0x8D5A3B, 0x623A23, 0x2E1A0E, 0x73452A) to Color(0xFF2F1B0E)),
        Material3DType.WOOD_AGED_BARK to (grad(0x785B45, 0x543E2D, 0x34261B, 0x6A4E39) to Color(0xFF2F1B0E)),
        Material3DType.WOOD_POLISHED_MAHOGANY to (grad(0xB8432E, 0x87291B, 0x4A1810, 0x9C3524) to Color(0xFF4A1810)),
        Material3DType.WOOD_CHARRED to (grad(0x524A48, 0x262222, 0xFF6B2B, 0x161414) to Color(0xFF161414)),
        Material3DType.WOOD_BAMBOO to (grad(0xE4D078, 0xC6B060, 0x8A7638, 0xD8C26E) to Color(0xFF5C3A1E)),
        Material3DType.LEAF_TROPICAL_GREEN to (grad(0x6EE77B, 0x22C55E, 0x15803D, 0x4ADE80) to Color(0xFF164A21)),
        Material3DType.MOSS_FOREST_STONE to (grad(0x84CC16, 0x4D7C0F, 0x3F6212, 0x65A30D) to Color(0xFF283629)),
        Material3DType.GRASS_TURF to (grad(0x4ADE80, 0x16A34A, 0x14532D, 0x22C55E) to Color(0xFF164A21)),
        Material3DType.FLORAL_PETAL to (grad(0xFBCFE8, 0xF472B6, 0xDB2777, 0xF9A8D4) to Color(0xFF8F244D)),
        Material3DType.HONEY_AMBER to (grad(0xFDE047, 0xF59E0B, 0xB45309, 0xFBBF24) to Color(0xFF9C5506)),
        Material3DType.GLOSSY_BERRY_FRUIT to (grad(0xFB7185, 0xE11D48, 0x881337, 0xF43F5E) to Color(0xFF630D24)),
        Material3DType.STONE_GRANITE to (grad(0xCBD5E1, 0x94A3B8, 0x475569, 0x64748B) to Color(0xFF333840)),
        Material3DType.STONE_CLIFF_CARVED to (grad(0xA8A29E, 0x78716C, 0x44403C, 0x57534E) to Color(0xFF333840)),
        Material3DType.MARBLE_WHITE_CARRARA to (grad(0xFFFFFF, 0xF1F5F9, 0xCBD5E1, 0xE2E8F0) to Color(0xFF949CA6)),
        Material3DType.MARBLE_BLACK_GOLD to (grad(0x334155, 0x0F172A, 0xFBBF24, 0x1E293B) to Color(0xFF101318)),
        Material3DType.ANCIENT_SANDSTONE to (grad(0xFDE68A, 0xD9A066, 0x9A6B3B, 0xC28B54) to Color(0xFF7C482B)),
        Material3DType.MOSSY_RUINS_GLOW to (grad(0x5EEAD4, 0x2DD4BF, 0x3F6212, 0x14B8A6) to Color(0xFF283629)),
        Material3DType.GOLD_VEIN_ROCK to (grad(0xFCD34D, 0x334155, 0x1E293B, 0xF59E0B) to Color(0xFF101318)),
        Material3DType.VOLCANIC_MAGMA_LAVA to (grad(0xFDE047, 0xF97316, 0x991B1B, 0x27272A) to Color(0xFFB8320A)),
        Material3DType.BLAZING_FLAME to (grad(0xFEF08A, 0xFB923C, 0xEF4444, 0xF59E0B) to Color(0xFFB8320A)),
        Material3DType.SCORCHED_IRON_EMBERS to (grad(0xFB923C, 0x451A03, 0xDC2626, 0x27272A) to Color(0xFFB8320A)),
        Material3DType.RUSTED_METAL_BLOCK to (grad(0xEA580C, 0x9A3412, 0x57534E, 0xC2410C) to Color(0xFF4E2514)),
        Material3DType.NEON_MAGMA to (grad(0xF472B6, 0xE879F9, 0x9333EA, 0x2E1065) to Color(0xFFB0179E)),
        Material3DType.GLASS_3D_CLEAR to (grad(0xFFFFFF, 0xBAE6FD, 0xE0F2FE, 0x7DD3FC) to Color(0xFF334155)),
        Material3DType.GLASS_3D_PRISM to (grad(0xF9A8D4, 0x93C5FD, 0x86EFAC, 0xFDE047) to Color(0xFF4338CA)),
        Material3DType.WATER_SPLASH_LIQUID to (grad(0xE0F2FE, 0x38BDF8, 0x0284C7, 0x7DD3FC) to Color(0xFF0369A1)),
        Material3DType.ICE_FROSTED_GLACIER to (grad(0xF8FAFC, 0xBAE6FD, 0x67E8F9, 0xE0F2FE) to Color(0xFF0E7490)),
        Material3DType.CRYSTAL_AMETHYST_PURPLE to (grad(0xF3E8FF, 0xC084FC, 0x7E22CE, 0xA855F7) to Color(0xFF5B21B6)),
        Material3DType.GEM_DIAMOND_FACET to (grad(0xFFFFFF, 0xE0F2FE, 0x93C5FD, 0xF8FAFC) to Color(0xFF3B82F6)),
        Material3DType.GEM_EMERALD to (grad(0xD1FAE5, 0x34D399, 0x059669, 0x10B981) to Color(0xFF065F46)),
        Material3DType.GEM_RUBY to (grad(0xFFE4E6, 0xFB7185, 0xBE123C, 0xF43F5E) to Color(0xFF881337)),
        Material3DType.GLASS_3D_TINTED to (grad(0xBAE6FD, 0x60A5FA, 0x3B82F6, 0x93C5FD) to Color(0xFF1D4ED8)),
        Material3DType.BALLOON_FOIL_PINK to (grad(0xFCE7F3, 0xF472B6, 0xDB2777, 0xF9A8D4) to Color(0xFFAD1457)),
        Material3DType.BALLOON_PASTEL_BUBBLE to (grad(0xE0F2FE, 0xC7D2FE, 0x93C5FD, 0xA5F3FC) to Color(0xFF6793C4)),
        Material3DType.JELLY_GLOSSY_3D to (grad(0xFED7AA, 0xFB923C, 0xEA580C, 0xFDBA74) to Color(0xFFC23B0A)),
        Material3DType.SOFT_3D_CLAY to (grad(0xFECACA, 0xFCA5A5, 0xEA8C6A, 0xF87171) to Color(0xFFD16B4A)),
        Material3DType.CARTOON_COMIC_3D to (grad(0xFEF08A, 0xFACC15, 0xF59E0B, 0xFDE047) to Color(0xFF12151C)),
        Material3DType.GLOSSY_GREEN_BUBBLE to (grad(0xDCFCE7, 0x4ADE80, 0x16A34A, 0x86EFAC) to Color(0xFF2F9E18)),
        Material3DType.FLUFFY_SKY_CLOUD to (grad(0xFFFFFF, 0xF1F5F9, 0xDBEAFE, 0xE2E8F0) to Color(0xFFB6CFE8)),
        Material3DType.PLUSH_PURPLE_FUR to (grad(0xDDD6FE, 0xA855F7, 0x6B21A8, 0x9333EA) to Color(0xFF4C1D95)),
        Material3DType.VELVET_SUEDE to (grad(0xF43F5E, 0x9F1239, 0x4C0519, 0xBE123C) to Color(0xFF4A0E22)),
        Material3DType.STITCHED_LEATHER to (grad(0xD97706, 0x92400E, 0x451A03, 0xB45309) to Color(0xFF422514)),
        Material3DType.DENIM_WOVEN to (grad(0x93C5FD, 0x3B82F6, 0x1E3A8A, 0x2563EB) to Color(0xFF1B3154)),
        Material3DType.KNITTED_WOOL to (grad(0xFDBA74, 0xEA580C, 0x9A3412, 0xF97316) to Color(0xFF7C2D12)),
        Material3DType.NEON_CHROME_PINK_CYAN to (grad(0xF472B6, 0xFFFFFF, 0x22D3EE, 0xEC4899) to Color(0xFF9D174D)),
        Material3DType.TECH_BLUE_METALLIC to (grad(0xBAE6FD, 0x3B82F6, 0x1E3A8A, 0x60A5FA) to Color(0xFF0B2C6E)),
        Material3DType.CARBON_FIBER_3D to (grad(0x94A3B8, 0x334155, 0x0F172A, 0x475569) to Color(0xFF101318)),
        Material3DType.HOLOGRAPHIC_FOIL to (grad(0xF472B6, 0xFDE047, 0x34D399, 0x60A5FA) to Color(0xFF4338CA)),
        Material3DType.OBSIDIAN_GOLD_RIM to (grad(0xFCD34D, 0x1E293B, 0x0F172A, 0xF59E0B) to Color(0xFF101318)),
        Material3DType.ACID_TOXIC_GLOW to (grad(0xD9F99D, 0x84CC16, 0x3F6212, 0xA3E635) to Color(0xFF2F9E18)),
        Material3DType.MATTE_WHITE_EMBOSS to (grad(0xFFFFFF, 0xF8FAFC, 0xE2E8F0, 0xF1F5F9) to Color(0xFF949CA6)),
        Material3DType.BRUTALIST_CONCRETE to (grad(0xCBD5E1, 0x94A3B8, 0x64748B, 0x475569) to Color(0xFF333840)),
        Material3DType.TERRACOTTA_BRICK to (grad(0xFDBA74, 0xC2410C, 0x7C2D12, 0xEA580C) to Color(0xFF7C482B)),
        Material3DType.CHALK_PASTEL_MATTE to (grad(0xF5D0FE, 0xE9D5FF, 0xC4B5FD, 0xDDD6FE) to Color(0xFF6793C4))
    )
}

private val DefaultMaterialSwatch = Brush.linearGradient(listOf(Color(0xFFE2E8F0), Color(0xFF94A3B8))) to Color(0xFF1E293B)

@Composable
private fun Material3DSwatchCard(
    material: Material3DType,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val swatchRev by MetalGlass3DEngine.swatchRevision.collectAsState()
    val cachedThumb = remember(material, swatchRev) {
        MetalGlass3DEngine.getOrRequestSwatchThumb(material)
    }
    val (textBrush, shadowCol) = MaterialSwatchGradients[material] ?: DefaultMaterialSwatch
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Color(0xFF262626) else Color(0xFF181A20))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) Color.White else Color(0xFF2D313C),
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF0E1015)),
            contentAlignment = Alignment.Center
        ) {
            if (cachedThumb != null) {
                Image(
                    bitmap = cachedThumb,
                    contentDescription = material.label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(3.dp)
                )
            } else {
                Text(
                    text = "Aa",
                    style = TextStyle(
                        brush = textBrush,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        shadow = androidx.compose.ui.graphics.Shadow(
                            color = shadowCol,
                            offset = Offset(2f, 3f),
                            blurRadius = 3f
                        )
                    )
                )
            }
        }
        Text(
            text = material.label,
            color = if (selected) Color.White else Color(0xFFCBD5E1),
            fontSize = 9.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun Material3DBrowserDialog(
    selectedMaterial: Material3DType?,
    onSelect: (Material3DType?) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedCat by remember { mutableStateOf<Material3DCategory?>(selectedMaterial?.category) }
    var query by remember { mutableStateOf("") }

    val filtered = remember(selectedCat, query) {
        val q = query.trim().lowercase(Locale.US)
        Material3DType.entries.filter { m ->
            (selectedCat == null || m.category == selectedCat) &&
                (q.isEmpty() || m.label.lowercase(Locale.US).contains(q) || m.category.label.lowercase(Locale.US).contains(q))
        }
    }

    RootFullScreenOverlay(
        onBack = onDismiss,
        confirmOnBack = true,
        confirmTitle = "Close 3D Material Studio?",
        confirmMessage = "Return to the editor dock?"
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF141519))
                    .border(1.dp, Color(0xFF2D313B), RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("3D Material & Texture Studio", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("${filtered.size} Procedural 3D Materials (Text • Shapes • Images)", color = Color(0xFF94A3B8), fontSize = 11.sp)
                    }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (selectedMaterial != null) {
                        PixelLabFlatButton("Off", false, iconRes = R.drawable.pl_reset_24) {
                            onSelect(null)
                            onDismiss()
                        }
                    }
                    PixelLabFlatButton("Done", true) { onDismiss() }
                }
            }

            // Search input
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF1E2028))
                    .border(1.dp, Color(0xFF333744), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(LumaLabIcons.SparkleFilter, null, tint = Color.White, modifier = Modifier.size(15.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text("Search 70+ 3D materials (gold, wood, leaf, lava, balloon, cloud, fur...)", color = Color(0xFF64748B), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 12.5.sp),
                        cursorBrush = SolidColor(Color.White),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    Text(
                        "✕",
                        color = Color(0xFF94A3B8),
                        fontSize = 13.sp,
                        modifier = Modifier.clickable { query = "" }
                    )
                }
            }

            // Category Pills
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PixelLabFlatButton("All (${Material3DType.entries.size})", selectedCat == null) { selectedCat = null }
                Material3DCategory.entries.forEach { cat ->
                    PixelLabFlatButton(cat.label, selectedCat == cat) { selectedCat = cat }
                }
            }

            // 3-Column Visual Preview Grid
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.name }, contentType = { "mat3d_grid" }) { mat ->
                    Material3DSwatchCard(
                        material = mat,
                        selected = selectedMaterial == mat,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            onSelect(if (selectedMaterial == mat) null else mat)
                        }
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun Material3DStudioSection(
    matConfig: Material3DConfig,
    isImageLayer: Boolean,
    onSelectMaterial: (Material3DType?) -> Unit,
    onBeginGesture: () -> Unit = {},
    onEndGesture: () -> Unit = {},
    onUpdateMaterialConfig: (Material3DConfig) -> Unit
) {
    var selectedCat by remember { mutableStateOf<Material3DCategory?>(if (matConfig.enabled) matConfig.material.category else null) }
    var searchQuery by remember { mutableStateOf("") }
    var showFullGrid by remember { mutableStateOf(false) }

    val materials = remember(selectedCat, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.US)
        Material3DType.entries.filter { m ->
            (selectedCat == null || m.category == selectedCat) &&
                (q.isEmpty() || m.label.lowercase(Locale.US).contains(q) || m.category.label.lowercase(Locale.US).contains(q))
        }
    }

    if (showFullGrid) {
        Material3DBrowserDialog(
            selectedMaterial = if (matConfig.enabled) matConfig.material else null,
            onSelect = onSelectMaterial,
            onDismiss = { showFullGrid = false }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Search + Expand 3-Col Grid + Off controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF1B1D24))
                    .border(1.dp, Color(0xFF2E323E), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text("Search 70+ 3D materials...", color = Color(0xFF64748B), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 11.5.sp),
                        cursorBrush = SolidColor(Color.White),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Text("✕", color = Color(0xFF94A3B8), fontSize = 11.sp, modifier = Modifier.clickable { searchQuery = "" })
                }
            }
            PixelLabFlatButton("3-Col Grid", false, icon = LumaLabIcons.SparkleFilter) {
                showFullGrid = true
            }
            if (matConfig.enabled) {
                PixelLabFlatButton("Off", false) { onSelectMaterial(null) }
            }
        }

        // Category pills
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            PixelLabFlatButton("All", selectedCat == null) { selectedCat = null }
            Material3DCategory.entries.forEach { cat ->
                PixelLabFlatButton(cat.label, selectedCat == cat) { selectedCat = cat }
            }
        }

        // Smooth Cached Procedural Swatch Cards
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            lazyRowItems(materials, key = { it.name }, contentType = { "mat3d_row" }) { mat ->
                val isSel = matConfig.enabled && matConfig.material == mat
                Material3DSwatchCard(
                    material = mat,
                    selected = isSel,
                    modifier = Modifier.width(78.dp),
                    onClick = { onSelectMaterial(if (isSel) null else mat) }
                )
            }
        }

        // Unbounded Parameter Sliders for active 3D material
        if (matConfig.enabled) {
            PixelLabSlider("Bevel Depth", matConfig.bevelDepth, 0f..100f, "${matConfig.bevelDepth.roundToInt()}%", resetValue = matConfig.material.defaultBevel, onValueChangeFinished = onEndGesture) { v ->
                onBeginGesture(); onUpdateMaterialConfig(matConfig.copy(bevelDepth = v))
            }
            PixelLabSlider("3D Extrusion", matConfig.extrusionDepth, 0f..100f, "${matConfig.extrusionDepth.roundToInt()}%", resetValue = matConfig.material.defaultExtrusion, onValueChangeFinished = onEndGesture) { v ->
                onBeginGesture(); onUpdateMaterialConfig(matConfig.copy(extrusionDepth = v))
            }
            PixelLabSlider("Gloss Shine", matConfig.glossShine, 0f..100f, "${matConfig.glossShine.roundToInt()}%", resetValue = matConfig.material.defaultGloss, onValueChangeFinished = onEndGesture) { v ->
                onBeginGesture(); onUpdateMaterialConfig(matConfig.copy(glossShine = v))
            }
            PixelLabSlider("Texture Scale", matConfig.textureScale, 10f..300f, "${matConfig.textureScale.roundToInt()}%", nudgeStep = 5f, resetValue = matConfig.material.defaultScale, onValueChangeFinished = onEndGesture) { v ->
                onBeginGesture(); onUpdateMaterialConfig(matConfig.copy(textureScale = v))
            }
            PixelLabSlider("Roughness", matConfig.surfaceRoughness, 0f..100f, "${matConfig.surfaceRoughness.roundToInt()}%", resetValue = matConfig.material.defaultRoughness, onValueChangeFinished = onEndGesture) { v ->
                onBeginGesture(); onUpdateMaterialConfig(matConfig.copy(surfaceRoughness = v))
            }
            PixelLabSlider("Light Angle", matConfig.lightAngle, 0f..360f, "${matConfig.lightAngle.roundToInt()}°", nudgeStep = 5f, resetValue = 45f, onValueChangeFinished = onEndGesture) { v ->
                onBeginGesture(); onUpdateMaterialConfig(matConfig.copy(lightAngle = v))
            }
            PixelLabSlider("Hue / Tint Shift", matConfig.tintHueShift, -180f..180f, "${matConfig.tintHueShift.roundToInt()}°", nudgeStep = 5f, resetValue = 0f, onValueChangeFinished = onEndGesture) { v ->
                onBeginGesture(); onUpdateMaterialConfig(matConfig.copy(tintHueShift = v))
            }
            if (isImageLayer) {
                PixelLabSlider("Image Detail", matConfig.preserveImageDetail, 0f..100f, "${matConfig.preserveImageDetail.roundToInt()}%", resetValue = 35f, onValueChangeFinished = onEndGesture) { v ->
                    onBeginGesture(); onUpdateMaterialConfig(matConfig.copy(preserveImageDetail = v))
                }
            }
        }
    }
}

@Composable
private fun QuickMetalGlassPresetBar(
    activeType: PhotoshopFilterType?,
    activeMaterial: Material3DType? = null,
    onSelectMaterial: ((Material3DType?) -> Unit)? = null,
    onApplyPreset: (PhotoshopFilterType?) -> Unit
) {
    var showStudioBrowser by remember { mutableStateOf(false) }
    if (showStudioBrowser && onSelectMaterial != null) {
        Material3DBrowserDialog(
            selectedMaterial = activeMaterial ?: activeType?.toMaterial3DType(),
            onSelect = { mat -> onSelectMaterial(mat) },
            onDismiss = { showStudioBrowser = false }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("1-Tap 3D Material Studio", color = Color(0xFF94A3B8), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            if (onSelectMaterial != null) {
                PixelLabFlatButton("Browse All 70+ 3D", activeMaterial != null, icon = LumaLabIcons.SparkleFilter) {
                    showStudioBrowser = true
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PixelLabFlatButton("Off", activeType == null && activeMaterial == null) {
                onSelectMaterial?.invoke(null) ?: onApplyPreset(null)
            }
            if (onSelectMaterial != null) {
                listOf(
                    Material3DType.GOLD_24K to "24K Luxury Gold",
                    Material3DType.GOLD_ROYAL_BEVEL to "Royal Bevel Gold",
                    Material3DType.GOLD_GLITTER to "Glitter Gold",
                    Material3DType.GOLD_MOLTEN to "Molten Gold",
                    Material3DType.ROSE_GOLD to "Rose Gold",
                    Material3DType.CHROME_MIRROR to "Mirror Chrome",
                    Material3DType.LIQUID_MERCURY to "Liquid Silver",
                    Material3DType.ESPORTS_RED_CHROME to "Esports Red Chrome",
                    Material3DType.ESPORTS_BLUE_CHROME to "Cyber Blue Chrome",
                    Material3DType.CARTOON_COMIC_3D to "3D Comic Pop",
                    Material3DType.VOLCANIC_MAGMA_LAVA to "Cinema Fire/Lava",
                    Material3DType.NEON_CHROME_PINK_CYAN to "Neon Glow",
                    Material3DType.JELLY_GLOSSY_3D to "Glossy Candy",
                    Material3DType.MATTE_WHITE_EMBOSS to "Embossed Paper",
                    Material3DType.STONE_CLIFF_CARVED to "Stone Carved",
                    Material3DType.ANTIQUE_BRASS to "Antique Brass"
                ).forEach { (mat, lbl) ->
                    PixelLabFlatButton(
                        text = lbl,
                        active = activeMaterial == mat,
                        icon = LumaLabIcons.SparkleFilter
                    ) {
                        onSelectMaterial(if (activeMaterial == mat) null else mat)
                    }
                }
            } else {
                listOf(
                    PhotoshopFilterType.GOLD_24K_LUXURY to "24K Gold",
                    PhotoshopFilterType.GOLD_LIQUID_MOLTEN to "Molten Gold",
                    PhotoshopFilterType.GOLD_ROSE to "Rose Gold",
                    PhotoshopFilterType.CHROME_MIRROR to "Mirror Chrome",
                    PhotoshopFilterType.SILVER_BRUSHED_STEEL to "Brushed Steel",
                    PhotoshopFilterType.GLASS_3D_CRYSTAL to "3D Crystal Glass",
                    PhotoshopFilterType.GLASS_3D_HOLO_PRISM to "Holo Prism",
                    PhotoshopFilterType.GLASS_3D_FROSTED_ICE to "Frosted Ice"
                ).forEach { (preset, lbl) ->
                    PixelLabFlatButton(
                        text = lbl,
                        active = activeType == preset,
                        icon = LumaLabIcons.filterTypeIcon(preset)
                    ) {
                        onApplyPreset(if (activeType == preset) null else preset)
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassTintSwatchRow(
    selectedColor: Int,
    onPick: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Tint", color = LumaColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        GlassTintPresets.forEach { (col, name) ->
            val selected = selectedColor == col
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .background(Color(col), CircleShape)
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) LumaColors.AccentBlue else Color(0xFF64748B),
                        shape = CircleShape
                    )
                    .clickable { onPick(col) }
            )
        }
    }
}

private enum class DockLrCategory(val label: String) {
    AUTO("Auto"),
    LIGHT("Light"),
    COLOR("Color"),
    BLUR("Blur"),
    EFFECTS("Effects"),
    DETAIL("Detail")
}

@Composable
private fun LightroomAdjustDockPanel(
    title: String,
    adjustments: ProAdjustments,
    onRequestSampleBitmap: () -> Bitmap?,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onUpdateAdjustments: (ProAdjustments) -> Unit,
    onOpenFullScreenPro: () -> Unit,
    onApply: () -> Unit,
    onCancel: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var activeCategory by remember { mutableStateOf(DockLrCategory.LIGHT) }
    var showCurve by remember { mutableStateOf(false) }
    var activeChannel by remember { mutableStateOf(CurveChannel.LUMA) }

    val lrBlue = Color(0xFF262626)
    val lrDrawerBg = Color(0xE8161616)
    val lrStripBg = Color(0xFF161616)
    val lrBottomBg = Color(0xFF121212)
    val lrActiveTile = Color(0xFF3A3A3A)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 285.dp, max = 385.dp)
            .background(lrDrawerBg)
    ) {
        // 1. Top Quick Actions Row (HDR mode, Curve, B&W, Reset, Full)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1A1A1A))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (adjustments.hdrMode) Color(0xFF263B59) else Color(0xFF262626))
                    .border(1.dp, if (adjustments.hdrMode) lrBlue else Color(0xFF555555), RoundedCornerShape(14.dp))
                    .clickable {
                        onBeginGesture()
                        onUpdateAdjustments(adjustments.copy(hdrMode = !adjustments.hdrMode))
                        onEndGesture()
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = LumaLabIcons.EffectsTab,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
                Text("HDR mode", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }

            val hasActiveCurve = !adjustments.toneCurve.isIdentity()
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (showCurve) Color(0xFF263B59) else Color(0xFF262626))
                    .border(
                        1.dp,
                        if (showCurve) lrBlue else Color(0xFF555555),
                        RoundedCornerShape(6.dp)
                    )
                    .clickable { showCurve = !showCurve }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = LumaLabIcons.Curve,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
                Text("Curve", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                if (hasActiveCurve && !showCurve) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(lrBlue)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (adjustments.isBnW) Color(0xFF263B59) else Color(0xFF262626))
                    .border(1.dp, if (adjustments.isBnW) lrBlue else Color(0xFF555555), RoundedCornerShape(6.dp))
                    .clickable {
                        onBeginGesture()
                        onUpdateAdjustments(adjustments.copy(isBnW = !adjustments.isBnW))
                        onEndGesture()
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("B&W", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }

            if (!adjustments.isIdentity()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF262626))
                        .border(1.dp, Color(0xFF555555), RoundedCornerShape(6.dp))
                        .clickable {
                            onBeginGesture()
                            onUpdateAdjustments(ProAdjustments())
                            onEndGesture()
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PixelLabIcon(R.drawable.pl_reset_24, "Reset", Color(0xFFD6D6D6), Modifier.size(12.dp))
                    Text("Reset", color = Color(0xFFD6D6D6), fontSize = 11.sp)
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF262626))
                    .border(1.dp, Color(0xFF555555), RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenFullScreenPro)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Pro Studio", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // 2. Scrollable Slider Area with - / + precision buttons & live readouts
        Column(
            modifier = Modifier
                .weight(1f, fill = true)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (showCurve) {
                DockToneCurveCard(
                    curve = adjustments.toneCurve,
                    activeChannel = activeChannel,
                    onSelectChannel = { activeChannel = it },
                    onUpdateCurve = { nextCurve ->
                        onBeginGesture()
                        onUpdateAdjustments(adjustments.copy(toneCurve = nextCurve))
                        onEndGesture()
                    }
                )
            } else when (activeCategory) {
                DockLrCategory.AUTO -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF243B5E))
                            .border(1.dp, lrBlue, RoundedCornerShape(8.dp))
                            .clickable {
                                val bmp = onRequestSampleBitmap()
                                if (bmp != null) {
                                    scope.launch {
                                        val auto = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                            ProAdjustmentEngine.computeAutoAdjustments(bmp)
                                        }
                                        onBeginGesture()
                                        onUpdateAdjustments(auto)
                                        onEndGesture()
                                    }
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Tap to Auto-Balance Light & Color",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    val ev = adjustments.exposure / 50f
                    val evStr = if (ev >= 0f) String.format(Locale.US, "+%.2fEV", ev) else String.format(Locale.US, "%.2fEV", ev)
                    LightroomSlider("Exposure", adjustments.exposure, -100f..100f, evStr, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(exposure = it))
                    }
                    LightroomSlider("Contrast", adjustments.contrast, -100f..100f, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(contrast = it))
                    }
                    LightroomSlider("Highlights", adjustments.highlights, -100f..100f, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(highlights = it))
                    }
                    LightroomSlider("Shadows", adjustments.shadows, -100f..100f, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(shadows = it))
                    }
                }
                DockLrCategory.LIGHT -> {
                    val ev = adjustments.exposure / 50f
                    val evStr = if (ev >= 0f) String.format(Locale.US, "+%.2fEV", ev) else String.format(Locale.US, "%.2fEV", ev)
                    LightroomSlider("Exposure", adjustments.exposure, -100f..100f, evStr, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(exposure = it))
                    }
                    LightroomSlider("Contrast", adjustments.contrast, -100f..100f, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(contrast = it))
                    }
                    LightroomSlider("Highlights", adjustments.highlights, -100f..100f, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(highlights = it))
                    }
                    LightroomSlider("Shadows", adjustments.shadows, -100f..100f, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(shadows = it))
                    }
                    LightroomSlider("Whites", adjustments.whites, -100f..100f, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(whites = it))
                    }
                    LightroomSlider("Blacks", adjustments.blacks, -100f..100f, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(blacks = it))
                    }
                }
                DockLrCategory.COLOR -> {
                    LightroomSlider(
                        "Temp", adjustments.temperature, -100f..100f,
                        gradientColors = listOf(Color(0xFF3B82F6), Color(0xFF94A3B8), Color(0xFFEAB308)),
                        onValueChangeFinished = onEndGesture
                    ) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(temperature = it))
                    }
                    LightroomSlider(
                        "Tint", adjustments.tint, -100f..100f,
                        gradientColors = listOf(Color(0xFF22C55E), Color(0xFF94A3B8), Color(0xFFEC4899)),
                        onValueChangeFinished = onEndGesture
                    ) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(tint = it))
                    }
                    LightroomSlider(
                        "Vibrance", adjustments.vibrance, -100f..100f,
                        gradientColors = listOf(Color(0xFF6B7280), Color(0xFF60A5FA), Color(0xFFC084FC)),
                        onValueChangeFinished = onEndGesture
                    ) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(vibrance = it))
                    }
                    LightroomSlider(
                        "Saturation", adjustments.saturation, -100f..100f,
                        gradientColors = listOf(Color(0xFF6B7280), Color(0xFFF472B6), Color(0xFFEF4444)),
                        onValueChangeFinished = onEndGesture
                    ) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(saturation = it))
                    }
                    LightroomSlider("Hue", adjustments.hue, -180f..180f, "${adjustments.hue.roundToInt()}°", onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(hue = it))
                    }
                }
                DockLrCategory.BLUR -> {
                    LightroomSlider("Blur Amount", adjustments.blurAmount, 0f..100f, bipolar = false, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(blurAmount = it))
                    }
                    LightroomSlider("Focus Range", adjustments.blurFocusRange, 5f..100f, defaultValue = 35f, bipolar = false, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(blurFocusRange = it))
                    }
                    LightroomSlider("Focus X", adjustments.blurFocusX * 100f, 0f..100f, "${(adjustments.blurFocusX * 100).roundToInt()}%", defaultValue = 50f, bipolar = false, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(blurFocusX = (it / 100f).coerceIn(0f, 1f)))
                    }
                    LightroomSlider("Focus Y", adjustments.blurFocusY * 100f, 0f..100f, "${(adjustments.blurFocusY * 100).roundToInt()}%", defaultValue = 50f, bipolar = false, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(blurFocusY = (it / 100f).coerceIn(0f, 1f)))
                    }
                }
                DockLrCategory.EFFECTS -> {
                    LightroomSlider("Texture", adjustments.texture, -100f..100f, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(texture = it))
                    }
                    LightroomSlider("Clarity", adjustments.clarity, -100f..100f, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(clarity = it))
                    }
                    LightroomSlider("Dehaze", adjustments.dehaze, -100f..100f, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(dehaze = it))
                    }
                    LightroomSlider("Vignette", adjustments.vignette, -100f..100f, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(vignette = it))
                    }
                    LightroomSlider("Grain", adjustments.grain, 0f..100f, bipolar = false, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(grain = it))
                    }
                }
                DockLrCategory.DETAIL -> {
                    LightroomSlider("Sharpening", adjustments.sharpening, 0f..100f, bipolar = false, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(sharpening = it))
                    }
                    LightroomSlider("Radius", adjustments.sharpenRadius, 0.5f..3.0f, String.format(Locale.US, "%.1f", adjustments.sharpenRadius), defaultValue = 1.0f, bipolar = false, nudgeStep = 0.1f, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(sharpenRadius = it))
                    }
                    LightroomSlider("Detail", adjustments.sharpenDetail, 0f..100f, defaultValue = 25f, bipolar = false, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(sharpenDetail = it))
                    }
                    LightroomSlider("Masking", adjustments.sharpenMasking, 0f..100f, bipolar = false, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(sharpenMasking = it))
                    }
                    LightroomSlider("Noise Reduction", adjustments.noiseReduction, 0f..100f, bipolar = false, onValueChangeFinished = onEndGesture) {
                        onBeginGesture(); onUpdateAdjustments(adjustments.copy(noiseReduction = it))
                    }
                }
            }
        }

        // 3. Category Tabs Below (Auto, Light, Color, Blur, Effects, Detail)
        FlatHDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .background(lrStripBg)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DockLrCategory.entries.forEach { cat ->
                val isActive = activeCategory == cat
                val hasEdits = when (cat) {
                    DockLrCategory.AUTO -> false
                    DockLrCategory.LIGHT -> adjustments.exposure != 0f || adjustments.contrast != 0f ||
                        adjustments.highlights != 0f || adjustments.shadows != 0f ||
                        adjustments.whites != 0f || adjustments.blacks != 0f
                    DockLrCategory.COLOR -> adjustments.isBnW || adjustments.temperature != 0f || adjustments.tint != 0f ||
                        adjustments.vibrance != 0f || adjustments.saturation != 0f || adjustments.hue != 0f
                    DockLrCategory.BLUR -> adjustments.blurAmount > 0f
                    DockLrCategory.EFFECTS -> adjustments.texture != 0f || adjustments.clarity != 0f ||
                        adjustments.dehaze != 0f || adjustments.vignette != 0f || adjustments.grain > 0f
                    DockLrCategory.DETAIL -> adjustments.sharpening > 0f || adjustments.noiseReduction > 0f
                }
                val icon = when (cat) {
                    DockLrCategory.AUTO -> LumaLabIcons.AutoColorStar
                    DockLrCategory.LIGHT -> LumaLabIcons.Adjust
                    DockLrCategory.COLOR -> LumaLabIcons.Palette
                    DockLrCategory.BLUR -> LumaLabIcons.SoftBlurCircle
                    DockLrCategory.EFFECTS -> LumaLabIcons.EffectsTab
                    DockLrCategory.DETAIL -> LumaLabIcons.SharpenTriangle
                }
                Column(
                    modifier = Modifier
                        .widthIn(min = 58.dp)
                        .height(50.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isActive) lrActiveTile else Color.Transparent)
                        .clickable {
                            if (cat == DockLrCategory.AUTO) {
                                val bmp = onRequestSampleBitmap()
                                if (bmp != null) {
                                    scope.launch {
                                        val auto = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                            ProAdjustmentEngine.computeAutoAdjustments(bmp)
                                        }
                                        onBeginGesture()
                                        onUpdateAdjustments(auto)
                                        onEndGesture()
                                        activeCategory = DockLrCategory.LIGHT
                                    }
                                } else {
                                    activeCategory = cat
                                }
                            } else {
                                activeCategory = cat
                            }
                        }
                        .padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = cat.label,
                        tint = if (isActive) Color.White else Color(0xFFD6D6D6),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = cat.label,
                        color = if (isActive) Color.White else Color(0xFFB5B5B5),
                        fontSize = 10.sp,
                        fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .size(3.dp)
                            .clip(CircleShape)
                            .background(if (hasEdits) Color.White else Color.Transparent)
                    )
                }
            }
        }

        // 4. Fixed Bottom Bar: Cancel (✕) | Tool Title | Apply (✓)
        FlatHDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(lrBottomBg)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onCancel),
                contentAlignment = Alignment.Center
            ) {
                PixelLabIcon(R.drawable.pl_cancel, "Cancel", Color.White, Modifier.size(20.dp))
            }
            Text(
                text = title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onApply),
                contentAlignment = Alignment.Center
            ) {
                PixelLabIcon(R.drawable.pl_done, "Apply", lrBlue, Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun DockToneCurveCard(
    curve: ToneCurveConfig,
    activeChannel: CurveChannel,
    onSelectChannel: (CurveChannel) -> Unit,
    onUpdateCurve: (ToneCurveConfig) -> Unit
) {
    val pts = curve.pointsFor(activeChannel)
    val channelColor = Color(activeChannel.colorInt)
    val density = LocalDensity.current
    val hitRadiusPx = with(density) { 26.dp.toPx() }
    val dragOffMarginPx = with(density) { 24.dp.toPx() }
    var activeIdx by remember(activeChannel) { mutableIntStateOf(-1) }
    var lastTapMs by remember(activeChannel) { mutableLongStateOf(0L) }
    var lastTapIdx by remember(activeChannel) { mutableIntStateOf(-1) }
    val currentCurve by rememberUpdatedState(curve)
    val currentOnUpdateCurve by rememberUpdatedState(onUpdateCurve)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF141414))
            .border(1.dp, Color(0xFF333333), RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Large 4x4 Tone Curve Canvas (matches Lightroom mobile proportions)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .background(Color(0xFF0B0B0B))
                .border(1.dp, Color(0xFF383838))
                .pointerInput(activeChannel) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val startPts = currentCurve.pointsFor(activeChannel)

                        var nearest = -1
                        var bestDist = hitRadiusPx
                        startPts.forEachIndexed { idx, p ->
                            val px = p.x * w
                            val py = (1f - p.y) * h
                            val d = hypot(down.position.x - px, down.position.y - py)
                            if (d < bestDist) {
                                bestDist = d
                                nearest = idx
                            }
                        }

                        var moved = false
                        var removed = false
                        var dragIdx = nearest
                        if (dragIdx < 0 && startPts.size < 14) {
                            val nx = (down.position.x / w).coerceIn(0.03f, 0.97f)
                            val ny = (1f - down.position.y / h).coerceIn(0f, 1f)
                            if (startPts.none { abs(it.x - nx) < 0.035f }) {
                                val next = (startPts + CurvePoint(nx, ny)).sortedBy { it.x }
                                dragIdx = next.indexOfFirst { abs(it.x - nx) < 0.001f && abs(it.y - ny) < 0.001f }
                                currentOnUpdateCurve(currentCurve.withChannel(activeChannel, next))
                            }
                        }
                        activeIdx = dragIdx

                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) {
                                ch.consume()
                                break
                            }
                            if (ch.positionChanged() && !removed) {
                                ch.consume()
                                if (hypot(ch.position.x - down.position.x, ch.position.y - down.position.y) > 4f) moved = true
                                val curList = currentCurve.pointsFor(activeChannel)
                                if (dragIdx in curList.indices) {
                                    val isEnd = (dragIdx == 0 || dragIdx == curList.lastIndex)
                                    val offGrid = !isEnd && curList.size > 2 && (
                                        ch.position.y < -dragOffMarginPx || ch.position.y > h + dragOffMarginPx ||
                                            ch.position.x < -dragOffMarginPx || ch.position.x > w + dragOffMarginPx
                                        )
                                    if (offGrid) {
                                        val next = curList.toMutableList().apply { removeAt(dragIdx) }
                                        currentOnUpdateCurve(currentCurve.withChannel(activeChannel, next))
                                        dragIdx = -1
                                        activeIdx = -1
                                        removed = true
                                    } else {
                                        val nx = if (dragIdx == 0) 0f else if (dragIdx == curList.lastIndex) 1f else {
                                            val loX = (curList[dragIdx - 1].x + 0.03f).coerceIn(0f, 1f)
                                            val hiX = (curList[dragIdx + 1].x - 0.03f).coerceIn(loX, 1f)
                                            (ch.position.x / w).coerceIn(loX, hiX)
                                        }
                                        val ny = (1f - ch.position.y / h).coerceIn(0f, 1f)
                                        val next = curList.toMutableList()
                                        next[dragIdx] = CurvePoint(nx, ny)
                                        currentOnUpdateCurve(currentCurve.withChannel(activeChannel, next))
                                    }
                                }
                            }
                        }

                        if (!moved && !removed && nearest in 1 until currentCurve.pointsFor(activeChannel).lastIndex && currentCurve.pointsFor(activeChannel).size > 2) {
                            val now = System.currentTimeMillis()
                            if (lastTapIdx == nearest && (now - lastTapMs) < 340L) {
                                val next = currentCurve.pointsFor(activeChannel).toMutableList().apply { removeAt(nearest) }
                                currentOnUpdateCurve(currentCurve.withChannel(activeChannel, next))
                                lastTapIdx = -1; lastTapMs = 0L
                            } else {
                                lastTapIdx = nearest; lastTapMs = now
                            }
                        }
                        activeIdx = -1
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            for (g in 1..3) {
                val frac = g * 0.25f
                drawLine(Color(0xFF2B2B2B), Offset(w * frac, 0f), Offset(w * frac, h), 1f)
                drawLine(Color(0xFF2B2B2B), Offset(0f, h * frac), Offset(w, h * frac), 1f)
            }
            drawLine(Color(0xFF444444), Offset(0f, h), Offset(w, 0f), 1f)

            // Faint ghost curves for other edited channels
            CurveChannel.entries.forEach { other ->
                if (other != activeChannel) {
                    val oPts = curve.pointsFor(other)
                    if (oPts != ToneCurveConfig.defaultCurve()) {
                        val oEval = ProAdjustmentEngine.buildFritschCarlsonEvaluator(oPts)
                        val oPath = Path()
                        for (s in 0..64) {
                            val x = s / 64f
                            val y = oEval(x).coerceIn(0f, 1f)
                            if (s == 0) oPath.moveTo(x * w, (1f - y) * h) else oPath.lineTo(x * w, (1f - y) * h)
                        }
                        drawPath(oPath, Color(other.colorInt).copy(alpha = 0.35f), style = Stroke(width = 1.4.dp.toPx()))
                    }
                }
            }

            val evaluator = ProAdjustmentEngine.buildFritschCarlsonEvaluator(pts)
            val path = Path()
            for (s in 0..96) {
                val x = s / 96f
                val y = evaluator(x).coerceIn(0f, 1f)
                val sx = x * w
                val sy = (1f - y) * h
                if (s == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
            }
            drawPath(path, channelColor, style = Stroke(width = 2.2.dp.toPx()))
            pts.forEachIndexed { idx, pt ->
                val sx = pt.x * w
                val sy = (1f - pt.y) * h
                val isDrag = idx == activeIdx
                val r = if (isDrag) 8.dp.toPx() else 6.dp.toPx()
                drawCircle(Color(0xFF141414), radius = r, center = Offset(sx, sy))
                drawCircle(if (isDrag) Color.White else channelColor, radius = r, center = Offset(sx, sy), style = Stroke(width = 2.2.dp.toPx()))
            }
        }

        // Bottom Channel Row: L | R | G | B + Reset
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                CurveChannel.entries.forEach { ch ->
                    val sel = ch == activeChannel
                    val lbl = if (ch == CurveChannel.LUMA) "L" else ch.label
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(ch.colorInt))
                            .border(
                                width = if (sel) 2.5.dp else 1.dp,
                                color = if (sel) Color.White else Color(0x66FFFFFF),
                                shape = CircleShape
                            )
                            .clickable { onSelectChannel(ch) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = lbl,
                            color = if (ch == CurveChannel.LUMA) Color.Black else Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
            Text(
                text = "Reset",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF222222))
                    .clickable {
                        val defPts = ToneCurveConfig.defaultCurve()
                        val nextCurve = if (pts != defPts) curve.withChannel(activeChannel, defPts) else ToneCurveConfig()
                        onUpdateCurve(nextCurve)
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}
