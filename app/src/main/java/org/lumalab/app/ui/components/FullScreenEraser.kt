package org.lumalab.app.ui.components

import androidx.compose.foundation.systemGestureExclusion

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint as AndroidPaint
import android.graphics.PointF
import android.graphics.Shader
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lumalab.app.engine.AiCutoutMode
import org.lumalab.app.engine.BitmapUtils
import org.lumalab.app.engine.BrushStampCache
import org.lumalab.app.engine.EraserEngine
import org.lumalab.app.engine.EraserSelectionEngine
import org.lumalab.app.engine.OpenCvEraseEngine
import org.lumalab.app.engine.MaskRenderer
import org.lumalab.app.engine.SelectionCombineMode
import org.lumalab.app.engine.SubjectCutoutEngine
import org.lumalab.app.model.LocalMaskAdjustment
import org.lumalab.app.model.LrMaskType
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.icons.ProStudioIcons
import org.lumalab.app.ui.theme.FlatHDivider
import org.lumalab.app.ui.theme.FlatVDivider
import org.lumalab.app.ui.theme.PixelLabDialogBox
import kotlin.math.*

private enum class EraserProMode(val label: String) {
    AI_AUTO("AI-Auto"),
    LASSO("Lasso"),
    AUTO_COLOR("Color"),
    SELECT("Select"),
    MAGIC("Magic"),
    MANUAL("Manual"),
    REPAIR("Repair"),
    ZOOM("Zoom")
}

private enum class LassoSubTool(val label: String) {
    FREEHAND("Freehand"),
    POLYGONAL("Polygonal"),
    MAGNETIC("Magnetic")
}

private enum class SelectSubTool(val label: String) {
    OBJECT_SELECT("Object"),
    QUICK_SELECT("Quick Sel"),
    MAGIC_WAND("Magic Wand"),
    SEL_BRUSH("Sel Brush")
}

