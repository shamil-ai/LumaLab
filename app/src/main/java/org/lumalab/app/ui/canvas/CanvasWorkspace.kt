package org.lumalab.app.ui.canvas

import androidx.compose.foundation.systemGestureExclusion

import android.graphics.Bitmap as AndroidBitmap
import android.graphics.BitmapShader
import android.graphics.Paint as AndroidPaint
import android.graphics.Shader
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lumalab.app.engine.BitmapUtils
import org.lumalab.app.engine.BlendModeEngine
import org.lumalab.app.engine.CanvasRenderer
import org.lumalab.app.engine.DeviceTierManager
import org.lumalab.app.engine.EmbossEngine
import org.lumalab.app.engine.FontManager
import org.lumalab.app.engine.GpuTextureLimits
import org.lumalab.app.engine.PerspectiveWarpEngine
import org.lumalab.app.engine.PhotoshopFilterEngine
import org.lumalab.app.engine.ProAdjustmentEngine
import org.lumalab.app.engine.VectorizeResult
import org.lumalab.app.model.*
import org.lumalab.app.state.LiveTransformPreview
import org.lumalab.app.state.ToolKey
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.theme.LumaColors
import java.util.Locale
import kotlin.math.*

private enum class ActiveHandle {
    NONE, MOVE,
    TEXT_FONT_SIZE, TEXT_BOX_WIDTH, TEXT_BOX_WIDTH_LEFT, TEXT_BOX_HEIGHT,
    RESIZE_CORNER, RESIZE_TOP, RESIZE_LEFT, RESIZE_RIGHT, RESIZE_BOTTOM,
    ROTATE,
    GUIDE_H, GUIDE_V,
    RULER_GUIDE_H, RULER_GUIDE_V,
    MASK_MOVE, MASK_RESIZE, MASK_ROTATE, MASK_FEATHER, BEZIER_PT,
    BEZIER_LAYER_ANCHOR, BEZIER_LAYER_C1, BEZIER_LAYER_C2,
    BEZIER_PEN_DRAG_NEW, BEZIER_FREEFORM_DRAW, BEZIER_CONVERT_DRAG,
    PERSPECTIVE_TL, PERSPECTIVE_TR, PERSPECTIVE_BR, PERSPECTIVE_BL,
    PERSPECTIVE_EDGE_T, PERSPECTIVE_EDGE_R, PERSPECTIVE_EDGE_B, PERSPECTIVE_EDGE_L,
    PERSPECTIVE_MESH,
    LIQUIFY_STROKE,
    MASK_BRUSH_STROKE,
    FILTER_BRUSH_STROKE,
    WRAP_EDGE_NODE
}

