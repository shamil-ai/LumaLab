package org.lumalab.app.ui.components

import androidx.compose.foundation.systemGestureExclusion

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint as AndroidPaint
import android.graphics.PointF
import android.graphics.Shader
import androidx.activity.compose.BackHandler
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
import org.lumalab.app.engine.BitmapUtils
import org.lumalab.app.engine.BrushStampCache
import org.lumalab.app.engine.OpenCvEraseEngine
import org.lumalab.app.engine.MaskRenderer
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
    AUTO_COLOR("Auto-Color"),
    MAGIC("Magic"),
    MANUAL("Manual"),
    REPAIR("Repair"),
    ZOOM("Zoom")
}

private enum class EraserBgStyle(val label: String) {
    DARK_CHECK("Dark"),
    LIGHT_CHECK("Light"),
    BLACK("Black"),
    RED("Red"),
    WHITE("White"),
    GREEN("Green")
}

private enum class LassoShape {
    FREEHAND,
    POLYGON,
    SQUARE,
    CIRCLE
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

    // Up to 30 compressed alpha snapshots in memory (< 150 KB each)
    val undoStack = remember { mutableStateListOf<ByteArray>() }
    val redoStack = remember { mutableStateListOf<ByteArray>() }

    var activeMode by remember { mutableStateOf(EraserProMode.MANUAL) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var bgStyle by remember { mutableStateOf(EraserBgStyle.DARK_CHECK) }
    var showBgColorBar by remember { mutableStateOf(false) }

    // Controls matching Background Eraser exact defaults
    var cursorOffsetDp by remember { mutableFloatStateOf(65f) } // 0..140.dp
    val cursorOffsetPx = with(density) { cursorOffsetDp.dp.toPx() }
    var manualSize by remember { mutableFloatStateOf(24f) } // 5..100
    var manualSmooth by remember { mutableFloatStateOf(25f) } // 0..100 soft blur-fade
    var repairSize by remember { mutableFloatStateOf(50f) } // 5..100
    var repairSmooth by remember { mutableFloatStateOf(25f) } // 0..100 soft blur-fade
    var magicSize by remember { mutableFloatStateOf(50f) } // 10..100
    var autoColorThreshold by remember { mutableFloatStateOf(50f) } // 0..100
    var autoColorContiguous by remember { mutableStateOf(true) }
    var aiEdgeRefine by remember { mutableIntStateOf(2) } // 0..5
    var isProcessing by remember { mutableStateOf(false) }

    var showStopConfirm by remember { mutableStateOf(false) }
    var showEraserMaskMenu by remember { mutableStateOf(false) }
    var eraserMaskInvert by remember { mutableStateOf(false) }
    var showSmoothFinishBar by remember { mutableStateOf(false) }
    var finalSmoothLevel by remember { mutableIntStateOf(0) }
    var smoothPreviewBmp by remember { mutableStateOf<Bitmap?>(null) }

    // Selection Mode state
    var lassoShape by remember { mutableStateOf(LassoShape.FREEHAND) }
    var lassoPoints by remember { mutableStateOf<List<PointF>>(emptyList()) }
    var selRectLeft by remember { mutableFloatStateOf(w * 0.2f) }
    var selRectTop by remember { mutableFloatStateOf(h * 0.2f) }
    var selRectRight by remember { mutableFloatStateOf(w * 0.8f) }
    var selRectBottom by remember { mutableFloatStateOf(h * 0.8f) }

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
        if (undoStack.size >= 30) undoStack.removeAt(0)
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

    fun runAiAutoCut() {
        if (isProcessing) return
        scope.launch {
            isProcessing = true
            pushUndoSnapshot(alphaMask)
            val feather = (aiEdgeRefine.toFloat() * 0.9f).coerceIn(0f, 6f)
            val nextMask = if (org.lumalab.app.LumaLabApplication.isOpenCvReady) {
                val res = org.lumalab.app.engine.OfflineBgRemover.removeBackground(safeSource, feather)
                val outBmp = res.getOrNull()
                if (outBmp != null && !outBmp.isRecycled) {
                    val px = IntArray(w * h)
                    outBmp.getPixels(px, 0, w, 0, 0, w, h)
                    if (outBmp !== safeSource) outBmp.recycle()
                    ByteArray(w * h) { ((px[it] ushr 24) and 0xFF).toByte() }
                } else {
                    OpenCvEraseEngine.runOfflineAiAutoSegmentation(safeSource, (aiEdgeRefine / 5f) * 85f)
                }
            } else {
                OpenCvEraseEngine.runOfflineAiAutoSegmentation(safeSource, (aiEdgeRefine / 5f) * 85f)
            }
            syncWorkingBitmapFromMask(nextMask)
            isProcessing = false
        }
    }

    LaunchedEffect(showSmoothFinishBar, finalSmoothLevel, frameTick) {
        if (showSmoothFinishBar) {
            val bmp = withContext(Dispatchers.Default) {
                OpenCvEraseEngine.applyFinalSmoothEdges(originalPixels, alphaMask, w, h, finalSmoothLevel)
            }
            val old = smoothPreviewBmp
            smoothPreviewBmp = bmp
            if (old != null && old !== bmp && !old.isRecycled) old.recycle()
        } else {
            val old = smoothPreviewBmp
            smoothPreviewBmp = null
            if (old != null && !old.isRecycled) old.recycle()
        }
    }

    val curOrigin by rememberUpdatedState(imgOrigin)
    val curScale by rememberUpdatedState(totalScale)
    val curMode by rememberUpdatedState(activeMode)
    val curSelectionMode by rememberUpdatedState(isSelectionMode)
    val curOffsetPx by rememberUpdatedState(cursorOffsetPx)
    val curManualSize by rememberUpdatedState(manualSize)
    val curManualSmooth by rememberUpdatedState(manualSmooth)
    val curRepairSize by rememberUpdatedState(repairSize)
    val curRepairSmooth by rememberUpdatedState(repairSmooth)
    val curMagicSize by rememberUpdatedState(magicSize)
    val curAutoThresh by rememberUpdatedState(autoColorThreshold)
    val curAutoContig by rememberUpdatedState(autoColorContiguous)
    val curLassoShape by rememberUpdatedState(lassoShape)

    val matBlue = Color(0xFF2196F3)
    val topBarBg = Color(0xFF212121)
    val midStripBg = Color(0xFF303030)
    val botBarBg = Color(0xFF212121)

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
                        thumbColor = matBlue,
                        activeTrackColor = matBlue,
                        inactiveTrackColor = Color(0xFF616161)
                    ),
                    modifier = Modifier.fillMaxWidth().height(26.dp)
                )
                Text("Cursor Offset", color = Color(0xFFBDBDBD), fontSize = 11.sp, maxLines = 1)
            }

            // Lightroom 8-Mask Panel button (Select Subject, Sky, Gradients, Color/Lum/Depth)
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (showEraserMaskMenu) matBlue.copy(alpha = 0.25f) else Color.Transparent)
                    .border(1.dp, if (showEraserMaskMenu) matBlue else Color.Transparent, RoundedCornerShape(4.dp))
                    .clickable {
                        showSmoothFinishBar = false
                        showEraserMaskMenu = !showEraserMaskMenu
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    ProStudioIcons.MaskButtonIcon,
                    "Add New Mask",
                    tint = if (showEraserMaskMenu) matBlue else Color.White,
                    modifier = Modifier.size(21.dp)
                )
            }

            // Selection Mode dotted box toggle
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (isSelectionMode) matBlue.copy(alpha = 0.25f) else Color.Transparent)
                    .border(1.dp, if (isSelectionMode) matBlue else Color.Transparent, RoundedCornerShape(4.dp))
                    .clickable {
                        showSmoothFinishBar = false
                        isSelectionMode = !isSelectionMode
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    LumaLabIcons.SelectionDottedBox,
                    "Selection Mode",
                    tint = if (isSelectionMode) matBlue else Color.White,
                    modifier = Modifier.size(21.dp)
                )
            }

            // Done (✓) + label underneath
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (showSmoothFinishBar) matBlue else Color.Transparent)
                    .clickable {
                        finalSmoothLevel = 0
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

        // Optional PixelLab Selection Sub-Mode floating bar above canvas when Selection Mode active
        if (isSelectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF282828))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectionActionBtn("Lasso", LumaLabIcons.Lasso, lassoShape == LassoShape.FREEHAND) {
                    lassoShape = LassoShape.FREEHAND; lassoPoints = emptyList()
                }
                SelectionActionBtn("Polygon", LumaLabIcons.NodePoint, lassoShape == LassoShape.POLYGON) {
                    lassoShape = LassoShape.POLYGON; lassoPoints = emptyList()
                }
                SelectionActionBtn("Rect", LumaLabIcons.ShapeRect, lassoShape == LassoShape.SQUARE) {
                    lassoShape = LassoShape.SQUARE
                }
                SelectionActionBtn("Circle", LumaLabIcons.ShapeCircle, lassoShape == LassoShape.CIRCLE) {
                    lassoShape = LassoShape.CIRCLE
                }
                if ((lassoShape == LassoShape.FREEHAND || lassoShape == LassoShape.POLYGON) && lassoPoints.isNotEmpty()) {
                    SelectionActionBtn("Clear", LumaLabIcons.Close, false) {
                        lassoPoints = emptyList()
                    }
                }
                SelectionActionBtn("Erase In", LumaLabIcons.ManualEraserBlock, false) {
                    val path = buildNativeSelectionPath(lassoShape, lassoPoints, selRectLeft, selRectTop, selRectRight, selRectBottom)
                    if (path != null) {
                        pushUndoSnapshot(alphaMask)
                        val next = OpenCvEraseEngine.applySelectionEraseToMask(originalPixels, alphaMask, w, h, path, eraseInside = true)
                        syncWorkingBitmapFromMask(next)
                        lassoPoints = emptyList()
                    }
                }
                SelectionActionBtn("Erase Out", LumaLabIcons.InvertIcon, false) {
                    val path = buildNativeSelectionPath(lassoShape, lassoPoints, selRectLeft, selRectTop, selRectRight, selRectBottom)
                    if (path != null) {
                        pushUndoSnapshot(alphaMask)
                        val next = OpenCvEraseEngine.applySelectionEraseToMask(originalPixels, alphaMask, w, h, path, eraseInside = false)
                        syncWorkingBitmapFromMask(next)
                        lassoPoints = emptyList()
                    }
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
            val zoomOnly = !isSelectionMode && activeMode == EraserProMode.ZOOM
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
                .pointerInput(sourceBitmap, isSelectionMode, activeMode, lassoShape) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()

                        fun scrToBmp(pos: Offset): PointF {
                            val adjY = pos.y - curOffsetPx
                            return PointF(
                                ((pos.x - curOrigin.x) / curScale).coerceIn(0f, w - 1f),
                                ((adjY - curOrigin.y) / curScale).coerceIn(0f, h - 1f)
                            )
                        }

                        fun rawScrToBmp(pos: Offset): PointF = PointF(
                            ((pos.x - curOrigin.x) / curScale).coerceIn(0f, w - 1f),
                            ((pos.y - curOrigin.y) / curScale).coerceIn(0f, h - 1f)
                        )

                        if (curSelectionMode) {
                            val firstRaw = rawScrToBmp(down.position)
                            if (curLassoShape == LassoShape.FREEHAND) {
                                lassoPoints = listOf(firstRaw)
                                activeFingerScreen = down.position
                                activeCursorBmp = firstRaw
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!ch.pressed) { ch.consume(); break }
                                    if (ch.positionChanged()) {
                                        ch.consume()
                                        val pt = rawScrToBmp(ch.position)
                                        activeFingerScreen = ch.position
                                        activeCursorBmp = pt
                                        lassoPoints = lassoPoints + pt
                                    }
                                }
                                activeFingerScreen = null
                                activeCursorBmp = null
                            } else if (curLassoShape == LassoShape.POLYGON) {
                                val tol = 28f / curScale.coerceAtLeast(0.1f)
                                val hitIdx = lassoPoints.indexOfFirst { hypot(firstRaw.x - it.x, firstRaw.y - it.y) <= tol }
                                if (hitIdx >= 0) {
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!ch.pressed) { ch.consume(); break }
                                        if (ch.positionChanged()) {
                                            ch.consume()
                                            val next = lassoPoints.toMutableList()
                                            next[hitIdx] = rawScrToBmp(ch.position)
                                            lassoPoints = next
                                        }
                                    }
                                } else {
                                    lassoPoints = lassoPoints + firstRaw
                                }
                            } else {
                                val tol = 34f / curScale.coerceAtLeast(0.1f)
                                val hitTL = hypot(firstRaw.x - selRectLeft, firstRaw.y - selRectTop) <= tol
                                val hitTR = hypot(firstRaw.x - selRectRight, firstRaw.y - selRectTop) <= tol
                                val hitBL = hypot(firstRaw.x - selRectLeft, firstRaw.y - selRectBottom) <= tol
                                val hitBR = hypot(firstRaw.x - selRectRight, firstRaw.y - selRectBottom) <= tol
                                val hitInside = firstRaw.x in selRectLeft..selRectRight && firstRaw.y in selRectTop..selRectBottom
                                val startL = selRectLeft; val startT = selRectTop; val startR = selRectRight; val startB = selRectBottom
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!ch.pressed) { ch.consume(); break }
                                    if (ch.positionChanged()) {
                                        ch.consume()
                                        val cur = rawScrToBmp(ch.position)
                                        val dx = cur.x - firstRaw.x; val dy = cur.y - firstRaw.y
                                        when {
                                            hitTL -> { selRectLeft = (startL + dx).coerceIn(0f, selRectRight - 20f); selRectTop = (startT + dy).coerceIn(0f, selRectBottom - 20f) }
                                            hitTR -> { selRectRight = (startR + dx).coerceIn(selRectLeft + 20f, w.toFloat()); selRectTop = (startT + dy).coerceIn(0f, selRectBottom - 20f) }
                                            hitBL -> { selRectLeft = (startL + dx).coerceIn(0f, selRectRight - 20f); selRectBottom = (startB + dy).coerceIn(selRectTop + 20f, h.toFloat()) }
                                            hitBR -> { selRectRight = (startR + dx).coerceIn(selRectLeft + 20f, w.toFloat()); selRectBottom = (startB + dy).coerceIn(selRectTop + 20f, h.toFloat()) }
                                            hitInside -> {
                                                val rw = startR - startL; val rh = startB - startT
                                                val nl = (startL + dx).coerceIn(0f, w - rw)
                                                val nt = (startT + dy).coerceIn(0f, h - rh)
                                                selRectLeft = nl; selRectTop = nt; selRectRight = nl + rw; selRectBottom = nt + rh
                                            }
                                            else -> {
                                                selRectLeft = minOf(firstRaw.x, cur.x).coerceIn(0f, w - 10f)
                                                selRectTop = minOf(firstRaw.y, cur.y).coerceIn(0f, h - 10f)
                                                selRectRight = maxOf(firstRaw.x, cur.x).coerceIn(selRectLeft + 10f, w.toFloat())
                                                selRectBottom = maxOf(firstRaw.y, cur.y).coerceIn(selRectTop + 10f, h.toFloat())
                                            }
                                        }
                                    }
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
                                        syncWorkingBitmapFromMask(nextMask)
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
                                val feather = when (curMode) {
                                    EraserProMode.MANUAL -> curManualSmooth.coerceIn(0f, 98f) / 100f
                                    EraserProMode.REPAIR -> curRepairSmooth.coerceIn(0f, 98f) / 100f
                                    else -> 0.25f
                                }
                                val sampleCol = originalPixels[firstBmp.y.roundToInt().coerceIn(0, h - 1) * w + firstBmp.x.roundToInt().coerceIn(0, w - 1)]
                                val gradMap = sobelGrad

                                // Paint first point
                                if (curMode == EraserProMode.MAGIC && gradMap != null) {
                                    OpenCvEraseEngine.stampMagicBrush(workingBmp, originalPixels, gradMap, alphaMask, sampleCol, null, firstBmp, radiusPx, 58f)
                                } else {
                                    OpenCvEraseEngine.stampInterpolatedBrush(workingBmp, originalPixels, alphaMask, null, firstBmp, radiusPx, feather, isRestore, stampCache = stampCache)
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
                                            OpenCvEraseEngine.stampMagicBrush(workingBmp, originalPixels, gradMap, alphaMask, sampleCol, p1, pt, radiusPx, 58f)
                                        } else {
                                            OpenCvEraseEngine.stampInterpolatedBrush(
                                                workingBitmap = workingBmp,
                                                originalPixels = originalPixels,
                                                alphaMask = alphaMask,
                                                prevPt = p0,
                                                currPt = mid,
                                                brushRadiusPx = radiusPx,
                                                featherFrac = feather,
                                                isRestore = isRestore,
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
                            EraserProMode.AI_AUTO, EraserProMode.ZOOM -> {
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

                // Background preview style strictly clipped inside image bounds
                clipRect(
                    left = imgOrigin.x,
                    top = imgOrigin.y,
                    right = imgOrigin.x + imgW,
                    bottom = imgOrigin.y + imgH
                ) {
                    when (bgStyle) {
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

                // Selection Mode translucent pink overlay + resize handles
                if (isSelectionMode && !showSmoothFinishBar) {
                    when (lassoShape) {
                        LassoShape.FREEHAND -> if (lassoPoints.size >= 2) {
                            val lp = Path().apply {
                                moveTo(imgOrigin.x + lassoPoints[0].x * totalScale, imgOrigin.y + lassoPoints[0].y * totalScale)
                                for (i in 1 until lassoPoints.size) {
                                    lineTo(imgOrigin.x + lassoPoints[i].x * totalScale, imgOrigin.y + lassoPoints[i].y * totalScale)
                                }
                                close()
                            }
                            drawPath(lp, Color(0x4DFF4081))
                            drawPath(lp, Color(0xFFFF4081), style = Stroke(2.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))))
                        }
                        LassoShape.POLYGON -> if (lassoPoints.isNotEmpty()) {
                            if (lassoPoints.size >= 2) {
                                val lp = Path().apply {
                                    moveTo(imgOrigin.x + lassoPoints[0].x * totalScale, imgOrigin.y + lassoPoints[0].y * totalScale)
                                    for (i in 1 until lassoPoints.size) {
                                        lineTo(imgOrigin.x + lassoPoints[i].x * totalScale, imgOrigin.y + lassoPoints[i].y * totalScale)
                                    }
                                    if (lassoPoints.size >= 3) close()
                                }
                                if (lassoPoints.size >= 3) drawPath(lp, Color(0x4DFF4081))
                                drawPath(lp, Color(0xFFFF4081), style = Stroke(2.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))))
                            }
                            val vr = 5.5.dp.toPx()
                            lassoPoints.forEachIndexed { idx, pt ->
                                val sp = Offset(imgOrigin.x + pt.x * totalScale, imgOrigin.y + pt.y * totalScale)
                                drawCircle(Color.White, radius = vr, center = sp)
                                drawCircle(if (idx == 0) matBlue else Color(0xFFFF4081), radius = vr, center = sp, style = Stroke(2.dp.toPx()))
                            }
                        }
                        LassoShape.SQUARE, LassoShape.CIRCLE -> {
                            val l = imgOrigin.x + selRectLeft * totalScale
                            val t = imgOrigin.y + selRectTop * totalScale
                            val r = imgOrigin.x + selRectRight * totalScale
                            val b = imgOrigin.y + selRectBottom * totalScale
                            val p = Path().apply {
                                if (lassoShape == LassoShape.SQUARE) addRect(Rect(l, t, r, b))
                                else addOval(Rect(l, t, r, b))
                            }
                            drawPath(p, Color(0x4DFF4081))
                            drawPath(p, Color(0xFFFF4081), style = Stroke(2.dp.toPx()))
                            val hr = 6.dp.toPx()
                            listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b)).forEach { pt ->
                                drawCircle(Color.White, radius = hr, center = pt)
                                drawCircle(Color(0xFFFF4081), radius = hr, center = pt, style = Stroke(2.dp.toPx()))
                            }
                        }
                    }
                }

                // Dual-Reticle Offset Cursor + 2x Real-Time Loupe Magnifier
                val cur = activeCursorBmp
                val fingerScr = activeFingerScreen
                if (cur != null && fingerScr != null && !showSmoothFinishBar) {
                    val targetScr = Offset(imgOrigin.x + cur.x * totalScale, imgOrigin.y + cur.y * totalScale)

                    // Blue finger anchor indicator (circle + thin crosshair ticks + center dot)
                    if (cursorOffsetPx > 6f) {
                        val anchorR = 9.dp.toPx()
                        val tick = 4.dp.toPx()
                        drawCircle(matBlue, radius = anchorR, center = fingerScr, style = Stroke(1.8.dp.toPx()))
                        drawCircle(matBlue, radius = 2.5.dp.toPx(), center = fingerScr)
                        drawLine(matBlue, Offset(fingerScr.x - anchorR - tick, fingerScr.y), Offset(fingerScr.x - anchorR + 2f, fingerScr.y), 1.4.dp.toPx())
                        drawLine(matBlue, Offset(fingerScr.x + anchorR - 2f, fingerScr.y), Offset(fingerScr.x + anchorR + tick, fingerScr.y), 1.4.dp.toPx())
                        drawLine(matBlue, Offset(fingerScr.x, fingerScr.y - anchorR - tick), Offset(fingerScr.x, fingerScr.y - anchorR + 2f), 1.4.dp.toPx())
                        drawLine(matBlue, Offset(fingerScr.x, fingerScr.y + anchorR - 2f), Offset(fingerScr.x, fingerScr.y + anchorR + tick), 1.4.dp.toPx())
                    }

                    // Active target reticle (red for Auto-Color/Magic/Manual, blue/violet for Repair)
                    val reticleColor = if (activeMode == EraserProMode.REPAIR) Color(0xFF7C4DFF) else Color(0xFFEF4444)
                    val brushScreenR = when (activeMode) {
                        EraserProMode.AUTO_COLOR -> 16.dp.toPx()
                        EraserProMode.MANUAL -> (manualSize / 2f * totalScale).coerceAtLeast(6f)
                        EraserProMode.REPAIR -> (repairSize / 2f * totalScale).coerceAtLeast(6f)
                        EraserProMode.MAGIC -> (magicSize / 2f * totalScale).coerceAtLeast(6f)
                        else -> 12.dp.toPx()
                    }
                    drawCircle(reticleColor, radius = brushScreenR, center = targetScr, style = Stroke(2.dp.toPx()))
                    if (activeMode == EraserProMode.AUTO_COLOR) {
                        val cross = brushScreenR + 5.dp.toPx()
                        drawLine(reticleColor, Offset(targetScr.x - cross, targetScr.y), Offset(targetScr.x + cross, targetScr.y), 1.6.dp.toPx())
                        drawLine(reticleColor, Offset(targetScr.x, targetScr.y - cross), Offset(targetScr.x, targetScr.y + cross), 1.6.dp.toPx())
                    }
                    drawCircle(reticleColor, radius = 2.5.dp.toPx(), center = targetScr)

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
                        drawCircle(reticleColor, radius = 3.5.dp.toPx(), center = loupeCenter, style = Stroke(1.6.dp.toPx()))
                    }
                    drawCircle(matBlue, radius = loupeRadius, center = loupeCenter, style = Stroke(2.2.dp.toPx()))
                }
            }

            if (isProcessing) {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color(0x66000000)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = matBlue)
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
                            .background(if (active) Color(0xFF162B4D) else Color(0xFF2B2B30))
                            .border(1.dp, if (active) matBlue else Color(0xFF444444), RoundedCornerShape(6.dp))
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
                    .height(68.dp)
                    .background(Color(0xFF212121))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Smooth Edges", color = Color(0xFFBDBDBD), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (0..5).forEach { lvl ->
                            val sel = finalSmoothLevel == lvl
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (sel) matBlue else Color(0xFF333333))
                                    .clickable { finalSmoothLevel = lvl },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("$lvl", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF3A3A3A))
                        .clickable { showSmoothFinishBar = false }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(LumaLabIcons.Close, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text("Back", color = Color.White, fontSize = 12.sp)
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(matBlue)
                        .clickable {
                            val finalOut = smoothPreviewBmp?.let {
                                if (!it.isRecycled) it.copy(Bitmap.Config.ARGB_8888, true) else null
                            } ?: OpenCvEraseEngine.applyFinalSmoothEdges(originalPixels, alphaMask, w, h, finalSmoothLevel)
                            onDone(finalOut)
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(LumaLabIcons.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text("Save", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                // Left: BgColor swatch (tap to open Black/Dark/Light/Red/Green/White bar)
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (showBgColorBar) Color(0xFF162B4D) else Color.Transparent)
                        .clickable { showBgColorBar = !showBgColorBar }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Canvas(
                        modifier = Modifier
                            .size(26.dp)
                            .border(1.dp, if (showBgColorBar) matBlue else Color(0xFF757575))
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
                    Text(bgStyle.label, color = Color.White, fontSize = 10.sp, maxLines = 1)
                }

                // Quick Smooth Edge (0..5) toggle pill for manual contour smoothing
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (finalSmoothLevel > 0) Color(0xFF162B4D) else Color(0xFF262626))
                        .border(1.dp, if (finalSmoothLevel > 0) matBlue else Color(0xFF444444), RoundedCornerShape(4.dp))
                        .clickable { showSmoothFinishBar = true }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("$finalSmoothLevel", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Edge", color = Color(0xFFBDBDBD), fontSize = 9.sp)
                }

                // Center: Dynamic Mode Slider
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
                                        .background(matBlue)
                                        .clickable(enabled = !isProcessing) { runAiAutoCut() }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(LumaLabIcons.AiAutoBrackets, null, tint = Color.White, modifier = Modifier.size(15.dp))
                                    Text("Auto Cut", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                MiddleBlueSlider(
                                    valueText = "$aiEdgeRefine",
                                    label = "Edge Refine",
                                    value = aiEdgeRefine.toFloat(),
                                    range = 0f..5f,
                                    matBlue = matBlue,
                                    modifier = Modifier.weight(1f)
                                ) { aiEdgeRefine = it.roundToInt().coerceIn(0, 5) }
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
                                    label = "Threshold of Similar Color",
                                    value = autoColorThreshold,
                                    range = 0f..100f,
                                    matBlue = matBlue,
                                    modifier = Modifier.weight(1f)
                                ) { autoColorThreshold = it }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (autoColorContiguous) matBlue else Color(0xFF424242))
                                        .clickable { autoColorContiguous = !autoColorContiguous }
                                        .padding(horizontal = 7.dp, vertical = 5.dp)
                                ) {
                                    Text(if (autoColorContiguous) "Contig" else "Global", color = Color.White, fontSize = 10.sp)
                                }
                            }
                        }
                        EraserProMode.MAGIC -> {
                            MiddleBlueSlider(
                                valueText = "${magicSize.roundToInt()}",
                                label = "Magic Size",
                                value = magicSize,
                                range = 10f..1000f,
                                matBlue = matBlue,
                                modifier = Modifier.fillMaxWidth()
                            ) { magicSize = it }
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
                                    valueText = "${manualSmooth.roundToInt()}",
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
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MiddleBlueSlider(
                                    valueText = "${repairSize.roundToInt()}",
                                    label = "Size",
                                    value = repairSize,
                                    range = 5f..100f,
                                    matBlue = matBlue,
                                    modifier = Modifier.weight(1f)
                                ) { repairSize = it }
                                MiddleBlueSlider(
                                    valueText = "${repairSmooth.roundToInt()}",
                                    label = "Smooth",
                                    value = repairSmooth,
                                    range = 0f..100f,
                                    matBlue = matBlue,
                                    modifier = Modifier.weight(1f)
                                ) { repairSmooth = it }
                                SoftBlurPreviewDot(smoothPercent = repairSmooth)
                            }
                        }
                        EraserProMode.ZOOM -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${(userZoom * 100f).roundToInt()}%", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF424242))
                                        .clickable { userZoom = 1f; userPan = Offset.Zero }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text("Reset Zoom", color = matBlue, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Right: Undo & Redo with live step counters
                UndoRedoCounterPair(undoStack.size, redoStack.size, ::performUndo, ::performRedo)
            }
        }

        // 4. BOTTOM 6-TAB MODE BAR (60.dp, #212121, solid Material Blue #2196F3 active block)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .background(botBarBg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EraserProMode.entries.forEach { mode ->
                val active = !isSelectionMode && activeMode == mode
                val mIcon = when (mode) {
                    EraserProMode.AI_AUTO -> LumaLabIcons.AiAutoBrackets
                    EraserProMode.AUTO_COLOR -> LumaLabIcons.AutoColorStar
                    EraserProMode.MAGIC -> LumaLabIcons.MagicCircleStar
                    EraserProMode.MANUAL -> LumaLabIcons.ManualEraserBlock
                    EraserProMode.REPAIR -> LumaLabIcons.RepairBrush
                    EraserProMode.ZOOM -> LumaLabIcons.Zoom
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(if (active) matBlue else botBarBg)
                        .clickable {
                            showSmoothFinishBar = false
                            isSelectionMode = false
                            activeMode = mode
                            if (mode == EraserProMode.AI_AUTO && undoStack.isEmpty()) {
                                runAiAutoCut()
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = mIcon,
                        contentDescription = mode.label,
                        tint = if (active) Color.White else Color(0xFFE0E0E0),
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = mode.label,
                        color = if (active) Color.White else Color(0xFFE0E0E0),
                        fontSize = 10.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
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
                    thumbColor = matBlue,
                    activeTrackColor = matBlue,
                    inactiveTrackColor = Color(0xFF616161)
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
            .background(if (active) Color(0xFF2196F3) else Color(0xFF222222))
            .border(1.dp, if (active) Color(0xFF64B5F6) else Color(0xFF444444), RoundedCornerShape(5.dp))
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

private fun buildNativeSelectionPath(
    shape: LassoShape,
    pts: List<PointF>,
    l: Float,
    t: Float,
    r: Float,
    b: Float
): android.graphics.Path? {
    val p = android.graphics.Path()
    return when (shape) {
        LassoShape.FREEHAND, LassoShape.POLYGON -> {
            if (pts.size < 3) return null
            p.moveTo(pts[0].x, pts[0].y)
            for (i in 1 until pts.size) p.lineTo(pts[i].x, pts[i].y)
            p.close()
            p
        }
        LassoShape.SQUARE -> {
            p.addRect(minOf(l, r), minOf(t, b), maxOf(l, r), maxOf(t, b), android.graphics.Path.Direction.CW)
            p
        }
        LassoShape.CIRCLE -> {
            p.addOval(android.graphics.RectF(minOf(l, r), minOf(t, b), maxOf(l, r), maxOf(t, b)), android.graphics.Path.Direction.CW)
            p
        }
    }
}