private enum class EraserBgStyle(val label: String) {
    DARK_CHECK("Dark"),
    LIGHT_CHECK("Light"),
    RED("Red Mask"),
    BLACK("Black"),
    WHITE("White"),
    GREEN("Green")
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun FullScreenEraserEditor(
    sourceBitmap: Bitmap,
    onDone: (Bitmap) -> Unit,
    onCancel: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val safeSource = remember(sourceBitmap) { BitmapUtils.ensureSoftwareArgb8888(sourceBitmap) }
    val w = safeSource.width.coerceAtLeast(1)
    val h = safeSource.height.coerceAtLeast(1)

    val originalPixels = remember(safeSource) {
        IntArray(w * h).also { safeSource.getPixels(it, 0, w, 0, 0, w, h) }
    }
    val sobelGrad by produceState<FloatArray?>(initialValue = null, key1 = safeSource) {
        value = withContext(Dispatchers.Default) {
            OpenCvEraseEngine.computeSobelGradientMap(originalPixels, w, h)
        }
    }

    val workingBmp = remember(safeSource) { safeSource.copy(Bitmap.Config.ARGB_8888, true) }
    val checkerTilePx = with(density) { 8.dp.toPx().roundToInt().coerceAtLeast(4) }
    val darkCheckerPaint = remember(checkerTilePx) {
        val tile = Bitmap.createBitmap(checkerTilePx * 2, checkerTilePx * 2, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(tile)
        val p1 = AndroidPaint().apply { color = 0xFF3A3A3A.toInt() }
        val p2 = AndroidPaint().apply { color = 0xFF2A2A2A.toInt() }
        c.drawRect(0f, 0f, checkerTilePx * 2f, checkerTilePx * 2f, p2)
        c.drawRect(0f, 0f, checkerTilePx.toFloat(), checkerTilePx.toFloat(), p1)
        c.drawRect(checkerTilePx.toFloat(), checkerTilePx.toFloat(), checkerTilePx * 2f, checkerTilePx * 2f, p1)
        AndroidPaint().apply { shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
    }
    val lightCheckerPaint = remember(checkerTilePx) {
        val tile = Bitmap.createBitmap(checkerTilePx * 2, checkerTilePx * 2, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(tile)
        val p1 = AndroidPaint().apply { color = 0xFFFFFFFF.toInt() }
        val p2 = AndroidPaint().apply { color = 0xFFD4D4D4.toInt() }
        c.drawRect(0f, 0f, checkerTilePx * 2f, checkerTilePx * 2f, p2)
        c.drawRect(0f, 0f, checkerTilePx.toFloat(), checkerTilePx.toFloat(), p1)
        c.drawRect(checkerTilePx.toFloat(), checkerTilePx.toFloat(), checkerTilePx * 2f, checkerTilePx * 2f, p1)
        AndroidPaint().apply { shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
    }
    val stampCache = remember { BrushStampCache() }
    var alphaMask by remember(safeSource) {
        mutableStateOf(ByteArray(w * h) { ((originalPixels[it] ushr 24) and 0xFF).toByte() })
    }
    var frameTick by remember { mutableIntStateOf(0) }

    // Up to 25 compressed alpha snapshots in memory (< 150 KB each)
    val undoStack = remember { mutableStateListOf<ByteArray>() }
    val redoStack = remember { mutableStateListOf<ByteArray>() }

    var activeMode by remember { mutableStateOf(EraserProMode.MANUAL) }
    var activeLassoTool by remember { mutableStateOf(LassoSubTool.FREEHAND) }
    var activeSelectTool by remember { mutableStateOf(SelectSubTool.OBJECT_SELECT) }
    var showSubToolStrip by remember { mutableStateOf(true) }
    var bgStyle by remember { mutableStateOf(EraserBgStyle.DARK_CHECK) }
    var showBgColorBar by remember { mutableStateOf(false) }

    // Controls matching Background Eraser exact defaults
    var cursorOffsetDp by remember { mutableFloatStateOf(65f) } // 0..140.dp
    val cursorOffsetPx = with(density) { cursorOffsetDp.dp.toPx() }
    var manualSize by remember { mutableFloatStateOf(24f) } // 5..300
    var manualSmooth by remember { mutableFloatStateOf(25f) } // 0..100 soft blur-fade
    var repairSize by remember { mutableFloatStateOf(50f) } // 5..150
    var repairSmooth by remember { mutableFloatStateOf(25f) } // 0..100 soft blur-fade
    var repairEdgeLock by remember { mutableStateOf(true) }
    var magicSize by remember { mutableFloatStateOf(50f) } // 10..500
    var magicEdgeSmooth by remember { mutableIntStateOf(2) } // 0..5
    var autoColorThreshold by remember { mutableFloatStateOf(50f) } // 0..100
    var autoColorEdgeSmooth by remember { mutableIntStateOf(1) } // 0..5
    var autoColorContiguous by remember { mutableStateOf(true) }
    var aiCutoutMode by remember(safeSource) {
        mutableStateOf(
            if (SubjectCutoutEngine.detectIsSolidBgGraphic(safeSource)) AiCutoutMode.LOGO_SOLID_BG
            else AiCutoutMode.AUTO_SUBJECT
        )
    }
    var aiEdgeRefine by remember { mutableIntStateOf(2) } // 0..5
    var isProcessing by remember { mutableStateOf(false) }

    // Photoshop Lasso & Selection parameters + unified selection mask
    var selectionMask by remember(safeSource) { mutableStateOf<ByteArray?>(null) }
    var selectionTick by remember { mutableIntStateOf(0) }
    var selectionContourPath by remember(safeSource) { mutableStateOf<Path?>(null) }
    var selectionOverlayBmp by remember(safeSource) { mutableStateOf<Bitmap?>(null) }
    var selectionCombineMode by remember { mutableStateOf(SelectionCombineMode.REPLACE) }
    var magneticSnapRadius by remember { mutableFloatStateOf(18f) } // 6..36px
    var selectBrushSize by remember { mutableFloatStateOf(36f) } // 8..160px
    var magicWandTolerance by remember { mutableFloatStateOf(28f) } // 0..100
    var magicWandContiguous by remember { mutableStateOf(true) }
    var selectionFeatherPx by remember { mutableFloatStateOf(0f) } // 0..25px
    var showFeatherSlider by remember { mutableStateOf(false) }

    var showStopConfirm by remember { mutableStateOf(false) }
    var showEraserMaskMenu by remember { mutableStateOf(false) }
    var eraserMaskInvert by remember { mutableStateOf(false) }
    var showSmoothFinishBar by remember { mutableStateOf(false) }
    var finalSmoothLevel by remember { mutableIntStateOf(0) }
    var smoothPreviewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var smoothPreviewLevel by remember { mutableIntStateOf(-1) }
    var smoothCheckerLight by remember { mutableStateOf(false) }

    // Live interactive Lasso / Object-Rect preview geometry
    var lassoPoints by remember { mutableStateOf<List<PointF>>(emptyList()) }
    var livePolyCursorBmp by remember { mutableStateOf<PointF?>(null) }
    var objDragRect by remember { mutableStateOf<Rect?>(null) }

    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var userZoom by remember { mutableFloatStateOf(1f) }
    var userPan by remember { mutableStateOf(Offset.Zero) }

    var activeFingerScreen by remember { mutableStateOf<Offset?>(null) }
    var activeCursorBmp by remember { mutableStateOf<PointF?>(null) }

    val baseScale = remember(viewSize, w, h) {
        if (viewSize.width <= 0 || viewSize.height <= 0) 1f
        else minOf((viewSize.width * 0.94f) / w.toFloat(), (viewSize.height * 0.94f) / h.toFloat())
    }
    val totalScale = baseScale * userZoom
    val imgW = w * totalScale
    val imgH = h * totalScale
    val imgOrigin = Offset((viewSize.width - imgW) / 2f + userPan.x, (viewSize.height - imgH) / 2f + userPan.y)
    val (_, invTransformMatrix) = remember(imgOrigin.x, imgOrigin.y, totalScale) {
        EraserEngine.buildForwardAndInverse(imgOrigin.x, imgOrigin.y, totalScale)
    }

    fun syncWorkingBitmapFromMask(mask: ByteArray) {
        val px = IntArray(w * h)
        for (i in px.indices) {
            val a = mask[i].toInt() and 0xFF
            px[i] = (a shl 24) or (originalPixels[i] and 0x00FFFFFF)
        }
        workingBmp.setPixels(px, 0, w, 0, 0, w, h)
        alphaMask = mask
        frameTick++
    }

    fun pushUndoSnapshot(rawMask: ByteArray) {
        while (undoStack.size >= EraserEngine.MAX_UNDO_STEPS) undoStack.removeAt(0)
        undoStack.add(OpenCvEraseEngine.compressMask(rawMask))
        redoStack.clear()
    }

    fun performUndo() {
        if (undoStack.isEmpty()) return
        redoStack.add(OpenCvEraseEngine.compressMask(alphaMask))
        val prevComp = undoStack.removeAt(undoStack.lastIndex)
        syncWorkingBitmapFromMask(OpenCvEraseEngine.decompressMask(prevComp, w * h))
    }

    fun performRedo() {
        if (redoStack.isEmpty()) return
        undoStack.add(OpenCvEraseEngine.compressMask(alphaMask))
        val nextComp = redoStack.removeAt(redoStack.lastIndex)
        syncWorkingBitmapFromMask(OpenCvEraseEngine.decompressMask(nextComp, w * h))
    }

    fun requestBackExit() {
        showStopConfirm = true
    }

    BackHandler { requestBackExit() }

    fun runAiAutoCut(modeOverride: AiCutoutMode = aiCutoutMode) {
        if (isProcessing) return
        scope.launch {
            isProcessing = true
            pushUndoSnapshot(alphaMask)
            val nextMask = SubjectCutoutEngine.extractAlphaMask(
                source = safeSource,
                mode = modeOverride,
                edgeRefine = aiEdgeRefine
            )
            syncWorkingBitmapFromMask(nextMask)
            isProcessing = false
        }
    }

    LaunchedEffect(showSmoothFinishBar, finalSmoothLevel, frameTick) {
        if (showSmoothFinishBar) {
            val targetLevel = finalSmoothLevel
            val bmp = withContext(Dispatchers.Default) {
                OpenCvEraseEngine.applyFinalSmoothEdges(originalPixels, alphaMask, w, h, targetLevel)
            }
            smoothPreviewBmp = bmp
            smoothPreviewLevel = targetLevel
        } else {
            smoothPreviewBmp = null
            smoothPreviewLevel = -1
        }
    }

    LaunchedEffect(selectionMask, selectionTick) {
        val m = selectionMask
        if (m == null) {
            selectionContourPath = null
            val old = selectionOverlayBmp
            selectionOverlayBmp = null
            if (old != null && !old.isRecycled) old.recycle()
        } else {
            val (cPath, oBmp) = withContext(Dispatchers.Default) {
                val p = EraserSelectionEngine.extractSelectionContourPath(m, w, h)
                val b = EraserSelectionEngine.buildSelectionTintOverlayBitmap(m, w, h)
                p to b
            }
            selectionContourPath = cPath
            val old = selectionOverlayBmp
            selectionOverlayBmp = oBmp
            if (old != null && old !== oBmp && !old.isRecycled) old.recycle()
        }
    }

    val marchingInf = rememberInfiniteTransition(label = "marching_ants")
    val marchingPhase by marchingInf.animateFloat(
        initialValue = 0f,
        targetValue = 24f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "marching_phase"
    )

    val curOrigin by rememberUpdatedState(imgOrigin)
    val curScale by rememberUpdatedState(totalScale)
    val curInvMatrix by rememberUpdatedState(invTransformMatrix)
    val curMode by rememberUpdatedState(activeMode)
    val curLassoTool by rememberUpdatedState(activeLassoTool)
    val curSelectTool by rememberUpdatedState(activeSelectTool)
    val curCombineMode by rememberUpdatedState(selectionCombineMode)
    val curSnapRadius by rememberUpdatedState(magneticSnapRadius)
    val curSelBrushSize by rememberUpdatedState(selectBrushSize)
    val curWandTol by rememberUpdatedState(magicWandTolerance)
    val curWandContig by rememberUpdatedState(magicWandContiguous)
    val curOffsetPx by rememberUpdatedState(cursorOffsetPx)
    val curManualSize by rememberUpdatedState(manualSize)
    val curManualSmooth by rememberUpdatedState(manualSmooth)
    val curRepairSize by rememberUpdatedState(repairSize)
    val curRepairSmooth by rememberUpdatedState(repairSmooth)
    val curRepairEdgeLock by rememberUpdatedState(repairEdgeLock)
    val curMagicSize by rememberUpdatedState(magicSize)
    val curMagicEdgeSmooth by rememberUpdatedState(magicEdgeSmooth)
    val curAutoThresh by rememberUpdatedState(autoColorThreshold)
    val curAutoEdgeSmooth by rememberUpdatedState(autoColorEdgeSmooth)
    val curAutoContig by rememberUpdatedState(autoColorContiguous)

    val studioActive = Color(0xFF262626)
    val studioActiveBorder = Color(0xFF737373)
    val matBlue = Color(0xFF262626)
    val topBarBg = Color(0xFF141414)
    val midStripBg = Color(0xFF1C1C1C)
    val botBarBg = Color(0xFF141414)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF181818))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(bottom = 4.dp)
    ) {
        // 1. TOP BAR (56.dp, #212121): ← Eraser | Cursor Offset slider + label | Selection toggle + Done
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .background(topBarBg)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .clickable { requestBackExit() }
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(LumaLabIcons.ArrowLeft, "Back", tint = Color.White, modifier = Modifier.size(22.dp))
                Text("Eraser", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            }

            // Center: Cursor Offset slider (0..140dp, default 65dp) + centered "Cursor Offset" label below
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Slider(
                    value = cursorOffsetDp,
                    onValueChange = { cursorOffsetDp = it },
                    valueRange = 0f..140f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color(0xFFE5E5E5),
                        inactiveTrackColor = Color(0xFF262626)
                    ),
                    modifier = Modifier.fillMaxWidth().height(26.dp)
                )
                Text("Cursor Offset", color = Color(0xFFBDBDBD), fontSize = 11.sp, maxLines = 1)
            }

            // Invert (inverts active selection if present, else inverts current cutout mask)
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(enabled = !isProcessing) {
                        showSmoothFinishBar = false
                        val curSel = selectionMask
                        if (curSel != null) {
                            selectionMask = EraserSelectionEngine.invertSelectionMask(curSel)
                            selectionTick++
                        } else {
                            pushUndoSnapshot(alphaMask)
                            syncWorkingBitmapFromMask(EraserEngine.invertAlphaMask(originalPixels, alphaMask))
                        }
                    }
                    .padding(horizontal = 7.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(LumaLabIcons.InvertIcon, "Invert", tint = Color.White, modifier = Modifier.size(19.dp))
                Text("Invert", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }

            // Reset (restores full original image alpha cleanly with undo support)
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(enabled = !isProcessing) {
                        showSmoothFinishBar = false
                        pushUndoSnapshot(alphaMask)
                        selectionMask = null
                        selectionTick++
                        lassoPoints = emptyList()
                        objDragRect = null
                        finalSmoothLevel = 0
                        syncWorkingBitmapFromMask(EraserEngine.buildOriginalAlphaMask(originalPixels))
                    }
                    .padding(horizontal = 7.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(ProStudioIcons.EraserReset, "Reset", tint = Color.White, modifier = Modifier.size(19.dp))
                Text("Reset", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }

            // Done (✓) + label underneath
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (showSmoothFinishBar) studioActive else Color.Transparent)
                    .border(1.dp, if (showSmoothFinishBar) studioActiveBorder else Color.Transparent, RoundedCornerShape(4.dp))
                    .clickable {
                        finalSmoothLevel = 0
                        smoothCheckerLight = (bgStyle == EraserBgStyle.LIGHT_CHECK || bgStyle == EraserBgStyle.WHITE)
                        showSmoothFinishBar = true
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(LumaLabIcons.Check, "Done", tint = Color.White, modifier = Modifier.size(21.dp))
                Text("Done", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }

        // Lightroom "Add New Mask" Bar inside Eraser (All 8 Masks -> Keep or Erase)
        if (showEraserMaskMenu) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF282828))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Add New Mask (Tap to Apply):", color = Color(0xFFE0E0E0), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SelectionActionBtn(if (eraserMaskInvert) "Erase Mask" else "Keep Mask", LumaLabIcons.InvertIcon, eraserMaskInvert) {
                            eraserMaskInvert = !eraserMaskInvert
                        }
                        SelectionActionBtn("Close", LumaLabIcons.Close, false) { showEraserMaskMenu = false }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val items = listOf(
                        LrMaskType.SELECT_SUBJECT to ProStudioIcons.SelectSubject,
                        LrMaskType.SELECT_SKY to ProStudioIcons.SelectSky,
                        LrMaskType.LINEAR_GRADIENT to ProStudioIcons.LinearGradient,
                        LrMaskType.RADIAL_GRADIENT to ProStudioIcons.RadialGradient,
                        LrMaskType.COLOR_RANGE to ProStudioIcons.ColorRange,
                        LrMaskType.LUMINANCE_RANGE to ProStudioIcons.LuminanceRange,
                        LrMaskType.DEPTH_RANGE to ProStudioIcons.DepthRange
                    )
                    items.forEach { (mType, mIcon) ->
                        SelectionActionBtn(mType.label, mIcon, false) {
                            scope.launch {
                                isProcessing = true
                                pushUndoSnapshot(alphaMask)
                                val nextMask = withContext(Dispatchers.Default) {
                                    val cfg = LocalMaskAdjustment(type = mType, invert = eraserMaskInvert)
                                    val maskAlpha = MaskRenderer.computeLightroomMaskAlpha(safeSource, cfg)
                                    ByteArray(w * h) { i ->
                                        val origA = (originalPixels[i] ushr 24) and 0xFF
                                        val mA = (maskAlpha[i] * 255f).roundToInt().coerceIn(0, 255)
                                        minOf(origA, mA).toByte()
                                    }
                                }
                                syncWorkingBitmapFromMask(nextMask)
                                isProcessing = false
                                showEraserMaskMenu = false
                            }
                        }
                    }
                }
            }
        }

        // Sub-tool strip when Lasso or Select is active
        if (!showSmoothFinishBar && (activeMode == EraserProMode.LASSO || activeMode == EraserProMode.SELECT) && showSubToolStrip) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1A1A1A))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (activeMode == EraserProMode.LASSO) {
                    LassoSubTool.entries.forEach { st ->
                        val ico = when (st) {
                            LassoSubTool.FREEHAND -> ProStudioIcons.LassoFreehand
                            LassoSubTool.POLYGONAL -> ProStudioIcons.LassoPolygonal
                            LassoSubTool.MAGNETIC -> ProStudioIcons.LassoMagnetic
                        }
                        SelectionActionBtn(st.label, ico, activeLassoTool == st) {
                            activeLassoTool = st
                            lassoPoints = emptyList()
                            livePolyCursorBmp = null
                        }
                    }
                    if (activeLassoTool == LassoSubTool.POLYGONAL && lassoPoints.size >= 3) {
                        SelectionActionBtn("Close", LumaLabIcons.Check, true) {
                            val next = EraserSelectionEngine.rasterizePolygonSelection(
                                w, h, lassoPoints, selectionMask, selectionCombineMode
                            )
                            selectionMask = next
                            selectionTick++
                            lassoPoints = emptyList()
                            livePolyCursorBmp = null
                        }
                    }
                } else {
                    SelectSubTool.entries.forEach { st ->
                        val ico = when (st) {
                            SelectSubTool.OBJECT_SELECT -> ProStudioIcons.ObjectSelection
                            SelectSubTool.QUICK_SELECT -> ProStudioIcons.QuickSelection
                            SelectSubTool.MAGIC_WAND -> ProStudioIcons.MagicWand
                            SelectSubTool.SEL_BRUSH -> ProStudioIcons.SelectionBrush
                        }
                        SelectionActionBtn(st.label, ico, activeSelectTool == st) {
                            activeSelectTool = st
                            objDragRect = null
                        }
                    }
                }
                // Replace / + Add / - Sub combine mode chips
                listOf(
                    SelectionCombineMode.REPLACE to "New",
                    SelectionCombineMode.ADD to "+ Add",
                    SelectionCombineMode.SUBTRACT to "- Sub"
                ).forEach { (cm, lbl) ->
                    val act = selectionCombineMode == cm
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (act) studioActive else Color(0xFF141414))
                            .border(1.dp, if (act) Color.White else Color(0xFF3A3A3A), RoundedCornerShape(5.dp))
                            .clickable { selectionCombineMode = cm }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(lbl, color = Color.White, fontSize = 10.5.sp, fontWeight = if (act) FontWeight.Bold else FontWeight.Medium)
                    }
                }
                SelectionActionBtn("Masks", ProStudioIcons.MaskButtonIcon, showEraserMaskMenu) {
                    showEraserMaskMenu = !showEraserMaskMenu
                }
            }
        }

        // 2-Chip AI-Auto Mode Switcher (Auto Subject | Logo / Solid BG)
        if (!showSmoothFinishBar && activeMode == EraserProMode.AI_AUTO) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1A1A1A))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AiCutoutMode.entries.forEach { m ->
                    val active = aiCutoutMode == m
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) studioActive else Color(0xFF141414))
                            .border(1.dp, if (active) Color.White else Color(0xFF3A3A3A), RoundedCornerShape(6.dp))
                            .clickable(enabled = !isProcessing) {
                                aiCutoutMode = m
                                runAiAutoCut(m)
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            if (m == AiCutoutMode.AUTO_SUBJECT) ProStudioIcons.EraserAiSubject else ProStudioIcons.EraserDropper,
                            null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(m.label, color = Color.White, fontSize = 11.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                    }
                }
                Spacer(Modifier.weight(1f))
                SelectionActionBtn("Masks", ProStudioIcons.MaskButtonIcon, showEraserMaskMenu) {
                    showEraserMaskMenu = !showEraserMaskMenu
                }
            }
        }

        // 2. MAIN EDITING CANVAS (1.0x..10.0x zoom & pan + 60fps dual-reticle cursor + 2-finger pinch protection)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .background(Color(0xFF1A1A1A))
                .onSizeChanged { viewSize = it }
        ) {
            val zoomOnly = activeMode == EraserProMode.ZOOM
            val gestureMod = if (showSmoothFinishBar) {
                Modifier
            } else if (zoomOnly) {
                Modifier.systemGestureExclusion()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextZ = (userZoom * zoom).coerceIn(1.0f, 10.0f)
                        userZoom = nextZ
                        userPan = if (nextZ <= 1.001f) Offset.Zero else userPan + pan
                    }
                }
            } else {
                Modifier.systemGestureExclusion()
                .pointerInput(sourceBitmap, activeMode, activeLassoTool, activeSelectTool) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()

                        val ptScratch = FloatArray(2)
                        fun scrToBmp(pos: Offset): PointF = EraserEngine.screenToBitmap(
                            screenPos = pos,
                            cursorOffsetScreenPx = curOffsetPx,
                            inverseMatrix = curInvMatrix,
                            bmpW = w,
                            bmpH = h,
                            scratchPts = ptScratch
                        )

                        if (curMode == EraserProMode.LASSO) {
                            val firstBmp = scrToBmp(down.position)
                            when (curLassoTool) {
                                LassoSubTool.FREEHAND -> {
                                    val pts = ArrayList<PointF>(64).apply { add(firstBmp) }
                                    lassoPoints = pts.toList()
                                    activeFingerScreen = down.position
                                    activeCursorBmp = firstBmp
                                    var pinched = false
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        if (ev.changes.count { it.pressed } >= 2) {
                                            pinched = true
                                            activeFingerScreen = null; activeCursorBmp = null
                                            val zc = ev.calculateZoom(); val pc = ev.calculatePan()
                                            val nz = (userZoom * zc).coerceIn(1f, 10f)
                                            userZoom = nz
                                            userPan = if (nz <= 1.001f) Offset.Zero else userPan + pc
                                            ev.changes.forEach { it.consume() }
                                            continue
                                        }
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!ch.pressed) { ch.consume(); break }
                                        if (!pinched && ch.positionChanged()) {
                                            ch.consume()
                                            val pt = scrToBmp(ch.position)
                                            activeFingerScreen = ch.position; activeCursorBmp = pt
                                            val last = pts.last()
                                            if (hypot(pt.x - last.x, pt.y - last.y) >= 2.5f) {
                                                pts.add(pt)
                                                lassoPoints = pts.toList()
                                            }
                                        }
                                    }
                                    activeFingerScreen = null; activeCursorBmp = null
                                    if (!pinched && pts.size >= 3) {
                                        val nextMask = EraserSelectionEngine.rasterizePolygonSelection(w, h, pts, selectionMask, curCombineMode)
                                        selectionMask = nextMask; selectionTick++
                                    }
                                    lassoPoints = emptyList()
                                }
                                LassoSubTool.MAGNETIC -> {
                                    val grad = sobelGrad
                                    val snappedFirst = EraserSelectionEngine.snapMagneticPoint(grad, w, h, firstBmp, curSnapRadius)
                                    val pts = ArrayList<PointF>(64).apply { add(snappedFirst) }
                                    lassoPoints = pts.toList()
                                    activeFingerScreen = down.position
                                    activeCursorBmp = snappedFirst
                                    var pinched = false
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        if (ev.changes.count { it.pressed } >= 2) {
                                            pinched = true
                                            activeFingerScreen = null; activeCursorBmp = null
                                            val zc = ev.calculateZoom(); val pc = ev.calculatePan()
                                            val nz = (userZoom * zc).coerceIn(1f, 10f)
                                            userZoom = nz
                                            userPan = if (nz <= 1.001f) Offset.Zero else userPan + pc
                                            ev.changes.forEach { it.consume() }
                                            continue
                                        }
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!ch.pressed) { ch.consume(); break }
                                        if (!pinched && ch.positionChanged()) {
                                            ch.consume()
                                            val rawPt = scrToBmp(ch.position)
                                            val snapped = EraserSelectionEngine.snapMagneticPoint(grad, w, h, rawPt, curSnapRadius)
                                            activeFingerScreen = ch.position; activeCursorBmp = snapped
                                            val last = pts.last()
                                            if (hypot(snapped.x - last.x, snapped.y - last.y) >= 3f) {
                                                pts.add(snapped)
                                                lassoPoints = pts.toList()
                                            }
                                        }
                                    }
                                    activeFingerScreen = null; activeCursorBmp = null
                                    if (!pinched && pts.size >= 3) {
                                        val nextMask = EraserSelectionEngine.rasterizePolygonSelection(w, h, pts, selectionMask, curCombineMode)
                                        selectionMask = nextMask; selectionTick++
                                    }
                                    lassoPoints = emptyList()
                                }
                                LassoSubTool.POLYGONAL -> {
                                    val closeTol = 24f / curScale.coerceAtLeast(0.1f)
                                    val startPt = lassoPoints.firstOrNull()
                                    if (lassoPoints.size >= 3 && startPt != null && hypot(firstBmp.x - startPt.x, firstBmp.y - startPt.y) <= closeTol) {
                                        val nextMask = EraserSelectionEngine.rasterizePolygonSelection(w, h, lassoPoints, selectionMask, curCombineMode)
                                        selectionMask = nextMask; selectionTick++
                                        lassoPoints = emptyList()
                                        livePolyCursorBmp = null
                                    } else {
                                        activeFingerScreen = down.position; activeCursorBmp = firstBmp
                                        livePolyCursorBmp = firstBmp
                                        var dragged = false
                                        while (true) {
                                            val ev = awaitPointerEvent()
                                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!ch.pressed) { ch.consume(); break }
                                            if (ch.positionChanged()) {
                                                ch.consume()
                                                dragged = true
                                                val p = scrToBmp(ch.position)
                                                activeFingerScreen = ch.position; activeCursorBmp = p
                                                livePolyCursorBmp = p
                                            }
                                        }
                                        val endPt = livePolyCursorBmp ?: firstBmp
                                        if (lassoPoints.size >= 3 && startPt != null && hypot(endPt.x - startPt.x, endPt.y - startPt.y) <= closeTol) {
                                            val nextMask = EraserSelectionEngine.rasterizePolygonSelection(w, h, lassoPoints, selectionMask, curCombineMode)
                                            selectionMask = nextMask; selectionTick++
                                            lassoPoints = emptyList()
                                            livePolyCursorBmp = null
                                        } else if (!dragged || lassoPoints.isEmpty() || hypot(endPt.x - lassoPoints.last().x, endPt.y - lassoPoints.last().y) > 2f) {
                                            lassoPoints = lassoPoints + endPt
                                        }
                                        activeFingerScreen = null; activeCursorBmp = null
                                    }
                                }
                            }
                            return@awaitEachGesture
                        }

                        if (curMode == EraserProMode.SELECT) {
                            val firstBmp = scrToBmp(down.position)
                            when (curSelectTool) {
                                SelectSubTool.OBJECT_SELECT -> {
                                    objDragRect = Rect(firstBmp.x, firstBmp.y, firstBmp.x, firstBmp.y)
                                    activeFingerScreen = down.position; activeCursorBmp = firstBmp
                                    var pinched = false
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        if (ev.changes.count { it.pressed } >= 2) {
                                            pinched = true; objDragRect = null
                                            activeFingerScreen = null; activeCursorBmp = null
                                            val zc = ev.calculateZoom(); val pc = ev.calculatePan()
                                            val nz = (userZoom * zc).coerceIn(1f, 10f)
                                            userZoom = nz
                                            userPan = if (nz <= 1.001f) Offset.Zero else userPan + pc
                                            ev.changes.forEach { it.consume() }
                                            continue
                                        }
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!ch.pressed) { ch.consume(); break }
                                        if (!pinched && ch.positionChanged()) {
                                            ch.consume()
                                            val pt = scrToBmp(ch.position)
                                            activeFingerScreen = ch.position; activeCursorBmp = pt
                                            objDragRect = Rect(minOf(firstBmp.x, pt.x), minOf(firstBmp.y, pt.y), maxOf(firstBmp.x, pt.x), maxOf(firstBmp.y, pt.y))
                                        }
                                    }
                                    activeFingerScreen = null; activeCursorBmp = null
                                    val r = objDragRect
                                    objDragRect = null
                                    if (!pinched && r != null && r.width > 8f && r.height > 8f) {
                                        scope.launch {
                                            isProcessing = true
                                            val next = EraserSelectionEngine.objectSelectionGrabCut(
                                                originalPixels, w, h, r.left, r.top, r.right, r.bottom, selectionMask, curCombineMode
                                            )
                                            selectionMask = next; selectionTick++
                                            isProcessing = false
                                        }
                                    }
                                }
                                SelectSubTool.MAGIC_WAND -> {
                                    activeFingerScreen = down.position; activeCursorBmp = firstBmp
                                    var pinched = false
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        if (ev.changes.count { it.pressed } >= 2) {
                                            pinched = true
                                            activeFingerScreen = null; activeCursorBmp = null
                                            val zc = ev.calculateZoom(); val pc = ev.calculatePan()
                                            val nz = (userZoom * zc).coerceIn(1f, 10f)
                                            userZoom = nz
                                            userPan = if (nz <= 1.001f) Offset.Zero else userPan + pc
                                            ev.changes.forEach { it.consume() }
                                            continue
                                        }
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!ch.pressed) { ch.consume(); break }
                                        if (!pinched && ch.positionChanged()) {
                                            ch.consume()
                                            activeFingerScreen = ch.position
                                            activeCursorBmp = scrToBmp(ch.position)
                                        }
                                    }
                                    val targetPt = activeCursorBmp ?: firstBmp
                                    activeFingerScreen = null; activeCursorBmp = null
                                    if (!pinched) {
                                        scope.launch {
                                            isProcessing = true
                                            val next = EraserSelectionEngine.magicWandSelect(
                                                originalPixels, w, h,
                                                targetPt.x.roundToInt(), targetPt.y.roundToInt(),
                                                curWandTol, curWandContig, selectionMask, curCombineMode
                                            )
                                            selectionMask = next; selectionTick++
                                            isProcessing = false
                                        }
                                    }
                                }
                                SelectSubTool.QUICK_SELECT, SelectSubTool.SEL_BRUSH -> {
                                    val isSub = curCombineMode == SelectionCombineMode.SUBTRACT
                                    val isQuick = curSelectTool == SelectSubTool.QUICK_SELECT
                                    val rad = (curSelBrushSize / 2f).coerceAtLeast(3f)
                                    var curMask = if (curCombineMode == SelectionCombineMode.REPLACE && selectionMask != null && !isQuick) {
                                        ByteArray(w * h)
                                    } else selectionMask
                                    curMask = if (isQuick) {
                                        EraserSelectionEngine.quickSelectBrushGrow(originalPixels, sobelGrad, w, h, curMask, null, firstBmp, rad, isSub)
                                    } else {
                                        EraserSelectionEngine.paintSelectionBrush(w, h, curMask, null, firstBmp, rad, 0.25f, isSub, stampCache)
                                    }
                                    selectionMask = curMask; selectionTick++
                                    activeFingerScreen = down.position; activeCursorBmp = firstBmp
                                    var prev = firstBmp
                                    var pinched = false
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        if (ev.changes.count { it.pressed } >= 2) {
                                            pinched = true
                                            activeFingerScreen = null; activeCursorBmp = null
                                            val zc = ev.calculateZoom(); val pc = ev.calculatePan()
                                            val nz = (userZoom * zc).coerceIn(1f, 10f)
                                            userZoom = nz
                                            userPan = if (nz <= 1.001f) Offset.Zero else userPan + pc
                                            ev.changes.forEach { it.consume() }
                                            continue
                                        }
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!ch.pressed) { ch.consume(); break }
                                        if (!pinched) {
                                            val pt = scrToBmp(ch.position)
                                            ch.consume()
                                            activeFingerScreen = ch.position; activeCursorBmp = pt
                                            curMask = if (isQuick) {
                                                EraserSelectionEngine.quickSelectBrushGrow(originalPixels, sobelGrad, w, h, curMask, prev, pt, rad, isSub)
                                            } else {
                                                EraserSelectionEngine.paintSelectionBrush(w, h, curMask, prev, pt, rad, 0.25f, isSub, stampCache)
                                            }
                                            selectionMask = curMask; selectionTick++
                                            prev = pt
                                        }
                                    }
                                    activeFingerScreen = null; activeCursorBmp = null
                                }
                            }
                            return@awaitEachGesture
                        }

                        val firstBmp = scrToBmp(down.position)
                        activeFingerScreen = down.position
                        activeCursorBmp = firstBmp

                        // Snapshot before single-finger stroke for 2-finger pinch cancellation & Undo
                        val preStrokeMask = alphaMask.copyOf()
                        var switchedToPinchZoom = false

                        when (curMode) {
                            EraserProMode.AUTO_COLOR -> {
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val pressedCount = ev.changes.count { it.pressed }
                                    if (pressedCount >= 2) {
                                        switchedToPinchZoom = true
                                        activeFingerScreen = null
                                        activeCursorBmp = null
                                        val zoomChg = ev.calculateZoom()
                                        val panChg = ev.calculatePan()
                                        val nextZ = (userZoom * zoomChg).coerceIn(1.0f, 10.0f)
                                        userZoom = nextZ
                                        userPan = if (nextZ <= 1.001f) Offset.Zero else userPan + panChg
                                        ev.changes.forEach { it.consume() }
                                        continue
                                    }
                                    if (switchedToPinchZoom) {
                                        if (pressedCount == 0) break
                                        ev.changes.forEach { it.consume() }
                                        continue
                                    }
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!ch.pressed) { ch.consume(); break }
                                    if (ch.positionChanged()) {
                                        ch.consume()
                                        activeFingerScreen = ch.position
                                        activeCursorBmp = scrToBmp(ch.position)
                                    }
                                }
                                if (!switchedToPinchZoom) {
                                    val targetPt = activeCursorBmp ?: firstBmp
                                    activeFingerScreen = null
                                    activeCursorBmp = null
                                    scope.launch {
                                        isProcessing = true
                                        pushUndoSnapshot(preStrokeMask)
                                        val nextMask = OpenCvEraseEngine.applyAutoColorFloodFill(
                                            originalPixels = originalPixels,
                                            alphaMask = alphaMask,
                                            w = w,
                                            h = h,
                                            seedX = targetPt.x.roundToInt(),
                                            seedY = targetPt.y.roundToInt(),
                                            threshold = curAutoThresh,
                                            contiguous = curAutoContig
                                        )
                                        val polished = if (curAutoEdgeSmooth > 0) {
                                            withContext(Dispatchers.Default) {
                                                val bmp = OpenCvEraseEngine.applyFinalSmoothEdges(originalPixels, nextMask, w, h, curAutoEdgeSmooth)
                                                val px = IntArray(w * h)
                                                bmp.getPixels(px, 0, w, 0, 0, w, h)
                                                if (!bmp.isRecycled) bmp.recycle()
                                                ByteArray(w * h) { ((px[it] ushr 24) and 0xFF).toByte() }
                                            }
                                        } else nextMask
                                        syncWorkingBitmapFromMask(polished)
                                        isProcessing = false
                                    }
                                }
                            }
                            EraserProMode.MANUAL, EraserProMode.REPAIR, EraserProMode.MAGIC -> {
                                val isRestore = curMode == EraserProMode.REPAIR
                                val radiusPx = when (curMode) {
                                    EraserProMode.MANUAL -> curManualSize
                                    EraserProMode.REPAIR -> curRepairSize
                                    else -> curMagicSize
                                } / 2f
                                val smoothPct = when (curMode) {
                                    EraserProMode.MANUAL -> curManualSmooth.coerceIn(0f, 98f)
                                    EraserProMode.REPAIR -> curRepairSmooth.coerceIn(0f, 98f)
                                    else -> (curMagicEdgeSmooth * 18f).coerceIn(0f, 90f)
                                }
                                val edgeSensitivity = (35f + curMagicEdgeSmooth * 11f).coerceIn(20f, 90f)
                                val sampleCol = originalPixels[firstBmp.y.roundToInt().coerceIn(0, h - 1) * w + firstBmp.x.roundToInt().coerceIn(0, w - 1)]
                                val gradMap = sobelGrad

                                // Paint first point
                                if (curMode == EraserProMode.MAGIC && gradMap != null) {
                                    OpenCvEraseEngine.stampMagicBrush(workingBmp, originalPixels, gradMap, alphaMask, sampleCol, null, firstBmp, radiusPx, edgeSensitivity)
                                } else {
                                    EraserEngine.stampBrush(
                                        workingBitmap = workingBmp,
                                        originalPixels = originalPixels,
                                        alphaMask = alphaMask,
                                        sobelGrad = gradMap,
                                        prevPt = null,
                                        currPt = firstBmp,
                                        brushRadiusPx = radiusPx,
                                        smoothPercent = smoothPct,
                                        isRestore = isRestore,
                                        smartEdgeLock = isRestore && curRepairEdgeLock,
                                        stampCache = stampCache
                                    )
                                }
                                frameTick++

                                var p0 = firstBmp
                                var p1 = firstBmp
                                var hasCommittedStroke = true
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val pressedCount = ev.changes.count { it.pressed }
                                    if (pressedCount >= 2) {
                                        if (!switchedToPinchZoom) {
                                            switchedToPinchZoom = true
                                            hasCommittedStroke = false
                                            activeFingerScreen = null
                                            activeCursorBmp = null
                                            // Revert uncommitted single-finger smudge when 2nd finger enters
                                            syncWorkingBitmapFromMask(preStrokeMask)
                                        }
                                        val zoomChg = ev.calculateZoom()
                                        val panChg = ev.calculatePan()
                                        val nextZ = (userZoom * zoomChg).coerceIn(1.0f, 10.0f)
                                        userZoom = nextZ
                                        userPan = if (nextZ <= 1.001f) Offset.Zero else userPan + panChg
                                        ev.changes.forEach { it.consume() }
                                        continue
                                    }
                                    if (switchedToPinchZoom) {
                                        if (pressedCount == 0) break
                                        ev.changes.forEach { it.consume() }
                                        continue
                                    }
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!ch.pressed) { ch.consume(); break }

                                    val histPoints = ch.historical.map { scrToBmp(it.position) }
                                    val curPt = scrToBmp(ch.position)
                                    val allNewPts = histPoints + curPt
                                    ch.consume()
                                    activeFingerScreen = ch.position
                                    activeCursorBmp = curPt

                                    for (pt in allNewPts) {
                                        val mid = PointF((p1.x + pt.x) * 0.5f, (p1.y + pt.y) * 0.5f)
                                        if (curMode == EraserProMode.MAGIC && gradMap != null) {
                                            OpenCvEraseEngine.stampMagicBrush(workingBmp, originalPixels, gradMap, alphaMask, sampleCol, p1, pt, radiusPx, edgeSensitivity)
                                        } else {
                                            EraserEngine.stampBrush(
                                                workingBitmap = workingBmp,
                                                originalPixels = originalPixels,
                                                alphaMask = alphaMask,
                                                sobelGrad = gradMap,
                                                prevPt = p0,
                                                currPt = mid,
                                                brushRadiusPx = radiusPx,
                                                smoothPercent = smoothPct,
                                                isRestore = isRestore,
                                                smartEdgeLock = isRestore && curRepairEdgeLock,
                                                ctrlPt = p1,
                                                stampCache = stampCache
                                            )
                                        }
                                        p0 = mid
                                        p1 = pt
                                    }
                                    frameTick++
                                }
                                activeFingerScreen = null
                                activeCursorBmp = null
                                if (hasCommittedStroke) {
                                    pushUndoSnapshot(preStrokeMask)
                                }
                            }
                            EraserProMode.AI_AUTO, EraserProMode.ZOOM, EraserProMode.LASSO, EraserProMode.SELECT -> {
                                activeFingerScreen = null
                                activeCursorBmp = null
                            }
                        }
                    }
                }
            }

            Canvas(modifier = Modifier.fillMaxSize().then(gestureMod)) {
                @Suppress("UNUSED_EXPRESSION")
                frameTick

                // Background preview style strictly clipped inside image bounds.
                // Never show flat Red Mask while Smooth Edges previewing; always preview crisp transparency checkerboard.
                val effectiveBgStyle = if (showSmoothFinishBar) {
                    if (smoothCheckerLight) EraserBgStyle.LIGHT_CHECK else EraserBgStyle.DARK_CHECK
                } else {
                    bgStyle
                }
                clipRect(
                    left = imgOrigin.x,
                    top = imgOrigin.y,
                    right = imgOrigin.x + imgW,
                    bottom = imgOrigin.y + imgH
                ) {
                    when (effectiveBgStyle) {
                        EraserBgStyle.DARK_CHECK -> drawIntoCanvas { c ->
                            c.nativeCanvas.drawRect(imgOrigin.x, imgOrigin.y, imgOrigin.x + imgW, imgOrigin.y + imgH, darkCheckerPaint)
                        }
                        EraserBgStyle.LIGHT_CHECK -> drawIntoCanvas { c ->
                            c.nativeCanvas.drawRect(imgOrigin.x, imgOrigin.y, imgOrigin.x + imgW, imgOrigin.y + imgH, lightCheckerPaint)
                        }
                        EraserBgStyle.BLACK -> drawRect(Color.Black, imgOrigin, Size(imgW, imgH))
                        EraserBgStyle.RED -> drawRect(Color(0xFFD32F2F), imgOrigin, Size(imgW, imgH))
                        EraserBgStyle.WHITE -> drawRect(Color.White, imgOrigin, Size(imgW, imgH))
                        EraserBgStyle.GREEN -> drawRect(Color(0xFF00C853), imgOrigin, Size(imgW, imgH))
                    }
                }

                val previewSnap = smoothPreviewBmp
                val displayImg = if (showSmoothFinishBar && previewSnap != null && !previewSnap.isRecycled) {
                    previewSnap
                } else {
                    workingBmp
                }
                drawImage(
                    image = displayImg.asImageBitmap(),
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(w, h),
                    dstOffset = IntOffset(imgOrigin.x.roundToInt(), imgOrigin.y.roundToInt()),
                    dstSize = IntSize(imgW.roundToInt().coerceAtLeast(1), imgH.roundToInt().coerceAtLeast(1))
                )

                // Active selection tint overlay + animated monochrome Marching Ants
                val selBmp = selectionOverlayBmp
                if (selBmp != null && !selBmp.isRecycled && !showSmoothFinishBar) {
                    drawImage(
                        image = selBmp.asImageBitmap(),
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(selBmp.width, selBmp.height),
                        dstOffset = IntOffset(imgOrigin.x.roundToInt(), imgOrigin.y.roundToInt()),
                        dstSize = IntSize(imgW.roundToInt().coerceAtLeast(1), imgH.roundToInt().coerceAtLeast(1))
                    )
                }
                val selPath = selectionContourPath
                if (selPath != null && !showSmoothFinishBar) {
                    drawIntoCanvas { c ->
                        c.nativeCanvas.save()
                        c.nativeCanvas.translate(imgOrigin.x, imgOrigin.y)
                        c.nativeCanvas.scale(totalScale, totalScale)
                        c.nativeCanvas.restore()
                    }
                    // Transform selection contour path to screen coordinates cleanly
                    val screenSelPath = Path()
                    val pm = android.graphics.Matrix().apply {
                        setScale(totalScale, totalScale)
                        postTranslate(imgOrigin.x, imgOrigin.y)
                    }
                    val androidSelPath = android.graphics.Path()
                    // Rebuild or draw via compose graphics translate/scale on DrawScope:
                    drawContext.canvas.save()
                    drawContext.canvas.translate(imgOrigin.x, imgOrigin.y)
                    drawContext.canvas.scale(totalScale, totalScale)
                    val invStroke = (1.8.dp.toPx() / totalScale.coerceAtLeast(0.1f))
                    val dashLen = (12f / totalScale.coerceAtLeast(0.1f))
                    val gapLen = (8f / totalScale.coerceAtLeast(0.1f))
                    val phaseScaled = (marchingPhase / totalScale.coerceAtLeast(0.1f))
                    drawPath(selPath, Color(0xCC262626), style = Stroke(width = invStroke))
                    drawPath(
                        selPath,
                        Color.White,
                        style = Stroke(
                            width = invStroke,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashLen, gapLen), phaseScaled)
                        )
                    )
                    drawContext.canvas.restore()
                }

                // Live interactive Lasso / Object Rect preview while drawing
                if (!showSmoothFinishBar) {
                    if (activeMode == EraserProMode.LASSO && lassoPoints.isNotEmpty()) {
                        val lp = Path().apply {
                            moveTo(imgOrigin.x + lassoPoints[0].x * totalScale, imgOrigin.y + lassoPoints[0].y * totalScale)
                            for (i in 1 until lassoPoints.size) {
                                lineTo(imgOrigin.x + lassoPoints[i].x * totalScale, imgOrigin.y + lassoPoints[i].y * totalScale)
                            }
                            if (activeLassoTool == LassoSubTool.POLYGONAL && livePolyCursorBmp != null) {
                                lineTo(imgOrigin.x + livePolyCursorBmp!!.x * totalScale, imgOrigin.y + livePolyCursorBmp!!.y * totalScale)
                            } else if (lassoPoints.size >= 3) {
                                close()
                            }
                        }
                        drawPath(lp, Color(0x88262626), style = Stroke(2.6.dp.toPx()))
                        drawPath(lp, Color.White, style = Stroke(1.8.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f), marchingPhase)))
                        if (activeLassoTool == LassoSubTool.POLYGONAL || activeLassoTool == LassoSubTool.MAGNETIC) {
                            val vr = if (activeLassoTool == LassoSubTool.POLYGONAL) 5.dp.toPx() else 2.8.dp.toPx()
                            lassoPoints.forEachIndexed { idx, pt ->
                                val sp = Offset(imgOrigin.x + pt.x * totalScale, imgOrigin.y + pt.y * totalScale)
                                drawCircle(Color.White, radius = vr, center = sp)
                                drawCircle(if (idx == 0) Color(0xFF262626) else Color(0xFF525252), radius = vr, center = sp, style = Stroke(1.5.dp.toPx()))
                            }
                        }
                    }
                    objDragRect?.let { r ->
                        val sr = Rect(
                            imgOrigin.x + r.left * totalScale,
                            imgOrigin.y + r.top * totalScale,
                            imgOrigin.x + r.right * totalScale,
                            imgOrigin.y + r.bottom * totalScale
                        )
                        drawRect(Color(0x28FFFFFF), sr.topLeft, sr.size)
                        drawRect(Color(0xAA262626), sr.topLeft, sr.size, style = Stroke(2.5.dp.toPx()))
                        drawRect(Color.White, sr.topLeft, sr.size, style = Stroke(1.6.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), marchingPhase)))
                    }
                }

                // Dual-Reticle Offset Cursor + 2x Real-Time Loupe Magnifier
                val cur = activeCursorBmp
                val fingerScr = activeFingerScreen
                if (cur != null && fingerScr != null && !showSmoothFinishBar) {
                    val targetScr = Offset(imgOrigin.x + cur.x * totalScale, imgOrigin.y + cur.y * totalScale)

                    // Touch Dot right under user's finger
                    drawCircle(Color(0xFF262626), radius = 5.dp.toPx(), center = fingerScr)
                    drawCircle(Color.White, radius = 3.2.dp.toPx(), center = fingerScr)

                    // Active Brush Target Ring (#FFFFFF outer + #262626 inner hairline + crosshair center)
                    val brushScreenR = when (activeMode) {
                        EraserProMode.AUTO_COLOR, EraserProMode.LASSO -> 14.dp.toPx()
                        EraserProMode.SELECT -> if (activeSelectTool == SelectSubTool.QUICK_SELECT || activeSelectTool == SelectSubTool.SEL_BRUSH) {
                            (selectBrushSize / 2f * totalScale).coerceAtLeast(6f)
                        } else 14.dp.toPx()
                        EraserProMode.MANUAL -> (manualSize / 2f * totalScale).coerceAtLeast(6f)
                        EraserProMode.REPAIR -> (repairSize / 2f * totalScale).coerceAtLeast(6f)
                        EraserProMode.MAGIC -> (magicSize / 2f * totalScale).coerceAtLeast(6f)
                        else -> 12.dp.toPx()
                    }
                    drawCircle(Color.White, radius = brushScreenR, center = targetScr, style = Stroke(2.4.dp.toPx()))
                    drawCircle(Color(0xFF262626), radius = (brushScreenR - 1.dp.toPx()).coerceAtLeast(2f), center = targetScr, style = Stroke(1.0.dp.toPx()))
                    val chArm = (brushScreenR * 0.45f).coerceIn(4.dp.toPx(), 10.dp.toPx())
                    drawLine(Color(0xFF262626), Offset(targetScr.x - chArm, targetScr.y), Offset(targetScr.x + chArm, targetScr.y), 2.4.dp.toPx())
                    drawLine(Color(0xFF262626), Offset(targetScr.x, targetScr.y - chArm), Offset(targetScr.x, targetScr.y + chArm), 2.4.dp.toPx())
                    drawLine(Color.White, Offset(targetScr.x - chArm, targetScr.y), Offset(targetScr.x + chArm, targetScr.y), 1.2.dp.toPx())
                    drawLine(Color.White, Offset(targetScr.x, targetScr.y - chArm), Offset(targetScr.x, targetScr.y + chArm), 1.2.dp.toPx())
                    drawCircle(Color.White, radius = 2.2.dp.toPx(), center = targetScr)

                    // Top-left 2x Loupe (auto-hides to top-right if finger approaches)
                    val loupeRadius = 50.dp.toPx()
                    val fingerNearTopLeft = fingerScr.x < loupeRadius * 2.8f && fingerScr.y < loupeRadius * 2.8f
                    val loupeCenter = if (fingerNearTopLeft) {
                        Offset(size.width - loupeRadius - 12.dp.toPx(), loupeRadius + 12.dp.toPx())
                    } else {
                        Offset(loupeRadius + 12.dp.toPx(), loupeRadius + 12.dp.toPx())
                    }
                    val loupePath = Path().apply {
                        addOval(Rect(loupeCenter.x - loupeRadius, loupeCenter.y - loupeRadius, loupeCenter.x + loupeRadius, loupeCenter.y + loupeRadius))
                    }
                    clipPath(loupePath) {
                        drawIntoCanvas { c ->
                            c.nativeCanvas.drawRect(
                                loupeCenter.x - loupeRadius,
                                loupeCenter.y - loupeRadius,
                                loupeCenter.x + loupeRadius,
                                loupeCenter.y + loupeRadius,
                                lightCheckerPaint
                            )
                        }
                        val zoomM = 2.0f
                        val srcR = (loupeRadius / (zoomM * totalScale.coerceAtLeast(0.2f))).roundToInt().coerceIn(14, maxOf(w, h) / 2)
                        val sx = (cur.x.roundToInt() - srcR).coerceIn(0, (w - 1).coerceAtLeast(0))
                        val sy = (cur.y.roundToInt() - srcR).coerceIn(0, (h - 1).coerceAtLeast(0))
                        val sw = (srcR * 2).coerceAtMost(w - sx).coerceAtLeast(1)
                        val sh = (srcR * 2).coerceAtMost(h - sy).coerceAtLeast(1)
                        drawImage(
                            image = workingBmp.asImageBitmap(),
                            srcOffset = IntOffset(sx, sy),
                            srcSize = IntSize(sw, sh),
                            dstOffset = IntOffset((loupeCenter.x - loupeRadius).roundToInt(), (loupeCenter.y - loupeRadius).roundToInt()),
                            dstSize = IntSize((loupeRadius * 2).roundToInt(), (loupeRadius * 2).roundToInt())
                        )
                        drawCircle(Color(0xFF262626), radius = 4.5.dp.toPx(), center = loupeCenter, style = Stroke(2.2.dp.toPx()))
                        drawCircle(Color.White, radius = 3.5.dp.toPx(), center = loupeCenter, style = Stroke(1.3.dp.toPx()))
                    }
                    drawCircle(Color.White, radius = loupeRadius, center = loupeCenter, style = Stroke(2.2.dp.toPx()))
                }
            }

            if (isProcessing) {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color(0x66000000)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
        }

        // Compact Selection Action Row whenever a selectionMask is active (Erase In, Erase Out, Invert, Feather, Clear)
        val activeSelMask = selectionMask
        if (activeSelMask != null && !showSmoothFinishBar) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF181818))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SelectionActionBtn("Erase In", LumaLabIcons.ManualEraserBlock, false) {
                        pushUndoSnapshot(alphaMask)
                        val next = EraserSelectionEngine.applySelectionErase(alphaMask, activeSelMask, eraseInside = true)
                        syncWorkingBitmapFromMask(next)
                        selectionMask = null; selectionTick++
                    }
                    SelectionActionBtn("Erase Out", LumaLabIcons.InvertIcon, false) {
                        pushUndoSnapshot(alphaMask)
                        val next = EraserSelectionEngine.applySelectionErase(alphaMask, activeSelMask, eraseInside = false)
                        syncWorkingBitmapFromMask(next)
                        selectionMask = null; selectionTick++
                    }
                    SelectionActionBtn("Invert", LumaLabIcons.InvertIcon, false) {
                        selectionMask = EraserSelectionEngine.invertSelectionMask(activeSelMask)
                        selectionTick++
                    }
                    SelectionActionBtn("Feather ${selectionFeatherPx.roundToInt()}px", LumaLabIcons.BlurDrop, showFeatherSlider) {
                        showFeatherSlider = !showFeatherSlider
                    }
                    SelectionActionBtn("Clear", LumaLabIcons.Close, false) {
                        selectionMask = null; selectionTick++
                        lassoPoints = emptyList(); livePolyCursorBmp = null; showFeatherSlider = false
                    }
                }
                if (showFeatherSlider) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Feather", color = Color(0xFFD4D4D4), fontSize = 10.5.sp)
                        Slider(
                            value = selectionFeatherPx,
                            onValueChange = { selectionFeatherPx = it },
                            valueRange = 0f..25f,
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color(0xFFE5E5E5),
                                inactiveTrackColor = Color(0xFF262626)
                            ),
                            modifier = Modifier.weight(1f).height(24.dp)
                        )
                        SelectionActionBtn("Apply", LumaLabIcons.Check, true) {
                            scope.launch {
                                isProcessing = true
                                val feathered = EraserSelectionEngine.featherSelectionMask(activeSelMask, w, h, selectionFeatherPx)
                                selectionMask = feathered; selectionTick++
                                isProcessing = false
                                showFeatherSlider = false
                            }
                        }
                    }
                }
            }
        }

        // Quick 1-Tap Background Checker Strip (Black, Dark Check, Light Check, Red, Green, White)
        if (showBgColorBar && !showSmoothFinishBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF202024))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val orderedBgs = listOf(
                    EraserBgStyle.BLACK,
                    EraserBgStyle.DARK_CHECK,
                    EraserBgStyle.LIGHT_CHECK,
                    EraserBgStyle.RED,
                    EraserBgStyle.GREEN,
                    EraserBgStyle.WHITE
                )
                orderedBgs.forEach { st ->
                    val active = bgStyle == st
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) studioActive else Color(0xFF222222))
                            .border(1.dp, if (active) studioActiveBorder else Color(0xFF3D3D3D), RoundedCornerShape(6.dp))
                            .clickable {
                                bgStyle = st
                                showBgColorBar = false
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Canvas(modifier = Modifier.size(16.dp).border(1.dp, Color(0xFF888888))) {
                            when (st) {
                                EraserBgStyle.DARK_CHECK -> drawEraserChecker(Offset.Zero, size.width, size.height, size.width / 2f, Color(0xFF888888), Color(0xFF424242))
                                EraserBgStyle.LIGHT_CHECK -> drawEraserChecker(Offset.Zero, size.width, size.height, size.width / 2f, Color.White, Color(0xFFBDBDBD))
                                EraserBgStyle.BLACK -> drawRect(Color.Black)
                                EraserBgStyle.RED -> drawRect(Color(0xFFD32F2F))
                                EraserBgStyle.WHITE -> drawRect(Color.White)
                                EraserBgStyle.GREEN -> drawRect(Color(0xFF00C853))
                            }
                        }
                        Text(st.label, color = Color.White, fontSize = 11.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }

        // 3. SMOOTH EDGES BAR (0..5) when Done (✓) tapped, OR MIDDLE CONTROL STRIP (64.dp, #303030)
        if (showSmoothFinishBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .background(Color(0xFF212121))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Smooth Edges", color = Color(0xFFBDBDBD), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Text(
                            text = if (smoothCheckerLight) "Light BG" else "Dark BG",
                            color = Color.White,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF333333))
                                .clickable { smoothCheckerLight = !smoothCheckerLight }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        (0..5).forEach { lvl ->
                            val sel = finalSmoothLevel == lvl
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(if (sel) studioActive else Color(0xFF222222))
                                    .border(1.dp, if (sel) Color.White else Color.Transparent, CircleShape)
                                    .clickable { finalSmoothLevel = lvl },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("$lvl", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF3A3A3A))
                        .clickable { showSmoothFinishBar = false }
                        .padding(horizontal = 9.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(LumaLabIcons.Close, null, tint = Color.White, modifier = Modifier.size(15.dp))
                    Text("Back", color = Color.White, fontSize = 11.5.sp)
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(studioActive)
                        .border(1.dp, studioActiveBorder, RoundedCornerShape(4.dp))
                        .clickable(enabled = !isProcessing) {
                            scope.launch {
                                isProcessing = true
                                val lvl = finalSmoothLevel
                                val snap = smoothPreviewBmp
                                val finalOut = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                    if (snap != null && !snap.isRecycled && smoothPreviewLevel == lvl) {
                                        snap.copy(Bitmap.Config.ARGB_8888, true)
                                    } else {
                                        OpenCvEraseEngine.applyFinalSmoothEdges(originalPixels, alphaMask, w, h, lvl)
                                    }
                                }
                                isProcessing = false
                                onDone(finalOut)
                            }
                        }
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(LumaLabIcons.Check, null, tint = Color.White, modifier = Modifier.size(15.dp))
                    Text("Save", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp, max = 88.dp)
                    .background(midStripBg)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Left: 1-tap 3-mode Background Preview Switcher (Dark -> Light -> Red Mask)
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (showBgColorBar) studioActive else Color.Transparent)
                        .clickable {
                            bgStyle = when (bgStyle) {
                                EraserBgStyle.DARK_CHECK -> EraserBgStyle.LIGHT_CHECK
                                EraserBgStyle.LIGHT_CHECK -> EraserBgStyle.RED
                                else -> EraserBgStyle.DARK_CHECK
                            }
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Canvas(
                        modifier = Modifier
                            .size(26.dp)
                            .border(1.dp, Color(0xFF757575))
                    ) {
                        when (bgStyle) {
                            EraserBgStyle.DARK_CHECK -> drawEraserChecker(Offset.Zero, size.width, size.height, size.width / 4f, Color(0xFF888888), Color(0xFF424242))
                            EraserBgStyle.LIGHT_CHECK -> drawEraserChecker(Offset.Zero, size.width, size.height, size.width / 4f, Color.White, Color(0xFFBDBDBD))
                            EraserBgStyle.BLACK -> drawRect(Color.Black)
                            EraserBgStyle.RED -> drawRect(Color(0xFFD32F2F))
                            EraserBgStyle.WHITE -> drawRect(Color.White)
                            EraserBgStyle.GREEN -> drawRect(Color(0xFF00C853))
                        }
                    }
                    Text(bgStyle.label, color = Color.White, fontSize = 9.5.sp, maxLines = 1)
                }

                // Center: Dynamic Mode Sliders (No confusing static Edge (0) box)
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    when (activeMode) {
                        EraserProMode.AI_AUTO -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(studioActive)
                                        .border(1.dp, studioActiveBorder, RoundedCornerShape(4.dp))
                                        .clickable(enabled = !isProcessing) { runAiAutoCut() }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(ProStudioIcons.EraserAiSubject, null, tint = Color.White, modifier = Modifier.size(15.dp))
                                    Text("Auto Cut", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                MiddleBlueSlider(
                                    valueText = "$aiEdgeRefine",
                                    label = "Edge / Feather",
                                    value = aiEdgeRefine.toFloat(),
                                    range = 0f..5f,
                                    matBlue = matBlue,
                                    modifier = Modifier.weight(1f)
                                ) { aiEdgeRefine = it.roundToInt().coerceIn(0, 5) }
                            }
                        }
                        EraserProMode.LASSO -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (activeLassoTool == LassoSubTool.MAGNETIC) {
                                    MiddleBlueSlider(
                                        valueText = "${magneticSnapRadius.roundToInt()} px",
                                        label = "Magnetic Snap",
                                        value = magneticSnapRadius,
                                        range = 6f..36f,
                                        matBlue = matBlue,
                                        modifier = Modifier.weight(1f)
                                    ) { magneticSnapRadius = it }
                                }
                                MiddleBlueSlider(
                                    valueText = "${selectionFeatherPx.roundToInt()} px",
                                    label = "Feather",
                                    value = selectionFeatherPx,
                                    range = 0f..25f,
                                    matBlue = matBlue,
                                    modifier = Modifier.weight(1f)
                                ) { selectionFeatherPx = it }
                            }
                        }
                        EraserProMode.SELECT -> {
                            when (activeSelectTool) {
                                SelectSubTool.OBJECT_SELECT -> {
                                    MiddleBlueSlider(
                                        valueText = "${selectionFeatherPx.roundToInt()} px",
                                        label = "Feather (Drag box to select)",
                                        value = selectionFeatherPx,
                                        range = 0f..25f,
                                        matBlue = matBlue,
                                        modifier = Modifier.fillMaxWidth()
                                    ) { selectionFeatherPx = it }
                                }
                                SelectSubTool.QUICK_SELECT, SelectSubTool.SEL_BRUSH -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        MiddleBlueSlider(
                                            valueText = "${selectBrushSize.roundToInt()} px",
                                            label = "Size",
                                            value = selectBrushSize,
                                            range = 8f..160f,
                                            matBlue = matBlue,
                                            modifier = Modifier.weight(1f)
                                        ) { selectBrushSize = it }
                                        MiddleBlueSlider(
                                            valueText = "${selectionFeatherPx.roundToInt()} px",
                                            label = "Feather",
                                            value = selectionFeatherPx,
                                            range = 0f..25f,
                                            matBlue = matBlue,
                                            modifier = Modifier.weight(1f)
                                        ) { selectionFeatherPx = it }
                                    }
                                }
                                SelectSubTool.MAGIC_WAND -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        MiddleBlueSlider(
                                            valueText = "${magicWandTolerance.roundToInt()}",
                                            label = "Tolerance",
                                            value = magicWandTolerance,
                                            range = 0f..100f,
                                            matBlue = matBlue,
                                            modifier = Modifier.weight(1f)
                                        ) { magicWandTolerance = it }
                                        MiddleBlueSlider(
                                            valueText = "${selectionFeatherPx.roundToInt()} px",
                                            label = "Feather",
                                            value = selectionFeatherPx,
                                            range = 0f..25f,
                                            matBlue = matBlue,
                                            modifier = Modifier.weight(0.85f)
                                        ) { selectionFeatherPx = it }
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(if (magicWandContiguous) studioActive else Color(0xFF222222))
                                                .border(1.dp, if (magicWandContiguous) studioActiveBorder else Color(0xFF444444), RoundedCornerShape(4.dp))
                                                .clickable { magicWandContiguous = !magicWandContiguous }
                                                .padding(horizontal = 7.dp, vertical = 5.dp)
                                        ) {
                                            Text(if (magicWandContiguous) "Contig" else "Global", color = Color.White, fontSize = 10.sp)
                                        }
                                    }
                                }
                            }
                        }
                        EraserProMode.AUTO_COLOR -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MiddleBlueSlider(
                                    valueText = "${autoColorThreshold.roundToInt()}",
                                    label = "Tolerance",
                                    value = autoColorThreshold,
                                    range = 0f..100f,
                                    matBlue = matBlue,
                                    modifier = Modifier.weight(1f)
                                ) { autoColorThreshold = it }
                                MiddleBlueSlider(
                                    valueText = "$autoColorEdgeSmooth",
                                    label = "Edge Smooth",
                                    value = autoColorEdgeSmooth.toFloat(),
                                    range = 0f..5f,
                                    matBlue = matBlue,
                                    modifier = Modifier.weight(0.85f)
                                ) { autoColorEdgeSmooth = it.roundToInt().coerceIn(0, 5) }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (autoColorContiguous) studioActive else Color(0xFF222222))
                                        .border(1.dp, if (autoColorContiguous) studioActiveBorder else Color(0xFF444444), RoundedCornerShape(4.dp))
                                        .clickable { autoColorContiguous = !autoColorContiguous }
                                        .padding(horizontal = 7.dp, vertical = 5.dp)
                                ) {
                                    Text(if (autoColorContiguous) "Contig" else "Global", color = Color.White, fontSize = 10.sp)
                                }
                            }
                        }
                        EraserProMode.MAGIC -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MiddleBlueSlider(
                                    valueText = "${magicSize.roundToInt()}",
                                    label = "Magic Size",
                                    value = magicSize,
                                    range = 10f..500f,
                                    matBlue = matBlue,
                                    modifier = Modifier.weight(1f)
                                ) { magicSize = it }
                                MiddleBlueSlider(
                                    valueText = "$magicEdgeSmooth",
                                    label = "Edge Smooth",
                                    value = magicEdgeSmooth.toFloat(),
                                    range = 0f..5f,
                                    matBlue = matBlue,
                                    modifier = Modifier.weight(0.85f)
                                ) { magicEdgeSmooth = it.roundToInt().coerceIn(0, 5) }
                            }
                        }
                        EraserProMode.MANUAL -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MiddleBlueSlider(
                                    valueText = "${manualSize.roundToInt()}",
                                    label = "Size",
                                    value = manualSize,
                                    range = 5f..300f,
                                    matBlue = matBlue,
                                    modifier = Modifier.weight(1f)
                                ) { manualSize = it }
                                MiddleBlueSlider(
                                    valueText = "${manualSmooth.roundToInt()}%",
                                    label = "Smooth",
                                    value = manualSmooth,
                                    range = 0f..100f,
                                    matBlue = matBlue,
                                    modifier = Modifier.weight(1f)
                                ) { manualSmooth = it }
                                SoftBlurPreviewDot(smoothPercent = manualSmooth)
                            }
                        }
                        EraserProMode.REPAIR -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                MiddleBlueSlider(
                                    valueText = "${repairSize.roundToInt()}",
                                    label = "Size",
                                    value = repairSize,
                                    range = 5f..150f,
                                    matBlue = matBlue,
                                    modifier = Modifier.weight(1f)
                                ) { repairSize = it }
                                MiddleBlueSlider(
                                    valueText = "${repairSmooth.roundToInt()}%",
                                    label = "Smooth",
                                    value = repairSmooth,
                                    range = 0f..100f,
                                    matBlue = matBlue,
                                    modifier = Modifier.weight(1f)
                                ) { repairSmooth = it }
                                Column(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (repairEdgeLock) studioActive else Color(0xFF222222))
                                        .border(1.dp, if (repairEdgeLock) Color.White else Color(0xFF444444), RoundedCornerShape(4.dp))
                                        .clickable { repairEdgeLock = !repairEdgeLock }
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("Edge", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    Text(if (repairEdgeLock) "LOCK" else "FREE", color = if (repairEdgeLock) Color.White else Color(0xFF999999), fontSize = 8.5.sp)
                                }
                            }
                        }
                        EraserProMode.ZOOM -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MiddleBlueSlider(
                                    valueText = "$finalSmoothLevel",
                                    label = "Edge / Feather",
                                    value = finalSmoothLevel.toFloat(),
                                    range = 0f..5f,
                                    matBlue = matBlue,
                                    modifier = Modifier.weight(1f)
                                ) { lvl ->
                                    finalSmoothLevel = lvl.roundToInt().coerceIn(0, 5)
                                    if (finalSmoothLevel > 0) showSmoothFinishBar = true
                                }
                                Text("${(userZoom * 100f).roundToInt()}%", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF262626))
                                        .border(1.dp, Color(0xFF737373), RoundedCornerShape(4.dp))
                                        .clickable { userZoom = 1f; userPan = Offset.Zero }
                                        .padding(horizontal = 9.dp, vertical = 6.dp)
                                ) {
                                    Text("1x Fit", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Right: Undo & Redo with live step counters
                UndoRedoCounterPair(undoStack.size, redoStack.size, ::performUndo, ::performRedo)
            }
        }

        // 4. BOTTOM 8-TAB MODE BAR (AI-Auto | Lasso | Auto-Color | Select | Magic | Manual | Repair | Zoom)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .background(botBarBg)
        ) {
            val itemW = maxOf(48.dp, maxWidth / 8)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EraserProMode.entries.forEach { mode ->
                    val active = activeMode == mode
                    val hasSub = mode == EraserProMode.LASSO || mode == EraserProMode.SELECT
                    val mIcon = when (mode) {
                        EraserProMode.AI_AUTO -> ProStudioIcons.EraserAiSubject
                        EraserProMode.LASSO -> when (activeLassoTool) {
                            LassoSubTool.FREEHAND -> ProStudioIcons.LassoFreehand
                            LassoSubTool.POLYGONAL -> ProStudioIcons.LassoPolygonal
                            LassoSubTool.MAGNETIC -> ProStudioIcons.LassoMagnetic
                        }
                        EraserProMode.AUTO_COLOR -> ProStudioIcons.EraserDropper
                        EraserProMode.SELECT -> ProStudioIcons.EraserSelectBox
                        EraserProMode.MAGIC -> ProStudioIcons.EraserMagicWand
                        EraserProMode.MANUAL -> LumaLabIcons.ManualEraserBlock
                        EraserProMode.REPAIR -> LumaLabIcons.RepairBrush
                        EraserProMode.ZOOM -> LumaLabIcons.Zoom
                    }
                    Box(
                        modifier = Modifier
                            .width(itemW)
                            .fillMaxHeight()
                            .background(if (active) studioActive else botBarBg)
                            .border(
                                width = if (active) 1.dp else 0.dp,
                                color = if (active) studioActiveBorder else Color.Transparent
                            )
                            .clickable {
                                showSmoothFinishBar = false
                                if (activeMode == mode && hasSub) {
                                    showSubToolStrip = !showSubToolStrip
                                } else {
                                    activeMode = mode
                                    if (hasSub) showSubToolStrip = true
                                    if (mode == EraserProMode.AI_AUTO && undoStack.isEmpty()) {
                                        runAiAutoCut()
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        ) {
                            Icon(
                                imageVector = mIcon,
                                contentDescription = mode.label,
                                tint = if (active) Color.White else Color(0xFFD4D4D4),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = mode.label,
                                color = if (active) Color.White else Color(0xFFD4D4D4),
                                fontSize = 9.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                        if (hasSub) {
                            Text(
                                text = "▾",
                                color = if (active) Color.White else Color(0xFF999999),
                                fontSize = 8.sp,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 2.dp, end = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showStopConfirm) {
        BackConfirmAlertDialog(
            title = "Go Back?",
            message = "Are you sure you want to go back? Unsaved changes in this tool may be lost.",
            confirmLabel = "Go Back",
            cancelLabel = "Cancel",
            onDismissCancel = { showStopConfirm = false },
            onConfirmBack = {
                showStopConfirm = false
                onCancel()
            }
        )
    }
}

@Composable
private fun SoftBlurPreviewDot(smoothPercent: Float) {
    val safeFrac = (smoothPercent / 100f).coerceIn(0f, 1f)
    Canvas(modifier = Modifier.size(22.dp)) {
        val r = size.minDimension / 2f
        if (safeFrac <= 0.02f) {
            drawCircle(Color.White, radius = r * 0.85f)
        } else {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, Color.White.copy(alpha = 1f - safeFrac * 0.65f), Color.Transparent),
                    center = center,
                    radius = r
                ),
                radius = r
            )
        }
    }
}

@Composable
private fun MiddleBlueSlider(
    valueText: String,
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    matBlue: Color,
    modifier: Modifier = Modifier,
    onValueChange: (Float) -> Unit
) {
    val safeStart = if (range.start.isFinite()) range.start else 0f
    val safeEnd = if (range.endInclusive.isFinite() && range.endInclusive > safeStart) range.endInclusive else safeStart + 1f
    val safeRaw = if (value.isFinite()) value else safeStart
    val safeVal = safeRaw.coerceIn(safeStart, safeEnd)
    val step = if (safeEnd - safeStart <= 10f) 0.5f else 1f
    var showNumDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = valueText,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 14.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF1A1A1A))
                .border(0.8.dp, Color(0xFF3A3A3A), RoundedCornerShape(4.dp))
                .clickable { showNumDialog = true }
                .padding(horizontal = 6.dp, vertical = 1.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth().height(22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clickable {
                        val next = if (safeRaw !in safeStart..safeEnd) safeRaw - step else (safeVal - step).coerceIn(safeStart, safeEnd)
                        onValueChange(next)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("-", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = safeVal,
                onValueChange = onValueChange,
                valueRange = safeStart..safeEnd,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color(0xFFE5E5E5),
                    inactiveTrackColor = Color(0xFF262626)
                ),
                modifier = Modifier.weight(1f).height(20.dp)
            )
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clickable {
                        val next = if (safeRaw !in safeStart..safeEnd) safeRaw + step else (safeVal + step).coerceIn(safeStart, safeEnd)
                        onValueChange(next)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("+", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text(label, color = Color(0xFFBDBDBD), fontSize = 10.sp, maxLines = 1)
    }

    if (showNumDialog) {
        NumericValueInputDialog(
            title = label,
            initialValue = safeRaw,
            minValue = -1_000_000f,
            maxValue = 1_000_000f,
            onDismiss = { showNumDialog = false },
            onConfirm = { typed ->
                showNumDialog = false
                onValueChange(typed)
            }
        )
    }
}

@Composable
private fun UndoRedoCounterPair(
    undoCount: Int,
    redoCount: Int,
    onUndo: () -> Unit,
    onRedo: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(
            modifier = Modifier
                .width(34.dp)
                .alpha(if (undoCount > 0) 1f else 0.35f)
                .clickable(enabled = undoCount > 0, onClick = onUndo),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(LumaLabIcons.Undo, "Undo", tint = Color.White, modifier = Modifier.size(19.dp))
            Text("$undoCount", color = Color(0xFFE0E0E0), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Column(
            modifier = Modifier
                .width(34.dp)
                .alpha(if (redoCount > 0) 1f else 0.35f)
                .clickable(enabled = redoCount > 0, onClick = onRedo),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(LumaLabIcons.Redo, "Redo", tint = Color.White, modifier = Modifier.size(19.dp))
            Text("$redoCount", color = Color(0xFFE0E0E0), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SelectionActionBtn(
    label: String,
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (active) Color(0xFF262626) else Color(0xFF1A1A1A))
            .border(1.dp, if (active) Color(0xFF737373) else Color(0xFF3A3A3A), RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(14.dp))
        Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawEraserChecker(
    origin: Offset,
    w: Float,
    h: Float,
    step: Float,
    c1: Color,
    c2: Color
) {
    drawRect(c2, origin, Size(w, h))
    val cols = ceil(w / step).toInt().coerceAtLeast(1)
    val rows = ceil(h / step).toInt().coerceAtLeast(1)
    for (r in 0 until rows) {
        for (c in 0 until cols) {
            if ((r + c) % 2 == 0) {
                drawRect(c1, Offset(origin.x + c * step, origin.y + r * step), Size(step, step))
            }
        }
    }
}