@Composable
fun CanvasWorkspace(
    project: ProjectState,
    isZoomMode: Boolean,
    activeTool: ToolKey = ToolKey.NONE,
    onExitZoomMode: () -> Unit = {},
    isToolActive: Boolean = false,
    isRulerEnabled: Boolean = false,
    rulerUnit: RulerUnit = RulerUnit.PIXELS,
    onSelectRulerUnit: (RulerUnit) -> Unit = {},
    isGridEnabled: Boolean,
    isGridEditMode: Boolean = false,
    isPreviewMode: Boolean = false,
    gridConfig: GridConfig,
    selectedGuide: SelectedGuide? = null,
    rulerVerticalGuides: List<Float> = emptyList(),
    rulerHorizontalGuides: List<Float> = emptyList(),
    selectedRulerGuide: SelectedRulerGuide? = null,
    isDrawMode: Boolean,
    drawColor: Int,
    drawSize: Float,
    drawIsEraser: Boolean,
    drawSmoothness: Float = 0.5f,
    drawFillInside: Boolean = false,
    drawIsDashed: Boolean = false,
    drawIsNeon: Boolean = false,
    drawNeonRadius: Float = 12f,
    isBezierLayerEditMode: Boolean = false,
    bezierEditMode: Int = 0,
    selectedBezierNodeIdx: Int? = null,
    onSelectBezierNode: (Int?) -> Unit = {},
    onUpdateBezierLayer: ((BezierLayer) -> BezierLayer) -> Unit = {},
    isMaskEditMode: Boolean,
    maskEditTabIsBezier: Boolean,
    maskEditMode: Int = 0,
    maskBrushSize: Float = 42f,
    onPaintRasterMaskStroke: (nx0: Float, ny0: Float, nx1: Float, ny1: Float, persist: Boolean) -> Unit = { _, _, _, _, _ -> },
    selectedBezierIndex: Int?,
    onSelectBezierIndex: (Int?) -> Unit,
    onUpdateShapeMask: (ShapeMaskConfig) -> Unit,
    onUpdateBezierMask: (BezierMaskConfig) -> Unit,
    isFilterBrushInteractive: Boolean = false,
    isFilterBrushGlobal: Boolean = false,
    filterBrushSize: Float = 48f,
    onPaintFilterBrushStroke: (nx0: Float, ny0: Float, nx1: Float, ny1: Float, persist: Boolean) -> Unit = { _, _, _, _, _ -> },
    isLiquifyInteractive: Boolean = false,
    liquifyMode: Int = 0,
    liquifyBrushNorm: Float = 0.16f,
    liquifyStrength: Float = 0.65f,
    onAddLiquifyOp: (LiquifyWarpOp) -> Unit = {},
    isPerspectiveEditMode: Boolean = false,
    onUpdatePerspective: (PerspectiveConfig) -> Unit = {},
    vectorizePreview: VectorizeResult? = null,
    onSelectGuide: (SelectedGuide?) -> Unit,
    onMoveGuide: (SelectedGuide, Float) -> Unit,
    onAddRulerGuide: (isHorizontal: Boolean, pos: Float) -> Int = { _, _ -> 0 },
    onMoveRulerGuide: (isHorizontal: Boolean, index: Int, pos: Float) -> Unit = { _, _, _ -> },
    onSelectRulerGuide: (SelectedRulerGuide?) -> Unit = {},
    onRemoveRulerGuide: (isHorizontal: Boolean, index: Int) -> Unit = { _, _ -> },
    onRemoveSelectedRulerGuide: () -> Unit = {},
    onClearAllRulerGuides: () -> Unit = {},
    onToggleMagnetSnap: () -> Unit = {},
    onZoomPercentChanged: (Int) -> Unit,
    resetZoomTrigger: Int = 0,
    onSelectLayer: (String?) -> Unit,
    onEditTextLayer: (String) -> Unit,
    onEditShapeOrVectorAsPenTool: (String) -> Unit = {},
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onTransformLayer: (x: Float?, y: Float?, scaleX: Float?, scaleY: Float?, rotation: Float?) -> Unit,
    onUpdateShapeGeometry: (x: Float, y: Float, width: Float, height: Float, cornerRadius: Float, cornerRadiusPercent: Float?) -> Unit = { _, _, _, _, _, _ -> },
    onUpdateBezierGeometry: (x: Float, y: Float, width: Float, height: Float, scaleX: Float, scaleY: Float) -> Unit = { _, _, _, _, _, _ -> },
    onUpdateTextBox: (width: Float?, fontSize: Float?, areaHeight: Float?) -> Unit = { _, _, _ -> },
    onCommitTextCornerResize: (x: Float, y: Float, ratio: Float, anchorCornerIndex: Int) -> Unit = { _, _, _, _ -> },
    onCommitDrawStroke: (DrawStroke) -> Unit,
    isEraseLoupeActive: Boolean = false,
    onConfirmEraseLoupe: (Int) -> Unit = {},
    onCancelEraseLoupe: () -> Unit = {},
    liveTransform: LiveTransformPreview? = null,
    liveTransformFlow: kotlinx.coroutines.flow.StateFlow<LiveTransformPreview?>? = null,
    onTwoFingerUndo: () -> Unit = {},
    onClickOverflowBadge: (String) -> Unit = {},
    onUpdateWrapEdgePoints: (String, List<StrokePoint>, Boolean) -> Unit = { _, _, _ -> },
    isStartupLoading: Boolean = false,
    onFirstCanvasReady: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var userZoom by remember(project.projectId) { mutableFloatStateOf(1f) }
    var userPan by remember(project.projectId) { mutableStateOf(Offset.Zero) }

    var snapVerticalPos by remember { mutableStateOf<Float?>(null) }
    var snapHorizontalPos by remember { mutableStateOf<Float?>(null) }
    var liveRotationDeg by remember { mutableStateOf<Float?>(null) }
    var activeStrokePoints by remember { mutableStateOf<List<StrokePoint>>(emptyList()) }
    var freeformPenNormPts by remember { mutableStateOf<List<Offset>>(emptyList()) }

    // Zero-allocation 60 FPS 3-tier drag cache + async double-buffered static canvas backing
    var dragCache by remember(project.projectId) { mutableStateOf<CanvasRenderer.ThreeTierDragCache?>(null) }
    var preparedDragCache by remember(project.projectId) { mutableStateOf<CanvasRenderer.ThreeTierDragCache?>(null) }
    var dragCacheBuildJob by remember(project.projectId) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var dragCacheUnavailable by remember { mutableStateOf(false) }
    var commitSnapBitmap by remember(project.projectId) { mutableStateOf<AndroidBitmap?>(null) }
    var staticCanvasBitmap by remember(project.projectId) { mutableStateOf<AndroidBitmap?>(null) }
    var staticRenderKey by remember(project.projectId) { mutableStateOf<Any?>(null) }
    var zoomedStaticBitmap by remember(project.projectId) { mutableStateOf<AndroidBitmap?>(null) }
    var zoomedStaticRect by remember(project.projectId) { mutableStateOf<android.graphics.RectF?>(null) }
    var zoomedStaticContentKey by remember(project.projectId) { mutableStateOf<Any?>(null) }
    var zoomedStaticRevision by remember(project.projectId) { mutableIntStateOf(-1) }
    var zoomedStaticZoomPct by remember(project.projectId) { mutableIntStateOf(-1) }
    val staticBlitPaint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG) }
    val scratchRectF = remember { android.graphics.RectF() }
    val scratchTileDstRectF = remember { android.graphics.RectF() }
    val scratchRect = remember { android.graphics.Rect() }
    val scratchFreehandPath = remember { Path() }
    var isZoomPanGestureActive by remember(project.projectId) { mutableStateOf(false) }
    var isZoomSettled by remember(project.projectId) { mutableStateOf(true) }
    var refinedZoomRevision by remember { mutableIntStateOf(0) }
    LaunchedEffect(project.projectId) {
        snapshotFlow { isZoomPanGestureActive to userZoom }
            .distinctUntilChanged()
            .collect { (active, z) ->
                isZoomSettled = false
                if (!active) {
                    if (z <= 1.75f) {
                        BitmapUtils.evictZoomTiles()
                        CanvasRenderer.evictViewportEffectTiles()
                    }
                    delay(120)
                    isZoomSettled = true
                    refinedZoomRevision++
                }
            }
    }
    var liveGestureLayerId by remember { mutableStateOf<String?>(null) }
    var liveX by remember { mutableFloatStateOf(0f) }
    var liveY by remember { mutableFloatStateOf(0f) }
    var liveScaleX by remember { mutableFloatStateOf(1f) }
    var liveScaleY by remember { mutableFloatStateOf(1f) }
    var liveRotation by remember { mutableFloatStateOf(0f) }
    var liveTextWidth by remember { mutableFloatStateOf(0f) }
    var liveTextHeight by remember { mutableFloatStateOf(0f) }
    var liveShapeWidth by remember { mutableFloatStateOf(0f) }
    var liveShapeHeight by remember { mutableFloatStateOf(0f) }
    var liveShapeCornerRadius by remember { mutableFloatStateOf(0f) }
    var liveShapeCornerPct by remember { mutableStateOf<Float?>(null) }
    var liveBezierWidth by remember { mutableFloatStateOf(0f) }
    var liveBezierHeight by remember { mutableFloatStateOf(0f) }
    var liveBezierScaleX by remember { mutableFloatStateOf(1f) }
    var liveBezierScaleY by remember { mutableFloatStateOf(1f) }
    var activePerspPin by remember { mutableStateOf(ActiveHandle.NONE) }
    var activeWarpMeshIdx by remember { mutableIntStateOf(-1) }
    var livePerspDragScreen by remember { mutableStateOf<Offset?>(null) }
    var livePerspNormPt by remember { mutableStateOf<Offset?>(null) }
    var liveBrushPointerScreen by remember { mutableStateOf<Offset?>(null) }
    var draggedRulerGuide by remember { mutableStateOf<Triple<Boolean, Int, Float>?>(null) }
    var draggedRulerDeleteCue by remember { mutableStateOf(false) }
    var draggedRulerScreenPos by remember { mutableStateOf<Offset?>(null) }
    var gestureResetToken by remember { mutableIntStateOf(0) }

    val layerIdsKey = remember(project.layers) { project.layers.map { it.id } }
    val layer3dStateKey = remember(project.layers) {
        project.layers.map { l ->
            val l3d = layer3DConfigOf(l)
            listOf(
                l.id,
                l.rotateX,
                l.rotateY,
                l3d.enabled,
                l3d.depth,
                l3d.rotateX,
                l3d.rotateY,
                l3d.rotateZ,
                (l as? TextLayer)?.is3dTextEnabled,
                (l as? ImageLayer)?.psFilter?.material3d,
                (l as? TextLayer)?.psFilter?.material3d,
                (l as? ShapeLayer)?.psFilter?.material3d,
                (l as? DrawingLayer)?.psFilter?.material3d,
                (l as? BezierLayer)?.psFilter?.material3d,
                (l as? ArrowLayer)?.psFilter?.material3d,
                (l as? VectorLayer)?.psFilter?.material3d
            )
        }
    }

    LaunchedEffect(project.selectedLayerId, layerIdsKey, layer3dStateKey) {
        if (liveGestureLayerId != null) {
            onEndGesture()
        }
        liveGestureLayerId = null
        isZoomPanGestureActive = false
        activePerspPin = ActiveHandle.NONE
        activeWarpMeshIdx = -1
        livePerspDragScreen = null
        livePerspNormPt = null
        liveTextWidth = 0f
        liveTextHeight = 0f
        liveShapeWidth = 0f
        liveShapeHeight = 0f
        liveBezierWidth = 0f
        liveBezierHeight = 0f
        dragCacheBuildJob?.cancel()
        val oldDrag = dragCache
        val oldPrep = preparedDragCache
        dragCache = null
        preparedDragCache = null
        if (oldDrag != null) oldDrag.recycle()
        if (oldPrep != null && oldPrep !== oldDrag) oldPrep.recycle()
        snapVerticalPos = null
        snapHorizontalPos = null
        liveRotationDeg = null
        liveBrushPointerScreen = null
        freeformPenNormPts = emptyList()
        draggedRulerGuide = null
        draggedRulerDeleteCue = false
        draggedRulerScreenPos = null
        gestureResetToken++
    }

    LaunchedEffect(isZoomMode, isDrawMode, gridConfig.isMagnetSnapEnabled) {
        if (!gridConfig.isMagnetSnapEnabled) {
            snapVerticalPos = null
            snapHorizontalPos = null
        }
        if (isZoomMode || isDrawMode) {
            if (liveGestureLayerId != null) {
                liveGestureLayerId = null
                liveTextWidth = 0f
                liveTextHeight = 0f
                liveShapeWidth = 0f
                liveShapeHeight = 0f
                liveBezierWidth = 0f
                liveBezierHeight = 0f
                dragCacheBuildJob?.cancel()
                dragCache = null
                onEndGesture()
            }
            snapVerticalPos = null
            snapHorizontalPos = null
            liveRotationDeg = null
            liveBrushPointerScreen = null
        }
    }

    DisposableEffect(project.projectId) {
        onDispose {
            dragCacheBuildJob?.cancel()
            val curDrag = dragCache
            val curPrep = preparedDragCache
            dragCache = null
            preparedDragCache = null
            curDrag?.recycle()
            if (curPrep != null && curPrep !== curDrag) curPrep.recycle()
            commitSnapBitmap?.let { if (!it.isRecycled) it.recycle() }
            commitSnapBitmap = null
            staticCanvasBitmap = null
            staticRenderKey = null
            zoomedStaticBitmap = null
            zoomedStaticRect = null
            zoomedStaticContentKey = null
            zoomedStaticRevision = -1
            zoomedStaticZoomPct = -1
        }
    }

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val handleHitRadiusPx = with(density) { 22.dp.toPx() }
    val minTouchTargetPx = with(density) { 44.dp.toPx() }
    val snapThresholdPx = with(density) { 12.dp.toPx() }
    val shapeDashEffect = remember(density) {
        PathEffect.dashPathEffect(with(density) { floatArrayOf(6.dp.toPx(), 4.dp.toPx()) }, 0f)
    }
    val bleedDashEffect = remember(density) {
        PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
    }
    val linkDashEffect = remember(density) {
        PathEffect.dashPathEffect(with(density) { floatArrayOf(5.dp.toPx(), 4.dp.toPx()) }, 0f)
    }
    val smallLayerWThreshPx = with(density) { 56.dp.toPx() }
    val smallLayerHThreshPx = with(density) { 44.dp.toPx() }
    val smallCornerOffsetPx = with(density) { 12.dp.toPx() }
    val rulerThickPx = with(density) { 20.dp.toPx() }
    val rulerHitPx = with(density) { 28.dp.toPx() }
    val rulerCornerPx = with(density) { 24.dp.toPx() }
    val gridEditHitPx = with(density) { 20.dp.toPx() }
    val rotateArcOffsetPx = with(density) { 44.dp.toPx() }
    val edgeMarginPx = with(density) { 3.dp.toPx() }
    val vertMarginPx = with(density) { 4.dp.toPx() }
    var showRulerUnitMenu by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    var zoomAnimJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    LaunchedEffect(project.projectId) {
        snapshotFlow { (userZoom.coerceIn(1.0f, 8.0f) * 100f).roundToInt().coerceIn(100, 800) }
            .distinctUntilChanged()
            .collect { pct -> onZoomPercentChanged(pct) }
    }

    LaunchedEffect(resetZoomTrigger) {
        if (resetZoomTrigger > 0) {
            zoomAnimJob?.cancel()
            val startZ = userZoom.coerceIn(1.0f, 8.0f)
            val startPan = if (startZ <= 1.001f) Offset.Zero else userPan
            if (abs(startZ - 1f) < 0.01f && startPan.getDistance() < 1f) {
                userZoom = 1.0f
                userPan = Offset.Zero
            } else {
                zoomAnimJob = scope.launch {
                    val anim = Animatable(0f)
                    anim.animateTo(1f, tween(200, easing = FastOutSlowInEasing)) {
                        val t = value
                        val nextZ = (startZ + (1.0f - startZ) * t).coerceIn(1.0f, 8.0f)
                        userZoom = nextZ
                        userPan = if (nextZ <= 1.001f) Offset.Zero else Offset(startPan.x * (1f - t), startPan.y * (1f - t))
                    }
                    userZoom = 1.0f
                    userPan = Offset.Zero
                }
            }
        }
    }

    val baseScale = remember(viewportSize, project.canvasWidth, project.canvasHeight) {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) 1f
        else {
            val availW = (viewportSize.width.toFloat() - edgeMarginPx * 2f).coerceAtLeast(64f)
            val availH = (viewportSize.height.toFloat() - vertMarginPx * 2f).coerceAtLeast(64f)
            minOf(availW / project.canvasWidth.toFloat(), availH / project.canvasHeight.toFloat())
        }
    }

    val currentBaseScale by rememberUpdatedState(baseScale)
    val currentViewport by rememberUpdatedState(viewportSize)
    val currentCanvasW by rememberUpdatedState(project.canvasWidth)
    val currentCanvasH by rememberUpdatedState(project.canvasHeight)
    val currentLayers by rememberUpdatedState(project.layers)
    val currentSelectedLayerId by rememberUpdatedState(project.selectedLayerId)
    val currentZoom by rememberUpdatedState(userZoom.coerceIn(1.0f, 8.0f))
    val currentPanOffset by rememberUpdatedState(if (userZoom <= 1.001f) Offset.Zero else userPan)

    fun curTotalScale(): Float = currentBaseScale * currentZoom.coerceIn(1.0f, 8.0f)
    fun curArtboardOrigin(): Offset {
        val clampedZ = currentZoom.coerceIn(1.0f, 8.0f)
        val ts = currentBaseScale * clampedZ
        val sw = currentCanvasW * ts
        val sh = currentCanvasH * ts
        val pan = if (clampedZ <= 1.001f) Offset.Zero else currentPanOffset
        return Offset(
            x = (currentViewport.width - sw) / 2f + pan.x,
            y = (currentViewport.height - sh) / 2f + pan.y
        )
    }

    fun canvasToScreen(pt: Offset): Offset {
        val origin = curArtboardOrigin()
        val ts = curTotalScale()
        return Offset(
            x = origin.x + pt.x * ts,
            y = origin.y + pt.y * ts
        )
    }

    var lastTapTime by remember { mutableLongStateOf(0L) }
    var lastTapLayerId by remember { mutableStateOf<String?>(null) }
    var lastBezierNodeTapTime by remember { mutableLongStateOf(0L) }
    var lastBezierNodeTapIdx by remember { mutableIntStateOf(-1) }

    val currentProject by rememberUpdatedState(project)
    val currentZoomMode by rememberUpdatedState(isZoomMode)
    val currentActiveTool by rememberUpdatedState(activeTool)
    val currentToolActive by rememberUpdatedState(isToolActive)
    val currentPreviewMode by rememberUpdatedState(isPreviewMode)
    val currentClickOverflowBadge by rememberUpdatedState(onClickOverflowBadge)
    val currentUpdateWrapEdgePoints by rememberUpdatedState(onUpdateWrapEdgePoints)
    val currentGridOn by rememberUpdatedState(isGridEnabled)
    val currentGridEditMode by rememberUpdatedState(isGridEditMode)
    val currentGridCfg by rememberUpdatedState(gridConfig)
    val currentRulerOn by rememberUpdatedState(isRulerEnabled)
    val currentRulerV by rememberUpdatedState(rulerVerticalGuides)
    val currentRulerH by rememberUpdatedState(rulerHorizontalGuides)
    val currentMaskMode by rememberUpdatedState(isMaskEditMode)
    val currentBezierMode by rememberUpdatedState(maskEditTabIsBezier)
    val currentMaskEditTab by rememberUpdatedState(maskEditMode)
    val currentMaskBrushSize by rememberUpdatedState(maskBrushSize)
    val currentFilterBrushInteractive by rememberUpdatedState(isFilterBrushInteractive)
    val currentFilterBrushGlobal by rememberUpdatedState(isFilterBrushGlobal)
    val currentFilterBrushSize by rememberUpdatedState(filterBrushSize)
    val currentBezierLayerEdit by rememberUpdatedState(isBezierLayerEditMode)
    val currentBezierEditAction by rememberUpdatedState(bezierEditMode)
    val currentLiquifyInteractive by rememberUpdatedState(isLiquifyInteractive)
    val currentLiquifyMode by rememberUpdatedState(liquifyMode)
    val currentLiquifyBrush by rememberUpdatedState(liquifyBrushNorm)
    val currentLiquifyStrength by rememberUpdatedState(liquifyStrength)
    val currentPerspectiveMode by rememberUpdatedState(isPerspectiveEditMode)
    val currentTwoFingerUndo by rememberUpdatedState(onTwoFingerUndo)
    val previewRevision by ProAdjustmentEngine.previewRevision.collectAsState()
    val filterRevision by PhotoshopFilterEngine.filterRevision.collectAsState()
    val material3dRevision by org.lumalab.app.engine.MetalGlass3DEngine.material3dRevision.collectAsState()
    val embossRevision by EmbossEngine.embossRevision.collectAsState()
    val decodeRevision by BitmapUtils.decodeRevision.collectAsState()
    val fontRevision by FontManager.fontRevision.collectAsState()

    // Key excludes selectedLayerId so tapping/selecting layers NEVER re-renders the canvas!
    val hideTracedId = if (vectorizePreview != null && vectorizePreview.paths.isNotEmpty()) {
        (project.selectedLayer as? ImageLayer)?.id
    } else null
    val renderContentKey = remember(
        project.projectId,
        project.currentPageIndex,
        project.canvasWidth,
        project.canvasHeight,
        project.background,
        project.layers,
        project.globalEffects,
        previewRevision,
        filterRevision,
        material3dRevision,
        embossRevision,
        decodeRevision,
        fontRevision,
        hideTracedId
    ) {
        listOf(
            project.projectId,
            project.currentPageIndex,
            project.canvasWidth,
            project.canvasHeight,
            project.background,
            project.layers,
            project.globalEffects,
            previewRevision,
            filterRevision,
            material3dRevision,
            embossRevision,
            decodeRevision,
            fontRevision,
            hideTracedId
        )
    }

    // Zero-GC 3-slot ring fast interactive buffers (<=720px during rapid slider drags -> crisp full-res on settle)
    // Conflated latest-wins render pipeline: NEVER cancels an in-flight fast slider frame, so sliders update live at 60fps!
    var lastRenderTriggerMs by remember { mutableLongStateOf(0L) }
    val fastBufRing = remember { arrayOfNulls<AndroidBitmap>(3) }
    var fastBufIdx by remember { mutableIntStateOf(0) }
    val staticBufRing = remember { arrayOfNulls<AndroidBitmap>(3) }
    var staticBufIdx by remember { mutableIntStateOf(0) }
    val latestRenderTarget = remember(project.projectId) {
        object {
            @Volatile var version: Long = 0L
            @Volatile var state: ProjectState = project
            @Volatile var contentKey: Any = renderContentKey
        }
    }
    val renderSignal = remember(project.projectId) { kotlinx.coroutines.flow.MutableStateFlow(0L) }

    DisposableEffect(project.projectId) {
        onDispose {
            for (i in 0 until 3) {
                fastBufRing[i]?.let { if (!it.isRecycled) it.recycle() }
                fastBufRing[i] = null
                staticBufRing[i]?.let { if (!it.isRecycled) it.recycle() }
                staticBufRing[i] = null
            }
        }
    }

    // Async facing-spread companion page bitmap (when Facing Pages is active & >1 page)
    var facingPageBitmap by remember(project.projectId) { mutableStateOf<AndroidBitmap?>(null) }
    val facingPageState by remember(
        gridConfig.facingPagesEnabled,
        project.pages,
        project.currentPageIndex,
        project.canvasWidth,
        project.canvasHeight
    ) {
        derivedStateOf {
            if (!gridConfig.facingPagesEnabled) null
            else {
                val pages = project.resolvedPages()
                if (pages.size <= 1) null
                else {
                    val curIdx = project.currentPageIndex.coerceIn(0, pages.lastIndex)
                    val partnerIdx = if (curIdx % 2 == 0) curIdx + 1 else curIdx - 1
                    if (partnerIdx in pages.indices) {
                        partnerIdx to project.pageProjectState(partnerIdx)
                    } else null
                }
            }
        }
    }
    LaunchedEffect(facingPageState) {
        val pair = facingPageState
        if (pair == null) {
            facingPageBitmap = null
        } else {
            val built = kotlinx.coroutines.withContext(DeviceTierManager.effectWorkerDispatcher) {
                runCatching { CanvasRenderer.renderProjectThumbnail(pair.second, 640) }.getOrNull()
            }
            facingPageBitmap = built
        }
    }

    // Non-cancelling latest-wins conflated render loop: renders interactive slider frames at 60fps without starving until finger lift
    LaunchedEffect(renderContentKey) {
        val renderProj = if (hideTracedId != null) {
            project.copy(layers = project.layers.map { if (it.id == hideTracedId) it.withCommon(isVisible = false) else it })
        } else project
        val nextVer = latestRenderTarget.version + 1L
        latestRenderTarget.state = renderProj
        latestRenderTarget.contentKey = renderContentKey
        latestRenderTarget.version = nextVer
        renderSignal.value = nextVer
    }

    LaunchedEffect(project.projectId) {
        var renderedVer = -1L
        var settledVer = -1L
        var lastChangeAtMs = 0L
        while (true) {
            val reqVer = latestRenderTarget.version
            if (reqVer != renderedVer && reqVer > 0L) {
                val nowMs = android.os.SystemClock.uptimeMillis()
                val isInteractive = (nowMs - lastChangeAtMs) < 320L
                lastChangeAtMs = nowMs
                val renderProj = latestRenderTarget.state
                val keySnap = latestRenderTarget.contentKey
                renderedVer = reqVer

                if (isInteractive || staticCanvasBitmap == null) {
                    if (staticCanvasBitmap == null) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            BitmapUtils.predecodeProjectLayers(renderProj.layers, renderProj.background, maxParallel = 4)
                        }
                    }
                    var slot = fastBufIdx % 3
                    if (fastBufRing[slot] === staticCanvasBitmap) slot = (slot + 1) % 3
                    fastBufIdx = slot + 1
                    val displayedSnap = staticCanvasBitmap
                    val fastBmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        val maxSide = maxOf(renderProj.canvasWidth, renderProj.canvasHeight).coerceAtLeast(1)
                        val cap = if (DeviceTierManager.isLowRamTier) 540f else 720f
                        val s = (cap / maxSide).coerceAtMost(1f)
                        val bw = (renderProj.canvasWidth * s).roundToInt().coerceAtLeast(32)
                        val bh = (renderProj.canvasHeight * s).roundToInt().coerceAtLeast(32)
                        var reuse = fastBufRing[slot]
                        val wantCfg = if (renderProj.background !is CanvasBackground.Transparent) {
                            AndroidBitmap.Config.RGB_565
                        } else AndroidBitmap.Config.ARGB_8888
                        if (reuse == null || reuse.isRecycled || reuse.width != bw || reuse.height != bh || reuse.config != wantCfg || reuse === displayedSnap) {
                            reuse?.takeIf { it !== displayedSnap && !it.isRecycled }?.recycle()
                            reuse = AndroidBitmap.createBitmap(bw, bh, wantCfg)
                            fastBufRing[slot] = reuse
                        }
                        val off = android.graphics.Canvas(reuse)
                        if (wantCfg == AndroidBitmap.Config.ARGB_8888) {
                            off.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
                        } else {
                            off.drawColor(android.graphics.Color.WHITE)
                        }
                        off.scale(bw.toFloat() / renderProj.canvasWidth.coerceAtLeast(1), bh.toFloat() / renderProj.canvasHeight.coerceAtLeast(1))
                        CanvasRenderer.renderProject(off, renderProj, synchronous = false)
                        reuse
                    }
                    staticCanvasBitmap = fastBmp
                    staticRenderKey = keySnap
                    onFirstCanvasReady()
                    if (latestRenderTarget.version != reqVer) continue
                }

                // Wait briefly only if no newer slider tick arrives before rendering full-res settle buffer
                delay(if (isInteractive) 120L else 16L)
                if (latestRenderTarget.version != reqVer) continue

                val settleProj = latestRenderTarget.state
                val settleKey = latestRenderTarget.contentKey
                var settleSlot = staticBufIdx % 3
                if (staticBufRing[settleSlot] === staticCanvasBitmap) settleSlot = (settleSlot + 1) % 3
                staticBufIdx = settleSlot + 1
                val displayedSnap = staticCanvasBitmap
                val builtBmp = kotlinx.coroutines.withContext(DeviceTierManager.effectWorkerDispatcher) {
                    val maxSide = maxOf(settleProj.canvasWidth, settleProj.canvasHeight).coerceAtLeast(1)
                    val cap = DeviceTierManager.maxEffectEdgePx.toFloat()
                    val s = (cap / maxSide).coerceAtMost(1f)
                    val bw = (settleProj.canvasWidth * s).roundToInt().coerceAtLeast(32)
                    val bh = (settleProj.canvasHeight * s).roundToInt().coerceAtLeast(32)
                    var offBmp = staticBufRing[settleSlot]
                    val wantCfg = if (settleProj.background !is CanvasBackground.Transparent && DeviceTierManager.isLowRamTier) {
                        AndroidBitmap.Config.RGB_565
                    } else AndroidBitmap.Config.ARGB_8888
                    if (offBmp == null || offBmp.isRecycled || offBmp.width != bw || offBmp.height != bh || offBmp.config != wantCfg || offBmp === displayedSnap) {
                        offBmp?.takeIf { it !== displayedSnap && !it.isRecycled }?.recycle()
                        offBmp = AndroidBitmap.createBitmap(bw, bh, wantCfg)
                        staticBufRing[settleSlot] = offBmp
                    }
                    val off = android.graphics.Canvas(offBmp)
                    if (wantCfg == AndroidBitmap.Config.ARGB_8888) {
                        off.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
                    } else {
                        off.drawColor(android.graphics.Color.WHITE)
                    }
                    val fitScale = bw.toFloat() / settleProj.canvasWidth.coerceAtLeast(1)
                    off.scale(fitScale, fitScale)
                    CanvasRenderer.renderProject(
                        canvas = off,
                        state = settleProj,
                        bitmapMaxDim = DeviceTierManager.maxEffectEdgePx,
                        synchronous = false,
                        viewportZoom = maxOf(1f, fitScale * density.density * 0.65f),
                        displayDensity = density.density
                    )
                    offBmp
                }
                if (latestRenderTarget.version == reqVer) {
                    staticCanvasBitmap = builtBmp
                    staticRenderKey = settleKey
                    settledVer = reqVer
                }
            } else {
                renderSignal.first { v -> v != renderedVer || v != settledVer }
            }
        }
    }

    // Async off-main-thread high-detail viewport tile when zoomed > 1.25x (never blocks Canvas.onDraw!)
    LaunchedEffect(renderContentKey, refinedZoomRevision, isZoomPanGestureActive, viewportSize) {
        if (userZoom <= 1.25f || isZoomPanGestureActive || viewportSize.width <= 0 || viewportSize.height <= 0) {
            if (userZoom <= 1.25f) {
                zoomedStaticBitmap = null
                zoomedStaticRect = null
                zoomedStaticContentKey = null
                zoomedStaticRevision = -1
                zoomedStaticZoomPct = -1
            }
            return@LaunchedEffect
        }
        val renderProj = if (hideTracedId != null) {
            project.copy(layers = project.layers.map { if (it.id == hideTracedId) it.withCommon(isVisible = false) else it })
        } else project
        if (CanvasRenderer.canRenderDirectVectorFast(renderProj)) {
            zoomedStaticBitmap = null
            zoomedStaticRect = null
            zoomedStaticContentKey = null
            return@LaunchedEffect
        }
        val cwF = renderProj.canvasWidth.toFloat().coerceAtLeast(1f)
        val chF = renderProj.canvasHeight.toFloat().coerceAtLeast(1f)
        val totalScaleSnap = curTotalScale()
        val artOriginSnap = curArtboardOrigin()
        val invScale = 1f / totalScaleSnap.coerceAtLeast(0.01f)
        val visRect = android.graphics.RectF(
            ((-artOriginSnap.x) * invScale).coerceIn(0f, cwF),
            ((-artOriginSnap.y) * invScale).coerceIn(0f, chF),
            ((viewportSize.width.toFloat() - artOriginSnap.x) * invScale).coerceIn(0f, cwF),
            ((viewportSize.height.toFloat() - artOriginSnap.y) * invScale).coerceIn(0f, chF)
        )
        if (visRect.width() < 8f || visRect.height() < 8f) return@LaunchedEffect
        val revSnap = refinedZoomRevision
        val zoomPctSnap = (userZoom * 100f).roundToInt()
        val curZoom = userZoom
        val built = kotlinx.coroutines.withContext(DeviceTierManager.effectWorkerDispatcher) {
            val tileMax = DeviceTierManager.maxTileEdgePx
            val outW = (visRect.width() * totalScaleSnap).roundToInt().coerceIn(64, minOf(viewportSize.width, tileMax))
            val outH = (visRect.height() * totalScaleSnap).roundToInt().coerceIn(64, minOf(viewportSize.height, tileMax))
            val bmp = AndroidBitmap.createBitmap(outW, outH, AndroidBitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(bmp)
            c.scale(outW / visRect.width().coerceAtLeast(1f), outH / visRect.height().coerceAtLeast(1f))
            c.translate(-visRect.left, -visRect.top)
            val zoomMaxDim = (maxOf(renderProj.canvasWidth, renderProj.canvasHeight) * curZoom * density.density)
                .roundToInt().coerceIn(DeviceTierManager.maxTileEdgePx, DeviceTierManager.maxEffectEdgePx)
            CanvasRenderer.renderProject(
                canvas = c,
                state = renderProj,
                bitmapMaxDim = zoomMaxDim,
                synchronous = false,
                viewportZoom = curZoom,
                visibleCanvasRect = visRect,
                displayDensity = density.density,
                isZoomSettled = true
            )
            bmp
        }
        zoomedStaticBitmap = built
        zoomedStaticRect = visRect
        zoomedStaticContentKey = renderContentKey
        zoomedStaticRevision = revSnap
        zoomedStaticZoomPct = zoomPctSnap
    }

    val dragCacheContentKey = remember(
        project.projectId,
        project.canvasWidth,
        project.canvasHeight,
        project.background,
        project.globalEffects,
        previewRevision,
        filterRevision,
        material3dRevision,
        embossRevision,
        decodeRevision,
        fontRevision,
        hideTracedId,
        project.layers.map { it.withTransform(0f, 0f, 1f, 1f, 0f) }
    ) {
        listOf(
            project.projectId,
            project.canvasWidth,
            project.canvasHeight,
            project.background,
            project.globalEffects,
            previewRevision,
            filterRevision,
            material3dRevision,
            embossRevision,
            decodeRevision,
            fontRevision,
            hideTracedId,
            project.layers.map { it.withTransform(0f, 0f, 1f, 1f, 0f) }
        )
    }

    // Background pre-warm of 3-tier drag cache for selected layer (0ms instant drag start!)
    LaunchedEffect(project.selectedLayerId, dragCacheContentKey, isZoomMode, isDrawMode) {
        val existingPrep = preparedDragCache
        if (existingPrep != null && existingPrep.contentKey != dragCacheContentKey) {
            preparedDragCache = null
            if (existingPrep !== dragCache) existingPrep.recycle()
        }
        val selId = project.selectedLayerId
        if (selId == null || isZoomMode || isDrawMode) {
            val oldPrep = preparedDragCache
            preparedDragCache = null
            if (oldPrep != null && oldPrep !== dragCache) oldPrep.recycle()
            return@LaunchedEffect
        }
        val sel = project.layers.firstOrNull { it.id == selId }
        delay(16L)
        if (liveGestureLayerId != null || dragCacheBuildJob?.isActive == true) return@LaunchedEffect
        val projSnap = project
        val ckSnap = dragCacheContentKey
        val built = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching {
                val selNow = projSnap.layers.firstOrNull { it.id == selId }
                val cap = if (BitmapUtils.isLowRamDevice) {
                    if (selNow is TextLayer) 896 else 768
                } else {
                    if (selNow is TextLayer) 1280 else 1024
                }
                CanvasRenderer.buildThreeTierDragCache(
                    projSnap,
                    selId,
                    cap,
                    contentKey = ckSnap
                )
            }.getOrNull()
        }
        if (built != null) {
            val oldPrep = preparedDragCache
            preparedDragCache = built
            if (oldPrep != null && oldPrep !== dragCache && oldPrep !== built) {
                oldPrep.recycle()
            }
        }
    }

    // Read strictly inside draw/effects so slider scrubs trigger 0 recompositions of CanvasWorkspace
    var sliderLiveState by remember(project.projectId) { mutableStateOf<LiveTransformPreview?>(null) }
    val currentDragCacheContentKey by rememberUpdatedState(dragCacheContentKey)

    fun finalizeSliderSnapshot(prev: LiveTransformPreview) {
        dragCacheBuildJob?.cancel()
        val activeCacheToDispose = dragCache ?: preparedDragCache?.takeIf { it.layerId == prev.layerId }
        val prepCacheToDispose = preparedDragCache
        if (activeCacheToDispose != null &&
            activeCacheToDispose.layerId == prev.layerId &&
            !activeCacheToDispose.belowBitmap.isRecycled &&
            !activeCacheToDispose.aboveBitmap.isRecycled &&
            !activeCacheToDispose.activeBitmap.isRecycled
        ) {
            val bw = activeCacheToDispose.belowBitmap.width.coerceAtLeast(32)
            val bh = activeCacheToDispose.belowBitmap.height.coerceAtLeast(32)
            var snapBmp = commitSnapBitmap
            if (snapBmp == null || snapBmp.isRecycled || snapBmp.width != bw || snapBmp.height != bh) {
                snapBmp?.let { if (!it.isRecycled) it.recycle() }
                snapBmp = AndroidBitmap.createBitmap(bw, bh, AndroidBitmap.Config.ARGB_8888)
                commitSnapBitmap = snapBmp
            }
            val sc = android.graphics.Canvas(snapBmp)
            sc.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
            val projNow = currentProject
            sc.scale(
                bw.toFloat() / projNow.canvasWidth.coerceAtLeast(1),
                bh.toFloat() / projNow.canvasHeight.coerceAtLeast(1)
            )
            CanvasRenderer.renderWithDragCache(
                sc,
                projNow,
                activeCacheToDispose,
                prev.x,
                prev.y,
                prev.scaleX,
                prev.scaleY,
                prev.rotation
            )
            staticCanvasBitmap = snapBmp
        }
        dragCache = null
        dragCacheUnavailable = false
        preparedDragCache = null
        activeCacheToDispose?.recycle()
        if (prepCacheToDispose != null && prepCacheToDispose !== activeCacheToDispose) {
            prepCacheToDispose.recycle()
        }
    }

    LaunchedEffect(project.projectId, liveTransformFlow) {
        if (liveTransformFlow != null) {
            var prev: LiveTransformPreview? = null
            liveTransformFlow.collect { raw ->
                val next = raw?.takeIf { liveGestureLayerId == null }
                if (prev != null && next == null && liveGestureLayerId == null) {
                    finalizeSliderSnapshot(prev!!)
                }
                prev = next
                sliderLiveState = next
            }
        }
    }

    LaunchedEffect(project.projectId, liveTransform) {
        if (liveTransformFlow == null) {
            val prev = sliderLiveState
            val next = liveTransform?.takeIf { liveGestureLayerId == null }
            if (prev != null && next == null && liveGestureLayerId == null) {
                finalizeSliderSnapshot(prev)
            }
            sliderLiveState = next
        }
    }

    LaunchedEffect(project.projectId) {
        snapshotFlow { sliderLiveState?.layerId }
            .distinctUntilChanged()
            .collect { targetId ->
                if (targetId == null) return@collect
                dragCacheUnavailable = false
                val ckSnap = currentDragCacheContentKey
                val warm = preparedDragCache
                if (warm != null && warm.layerId == targetId && warm.contentKey == ckSnap &&
                    !warm.belowBitmap.isRecycled && !warm.aboveBitmap.isRecycled && !warm.activeBitmap.isRecycled
                ) {
                    dragCache = warm
                    return@collect
                }
                dragCacheBuildJob?.cancel()
                val projSnap = currentProject
                dragCacheBuildJob = scope.launch {
                    val built = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        runCatching {
                            val sel = projSnap.layers.firstOrNull { it.id == targetId }
                            val cap = if (BitmapUtils.isLowRamDevice) {
                                if (sel is TextLayer) 896 else 768
                            } else {
                                if (sel is TextLayer) 1280 else 1024
                            }
                            CanvasRenderer.buildThreeTierDragCache(projSnap, targetId, cap, contentKey = ckSnap)
                        }.getOrNull()
                    }
                    if (built != null) {
                        val oldPrep = preparedDragCache
                        preparedDragCache = built
                        if (sliderLiveState?.layerId == targetId) {
                            dragCache = built
                        }
                        if (oldPrep != null && oldPrep !== dragCache && oldPrep !== built) {
                            oldPrep.recycle()
                        }
                    } else if (sliderLiveState?.layerId == targetId) {
                        dragCacheUnavailable = true
                    }
                }
            }
    }

    fun applyPinchZoomAndPan(zoomFactor: Float, panDelta: Offset, centroid: Offset) {
        val vpNow = currentViewport
        if (vpNow.width <= 0 || vpNow.height <= 0) return
        val projNow = currentProject
        val bScale = currentBaseScale
        val oldZoom = currentZoom.coerceIn(1.0f, 8.0f)
        val safeFactor = if (zoomFactor.isFinite() && zoomFactor > 0.01f) zoomFactor.coerceIn(0.15f, 6f) else 1f
        val safePanX = if (panDelta.x.isFinite()) panDelta.x else 0f
        val safePanY = if (panDelta.y.isFinite()) panDelta.y else 0f
        val safeCentX = if (centroid.x.isFinite()) centroid.x else vpNow.width / 2f
        val safeCentY = if (centroid.y.isFinite()) centroid.y else vpNow.height / 2f
        val minZoom = 1.0f
        val maxZoom = 8.0f
        val newZoom = (oldZoom * safeFactor).coerceIn(minZoom, maxZoom)
        val ratio = if (oldZoom > 0.0001f) newZoom / oldZoom else 1f
        val vpCenter = Offset(vpNow.width / 2f, vpNow.height / 2f)
        val focal = Offset(safeCentX - vpCenter.x, safeCentY - vpCenter.y)

        val scaledW = projNow.canvasWidth * bScale * newZoom
        val scaledH = projNow.canvasHeight * bScale * newZoom
        val zoomProgress = ((newZoom - minZoom) / 0.15f).coerceIn(0f, 1f)
        val boundX = maxOf(vpNow.width * 0.25f, (scaledW - vpNow.width * 0.35f) * 0.5f + 48f) * zoomProgress
        val boundY = maxOf(vpNow.height * 0.25f, (scaledH - vpNow.height * 0.35f) * 0.5f + 48f) * zoomProgress

        if (newZoom <= 1.001f) {
            userZoom = minZoom
            userPan = Offset.Zero
        } else {
            val curPan = currentPanOffset
            userZoom = newZoom
            userPan = Offset(
                x = ((curPan.x - focal.x) * ratio + focal.x + safePanX).coerceIn(-boundX, boundX),
                y = ((curPan.y - focal.y) * ratio + focal.y + safePanY).coerceIn(-boundY, boundY)
            )
        }
    }

    fun animateZoomTo(targetZoom: Float, focalScreen: Offset? = null) {
        val clamped = targetZoom.coerceIn(1.0f, 8.0f)
        val vpNow = currentViewport
        if (vpNow.width <= 0 || vpNow.height <= 0) return
        zoomAnimJob?.cancel()
        val startZ = currentZoom.coerceIn(1.0f, 8.0f)
        val startPan = if (startZ <= 1.001f) Offset.Zero else currentPanOffset
        val vpCenter = Offset(vpNow.width / 2f, vpNow.height / 2f)
        val focal = (focalScreen ?: vpCenter) - vpCenter
        val ratio = if (startZ > 0.0001f) clamped / startZ else 1f
        val endPan = if (clamped <= 1.005f) {
            Offset.Zero
        } else {
            val projNow = currentProject
            val bScale = currentBaseScale
            val scaledW = projNow.canvasWidth * bScale * clamped
            val scaledH = projNow.canvasHeight * bScale * clamped
            val boundX = maxOf(vpNow.width * 0.25f, (scaledW - vpNow.width * 0.35f) * 0.5f + 48f)
            val boundY = maxOf(vpNow.height * 0.25f, (scaledH - vpNow.height * 0.35f) * 0.5f + 48f)
            Offset(
                x = ((startPan.x - focal.x) * ratio + focal.x).coerceIn(-boundX, boundX),
                y = ((startPan.y - focal.y) * ratio + focal.y).coerceIn(-boundY, boundY)
            )
        }
        zoomAnimJob = scope.launch {
            val anim = Animatable(0f)
            anim.animateTo(1f, tween(180, easing = FastOutSlowInEasing)) {
                val t = value
                val nextZ = (startZ + (clamped - startZ) * t).coerceIn(1.0f, 8.0f)
                userZoom = nextZ
                userPan = if (nextZ <= 1.001f) Offset.Zero else Offset(
                    x = startPan.x + (endPan.x - startPan.x) * t,
                    y = startPan.y + (endPan.y - startPan.y) * t
                )
            }
            userZoom = clamped
            userPan = if (clamped <= 1.001f) Offset.Zero else endPan
        }
    }

    val selectionBoxPath = remember { Path() }
    val scratchOverlayPath = remember { Path() }
    val perspLoupePaint = remember(density) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = with(density) { 9.5.sp.toPx() }
            textAlign = AndroidPaint.Align.CENTER
        }
    }
    val chainBadgePaint = remember(density) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = with(density) { 9.sp.toPx() }
            textAlign = AndroidPaint.Align.CENTER
            isFakeBoldText = true
        }
    }
    val rulerLabelPaint = remember(density) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFCCCCCC.toInt()
            textSize = with(density) { 8.5.dp.toPx() }
        }
    }
    val checkerTilePx = with(density) { 8.dp.toPx().roundToInt().coerceAtLeast(4) }
    val checkerPaint = remember(checkerTilePx) {
        val tile = AndroidBitmap.createBitmap(checkerTilePx * 2, checkerTilePx * 2, AndroidBitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(tile)
        val pWhite = AndroidPaint().apply { color = 0xFFFFFFFF.toInt() }
        val pGrey = AndroidPaint().apply { color = 0xFFE6E6E6.toInt() }
        c.drawRect(0f, 0f, checkerTilePx * 2f, checkerTilePx * 2f, pGrey)
        c.drawRect(0f, 0f, checkerTilePx.toFloat(), checkerTilePx.toFloat(), pWhite)
        c.drawRect(checkerTilePx.toFloat(), checkerTilePx.toFloat(), checkerTilePx * 2f, checkerTilePx * 2f, pWhite)
        AndroidPaint().apply {
            shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(LumaColors.WorkspaceBg)
            .onSizeChanged { viewportSize = it }
    ) {
        val layerInteractionModifier = when {
            isZoomMode || isEraseLoupeActive -> Modifier
            isDrawMode -> Modifier.systemGestureExclusion()
                .pointerInput(
                drawColor, drawSize, drawIsEraser,
                drawSmoothness, drawFillInside, drawIsDashed, drawIsNeon, drawNeonRadius,
                project.selectedLayerId
            ) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val firstCanvas = Offset(
                        (down.position.x - curArtboardOrigin().x) / curTotalScale(),
                        (down.position.y - curArtboardOrigin().y) / curTotalScale()
                    )
                    var pts = listOf(StrokePoint(firstCanvas.x, firstCanvas.y))
                    activeStrokePoints = pts

                    try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        if (change.positionChanged()) {
                            change.consume()
                            val c = Offset(
                                (change.position.x - curArtboardOrigin().x) / curTotalScale(),
                                (change.position.y - curArtboardOrigin().y) / curTotalScale()
                            )
                            val last = pts.last()
                            if (hypot(c.x - last.x, c.y - last.y) > 2f) {
                                pts = pts + StrokePoint(c.x, c.y)
                                activeStrokePoints = pts
                            }
                        }
                    }

                    onCommitDrawStroke(
                        DrawStroke(
                            points = pts,
                            color = drawColor,
                            width = drawSize,
                            isEraser = drawIsEraser,
                            smoothness = drawSmoothness,
                            fillInside = drawFillInside,
                            isDashed = drawIsDashed,
                            isNeon = drawIsNeon,
                            neonRadius = drawNeonRadius
                        )
                    )
                    } finally {
                        isZoomPanGestureActive = false
                        activeStrokePoints = emptyList()
                    }
                }
            }
            else -> Modifier.systemGestureExclusion()
                .pointerInput(project.projectId) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downScreen = down.position
                    val proj = currentProject
                    val layersNow = currentLayers
                    val selectedLayerIdNow = currentSelectedLayerId
                    val gestureStartToken = gestureResetToken
                    val cw = proj.canvasWidth.toFloat()
                    val ch = proj.canvasHeight.toFloat()

                    fun toCanvas(p: Offset): Offset {
                        val o = curArtboardOrigin()
                        val s = curTotalScale().coerceAtLeast(0.001f)
                        return Offset((p.x - o.x) / s, (p.y - o.y) / s)
                    }

                    fun toScreen(p: Offset): Offset {
                        val o = curArtboardOrigin()
                        val s = curTotalScale()
                        return Offset(o.x + p.x * s, o.y + p.y * s)
                    }

                    val selected = selectedLayerIdNow?.let { sid -> layersNow.firstOrNull { it.id == sid } }
                    var mode = ActiveHandle.NONE
                    var activeLayer: CanvasLayer? = null
                    var activeGuideIdx = -1
                    var activeBezierIdx = -1
                    var activeBezierLayerNodeIdx = -1
                    var activeWrapEdgeNodeIdx = -1

                    // 0-wrap-edge. Edge wrap polygon contour node drag (only while object is selected)
                    if (mode == ActiveHandle.NONE && !currentPreviewMode && selected != null) {
                        val wrapModeSel = when (selected) {
                            is ImageLayer -> selected.textWrapMode
                            is ShapeLayer -> selected.textWrapMode
                            is VectorLayer -> selected.textWrapMode
                            is BezierLayer -> selected.textWrapMode
                            else -> TextWrapMode.NONE
                        }
                        if (wrapModeSel == TextWrapMode.EDGE) {
                            val pts = when (selected) {
                                is ImageLayer -> selected.textWrapEdgePoints
                                is ShapeLayer -> selected.textWrapEdgePoints
                                is VectorLayer -> selected.textWrapEdgePoints
                                is BezierLayer -> selected.textWrapEdgePoints
                                else -> emptyList()
                            }.ifEmpty { org.lumalab.app.engine.TextWrapEngine.defaultEdgePoints() }
                            val lw = (selected.width * abs(selected.scaleX)).coerceAtLeast(1f)
                            val lh = (selected.height * abs(selected.scaleY)).coerceAtLeast(1f)
                            val rRad = Math.toRadians(selected.rotation.toDouble())
                            val rCos = cos(rRad).toFloat(); val rSin = sin(rRad).toFloat()
                            val hitR = with(density) { 22.dp.toPx() }
                            pts.forEachIndexed { idx, pt ->
                                val lx = (pt.x - 0.5f) * lw
                                val ly = (pt.y - 0.5f) * lh
                                val scr = toScreen(Offset(selected.x + lx * rCos - ly * rSin, selected.y + lx * rSin + ly * rCos))
                                if (hypot(downScreen.x - scr.x, downScreen.y - scr.y) <= hitR) {
                                    mode = ActiveHandle.WRAP_EDGE_NODE
                                    activeWrapEdgeNodeIdx = idx
                                    activeLayer = selected
                                }
                            }
                        }
                    }

                    // 0-grid. Grid Edit Mode pauses layer selection/dragging so grid lines drag cleanly (20.dp hit slop)
                    if (currentGridOn && currentGridEditMode) {
                        val orig = curArtboardOrigin()
                        val sc = curTotalScale()
                        var bestDist = gridEditHitPx
                        var bestIsH = true
                        var bestIdx = -1
                        currentGridCfg.horizontalGuides.forEachIndexed { idx, frac ->
                            val gy = orig.y + frac * ch * sc
                            val d = abs(downScreen.y - gy)
                            if (d <= bestDist) {
                                bestDist = d; bestIsH = true; bestIdx = idx
                            }
                        }
                        currentGridCfg.verticalGuides.forEachIndexed { idx, frac ->
                            val gx = orig.x + frac * cw * sc
                            val d = abs(downScreen.x - gx)
                            if (d <= bestDist) {
                                bestDist = d; bestIsH = false; bestIdx = idx
                            }
                        }
                        if (bestIdx >= 0) {
                            mode = if (bestIsH) ActiveHandle.GUIDE_H else ActiveHandle.GUIDE_V
                            activeGuideIdx = bestIdx
                            onSelectGuide(if (bestIsH) SelectedGuide.Horizontal(bestIdx) else SelectedGuide.Vertical(bestIdx))
                        } else {
                            onSelectGuide(null)
                        }
                    }

                    // 0-ruler-spawn. Dragging out from top or left Ruler Bar spawns a NEW unlimited guide
                    if (mode == ActiveHandle.NONE && currentRulerOn && !(currentGridOn && currentGridEditMode)) {
                        val orig = curArtboardOrigin()
                        val sc = curTotalScale().coerceAtLeast(0.001f)
                        if (downScreen.y <= rulerHitPx && downScreen.x > rulerCornerPx) {
                            val frac = ((downScreen.y - orig.y) / (ch * sc)).coerceIn(0.0f, 1.0f)
                            val newIdx = onAddRulerGuide(true, frac)
                            mode = ActiveHandle.RULER_GUIDE_H
                            activeGuideIdx = newIdx
                            draggedRulerGuide = Triple(true, newIdx, frac)
                            draggedRulerDeleteCue = downScreen.y <= rulerThickPx
                            draggedRulerScreenPos = downScreen
                        } else if (downScreen.x <= rulerHitPx && downScreen.y > rulerCornerPx) {
                            val frac = ((downScreen.x - orig.x) / (cw * sc)).coerceIn(0.0f, 1.0f)
                            val newIdx = onAddRulerGuide(false, frac)
                            mode = ActiveHandle.RULER_GUIDE_V
                            activeGuideIdx = newIdx
                            draggedRulerGuide = Triple(false, newIdx, frac)
                            draggedRulerDeleteCue = downScreen.x <= rulerThickPx
                            draggedRulerScreenPos = downScreen
                        }
                    }

                    // 0a-filter. Selective Filter Brush painting
                    if (mode == ActiveHandle.NONE && !(currentGridOn && currentGridEditMode) && currentFilterBrushInteractive && (currentFilterBrushGlobal || selected != null)) {
                        mode = ActiveHandle.FILTER_BRUSH_STROKE
                        activeLayer = selected
                        liveBrushPointerScreen = downScreen
                    }

                    // 0. Interactive Liquify finger warp when Liquify filter is open
                    if (mode == ActiveHandle.NONE && currentLiquifyInteractive && selected != null) {
                        mode = ActiveHandle.LIQUIFY_STROKE
                        activeLayer = selected
                    }

                    // 0p. Photoshop-style Free Transform pins (Free Distort, Perspective, Skew, 4x4 Free Warp Mesh)
                    var perspStartConfig = PerspectiveConfig()
                    if (mode == ActiveHandle.NONE && currentPerspectiveMode && selected != null && !selected.isLocked) {
                        val p = selected.perspective
                        perspStartConfig = p
                        val lw = selected.width.coerceAtLeast(1f)
                        val lh = if (selected is TextLayer) {
                            maxOf(selected.height, CanvasRenderer.measureTextLayerHeight(selected))
                        } else selected.height.coerceAtLeast(1f)
                        val rad = Math.toRadians(selected.rotation.toDouble())
                        val cs = cos(rad).toFloat(); val sn = sin(rad).toFloat()
                        fun perspPinScreen(nx: Float, ny: Float): Offset {
                            val lx = (-0.5f + nx) * lw * selected.scaleX
                            val ly = (-0.5f + ny) * lh * selected.scaleY
                            val cx = selected.x + lx * cs - ly * sn
                            val cy = selected.y + lx * sn + ly * cs
                            return toScreen(Offset(cx, cy))
                        }
                        val pinHitR = with(density) { 36.dp.toPx() }
                        if (p.mode == PerspectiveMode.FREE_WARP) {
                            val mesh = p.resolvedMeshPoints()
                            var bestIdx = -1
                            var bestDist = pinHitR
                            for (mIdx in 0 until 16) {
                                val ptS = perspPinScreen(mesh[mIdx * 2], mesh[mIdx * 2 + 1])
                                val d = hypot(downScreen.x - ptS.x, downScreen.y - ptS.y)
                                if (d <= bestDist) {
                                    bestDist = d
                                    bestIdx = mIdx
                                }
                            }
                            if (bestIdx >= 0) {
                                mode = ActiveHandle.PERSPECTIVE_MESH
                                activeWarpMeshIdx = bestIdx
                                activeLayer = selected
                                activePerspPin = mode
                                livePerspDragScreen = downScreen
                            }
                        } else {
                            val tlS = perspPinScreen(p.tlX, p.tlY)
                            val trS = perspPinScreen(p.trX, p.trY)
                            val brS = perspPinScreen(p.brX, p.brY)
                            val blS = perspPinScreen(p.blX, p.blY)
                            when {
                                hypot(downScreen.x - tlS.x, downScreen.y - tlS.y) <= pinHitR -> {
                                    mode = ActiveHandle.PERSPECTIVE_TL; activeLayer = selected; activePerspPin = mode; livePerspDragScreen = tlS
                                }
                                hypot(downScreen.x - trS.x, downScreen.y - trS.y) <= pinHitR -> {
                                    mode = ActiveHandle.PERSPECTIVE_TR; activeLayer = selected; activePerspPin = mode; livePerspDragScreen = trS
                                }
                                hypot(downScreen.x - brS.x, downScreen.y - brS.y) <= pinHitR -> {
                                    mode = ActiveHandle.PERSPECTIVE_BR; activeLayer = selected; activePerspPin = mode; livePerspDragScreen = brS
                                }
                                hypot(downScreen.x - blS.x, downScreen.y - blS.y) <= pinHitR -> {
                                    mode = ActiveHandle.PERSPECTIVE_BL; activeLayer = selected; activePerspPin = mode; livePerspDragScreen = blS
                                }
                                p.mode == PerspectiveMode.SKEW -> {
                                    val tMid = Offset((tlS.x + trS.x) / 2f, (tlS.y + trS.y) / 2f)
                                    val rMid = Offset((trS.x + brS.x) / 2f, (trS.y + brS.y) / 2f)
                                    val bMid = Offset((blS.x + brS.x) / 2f, (blS.y + brS.y) / 2f)
                                    val lMid = Offset((tlS.x + blS.x) / 2f, (tlS.y + blS.y) / 2f)
                                    when {
                                        hypot(downScreen.x - tMid.x, downScreen.y - tMid.y) <= pinHitR -> {
                                            mode = ActiveHandle.PERSPECTIVE_EDGE_T; activeLayer = selected; activePerspPin = mode; livePerspDragScreen = tMid
                                        }
                                        hypot(downScreen.x - rMid.x, downScreen.y - rMid.y) <= pinHitR -> {
                                            mode = ActiveHandle.PERSPECTIVE_EDGE_R; activeLayer = selected; activePerspPin = mode; livePerspDragScreen = rMid
                                        }
                                        hypot(downScreen.x - bMid.x, downScreen.y - bMid.y) <= pinHitR -> {
                                            mode = ActiveHandle.PERSPECTIVE_EDGE_B; activeLayer = selected; activePerspPin = mode; livePerspDragScreen = bMid
                                        }
                                        hypot(downScreen.x - lMid.x, downScreen.y - lMid.y) <= pinHitR -> {
                                            mode = ActiveHandle.PERSPECTIVE_EDGE_L; activeLayer = selected; activePerspPin = mode; livePerspDragScreen = lMid
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 0a. Photoshop Pen Tool Suite on BezierLayer (0=DirectSelect, 1=Pen, 2=DeletePt, 3=Freeform, 4=AddPtOnSegment, 5=ConvertPt)
                    if (mode == ActiveHandle.NONE && currentBezierLayerEdit && selected is BezierLayer) {
                        val lw = (selected.width * abs(selected.scaleX)).coerceAtLeast(1f)
                        val lh = (selected.height * abs(selected.scaleY)).coerceAtLeast(1f)
                        val layerLeft = selected.x - lw / 2f
                        val layerTop = selected.y - lh / 2f
                        fun nodeScr(nx: Float, ny: Float) = toScreen(Offset(layerLeft + nx * lw, layerTop + ny * lh))
                        fun screenToBezierNorm(scr: Offset): Offset {
                            val c = toCanvas(scr)
                            return Offset(((c.x - layerLeft) / lw).coerceIn(-0.25f, 1.25f), ((c.y - layerTop) / lh).coerceIn(-0.25f, 1.25f))
                        }

                        when (currentBezierEditAction) {
                            // 1 = Photoshop Pen Tool (Tap = straight corner, Tap & Drag = pull smooth Bezier handles)
                            1 -> {
                                val norm = screenToBezierNorm(downScreen)
                                val newNode = BezierNode(
                                    x = norm.x, y = norm.y,
                                    c1x = norm.x, c1y = norm.y,
                                    c2x = norm.x, c2y = norm.y,
                                    isSmooth = false
                                )
                                val newIdx = selected.nodes.size
                                onUpdateBezierLayer { bl -> bl.copy(nodes = bl.nodes + newNode) }
                                onSelectBezierNode(newIdx)
                                mode = ActiveHandle.BEZIER_PEN_DRAG_NEW
                                activeBezierLayerNodeIdx = newIdx
                                activeLayer = selected
                            }
                            // 2 = Delete Anchor Point Tool
                            2 -> {
                                selected.nodes.forEachIndexed { idx, n ->
                                    val scr = nodeScr(n.x, n.y)
                                    if (hypot(downScreen.x - scr.x, downScreen.y - scr.y) <= handleHitRadiusPx && selected.nodes.size > 2) {
                                        onUpdateBezierLayer { bl ->
                                            bl.copy(nodes = bl.nodes.filterIndexed { i, _ -> i != idx })
                                        }
                                        onSelectBezierNode(null)
                                        down.consume()
                                        return@awaitEachGesture
                                    }
                                }
                            }
                            // 3 = Freeform Pen Tool (Draw smoothly -> auto-fit Bezier anchor points)
                            3 -> {
                                val startNorm = screenToBezierNorm(downScreen)
                                freeformPenNormPts = listOf(startNorm)
                                mode = ActiveHandle.BEZIER_FREEFORM_DRAW
                                activeLayer = selected
                            }
                            // 4 = Add Anchor Point Tool (Insert directly on nearest path segment)
                            4 -> {
                                val norm = screenToBezierNorm(downScreen)
                                if (selected.nodes.size >= 2) {
                                    var bestInsertIdx = selected.nodes.size
                                    var bestDist = Float.MAX_VALUE
                                    for (i in 0 until selected.nodes.size - 1) {
                                        val a = selected.nodes[i]
                                        val b = selected.nodes[i + 1]
                                        val d = distPointToSegment(norm.x, norm.y, a.x, a.y, b.x, b.y)
                                        if (d < bestDist) {
                                            bestDist = d
                                            bestInsertIdx = i + 1
                                        }
                                    }
                                    if (selected.isClosed && selected.nodes.size >= 3) {
                                        val a = selected.nodes.last()
                                        val b = selected.nodes.first()
                                        val d = distPointToSegment(norm.x, norm.y, a.x, a.y, b.x, b.y)
                                        if (d < bestDist) {
                                            bestInsertIdx = selected.nodes.size
                                        }
                                    }
                                    val prevN = selected.nodes[(bestInsertIdx - 1).coerceIn(0, selected.nodes.lastIndex)]
                                    val nextN = selected.nodes[bestInsertIdx.coerceIn(0, selected.nodes.lastIndex)]
                                    val tx = (nextN.x - prevN.x) * 0.22f
                                    val ty = (nextN.y - prevN.y) * 0.22f
                                    val inserted = BezierNode(
                                        x = norm.x, y = norm.y,
                                        c1x = norm.x - tx, c1y = norm.y - ty,
                                        c2x = norm.x + tx, c2y = norm.y + ty,
                                        isSmooth = true
                                    )
                                    onUpdateBezierLayer { bl ->
                                        val list = bl.nodes.toMutableList()
                                        list.add(bestInsertIdx.coerceIn(0, list.size), inserted)
                                        bl.copy(nodes = list)
                                    }
                                    onSelectBezierNode(bestInsertIdx)
                                    mode = ActiveHandle.BEZIER_LAYER_ANCHOR
                                    activeBezierLayerNodeIdx = bestInsertIdx
                                    activeLayer = selected
                                }
                            }
                            // 5 = Convert Point Tool (Tap anchor = sharp corner; Drag anchor = smooth handles; Drag handle = break symmetry)
                            5 -> {
                                selected.nodes.forEachIndexed { idx, n ->
                                    val c1Scr = nodeScr(n.c1x, n.c1y)
                                    val c2Scr = nodeScr(n.c2x, n.c2y)
                                    val aScr = nodeScr(n.x, n.y)
                                    when {
                                        hypot(downScreen.x - c1Scr.x, downScreen.y - c1Scr.y) <= handleHitRadiusPx * 1.15f -> {
                                            mode = ActiveHandle.BEZIER_LAYER_C1
                                            activeBezierLayerNodeIdx = idx
                                            activeLayer = selected
                                            onSelectBezierNode(idx)
                                        }
                                        hypot(downScreen.x - c2Scr.x, downScreen.y - c2Scr.y) <= handleHitRadiusPx * 1.15f -> {
                                            mode = ActiveHandle.BEZIER_LAYER_C2
                                            activeBezierLayerNodeIdx = idx
                                            activeLayer = selected
                                            onSelectBezierNode(idx)
                                        }
                                        hypot(downScreen.x - aScr.x, downScreen.y - aScr.y) <= handleHitRadiusPx -> {
                                            mode = ActiveHandle.BEZIER_CONVERT_DRAG
                                            activeBezierLayerNodeIdx = idx
                                            activeLayer = selected
                                            onSelectBezierNode(idx)
                                        }
                                    }
                                }
                            }
                            // 0 = Direct Selection Tool (Move anchors & handles)
                            else -> {
                                selected.nodes.forEachIndexed { idx, n ->
                                    val c1Scr = nodeScr(n.c1x, n.c1y)
                                    val c2Scr = nodeScr(n.c2x, n.c2y)
                                    val aScr = nodeScr(n.x, n.y)
                                    when {
                                        hypot(downScreen.x - c1Scr.x, downScreen.y - c1Scr.y) <= handleHitRadiusPx * 1.15f -> {
                                            mode = ActiveHandle.BEZIER_LAYER_C1
                                            activeBezierLayerNodeIdx = idx
                                            activeLayer = selected
                                            onSelectBezierNode(idx)
                                        }
                                        hypot(downScreen.x - c2Scr.x, downScreen.y - c2Scr.y) <= handleHitRadiusPx * 1.15f -> {
                                            mode = ActiveHandle.BEZIER_LAYER_C2
                                            activeBezierLayerNodeIdx = idx
                                            activeLayer = selected
                                            onSelectBezierNode(idx)
                                        }
                                        hypot(downScreen.x - aScr.x, downScreen.y - aScr.y) <= handleHitRadiusPx -> {
                                            mode = ActiveHandle.BEZIER_LAYER_ANCHOR
                                            activeBezierLayerNodeIdx = idx
                                            activeLayer = selected
                                            onSelectBezierNode(idx)
                                        }
                                    }
                                }
                            }
                        }
                        if (mode == ActiveHandle.NONE) {
                            down.consume()
                            return@awaitEachGesture
                        }
                    }

                    // 0b. Check On-Canvas Mask Edit Handles if Mask Mode is active
                    val selShapeMask = layerShapeMask(selected)
                    val selBezierMask = layerBezierMask(selected)
                    if (mode == ActiveHandle.NONE && currentMaskMode && selected != null && selShapeMask != null && selBezierMask != null) {
                        val lw = (selected.width * abs(selected.scaleX)).coerceAtLeast(1f)
                        val lh = (if (selected is TextLayer) maxOf(selected.height, CanvasRenderer.measureTextLayerHeight(selected)) else selected.height) * abs(selected.scaleY)
                        val effLh = lh.coerceAtLeast(1f)
                        val rRad = Math.toRadians(selected.rotation.toDouble())
                        val rCos = cos(rRad).toFloat(); val rSin = sin(rRad).toFloat()
                        fun maskNormToScreen(nx: Float, ny: Float): Offset {
                            val lx = (nx - 0.5f) * lw
                            val ly = (ny - 0.5f) * effLh
                            return toScreen(Offset(selected.x + lx * rCos - ly * rSin, selected.y + lx * rSin + ly * rCos))
                        }

                        if (currentMaskEditTab == 2) {
                            mode = ActiveHandle.MASK_BRUSH_STROKE
                            activeLayer = selected
                            liveBrushPointerScreen = downScreen
                        } else if (currentBezierMode || currentMaskEditTab == 1) {
                            selBezierMask.points.forEachIndexed { idx, pt ->
                                val scr = maskNormToScreen(pt.x, pt.y)
                                if (hypot(downScreen.x - scr.x, downScreen.y - scr.y) <= handleHitRadiusPx) {
                                    mode = ActiveHandle.BEZIER_PT
                                    activeBezierIdx = idx
                                    activeLayer = selected
                                    onSelectBezierIndex(idx)
                                }
                            }
                        } else if (selShapeMask.type != ShapeMaskType.NONE) {
                            val m = selShapeMask
                            val mCenter = maskNormToScreen(m.centerX, m.centerY)
                            val mResize = maskNormToScreen(m.centerX + m.width / 2f, m.centerY + m.height / 2f)
                            val mFeather = maskNormToScreen(m.centerX, m.centerY - m.height / 2f - m.feather * 0.35f)
                            val mRotate = maskNormToScreen(m.centerX + m.width / 2f, m.centerY - m.height / 2f)
                            when {
                                hypot(downScreen.x - mFeather.x, downScreen.y - mFeather.y) <= handleHitRadiusPx -> {
                                    mode = ActiveHandle.MASK_FEATHER; activeLayer = selected
                                }
                                hypot(downScreen.x - mResize.x, downScreen.y - mResize.y) <= handleHitRadiusPx -> {
                                    mode = ActiveHandle.MASK_RESIZE; activeLayer = selected
                                }
                                hypot(downScreen.x - mRotate.x, downScreen.y - mRotate.y) <= handleHitRadiusPx -> {
                                    mode = ActiveHandle.MASK_ROTATE; activeLayer = selected
                                }
                                hypot(downScreen.x - mCenter.x, downScreen.y - mCenter.y) <= handleHitRadiusPx * 1.3f -> {
                                    mode = ActiveHandle.MASK_MOVE; activeLayer = selected
                                }
                            }
                        }
                    }

                    // 1. Exact PixelLab Selection Handles + Full 24dp Border-Edge Hitboxes (cleanly disambiguated from corner dot & rotate arc)
                    if (mode == ActiveHandle.NONE && selected != null && selected.isVisible && !selected.isLocked) {
                        val corners = computeLayerScreenCorners(selected, ::toScreen)
                        // corners: [0]=TopLeft, [1]=TopRight, [2]=BottomRight, [3]=BottomLeft
                        val topMid = Offset((corners[0].x + corners[1].x) / 2f, (corners[0].y + corners[1].y) / 2f)
                        val rightMid = Offset((corners[1].x + corners[2].x) / 2f, (corners[1].y + corners[2].y) / 2f)
                        val bottomMid = Offset((corners[2].x + corners[3].x) / 2f, (corners[2].y + corners[3].y) / 2f)
                        val leftMid = Offset((corners[3].x + corners[0].x) / 2f, (corners[3].y + corners[0].y) / 2f)
                        val wScreen = hypot(corners[1].x - corners[0].x, corners[1].y - corners[0].y)
                        val hScreen = hypot(corners[2].x - corners[1].x, corners[2].y - corners[1].y)
                        val (rotateHandlePt, _) = computeBottomCenterRotateHandle(corners, topMid, bottomMid, rotateArcOffsetPx)

                        val cornerHandleIdx = if (selected is ShapeLayer) 2 else 3
                        val (cornerHandlePt, _) = computeOutwardCornerHandle(
                            corners, cornerHandleIdx, wScreen, hScreen, smallLayerWThreshPx, smallLayerHThreshPx, smallCornerOffsetPx
                        )
                        val cornerHandleType = if (selected is TextLayer) ActiveHandle.TEXT_FONT_SIZE else ActiveHandle.RESIZE_CORNER

                        val distToCorner = hypot(downScreen.x - cornerHandlePt.x, downScreen.y - cornerHandlePt.y)
                        val distToRotate = hypot(downScreen.x - rotateHandlePt.x, downScreen.y - rotateHandlePt.y)
                        val distBottomEdge = distPointToSegment(downScreen.x, downScreen.y, corners[3].x, corners[3].y, corners[2].x, corners[2].y)

                        val downVec = bottomMid - topMid
                        val downLen = hypot(downVec.x, downVec.y).coerceAtLeast(1f)
                        val outwardPastBottom = ((downScreen.x - bottomMid.x) * downVec.x + (downScreen.y - bottomMid.y) * downVec.y) / downLen

                        val cornerHitRadiusPx = with(density) { 21.dp.toPx() }
                        val edgeBandHalfPx = with(density) { 14.dp.toPx() } // 28dp total band along full edge line

                        var bestHandle = ActiveHandle.NONE
                        var bestDist = handleHitRadiusPx

                        if (distToCorner <= cornerHitRadiusPx) {
                            bestHandle = cornerHandleType
                            bestDist = distToCorner
                        } else if (distToRotate <= handleHitRadiusPx &&
                            (outwardPastBottom >= rotateArcOffsetPx * 0.42f || distToRotate <= distBottomEdge)
                        ) {
                            bestHandle = ActiveHandle.ROTATE
                            bestDist = distToRotate
                        } else {
                            // Full-length edge line hit-testing (anywhere along entire vertical left/right & horizontal bottom lines)
                            val minEdgeLenPx = with(density) { 14.dp.toPx() }
                            val minCrossPx = with(density) { 12.dp.toPx() }
                            val edgeCandidates = ArrayList<Pair<ActiveHandle, Float>>(4)

                            if (hScreen >= minEdgeLenPx && wScreen >= minCrossPx) {
                                val distRight = distPointToSegment(downScreen.x, downScreen.y, corners[1].x, corners[1].y, corners[2].x, corners[2].y)
                                val distLeft = distPointToSegment(downScreen.x, downScreen.y, corners[0].x, corners[0].y, corners[3].x, corners[3].y)
                                when (selected) {
                                    is TextLayer -> {
                                        edgeCandidates.add(ActiveHandle.TEXT_BOX_WIDTH to distRight)
                                        edgeCandidates.add(ActiveHandle.TEXT_BOX_WIDTH_LEFT to distLeft)
                                    }
                                    else -> {
                                        edgeCandidates.add(ActiveHandle.RESIZE_RIGHT to distRight)
                                        edgeCandidates.add(ActiveHandle.RESIZE_LEFT to distLeft)
                                    }
                                }
                            }
                            if (wScreen >= minEdgeLenPx && hScreen >= minCrossPx) {
                                when (selected) {
                                    is TextLayer -> edgeCandidates.add(ActiveHandle.TEXT_BOX_HEIGHT to distBottomEdge)
                                    is ShapeLayer -> {
                                        val distTop = distPointToSegment(downScreen.x, downScreen.y, corners[0].x, corners[0].y, corners[1].x, corners[1].y)
                                        edgeCandidates.add(ActiveHandle.RESIZE_BOTTOM to distBottomEdge)
                                        edgeCandidates.add(ActiveHandle.RESIZE_TOP to distTop)
                                    }
                                    else -> edgeCandidates.add(ActiveHandle.RESIZE_BOTTOM to distBottomEdge)
                                }
                            }

                            var bestEdgeDist = edgeBandHalfPx
                            for ((eHandle, eDist) in edgeCandidates) {
                                if (eDist <= bestEdgeDist) {
                                    bestEdgeDist = eDist
                                    bestHandle = eHandle
                                    bestDist = eDist
                                }
                            }
                        }

                        // Body-drag priority ONLY when touching deep inside tiny boxes (<28dp)
                        if (bestHandle != ActiveHandle.NONE && bestHandle != ActiveHandle.ROTATE &&
                            bestHandle != ActiveHandle.RESIZE_CORNER && bestHandle != ActiveHandle.TEXT_FONT_SIZE
                        ) {
                            val bodyCenter = Offset((corners[0].x + corners[2].x) * 0.5f, (corners[0].y + corners[2].y) * 0.5f)
                            val distToCenter = hypot(downScreen.x - bodyCenter.x, downScreen.y - bodyCenter.y)
                            val isTinyBox = hScreen < 28.dp.toPx() || wScreen < 28.dp.toPx()
                            if (isTinyBox && distToCenter < bestDist && bestDist > 8.dp.toPx()) {
                                bestHandle = ActiveHandle.NONE
                            }
                        }
                        if (bestHandle != ActiveHandle.NONE) {
                            mode = bestHandle
                            activeLayer = selected
                        }
                    }

                    val downCanvas = toCanvas(downScreen)

                    // 2. Check existing Ruler Guides & Layer hit
                    if (mode == ActiveHandle.NONE && !(currentGridOn && currentGridEditMode)) {
                        val minHitCanvas = (minTouchTargetPx / curTotalScale().coerceAtLeast(0.05f)).coerceAtLeast(44f)
                        val rawHit = hitTestLayer3DWith2DFallback(layersNow, downCanvas.x, downCanvas.y, minHitCanvas)
                        val hit = resolveCanvasHitWithGroup(layersNow, rawHit, selected)

                        fun tryHitExistingRulerGuide(): Boolean {
                            if (!currentRulerOn) return false
                            val rHit = 16.dp.toPx()
                            val orig = curArtboardOrigin()
                            val sc = curTotalScale()
                            var bestD = rHit
                            var bestIsH = true
                            var bestIdx = -1
                            currentRulerH.forEachIndexed { idx, frac ->
                                val gy = orig.y + frac * ch * sc
                                val d = abs(downScreen.y - gy)
                                if (d <= bestD) { bestD = d; bestIsH = true; bestIdx = idx }
                            }
                            currentRulerV.forEachIndexed { idx, frac ->
                                val gx = orig.x + frac * cw * sc
                                val d = abs(downScreen.x - gx)
                                if (d <= bestD) { bestD = d; bestIsH = false; bestIdx = idx }
                            }
                            if (bestIdx >= 0) {
                                mode = if (bestIsH) ActiveHandle.RULER_GUIDE_H else ActiveHandle.RULER_GUIDE_V
                                activeGuideIdx = bestIdx
                                val curFrac = if (bestIsH) currentRulerH[bestIdx] else currentRulerV[bestIdx]
                                onSelectRulerGuide(if (bestIsH) SelectedRulerGuide.Horizontal(bestIdx) else SelectedRulerGuide.Vertical(bestIdx))
                                draggedRulerGuide = Triple(bestIsH, bestIdx, curFrac)
                                draggedRulerDeleteCue = false
                                draggedRulerScreenPos = downScreen
                                return true
                            }
                            return false
                        }

                        val nearRulerEdge = currentRulerOn && (downScreen.x <= rulerHitPx + 24.dp.toPx() || downScreen.y <= rulerHitPx + 24.dp.toPx())
                        val hitIsSelected = hit != null && selected != null && hit.id == selected.id

                        val hasModalToolLock = currentToolActive && currentActiveTool != ToolKey.NONE ||
                            currentToolActive
                        if (hasModalToolLock) {
                            // Tool-Lock: tapping/dragging empty space or other layers MUST NEVER deselect or dismiss the active tool
                            if (hitIsSelected) {
                                mode = ActiveHandle.MOVE
                                activeLayer = hit
                            }
                        } else if ((nearRulerEdge || !hitIsSelected) && tryHitExistingRulerGuide()) {
                            // Reposition existing ruler guide cleanly
                        } else if (hit != null) {
                            onSelectLayer(hit.id)
                            onSelectRulerGuide(null)
                            mode = ActiveHandle.MOVE
                            activeLayer = hit
                        } else {
                            onSelectLayer(null)
                            onSelectRulerGuide(null)
                        }
                    }

                    val target = activeLayer
                    var moved = false
                    var moveOriginScreen = downScreen
                    var lockedSnapV: Float? = null
                    var lockedSnapH: Float? = null
                    val startLayerX = target?.x ?: 0f
                    val startLayerY = target?.y ?: 0f
                    val startWidth = target?.width ?: 400f
                    val startShapeHeight = (target as? ShapeLayer)?.height ?: (target?.height ?: 100f)
                    val startShapeCornerPct = (target as? ShapeLayer)?.effectiveCornerRadiusPercent() ?: 0f
                    val startBezierWidth = if (target is BezierLayer) (target.width * abs(target.scaleX)).coerceAtLeast(24f) else 24f
                    val startBezierHeight = if (target is BezierLayer) (target.height * abs(target.scaleY)).coerceAtLeast(24f) else 24f
                    val startBezierBoxCorners = if (target is BezierLayer) {
                        val bhw = startBezierWidth * 0.5f
                        val bhh = startBezierHeight * 0.5f
                        val bRad = Math.toRadians(target.rotation.toDouble())
                        val bCos = cos(bRad).toFloat()
                        val bSin = sin(bRad).toFloat()
                        fun bRot(lx: Float, ly: Float) = Offset(
                            target.x + lx * bCos - ly * bSin,
                            target.y + lx * bSin + ly * bCos
                        )
                        listOf(bRot(-bhw, -bhh), bRot(bhw, -bhh), bRot(bhw, bhh), bRot(-bhw, bhh))
                    } else null
                    val startFontSize = (target as? TextLayer)?.fontSize ?: 84f
                    val startTextHeight = (target as? TextLayer)?.let {
                        maxOf(it.height, CanvasRenderer.measureTextLayerHeight(it))
                    } ?: (target?.height ?: 100f)
                    val startScaleX = target?.scaleX ?: 1f
                    val startScaleY = target?.scaleY ?: 1f
                    val startRot = target?.rotation ?: 0f
                    val tightCornersCanvas = target?.let { l ->
                        computePixelLabLayerCanvasCorners(l)
                    }
                    val tightCenterCanvas = if (tightCornersCanvas != null && tightCornersCanvas.size == 4) {
                        Offset(
                            (tightCornersCanvas[0].x + tightCornersCanvas[2].x) * 0.5f,
                            (tightCornersCanvas[0].y + tightCornersCanvas[2].y) * 0.5f
                        )
                    } else if (target != null) Offset(target.x, target.y) else downCanvas
                    val startTightLocal = target?.let { CanvasRenderer.computeLocalTightBounds(it) }
                    val centerScreen = toScreen(tightCenterCanvas)
                    val startRadius = hypot(downScreen.x - centerScreen.x, downScreen.y - centerScreen.y).coerceAtLeast(16f)
                    val startPointerAngle = Math.toDegrees(
                        atan2((downScreen.y - centerScreen.y).toDouble(), (downScreen.x - centerScreen.x).toDouble())
                    ).toFloat()

                    val rotRad = Math.toRadians((target?.rotation ?: 0f).toDouble())
                    val axisXx = cos(rotRad).toFloat()
                    val axisXy = sin(rotRad).toFloat()
                    val axisYx = -sin(rotRad).toFloat()
                    val axisYy = cos(rotRad).toFloat()

                    val startMask = layerShapeMask(target)
                    val startMaskRot = startMask?.rotation ?: 0f
                    var lastLiquifyCanvas = toCanvas(downScreen)
                    fun screenToNormPoint(l: CanvasLayer?, scr: Offset, global: Boolean): Offset {
                        val cPt = toCanvas(scr)
                        if (global || l == null) {
                            return Offset((cPt.x / cw).coerceIn(-0.1f, 1.1f), (cPt.y / ch).coerceIn(-0.1f, 1.1f))
                        }
                        val lw = (l.width * abs(l.scaleX)).coerceAtLeast(1f)
                        val lh = ((if (l is TextLayer) maxOf(l.height, CanvasRenderer.measureTextLayerHeight(l)) else l.height) * abs(l.scaleY)).coerceAtLeast(1f)
                        val relX = cPt.x - l.x
                        val relY = cPt.y - l.y
                        val lx = relX * axisXx + relY * axisXy
                        val ly = relX * axisYx + relY * axisYy
                        return Offset((lx / lw + 0.5f).coerceIn(-0.2f, 1.2f), (ly / lh + 0.5f).coerceIn(-0.2f, 1.2f))
                    }
                    val isDirectTransformMode = mode == ActiveHandle.MOVE || mode == ActiveHandle.ROTATE ||
                        mode == ActiveHandle.TEXT_FONT_SIZE || mode == ActiveHandle.TEXT_BOX_WIDTH ||
                        mode == ActiveHandle.TEXT_BOX_WIDTH_LEFT || mode == ActiveHandle.TEXT_BOX_HEIGHT ||
                        mode == ActiveHandle.RESIZE_CORNER || mode == ActiveHandle.RESIZE_TOP ||
                        mode == ActiveHandle.RESIZE_LEFT || mode == ActiveHandle.RESIZE_RIGHT ||
                        mode == ActiveHandle.RESIZE_BOTTOM

                    var pointerActive = true
                    // Pre-warm Split-Layer Drag Cache on pointer-down, and activate only when actual drag movement starts (moved == true)
                    if (isDirectTransformMode && target != null && !target.isLocked) {
                        dragCacheUnavailable = false
                        val warm = preparedDragCache
                        if (warm == null || warm.layerId != target.id || warm.contentKey != dragCacheContentKey ||
                            warm.belowBitmap.isRecycled || warm.aboveBitmap.isRecycled || warm.activeBitmap.isRecycled
                        ) {
                            dragCache = null
                            dragCacheBuildJob?.cancel()
                            val projSnap = proj
                            val targetSnap = target
                            val ckSnap = dragCacheContentKey
                            dragCacheBuildJob = scope.launch {
                                val built = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                    runCatching {
                                        val cap = if (BitmapUtils.isLowRamDevice) {
                                            if (targetSnap is TextLayer) 1080 else 960
                                        } else {
                                            if (targetSnap is TextLayer) 1440 else 1080
                                        }
                                        CanvasRenderer.buildThreeTierDragCache(
                                            projSnap,
                                            targetSnap.id,
                                            cap,
                                            contentKey = ckSnap
                                        )
                                    }.getOrNull()
                                }
                                if (built != null) {
                                    val oldPrep = preparedDragCache
                                    preparedDragCache = built
                                    if (pointerActive && liveGestureLayerId == targetSnap.id) {
                                        dragCache = built
                                    }
                                    if (oldPrep != null && oldPrep !== dragCache && oldPrep !== built) {
                                        oldPrep.recycle()
                                    }
                                } else if (pointerActive && liveGestureLayerId == targetSnap.id) {
                                    dragCacheUnavailable = true
                                }
                            }
                        }
                    }

                    val cornerAnchorCanvas: Offset?
                    val cornerDiagVec: Offset
                    val cornerDiagLenSq: Float
                    val cornerStartTouchProj: Float
                    val cornerSource = if (target is BezierLayer) startBezierBoxCorners else tightCornersCanvas
                    if (target != null && (mode == ActiveHandle.RESIZE_CORNER || mode == ActiveHandle.TEXT_FONT_SIZE) &&
                        cornerSource != null && cornerSource.size == 4
                    ) {
                        val dragIdx = if (mode == ActiveHandle.RESIZE_CORNER && target is ShapeLayer) 2 else 3
                        val ancIdx = (dragIdx + 2) % 4
                        val anc = cornerSource[ancIdx]
                        val drg = cornerSource[dragIdx]
                        val dVec = drg - anc
                        val dLenSq = (dVec.x * dVec.x + dVec.y * dVec.y).coerceAtLeast(16f)
                        val tVec = downCanvas - anc
                        val proj = ((tVec.x * dVec.x + tVec.y * dVec.y) / dLenSq).coerceAtLeast(0.05f)
                        cornerAnchorCanvas = anc
                        cornerDiagVec = dVec
                        cornerDiagLenSq = dLenSq
                        cornerStartTouchProj = proj
                    } else {
                        cornerAnchorCanvas = null
                        cornerDiagVec = Offset.Zero
                        cornerDiagLenSq = 1f
                        cornerStartTouchProj = 1f
                    }

                    val shouldBatchNonTransform = !isDirectTransformMode &&
                        mode != ActiveHandle.NONE &&
                        mode != ActiveHandle.GUIDE_H &&
                        mode != ActiveHandle.GUIDE_V &&
                        (target != null || (mode == ActiveHandle.FILTER_BRUSH_STROKE && currentFilterBrushGlobal))
                    if (shouldBatchNonTransform) {
                        onBeginGesture()
                    }

                    var lastBrushNorm = when (mode) {
                        ActiveHandle.MASK_BRUSH_STROKE -> screenToNormPoint(target, downScreen, false).also {
                            onPaintRasterMaskStroke(it.x, it.y, it.x, it.y, false)
                        }
                        ActiveHandle.FILTER_BRUSH_STROKE -> screenToNormPoint(target, downScreen, currentFilterBrushGlobal).also {
                            onPaintFilterBrushStroke(it.x, it.y, it.x, it.y, false)
                        }
                        else -> Offset.Zero
                    }

                    var multiTouchLocked = false
                    var prevPressedCount = 1
                    var smoothedPinchCentroid: Offset? = null
                    var skipTransitionFrames = 0
                    val gestureStartMs = android.os.SystemClock.uptimeMillis()
                    var twoFingerPanDist = 0f
                    var twoFingerZoomDelta = 0f
                    var prevSnappedV: Float? = null
                    var prevSnappedH: Float? = null
                    var prevCardinalSnap: Float? = null

                    try {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (gestureResetToken != gestureStartToken) {
                            mode = ActiveHandle.NONE
                            moved = false
                            multiTouchLocked = false
                            break
                        }
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0) break

                        if (pressedCount != prevPressedCount) {
                            smoothedPinchCentroid = null
                            skipTransitionFrames = 2
                            prevPressedCount = pressedCount
                        }

                        // 2-finger guard: prevent accidental single-finger nudge when placing 2 fingers down!
                        // When Zoom Mode is ON -> pinch-zoom & pan cleanly; when OFF -> support quick 2-finger Undo tap!
                        if (pressedCount >= 2) {
                            if (!multiTouchLocked) {
                                multiTouchLocked = true
                                val quickSecondFinger = (android.os.SystemClock.uptimeMillis() - gestureStartMs) < 260L
                                if (isDirectTransformMode && liveGestureLayerId != null) {
                                    if (moved && target != null && !quickSecondFinger) {
                                        if (mode == ActiveHandle.TEXT_FONT_SIZE && target is TextLayer) {
                                            val ratio = (abs(liveScaleX) / abs(startScaleX).coerceAtLeast(0.001f)).coerceAtLeast(0.03f)
                                            onCommitTextCornerResize(liveX, liveY, ratio, 1)
                                        } else if (mode == ActiveHandle.TEXT_BOX_WIDTH && target is TextLayer && liveTextWidth > 0f) {
                                            onTransformLayer(liveX, liveY, null, null, null)
                                            onUpdateTextBox(liveTextWidth, null, null)
                                        } else if (mode == ActiveHandle.TEXT_BOX_HEIGHT && target is TextLayer && liveTextHeight > 0f) {
                                            onTransformLayer(liveX, liveY, null, null, null)
                                            onUpdateTextBox(null, null, liveTextHeight)
                                        } else if (target is ShapeLayer && liveShapeWidth > 0f && liveShapeHeight > 0f) {
                                            onUpdateShapeGeometry(liveX, liveY, liveShapeWidth, liveShapeHeight, liveShapeCornerRadius, liveShapeCornerPct)
                                        } else if (target is BezierLayer && liveBezierWidth > 0f && liveBezierHeight > 0f) {
                                            onUpdateBezierGeometry(liveX, liveY, liveBezierWidth, liveBezierHeight, liveBezierScaleX, liveBezierScaleY)
                                        } else {
                                            onTransformLayer(liveX, liveY, liveScaleX, liveScaleY, liveRotation)
                                        }
                                    }
                                    onEndGesture()
                                    liveGestureLayerId = null
                                    liveTextWidth = 0f
                                    liveTextHeight = 0f
                                    liveShapeWidth = 0f
                                    liveShapeHeight = 0f
                                    liveBezierWidth = 0f
                                    liveBezierHeight = 0f
                                    dragCache = null
                                    moved = false
                                    snapVerticalPos = null
                                    snapHorizontalPos = null
                                }
                                mode = ActiveHandle.NONE
                                if (currentZoomMode) {
                                    isZoomPanGestureActive = true
                                    zoomAnimJob?.cancel()
                                }
                            }
                            if (skipTransitionFrames > 0) {
                                skipTransitionFrames--
                            } else {
                                val rawZoom = event.calculateZoom()
                                val rawPan = event.calculatePan()
                                val rawCentroid = event.calculateCentroid(useCurrent = true)
                                twoFingerPanDist += rawPan.getDistance()
                                twoFingerZoomDelta += abs(rawZoom - 1f)
                                if (rawCentroid != Offset.Unspecified) {
                                    val stab = smoothedPinchCentroid?.let { lerp(it, rawCentroid, 0.35f) } ?: rawCentroid
                                    smoothedPinchCentroid = stab
                                    val zoomMoved = abs(rawZoom - 1f) >= 0.0025f
                                    val panMoved = rawPan.getDistance() >= 1.2f && (currentZoomMode || currentZoom > 1.005f || twoFingerZoomDelta >= 0.02f)
                                    if (zoomMoved || panMoved) {
                                        isZoomPanGestureActive = true
                                        zoomAnimJob?.cancel()
                                        applyPinchZoomAndPan(rawZoom, rawPan, stab)
                                    }
                                }
                            }
                            event.changes.forEach { it.consume() }
                            continue
                        }

                        // Once multi-touch occurred in this gesture, lock out single-finger drag until all fingers lift
                        if (multiTouchLocked) {
                            event.changes.forEach { it.consume() }
                            continue
                        }

                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        if (mode != ActiveHandle.NONE && change.positionChanged()) {
                            change.consume()
                            val curScreen = change.position
                            val curScaleNow = curTotalScale()
                            val curOriginNow = curArtboardOrigin()
                            if (!moved && hypot(curScreen.x - downScreen.x, curScreen.y - downScreen.y) > 4f) {
                                moved = true
                                moveOriginScreen = curScreen
                                if (isDirectTransformMode && target != null && !target.isLocked) {
                                    onBeginGesture()
                                    liveX = target.x
                                    liveY = target.y
                                    liveScaleX = target.scaleX
                                    liveScaleY = target.scaleY
                                    liveRotation = target.rotation
                                    val isTextEdge = target is TextLayer && (
                                        mode == ActiveHandle.TEXT_BOX_WIDTH ||
                                            mode == ActiveHandle.TEXT_BOX_WIDTH_LEFT ||
                                            (mode == ActiveHandle.TEXT_BOX_HEIGHT && !target.flowGroupId.isNullOrBlank())
                                        )
                                    liveTextWidth = if (isTextEdge) startWidth else 0f
                                    liveTextHeight = if (isTextEdge) startTextHeight else 0f
                                    val isShapeEdge = target is ShapeLayer && (mode == ActiveHandle.RESIZE_TOP || mode == ActiveHandle.RESIZE_BOTTOM || mode == ActiveHandle.RESIZE_LEFT || mode == ActiveHandle.RESIZE_RIGHT)
                                    liveShapeWidth = if (isShapeEdge) startWidth else 0f
                                    liveShapeHeight = if (isShapeEdge) startShapeHeight else 0f
                                    liveShapeCornerRadius = if (isShapeEdge) (target as ShapeLayer).effectiveCornerRadiusPx() else 0f
                                    liveShapeCornerPct = if (isShapeEdge) startShapeCornerPct else null
                                    val isBezierResize = target is BezierLayer && (mode == ActiveHandle.RESIZE_CORNER || mode == ActiveHandle.RESIZE_LEFT || mode == ActiveHandle.RESIZE_RIGHT || mode == ActiveHandle.RESIZE_BOTTOM)
                                    liveBezierWidth = if (isBezierResize) startBezierWidth else 0f
                                    liveBezierHeight = if (isBezierResize) startBezierHeight else 0f
                                    liveBezierScaleX = if (startScaleX < 0f) -1f else 1f
                                    liveBezierScaleY = if (startScaleY < 0f) -1f else 1f
                                    liveGestureLayerId = target.id
                                    val warm = preparedDragCache
                                    if (warm != null && warm.layerId == target.id && warm.contentKey == dragCacheContentKey &&
                                        !warm.belowBitmap.isRecycled && !warm.aboveBitmap.isRecycled && !warm.activeBitmap.isRecycled
                                    ) {
                                        dragCache = warm
                                    } else if (dragCacheBuildJob?.isActive != true) {
                                        val projSnap = currentProject
                                        val ckSnap = currentDragCacheContentKey
                                        val tId = target.id
                                        dragCacheBuildJob = scope.launch {
                                            val built = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                                runCatching {
                                                    val cap = if (BitmapUtils.isLowRamDevice) 640 else 960
                                                    CanvasRenderer.buildThreeTierDragCache(projSnap, tId, cap, contentKey = ckSnap)
                                                }.getOrNull()
                                            }
                                            if (built != null) {
                                                preparedDragCache = built
                                                if (liveGestureLayerId == tId) {
                                                    dragCache = built
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (isDirectTransformMode && !moved) continue
                            when (mode) {
                                ActiveHandle.LIQUIFY_STROKE -> if (target != null) {
                                    val curC = toCanvas(curScreen)
                                    val lw = (target.width * abs(target.scaleX)).coerceAtLeast(1f)
                                    val lh = (target.height * abs(target.scaleY)).coerceAtLeast(1f)
                                    val dxC = curC.x - lastLiquifyCanvas.x
                                    val dyC = curC.y - lastLiquifyCanvas.y
                                    if (hypot(dxC, dyC) >= 4f || currentLiquifyMode != 0) {
                                        val nx = ((curC.x - (target.x - lw / 2f)) / lw).coerceIn(0f, 1f)
                                        val ny = ((curC.y - (target.y - lh / 2f)) / lh).coerceIn(0f, 1f)
                                        onAddLiquifyOp(
                                            LiquifyWarpOp(
                                                mode = currentLiquifyMode,
                                                nx = nx,
                                                ny = ny,
                                                dx = dxC / lw,
                                                dy = dyC / lh,
                                                radiusNorm = currentLiquifyBrush,
                                                strength = currentLiquifyStrength
                                            )
                                        )
                                        lastLiquifyCanvas = curC
                                    }
                                }
                                ActiveHandle.GUIDE_H -> {
                                    val frac = ((curScreen.y - curOriginNow.y) / (ch * curScaleNow)).coerceIn(0.0f, 1.0f)
                                    onMoveGuide(SelectedGuide.Horizontal(activeGuideIdx), frac)
                                }
                                ActiveHandle.GUIDE_V -> {
                                    val frac = ((curScreen.x - curOriginNow.x) / (cw * curScaleNow)).coerceIn(0.0f, 1.0f)
                                    onMoveGuide(SelectedGuide.Vertical(activeGuideIdx), frac)
                                }
                                ActiveHandle.RULER_GUIDE_H -> {
                                    val frac = ((curScreen.y - curOriginNow.y) / (ch * curScaleNow)).coerceIn(0.0f, 1.0f)
                                    val overBar = curScreen.y <= rulerThickPx
                                    draggedRulerDeleteCue = overBar
                                    draggedRulerGuide = Triple(true, activeGuideIdx, frac)
                                    draggedRulerScreenPos = curScreen
                                    onMoveRulerGuide(true, activeGuideIdx, frac)
                                }
                                ActiveHandle.RULER_GUIDE_V -> {
                                    val frac = ((curScreen.x - curOriginNow.x) / (cw * curScaleNow)).coerceIn(0.0f, 1.0f)
                                    val overBar = curScreen.x <= rulerThickPx
                                    draggedRulerDeleteCue = overBar
                                    draggedRulerGuide = Triple(false, activeGuideIdx, frac)
                                    draggedRulerScreenPos = curScreen
                                    onMoveRulerGuide(false, activeGuideIdx, frac)
                                }
                                ActiveHandle.MASK_BRUSH_STROKE -> if (target != null) {
                                    liveBrushPointerScreen = curScreen
                                    val nextNorm = screenToNormPoint(target, curScreen, false)
                                    onPaintRasterMaskStroke(lastBrushNorm.x, lastBrushNorm.y, nextNorm.x, nextNorm.y, false)
                                    lastBrushNorm = nextNorm
                                }
                                ActiveHandle.FILTER_BRUSH_STROKE -> {
                                    liveBrushPointerScreen = curScreen
                                    val nextNorm = screenToNormPoint(target, curScreen, currentFilterBrushGlobal)
                                    onPaintFilterBrushStroke(lastBrushNorm.x, lastBrushNorm.y, nextNorm.x, nextNorm.y, false)
                                    lastBrushNorm = nextNorm
                                }
                                ActiveHandle.BEZIER_PT -> run {
                                    val tBezier = layerBezierMask(target) ?: return@run
                                    if (target != null && activeBezierIdx in tBezier.points.indices) {
                                        val norm = screenToNormPoint(target, curScreen, false)
                                        val updatedPts = tBezier.points.toMutableList()
                                        updatedPts[activeBezierIdx] = StrokePoint(norm.x.coerceIn(0f, 1f), norm.y.coerceIn(0f, 1f))
                                        onUpdateBezierMask(tBezier.copy(points = updatedPts))
                                    }
                                }
                                ActiveHandle.MASK_MOVE -> if (target != null && startMask != null) {
                                    val lw = (target.width * abs(target.scaleX)).coerceAtLeast(1f)
                                    val lh = ((if (target is TextLayer) maxOf(target.height, CanvasRenderer.measureTextLayerHeight(target)) else target.height) * abs(target.scaleY)).coerceAtLeast(1f)
                                    val delta = (curScreen - downScreen) / curScaleNow
                                    val localDx = delta.x * axisXx + delta.y * axisXy
                                    val localDy = delta.x * axisYx + delta.y * axisYy
                                    onUpdateShapeMask(
                                        startMask.copy(
                                            centerX = (startMask.centerX + localDx / lw).coerceIn(0.05f, 0.95f),
                                            centerY = (startMask.centerY + localDy / lh).coerceIn(0.05f, 0.95f)
                                        )
                                    )
                                }
                                ActiveHandle.MASK_RESIZE -> if (target != null && startMask != null) {
                                    val lw = (target.width * abs(target.scaleX)).coerceAtLeast(1f)
                                    val lh = ((if (target is TextLayer) maxOf(target.height, CanvasRenderer.measureTextLayerHeight(target)) else target.height) * abs(target.scaleY)).coerceAtLeast(1f)
                                    val delta = (curScreen - downScreen) / curScaleNow
                                    val localDx = delta.x * axisXx + delta.y * axisXy
                                    val localDy = delta.x * axisYx + delta.y * axisYy
                                    onUpdateShapeMask(
                                        startMask.copy(
                                            width = (startMask.width + (localDx * 2f) / lw).coerceIn(0.12f, 1.5f),
                                            height = (startMask.height + (localDy * 2f) / lh).coerceIn(0.12f, 1.5f)
                                        )
                                    )
                                }
                                ActiveHandle.MASK_FEATHER -> if (target != null && startMask != null) {
                                    val lh = (target.height * abs(target.scaleY)).coerceAtLeast(1f)
                                    val deltaY = (downScreen.y - curScreen.y) / curScaleNow
                                    onUpdateShapeMask(
                                        startMask.copy(
                                            feather = (startMask.feather + deltaY / (lh * 0.45f)).coerceIn(0f, 1f)
                                        )
                                    )
                                }
                                ActiveHandle.MASK_ROTATE -> if (target != null && startMask != null) {
                                    val lw = (target.width * abs(target.scaleX)).coerceAtLeast(1f)
                                    val lh = (target.height * abs(target.scaleY)).coerceAtLeast(1f)
                                    val mScr = toScreen(
                                        Offset(
                                            (target.x - lw / 2f) + startMask.centerX * lw,
                                            (target.y - lh / 2f) + startMask.centerY * lh
                                        )
                                    )
                                    val ang = Math.toDegrees(
                                        atan2((curScreen.y - mScr.y).toDouble(), (curScreen.x - mScr.x).toDouble())
                                    ).toFloat()
                                    onUpdateShapeMask(startMask.copy(rotation = (startMaskRot + ang) % 360f))
                                }
                                ActiveHandle.MOVE -> if (target != null) {
                                    val scaleLive = curScaleNow.coerceAtLeast(0.001f)
                                    val deltaCanvas = (curScreen - moveOriginScreen) / scaleLive
                                    val rawX = startLayerX + deltaCanvas.x
                                    val rawY = startLayerY + deltaCanvas.y
                                    var nextX = rawX
                                    var nextY = rawY
                                    val snapInDist = snapThresholdPx / scaleLive
                                    val snapOutDist = (snapThresholdPx * 1.45f) / scaleLive
                                    val gCfg = currentGridCfg

                                    var snappedV: Float? = null
                                    var snappedH: Float? = null
                                    if (gCfg.isMagnetSnapEnabled) {
                                        val dx = rawX - startLayerX
                                        val dy = rawY - startLayerY
                                        val startMinX = tightCornersCanvas?.minOfOrNull { it.x } ?: (startLayerX - target.width * abs(startScaleX) * 0.5f)
                                        val startMaxX = tightCornersCanvas?.maxOfOrNull { it.x } ?: (startLayerX + target.width * abs(startScaleX) * 0.5f)
                                        val startCtrX = (startMinX + startMaxX) * 0.5f
                                        val startMinY = tightCornersCanvas?.minOfOrNull { it.y } ?: (startLayerY - target.height * abs(startScaleY) * 0.5f)
                                        val startMaxY = tightCornersCanvas?.maxOfOrNull { it.y } ?: (startLayerY + target.height * abs(startScaleY) * 0.5f)
                                        val startCtrY = (startMinY + startMaxY) * 0.5f

                                        val aX0 = startMinX + dx
                                        val aX1 = startCtrX + dx
                                        val aX2 = startMaxX + dx
                                        var bestVShift = 0f
                                        val prevLockV = lockedSnapV
                                        if (prevLockV != null) {
                                            val validLockV = abs(prevLockV - cw * 0.5f) < 0.01f ||
                                                (currentGridOn && gCfg.verticalGuides.any { abs(it * cw - prevLockV) < 0.01f }) ||
                                                (currentRulerOn && currentRulerV.any { abs(it * cw - prevLockV) < 0.01f })
                                            if (validLockV) {
                                                var minLockDist = snapOutDist
                                                for (k in 0..2) {
                                                    val a = if (k == 0) aX0 else if (k == 1) aX1 else aX2
                                                    val d = abs(a - prevLockV)
                                                    if (d < minLockDist) {
                                                        minLockDist = d
                                                        bestVShift = prevLockV - a
                                                        snappedV = prevLockV
                                                    }
                                                }
                                            }
                                            if (snappedV == null) lockedSnapV = null
                                        }
                                        if (snappedV == null) {
                                            var bestVDelta = snapInDist
                                            fun checkVx(vx: Float) {
                                                for (k in 0..2) {
                                                    val a = if (k == 0) aX0 else if (k == 1) aX1 else aX2
                                                    val d = abs(a - vx)
                                                    if (d < bestVDelta) {
                                                        bestVDelta = d
                                                        bestVShift = vx - a
                                                        snappedV = vx
                                                    }
                                                }
                                            }
                                            checkVx(cw * 0.5f)
                                            if (currentGridOn) for (g in gCfg.verticalGuides) checkVx(g * cw)
                                            if (currentRulerOn) for (g in currentRulerV) checkVx(g * cw)
                                            lockedSnapV = snappedV
                                        }
                                        if (snappedV != null) nextX = rawX + bestVShift

                                        val aY0 = startMinY + dy
                                        val aY1 = startCtrY + dy
                                        val aY2 = startMaxY + dy
                                        var bestHShift = 0f
                                        val prevLockH = lockedSnapH
                                        if (prevLockH != null) {
                                            val validLockH = abs(prevLockH - ch * 0.5f) < 0.01f ||
                                                (currentGridOn && gCfg.horizontalGuides.any { abs(it * ch - prevLockH) < 0.01f }) ||
                                                (currentRulerOn && currentRulerH.any { abs(it * ch - prevLockH) < 0.01f })
                                            if (validLockH) {
                                                var minLockDist = snapOutDist
                                                for (k in 0..2) {
                                                    val a = if (k == 0) aY0 else if (k == 1) aY1 else aY2
                                                    val d = abs(a - prevLockH)
                                                    if (d < minLockDist) {
                                                        minLockDist = d
                                                        bestHShift = prevLockH - a
                                                        snappedH = prevLockH
                                                    }
                                                }
                                            }
                                            if (snappedH == null) lockedSnapH = null
                                        }
                                        if (snappedH == null) {
                                            var bestHDelta = snapInDist
                                            fun checkHy(hy: Float) {
                                                for (k in 0..2) {
                                                    val a = if (k == 0) aY0 else if (k == 1) aY1 else aY2
                                                    val d = abs(a - hy)
                                                    if (d < bestHDelta) {
                                                        bestHDelta = d
                                                        bestHShift = hy - a
                                                        snappedH = hy
                                                    }
                                                }
                                            }
                                            checkHy(ch * 0.5f)
                                            if (currentGridOn) for (g in gCfg.horizontalGuides) checkHy(g * ch)
                                            if (currentRulerOn) for (g in currentRulerH) checkHy(g * ch)
                                            lockedSnapH = snappedH
                                        }
                                        if (snappedH != null) nextY = rawY + bestHShift
                                    } else {
                                        lockedSnapV = null
                                        lockedSnapH = null
                                    }
                                    if (gCfg.isHapticSnapEnabled) {
                                        if ((snappedV != null && snappedV != prevSnappedV) || (snappedH != null && snappedH != prevSnappedH)) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                    prevSnappedV = snappedV
                                    prevSnappedH = snappedH
                                    snapVerticalPos = snappedV
                                    snapHorizontalPos = snappedH
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX
                                        liveY = nextY
                                    } else {
                                        onTransformLayer(nextX, nextY, null, null, null)
                                    }
                                }
                                ActiveHandle.TEXT_FONT_SIZE -> if (target is TextLayer && cornerAnchorCanvas != null) {
                                    val curCanvas = toCanvas(curScreen)
                                    val curVec = curCanvas - cornerAnchorCanvas
                                    val curProj = (curVec.x * cornerDiagVec.x + curVec.y * cornerDiagVec.y) / cornerDiagLenSq
                                    val minScaleRatio = maxOf(
                                        0.02f / abs(startScaleX).coerceAtLeast(0.02f),
                                        0.02f / abs(startScaleY).coerceAtLeast(0.02f)
                                    )
                                    val minRatio = maxOf(0.03f, 6f / startFontSize.coerceAtLeast(6f), minScaleRatio)
                                    val ratio = (curProj / cornerStartTouchProj).coerceIn(minRatio, 40f)
                                    val nextX = cornerAnchorCanvas.x + (startLayerX - cornerAnchorCanvas.x) * ratio
                                    val nextY = cornerAnchorCanvas.y + (startLayerY - cornerAnchorCanvas.y) * ratio
                                    val sx = startScaleX * ratio
                                    val sy = startScaleY * ratio
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX; liveY = nextY; liveScaleX = sx; liveScaleY = sy
                                    } else {
                                        onTransformLayer(nextX, nextY, sx, sy, null)
                                    }
                                }
                                ActiveHandle.TEXT_BOX_WIDTH -> if (target is TextLayer) {
                                    val deltaCanvas = (curScreen - downScreen) / curScaleNow
                                    val localDx = deltaCanvas.x * axisXx + deltaCanvas.y * axisXy
                                    val absSx = abs(startScaleX).coerceAtLeast(0.05f)
                                    val absSy = abs(startScaleY).coerceAtLeast(0.05f)
                                    val minBoxW = maxOf(CanvasRenderer.measureMinWordWidth(target), target.fontSize * 1.6f, 56f)
                                    val nextW = (startWidth + localDx / absSx).coerceAtLeast(minBoxW)
                                    val unlinked = target.flowGroupId.isNullOrBlank()
                                    val autoSizedTemplate = target.copy(width = nextW, areaHeight = if (unlinked) 0f else target.areaHeight)
                                    val nextH = CanvasRenderer.measureTextLayerHeight(autoSizedTemplate)
                                    val shiftLocalX = (nextW - startWidth) * absSx * 0.5f
                                    val shiftLocalY = (nextH - startTextHeight) * absSy * 0.5f
                                    val nextX = startLayerX + axisXx * shiftLocalX + axisYx * shiftLocalY
                                    val nextY = startLayerY + axisXy * shiftLocalX + axisYy * shiftLocalY
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX
                                        liveY = nextY
                                        liveTextWidth = nextW
                                        liveTextHeight = nextH
                                    } else {
                                        onTransformLayer(nextX, nextY, null, null, null)
                                        onUpdateTextBox(nextW, null, if (unlinked) 0f else null)
                                    }
                                }
                                ActiveHandle.TEXT_BOX_HEIGHT -> if (target is TextLayer) {
                                    val deltaCanvas = (curScreen - downScreen) / curScaleNow
                                    val localDy = deltaCanvas.x * axisYx + deltaCanvas.y * axisYy
                                    if (!target.flowGroupId.isNullOrBlank()) {
                                        val absSy = abs(startScaleY).coerceAtLeast(0.05f)
                                        val minBoxH = maxOf(target.fontSize * 1.4f, 44f)
                                        val nextH = (startTextHeight + localDy / absSy).coerceAtLeast(minBoxH)
                                        val shiftLocalY = (nextH - startTextHeight) * absSy * 0.5f
                                        val nextX = startLayerX + axisYx * shiftLocalY
                                        val nextY = startLayerY + axisYy * shiftLocalY
                                        if (liveGestureLayerId == target.id) {
                                            liveX = nextX
                                            liveY = nextY
                                            liveTextWidth = startWidth
                                            liveTextHeight = nextH
                                        } else {
                                            onTransformLayer(nextX, nextY, null, null, null)
                                            onUpdateTextBox(null, null, nextH)
                                        }
                                    } else {
                                        val signY = if (startScaleY < 0f) -1f else 1f
                                        val t0 = startTightLocal?.let { minOf(it.top * startScaleY, it.bottom * startScaleY) } ?: (-startTextHeight * abs(startScaleY) * 0.5f)
                                        val b0 = startTightLocal?.let { maxOf(it.top * startScaleY, it.bottom * startScaleY) } ?: (startTextHeight * abs(startScaleY) * 0.5f)
                                        val h0 = (b0 - t0).coerceAtLeast(1f)
                                        val newH = (h0 + localDy).coerceAtLeast(16f)
                                        val nextAbsSy = (abs(startScaleY) * (newH / h0)).coerceAtLeast(0.05f)
                                        val effRatio = nextAbsSy / abs(startScaleY).coerceAtLeast(0.05f)
                                        val shiftLocalY = t0 * (1f - effRatio)
                                        val nextX = startLayerX + axisYx * shiftLocalY
                                        val nextY = startLayerY + axisYy * shiftLocalY
                                        val nextScaleY = signY * nextAbsSy
                                        if (liveGestureLayerId == target.id) {
                                            liveX = nextX; liveY = nextY; liveScaleY = nextScaleY
                                        } else {
                                            onTransformLayer(nextX, nextY, null, nextScaleY, null)
                                        }
                                    }
                                }
                                ActiveHandle.TEXT_BOX_WIDTH_LEFT -> if (target is TextLayer) {
                                    val deltaCanvas = (curScreen - downScreen) / curScaleNow
                                    val localDx = -(deltaCanvas.x * axisXx + deltaCanvas.y * axisXy)
                                    val absSx = abs(startScaleX).coerceAtLeast(0.05f)
                                    val absSy = abs(startScaleY).coerceAtLeast(0.05f)
                                    val minWordW = maxOf(CanvasRenderer.measureMinWordWidth(target), target.fontSize * 1.6f, 56f)
                                    val nextW = (startWidth + localDx / absSx).coerceAtLeast(minWordW)
                                    val unlinked = target.flowGroupId.isNullOrBlank()
                                    val autoSizedTemplate = target.copy(width = nextW, areaHeight = if (unlinked) 0f else target.areaHeight)
                                    val nextH = CanvasRenderer.measureTextLayerHeight(autoSizedTemplate)
                                    val deltaDocW = nextW - startWidth
                                    val shiftLocalX = -deltaDocW * absSx * 0.5f
                                    val shiftLocalY = (nextH - startTextHeight) * absSy * 0.5f
                                    val nextX = startLayerX + axisXx * shiftLocalX + axisYx * shiftLocalY
                                    val nextY = startLayerY + axisXy * shiftLocalX + axisYy * shiftLocalY
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX
                                        liveY = nextY
                                        liveTextWidth = nextW
                                        liveTextHeight = nextH
                                    } else {
                                        onTransformLayer(nextX, nextY, null, null, null)
                                        onUpdateTextBox(nextW, null, if (unlinked) 0f else null)
                                    }
                                }
                                ActiveHandle.RESIZE_CORNER -> if (target is BezierLayer && cornerAnchorCanvas != null) {
                                    val curCanvas = toCanvas(curScreen)
                                    val curVec = curCanvas - cornerAnchorCanvas
                                    val curProj = (curVec.x * cornerDiagVec.x + curVec.y * cornerDiagVec.y) / cornerDiagLenSq
                                    val minRatio = maxOf(24f / startBezierWidth.coerceAtLeast(24f), 24f / startBezierHeight.coerceAtLeast(24f))
                                    val ratio = (curProj / cornerStartTouchProj).coerceIn(minRatio, 30f)
                                    val nextW = (startBezierWidth * ratio).coerceAtLeast(24f)
                                    val nextH = (startBezierHeight * ratio).coerceAtLeast(24f)
                                    val effRatio = nextW / startBezierWidth.coerceAtLeast(24f)
                                    val nextX = cornerAnchorCanvas.x + (startLayerX - cornerAnchorCanvas.x) * effRatio
                                    val nextY = cornerAnchorCanvas.y + (startLayerY - cornerAnchorCanvas.y) * effRatio
                                    val sgnX = if (startScaleX < 0f) -1f else 1f
                                    val sgnY = if (startScaleY < 0f) -1f else 1f
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX; liveY = nextY
                                        liveBezierWidth = nextW; liveBezierHeight = nextH
                                        liveBezierScaleX = sgnX; liveBezierScaleY = sgnY
                                    } else {
                                        onUpdateBezierGeometry(nextX, nextY, nextW, nextH, sgnX, sgnY)
                                    }
                                } else if (target != null && cornerAnchorCanvas != null) {
                                    val curCanvas = toCanvas(curScreen)
                                    val curVec = curCanvas - cornerAnchorCanvas
                                    val curProj = (curVec.x * cornerDiagVec.x + curVec.y * cornerDiagVec.y) / cornerDiagLenSq
                                    val minScaleRatio = maxOf(
                                        0.02f / abs(startScaleX).coerceAtLeast(0.02f),
                                        0.02f / abs(startScaleY).coerceAtLeast(0.02f)
                                    )
                                    val minRatio = maxOf(minScaleRatio, 16f / startWidth.coerceAtLeast(16f), 16f / target.height.coerceAtLeast(16f))
                                    val ratio = (curProj / cornerStartTouchProj).coerceIn(minRatio, 30f)
                                    val nextX = cornerAnchorCanvas.x + (startLayerX - cornerAnchorCanvas.x) * ratio
                                    val nextY = cornerAnchorCanvas.y + (startLayerY - cornerAnchorCanvas.y) * ratio
                                    val sx = startScaleX * ratio
                                    val sy = startScaleY * ratio
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX; liveY = nextY; liveScaleX = sx; liveScaleY = sy
                                    } else {
                                        onTransformLayer(nextX, nextY, sx, sy, null)
                                    }
                                }
                                ActiveHandle.RESIZE_RIGHT -> if (target is ShapeLayer) {
                                    val deltaCanvas = (curScreen - downScreen) / curScaleNow
                                    val localDx = deltaCanvas.x * axisXx + deltaCanvas.y * axisXy
                                    val absSx = abs(startScaleX).coerceAtLeast(0.01f)
                                    var nextW = (startWidth + localDx / absSx).coerceAtLeast(16f / absSx)
                                    var snappedV: Float? = null
                                    if (currentGridCfg.isMagnetSnapEnabled && abs(target.rotation % 180f) < 1f) {
                                        val snapDist = snapThresholdPx / curScaleNow
                                        val fixedLeft = startLayerX - startWidth * absSx * 0.5f
                                        val movingRight = fixedLeft + nextW * absSx
                                        var bestD = snapDist
                                        val vTargets = buildList {
                                            add(cw / 2f)
                                            if (currentGridOn) currentGridCfg.verticalGuides.forEach { add(it * cw) }
                                            if (currentRulerOn) currentRulerV.forEach { add(it * cw) }
                                        }
                                        for (vx in vTargets) {
                                            val d = abs(movingRight - vx)
                                            if (d < bestD) {
                                                bestD = d
                                                snappedV = vx
                                                nextW = ((vx - fixedLeft) / absSx).coerceAtLeast(16f / absSx)
                                            }
                                        }
                                    }
                                    snapVerticalPos = snappedV
                                    snapHorizontalPos = null
                                    val deltaVisW = (nextW - startWidth) * absSx
                                    val shiftLocalX = deltaVisW * 0.5f
                                    val nextX = startLayerX + axisXx * shiftLocalX
                                    val nextY = startLayerY + axisXy * shiftLocalX
                                    val nextCR = (minOf(nextW, startShapeHeight) / 2f) * (startShapeCornerPct / 100f)
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX; liveY = nextY
                                        liveShapeWidth = nextW; liveShapeHeight = startShapeHeight
                                        liveShapeCornerRadius = nextCR; liveShapeCornerPct = startShapeCornerPct
                                    } else {
                                        onUpdateShapeGeometry(nextX, nextY, nextW, startShapeHeight, nextCR, startShapeCornerPct)
                                    }
                                } else if (target is BezierLayer) {
                                    val deltaCanvas = (curScreen - downScreen) / curScaleNow
                                    val localDx = -(deltaCanvas.x * axisXx + deltaCanvas.y * axisXy)
                                    val nextW = (startBezierWidth + localDx).coerceAtLeast(24f)
                                    val shiftLocalX = -(nextW - startBezierWidth) * 0.5f
                                    val nextX = startLayerX + axisXx * shiftLocalX
                                    val nextY = startLayerY + axisXy * shiftLocalX
                                    val sgnX = if (startScaleX < 0f) -1f else 1f
                                    val sgnY = if (startScaleY < 0f) -1f else 1f
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX; liveY = nextY
                                        liveBezierWidth = nextW; liveBezierHeight = startBezierHeight
                                        liveBezierScaleX = sgnX; liveBezierScaleY = sgnY
                                    } else {
                                        onUpdateBezierGeometry(nextX, nextY, nextW, startBezierHeight, sgnX, sgnY)
                                    }
                                } else if (target != null) {
                                    val deltaCanvas = (curScreen - downScreen) / curScaleNow
                                    val localDx = deltaCanvas.x * axisXx + deltaCanvas.y * axisXy
                                    val signX = if (startScaleX < 0f) -1f else 1f
                                    val l0 = startTightLocal?.let { minOf(it.left * startScaleX, it.right * startScaleX) } ?: (-startWidth * abs(startScaleX) * 0.5f)
                                    val r0 = startTightLocal?.let { maxOf(it.left * startScaleX, it.right * startScaleX) } ?: (startWidth * abs(startScaleX) * 0.5f)
                                    val w0 = (r0 - l0).coerceAtLeast(1f)
                                    var newW = (w0 + localDx).coerceAtLeast(16f)
                                    var snappedV: Float? = null
                                    if (currentGridCfg.isMagnetSnapEnabled && abs(target.rotation % 180f) < 1f) {
                                        val snapDist = snapThresholdPx / curScaleNow
                                        val fixedLeft = startLayerX + l0
                                        val movingRight = fixedLeft + newW
                                        var bestD = snapDist
                                        val vTargets = buildList {
                                            add(cw / 2f)
                                            if (currentGridOn) currentGridCfg.verticalGuides.forEach { add(it * cw) }
                                            if (currentRulerOn) currentRulerV.forEach { add(it * cw) }
                                        }
                                        for (vx in vTargets) {
                                            val d = abs(movingRight - vx)
                                            if (d < bestD) {
                                                bestD = d
                                                snappedV = vx
                                                newW = (vx - fixedLeft).coerceAtLeast(16f)
                                            }
                                        }
                                    }
                                    snapVerticalPos = snappedV
                                    snapHorizontalPos = null
                                    val nextAbsSx = (abs(startScaleX) * (newW / w0)).coerceAtLeast(0.02f)
                                    val effRatio = nextAbsSx / abs(startScaleX).coerceAtLeast(0.02f)
                                    val shiftLocalX = l0 * (1f - effRatio)
                                    val nextX = startLayerX + axisXx * shiftLocalX
                                    val nextY = startLayerY + axisXy * shiftLocalX
                                    val nextScaleX = signX * nextAbsSx
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX; liveY = nextY; liveScaleX = nextScaleX
                                    } else {
                                        onTransformLayer(nextX, nextY, nextScaleX, null, null)
                                    }
                                }
                                ActiveHandle.RESIZE_LEFT -> if (target is ShapeLayer) {
                                    val deltaCanvas = (curScreen - downScreen) / curScaleNow
                                    val localDx = -(deltaCanvas.x * axisXx + deltaCanvas.y * axisXy)
                                    val absSx = abs(startScaleX).coerceAtLeast(0.01f)
                                    var nextW = (startWidth + localDx / absSx).coerceAtLeast(16f / absSx)
                                    var snappedV: Float? = null
                                    if (currentGridCfg.isMagnetSnapEnabled && abs(target.rotation % 180f) < 1f) {
                                        val snapDist = snapThresholdPx / curScaleNow
                                        val fixedRight = startLayerX + startWidth * absSx * 0.5f
                                        val movingLeft = fixedRight - nextW * absSx
                                        var bestD = snapDist
                                        val vTargets = buildList {
                                            add(cw / 2f)
                                            if (currentGridOn) currentGridCfg.verticalGuides.forEach { add(it * cw) }
                                            if (currentRulerOn) currentRulerV.forEach { add(it * cw) }
                                        }
                                        for (vx in vTargets) {
                                            val d = abs(movingLeft - vx)
                                            if (d < bestD) {
                                                bestD = d
                                                snappedV = vx
                                                nextW = ((fixedRight - vx) / absSx).coerceAtLeast(16f / absSx)
                                            }
                                        }
                                    }
                                    snapVerticalPos = snappedV
                                    snapHorizontalPos = null
                                    val deltaVisW = (nextW - startWidth) * absSx
                                    val shiftLocalX = -deltaVisW * 0.5f
                                    val nextX = startLayerX + axisXx * shiftLocalX
                                    val nextY = startLayerY + axisXy * shiftLocalX
                                    val nextCR = (minOf(nextW, startShapeHeight) / 2f) * (startShapeCornerPct / 100f)
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX; liveY = nextY
                                        liveShapeWidth = nextW; liveShapeHeight = startShapeHeight
                                        liveShapeCornerRadius = nextCR; liveShapeCornerPct = startShapeCornerPct
                                    } else {
                                        onUpdateShapeGeometry(nextX, nextY, nextW, startShapeHeight, nextCR, startShapeCornerPct)
                                    }
                                } else if (target is BezierLayer) {
                                    val deltaCanvas = (curScreen - downScreen) / curScaleNow
                                    val localDx = -(deltaCanvas.x * axisXx + deltaCanvas.y * axisXy)
                                    val nextW = (startBezierWidth + localDx).coerceAtLeast(24f)
                                    val shiftLocalX = -(nextW - startBezierWidth) * 0.5f
                                    val nextX = startLayerX + axisXx * shiftLocalX
                                    val nextY = startLayerY + axisXy * shiftLocalX
                                    val sgnX = if (startScaleX < 0f) -1f else 1f
                                    val sgnY = if (startScaleY < 0f) -1f else 1f
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX; liveY = nextY
                                        liveBezierWidth = nextW; liveBezierHeight = startBezierHeight
                                        liveBezierScaleX = sgnX; liveBezierScaleY = sgnY
                                    } else {
                                        onUpdateBezierGeometry(nextX, nextY, nextW, startBezierHeight, sgnX, sgnY)
                                    }
                                } else if (target != null) {
                                    val deltaCanvas = (curScreen - downScreen) / curScaleNow
                                    val localDx = -(deltaCanvas.x * axisXx + deltaCanvas.y * axisXy)
                                    val signX = if (startScaleX < 0f) -1f else 1f
                                    val l0 = startTightLocal?.let { minOf(it.left * startScaleX, it.right * startScaleX) } ?: (-startWidth * abs(startScaleX) * 0.5f)
                                    val r0 = startTightLocal?.let { maxOf(it.left * startScaleX, it.right * startScaleX) } ?: (startWidth * abs(startScaleX) * 0.5f)
                                    val w0 = (r0 - l0).coerceAtLeast(1f)
                                    var newW = (w0 + localDx).coerceAtLeast(16f)
                                    var snappedV: Float? = null
                                    if (currentGridCfg.isMagnetSnapEnabled && abs(target.rotation % 180f) < 1f) {
                                        val snapDist = snapThresholdPx / curScaleNow
                                        val fixedRight = startLayerX + r0
                                        val movingLeft = fixedRight - newW
                                        var bestD = snapDist
                                        val vTargets = buildList {
                                            add(cw / 2f)
                                            if (currentGridOn) currentGridCfg.verticalGuides.forEach { add(it * cw) }
                                            if (currentRulerOn) currentRulerV.forEach { add(it * cw) }
                                        }
                                        for (vx in vTargets) {
                                            val d = abs(movingLeft - vx)
                                            if (d < bestD) {
                                                bestD = d
                                                snappedV = vx
                                                newW = (fixedRight - vx).coerceAtLeast(16f)
                                            }
                                        }
                                    }
                                    snapVerticalPos = snappedV
                                    snapHorizontalPos = null
                                    val nextAbsSx = (abs(startScaleX) * (newW / w0)).coerceAtLeast(0.02f)
                                    val effRatio = nextAbsSx / abs(startScaleX).coerceAtLeast(0.02f)
                                    val shiftLocalX = r0 * (1f - effRatio)
                                    val nextX = startLayerX + axisXx * shiftLocalX
                                    val nextY = startLayerY + axisXy * shiftLocalX
                                    val nextScaleX = signX * nextAbsSx
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX; liveY = nextY; liveScaleX = nextScaleX
                                    } else {
                                        onTransformLayer(nextX, nextY, nextScaleX, null, null)
                                    }
                                }
                                ActiveHandle.RESIZE_BOTTOM -> if (target is ShapeLayer) {
                                    val deltaCanvas = (curScreen - downScreen) / curScaleNow
                                    val localDy = deltaCanvas.x * axisYx + deltaCanvas.y * axisYy
                                    val absSy = abs(startScaleY).coerceAtLeast(0.01f)
                                    var nextH = (startShapeHeight + localDy / absSy).coerceAtLeast(16f / absSy)
                                    var snappedH: Float? = null
                                    if (currentGridCfg.isMagnetSnapEnabled && abs(target.rotation % 180f) < 1f) {
                                        val snapDist = snapThresholdPx / curScaleNow
                                        val fixedTop = startLayerY - startShapeHeight * absSy * 0.5f
                                        val movingBottom = fixedTop + nextH * absSy
                                        var bestD = snapDist
                                        val hTargets = buildList {
                                            add(ch / 2f)
                                            if (currentGridOn) currentGridCfg.horizontalGuides.forEach { add(it * ch) }
                                            if (currentRulerOn) currentRulerH.forEach { add(it * ch) }
                                        }
                                        for (hy in hTargets) {
                                            val d = abs(movingBottom - hy)
                                            if (d < bestD) {
                                                bestD = d
                                                snappedH = hy
                                                nextH = ((hy - fixedTop) / absSy).coerceAtLeast(16f / absSy)
                                            }
                                        }
                                    }
                                    snapVerticalPos = null
                                    snapHorizontalPos = snappedH
                                    val deltaVisH = (nextH - startShapeHeight) * absSy
                                    val shiftLocalY = deltaVisH * 0.5f
                                    val nextX = startLayerX + axisYx * shiftLocalY
                                    val nextY = startLayerY + axisYy * shiftLocalY
                                    val nextCR = (minOf(startWidth, nextH) / 2f) * (startShapeCornerPct / 100f)
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX; liveY = nextY
                                        liveShapeWidth = startWidth; liveShapeHeight = nextH
                                        liveShapeCornerRadius = nextCR; liveShapeCornerPct = startShapeCornerPct
                                    } else {
                                        onUpdateShapeGeometry(nextX, nextY, startWidth, nextH, nextCR, startShapeCornerPct)
                                    }
                                } else if (target is BezierLayer) {
                                    val deltaCanvas = (curScreen - downScreen) / curScaleNow
                                    val localDy = deltaCanvas.x * axisYx + deltaCanvas.y * axisYy
                                    val nextH = (startBezierHeight + localDy).coerceAtLeast(24f)
                                    val shiftLocalY = (nextH - startBezierHeight) * 0.5f
                                    val nextX = startLayerX + axisYx * shiftLocalY
                                    val nextY = startLayerY + axisYy * shiftLocalY
                                    val sgnX = if (startScaleX < 0f) -1f else 1f
                                    val sgnY = if (startScaleY < 0f) -1f else 1f
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX; liveY = nextY
                                        liveBezierWidth = startBezierWidth; liveBezierHeight = nextH
                                        liveBezierScaleX = sgnX; liveBezierScaleY = sgnY
                                    } else {
                                        onUpdateBezierGeometry(nextX, nextY, startBezierWidth, nextH, sgnX, sgnY)
                                    }
                                } else if (target != null) {
                                    val deltaCanvas = (curScreen - downScreen) / curScaleNow
                                    val localDy = deltaCanvas.x * axisYx + deltaCanvas.y * axisYy
                                    val signY = if (startScaleY < 0f) -1f else 1f
                                    val t0 = startTightLocal?.let { minOf(it.top * startScaleY, it.bottom * startScaleY) } ?: (-target.height * abs(startScaleY) * 0.5f)
                                    val b0 = startTightLocal?.let { maxOf(it.top * startScaleY, it.bottom * startScaleY) } ?: (target.height * abs(startScaleY) * 0.5f)
                                    val h0 = (b0 - t0).coerceAtLeast(1f)
                                    var newH = (h0 + localDy).coerceAtLeast(16f)
                                    var snappedH: Float? = null
                                    if (currentGridCfg.isMagnetSnapEnabled && abs(target.rotation % 180f) < 1f) {
                                        val snapDist = snapThresholdPx / curScaleNow
                                        val fixedTop = startLayerY + t0
                                        val movingBottom = fixedTop + newH
                                        var bestD = snapDist
                                        val hTargets = buildList {
                                            add(ch / 2f)
                                            if (currentGridOn) currentGridCfg.horizontalGuides.forEach { add(it * ch) }
                                            if (currentRulerOn) currentRulerH.forEach { add(it * ch) }
                                        }
                                        for (hy in hTargets) {
                                            val d = abs(movingBottom - hy)
                                            if (d < bestD) {
                                                bestD = d
                                                snappedH = hy
                                                newH = (hy - fixedTop).coerceAtLeast(16f)
                                            }
                                        }
                                    }
                                    snapVerticalPos = null
                                    snapHorizontalPos = snappedH
                                    val nextAbsSy = (abs(startScaleY) * (newH / h0)).coerceAtLeast(0.02f)
                                    val effRatio = nextAbsSy / abs(startScaleY).coerceAtLeast(0.02f)
                                    val shiftLocalY = t0 * (1f - effRatio)
                                    val nextX = startLayerX + axisYx * shiftLocalY
                                    val nextY = startLayerY + axisYy * shiftLocalY
                                    val nextScaleY = signY * nextAbsSy
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX; liveY = nextY; liveScaleY = nextScaleY
                                    } else {
                                        onTransformLayer(nextX, nextY, null, nextScaleY, null)
                                    }
                                }
                                ActiveHandle.RESIZE_TOP -> if (target is ShapeLayer) {
                                    val deltaCanvas = (curScreen - downScreen) / curScaleNow
                                    val localDy = -(deltaCanvas.x * axisYx + deltaCanvas.y * axisYy)
                                    val absSy = abs(startScaleY).coerceAtLeast(0.01f)
                                    var nextH = (startShapeHeight + localDy / absSy).coerceAtLeast(16f / absSy)
                                    var snappedH: Float? = null
                                    if (currentGridCfg.isMagnetSnapEnabled && abs(target.rotation % 180f) < 1f) {
                                        val snapDist = snapThresholdPx / curScaleNow
                                        val fixedBottom = startLayerY + startShapeHeight * absSy * 0.5f
                                        val movingTop = fixedBottom - nextH * absSy
                                        var bestD = snapDist
                                        val hTargets = buildList {
                                            add(ch / 2f)
                                            if (currentGridOn) currentGridCfg.horizontalGuides.forEach { add(it * ch) }
                                            if (currentRulerOn) currentRulerH.forEach { add(it * ch) }
                                        }
                                        for (hy in hTargets) {
                                            val d = abs(movingTop - hy)
                                            if (d < bestD) {
                                                bestD = d
                                                snappedH = hy
                                                nextH = ((fixedBottom - hy) / absSy).coerceAtLeast(16f / absSy)
                                            }
                                        }
                                    }
                                    snapVerticalPos = null
                                    snapHorizontalPos = snappedH
                                    val deltaVisH = (nextH - startShapeHeight) * absSy
                                    val shiftLocalY = -deltaVisH * 0.5f
                                    val nextX = startLayerX + axisYx * shiftLocalY
                                    val nextY = startLayerY + axisYy * shiftLocalY
                                    val nextCR = (minOf(startWidth, nextH) / 2f) * (startShapeCornerPct / 100f)
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX; liveY = nextY
                                        liveShapeWidth = startWidth; liveShapeHeight = nextH
                                        liveShapeCornerRadius = nextCR; liveShapeCornerPct = startShapeCornerPct
                                    } else {
                                        onUpdateShapeGeometry(nextX, nextY, startWidth, nextH, nextCR, startShapeCornerPct)
                                    }
                                }
                                ActiveHandle.ROTATE -> if (target != null) {
                                    val curAngle = Math.toDegrees(
                                        atan2((curScreen.y - centerScreen.y).toDouble(), (curScreen.x - centerScreen.x).toDouble())
                                    ).toFloat()
                                    val deltaDeg = curAngle - startPointerAngle
                                    var nextRot = (startRot + deltaDeg) % 360f
                                    val cardinals = floatArrayOf(-180f, -90f, 0f, 90f, 180f, 270f)
                                    var snappedCard: Float? = null
                                    for (c in cardinals) {
                                        if (abs(nextRot - c) < 2.2f) { nextRot = c; snappedCard = c; break }
                                    }
                                    if (currentGridCfg.isHapticSnapEnabled && snappedCard != null && snappedCard != prevCardinalSnap) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    prevCardinalSnap = snappedCard
                                    val effDeltaRad = Math.toRadians((nextRot - startRot).toDouble())
                                    val dCos = cos(effDeltaRad).toFloat()
                                    val dSin = sin(effDeltaRad).toFloat()
                                    val relX = startLayerX - tightCenterCanvas.x
                                    val relY = startLayerY - tightCenterCanvas.y
                                    val nextX = tightCenterCanvas.x + relX * dCos - relY * dSin
                                    val nextY = tightCenterCanvas.y + relX * dSin + relY * dCos
                                    liveRotationDeg = nextRot
                                    if (liveGestureLayerId == target.id) {
                                        liveX = nextX; liveY = nextY; liveRotation = nextRot
                                    } else {
                                        onTransformLayer(nextX, nextY, null, null, nextRot)
                                    }
                                }
                                ActiveHandle.PERSPECTIVE_TL,
                                ActiveHandle.PERSPECTIVE_TR,
                                ActiveHandle.PERSPECTIVE_BR,
                                ActiveHandle.PERSPECTIVE_BL,
                                ActiveHandle.PERSPECTIVE_EDGE_T,
                                ActiveHandle.PERSPECTIVE_EDGE_R,
                                ActiveHandle.PERSPECTIVE_EDGE_B,
                                ActiveHandle.PERSPECTIVE_EDGE_L,
                                ActiveHandle.PERSPECTIVE_MESH -> if (target != null) {
                                    val lw = target.width.coerceAtLeast(1f)
                                    val lh = if (target is TextLayer) {
                                        maxOf(target.height, CanvasRenderer.measureTextLayerHeight(target))
                                    } else target.height.coerceAtLeast(1f)
                                    val sx = if (abs(target.scaleX) > 0.05f) target.scaleX else 1f
                                    val sy = if (abs(target.scaleY) > 0.05f) target.scaleY else 1f
                                    val curC = toCanvas(curScreen)
                                    val relX = curC.x - target.x
                                    val relY = curC.y - target.y
                                    val lx = relX * axisXx + relY * axisXy
                                    val ly = relX * axisYx + relY * axisYy
                                    val nx = (lx / (lw * sx) + 0.5f).coerceIn(-3.5f, 4.5f)
                                    val ny = (ly / (lh * sy) + 0.5f).coerceIn(-3.5f, 4.5f)

                                    livePerspDragScreen = curScreen
                                    livePerspNormPt = Offset(nx, ny)

                                    val base = target.perspective
                                    when (mode) {
                                        ActiveHandle.PERSPECTIVE_MESH -> {
                                            if (activeWarpMeshIdx in 0..15) {
                                                val mesh = base.resolvedMeshPoints().toMutableList()
                                                mesh[activeWarpMeshIdx * 2] = nx
                                                mesh[activeWarpMeshIdx * 2 + 1] = ny
                                                val updated = base.copy(
                                                    enabled = true,
                                                    mode = PerspectiveMode.FREE_WARP,
                                                    tlX = mesh[0], tlY = mesh[1],
                                                    trX = mesh[6], trY = mesh[7],
                                                    blX = mesh[24], blY = mesh[25],
                                                    brX = mesh[30], brY = mesh[31],
                                                    meshPoints = mesh
                                                )
                                                onUpdatePerspective(updated)
                                            }
                                        }
                                        ActiveHandle.PERSPECTIVE_EDGE_T,
                                        ActiveHandle.PERSPECTIVE_EDGE_R,
                                        ActiveHandle.PERSPECTIVE_EDGE_B,
                                        ActiveHandle.PERSPECTIVE_EDGE_L -> {
                                            val deltaC = (curScreen - downScreen) / curScaleNow
                                            val dlx = (deltaC.x * axisXx + deltaC.y * axisXy) / (lw * sx)
                                            val dly = (deltaC.x * axisYx + deltaC.y * axisYy) / (lh * sy)
                                            val edgeIdx = when (mode) {
                                                ActiveHandle.PERSPECTIVE_EDGE_T -> 0
                                                ActiveHandle.PERSPECTIVE_EDGE_R -> 1
                                                ActiveHandle.PERSPECTIVE_EDGE_B -> 2
                                                else -> 3
                                            }
                                            val updated = PerspectiveWarpEngine.applySkewEdgeDrag(perspStartConfig, edgeIdx, dlx, dly)
                                            if (PerspectiveWarpEngine.isValidQuad(updated)) {
                                                onUpdatePerspective(updated)
                                            }
                                        }
                                        else -> {
                                            val cornerIdx = when (mode) {
                                                ActiveHandle.PERSPECTIVE_TL -> 0
                                                ActiveHandle.PERSPECTIVE_TR -> 1
                                                ActiveHandle.PERSPECTIVE_BR -> 2
                                                else -> 3
                                            }
                                            val updated = if (base.mode == PerspectiveMode.PERSPECTIVE) {
                                                PerspectiveWarpEngine.applySymmetricalPerspectiveDrag(base, cornerIdx, nx, ny)
                                            } else {
                                                when (cornerIdx) {
                                                    0 -> base.copy(enabled = true, tlX = nx, tlY = ny, meshPoints = emptyList())
                                                    1 -> base.copy(enabled = true, trX = nx, trY = ny, meshPoints = emptyList())
                                                    2 -> base.copy(enabled = true, brX = nx, brY = ny, meshPoints = emptyList())
                                                    else -> base.copy(enabled = true, blX = nx, blY = ny, meshPoints = emptyList())
                                                }
                                            }
                                            if (PerspectiveWarpEngine.isValidQuad(updated)) {
                                                onUpdatePerspective(updated)
                                            }
                                        }
                                    }
                                }
                                ActiveHandle.BEZIER_LAYER_ANCHOR -> if (target is BezierLayer && activeBezierLayerNodeIdx in target.nodes.indices) {
                                    val lw = (target.width * abs(target.scaleX)).coerceAtLeast(1f)
                                    val lh = (target.height * abs(target.scaleY)).coerceAtLeast(1f)
                                    val layerLeft = target.x - lw / 2f
                                    val layerTop = target.y - lh / 2f
                                    val curC = toCanvas(curScreen)
                                    val nx = ((curC.x - layerLeft) / lw).coerceIn(-0.15f, 1.15f)
                                    val ny = ((curC.y - layerTop) / lh).coerceIn(-0.15f, 1.15f)
                                    onUpdateBezierLayer { bl ->
                                        if (activeBezierLayerNodeIdx !in bl.nodes.indices) return@onUpdateBezierLayer bl
                                        val old = bl.nodes[activeBezierLayerNodeIdx]
                                        val dx = nx - old.x
                                        val dy = ny - old.y
                                        val next = bl.nodes.toMutableList()
                                        next[activeBezierLayerNodeIdx] = old.copy(
                                            x = nx, y = ny,
                                            c1x = old.c1x + dx, c1y = old.c1y + dy,
                                            c2x = old.c2x + dx, c2y = old.c2y + dy
                                        )
                                        bl.copy(nodes = next)
                                    }
                                }
                                ActiveHandle.BEZIER_PEN_DRAG_NEW,
                                ActiveHandle.BEZIER_CONVERT_DRAG -> if (target is BezierLayer) {
                                    val lw = (target.width * abs(target.scaleX)).coerceAtLeast(1f)
                                    val lh = (target.height * abs(target.scaleY)).coerceAtLeast(1f)
                                    val layerLeft = target.x - lw / 2f
                                    val layerTop = target.y - lh / 2f
                                    val curC = toCanvas(curScreen)
                                    val cx = ((curC.x - layerLeft) / lw).coerceIn(-0.4f, 1.4f)
                                    val cy = ((curC.y - layerTop) / lh).coerceIn(-0.4f, 1.4f)
                                    onUpdateBezierLayer { bl ->
                                        if (activeBezierLayerNodeIdx !in bl.nodes.indices) return@onUpdateBezierLayer bl
                                        val old = bl.nodes[activeBezierLayerNodeIdx]
                                        val next = bl.nodes.toMutableList()
                                        next[activeBezierLayerNodeIdx] = old.copy(
                                            c2x = cx, c2y = cy,
                                            c1x = 2f * old.x - cx, c1y = 2f * old.y - cy,
                                            isSmooth = true
                                        )
                                        bl.copy(nodes = next)
                                    }
                                }
                                ActiveHandle.BEZIER_FREEFORM_DRAW -> if (target is BezierLayer) {
                                    val lw = (target.width * abs(target.scaleX)).coerceAtLeast(1f)
                                    val lh = (target.height * abs(target.scaleY)).coerceAtLeast(1f)
                                    val layerLeft = target.x - lw / 2f
                                    val layerTop = target.y - lh / 2f
                                    val curC = toCanvas(curScreen)
                                    val nx = ((curC.x - layerLeft) / lw).coerceIn(-0.25f, 1.25f)
                                    val ny = ((curC.y - layerTop) / lh).coerceIn(-0.25f, 1.25f)
                                    val last = freeformPenNormPts.lastOrNull()
                                    if (last == null || hypot(nx - last.x, ny - last.y) > 0.018f) {
                                        freeformPenNormPts = freeformPenNormPts + Offset(nx, ny)
                                    }
                                }
                                ActiveHandle.BEZIER_LAYER_C1 -> if (target is BezierLayer && activeBezierLayerNodeIdx in target.nodes.indices) {
                                    val lw = (target.width * abs(target.scaleX)).coerceAtLeast(1f)
                                    val lh = (target.height * abs(target.scaleY)).coerceAtLeast(1f)
                                    val layerLeft = target.x - lw / 2f
                                    val layerTop = target.y - lh / 2f
                                    val curC = toCanvas(curScreen)
                                    val cx = ((curC.x - layerLeft) / lw).coerceIn(-0.35f, 1.35f)
                                    val cy = ((curC.y - layerTop) / lh).coerceIn(-0.35f, 1.35f)
                                    val breakSym = currentBezierEditAction == 5
                                    onUpdateBezierLayer { bl ->
                                        if (activeBezierLayerNodeIdx !in bl.nodes.indices) return@onUpdateBezierLayer bl
                                        val old = bl.nodes[activeBezierLayerNodeIdx]
                                        val next = bl.nodes.toMutableList()
                                        next[activeBezierLayerNodeIdx] = if (old.isSmooth && !breakSym) {
                                            old.copy(c1x = cx, c1y = cy, c2x = 2f * old.x - cx, c2y = 2f * old.y - cy)
                                        } else {
                                            old.copy(c1x = cx, c1y = cy, isSmooth = false)
                                        }
                                        bl.copy(nodes = next)
                                    }
                                }
                                ActiveHandle.BEZIER_LAYER_C2 -> if (target is BezierLayer && activeBezierLayerNodeIdx in target.nodes.indices) {
                                    val lw = (target.width * abs(target.scaleX)).coerceAtLeast(1f)
                                    val lh = (target.height * abs(target.scaleY)).coerceAtLeast(1f)
                                    val layerLeft = target.x - lw / 2f
                                    val layerTop = target.y - lh / 2f
                                    val curC = toCanvas(curScreen)
                                    val cx = ((curC.x - layerLeft) / lw).coerceIn(-0.35f, 1.35f)
                                    val cy = ((curC.y - layerTop) / lh).coerceIn(-0.35f, 1.35f)
                                    val breakSym = currentBezierEditAction == 5
                                    onUpdateBezierLayer { bl ->
                                        if (activeBezierLayerNodeIdx !in bl.nodes.indices) return@onUpdateBezierLayer bl
                                        val old = bl.nodes[activeBezierLayerNodeIdx]
                                        val next = bl.nodes.toMutableList()
                                        next[activeBezierLayerNodeIdx] = if (old.isSmooth && !breakSym) {
                                            old.copy(c2x = cx, c2y = cy, c1x = 2f * old.x - cx, c1y = 2f * old.y - cy)
                                        } else {
                                            old.copy(c2x = cx, c2y = cy, isSmooth = false)
                                        }
                                        bl.copy(nodes = next)
                                    }
                                }
                                ActiveHandle.WRAP_EDGE_NODE -> if (target != null && activeWrapEdgeNodeIdx >= 0) {
                                    val lw = (target.width * abs(target.scaleX)).coerceAtLeast(1f)
                                    val lh = (target.height * abs(target.scaleY)).coerceAtLeast(1f)
                                    val curC = toCanvas(curScreen)
                                    val relX = curC.x - target.x
                                    val relY = curC.y - target.y
                                    val lx = relX * axisXx + relY * axisXy
                                    val ly = relX * axisYx + relY * axisYy
                                    val nx = (lx / lw + 0.5f).coerceIn(-0.15f, 1.15f)
                                    val ny = (ly / lh + 0.5f).coerceIn(-0.15f, 1.15f)
                                    val basePts = when (target) {
                                        is ImageLayer -> target.textWrapEdgePoints
                                        is ShapeLayer -> target.textWrapEdgePoints
                                        is VectorLayer -> target.textWrapEdgePoints
                                        is BezierLayer -> target.textWrapEdgePoints
                                        else -> emptyList()
                                    }.ifEmpty { org.lumalab.app.engine.TextWrapEngine.defaultEdgePoints() }
                                    if (activeWrapEdgeNodeIdx in basePts.indices) {
                                        val nextPts = basePts.toMutableList()
                                        nextPts[activeWrapEdgeNodeIdx] = StrokePoint(nx, ny)
                                        currentUpdateWrapEdgePoints(target.id, nextPts, false)
                                    }
                                }
                                ActiveHandle.NONE -> Unit
                            }
                        }
                    }

                    if (multiTouchLocked && !currentZoomMode) {
                        val elapsed = android.os.SystemClock.uptimeMillis() - gestureStartMs
                        if (elapsed < 260L && twoFingerPanDist < 14f && twoFingerZoomDelta < 0.04f) {
                            currentTwoFingerUndo()
                        }
                    } else if (mode == ActiveHandle.MASK_BRUSH_STROKE) {
                        onPaintRasterMaskStroke(lastBrushNorm.x, lastBrushNorm.y, lastBrushNorm.x, lastBrushNorm.y, true)
                    } else if (mode == ActiveHandle.FILTER_BRUSH_STROKE) {
                        onPaintFilterBrushStroke(lastBrushNorm.x, lastBrushNorm.y, lastBrushNorm.x, lastBrushNorm.y, true)
                    } else if (mode == ActiveHandle.BEZIER_CONVERT_DRAG && !moved && target is BezierLayer) {
                        // Single tap with Convert Point Tool -> cycle Sharp -> Smooth (C/S) -> Broken/Independent Corner
                        onUpdateBezierLayer { bl ->
                            if (activeBezierLayerNodeIdx !in bl.nodes.indices) return@onUpdateBezierLayer bl
                            val next = bl.nodes.toMutableList()
                            next[activeBezierLayerNodeIdx] = cycleBezierNodeMode(bl.nodes, activeBezierLayerNodeIdx, bl.isClosed)
                            bl.copy(nodes = next)
                        }
                    } else if (mode == ActiveHandle.BEZIER_LAYER_ANCHOR && !moved && target is BezierLayer) {
                        // Double-tap anchor in Direct Select -> cycle Sharp -> Smooth (C/S) -> Broken/Independent Corner
                        val now = System.currentTimeMillis()
                        if (lastBezierNodeTapIdx == activeBezierLayerNodeIdx && (now - lastBezierNodeTapTime) < 380L) {
                            onUpdateBezierLayer { bl ->
                                if (activeBezierLayerNodeIdx !in bl.nodes.indices) return@onUpdateBezierLayer bl
                                val next = bl.nodes.toMutableList()
                                next[activeBezierLayerNodeIdx] = cycleBezierNodeMode(bl.nodes, activeBezierLayerNodeIdx, bl.isClosed)
                                bl.copy(nodes = next)
                            }
                            lastBezierNodeTapIdx = -1
                            lastBezierNodeTapTime = 0L
                        } else {
                            lastBezierNodeTapIdx = activeBezierLayerNodeIdx
                            lastBezierNodeTapTime = now
                        }
                    } else if (mode == ActiveHandle.BEZIER_FREEFORM_DRAW && target is BezierLayer) {
                        val fitted = fitFreeformPointsToBezierNodes(freeformPenNormPts)
                        if (fitted.size >= 2) {
                            onUpdateBezierLayer { bl -> bl.copy(nodes = fitted) }
                            onSelectBezierNode(fitted.lastIndex)
                        }
                        freeformPenNormPts = emptyList()
                    }
                    } finally {
                        pointerActive = false
                        isZoomPanGestureActive = false
                        liveBrushPointerScreen = null
                        snapVerticalPos = null
                        snapHorizontalPos = null
                        liveRotationDeg = null
                        if ((mode == ActiveHandle.RULER_GUIDE_H || mode == ActiveHandle.RULER_GUIDE_V) && activeGuideIdx >= 0) {
                            if (draggedRulerDeleteCue) {
                                onRemoveRulerGuide(mode == ActiveHandle.RULER_GUIDE_H, activeGuideIdx)
                            }
                        }
                        draggedRulerGuide = null
                        draggedRulerDeleteCue = false
                        draggedRulerScreenPos = null
                        if (isDirectTransformMode) {
                            val committedTextW = liveTextWidth
                            val committedTextH = liveTextHeight
                            val committedMode = mode
                            val committedShapeW = liveShapeWidth
                            val committedShapeH = liveShapeHeight
                            val committedShapeCR = liveShapeCornerRadius
                            val committedShapeCRPct = liveShapeCornerPct
                            val committedBezierW = liveBezierWidth
                            val committedBezierH = liveBezierHeight
                            val committedBezierSX = liveBezierScaleX
                            val committedBezierSY = liveBezierScaleY
                            if (moved && target != null && liveGestureLayerId == target.id) {
                                if (mode == ActiveHandle.TEXT_FONT_SIZE && target is TextLayer) {
                                    val ratio = (abs(liveScaleX) / abs(startScaleX).coerceAtLeast(0.001f)).coerceAtLeast(0.03f)
                                    onCommitTextCornerResize(liveX, liveY, ratio, 1)
                                } else if ((mode == ActiveHandle.TEXT_BOX_WIDTH || mode == ActiveHandle.TEXT_BOX_WIDTH_LEFT) &&
                                    target is TextLayer && liveTextWidth > 0f
                                ) {
                                    onTransformLayer(liveX, liveY, null, null, null)
                                    onUpdateTextBox(liveTextWidth, null, if (target.flowGroupId.isNullOrBlank()) 0f else null)
                                } else if (mode == ActiveHandle.TEXT_BOX_HEIGHT && target is TextLayer && liveTextHeight > 0f && !target.flowGroupId.isNullOrBlank()) {
                                    onTransformLayer(liveX, liveY, null, null, null)
                                    onUpdateTextBox(null, null, liveTextHeight)
                                } else if (target is ShapeLayer && liveShapeWidth > 0f && liveShapeHeight > 0f) {
                                    onUpdateShapeGeometry(liveX, liveY, liveShapeWidth, liveShapeHeight, liveShapeCornerRadius, liveShapeCornerPct)
                                } else if (target is BezierLayer && liveBezierWidth > 0f && liveBezierHeight > 0f) {
                                    onUpdateBezierGeometry(liveX, liveY, liveBezierWidth, liveBezierHeight, liveBezierScaleX, liveBezierScaleY)
                                } else {
                                    onTransformLayer(liveX, liveY, liveScaleX, liveScaleY, liveRotation)
                                }
                                onEndGesture()
                            } else if (liveGestureLayerId != null) {
                                onEndGesture()
                            }
                            liveGestureLayerId = null
                            liveTextWidth = 0f
                            liveTextHeight = 0f
                            liveShapeWidth = 0f
                            liveShapeHeight = 0f
                            liveBezierWidth = 0f
                            liveBezierHeight = 0f
                            dragCacheBuildJob?.cancel()
                            val activeCacheToDispose = dragCache
                            val prepCacheToDispose = preparedDragCache
                            if (moved && target != null && activeCacheToDispose != null &&
                                !activeCacheToDispose.belowBitmap.isRecycled &&
                                !activeCacheToDispose.aboveBitmap.isRecycled &&
                                !activeCacheToDispose.activeBitmap.isRecycled
                            ) {
                                val bw = activeCacheToDispose.belowBitmap.width.coerceAtLeast(32)
                                val bh = activeCacheToDispose.belowBitmap.height.coerceAtLeast(32)
                                var snapBmp = commitSnapBitmap
                                if (snapBmp == null || snapBmp.isRecycled || snapBmp.width != bw || snapBmp.height != bh) {
                                    snapBmp?.let { if (!it.isRecycled) it.recycle() }
                                    snapBmp = AndroidBitmap.createBitmap(bw, bh, AndroidBitmap.Config.ARGB_8888)
                                    commitSnapBitmap = snapBmp
                                }
                                val sc = android.graphics.Canvas(snapBmp)
                                sc.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
                                sc.scale(
                                    bw.toFloat() / proj.canvasWidth.coerceAtLeast(1),
                                    bh.toFloat() / proj.canvasHeight.coerceAtLeast(1)
                                )
                                if (committedTextW > 0f && target is TextLayer) {
                                    CanvasRenderer.renderWithDragCacheLiveLayer(
                                        sc,
                                        proj,
                                        activeCacheToDispose,
                                        target.copy(
                                            x = liveX, y = liveY,
                                            width = committedTextW,
                                            height = committedTextH,
                                            areaHeight = when {
                                                committedMode == ActiveHandle.TEXT_BOX_HEIGHT && !target.flowGroupId.isNullOrBlank() -> committedTextH
                                                target.flowGroupId.isNullOrBlank() -> 0f
                                                else -> target.areaHeight
                                            }
                                        )
                                    )
                                } else if (committedShapeW > 0f && committedShapeH > 0f && target is ShapeLayer) {
                                    CanvasRenderer.renderWithDragCacheLiveLayer(
                                        sc,
                                        proj,
                                        activeCacheToDispose,
                                        target.copy(
                                            x = liveX, y = liveY,
                                            width = committedShapeW, height = committedShapeH,
                                            cornerRadius = committedShapeCR, cornerRadiusPercent = committedShapeCRPct
                                        )
                                    )
                                } else if (committedBezierW > 0f && committedBezierH > 0f && target is BezierLayer) {
                                    CanvasRenderer.renderWithDragCacheLiveLayer(
                                        sc,
                                        proj,
                                        activeCacheToDispose,
                                        target.copy(
                                            x = liveX, y = liveY,
                                            width = committedBezierW, height = committedBezierH,
                                            scaleX = committedBezierSX, scaleY = committedBezierSY
                                        )
                                    )
                                } else {
                                    CanvasRenderer.renderWithDragCache(
                                        sc,
                                        proj,
                                        activeCacheToDispose,
                                        liveX,
                                        liveY,
                                        liveScaleX,
                                        liveScaleY,
                                        liveRotation
                                    )
                                }
                                staticCanvasBitmap = snapBmp
                            }
                            dragCache = null
                            dragCacheUnavailable = false
                            val isPureTransformCommit = committedTextW <= 0f && committedShapeW <= 0f && committedBezierW <= 0f
                            if (moved && !isPureTransformCommit) {
                                preparedDragCache = null
                                activeCacheToDispose?.recycle()
                                if (prepCacheToDispose != null && prepCacheToDispose !== activeCacheToDispose) {
                                    prepCacheToDispose.recycle()
                                }
                            } else if (isPureTransformCommit && activeCacheToDispose != null &&
                                !activeCacheToDispose.belowBitmap.isRecycled &&
                                !activeCacheToDispose.aboveBitmap.isRecycled &&
                                !activeCacheToDispose.activeBitmap.isRecycled
                            ) {
                                preparedDragCache = activeCacheToDispose
                                if (prepCacheToDispose != null && prepCacheToDispose !== activeCacheToDispose) {
                                    prepCacheToDispose.recycle()
                                }
                            } else if (activeCacheToDispose != null && activeCacheToDispose !== prepCacheToDispose) {
                                activeCacheToDispose.recycle()
                            }
                        } else if (shouldBatchNonTransform) {
                            onEndGesture()
                        }
                        freeformPenNormPts = emptyList()
                        activePerspPin = ActiveHandle.NONE
                        activeWarpMeshIdx = -1
                        livePerspDragScreen = null
                        livePerspNormPt = null
                    }

                    val canDoubleTapText = target is TextLayer ||
                        (target is BezierLayer && (target.textOnPathEnabled || target.inShapeText.enabled)) ||
                        (target is ShapeLayer && target.inShapeText.enabled) ||
                        (target is ImageLayer && target.inShapeText.enabled)
                    val canDoubleTapPen = (target is ShapeLayer && !target.inShapeText.enabled) ||
                        target is VectorLayer ||
                        (target is BezierLayer && !target.textOnPathEnabled && !target.inShapeText.enabled)
                    if (!moved && target != null && (canDoubleTapText || canDoubleTapPen) && mode == ActiveHandle.MOVE) {
                        val now = System.currentTimeMillis()
                        if (lastTapLayerId == target.id && (now - lastTapTime) < 380L) {
                            if (canDoubleTapText) {
                                onEditTextLayer(target.id)
                            } else {
                                onEditShapeOrVectorAsPenTool(target.id)
                            }
                            lastTapLayerId = null
                            lastTapTime = 0L
                        } else {
                            lastTapLayerId = target.id
                            lastTapTime = now
                        }
                    }
                }
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(layerInteractionModifier)
        ) {
            val totalScale = curTotalScale()
            val artboardScreenW = project.canvasWidth * totalScale
            val artboardScreenH = project.canvasHeight * totalScale
            val artboardOrigin = curArtboardOrigin()

            // Soft elevation shadow behind active canvas frame
            val shadowPad = 3.dp.toPx()
            drawRect(
                color = Color(0x4D000000),
                topLeft = Offset(artboardOrigin.x + shadowPad, artboardOrigin.y + shadowPad),
                size = Size(artboardScreenW, artboardScreenH)
            )

            // Optional 2-page Facing Spread companion page (left verso or right recto)
            val facingPair = facingPageState
            val facingBmp = facingPageBitmap
            if (facingPair != null && facingBmp != null && !facingBmp.isRecycled) {
                val curIdx = project.currentPageIndex.coerceAtLeast(0)
                val isPartnerOnRight = (curIdx % 2 == 0)
                val partnerX = if (isPartnerOnRight) artboardOrigin.x + artboardScreenW else artboardOrigin.x - artboardScreenW
                drawRect(
                    color = Color(0x33000000),
                    topLeft = Offset(partnerX + shadowPad, artboardOrigin.y + shadowPad),
                    size = Size(artboardScreenW, artboardScreenH)
                )
                drawImage(
                    image = facingBmp.asImageBitmap(),
                    dstOffset = IntOffset(partnerX.roundToInt(), artboardOrigin.y.roundToInt()),
                    dstSize = IntSize(artboardScreenW.roundToInt().coerceAtLeast(1), artboardScreenH.roundToInt().coerceAtLeast(1)),
                    alpha = 0.94f
                )
                drawRect(
                    color = LumaColors.CanvasOutline,
                    topLeft = Offset(partnerX, artboardOrigin.y),
                    size = Size(artboardScreenW, artboardScreenH),
                    style = Stroke(width = 1.dp.toPx())
                )
                val spineX = if (isPartnerOnRight) artboardOrigin.x + artboardScreenW else artboardOrigin.x
                drawLine(
                    color = Color(0xAA38BDF8),
                    start = Offset(spineX, artboardOrigin.y),
                    end = Offset(spineX, artboardOrigin.y + artboardScreenH),
                    strokeWidth = 1.5.dp.toPx()
                )
            }

            // 1. PixelLab Light Checkerboard strictly clipped inside canvas bounds when Transparent (single GPU shader call)
            if (project.background is CanvasBackground.Transparent) {
                drawIntoCanvas { composeCanvas ->
                    val native = composeCanvas.nativeCanvas
                    native.save()
                    native.clipRect(
                        artboardOrigin.x,
                        artboardOrigin.y,
                        artboardOrigin.x + artboardScreenW,
                        artboardOrigin.y + artboardScreenH
                    )
                    native.translate(artboardOrigin.x, artboardOrigin.y)
                    native.drawRect(0f, 0f, artboardScreenW, artboardScreenH, checkerPaint)
                    native.restore()
                }
            } else {
                val fallbackArtboardColor = if (staticCanvasBitmap == null) Color(0xFF141414) else Color.Black
                drawRect(fallbackArtboardColor, topLeft = artboardOrigin, size = Size(artboardScreenW, artboardScreenH))
            }

            // 2. Render composition (observe previewRevision, filterRevision, embossRevision, decodeRevision)
            @Suppress("UNUSED_EXPRESSION")
            previewRevision
            @Suppress("UNUSED_EXPRESSION")
            filterRevision
            @Suppress("UNUSED_EXPRESSION")
            material3dRevision
            @Suppress("UNUSED_EXPRESSION")
            embossRevision
            @Suppress("UNUSED_EXPRESSION")
            decodeRevision
            @Suppress("UNUSED_EXPRESSION")
            fontRevision
            val sliderLive = sliderLiveState?.takeIf { liveGestureLayerId == null }
            val sliderWarm = if (liveGestureLayerId == null && sliderLive != null) {
                preparedDragCache?.takeIf {
                    it.layerId == sliderLive.layerId &&
                        it.contentKey == dragCacheContentKey &&
                        !it.belowBitmap.isRecycled &&
                        !it.aboveBitmap.isRecycled &&
                        !it.activeBitmap.isRecycled
                }
            } else null
            val activeDragCache = dragCache ?: sliderWarm
            val activeLiveId = liveGestureLayerId ?: sliderLive?.layerId
            val effLiveX = if (liveGestureLayerId != null) liveX else (sliderLive?.x ?: 0f)
            val effLiveY = if (liveGestureLayerId != null) liveY else (sliderLive?.y ?: 0f)
            val effLiveScaleX = if (liveGestureLayerId != null) liveScaleX else (sliderLive?.scaleX ?: 1f)
            val effLiveScaleY = if (liveGestureLayerId != null) liveScaleY else (sliderLive?.scaleY ?: 1f)
            val effLiveRotation = if (liveGestureLayerId != null) liveRotation else (sliderLive?.rotation ?: 0f)
            drawIntoCanvas { composeCanvas ->
                val native = composeCanvas.nativeCanvas
                native.save()
                native.translate(artboardOrigin.x, artboardOrigin.y)
                native.scale(totalScale, totalScale)
                val validDragCache = activeDragCache?.takeIf {
                    it.layerId == activeLiveId &&
                        !it.belowBitmap.isRecycled &&
                        !it.aboveBitmap.isRecycled &&
                        !it.activeBitmap.isRecycled
                }
                if (activeLiveId != null && liveGestureLayerId != null && liveTextWidth > 0f) {
                    val liveTextLayer = project.layers.firstOrNull { it.id == activeLiveId } as? TextLayer
                    if (validDragCache != null && liveTextLayer != null) {
                        CanvasRenderer.renderWithDragCacheLiveLayer(
                            canvas = native,
                            state = project,
                            cache = validDragCache,
                            liveLayer = liveTextLayer.copy(x = effLiveX, y = effLiveY, width = liveTextWidth, height = liveTextHeight)
                        )
                    } else {
                        val renderProject = project.copy(
                            layers = project.layers.map { l ->
                                if (l.id == activeLiveId && l is TextLayer) {
                                    l.copy(x = effLiveX, y = effLiveY, width = liveTextWidth, height = liveTextHeight)
                                } else l
                            }
                        )
                        CanvasRenderer.renderProject(
                            canvas = native,
                            state = renderProject,
                            bitmapMaxDim = if (BitmapUtils.isLowRamDevice) 640 else 960,
                            synchronous = false
                        )
                    }
                } else if (activeLiveId != null && liveGestureLayerId != null && liveShapeWidth > 0f && liveShapeHeight > 0f) {
                    val liveShapeLayer = project.layers.firstOrNull { it.id == activeLiveId } as? ShapeLayer
                    val updatedShape = liveShapeLayer?.copy(
                        x = effLiveX, y = effLiveY,
                        width = liveShapeWidth, height = liveShapeHeight,
                        cornerRadius = liveShapeCornerRadius, cornerRadiusPercent = liveShapeCornerPct
                    )
                    if (validDragCache != null && updatedShape != null && updatedShape.flowGroupId == null) {
                        CanvasRenderer.renderWithDragCacheLiveLayer(
                            canvas = native,
                            state = project,
                            cache = validDragCache,
                            liveLayer = updatedShape
                        )
                    } else {
                        val renderProject = project.copy(
                            layers = project.layers.map { l ->
                                if (l.id == activeLiveId && updatedShape != null) updatedShape else l
                            }
                        )
                        CanvasRenderer.renderProject(
                            canvas = native,
                            state = renderProject,
                            bitmapMaxDim = if (BitmapUtils.isLowRamDevice) 640 else 960,
                            synchronous = false
                        )
                    }
                } else if (activeLiveId != null && liveGestureLayerId != null && liveBezierWidth > 0f && liveBezierHeight > 0f) {
                    val liveBezier = project.layers.firstOrNull { it.id == activeLiveId } as? BezierLayer
                    val updatedBezier = liveBezier?.copy(
                        x = effLiveX, y = effLiveY,
                        width = liveBezierWidth, height = liveBezierHeight,
                        scaleX = liveBezierScaleX, scaleY = liveBezierScaleY
                    )
                    if (validDragCache != null && updatedBezier != null && updatedBezier.flowGroupId == null) {
                        CanvasRenderer.renderWithDragCacheLiveLayer(
                            canvas = native,
                            state = project,
                            cache = validDragCache,
                            liveLayer = updatedBezier
                        )
                    } else {
                        val renderProject = project.copy(
                            layers = project.layers.map { l ->
                                if (l.id == activeLiveId && updatedBezier != null) updatedBezier else l
                            }
                        )
                        CanvasRenderer.renderProject(
                            canvas = native,
                            state = renderProject,
                            bitmapMaxDim = if (BitmapUtils.isLowRamDevice) 640 else 960,
                            synchronous = false
                        )
                    }
                } else if (validDragCache != null && activeLiveId != null) {
                    CanvasRenderer.renderWithDragCache(
                        canvas = native,
                        state = project,
                        cache = validDragCache,
                        liveX = effLiveX,
                        liveY = effLiveY,
                        liveScaleX = effLiveScaleX,
                        liveScaleY = effLiveScaleY,
                        liveRotation = effLiveRotation
                    )
                } else if (activeLiveId != null) {
                    val renderProject = transformLiveProjectForGroupOrLayer(
                        project = project,
                        liveId = activeLiveId,
                        liveX = effLiveX,
                        liveY = effLiveY,
                        liveScaleX = effLiveScaleX,
                        liveScaleY = effLiveScaleY,
                        liveRotation = effLiveRotation
                    )
                    CanvasRenderer.renderProject(
                        canvas = native,
                        state = renderProject,
                        bitmapMaxDim = if (BitmapUtils.isLowRamDevice) 720 else 960,
                        synchronous = false
                    )
                } else {
                    @Suppress("UNUSED_EXPRESSION")
                    refinedZoomRevision
                    val bmp = staticCanvasBitmap
                    val zBmp = zoomedStaticBitmap
                    val zRect = zoomedStaticRect
                    val curZoomPct = (userZoom * 100f).roundToInt()
                    val isZoomTileValid = zBmp != null && !zBmp.isRecycled && zRect != null &&
                        zoomedStaticContentKey == renderContentKey &&
                        zoomedStaticRevision == refinedZoomRevision &&
                        zoomedStaticZoomPct == curZoomPct
                    val invTotalScale = 1f / totalScale.coerceAtLeast(0.01f)
                    scratchRectF.set(
                        ((-artboardOrigin.x) * invTotalScale).coerceIn(0f, project.canvasWidth.toFloat()),
                        ((-artboardOrigin.y) * invTotalScale).coerceIn(0f, project.canvasHeight.toFloat()),
                        ((viewportSize.width.toFloat() - artboardOrigin.x) * invTotalScale).coerceIn(0f, project.canvasWidth.toFloat()),
                        ((viewportSize.height.toFloat() - artboardOrigin.y) * invTotalScale).coerceIn(0f, project.canvasHeight.toFloat())
                    )
                    if (userZoom > 1.05f && !isZoomPanGestureActive && hideTracedId == null && CanvasRenderer.canRenderDirectVectorFast(project)) {
                        val targetMaxDim = (maxOf(project.canvasWidth, project.canvasHeight) * userZoom * density.density)
                            .roundToInt().coerceIn(DeviceTierManager.maxTileEdgePx, DeviceTierManager.maxEffectEdgePx)
                        CanvasRenderer.renderProject(
                            canvas = native,
                            state = project,
                            bitmapMaxDim = targetMaxDim,
                            synchronous = false,
                            viewportZoom = userZoom,
                            visibleCanvasRect = scratchRectF,
                            displayDensity = density.density,
                            isZoomSettled = isZoomSettled
                        )
                    } else if (userZoom > 1.25f && !isZoomPanGestureActive && isZoomTileValid) {
                        GpuTextureLimits.drawTiledBitmap(native, zBmp!!, zRect!!, staticBlitPaint, scratchRect, scratchTileDstRectF)
                    } else if (bmp != null && !bmp.isRecycled) {
                        scratchRectF.set(0f, 0f, project.canvasWidth.toFloat(), project.canvasHeight.toFloat())
                        GpuTextureLimits.drawTiledBitmap(native, bmp, scratchRectF, staticBlitPaint, scratchRect, scratchTileDstRectF)
                    } else if (hideTracedId == null && CanvasRenderer.canRenderDirectVectorFast(project)) {
                        CanvasRenderer.renderProject(
                            canvas = native,
                            state = project,
                            bitmapMaxDim = DeviceTierManager.maxEffectEdgePx,
                            synchronous = false,
                            viewportZoom = userZoom,
                            visibleCanvasRect = scratchRectF,
                            displayDensity = density.density,
                            isZoomSettled = isZoomSettled
                        )
                    } else {
                        CanvasRenderer.renderProject(
                            canvas = native,
                            state = project,
                            bitmapMaxDim = DeviceTierManager.maxEffectEdgePx,
                            synchronous = false,
                            viewportZoom = userZoom,
                            visibleCanvasRect = scratchRectF,
                            displayDensity = density.density,
                            isZoomSettled = isZoomSettled
                        )
                    }
                }
                native.restore()
            }

            // 3. Live freehand draw stroke preview (smooth quadratic Bezier midpoint curve)
            if (isDrawMode && activeStrokePoints.isNotEmpty() && !drawIsEraser) {
                scratchFreehandPath.reset()
                var prev = canvasToScreen(Offset(activeStrokePoints[0].x, activeStrokePoints[0].y))
                scratchFreehandPath.moveTo(prev.x, prev.y)
                for (i in 1 until activeStrokePoints.size) {
                    val pt = canvasToScreen(Offset(activeStrokePoints[i].x, activeStrokePoints[i].y))
                    scratchFreehandPath.quadraticTo(prev.x, prev.y, (prev.x + pt.x) * 0.5f, (prev.y + pt.y) * 0.5f)
                    prev = pt
                }
                if (activeStrokePoints.size > 1) {
                    scratchFreehandPath.lineTo(prev.x, prev.y)
                }
                drawPath(
                    path = scratchFreehandPath,
                    color = Color(drawColor),
                    style = Stroke(width = (drawSize * totalScale).coerceAtLeast(2f), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            // Crisp 1dp #444444 canvas outline
            drawRect(
                color = LumaColors.CanvasOutline,
                topLeft = artboardOrigin,
                size = Size(artboardScreenW, artboardScreenH),
                style = Stroke(width = 1.dp.toPx())
            )

            // 4. PixelLab Ultra-Thin Shadowed Grid Guides, Margins, Page Columns, Bleed/Slug & Ruler Guides (hidden in Preview Mode)
            if (!isPreviewMode && isGridEnabled) {
                val normalShadowStroke = 1.6.dp.toPx()
                val normalCoreStroke = 0.85.dp.toPx()
                val selShadowStroke = 1.85.dp.toPx()
                val selCoreStroke = 1.25.dp.toPx()
                val snapShadowStroke = 1.8.dp.toPx()
                val snapCoreStroke = 1.2.dp.toPx()
                val normalShadowColor = Color.Black.copy(alpha = 0.35f)
                val selShadowColor = Color.Black.copy(alpha = 0.40f)
                val normalCoreColor = Color.White.copy(alpha = 0.92f)

                gridConfig.horizontalGuides.forEachIndexed { idx, frac ->
                    val gy = artboardOrigin.y + frac * artboardScreenH
                    val isSel = isGridEditMode && selectedGuide == SelectedGuide.Horizontal(idx)
                    val isSnapped = gridConfig.isMagnetSnapEnabled && snapHorizontalPos?.let { abs(it - frac * project.canvasHeight) < 0.75f } == true
                    val start = Offset(artboardOrigin.x, gy)
                    val end = Offset(artboardOrigin.x + artboardScreenW, gy)
                    when {
                        isSnapped -> {
                            drawLine(Color.Black.copy(alpha = 0.30f), start, end, snapShadowStroke)
                            drawLine(Color(0xFFEF4444), start, end, snapCoreStroke)
                        }
                        isSel -> {
                            drawLine(selShadowColor, start, end, selShadowStroke)
                            drawLine(Color(0xFFFACC15), start, end, selCoreStroke)
                        }
                        else -> {
                            drawLine(normalShadowColor, start, end, normalShadowStroke)
                            drawLine(normalCoreColor, start, end, normalCoreStroke)
                        }
                    }
                }
                gridConfig.verticalGuides.forEachIndexed { idx, frac ->
                    val gx = artboardOrigin.x + frac * artboardScreenW
                    val isSel = isGridEditMode && selectedGuide == SelectedGuide.Vertical(idx)
                    val isSnapped = gridConfig.isMagnetSnapEnabled && snapVerticalPos?.let { abs(it - frac * project.canvasWidth) < 0.75f } == true
                    val start = Offset(gx, artboardOrigin.y)
                    val end = Offset(gx, artboardOrigin.y + artboardScreenH)
                    when {
                        isSnapped -> {
                            drawLine(Color.Black.copy(alpha = 0.30f), start, end, snapShadowStroke)
                            drawLine(Color(0xFFEF4444), start, end, snapCoreStroke)
                        }
                        isSel -> {
                            drawLine(selShadowColor, start, end, selShadowStroke)
                            drawLine(Color(0xFFFACC15), start, end, selCoreStroke)
                        }
                        else -> {
                            drawLine(normalShadowColor, start, end, normalShadowStroke)
                            drawLine(normalCoreColor, start, end, normalCoreStroke)
                        }
                    }
                }
            }

            if (!isPreviewMode) {
                val pxPerMm = (maxOf(project.canvasWidth, project.canvasHeight) / 297f).coerceIn(2f, 24f)
                val mTopPx = gridConfig.marginTopMm.coerceAtLeast(0f) * pxPerMm * totalScale
                val mBotPx = gridConfig.marginBottomMm.coerceAtLeast(0f) * pxPerMm * totalScale
                val mInPx = gridConfig.marginInsideMm.coerceAtLeast(0f) * pxPerMm * totalScale
                val mOutPx = gridConfig.marginOutsideMm.coerceAtLeast(0f) * pxPerMm * totalScale
                val mLeft = artboardOrigin.x + mInPx
                val mTop = artboardOrigin.y + mTopPx
                val mW = (artboardScreenW - mInPx - mOutPx).coerceAtLeast(8f)
                val mH = (artboardScreenH - mTopPx - mBotPx).coerceAtLeast(8f)
                val showMarginsOrCols = gridConfig.pageColumnCount > 1 ||
                    (gridConfig.facingPagesEnabled || mTopPx > 0.5f || mInPx > 0.5f) &&
                    (gridConfig.marginTopMm != 5f || gridConfig.marginBottomMm != 5f || gridConfig.marginInsideMm != 5f || gridConfig.marginOutsideMm != 5f || gridConfig.showPrintBleed)
                if (showMarginsOrCols) {
                    drawRect(
                        color = Color(0xBBEC4899),
                        topLeft = Offset(mLeft, mTop),
                        size = Size(mW, mH),
                        style = Stroke(width = 0.9.dp.toPx())
                    )
                }
                if (gridConfig.pageColumnCount > 1) {
                    val cols = gridConfig.pageColumnCount.coerceIn(1, 6)
                    val gPx = gridConfig.pageColumnGutterPx * totalScale
                    val colW = ((mW - (cols - 1) * gPx) / cols).coerceAtLeast(4f)
                    for (cIdx in 0 until cols) {
                        val cxL = mLeft + cIdx * (colW + gPx)
                        val cxR = cxL + colW
                        if (cIdx > 0) {
                            drawLine(Color(0x9938BDF8), Offset(cxL, mTop), Offset(cxL, mTop + mH), 0.9.dp.toPx())
                        }
                        if (cIdx < cols - 1) {
                            drawLine(Color(0x9938BDF8), Offset(cxR, mTop), Offset(cxR, mTop + mH), 0.9.dp.toPx())
                        }
                    }
                }
                if (gridConfig.showPrintBleed) {
                    val bTop = gridConfig.bleedTopMm.coerceAtLeast(0f) * pxPerMm * totalScale
                    val bBot = gridConfig.bleedBottomMm.coerceAtLeast(0f) * pxPerMm * totalScale
                    val bLeft = gridConfig.bleedLeftMm.coerceAtLeast(0f) * pxPerMm * totalScale
                    val bRight = gridConfig.bleedRightMm.coerceAtLeast(0f) * pxPerMm * totalScale
                    // Red Bleed drawn strictly OUTSIDE artboard trim edge (never cutting inside artwork!)
                    drawRect(
                        color = Color(0xDDEF4444),
                        topLeft = Offset(artboardOrigin.x - bLeft, artboardOrigin.y - bTop),
                        size = Size(artboardScreenW + bLeft + bRight, artboardScreenH + bTop + bBot),
                        style = Stroke(width = 1.2.dp.toPx(), pathEffect = bleedDashEffect)
                    )
                    val sTop = gridConfig.slugTopMm.coerceAtLeast(0f) * pxPerMm * totalScale
                    val sBot = gridConfig.slugBottomMm.coerceAtLeast(0f) * pxPerMm * totalScale
                    val sLeft = gridConfig.slugLeftMm.coerceAtLeast(0f) * pxPerMm * totalScale
                    val sRight = gridConfig.slugRightMm.coerceAtLeast(0f) * pxPerMm * totalScale
                    if (sTop > 0.5f || sBot > 0.5f || sLeft > 0.5f || sRight > 0.5f) {
                        drawRect(
                            color = Color(0xAA38BDF8),
                            topLeft = Offset(artboardOrigin.x - bLeft - sLeft, artboardOrigin.y - bTop - sTop),
                            size = Size(
                                artboardScreenW + bLeft + bRight + sLeft + sRight,
                                artboardScreenH + bTop + bBot + sTop + sBot
                            ),
                            style = Stroke(width = 1.0.dp.toPx(), pathEffect = bleedDashEffect)
                        )
                    }
                }
            }

            if (!isPreviewMode && isRulerEnabled) {
                val rulerShadowStroke = 1.5.dp.toPx()
                val rulerCoreStroke = 0.85.dp.toPx()
                val rulerDeleteStroke = 1.2.dp.toPx()
                val rulerShadowColor = Color.Black.copy(alpha = 0.30f)

                rulerHorizontalGuides.forEachIndexed { idx, frac ->
                    val gy = artboardOrigin.y + frac * artboardScreenH
                    val isDeleting = draggedRulerDeleteCue && draggedRulerGuide?.let { it.first && it.second == idx } == true
                    val isSel = selectedRulerGuide == SelectedRulerGuide.Horizontal(idx)
                    val isSnapped = gridConfig.isMagnetSnapEnabled && snapHorizontalPos?.let { abs(it - frac * project.canvasHeight) < 0.75f } == true
                    val start = Offset(0f, gy)
                    val end = Offset(size.width, gy)
                    if (isDeleting || isSnapped) {
                        drawLine(rulerShadowColor, start, end, 1.8.dp.toPx())
                        drawLine(Color(0xFFEF4444), start, end, rulerDeleteStroke)
                    } else {
                        drawLine(rulerShadowColor, start, end, rulerShadowStroke)
                        drawLine(if (isSel) Color.White else Color(0xFFE2E8F0), start, end, rulerCoreStroke)
                    }
                }
                rulerVerticalGuides.forEachIndexed { idx, frac ->
                    val gx = artboardOrigin.x + frac * artboardScreenW
                    val isDeleting = draggedRulerDeleteCue && draggedRulerGuide?.let { !it.first && it.second == idx } == true
                    val isSel = selectedRulerGuide == SelectedRulerGuide.Vertical(idx)
                    val isSnapped = gridConfig.isMagnetSnapEnabled && snapVerticalPos?.let { abs(it - frac * project.canvasWidth) < 0.75f } == true
                    val start = Offset(gx, 0f)
                    val end = Offset(gx, size.height)
                    if (isDeleting || isSnapped) {
                        drawLine(rulerShadowColor, start, end, 1.8.dp.toPx())
                        drawLine(Color(0xFFEF4444), start, end, rulerDeleteStroke)
                    } else {
                        drawLine(rulerShadowColor, start, end, rulerShadowStroke)
                        drawLine(if (isSel) Color.White else Color(0xFFE2E8F0), start, end, rulerCoreStroke)
                    }
                }
            }

            if (gridConfig.isMagnetSnapEnabled) {
                val snapShadowStroke = 1.8.dp.toPx()
                val snapCoreStroke = 1.2.dp.toPx()
                snapVerticalPos?.let { vx ->
                    val sx = artboardOrigin.x + vx * totalScale
                    val start = Offset(sx, artboardOrigin.y)
                    val end = Offset(sx, artboardOrigin.y + artboardScreenH)
                    drawLine(Color.Black.copy(alpha = 0.30f), start, end, snapShadowStroke)
                    drawLine(Color(0xFFEF4444), start, end, snapCoreStroke)
                }
                snapHorizontalPos?.let { hy ->
                    val sy = artboardOrigin.y + hy * totalScale
                    val start = Offset(artboardOrigin.x, sy)
                    val end = Offset(artboardOrigin.x + artboardScreenW, sy)
                    drawLine(Color.Black.copy(alpha = 0.30f), start, end, snapShadowStroke)
                    drawLine(Color(0xFFEF4444), start, end, snapCoreStroke)
                }
            }

            // 5. Selection Bounding Box & Handles (or Mask / Bezier Interactive Overlay)
            val rawSelected = project.selectedLayer
            val selected = if (rawSelected != null && rawSelected.id == activeLiveId) {
                if (rawSelected is TextLayer && liveGestureLayerId != null && liveTextWidth > 0f) {
                    val liveAreaH = if (rawSelected.flowGroupId.isNullOrBlank()) 0f
                    else if (liveTextHeight > 0f && (rawSelected.areaHeight > 0f || abs(liveTextHeight - rawSelected.height) > 1f)) liveTextHeight
                    else rawSelected.areaHeight
                    rawSelected.copy(x = effLiveX, y = effLiveY, width = liveTextWidth, height = liveTextHeight, areaHeight = liveAreaH)
                } else if (rawSelected is ShapeLayer && liveGestureLayerId != null && liveShapeWidth > 0f && liveShapeHeight > 0f) {
                    rawSelected.copy(
                        x = effLiveX, y = effLiveY,
                        width = liveShapeWidth, height = liveShapeHeight,
                        cornerRadius = liveShapeCornerRadius, cornerRadiusPercent = liveShapeCornerPct
                    )
                } else if (rawSelected is BezierLayer && liveGestureLayerId != null && liveBezierWidth > 0f && liveBezierHeight > 0f) {
                    rawSelected.copy(
                        x = effLiveX, y = effLiveY,
                        width = liveBezierWidth, height = liveBezierHeight,
                        scaleX = liveBezierScaleX, scaleY = liveBezierScaleY
                    )
                } else {
                    rawSelected.withTransform(effLiveX, effLiveY, effLiveScaleX, effLiveScaleY, effLiveRotation)
                }
            } else rawSelected
            if (!isPreviewMode && selected != null && selected.isVisible && !isDrawMode && !isLiquifyInteractive) {
                val drawShapeM = layerShapeMask(selected)
                val drawBezierM = layerBezierMask(selected)
                if (isPerspectiveEditMode) {
                    val p = selected.perspective
                    val lw = selected.width.coerceAtLeast(1f)
                    val lh = if (selected is TextLayer) {
                        maxOf(selected.height, CanvasRenderer.measureTextLayerHeight(selected))
                    } else selected.height.coerceAtLeast(1f)
                    val rad = Math.toRadians(selected.rotation.toDouble())
                    val cs = cos(rad).toFloat(); val sn = sin(rad).toFloat()
                    fun pinScr(nx: Float, ny: Float): Offset {
                        val lx = (-0.5f + nx) * lw * selected.scaleX
                        val ly = (-0.5f + ny) * lh * selected.scaleY
                        val cx = selected.x + lx * cs - ly * sn
                        val cy = selected.y + lx * sn + ly * cs
                        return canvasToScreen(Offset(cx, cy))
                    }
                    if (p.mode == PerspectiveMode.FREE_WARP) {
                        val mesh = p.resolvedMeshPoints()
                        // Smooth Catmull-Rom 3x3 spline grid wireframe
                        for (rowStep in 0..3) {
                            val v = rowStep / 3f
                            val splineRow = Path()
                            for (s in 0..24) {
                                val u = s / 24f
                                val pt = PerspectiveWarpEngine.evalMeshPoint(mesh, u, v)
                                val scr = pinScr(pt.x, pt.y)
                                if (s == 0) splineRow.moveTo(scr.x, scr.y) else splineRow.lineTo(scr.x, scr.y)
                            }
                            drawPath(splineRow, Color(0x88222222), style = Stroke(width = 2.dp.toPx()))
                            drawPath(splineRow, Color(0xCCFFFFFF), style = Stroke(width = 1.dp.toPx()))
                        }
                        for (colStep in 0..3) {
                            val u = colStep / 3f
                            val splineCol = Path()
                            for (s in 0..24) {
                                val v = s / 24f
                                val pt = PerspectiveWarpEngine.evalMeshPoint(mesh, u, v)
                                val scr = pinScr(pt.x, pt.y)
                                if (s == 0) splineCol.moveTo(scr.x, scr.y) else splineCol.lineTo(scr.x, scr.y)
                            }
                            drawPath(splineCol, Color(0x88222222), style = Stroke(width = 2.dp.toPx()))
                            drawPath(splineCol, Color(0xCCFFFFFF), style = Stroke(width = 1.dp.toPx()))
                        }
                        for (mIdx in 0 until 16) {
                            val pt = pinScr(mesh[mIdx * 2], mesh[mIdx * 2 + 1])
                            val isAct = activePerspPin == ActiveHandle.PERSPECTIVE_MESH && activeWarpMeshIdx == mIdx
                            val r = if (mIdx in listOf(0, 3, 12, 15)) 9.dp.toPx() else 6.5.dp.toPx()
                            drawCircle(Color(0x88262626), radius = r + 1.5.dp.toPx(), center = pt)
                            drawCircle(if (isAct) Color.White else Color(0xFFE5E5E5), radius = r, center = pt, style = Stroke(width = 2.2.dp.toPx()))
                            if (isAct) drawCircle(Color.White, radius = 3.5.dp.toPx(), center = pt)
                        }
                    } else {
                        val pTL = pinScr(p.tlX, p.tlY)
                        val pTR = pinScr(p.trX, p.trY)
                        val pBR = pinScr(p.brX, p.brY)
                        val pBL = pinScr(p.blX, p.blY)
                        val gridMat = android.graphics.Matrix()
                        val unitRect = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
                        val dstQuad = floatArrayOf(pTL.x, pTL.y, pTR.x, pTR.y, pBR.x, pBR.y, pBL.x, pBL.y)
                        if (gridMat.setPolyToPoly(unitRect, 0, dstQuad, 0, 4)) {
                            val ptBuf = FloatArray(4)
                            for (step in 1..3) {
                                val t = step * 0.25f
                                ptBuf[0] = 0f; ptBuf[1] = t; ptBuf[2] = 1f; ptBuf[3] = t
                                gridMat.mapPoints(ptBuf)
                                drawLine(Color(0x88222222), Offset(ptBuf[0], ptBuf[1]), Offset(ptBuf[2], ptBuf[3]), strokeWidth = 2.dp.toPx())
                                drawLine(Color(0x99FFFFFF), Offset(ptBuf[0], ptBuf[1]), Offset(ptBuf[2], ptBuf[3]), strokeWidth = 1.dp.toPx())
                                ptBuf[0] = t; ptBuf[1] = 0f; ptBuf[2] = t; ptBuf[3] = 1f
                                gridMat.mapPoints(ptBuf)
                                drawLine(Color(0x88222222), Offset(ptBuf[0], ptBuf[1]), Offset(ptBuf[2], ptBuf[3]), strokeWidth = 2.dp.toPx())
                                drawLine(Color(0x99FFFFFF), Offset(ptBuf[0], ptBuf[1]), Offset(ptBuf[2], ptBuf[3]), strokeWidth = 1.dp.toPx())
                            }
                        }
                        val qPath = scratchOverlayPath.apply {
                            reset()
                            moveTo(pTL.x, pTL.y); lineTo(pTR.x, pTR.y); lineTo(pBR.x, pBR.y); lineTo(pBL.x, pBL.y); close()
                        }
                        drawPath(qPath, Color(0x88222222), style = Stroke(width = 2.4.dp.toPx()))
                        drawPath(qPath, Color(0xCCFFFFFF), style = Stroke(width = 1.2.dp.toPx()))
                        val ringR = 10.dp.toPx()
                        listOf(pTL, pTR, pBR, pBL).forEachIndexed { idx, pt ->
                            val isActivePin = (idx == 0 && activePerspPin == ActiveHandle.PERSPECTIVE_TL) ||
                                (idx == 1 && activePerspPin == ActiveHandle.PERSPECTIVE_TR) ||
                                (idx == 2 && activePerspPin == ActiveHandle.PERSPECTIVE_BR) ||
                                (idx == 3 && activePerspPin == ActiveHandle.PERSPECTIVE_BL)
                            drawCircle(Color(0x66000000), radius = ringR + 2.dp.toPx(), center = pt, style = Stroke(width = 2.dp.toPx()))
                            drawCircle(
                                color = if (isActivePin) Color.White else Color(0xDDE5E5E5),
                                radius = ringR,
                                center = pt,
                                style = Stroke(width = 2.4.dp.toPx())
                            )
                        }
                        if (p.mode == PerspectiveMode.SKEW) {
                            val midPts = listOf(
                                ActiveHandle.PERSPECTIVE_EDGE_T to Offset((pTL.x + pTR.x) / 2f, (pTL.y + pTR.y) / 2f),
                                ActiveHandle.PERSPECTIVE_EDGE_R to Offset((pTR.x + pBR.x) / 2f, (pTR.y + pBR.y) / 2f),
                                ActiveHandle.PERSPECTIVE_EDGE_B to Offset((pBL.x + pBR.x) / 2f, (pBL.y + pBR.y) / 2f),
                                ActiveHandle.PERSPECTIVE_EDGE_L to Offset((pTL.x + pBL.x) / 2f, (pTL.y + pBL.y) / 2f)
                            )
                            val dr = 7.dp.toPx()
                            midPts.forEach { (hEnum, mp) ->
                                val isActEdge = activePerspPin == hEnum
                                val diamond = scratchOverlayPath.apply {
                                    reset()
                                    moveTo(mp.x, mp.y - dr); lineTo(mp.x + dr, mp.y); lineTo(mp.x, mp.y + dr); lineTo(mp.x - dr, mp.y); close()
                                }
                                drawPath(diamond, if (isActEdge) Color.White else Color(0xFF262626))
                                drawPath(diamond, Color.White, style = Stroke(width = 1.6.dp.toPx()))
                            }
                        }
                    }

                    // Offset Loupe / Precision Crosshair Reticle above active finger during corner/warp drag
                    val dragScr = livePerspDragScreen
                    if (dragScr != null) {
                        val loupeR = 26.dp.toPx()
                        val loupeCenter = Offset(dragScr.x, (dragScr.y - 68.dp.toPx()).coerceAtLeast(loupeR + 8.dp.toPx()))
                        drawLine(Color(0x88FFFFFF), dragScr, Offset(loupeCenter.x, loupeCenter.y + loupeR), strokeWidth = 1.4.dp.toPx())
                        drawCircle(Color(0xD90A0A0A), radius = loupeR, center = loupeCenter)
                        drawCircle(Color.White, radius = loupeR, center = loupeCenter, style = Stroke(width = 2.dp.toPx()))
                        val ch = 9.dp.toPx()
                        drawLine(Color.White, Offset(loupeCenter.x - ch, loupeCenter.y), Offset(loupeCenter.x + ch, loupeCenter.y), strokeWidth = 1.4.dp.toPx())
                        drawLine(Color.White, Offset(loupeCenter.x, loupeCenter.y - ch), Offset(loupeCenter.x, loupeCenter.y + ch), strokeWidth = 1.4.dp.toPx())
                        livePerspNormPt?.let { np ->
                            drawIntoCanvas { c ->
                                c.nativeCanvas.drawText("${(np.x * 100).roundToInt()},${(np.y * 100).roundToInt()}%", loupeCenter.x, loupeCenter.y - 12.dp.toPx(), perspLoupePaint)
                            }
                        }
                    }
                } else if (isBezierLayerEditMode && selected is BezierLayer) {
                    val lw = selected.width * abs(selected.scaleX)
                    val lh = selected.height * abs(selected.scaleY)
                    val layerLeft = selected.x - lw / 2f
                    val layerTop = selected.y - lh / 2f

                    // Live Freeform Pen preview stroke (quadratic Bezier midpoint smooth)
                    if (freeformPenNormPts.size >= 2) {
                        val fPath = Path()
                        var prev = canvasToScreen(Offset(layerLeft + freeformPenNormPts[0].x * lw, layerTop + freeformPenNormPts[0].y * lh))
                        fPath.moveTo(prev.x, prev.y)
                        for (i in 1 until freeformPenNormPts.size) {
                            val pt = freeformPenNormPts[i]
                            val s = canvasToScreen(Offset(layerLeft + pt.x * lw, layerTop + pt.y * lh))
                            fPath.quadraticTo(prev.x, prev.y, (prev.x + s.x) * 0.5f, (prev.y + s.y) * 0.5f)
                            prev = s
                        }
                        fPath.lineTo(prev.x, prev.y)
                        drawPath(fPath, Color.White, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }

                    // Monochrome crisp Bezier wireframe + tangent handles + square anchor nodes
                    if (selected.nodes.size >= 2) {
                        val wirePath = Path()
                        selected.nodes.forEachIndexed { i, n ->
                            val a = canvasToScreen(Offset(layerLeft + n.x * lw, layerTop + n.y * lh))
                            if (i == 0) {
                                wirePath.moveTo(a.x, a.y)
                            } else {
                                val p = selected.nodes[i - 1]
                                val pc2 = canvasToScreen(Offset(layerLeft + p.c2x * lw, layerTop + p.c2y * lh))
                                val nc1 = canvasToScreen(Offset(layerLeft + n.c1x * lw, layerTop + n.c1y * lh))
                                wirePath.cubicTo(pc2.x, pc2.y, nc1.x, nc1.y, a.x, a.y)
                            }
                        }
                        if (selected.isClosed && selected.nodes.size >= 3) {
                            val lastN = selected.nodes.last()
                            val firstN = selected.nodes.first()
                            val lc2 = canvasToScreen(Offset(layerLeft + lastN.c2x * lw, layerTop + lastN.c2y * lh))
                            val fc1 = canvasToScreen(Offset(layerLeft + firstN.c1x * lw, layerTop + firstN.c1y * lh))
                            val fa = canvasToScreen(Offset(layerLeft + firstN.x * lw, layerTop + firstN.y * lh))
                            wirePath.cubicTo(lc2.x, lc2.y, fc1.x, fc1.y, fa.x, fa.y)
                            wirePath.close()
                        }
                        drawPath(wirePath, Color(0x88262626), style = Stroke(width = 2.6.dp.toPx()))
                        drawPath(wirePath, Color(0xEEFFFFFF), style = Stroke(width = 1.5.dp.toPx()))
                    }

                    val sqHalf = 5.5.dp.toPx()
                    val hRad = 4.5.dp.toPx()
                    selected.nodes.forEachIndexed { idx, n ->
                        val anchor = canvasToScreen(Offset(layerLeft + n.x * lw, layerTop + n.y * lh))
                        val c1 = canvasToScreen(Offset(layerLeft + n.c1x * lw, layerTop + n.c1y * lh))
                        val c2 = canvasToScreen(Offset(layerLeft + n.c2x * lw, layerTop + n.c2y * lh))
                        val isSel = idx == selectedBezierNodeIdx

                        val hLineCol = if (n.isSmooth) Color(0xDDE5E5E5) else Color(0xDDF59E0B)
                        val hDotCol = if (n.isSmooth) Color(0xFF262626) else Color(0xFFF59E0B)
                        if (hypot(c1.x - anchor.x, c1.y - anchor.y) > 4f) {
                            drawLine(hLineCol, anchor, c1, strokeWidth = 1.4.dp.toPx())
                            drawCircle(hDotCol, radius = hRad, center = c1)
                            drawCircle(Color.White, radius = hRad, center = c1, style = Stroke(1.4.dp.toPx()))
                        }
                        if (hypot(c2.x - anchor.x, c2.y - anchor.y) > 4f) {
                            drawLine(hLineCol, anchor, c2, strokeWidth = 1.4.dp.toPx())
                            drawCircle(hDotCol, radius = hRad, center = c2)
                            drawCircle(Color.White, radius = hRad, center = c2, style = Stroke(1.4.dp.toPx()))
                        }

                        drawRect(
                            color = if (isSel) Color(0xFF262626) else Color.White,
                            topLeft = Offset(anchor.x - sqHalf, anchor.y - sqHalf),
                            size = Size(sqHalf * 2f, sqHalf * 2f)
                        )
                        drawRect(
                            color = if (isSel) Color.White else Color(0xFF262626),
                            topLeft = Offset(anchor.x - sqHalf, anchor.y - sqHalf),
                            size = Size(sqHalf * 2f, sqHalf * 2f),
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                    }
                } else if (isMaskEditMode && drawShapeM != null && drawBezierM != null) {
                    val lw = (selected.width * abs(selected.scaleX)).coerceAtLeast(1f)
                    val lh = ((if (selected is TextLayer) maxOf(selected.height, CanvasRenderer.measureTextLayerHeight(selected)) else selected.height) * abs(selected.scaleY)).coerceAtLeast(1f)
                    val mRad = Math.toRadians(selected.rotation.toDouble())
                    val mCos = cos(mRad).toFloat(); val mSin = sin(mRad).toFloat()
                    fun maskNormScr(nx: Float, ny: Float): Offset {
                        val lx = (nx - 0.5f) * lw
                        val ly = (ny - 0.5f) * lh
                        return canvasToScreen(Offset(selected.x + lx * mCos - ly * mSin, selected.y + lx * mSin + ly * mCos))
                    }

                    if (maskEditMode == 2) {
                        // Brush Mask outline box around layer
                        val corners = computeLayerScreenCorners(selected) { canvasToScreen(it) }
                        val boxPath = scratchOverlayPath.apply {
                            reset()
                            moveTo(corners[0].x, corners[0].y); lineTo(corners[1].x, corners[1].y)
                            lineTo(corners[2].x, corners[2].y); lineTo(corners[3].x, corners[3].y); close()
                        }
                        drawPath(boxPath, Color(0xAAFFFFFF), style = Stroke(width = 1.5.dp.toPx()))
                    } else if (maskEditTabIsBezier || maskEditMode == 1) {
                        val pts = drawBezierM.points
                        if (pts.size >= 2) {
                            val n = pts.size
                            val bPath = scratchOverlayPath.apply { reset() }
                            if (n == 2 || !drawBezierM.isClosed) {
                                val p0 = maskNormScr(pts[0].x, pts[0].y)
                                bPath.moveTo(p0.x, p0.y)
                                for (i in 1 until n) {
                                    val prev = maskNormScr(pts[i - 1].x, pts[i - 1].y)
                                    val curr = maskNormScr(pts[i].x, pts[i].y)
                                    bPath.quadraticTo(prev.x, prev.y, (prev.x + curr.x) * 0.5f, (prev.y + curr.y) * 0.5f)
                                }
                                val pLast = maskNormScr(pts.last().x, pts.last().y)
                                bPath.lineTo(pLast.x, pLast.y)
                                if (drawBezierM.isClosed) bPath.close()
                            } else {
                                val s0 = maskNormScr(pts[n - 1].x, pts[n - 1].y)
                                val s1 = maskNormScr(pts[0].x, pts[0].y)
                                bPath.moveTo((s0.x + s1.x) * 0.5f, (s0.y + s1.y) * 0.5f)
                                for (i in 0 until n) {
                                    val c = maskNormScr(pts[i].x, pts[i].y)
                                    val nxPt = maskNormScr(pts[(i + 1) % n].x, pts[(i + 1) % n].y)
                                    bPath.quadraticTo(c.x, c.y, (c.x + nxPt.x) * 0.5f, (c.y + nxPt.y) * 0.5f)
                                }
                                bPath.close()
                            }
                            drawPath(bPath, LumaColors.NeonCyan, style = Stroke(2.4f))
                        }
                        pts.forEachIndexed { idx, pt ->
                            val scr = maskNormScr(pt.x, pt.y)
                            val sel = idx == selectedBezierIndex
                            drawCircle(if (sel) LumaColors.NeonCyan else Color.White, radius = 12f, center = scr)
                            drawCircle(LumaColors.ElectricBlue, radius = 7f, center = scr)
                        }
                    } else if (drawShapeM.type != ShapeMaskType.NONE) {
                        val m = drawShapeM
                        val mCenter = maskNormScr(m.centerX, m.centerY)
                        val mResize = maskNormScr(m.centerX + m.width / 2f, m.centerY + m.height / 2f)
                        val mRotate = maskNormScr(m.centerX + m.width / 2f, m.centerY - m.height / 2f)
                        val mFeather = maskNormScr(m.centerX, m.centerY - m.height / 2f - m.feather * 0.35f)
                        val mTop = maskNormScr(m.centerX, m.centerY - m.height / 2f)
                        val mTl = maskNormScr(m.centerX - m.width / 2f, m.centerY - m.height / 2f)
                        val mTr = maskNormScr(m.centerX + m.width / 2f, m.centerY - m.height / 2f)
                        val mBr = maskNormScr(m.centerX + m.width / 2f, m.centerY + m.height / 2f)
                        val mBl = maskNormScr(m.centerX - m.width / 2f, m.centerY + m.height / 2f)
                        val mRectPath = Path().apply {
                            moveTo(mTl.x, mTl.y); lineTo(mTr.x, mTr.y); lineTo(mBr.x, mBr.y); lineTo(mBl.x, mBl.y); close()
                        }
                        drawPath(mRectPath, LumaColors.NeonCyan, style = Stroke(width = 2.2f))
                        drawLine(Color(0xFFFDE047), mTop, mFeather, strokeWidth = 2.5f)
                        drawCircle(Color(0xFFFDE047), radius = 12f, center = mFeather)
                        drawCircle(Color.White, radius = 10f, center = mCenter)
                        drawCircle(LumaColors.ElectricBlue, radius = 6f, center = mCenter)
                        drawCircle(LumaColors.NeonCyan, radius = 11f, center = mResize)
                        drawCircle(LumaColors.ElectricBlue, radius = 11f, center = mRotate)
                    }
                } else {
                    val corners = computeLayerScreenCorners(selected) { canvasToScreen(it) }
                    selectionBoxPath.reset()
                    selectionBoxPath.moveTo(corners[0].x, corners[0].y)
                    selectionBoxPath.lineTo(corners[1].x, corners[1].y)
                    selectionBoxPath.lineTo(corners[2].x, corners[2].y)
                    selectionBoxPath.lineTo(corners[3].x, corners[3].y)
                    selectionBoxPath.close()
                    val boxPath = selectionBoxPath
                    val isDashedFrame = selected is ShapeLayer ||
                        (selected is TextLayer && selected.wrapInEnabled) ||
                        (selected is BezierLayer && selected.inShapeText.enabled) ||
                        (selected is ImageLayer && selected.inShapeText.enabled)
                    val borderStroke = if (selected is TextLayer && selected.wrapInEnabled) 1.0.dp.toPx() else 1.5.dp.toPx()
                    val borderColor = if (selected.isLocked) Color(0xFFF59E0B) else Color(0xFFE0E0E0)
                    val boxStyle = if (isDashedFrame) {
                        Stroke(
                            width = borderStroke,
                            pathEffect = shapeDashEffect
                        )
                    } else {
                        Stroke(width = borderStroke)
                    }
                    // Subtle dark outer stroke + crisp border (1dp dashed guide for ShapeLayer & Text Frames)
                    drawPath(
                        path = boxPath,
                        color = Color(0x88000000),
                        style = if (isDashedFrame) {
                            Stroke(
                                width = borderStroke + 1.2.dp.toPx(),
                                pathEffect = shapeDashEffect
                            )
                        } else {
                            Stroke(width = borderStroke + 1.4.dp.toPx())
                        }
                    )
                    drawPath(path = boxPath, color = borderColor, style = boxStyle)

                    if (!selected.isLocked) {
                        val topMid = Offset((corners[0].x + corners[1].x) / 2f, (corners[0].y + corners[1].y) / 2f)
                        val rightMid = Offset((corners[1].x + corners[2].x) / 2f, (corners[1].y + corners[2].y) / 2f)
                        val leftMid = Offset((corners[3].x + corners[0].x) / 2f, (corners[3].y + corners[0].y) / 2f)
                        val bottomMid = Offset((corners[2].x + corners[3].x) / 2f, (corners[2].y + corners[3].y) / 2f)
                        val wScreen = hypot(corners[1].x - corners[0].x, corners[1].y - corners[0].y)
                        val hScreen = hypot(corners[2].x - corners[1].x, corners[2].y - corners[1].y)
                        val circleR = 6.5.dp.toPx() // 13dp solid white circle handle

                        if (selected is TextLayer) {
                            val (cornerPt, isOffset) = computeOutwardCornerHandle(
                                corners, 3, wScreen, hScreen, smallLayerWThreshPx, smallLayerHThreshPx, smallCornerOffsetPx
                            )
                            if (isOffset) {
                                drawLine(Color(0xAAFFFFFF), corners[3], cornerPt, strokeWidth = 1.1.dp.toPx())
                            }
                            // Exact PixelLab Text Selection: Bottom-Left white circle (Scale) + Right vertical white pill (Wrap Width)
                            drawCircle(Color(0x88000000), radius = circleR + 1.4.dp.toPx(), center = cornerPt)
                            drawCircle(Color.White, radius = circleR, center = cornerPt)

                            if (hScreen >= 20.dp.toPx()) {
                                val vEdge = corners[2] - corners[1]
                                val vLen = hypot(vEdge.x, vEdge.y).coerceAtLeast(1f)
                                val pillDir = Offset(vEdge.x / vLen, vEdge.y / vLen)
                                val pillHalf = (minOf(10.dp.toPx(), vLen * 0.30f)).coerceAtLeast(4.dp.toPx())
                                val pStart = rightMid - pillDir * pillHalf
                                val pEnd = rightMid + pillDir * pillHalf
                                drawLine(Color(0x88000000), pStart, pEnd, strokeWidth = 7.2.dp.toPx(), cap = StrokeCap.Round)
                                drawLine(Color.White, pStart, pEnd, strokeWidth = 4.6.dp.toPx(), cap = StrokeCap.Round)
                            }
                            if (wScreen >= 20.dp.toPx() && !selected.flowGroupId.isNullOrBlank()) {
                                val hEdge = corners[2] - corners[3]
                                val hLen = hypot(hEdge.x, hEdge.y).coerceAtLeast(1f)
                                val pillDir = Offset(hEdge.x / hLen, hEdge.y / hLen)
                                val pillHalf = (minOf(10.dp.toPx(), hLen * 0.30f)).coerceAtLeast(4.dp.toPx())
                                val pStart = bottomMid - pillDir * pillHalf
                                val pEnd = bottomMid + pillDir * pillHalf
                                drawLine(Color(0x88000000), pStart, pEnd, strokeWidth = 7.2.dp.toPx(), cap = StrokeCap.Round)
                                drawLine(Color.White, pStart, pEnd, strokeWidth = 4.6.dp.toPx(), cap = StrokeCap.Round)
                            }
                        } else if (selected is ShapeLayer) {
                            val (cornerPt, isOffset) = computeOutwardCornerHandle(
                                corners, 2, wScreen, hScreen, smallLayerWThreshPx, smallLayerHThreshPx, smallCornerOffsetPx
                            )
                            if (isOffset) {
                                drawLine(Color(0xAAFFFFFF), corners[2], cornerPt, strokeWidth = 1.1.dp.toPx())
                            }
                            // PixelLab-Exact Shape Selection: Bottom-Right corner circle + 4 distinct edge-midpoint circular drag handles
                            drawCircle(Color(0x88000000), radius = circleR + 1.4.dp.toPx(), center = cornerPt)
                            drawCircle(Color.White, radius = circleR, center = cornerPt)

                            val edgeMin = 20.dp.toPx()
                            val crossMin = 14.dp.toPx()
                            val edgeHandleR = 5.5.dp.toPx()
                            if (wScreen >= edgeMin && hScreen >= crossMin) {
                                listOf(topMid, bottomMid).forEach { pt ->
                                    drawCircle(Color(0x99000000), radius = edgeHandleR + 1.4.dp.toPx(), center = pt)
                                    drawCircle(Color.White, radius = edgeHandleR, center = pt)
                                }
                            }
                            if (hScreen >= edgeMin && wScreen >= crossMin) {
                                listOf(leftMid, rightMid).forEach { pt ->
                                    drawCircle(Color(0x99000000), radius = edgeHandleR + 1.4.dp.toPx(), center = pt)
                                    drawCircle(Color.White, radius = edgeHandleR, center = pt)
                                }
                            }
                        } else {
                            val (cornerPt, isOffset) = computeOutwardCornerHandle(
                                corners, 3, wScreen, hScreen, smallLayerWThreshPx, smallLayerHThreshPx, smallCornerOffsetPx
                            )
                            if (isOffset) {
                                drawLine(Color(0xAAFFFFFF), corners[3], cornerPt, strokeWidth = 1.1.dp.toPx())
                            }
                            // Exact PixelLab Layer Selection: Bottom-Left white circle (Scale) + Right-side vertical pill handle
                            drawCircle(Color(0x88000000), radius = circleR + 1.4.dp.toPx(), center = cornerPt)
                            drawCircle(Color.White, radius = circleR, center = cornerPt)

                            val edgeMin = 24.dp.toPx()
                            val crossMin = 14.dp.toPx()
                            if (hScreen >= edgeMin && wScreen >= crossMin) {
                                val vEdge = corners[2] - corners[1]
                                val vLen = hypot(vEdge.x, vEdge.y).coerceAtLeast(1f)
                                val pillDir = Offset(vEdge.x / vLen, vEdge.y / vLen)
                                val pillHalf = (minOf(10.dp.toPx(), vLen * 0.25f)).coerceAtLeast(4.dp.toPx())
                                val pStart = rightMid - pillDir * pillHalf
                                val pEnd = rightMid + pillDir * pillHalf
                                drawLine(Color(0x88000000), pStart, pEnd, strokeWidth = 7.2.dp.toPx(), cap = StrokeCap.Round)
                                drawLine(Color.White, pStart, pEnd, strokeWidth = 4.6.dp.toPx(), cap = StrokeCap.Round)
                            }
                        }

                        // 3. Bottom-center curved rotate arc (◡) neatly anchored outward from bottom edge
                        val (rotCenter, outAngleDeg) = computeBottomCenterRotateHandle(corners, topMid, bottomMid, rotateArcOffsetPx)
                        val arcR = 9.5.dp.toPx()
                        val arcStart = outAngleDeg - 70f
                        val arcTopLeft = Offset(rotCenter.x - arcR, rotCenter.y - arcR)
                        val arcSize = Size(arcR * 2f, arcR * 2f)
                        drawArc(
                            color = Color(0x99000000),
                            startAngle = arcStart,
                            sweepAngle = 140f,
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcSize,
                            style = Stroke(width = 3.8.dp.toPx(), cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = Color.White,
                            startAngle = arcStart,
                            sweepAngle = 140f,
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcSize,
                            style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }

                    // Draggable Edge Wrap Contour Nodes (visible ONLY while selected)
                    val wrapModeSel = when (selected) {
                        is ImageLayer -> selected.textWrapMode
                        is ShapeLayer -> selected.textWrapMode
                        is VectorLayer -> selected.textWrapMode
                        is BezierLayer -> selected.textWrapMode
                        else -> TextWrapMode.NONE
                    }
                    if (wrapModeSel == TextWrapMode.EDGE) {
                        val edgePts = when (selected) {
                            is ImageLayer -> selected.textWrapEdgePoints
                            is ShapeLayer -> selected.textWrapEdgePoints
                            is VectorLayer -> selected.textWrapEdgePoints
                            is BezierLayer -> selected.textWrapEdgePoints
                            else -> emptyList()
                        }.ifEmpty { org.lumalab.app.engine.TextWrapEngine.defaultEdgePoints() }
                        val lw = (selected.width * abs(selected.scaleX)).coerceAtLeast(1f)
                        val lh = (selected.height * abs(selected.scaleY)).coerceAtLeast(1f)
                        val rRad = Math.toRadians(selected.rotation.toDouble())
                        val rCos = cos(rRad).toFloat(); val rSin = sin(rRad).toFloat()
                        val scrPts = edgePts.map { pt ->
                            val lx = (pt.x - 0.5f) * lw
                            val ly = (pt.y - 0.5f) * lh
                            canvasToScreen(Offset(selected.x + lx * rCos - ly * rSin, selected.y + lx * rSin + ly * rCos))
                        }
                        if (scrPts.size >= 3) {
                            val ePath = scratchOverlayPath.apply {
                                reset()
                                moveTo(scrPts[0].x, scrPts[0].y)
                                for (i in 1 until scrPts.size) lineTo(scrPts[i].x, scrPts[i].y)
                                close()
                            }
                            drawPath(ePath, Color(0xCC38BDF8), style = Stroke(1.3.dp.toPx(), pathEffect = linkDashEffect))
                            scrPts.forEach { sp ->
                                drawCircle(Color(0xFF0F172A), radius = 6.dp.toPx(), center = sp)
                                drawCircle(Color(0xFF38BDF8), radius = 6.dp.toPx(), center = sp, style = Stroke(1.8.dp.toPx()))
                            }
                        }
                    }

                    // Linked Native TextLayer Flow Chain Badges (1, 2, 3) & Connector Lines (visible ONLY while selected)
                    val selTextFlowId = (selected as? TextLayer)?.flowGroupId
                    if (!selTextFlowId.isNullOrBlank()) {
                        val tChain = org.lumalab.app.engine.TextWrapEngine.resolveLinkedTextChain(project.layers, selTextFlowId)
                        if (tChain.isNotEmpty()) {
                            val badgeR = 8.dp.toPx()
                            val chainCenters = tChain.map { f ->
                                val liveF = if (f.id == selected.id) selected else f
                                canvasToScreen(Offset(liveF.x, liveF.y))
                            }
                            for (i in 0 until chainCenters.lastIndex) {
                                drawLine(
                                    color = Color(0xCC38BDF8),
                                    start = chainCenters[i],
                                    end = chainCenters[i + 1],
                                    strokeWidth = 1.2.dp.toPx(),
                                    pathEffect = linkDashEffect
                                )
                            }
                            tChain.forEachIndexed { idx, f ->
                                val liveF = if (f.id == selected.id) selected else f
                                val fc = computeLayerScreenCorners(liveF) { canvasToScreen(it) }
                                val badgePos = fc[0]
                                drawCircle(Color(0xFF262626), radius = badgeR, center = badgePos)
                                drawCircle(Color(0xFF38BDF8), radius = badgeR, center = badgePos, style = Stroke(1.3.dp.toPx()))
                                drawIntoCanvas { c ->
                                    val fm = chainBadgePaint.fontMetrics
                                    val ty = badgePos.y - (fm.ascent + fm.descent) * 0.5f
                                    c.nativeCanvas.drawText("${idx + 1}", badgePos.x, ty, chainBadgePaint)
                                }
                            }
                        }
                    }

                    // Linked Multi-Shape Flow Chain Badges (1, 2, 3) & Connector Lines (hidden during export!)
                    val selFlowId = org.lumalab.app.engine.TextWrapEngine.flowGroupIdOf(selected)
                    if (!selFlowId.isNullOrBlank()) {
                        val chainFrames = org.lumalab.app.engine.TextWrapEngine.resolveLinkedChain(project.layers, selFlowId)
                        if (chainFrames.isNotEmpty()) {
                            val badgeR = 8.dp.toPx()
                            val chainCenters = chainFrames.map { f ->
                                val liveF = if (f.id == selected.id) selected else f
                                canvasToScreen(Offset(liveF.x, liveF.y))
                            }
                            for (i in 0 until chainCenters.lastIndex) {
                                drawLine(
                                    color = Color(0x88FFFFFF),
                                    start = chainCenters[i],
                                    end = chainCenters[i + 1],
                                    strokeWidth = 1.1.dp.toPx(),
                                    pathEffect = linkDashEffect
                                )
                            }
                            chainFrames.forEachIndexed { idx, f ->
                                val liveF = if (f.id == selected.id) selected else f
                                val fc = computeLayerScreenCorners(liveF) { canvasToScreen(it) }
                                val badgePos = fc[0]
                                drawCircle(Color(0xFF262626), radius = badgeR, center = badgePos)
                                drawCircle(Color.White, radius = badgeR, center = badgePos, style = Stroke(1.2.dp.toPx()))
                                drawIntoCanvas { c ->
                                    val fm = chainBadgePaint.fontMetrics
                                    val ty = badgePos.y - (fm.ascent + fm.descent) * 0.5f
                                    c.nativeCanvas.drawText("${idx + 1}", badgePos.x, ty, chainBadgePaint)
                                }
                            }
                        }
                    }
                }
            }

            // 5b. Live circular brush outline indicator when painting Mask Brush or Filter Brush
            val vPrev = vectorizePreview
            if (vPrev != null && vPrev.paths.isNotEmpty() && selected is ImageLayer) {
                val vl = VectorLayer(
                    x = selected.x,
                    y = selected.y,
                    width = selected.width,
                    height = selected.height,
                    scaleX = selected.scaleX,
                    scaleY = selected.scaleY,
                    rotation = selected.rotation,
                    opacity = selected.opacity,
                    perspective = selected.perspective,
                    paths = vPrev.paths,
                    sourceWidth = vPrev.width,
                    sourceHeight = vPrev.height
                )
                drawIntoCanvas { c ->
                    val nc = c.nativeCanvas
                    nc.save()
                    nc.translate(artboardOrigin.x, artboardOrigin.y)
                    nc.scale(totalScale, totalScale)
                    CanvasRenderer.drawLayer(nc, vl, 1080, synchronous = true)
                    nc.restore()
                }
            }
            val showMaskBrushRing = isMaskEditMode && maskEditMode == 2 && selected != null
            val showFilterBrushRing = isFilterBrushInteractive
            if (showMaskBrushRing || showFilterBrushRing) {
                val activeSizeCanvas = if (showFilterBrushRing) {
                    if (isFilterBrushGlobal) filterBrushSize else filterBrushSize * abs(selected?.scaleX ?: 1f)
                } else {
                    maskBrushSize * abs(selected?.scaleX ?: 1f)
                }
                val ringRadiusPx = ((activeSizeCanvas * 0.5f) * totalScale).coerceIn(6f, 260f)
                val ringCenter = liveBrushPointerScreen ?: if (selected != null && !(showFilterBrushRing && isFilterBrushGlobal)) {
                    canvasToScreen(Offset(selected.x, selected.y))
                } else {
                    canvasToScreen(Offset(project.canvasWidth / 2f, project.canvasHeight / 2f))
                }
                drawCircle(Color(0x88000000), radius = ringRadiusPx + 1.5.dp.toPx(), center = ringCenter, style = Stroke(width = 2.dp.toPx()))
                drawCircle(
                    color = Color.White,
                    radius = ringRadiusPx,
                    center = ringCenter,
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }

            // 6. Photoshop Graduated Rulers along top & left edges
            if (isRulerEnabled) {
                drawPhotoshopRulers(
                    rulerThickPx = rulerThickPx,
                    artboardOrigin = artboardOrigin,
                    totalScale = totalScale,
                    canvasWidth = project.canvasWidth,
                    canvasHeight = project.canvasHeight,
                    unit = rulerUnit,
                    selectedLayer = project.selectedLayer,
                    labelPaint = rulerLabelPaint
                )
            }
        }

        // Fluid Zoom Mode overlay placed ABOVE all layer handlers when isZoomMode == true
        // Uses stabilized focal-point centroid, noise deadband, and pointer-count transition lock
        if (isZoomMode) {
            var lastZoomTapMs by remember { mutableLongStateOf(0L) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(project.projectId) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            zoomAnimJob?.cancel()
                            var totalMove = 0f
                            var multi = false
                            var prevPressed = 1
                            var smoothedCentroid: Offset? = null
                            var skipFrames = 0
                            try {
                                isZoomPanGestureActive = true
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.count { it.pressed }
                                    if (pressed == 0) break
                                    if (pressed >= 2) multi = true
                                    if (pressed != prevPressed) {
                                        smoothedCentroid = null
                                        skipFrames = 2
                                        prevPressed = pressed
                                    } else if (skipFrames > 0) {
                                        skipFrames--
                                    } else {
                                        val zoomFactor = if (pressed >= 2) event.calculateZoom() else 1f
                                        val panDelta = event.calculatePan()
                                        val rawCentroid = event.calculateCentroid(useCurrent = true)
                                        totalMove += panDelta.getDistance()
                                        val pastDeadband = (pressed >= 2 && abs(zoomFactor - 1f) >= 0.0012f) || panDelta.getDistance() >= 0.25f
                                        if (rawCentroid != Offset.Unspecified && pastDeadband) {
                                            val stab = if (pressed >= 2) {
                                                (smoothedCentroid?.let { lerp(it, rawCentroid, 0.55f) } ?: rawCentroid).also {
                                                    smoothedCentroid = it
                                                }
                                            } else rawCentroid
                                            applyPinchZoomAndPan(zoomFactor, panDelta, stab)
                                        }
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            } finally {
                                isZoomPanGestureActive = false
                            }
                            if (!multi && totalMove < 10f) {
                                val now = System.currentTimeMillis()
                                if (now - lastZoomTapMs < 320L) {
                                    lastZoomTapMs = 0L
                                    if (userZoom > 1.05f) {
                                        animateZoomTo(1f, null)
                                    } else {
                                        animateZoomTo(2f, down.position)
                                    }
                                } else {
                                    lastZoomTapMs = now
                                }
                            }
                        }
                    }
            )
            // Subtle non-intrusive pill hint at top-center while Zoom Mode is active
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (isRulerEnabled) 26.dp else 10.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xCC111111))
                    .border(0.75.dp, Color(0x44FFFFFF), RoundedCornerShape(14.dp))
                    .clickable { onExitZoomMode() }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "Zoom Mode ON · Tap 🔍 to select layers",
                    color = Color(0xFFE5E7EB),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }

        // Direct On-Canvas Magnifying Loupe Eyedropper Overlay (for Erase Color)
        if (isEraseLoupeActive) {
            OnCanvasEraseLoupeOverlay(
                project = project,
                viewportSize = viewportSize,
                getOrigin = ::curArtboardOrigin,
                getScale = ::curTotalScale,
                onConfirm = onConfirmEraseLoupe,
                onCancel = onCancelEraseLoupe
            )
        }

        // Thin PixelLab-style scroll indicators along right & bottom edges when zoomed in (draw-phase only)
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (userZoom > 1.01f && size.width > 0f && size.height > 0f) {
                val ts = curTotalScale()
                val ao = curArtboardOrigin()
                val sw = project.canvasWidth * ts
                val sh = project.canvasHeight * ts
                val vpW = size.width
                val vpH = size.height
                val contentW = maxOf(vpW, sw)
                val contentH = maxOf(vpH, sh)
                val padEdge = 8.dp.toPx()
                val barThick = 3.dp.toPx()
                val barRadius = barThick / 2f
                if (contentW > vpW + 2f) {
                    val hUsable = (vpW - padEdge * 2f).coerceAtLeast(16f)
                    val hThumbFrac = (vpW / contentW).coerceIn(0.12f, 0.92f)
                    val hScrollRange = (contentW - vpW)
                    val hPosFrac = ((-ao.x) / hScrollRange).coerceIn(0f, 1f)
                    val thumbW = hUsable * hThumbFrac
                    val thumbX = padEdge + (hUsable - thumbW) * hPosFrac
                    drawRoundRect(
                        color = Color(0x88FFFFFF),
                        topLeft = Offset(thumbX, vpH - barThick - 3.dp.toPx()),
                        size = Size(thumbW, barThick),
                        cornerRadius = CornerRadius(barRadius, barRadius)
                    )
                }
                if (contentH > vpH + 2f) {
                    val vUsable = (vpH - padEdge * 2f).coerceAtLeast(16f)
                    val vThumbFrac = (vpH / contentH).coerceIn(0.12f, 0.92f)
                    val vScrollRange = (contentH - vpH)
                    val vPosFrac = ((-ao.y) / vScrollRange).coerceIn(0f, 1f)
                    val thumbH = vUsable * vThumbFrac
                    val thumbY = padEdge + (vUsable - thumbH) * vPosFrac
                    drawRoundRect(
                        color = Color(0x88FFFFFF),
                        topLeft = Offset(vpW - barThick - 3.dp.toPx(), thumbY),
                        size = Size(barThick, thumbH),
                        cornerRadius = CornerRadius(barRadius, barRadius)
                    )
                }
            }
        }

        // Top-left clickable Ruler Unit corner box + Compact Ruler Guide Control Pill
        if (isRulerEnabled) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .size(20.dp)
                    .background(Color(0xFF222222))
                    .border(0.5.dp, Color(0xFF444444))
                    .clickable { showRulerUnitMenu = true },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = rulerUnit.shortLabel,
                    color = Color(0xFFCCCCCC),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold
                )
                DropdownMenu(
                    expanded = showRulerUnitMenu,
                    onDismissRequest = { showRulerUnitMenu = false },
                    containerColor = Color(0xFF222222)
                ) {
                    RulerUnit.entries.forEach { u ->
                        val active = u == rulerUnit
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "${u.label} (${u.shortLabel})",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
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
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                showRulerUnitMenu = false
                                onSelectRulerUnit(u)
                            }
                        )
                    }
                }
            }

            val totalRulerGuides = rulerVerticalGuides.size + rulerHorizontalGuides.size
            if (totalRulerGuides > 0 && draggedRulerGuide == null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 26.dp, top = 26.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xE614171F))
                        .border(1.dp, Color(0xFF2D3342), RoundedCornerShape(14.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF06B6D4))
                    )
                    Text(
                        text = "$totalRulerGuides",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(if (gridConfig.isMagnetSnapEnabled) Color(0xFF262626) else Color.Transparent)
                            .clickable(onClick = onToggleMagnetSnap),
                        contentAlignment = Alignment.Center
                    ) {
                        org.lumalab.app.ui.icons.PixelLabIcon(
                            resId = org.lumalab.app.R.drawable.pl_magnet_24,
                            contentDescription = "Snap",
                            tint = if (gridConfig.isMagnetSnapEnabled) Color.White else Color(0xFF94A3B8),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    if (selectedRulerGuide != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF2A181B))
                                .border(0.8.dp, Color(0xFFEF4444).copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                                .clickable(onClick = onRemoveSelectedRulerGuide)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = LumaLabIcons.Close,
                                contentDescription = "Delete Guide",
                                tint = Color(0xFFF87171),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1E222B))
                            .clickable(onClick = onClearAllRulerGuides)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = LumaLabIcons.Delete,
                            contentDescription = "Clear Guides",
                            tint = Color(0xFFF87171),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Clear",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Live coordinate tooltip while dragging a ruler guide
        val dragGuideInfo = draggedRulerGuide
        val dragGuideScr = draggedRulerScreenPos
        if (isRulerEnabled && dragGuideInfo != null && dragGuideScr != null && viewportSize.width > 0) {
            val (isH, _, frac) = dragGuideInfo
            val dimPx = if (isH) project.canvasHeight else project.canvasWidth
            val pxVal = (frac * dimPx).roundToInt()
            val pctVal = (frac * 100f).roundToInt()
            val labelText = if (draggedRulerDeleteCue) {
                "Release to delete"
            } else {
                val axis = if (isH) "Y" else "X"
                val unitStr = when (rulerUnit) {
                    RulerUnit.PIXELS -> "${pxVal}px"
                    RulerUnit.PERCENT -> "${pctVal}%"
                    RulerUnit.INCHES -> String.format(Locale.US, "%.2fin", pxVal / 300f)
                    RulerUnit.CENTIMETERS -> String.format(Locale.US, "%.1fcm", (pxVal / 300f) * 2.54f)
                    RulerUnit.MILLIMETERS -> String.format(Locale.US, "%.0fmm", (pxVal / 300f) * 25.4f)
                    RulerUnit.POINTS -> "${((pxVal / 300f) * 72f).roundToInt()}pt"
                    RulerUnit.PICAS -> String.format(Locale.US, "%.1fpc", (pxVal / 300f) * 6f)
                }
                if (rulerUnit == RulerUnit.PERCENT) "$axis: $pctVal%" else "$axis: $unitStr · $pctVal%"
            }
            val tipX = (dragGuideScr.x - with(density) { 54.dp.toPx() })
                .coerceIn(with(density) { 28.dp.toPx() }, (viewportSize.width - with(density) { 140.dp.toPx() }).coerceAtLeast(30f))
            val tipY = (dragGuideScr.y - with(density) { 46.dp.toPx() })
                .coerceIn(with(density) { 26.dp.toPx() }, (viewportSize.height - with(density) { 44.dp.toPx() }).coerceAtLeast(30f))
            Box(
                modifier = Modifier
                    .offset { IntOffset(tipX.roundToInt(), tipY.roundToInt()) }
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (draggedRulerDeleteCue) Color(0xEE7F1D1D) else Color(0xEE12151C))
                    .border(
                        1.dp,
                        if (draggedRulerDeleteCue) Color(0xFFEF4444) else Color(0xFF06B6D4),
                        RoundedCornerShape(8.dp)
                    )
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = labelText,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        liveRotationDeg?.let { deg ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .background(Color(0xCC000000))
                    .border(1.dp, LumaColors.Divider)
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text("${deg.roundToInt()}°", color = LumaColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        AnimatedVisibility(
            visible = staticCanvasBitmap == null || isStartupLoading,
            enter = fadeIn(tween(90)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0E0E10)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF161618))
                        .border(1.dp, Color(0xFF2E2E32), RoundedCornerShape(10.dp))
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        color = Color.White,
                        trackColor = Color(0xFF262626),
                        strokeWidth = 2.8.dp,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = "Loading Canvas...",
                        color = Color(0xFFE5E7EB),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawRotatedPill(
    center: Offset,
    w: Float,
    h: Float,
    rotationDeg: Float
) {
    rotate(degrees = rotationDeg, pivot = center) {
        val r = minOf(w, h) / 2f
        val pad = 1.dp.toPx()
        drawRoundRect(
            color = Color(0x88000000),
            topLeft = Offset(center.x - w / 2f - pad, center.y - h / 2f - pad),
            size = Size(w + pad * 2f, h + pad * 2f),
            cornerRadius = CornerRadius(r + pad, r + pad)
        )
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(center.x - w / 2f, center.y - h / 2f),
            size = Size(w, h),
            cornerRadius = CornerRadius(r, r)
        )
    }
}

private fun computeBottomCenterRotateHandle(
    corners: List<Offset>,
    topMid: Offset,
    bottomMid: Offset,
    offsetPx: Float
): Pair<Offset, Float> {
    val outVec = bottomMid - topMid
    val outLen = hypot(outVec.x, outVec.y)
    val (nx, ny) = if (outLen > 0.5f) {
        outVec.x / outLen to outVec.y / outLen
    } else {
        val edge = corners[2] - corners[3]
        val eLen = hypot(edge.x, edge.y).coerceAtLeast(1f)
        (-edge.y / eLen) to (edge.x / eLen)
    }
    val pt = Offset(bottomMid.x + nx * offsetPx, bottomMid.y + ny * offsetPx)
    val angleDeg = Math.toDegrees(atan2(ny.toDouble(), nx.toDouble())).toFloat()
    return pt to angleDeg
}

private fun DrawScope.drawPhotoshopRulers(
    rulerThickPx: Float,
    artboardOrigin: Offset,
    totalScale: Float,
    canvasWidth: Int,
    canvasHeight: Int,
    unit: RulerUnit,
    selectedLayer: CanvasLayer?,
    labelPaint: AndroidPaint
) {
    val bg = Color(0xFF1A1A1A)
    val tickCol = Color(0xFFCCCCCC)
    val borderCol = Color(0xFF333333)
    val guideBlue = Color(0xFFFFFFFF)

    fun pxToUnit(px: Float, canvasDim: Int): Float = when (unit) {
        RulerUnit.PIXELS -> px
        RulerUnit.INCHES -> px / 300f
        RulerUnit.CENTIMETERS -> (px / 300f) * 2.54f
        RulerUnit.MILLIMETERS -> (px / 300f) * 25.4f
        RulerUnit.POINTS -> (px / 300f) * 72f
        RulerUnit.PICAS -> (px / 300f) * 6f
        RulerUnit.PERCENT -> (px / canvasDim.coerceAtLeast(1).toFloat()) * 100f
    }

    fun unitToPx(uVal: Float, canvasDim: Int): Float = when (unit) {
        RulerUnit.PIXELS -> uVal
        RulerUnit.INCHES -> uVal * 300f
        RulerUnit.CENTIMETERS -> (uVal / 2.54f) * 300f
        RulerUnit.MILLIMETERS -> (uVal / 25.4f) * 300f
        RulerUnit.POINTS -> (uVal / 72f) * 300f
        RulerUnit.PICAS -> (uVal / 6f) * 300f
        RulerUnit.PERCENT -> (uVal / 100f) * canvasDim.coerceAtLeast(1).toFloat()
    }

    fun pickMajorStep(pxPerScreenTarget: Float, canvasDim: Int): Float {
        val rawUnitSpan = pxToUnit(pxPerScreenTarget / totalScale.coerceAtLeast(0.05f), canvasDim).coerceAtLeast(0.01f)
        val candidates = floatArrayOf(0.1f, 0.25f, 0.5f, 1f, 2f, 5f, 10f, 20f, 25f, 50f, 100f, 200f, 250f, 500f, 1000f, 2000f)
        return candidates.firstOrNull { it >= rawUnitSpan } ?: 2000f
    }

    fun fmtLabel(v: Float): String = if (abs(v - v.roundToInt()) < 0.05f) {
        v.roundToInt().toString()
    } else {
        String.format(Locale.US, "%.1f", v)
    }

    // 1. Top Horizontal Ruler
    drawRect(bg, Offset(rulerThickPx, 0f), Size((size.width - rulerThickPx).coerceAtLeast(0f), rulerThickPx))
    drawLine(borderCol, Offset(rulerThickPx, rulerThickPx), Offset(size.width, rulerThickPx), 1.dp.toPx())

    selectedLayer?.let { l ->
        val hw = (l.width * abs(l.scaleX)) / 2f
        val x1 = (artboardOrigin.x + (l.x - hw) * totalScale).coerceIn(rulerThickPx, size.width)
        val x2 = (artboardOrigin.x + (l.x + hw) * totalScale).coerceIn(rulerThickPx, size.width)
        if (x2 > x1) {
            drawRect(guideBlue.copy(alpha = 0.26f), Offset(x1, 0f), Size(x2 - x1, rulerThickPx))
        }
        drawLine(guideBlue, Offset(x1, 0f), Offset(x1, rulerThickPx), 1.5.dp.toPx())
        drawLine(guideBlue, Offset(x2, 0f), Offset(x2, rulerThickPx), 1.5.dp.toPx())
    }

    val targetPxSpacing = 62.dp.toPx()
    val hMajor = pickMajorStep(targetPxSpacing, canvasWidth)
    val hMinor = hMajor / 5f
    val minUnitX = floor(pxToUnit((rulerThickPx - artboardOrigin.x) / totalScale, canvasWidth) / hMajor) * hMajor
    val maxUnitX = ceil(pxToUnit((size.width - artboardOrigin.x) / totalScale, canvasWidth) / hMajor) * hMajor
    var ux = minUnitX
    var safety = 0
    while (ux <= maxUnitX + hMinor * 0.5f && safety < 600) {
        safety++
        val sx = artboardOrigin.x + unitToPx(ux, canvasWidth) * totalScale
        if (sx >= rulerThickPx && sx <= size.width) {
            val isMajor = abs((ux / hMajor) - (ux / hMajor).roundToInt()) < 0.08f
            val tickLen = if (isMajor) rulerThickPx * 0.52f else rulerThickPx * 0.26f
            drawLine(tickCol, Offset(sx, rulerThickPx - tickLen), Offset(sx, rulerThickPx), 1f)
            if (isMajor) {
                drawIntoCanvas { c ->
                    c.nativeCanvas.drawText(fmtLabel(ux), sx + 2.dp.toPx(), rulerThickPx * 0.42f, labelPaint)
                }
            }
        }
        ux += hMinor
    }

    // 2. Left Vertical Ruler
    drawRect(bg, Offset(0f, rulerThickPx), Size(rulerThickPx, (size.height - rulerThickPx).coerceAtLeast(0f)))
    drawLine(borderCol, Offset(rulerThickPx, rulerThickPx), Offset(rulerThickPx, size.height), 1.dp.toPx())

    selectedLayer?.let { l ->
        val hh = (l.height * abs(l.scaleY)) / 2f
        val y1 = (artboardOrigin.y + (l.y - hh) * totalScale).coerceIn(rulerThickPx, size.height)
        val y2 = (artboardOrigin.y + (l.y + hh) * totalScale).coerceIn(rulerThickPx, size.height)
        if (y2 > y1) {
            drawRect(guideBlue.copy(alpha = 0.26f), Offset(0f, y1), Size(rulerThickPx, y2 - y1))
        }
        drawLine(guideBlue, Offset(0f, y1), Offset(rulerThickPx, y1), 1.5.dp.toPx())
        drawLine(guideBlue, Offset(0f, y2), Offset(rulerThickPx, y2), 1.5.dp.toPx())
    }

    val vMajor = pickMajorStep(targetPxSpacing, canvasHeight)
    val vMinor = vMajor / 5f
    val minUnitY = floor(pxToUnit((rulerThickPx - artboardOrigin.y) / totalScale, canvasHeight) / vMajor) * vMajor
    val maxUnitY = ceil(pxToUnit((size.height - artboardOrigin.y) / totalScale, canvasHeight) / vMajor) * vMajor
    var uy = minUnitY
    safety = 0
    while (uy <= maxUnitY + vMinor * 0.5f && safety < 600) {
        safety++
        val sy = artboardOrigin.y + unitToPx(uy, canvasHeight) * totalScale
        if (sy >= rulerThickPx && sy <= size.height) {
            val isMajor = abs((uy / vMajor) - (uy / vMajor).roundToInt()) < 0.08f
            val tickLen = if (isMajor) rulerThickPx * 0.52f else rulerThickPx * 0.26f
            drawLine(tickCol, Offset(rulerThickPx - tickLen, sy), Offset(rulerThickPx, sy), 1f)
            if (isMajor) {
                drawIntoCanvas { c ->
                    val nc = c.nativeCanvas
                    nc.save()
                    nc.rotate(-90f, rulerThickPx * 0.44f, sy - 2.dp.toPx())
                    nc.drawText(fmtLabel(uy), rulerThickPx * 0.44f, sy - 2.dp.toPx(), labelPaint)
                    nc.restore()
                }
            }
        }
        uy += vMinor
    }
}

private fun computeOutwardCornerHandle(
    corners: List<Offset>,
    cornerIdx: Int,
    wScreen: Float,
    hScreen: Float,
    smallWThresh: Float,
    smallHThresh: Float,
    outOffsetPx: Float
): Pair<Offset, Boolean> {
    val corner = corners[cornerIdx]
    if (wScreen >= smallWThresh && hScreen >= smallHThresh) return corner to false
    val center = Offset((corners[0].x + corners[2].x) * 0.5f, (corners[0].y + corners[2].y) * 0.5f)
    val dx = corner.x - center.x
    val dy = corner.y - center.y
    val len = hypot(dx, dy).coerceAtLeast(1f)
    return Offset(corner.x + (dx / len) * outOffsetPx, corner.y + (dy / len) * outOffsetPx) to true
}

private fun computePixelLabLayerCanvasCorners(layer: CanvasLayer): List<Offset> {
    if (layer is TextLayer) {
        val tight = CanvasRenderer.computeLocalTightBounds(layer)
        val hasCached3d = CanvasRenderer.hasCachedText3DTightBounds(layer)
        val padX = if (hasCached3d) 1.5f else (layer.fontSize * 0.05f).coerceIn(3f, 7f)
        val padY = if (hasCached3d) 1.5f else (layer.fontSize * 0.04f).coerceIn(3f, 5f)
        val mat3dCfg = if (hasCached3d) null else layer.psFilter.resolveEffectiveMaterial3D()
        val bevelPad = if (mat3dCfg != null) (mat3dCfg.bevelDepth * 0.12f).coerceIn(1f, 6f) else 0f
        val extRight = if (mat3dCfg != null) (mat3dCfg.extrusionDepth * 0.18f + bevelPad).coerceIn(2f, 14f) else 0f
        val extBot = if (mat3dCfg != null) (mat3dCfg.extrusionDepth * 0.18f + bevelPad).coerceIn(2f, 14f) else 0f
        val text3dPad = if (!hasCached3d && layer.is3dTextEnabled && layer.depth3d > 0.5f) {
            (layer.depth3d * 0.25f).coerceIn(2f, 14f)
        } else 0f
        val x1 = (tight.left - padX - bevelPad) * layer.scaleX
        val x2 = (tight.right + padX + extRight + text3dPad) * layer.scaleX
        val y1 = (tight.top - padY - bevelPad) * layer.scaleY
        val y2 = (tight.bottom + padY + extBot + text3dPad) * layer.scaleY
        val l = minOf(x1, x2)
        val r = maxOf(x1, x2)
        val t = minOf(y1, y2)
        val b = maxOf(y1, y2)
        val rad = Math.toRadians(layer.rotation.toDouble())
        val cs = cos(rad).toFloat()
        val sn = sin(rad).toFloat()
        fun rotPt(lx: Float, ly: Float) = Offset(
            layer.x + lx * cs - ly * sn,
            layer.y + lx * sn + ly * cs
        )
        return listOf(
            rotPt(l, t),
            rotPt(r, t),
            rotPt(r, b),
            rotPt(l, b)
        )
    }
    return CanvasRenderer.computeWorldTightCorners(layer).map { pt -> Offset(pt.x, pt.y) }
}

private fun computeLayerScreenCorners(
    layer: CanvasLayer,
    canvasToScreen: (Offset) -> Offset
): List<Offset> {
    return computePixelLabLayerCanvasCorners(layer).map(canvasToScreen)
}

private fun layerShapeMask(layer: CanvasLayer?): ShapeMaskConfig? = when (layer) {
    is ImageLayer -> layer.shapeMask
    is TextLayer -> layer.shapeMask
    is ShapeLayer -> layer.shapeMask
    is VectorLayer -> layer.shapeMask
    else -> null
}

private fun layerBezierMask(layer: CanvasLayer?): BezierMaskConfig? = when (layer) {
    is ImageLayer -> layer.bezierMask
    is TextLayer -> layer.bezierMask
    is ShapeLayer -> layer.bezierMask
    is VectorLayer -> layer.bezierMask
    else -> null
}

private fun distPointToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = bx - ax
    val dy = by - ay
    val lenSq = dx * dx + dy * dy
    if (lenSq < 1e-6f) return hypot(px - ax, py - ay)
    val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
    return hypot(px - (ax + t * dx), py - (ay + t * dy))
}

