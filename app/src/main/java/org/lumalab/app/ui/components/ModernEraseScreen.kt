package org.lumalab.app.ui.components

import androidx.activity.compose.BackHandler

import androidx.compose.foundation.systemGestureExclusion

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.lumalab.app.R
import org.lumalab.app.engine.BestQualityEngineSelector
import org.lumalab.app.engine.OpenCvEraseEngine
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.icons.ProStudioIcons
import org.lumalab.app.ui.icons.PixelLabIcon
import org.lumalab.app.ui.theme.LumaColors
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt

private enum class PatchToolMode(val label: String, val fullName: String) {
    SPOT_HEAL("Spot Heal", "Spot Healing Brush Tool"),
    HEAL_BRUSH("Heal Brush", "Healing Brush Tool"),
    PATCH("Patch", "Patch Tool"),
    CONTENT_MOVE("Move", "Content-Aware Move Tool"),
    RED_EYE("Red Eye", "Red Eye Tool")
}

private data class PatchPin(
    val id: Int,
    val target: PointF,
    val source: PointF?,
    val mode: PatchToolMode
)

/**
 * Full Photoshop-Style Patch Suite (replaces Modern Erase):
 * 1. Spot Healing Brush Tool
 * 2. Healing Brush Tool (draggable source crosshair + seamless clone)
 * 3. Patch Tool (freehand lasso + drag to donor region, Source/Destination mode)
 * 4. Content-Aware Move Tool (lasso object + drag to new location, auto-fills hole)
 * 5. Red Eye Tool (neutralizes flash red-eye while keeping catchlights)
 */