private fun rdpSimplify(pts: List<Offset>, eps: Float): List<Offset> {
    if (pts.size <= 2) return pts
    var maxD = 0f
    var idx = 0
    val a = pts.first()
    val b = pts.last()
    for (i in 1 until pts.lastIndex) {
        val d = distPointToSegment(pts[i].x, pts[i].y, a.x, a.y, b.x, b.y)
        if (d > maxD) { maxD = d; idx = i }
    }
    return if (maxD > eps) {
        val left = rdpSimplify(pts.subList(0, idx + 1), eps)
        val right = rdpSimplify(pts.subList(idx, pts.size), eps)
        left.dropLast(1) + right
    } else {
        listOf(a, b)
    }
}

private fun fitFreeformPointsToBezierNodes(rawPts: List<Offset>): List<BezierNode> {
    if (rawPts.size < 2) return emptyList()
    val simp = rdpSimplify(rawPts, eps = 0.022f)
    if (simp.size < 2) return emptyList()
    return simp.mapIndexed { i, p ->
        val prev = simp[(i - 1).coerceAtLeast(0)]
        val next = simp[(i + 1).coerceAtMost(simp.lastIndex)]
        val tx = (next.x - prev.x) * 0.18f
        val ty = (next.y - prev.y) * 0.18f
        BezierNode(
            x = p.x, y = p.y,
            c1x = if (i == 0) p.x else p.x - tx,
            c1y = if (i == 0) p.y else p.y - ty,
            c2x = if (i == simp.lastIndex) p.x else p.x + tx,
            c2y = if (i == simp.lastIndex) p.y else p.y + ty,
            isSmooth = true
        )
    }
}

private fun cycleBezierNodeMode(nodes: List<BezierNode>, idx: Int, isClosed: Boolean): BezierNode {
    val old = nodes[idx]
    val d1 = hypot(old.c1x - old.x, old.c1y - old.y)
    val d2 = hypot(old.c2x - old.x, old.c2y - old.y)
    val hasHandles = d1 > 0.008f || d2 > 0.008f

    val prevIdx = if (idx > 0) idx - 1 else if (isClosed) nodes.lastIndex else 0
    val nextIdx = if (idx < nodes.lastIndex) idx + 1 else if (isClosed) 0 else nodes.lastIndex
    val prev = nodes[prevIdx]
    val next = nodes[nextIdx]

    // 1. Sharp Corner -> Smooth Symmetric Curve (C / S-shape)
    if (!hasHandles) {
        var tx = (next.x - prev.x) * 0.22f
        var ty = (next.y - prev.y) * 0.22f
        val mag = hypot(tx, ty)
        if (mag < 0.04f) {
            tx = 0.12f
            ty = 0f
        } else if (mag > 0.28f) {
            val s = 0.28f / mag
            tx *= s
            ty *= s
        }
        return old.copy(
            c1x = (old.x - tx).coerceIn(-0.35f, 1.35f),
            c1y = (old.y - ty).coerceIn(-0.35f, 1.35f),
            c2x = (old.x + tx).coerceIn(-0.35f, 1.35f),
            c2y = (old.y + ty).coerceIn(-0.35f, 1.35f),
            isSmooth = true
        )
    }

    // 2. Smooth Curve -> Broken / Independent Corner Handles (drag each side freely)
    if (old.isSmooth) {
        val v1x = (prev.x - old.x) * 0.30f
        val v1y = (prev.y - old.y) * 0.30f
        val v2x = (next.x - old.x) * 0.30f
        val v2y = (next.y - old.y) * 0.30f
        val nx = -(next.y - prev.y)
        val ny = (next.x - prev.x)
        val nLen = hypot(nx, ny).coerceAtLeast(0.001f)
        val bend = 0.07f
        val bx = (nx / nLen) * bend
        val by = (ny / nLen) * bend
        return old.copy(
            c1x = (old.x + v1x + bx).coerceIn(-0.35f, 1.35f),
            c1y = (old.y + v1y + by).coerceIn(-0.35f, 1.35f),
            c2x = (old.x + v2x + bx).coerceIn(-0.35f, 1.35f),
            c2y = (old.y + v2y + by).coerceIn(-0.35f, 1.35f),
            isSmooth = false
        )
    }

    // 3. Broken Corner -> Sharp Corner (handles retracted)
    return old.copy(c1x = old.x, c1y = old.y, c2x = old.x, c2y = old.y, isSmooth = false)
}