@Composable
fun ModernEraseScreen(
    sourceBitmap: Bitmap,
    onDone: (Bitmap) -> Unit,
    onCancel: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val originalBmp = remember(sourceBitmap) { sourceBitmap.copy(Bitmap.Config.ARGB_8888, false) }
    var workingBmp by remember(sourceBitmap) { mutableStateOf(sourceBitmap.copy(Bitmap.Config.ARGB_8888, true)) }

    val undoStack = remember { mutableStateListOf<Bitmap>() }
    val redoStack = remember { mutableStateListOf<Bitmap>() }
    val pins = remember { mutableStateListOf<PatchPin>() }

    var activeMode by remember { mutableStateOf(PatchToolMode.SPOT_HEAL) }
    var patchDestinationMode by remember { mutableStateOf(false) }
    var brushSizePx by remember { mutableFloatStateOf(38f) }
    var showExitConfirm by remember { mutableStateOf(false) }
    BackHandler(enabled = true) {
        showExitConfirm = true
    }
    var featherFrac by remember { mutableFloatStateOf(0.35f) }
    var opacityFrac by remember { mutableFloatStateOf(1.0f) }

    var showPins by remember { mutableStateOf(true) }
    var holdingBefore by remember { mutableStateOf(false) }
    var isZoomMode by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }
    var activeEngineLabel by remember { mutableStateOf("Smart Patch") }
    val eraseCtx = androidx.compose.ui.platform.LocalContext.current

    var sourcePatchPt by remember(sourceBitmap) {
        mutableStateOf(PointF(sourceBitmap.width * 0.28f, sourceBitmap.height * 0.28f))
    }
    var lastTargetPt by remember(sourceBitmap) {
        mutableStateOf(PointF(sourceBitmap.width * 0.55f, sourceBitmap.height * 0.55f))
    }
    var hasDrawnHeal by remember { mutableStateOf(false) }

    // Lasso state for Patch Tool & Content-Aware Move Tool
    var lassoLoop by remember { mutableStateOf<List<PointF>>(emptyList()) }
    var lassoDragOffset by remember { mutableStateOf(PointF(0f, 0f)) }

    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var userZoom by remember { mutableFloatStateOf(1f) }
    var userPan by remember { mutableStateOf(Offset.Zero) }
    var activeStrokePreview by remember { mutableStateOf<List<PointF>>(emptyList()) }

    val baseScale = remember(viewSize, workingBmp.width, workingBmp.height) {
        if (viewSize.width <= 0 || viewSize.height <= 0) 1f
        else minOf(
            (viewSize.width * 0.94f) / workingBmp.width.toFloat(),
            (viewSize.height * 0.94f) / workingBmp.height.toFloat()
        )
    }
    val totalScale = baseScale * userZoom
    val imgW = workingBmp.width * totalScale
    val imgH = workingBmp.height * totalScale
    val imgOrigin = Offset(
        (viewSize.width - imgW) / 2f + userPan.x,
        (viewSize.height - imgH) / 2f + userPan.y
    )

    fun pushUndo(prev: Bitmap) {
        if (undoStack.size >= 18) undoStack.removeAt(0)
        undoStack.add(prev)
        redoStack.clear()
    }

    val curOrigin by rememberUpdatedState(imgOrigin)
    val curScale by rememberUpdatedState(totalScale)
    val curMode by rememberUpdatedState(activeMode)
    val curBrushSize by rememberUpdatedState(brushSizePx)
    val curFeather by rememberUpdatedState(featherFrac)
    val curOpacity by rememberUpdatedState(opacityFrac)
    val curPatchDest by rememberUpdatedState(patchDestinationMode)

    val lrPanelBg = Color(0xFF161616)
    val lrBottomBg = Color(0xFF121212)
    val lrBlue = Color(0xFF262626)
    val lrActiveTile = Color(0xFF3A3A3A)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(bottom = 4.dp)
    ) {
        // TOP BAR (pinned above canvas with zIndex so zoom/pan never covers it)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .zIndex(10f)
                .background(Color(0xFF0E0E10))
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clickable(enabled = undoStack.isNotEmpty()) {
                            val prev = undoStack.removeAt(undoStack.lastIndex)
                            redoStack.add(workingBmp)
                            workingBmp = prev
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(LumaLabIcons.Undo, "Undo", tint = if (undoStack.isNotEmpty()) Color.White else Color(0xFF555555), modifier = Modifier.size(19.dp))
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clickable(enabled = redoStack.isNotEmpty()) {
                            val next = redoStack.removeAt(redoStack.lastIndex)
                            undoStack.add(workingBmp)
                            workingBmp = next
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(LumaLabIcons.Redo, "Redo", tint = if (redoStack.isNotEmpty()) Color.White else Color(0xFF555555), modifier = Modifier.size(19.dp))
                }
                Box(
                    modifier = Modifier.size(30.dp).clickable { showPins = !showPins },
                    contentAlignment = Alignment.Center
                ) {
                    PixelLabIcon(
                        resId = if (showPins) R.drawable.pl_visible_24 else R.drawable.pl_layers_hide,
                        contentDescription = "Show/Hide Pins",
                        tint = if (showPins) lrBlue else Color(0xFF777777),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Box(
                    modifier = Modifier.size(30.dp).clickable { isZoomMode = !isZoomMode },
                    contentAlignment = Alignment.Center
                ) {
                    PixelLabIcon(R.drawable.pl_action_zoom, "Zoom", tint = if (isZoomMode) lrBlue else Color.White, modifier = Modifier.size(18.dp))
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = activeEngineLabel,
                    color = Color(0xFFD1D5DB),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF1D1D1D))
                        .border(0.5.dp, Color(0xFF3A3A3A), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (holdingBefore) lrBlue else Color(0xFF262626))
                        .systemGestureExclusion()
                .pointerInput(Unit) {
                            detectTapGestures(onPress = {
                                holdingBefore = true
                                tryAwaitRelease()
                                holdingBefore = false
                            })
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(LumaLabIcons.SwapHoriz, null, tint = Color.White, modifier = Modifier.size(13.dp))
                    Text(if (holdingBefore) "Before" else "Hold B/A", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
                Row(
                    modifier = Modifier
                        .clickable {
                            pushUndo(workingBmp)
                            workingBmp = originalBmp.copy(Bitmap.Config.ARGB_8888, true)
                            pins.clear()
                            lassoLoop = emptyList()
                            lassoDragOffset = PointF(0f, 0f)
                            hasDrawnHeal = false
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PixelLabIcon(R.drawable.pl_reset_24, "Reset", Color(0xFFD6D6D6), Modifier.size(14.dp))
                    Text("Reset", color = Color(0xFFD6D6D6), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // MAIN CANVAS
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .background(Color.Black)
                .onSizeChanged { viewSize = it }
        ) {
            val gestureMod = if (isZoomMode) {
                Modifier.systemGestureExclusion()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextZ = (userZoom * zoom).coerceIn(1.0f, 5f)
                        if (nextZ <= 1.005f) {
                            userZoom = 1.0f
                            userPan = Offset.Zero
                        } else {
                            userZoom = nextZ
                            userPan += pan
                        }
                    }
                }
            } else {
                Modifier.pointerInput(workingBmp) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()

                        fun scrToBmp(pos: Offset): PointF = PointF(
                            ((pos.x - curOrigin.x) / curScale).coerceIn(0f, workingBmp.width - 1f),
                            ((pos.y - curOrigin.y) / curScale).coerceIn(0f, workingBmp.height - 1f)
                        )

                        val firstPt = scrToBmp(down.position)

                        // PATCH or CONTENT_MOVE: Step 1 draw lasso, Step 2 drag lasso to donor/destination
                        if (curMode == PatchToolMode.PATCH || curMode == PatchToolMode.CONTENT_MOVE) {
                            val existing = lassoLoop
                            val draggingExistingLoop = existing.size >= 3 && run {
                                val minX = existing.minOf { it.x }; val maxX = existing.maxOf { it.x }
                                val minY = existing.minOf { it.y }; val maxY = existing.maxOf { it.y }
                                firstPt.x in (minX - 24f)..(maxX + 24f) && firstPt.y in (minY - 24f)..(maxY + 24f)
                            }
                            if (draggingExistingLoop) {
                                lassoDragOffset = PointF(0f, 0f)
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!ch.pressed) { ch.consume(); break }
                                    if (ch.positionChanged()) {
                                        ch.consume()
                                        val cur = scrToBmp(ch.position)
                                        lassoDragOffset = PointF(cur.x - firstPt.x, cur.y - firstPt.y)
                                    }
                                }
                                val offX = lassoDragOffset.x
                                val offY = lassoDragOffset.y
                                lassoDragOffset = PointF(0f, 0f)
                                if (hypot(offX, offY) > 6f) {
                                    val loopSnap = existing.toList()
                                    lassoLoop = emptyList()
                                    scope.launch {
                                        isProcessing = true
                                        pushUndo(workingBmp)
                                        workingBmp = if (curMode == PatchToolMode.PATCH) {
                                            OpenCvEraseEngine.applyPatchTool(
                                                workingBitmap = workingBmp,
                                                lassoPoints = loopSnap,
                                                offsetX = offX,
                                                offsetY = offY,
                                                isDestinationMode = curPatchDest,
                                                featherFraction = curFeather,
                                                opacity = curOpacity
                                            )
                                        } else {
                                            OpenCvEraseEngine.applyContentAwareMove(
                                                workingBitmap = workingBmp,
                                                lassoPoints = loopSnap,
                                                offsetX = offX,
                                                offsetY = offY,
                                                featherFraction = curFeather
                                            )
                                        }
                                        isProcessing = false
                                    }
                                }
                            } else {
                                var pts = listOf(firstPt)
                                lassoLoop = pts
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!ch.pressed) { ch.consume(); break }
                                    if (ch.positionChanged()) {
                                        ch.consume()
                                        val pt = scrToBmp(ch.position)
                                        if (hypot(pt.x - pts.last().x, pt.y - pts.last().y) > 4f) {
                                            pts = pts + pt
                                            lassoLoop = pts
                                        }
                                    }
                                }
                                if (pts.size < 3) lassoLoop = emptyList()
                            }
                            return@awaitEachGesture
                        }

                        var draggingSourceRing = false
                        if (curMode == PatchToolMode.HEAL_BRUSH) {
                            val srcScr = Offset(
                                curOrigin.x + sourcePatchPt.x * curScale,
                                curOrigin.y + sourcePatchPt.y * curScale
                            )
                            if (hypot(down.position.x - srcScr.x, down.position.y - srcScr.y) <= 68f) {
                                draggingSourceRing = true
                            }
                        }

                        if (draggingSourceRing) {
                            sourcePatchPt = firstPt
                        } else {
                            if (curMode == PatchToolMode.HEAL_BRUSH && !hasDrawnHeal) {
                                val offsetX = if (firstPt.x > workingBmp.width * 0.5f) -curBrushSize * 2.2f else curBrushSize * 2.2f
                                sourcePatchPt = PointF(
                                    (firstPt.x + offsetX).coerceIn(24f, workingBmp.width - 24f),
                                    firstPt.y.coerceIn(24f, workingBmp.height - 24f)
                                )
                            }
                            activeStrokePreview = listOf(firstPt)
                        }

                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) { ch.consume(); break }
                            if (ch.positionChanged()) {
                                ch.consume()
                                val pt = scrToBmp(ch.position)
                                if (draggingSourceRing) sourcePatchPt = pt
                                else activeStrokePreview = activeStrokePreview + pt
                            }
                        }

                        if (draggingSourceRing) {
                            if (curMode == PatchToolMode.HEAL_BRUSH && hasDrawnHeal) {
                                val baseBeforeLast = undoStack.lastOrNull() ?: workingBmp
                                scope.launch {
                                    isProcessing = true
                                    workingBmp = OpenCvEraseEngine.applyAiHeal(baseBeforeLast, sourcePatchPt, lastTargetPt, curBrushSize)
                                    isProcessing = false
                                }
                            }
                            return@awaitEachGesture
                        }

                        val stroke = activeStrokePreview
                        activeStrokePreview = emptyList()
                        if (stroke.isEmpty()) return@awaitEachGesture

                        when (curMode) {
                            PatchToolMode.SPOT_HEAL -> {
                                val centerPt = stroke[stroke.size / 2]
                                scope.launch {
                                    isProcessing = true
                                    pushUndo(workingBmp)
                                    val res = BestQualityEngineSelector.runPatchEraseBestQuality(
                                        context = eraseCtx,
                                        workingBitmap = workingBmp,
                                        maskPoints = stroke,
                                        brushRadiusPx = curBrushSize,
                                        featherFraction = curFeather,
                                        opacity = curOpacity
                                    )
                                    workingBmp = res.bitmap
                                    activeEngineLabel = res.engineLabel
                                    pins.add(PatchPin(pins.size + 1, centerPt, null, PatchToolMode.SPOT_HEAL))
                                    isProcessing = false
                                }
                            }
                            PatchToolMode.HEAL_BRUSH -> {
                                val target = stroke.last()
                                lastTargetPt = target
                                hasDrawnHeal = true
                                scope.launch {
                                    isProcessing = true
                                    pushUndo(workingBmp)
                                    workingBmp = OpenCvEraseEngine.applyAiHeal(workingBmp, sourcePatchPt, target, curBrushSize)
                                    pins.add(PatchPin(pins.size + 1, target, PointF(sourcePatchPt.x, sourcePatchPt.y), PatchToolMode.HEAL_BRUSH))
                                    isProcessing = false
                                }
                            }
                            PatchToolMode.RED_EYE -> {
                                scope.launch {
                                    isProcessing = true
                                    pushUndo(workingBmp)
                                    workingBmp = OpenCvEraseEngine.applyRedEyeRemoval(workingBmp, stroke, curBrushSize)
                                    isProcessing = false
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }

            val displayBmp = if (holdingBefore) originalBmp else workingBmp
            Canvas(modifier = Modifier.fillMaxSize().then(gestureMod)) {
                val step = 22f
                val cols = ceil(imgW / step).toInt().coerceAtLeast(1)
                val rows = ceil(imgH / step).toInt().coerceAtLeast(1)
                drawRect(LumaColors.CheckerDark, imgOrigin, Size(imgW, imgH))
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        if ((r + c) % 2 == 0) {
                            val x0 = imgOrigin.x + c * step
                            val y0 = imgOrigin.y + r * step
                            val w = minOf(step, imgOrigin.x + imgW - x0)
                            val h = minOf(step, imgOrigin.y + imgH - y0)
                            if (w > 0f && h > 0f) drawRect(LumaColors.CheckerLight, Offset(x0, y0), Size(w, h))
                        }
                    }
                }

                drawImage(
                    image = displayBmp.asImageBitmap(),
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(displayBmp.width, displayBmp.height),
                    dstOffset = IntOffset(imgOrigin.x.roundToInt(), imgOrigin.y.roundToInt()),
                    dstSize = IntSize(imgW.roundToInt().coerceAtLeast(1), imgH.roundToInt().coerceAtLeast(1))
                )

                if (activeStrokePreview.isNotEmpty()) {
                    val p = Path()
                    var prevPt = Offset(imgOrigin.x + activeStrokePreview[0].x * totalScale, imgOrigin.y + activeStrokePreview[0].y * totalScale)
                    p.moveTo(prevPt.x, prevPt.y)
                    for (i in 1 until activeStrokePreview.size) {
                        val pt = Offset(imgOrigin.x + activeStrokePreview[i].x * totalScale, imgOrigin.y + activeStrokePreview[i].y * totalScale)
                        p.quadraticTo(prevPt.x, prevPt.y, (prevPt.x + pt.x) * 0.5f, (prevPt.y + pt.y) * 0.5f)
                        prevPt = pt
                    }
                    if (activeStrokePreview.size == 1) {
                        drawCircle(
                            color = if (activeMode == PatchToolMode.RED_EYE) Color(0x88FFFFFF) else Color(0x99EF4444),
                            radius = brushSizePx * totalScale,
                            center = prevPt
                        )
                    } else {
                        p.lineTo(prevPt.x, prevPt.y)
                        val col = if (activeMode == PatchToolMode.RED_EYE) Color(0x88FFFFFF) else Color(0x99EF4444)
                        drawPath(
                            path = p,
                            color = col,
                            style = Stroke(width = brushSizePx * 2f * totalScale, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }

                if (lassoLoop.size >= 2) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                    val origPath = Path().apply {
                        moveTo(imgOrigin.x + lassoLoop[0].x * totalScale, imgOrigin.y + lassoLoop[0].y * totalScale)
                        for (i in 1 until lassoLoop.size) lineTo(imgOrigin.x + lassoLoop[i].x * totalScale, imgOrigin.y + lassoLoop[i].y * totalScale)
                        if (lassoLoop.size >= 3) close()
                    }
                    drawPath(origPath, Color(0x33FFFFFF))
                    drawPath(origPath, Color.White, style = Stroke(2.dp.toPx(), pathEffect = dash))

                    if (hypot(lassoDragOffset.x, lassoDragOffset.y) > 2f) {
                        val dragPath = Path().apply {
                            moveTo(imgOrigin.x + (lassoLoop[0].x + lassoDragOffset.x) * totalScale, imgOrigin.y + (lassoLoop[0].y + lassoDragOffset.y) * totalScale)
                            for (i in 1 until lassoLoop.size) {
                                lineTo(imgOrigin.x + (lassoLoop[i].x + lassoDragOffset.x) * totalScale, imgOrigin.y + (lassoLoop[i].y + lassoDragOffset.y) * totalScale)
                            }
                            close()
                        }
                        drawPath(dragPath, Color(0x44FFFFFF))
                        drawPath(dragPath, Color.White, style = Stroke(2.2.dp.toPx(), pathEffect = dash))
                    }
                }

                if (showPins && activeMode == PatchToolMode.HEAL_BRUSH) {
                    val srcScr = Offset(imgOrigin.x + sourcePatchPt.x * totalScale, imgOrigin.y + sourcePatchPt.y * totalScale)
                    val tgtScr = Offset(imgOrigin.x + lastTargetPt.x * totalScale, imgOrigin.y + lastTargetPt.y * totalScale)
                    if (hasDrawnHeal) {
                        drawLine(Color(0xCCFFFFFF), srcScr, tgtScr, strokeWidth = 1.6.dp.toPx())
                        drawCircle(Color.White, radius = 5.dp.toPx(), center = tgtScr, style = Stroke(1.8.dp.toPx()))
                    }
                    val ringR = (brushSizePx * totalScale).coerceIn(18f, 110f)
                    drawCircle(Color.Black, radius = ringR + 1.5f, center = srcScr, style = Stroke(3f))
                    drawCircle(Color.White, radius = ringR, center = srcScr, style = Stroke(2.2f))
                    drawCircle(Color.White, radius = 3.dp.toPx(), center = srcScr)
                }

                if (showPins) {
                    pins.forEach { pin ->
                        val pScr = Offset(imgOrigin.x + pin.target.x * totalScale, imgOrigin.y + pin.target.y * totalScale)
                        drawCircle(Color(0xCC161616), radius = 6.dp.toPx(), center = pScr)
                        drawCircle(lrBlue, radius = 6.dp.toPx(), center = pScr, style = Stroke(1.8.dp.toPx()))
                    }
                }
            }

            if (activeMode == PatchToolMode.PATCH || activeMode == PatchToolMode.CONTENT_MOVE) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xB3000000))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    val hint = if (lassoLoop.size < 3) {
                        if (activeMode == PatchToolMode.PATCH) "Draw lasso loop around area to fix" else "Draw lasso loop around object to move"
                    } else {
                        if (activeMode == PatchToolMode.PATCH) "Drag loop onto clean donor texture & release" else "Drag loop to new position & release"
                    }
                    Text(hint, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }

            if (isProcessing) {
                Box(modifier = Modifier.fillMaxSize().background(Color(0x66000000)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White, trackColor = Color(0xFF262626), strokeWidth = 2.8.dp)
                }
            }
        }

        // CONTROLS PANEL: 5 Photoshop Patch Tools + Sliders
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(lrPanelBg)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PatchToolMode.entries.forEach { mode ->
                    val active = activeMode == mode
                    Column(
                        modifier = Modifier
                            .width(70.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) lrActiveTile else Color.Transparent)
                            .clickable {
                                activeMode = mode
                                lassoLoop = emptyList()
                                lassoDragOffset = PointF(0f, 0f)
                            }
                            .padding(vertical = 7.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val iconVec = when (mode) {
                            PatchToolMode.SPOT_HEAL -> ProStudioIcons.SpotHealingBrush
                            PatchToolMode.HEAL_BRUSH -> ProStudioIcons.HealingBrush
                            PatchToolMode.PATCH -> ProStudioIcons.PatchTool
                            PatchToolMode.CONTENT_MOVE -> ProStudioIcons.ContentAwareMove
                            PatchToolMode.RED_EYE -> ProStudioIcons.RedEye
                        }
                        Icon(iconVec, mode.fullName, tint = if (active) lrBlue else Color(0xFFD6D6D6), modifier = Modifier.size(23.dp))
                        Text(
                            text = mode.label,
                            color = if (active) Color.White else Color(0xFFAAAAAA),
                            fontSize = 10.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }
            }

            if (activeMode == PatchToolMode.PATCH) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(false to "Source", true to "Destination").forEach { (isDest, lbl) ->
                        val sel = patchDestinationMode == isDest
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (sel) lrBlue else Color(0xFF262626))
                                .clickable { patchDestinationMode = isDest }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(lbl, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (lassoLoop.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(0xFF332222))
                                .clickable { lassoLoop = emptyList() }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("Clear", color = Color(0xFFF87171), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (activeMode != PatchToolMode.PATCH && activeMode != PatchToolMode.CONTENT_MOVE) {
                LightroomSlider("Size", brushSizePx, 10f..110f, brushSizePx.roundToInt().toString(), defaultValue = 38f) { brushSizePx = it }
            }
            if (activeMode != PatchToolMode.RED_EYE) {
                LightroomSlider("Feather", featherFrac * 100f, 0f..90f, (featherFrac * 100).roundToInt().toString(), defaultValue = 35f) { featherFrac = it / 100f }
            }
            if (activeMode == PatchToolMode.SPOT_HEAL || activeMode == PatchToolMode.PATCH) {
                LightroomSlider("Opacity", opacityFrac * 100f, 10f..100f, (opacityFrac * 100).roundToInt().toString(), defaultValue = 100f) { opacityFrac = it / 100f }
            }
        }

        // BOTTOM CONFIRM BAR: ✕ | Patch | ✓
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(lrBottomBg)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(modifier = Modifier.size(36.dp).clickable(onClick = onCancel), contentAlignment = Alignment.Center) {
                PixelLabIcon(R.drawable.pl_cancel, "Cancel", Color(0xFFD6D6D6), Modifier.size(18.dp))
            }
            var showPsMenu by remember { mutableStateOf(false) }
            Box {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xFF262626))
                        .border(1.dp, Color(0xFF424242), RoundedCornerShape(5.dp))
                        .clickable { showPsMenu = true }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val curIcon = when (activeMode) {
                        PatchToolMode.SPOT_HEAL -> ProStudioIcons.SpotHealingBrush
                        PatchToolMode.HEAL_BRUSH -> ProStudioIcons.HealingBrush
                        PatchToolMode.PATCH -> ProStudioIcons.PatchTool
                        PatchToolMode.CONTENT_MOVE -> ProStudioIcons.ContentAwareMove
                        PatchToolMode.RED_EYE -> ProStudioIcons.RedEye
                    }
                    Icon(curIcon, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text(activeMode.fullName, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text("▾", color = Color(0xFFAAAAAA), fontSize = 11.sp)
                }
                DropdownMenu(
                    expanded = showPsMenu,
                    onDismissRequest = { showPsMenu = false },
                    modifier = Modifier.background(Color(0xFF3A3A3A)).width(250.dp)
                ) {
                    PatchToolMode.entries.forEach { mode ->
                        val sel = activeMode == mode
                        val mIcon = when (mode) {
                            PatchToolMode.SPOT_HEAL -> ProStudioIcons.SpotHealingBrush
                            PatchToolMode.HEAL_BRUSH -> ProStudioIcons.HealingBrush
                            PatchToolMode.PATCH -> ProStudioIcons.PatchTool
                            PatchToolMode.CONTENT_MOVE -> ProStudioIcons.ContentAwareMove
                            PatchToolMode.RED_EYE -> ProStudioIcons.RedEye
                        }
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                        Box(
                                            modifier = Modifier.size(5.dp).background(if (sel) Color.White else Color.Transparent)
                                        )
                                        Icon(mIcon, mode.fullName, tint = Color.White, modifier = Modifier.size(19.dp))
                                        Text(mode.fullName, color = Color.White, fontSize = 13.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                                    }
                                    Text("J", color = Color(0xFFCCCCCC), fontSize = 12.sp)
                                }
                            },
                            onClick = {
                                activeMode = mode
                                lassoLoop = emptyList()
                                lassoDragOffset = PointF(0f, 0f)
                                showPsMenu = false
                            }
                        )
                    }
                }
            }
            Box(modifier = Modifier.size(36.dp).clickable { onDone(workingBmp) }, contentAlignment = Alignment.Center) {
                PixelLabIcon(R.drawable.pl_done, "Done", lrBlue, Modifier.size(20.dp))
            }
        }
    }

    if (showExitConfirm) {
        BackConfirmAlertDialog(
            onDismissCancel = { showExitConfirm = false },
            onConfirmBack = {
                showExitConfirm = false
                onCancel()
            }
        )
    }
}