private fun layer3DConfigOf(layer: CanvasLayer): Layer3DConfig = when (layer) {
    is TextLayer -> layer.toLayer3DConfig()
    is ImageLayer -> layer.layer3d
    is ShapeLayer -> layer.layer3d
    is DrawingLayer -> layer.layer3d
    is BezierLayer -> layer.layer3d
    is ArrowLayer -> layer.layer3d
    is VectorLayer -> layer.layer3d
    is GroupLayer -> layer.layer3d
}

private fun hitTestLayer2DFallback(
    layer: CanvasLayer,
    canvasX: Float,
    canvasY: Float,
    minHitSizeCanvas: Float
): Boolean {
    val lx = if (layer.x.isFinite()) layer.x else 0f
    val ly = if (layer.y.isFinite()) layer.y else 0f
    val rot = if (layer.rotation.isFinite()) layer.rotation else 0f
    val sx = if (layer.scaleX.isFinite() && abs(layer.scaleX) >= 0.01f) abs(layer.scaleX) else 1f
    val sy = if (layer.scaleY.isFinite() && abs(layer.scaleY) >= 0.01f) abs(layer.scaleY) else 1f
    val w = (if (layer.width.isFinite()) layer.width else 100f).coerceAtLeast(1f) * sx
    val rawH = if (layer is TextLayer) maxOf(layer.height, CanvasRenderer.measureTextLayerHeight(layer)) else layer.height
    val h = (if (rawH.isFinite()) rawH else 100f).coerceAtLeast(1f) * sy
    val hw = maxOf(w * 0.5f, minHitSizeCanvas * 0.5f)
    val hh = maxOf(h * 0.5f, minHitSizeCanvas * 0.5f)
    val dx = canvasX - lx
    val dy = canvasY - ly
    val rad = -Math.toRadians(rot.toDouble())
    val cosA = cos(rad).toFloat()
    val sinA = sin(rad).toFloat()
    val localX = dx * cosA - dy * sinA
    val localY = dx * sinA + dy * cosA
    return localX.isFinite() && localY.isFinite() && localX in -hw..hw && localY in -hh..hh
}

private fun hitTestLayer3DWith2DFallback(
    layers: List<CanvasLayer>,
    canvasX: Float,
    canvasY: Float,
    minHitSizeCanvas: Float
): CanvasLayer? {
    val rendererHit = runCatching {
        CanvasRenderer.hitTestLayer(layers, canvasX, canvasY, minHitSizeCanvas)
    }.getOrNull()
    val byId = layers.associateBy { it.id }
    val cam = android.graphics.Camera()
    val fwd = android.graphics.Matrix()
    val inv = android.graphics.Matrix()
    val pt = FloatArray(2)
    for (layer in layers.asReversed()) {
        if (layer is GroupLayer) continue
        if (!LayerGroupUtils.isEffectivelyVisible(layer, byId) || LayerGroupUtils.isEffectivelyLocked(layer, byId)) continue
        val l3d = layer3DConfigOf(layer)
        val rX = (if (layer.rotateX.isFinite()) layer.rotateX else 0f) +
            (if (l3d.enabled && l3d.rotateX.isFinite()) l3d.rotateX else 0f)
        val rY = (if (layer.rotateY.isFinite()) layer.rotateY else 0f) +
            (if (l3d.enabled && l3d.rotateY.isFinite()) l3d.rotateY else 0f)
        val rZ = if (l3d.enabled && l3d.rotateZ.isFinite()) l3d.rotateZ else 0f
        if (rX != 0f || rY != 0f || rZ != 0f) {
            val lx = if (layer.x.isFinite()) layer.x else 0f
            val ly = if (layer.y.isFinite()) layer.y else 0f
            val rot = if (layer.rotation.isFinite()) layer.rotation else 0f
            val sx = if (layer.scaleX.isFinite() && abs(layer.scaleX) >= 0.01f) abs(layer.scaleX) else 1f
            val sy = if (layer.scaleY.isFinite() && abs(layer.scaleY) >= 0.01f) abs(layer.scaleY) else 1f
            val w = (if (layer.width.isFinite()) layer.width else 100f).coerceAtLeast(1f) * sx
            val rawH = if (layer is TextLayer) maxOf(layer.height, CanvasRenderer.measureTextLayerHeight(layer)) else layer.height
            val h = (if (rawH.isFinite()) rawH else 100f).coerceAtLeast(1f) * sy
            val hw = maxOf(w * 0.5f, minHitSizeCanvas * 0.5f)
            val hh = maxOf(h * 0.5f, minHitSizeCanvas * 0.5f)

            fwd.reset()
            cam.save()
            cam.setLocation(0f, 0f, -12f)
            cam.rotateX(rX)
            cam.rotateY(rY)
            if (rZ != 0f) cam.rotateZ(rZ)
            cam.getMatrix(fwd)
            cam.restore()
            fwd.postRotate(rot)
            fwd.postTranslate(lx, ly)
            pt[0] = canvasX
            pt[1] = canvasY
            val inverted = fwd.invert(inv)
            if (inverted) {
                inv.mapPoints(pt)
                if (pt[0].isFinite() && pt[1].isFinite()) {
                    if (pt[0] in -hw..hw && pt[1] in -hh..hh) return layer
                    continue
                }
            }
            // 3D matrix inversion failed or returned NaN -> fall back to standard 2D hit-test
            if (hitTestLayer2DFallback(layer, canvasX, canvasY, minHitSizeCanvas)) return layer
        } else if (rendererHit?.id == layer.id) {
            return layer
        } else if (rendererHit == null && hitTestLayer2DFallback(layer, canvasX, canvasY, minHitSizeCanvas)) {
            return layer
        }
    }
    return rendererHit
}

private fun resolveCanvasHitWithGroup(
    layers: List<CanvasLayer>,
    hit: CanvasLayer?,
    selected: CanvasLayer?
): CanvasLayer? {
    if (hit == null || hit.parentGroupId == null) return hit
    val byId = layers.associateBy { it.id }
    val hitAncestors = ArrayList<GroupLayer>(4)
    var curPid = hit.parentGroupId
    val visited = HashSet<String>()
    while (curPid != null && visited.add(curPid)) {
        val parent = byId[curPid] as? GroupLayer ?: break
        hitAncestors.add(parent)
        curPid = parent.parentGroupId
    }
    if (hitAncestors.isEmpty()) return hit
    if (selected != null && (selected.id == hit.id || (selected !is GroupLayer && selected.parentGroupId != null && selected.parentGroupId == hit.parentGroupId))) {
        return hit
    }
    if (selected != null) {
        val idxInChain = hitAncestors.indexOfFirst { it.id == selected.parentGroupId }
        if (idxInChain >= 0) {
            return if (idxInChain == 0) hit else hitAncestors[idxInChain - 1]
        }
    }
    return hitAncestors.last()
}

private fun transformLiveProjectForGroupOrLayer(
    project: ProjectState,
    liveId: String,
    liveX: Float,
    liveY: Float,
    liveScaleX: Float,
    liveScaleY: Float,
    liveRotation: Float
): ProjectState {
    val target = project.layers.firstOrNull { it.id == liveId } ?: return project
    if (target !is GroupLayer) {
        return project.copy(
            layers = project.layers.map { l ->
                if (l.id == liveId) l.withTransform(liveX, liveY, liveScaleX, liveScaleY, liveRotation) else l
            }
        )
    }
    val rsx = if (abs(target.scaleX) > 0.001f) liveScaleX / target.scaleX else 1f
    val rsy = if (abs(target.scaleY) > 0.001f) liveScaleY / target.scaleY else 1f
    val dRot = liveRotation - target.rotation
    val rad = Math.toRadians(dRot.toDouble())
    val cs = cos(rad).toFloat()
    val sn = sin(rad).toFloat()
    val descendants = LayerGroupUtils.collectDescendantIds(target.id, project.layers)
    return project.copy(
        layers = project.layers.map { l ->
            when {
                l.id == target.id -> l.withTransform(liveX, liveY, liveScaleX, liveScaleY, liveRotation)
                l.id in descendants -> {
                    val relX = (l.x - target.x) * rsx
                    val relY = (l.y - target.y) * rsy
                    val rotX = relX * cs - relY * sn
                    val rotY = relX * sn + relY * cs
                    l.withTransform(
                        x = liveX + rotX,
                        y = liveY + rotY,
                        scaleX = CanvasRenderer.clampSignedScale(l.scaleX * rsx),
                        scaleY = CanvasRenderer.clampSignedScale(l.scaleY * rsy),
                        rotation = l.rotation + dRot
                    )
                }
                else -> l
            }
        }
    )
}

@Composable
private fun OnCanvasEraseLoupeOverlay(
    project: ProjectState,
    viewportSize: IntSize,
    getOrigin: () -> Offset,
    getScale: () -> Float,
    onConfirm: (Int) -> Unit,
    onCancel: () -> Unit
) {
    val selectedImg = project.selectedLayer as? ImageLayer
    val sampleBitmap by produceState<AndroidBitmap?>(
        initialValue = null,
        key1 = project.projectId,
        key2 = selectedImg?.id,
        key3 = listOf(
            selectedImg?.imagePath,
            selectedImg?.x,
            selectedImg?.y,
            selectedImg?.width,
            selectedImg?.height,
            selectedImg?.scaleX,
            selectedImg?.scaleY,
            selectedImg?.rotation,
            selectedImg?.cropRect
        )
    ) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val maxSide = maxOf(project.canvasWidth, project.canvasHeight).coerceAtLeast(1)
                val s = (1080f / maxSide).coerceAtMost(1f)
                val bw = (project.canvasWidth * s).roundToInt().coerceIn(32, 1080)
                val bh = (project.canvasHeight * s).roundToInt().coerceIn(32, 1080)
                val bmp = AndroidBitmap.createBitmap(bw, bh, AndroidBitmap.Config.ARGB_8888)
                val c = android.graphics.Canvas(bmp)
                c.scale(bw.toFloat() / project.canvasWidth.coerceAtLeast(1), bh.toFloat() / project.canvasHeight.coerceAtLeast(1))
                // Render selected layer un-erased (and omit layers above it) so user can pick color 1, 2, 3 accurately
                val cleanProj = if (selectedImg != null) {
                    val selIdx = project.layers.indexOfFirst { it.id == selectedImg.id }
                    val upToLayers = if (selIdx >= 0) project.layers.take(selIdx + 1) else project.layers
                    project.copy(
                        layers = upToLayers.map { l ->
                            if (l.id == selectedImg.id && l is ImageLayer) l.copy(eraseColorEnabled = false) else l
                        }
                    )
                } else project
                CanvasRenderer.renderProject(c, cleanProj, bitmapMaxDim = 1080, synchronous = true)
                bmp
            }.getOrNull()
        }
    }

    val density = LocalDensity.current
    val loupeRadiusPx = with(density) { 44.dp.toPx() } // 88dp PixelLab circular magnifying lens
    val defaultPos = remember(viewportSize, selectedImg?.id) {
        val origin = getOrigin()
        val scale = getScale()
        if (selectedImg != null) {
            Offset(
                x = (origin.x + selectedImg.x * scale).coerceIn(loupeRadiusPx, (viewportSize.width - loupeRadiusPx).coerceAtLeast(loupeRadiusPx)),
                y = (origin.y + selectedImg.y * scale).coerceIn(loupeRadiusPx, (viewportSize.height - loupeRadiusPx).coerceAtLeast(loupeRadiusPx))
            )
        } else {
            Offset(viewportSize.width * 0.5f, viewportSize.height * 0.45f)
        }
    }
    var loupeScreenPos by remember(project.projectId, selectedImg?.id) { mutableStateOf(defaultPos) }
    var hasPositionedLoupe by remember(project.projectId, selectedImg?.id) { mutableStateOf(false) }

    LaunchedEffect(viewportSize, selectedImg?.id) {
        if (!hasPositionedLoupe && viewportSize.width > 0 && viewportSize.height > 0) {
            loupeScreenPos = defaultPos
            hasPositionedLoupe = true
        }
    }

    val sampledColor by remember {
        derivedStateOf {
            val bmp = sampleBitmap
            if (bmp == null || bmp.isRecycled) return@derivedStateOf 0xFFFFFFFF.toInt()
            val origin = getOrigin()
            val scale = getScale().coerceAtLeast(0.001f)
            val cx = ((loupeScreenPos.x - origin.x) / scale) / project.canvasWidth.coerceAtLeast(1).toFloat()
            val cy = ((loupeScreenPos.y - origin.y) / scale) / project.canvasHeight.coerceAtLeast(1).toFloat()
            val px = (cx * (bmp.width - 1)).roundToInt().coerceIn(0, bmp.width - 1)
            val py = (cy * (bmp.height - 1)).roundToInt().coerceIn(0, bmp.height - 1)
            bmp.getPixel(px, py)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x10000000))
            .pointerInput(viewportSize) {
                detectTapGestures { pos ->
                    val pad = loupeRadiusPx * 0.5f
                    loupeScreenPos = Offset(
                        x = pos.x.coerceIn(pad, (viewportSize.width - pad).coerceAtLeast(pad)),
                        y = pos.y.coerceIn(pad, (viewportSize.height - pad).coerceAtLeast(pad))
                    )
                }
            }
            .pointerInput(viewportSize) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    val pad = loupeRadiusPx * 0.5f
                    val next = loupeScreenPos + dragAmount
                    loupeScreenPos = Offset(
                        x = next.x.coerceIn(pad, (viewportSize.width - pad).coerceAtLeast(pad)),
                        y = next.y.coerceIn(pad, (viewportSize.height - pad).coerceAtLeast(pad))
                    )
                }
            }
    ) {
        val bmp = sampleBitmap
        val imgBmp = remember(bmp) { bmp?.takeIf { !it.isRecycled }?.asImageBitmap() }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = loupeScreenPos
            val r = loupeRadiusPx

            // Magnified circular viewport
            val loupeClip = Path().apply {
                addOval(Rect(center.x - r, center.y - r, center.x + r, center.y + r))
            }
            clipPath(loupeClip) {
                drawCircle(Color(0xFF18181B), radius = r, center = center)
                if (imgBmp != null && bmp != null && !bmp.isRecycled) {
                    val origin = getOrigin()
                    val scale = getScale().coerceAtLeast(0.001f)
                    val normX = ((center.x - origin.x) / scale) / project.canvasWidth.coerceAtLeast(1).toFloat()
                    val normY = ((center.y - origin.y) / scale) / project.canvasHeight.coerceAtLeast(1).toFloat()
                    val srcCx = (normX * bmp.width).roundToInt()
                    val srcCy = (normY * bmp.height).roundToInt()
                    val zoomSamples = 11 // 23x23 pixel window zoomed into 88dp circle
                    val srcL = (srcCx - zoomSamples).coerceIn(0, (bmp.width - 1).coerceAtLeast(0))
                    val srcT = (srcCy - zoomSamples).coerceIn(0, (bmp.height - 1).coerceAtLeast(0))
                    val srcR = (srcCx + zoomSamples + 1).coerceIn(srcL + 1, bmp.width)
                    val srcB = (srcCy + zoomSamples + 1).coerceIn(srcT + 1, bmp.height)

                    // Checkerboard behind transparent pixels inside loupe
                    val step = r / 4f
                    for (gy in -4..4) {
                        for (gx in -4..4) {
                            val col = if ((gx + gy) and 1 == 0) Color(0xFFDCDCDC) else Color(0xFFB4B4B4)
                            drawRect(col, Offset(center.x + gx * step, center.y + gy * step), Size(step, step))
                        }
                    }

                    val pxStep = (r * 2f) / (zoomSamples * 2f + 1f)
                    val dstL = (center.x - (srcCx - srcL + 0.5f) * pxStep).roundToInt()
                    val dstT = (center.y - (srcCy - srcT + 0.5f) * pxStep).roundToInt()
                    val dstW = ((srcR - srcL) * pxStep).roundToInt().coerceAtLeast(1)
                    val dstH = ((srcB - srcT) * pxStep).roundToInt().coerceAtLeast(1)

                    drawImage(
                        image = imgBmp,
                        srcOffset = IntOffset(srcL, srcT),
                        srcSize = IntSize((srcR - srcL).coerceAtLeast(1), (srcB - srcT).coerceAtLeast(1)),
                        dstOffset = IntOffset(dstL, dstT),
                        dstSize = IntSize(dstW, dstH),
                        filterQuality = FilterQuality.None
                    )
                }
                // Tiny crisp square center pixel reticle
                val crossBox = 7.dp.toPx()
                drawRect(
                    color = Color(0xAA000000),
                    topLeft = Offset(center.x - crossBox / 2f, center.y - crossBox / 2f),
                    size = Size(crossBox, crossBox),
                    style = Stroke(1.8.dp.toPx())
                )
                drawRect(
                    color = Color.White,
                    topLeft = Offset(center.x - crossBox / 2f, center.y - crossBox / 2f),
                    size = Size(crossBox, crossBox),
                    style = Stroke(1.0.dp.toPx())
                )
            }

            // Sleek PixelLab thin 2dp white outer ring + 1dp subtle dark shadow stroke
            drawCircle(
                color = Color(0x77000000),
                radius = r + 1.5.dp.toPx(),
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )
            drawCircle(
                color = Color.White,
                radius = r,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
        }

        // Clean compact ✓ and ✕ dark-square buttons directly underneath the loupe
        val btnW = 86.dp
        val btnH = 38.dp
        val btnWpx = with(density) { btnW.toPx() }
        val btnHpx = with(density) { btnH.toPx() }
        val gapPx = with(density) { 10.dp.toPx() }
        val placeAbove = loupeScreenPos.y + loupeRadiusPx + gapPx + btnHpx > viewportSize.height - 8f
        val barX = (loupeScreenPos.x - btnWpx / 2f).coerceIn(8f, (viewportSize.width - btnWpx - 8f).coerceAtLeast(8f))
        val barY = if (placeAbove) {
            (loupeScreenPos.y - loupeRadiusPx - gapPx - btnHpx).coerceAtLeast(8f)
        } else {
            (loupeScreenPos.y + loupeRadiusPx + gapPx).coerceAtMost((viewportSize.height - btnHpx - 8f).coerceAtLeast(8f))
        }

        Row(
            modifier = Modifier
                .offset { IntOffset(barX.roundToInt(), barY.roundToInt()) }
                .size(width = btnW, height = btnH),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xEE18181C))
                    .border(1.dp, Color(0xFF3E3E46), RoundedCornerShape(6.dp))
                    .clickable { onConfirm(sampledColor) },
                contentAlignment = Alignment.Center
            ) {
                Icon(LumaLabIcons.Check, "Confirm Color", tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xEE18181C))
                    .border(1.dp, Color(0xFF3E3E46), RoundedCornerShape(6.dp))
                    .clickable(onClick = onCancel),
                contentAlignment = Alignment.Center
            ) {
                Icon(LumaLabIcons.Close, "Cancel", tint = Color(0xFFF87171), modifier = Modifier.size(17.dp))
            }
        }
    }
}
