package org.lumalab.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lumalab.app.R
import org.lumalab.app.engine.BitmapUtils
import org.lumalab.app.engine.ProAdjustGpuEffect
import org.lumalab.app.engine.ProAdjustmentEngine
import org.lumalab.app.model.*
import org.lumalab.app.engine.MaskRenderer
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.icons.ProStudioIcons
import org.lumalab.app.ui.icons.PixelLabIcon
import org.lumalab.app.ui.theme.LumaColors
import java.util.Locale
import kotlin.math.*

private enum class LrAdjustTool(val label: String) {
    AUTO("Auto"),
    MASKING("Masking"),
    LIGHT("Light"),
    COLOR("Color"),
    BLUR("Blur"),
    EFFECTS("Effects"),
    DETAIL("Detail"),
    OPTICS("Optics"),
    PROFILES("Profiles")
}

private enum class ColorSubOverlay { NONE, MIX, GRADING }

private data class LrProfileItem(val id: String, val name: String, val swatchColor: Int)

private val LrProfiles = listOf(
    LrProfileItem("none", "Original", 0xFF555555.toInt()),
    LrProfileItem("vivid", "Vivid", 0xFF2680EB.toInt()),
    LrProfileItem("matte", "Matte", 0xFF8E8E93.toInt()),
    LrProfileItem("cinema", "Cinema", 0xFF0D9488.toInt()),
    LrProfileItem("warm_film", "Warm Film", 0xFFF59E0B.toInt()),
    LrProfileItem("cool_noir", "Cool Noir", 0xFF3B82F6.toInt()),
    LrProfileItem("bw_punch", "B&W Punch", 0xFFCCCCCC.toInt()),
    LrProfileItem("emerald", "Emerald", 0xFF10B981.toInt())
)

/**
 * Exact Lightroom Mobile Dark Editor Interface for `color filters` & `pro adjust`:
 * - Canvas #000000, Translucent Slider Drawer #D9161616, Sub-Tool Strip #161616, Bottom Bar #121212
 * - Active tile #3A3A3A, Lightroom Blue #2680EB / #2B70E4
 * - Live preview with press-and-hold "Before", pinch-to-zoom & pan, Live RGB Histogram, Undo/Redo/Reset
 */
@Composable
fun ProAdjustOverlay(
    title: String,
    initialAdjustments: ProAdjustments,
    sampleBitmap: Bitmap?,
    onLiveUpdate: (ProAdjustments) -> Unit,
    onApply: (ProAdjustments) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var adj by remember { mutableStateOf(initialAdjustments) }
    val undoStack = remember { mutableStateListOf<ProAdjustments>() }
    val redoStack = remember { mutableStateListOf<ProAdjustments>() }
    var showBackConfirm by remember { mutableStateOf(false) }

    var activeTool by remember { mutableStateOf(LrAdjustTool.LIGHT) }
    var showCurveOverlay by remember { mutableStateOf(false) }
    var activeCurveChannel by remember { mutableStateOf(CurveChannel.LUMA) }
    var curveParametricMode by remember { mutableStateOf(false) }

    var colorOverlay by remember { mutableStateOf(ColorSubOverlay.NONE) }
    var activeHslBand by remember { mutableStateOf(HslBand.RED) }
    var hslTargetPickMode by remember { mutableStateOf(false) }
    var wbEyedropperMode by remember { mutableStateOf(false) }

    var gradingSplitBarsMode by remember { mutableStateOf(false) }
    var activeGradingIdx by remember { mutableIntStateOf(0) } // 0=Shadows, 1=Midtones, 2=Highlights, 3=Global
    var blurTapToFocusMode by remember { mutableStateOf(false) }
    var activeMaskId by remember { mutableStateOf<String?>(null) }
    var showAddMaskMenu by remember { mutableStateOf(false) }
    var showMaskRedOverlay by remember { mutableStateOf(true) }
    var maskOverlayBmp by remember { mutableStateOf<Bitmap?>(null) }


    var showHistogram by remember { mutableStateOf(false) }
    var isHoldingBefore by remember { mutableStateOf(false) }
    var userZoom by remember { mutableFloatStateOf(1f) }
    var userPan by remember { mutableStateOf(Offset.Zero) }

    // Downscaled ARGB_8888 proxy for snappy 60 FPS preview inside Lightroom editor
    val basePreviewBmp = remember(sampleBitmap) {
        if (sampleBitmap == null || sampleBitmap.isRecycled) null
        else {
            val safe = BitmapUtils.ensureSoftwareArgb8888(sampleBitmap)
            val maxSide = maxOf(safe.width, safe.height).coerceAtLeast(1)
            val targetMax = if (ProAdjustGpuEffect.isSupported()) 1080 else 640
            if (maxSide <= targetMax) safe.copy(Bitmap.Config.ARGB_8888, false)
            else {
                val r = targetMax.toFloat() / maxSide.toFloat()
                Bitmap.createScaledBitmap(
                    safe,
                    (safe.width * r).roundToInt().coerceAtLeast(32),
                    (safe.height * r).roundToInt().coerceAtLeast(32),
                    true
                )
            }
        }
    }

    val activeMaskObj = adj.localMasks.firstOrNull { it.id == activeMaskId } ?: adj.localMasks.lastOrNull()
    LaunchedEffect(activeTool, showMaskRedOverlay, activeMaskObj, basePreviewBmp) {
        val bmp = basePreviewBmp
        if (activeTool != LrAdjustTool.MASKING || !showMaskRedOverlay || activeMaskObj == null || bmp == null || bmp.isRecycled) {
            maskOverlayBmp = null
            return@LaunchedEffect
        }
        val overlay = withContext(Dispatchers.Default) {
            val w = bmp.width.coerceAtLeast(1)
            val h = bmp.height.coerceAtLeast(1)
            val smallW = minOf(w, 320)
            val smallH = (h * (smallW.toFloat() / w)).roundToInt().coerceAtLeast(16)
            val small = if (w > smallW) Bitmap.createScaledBitmap(bmp, smallW, smallH, true) else bmp
            val alpha = MaskRenderer.computeLightroomMaskAlpha(small, activeMaskObj)
            if (small !== bmp && !small.isRecycled) small.recycle()
            val px = IntArray(smallW * smallH) { i ->
                val a = (alpha[i] * 145f).roundToInt().coerceIn(0, 165)
                if (a > 2) (a shl 24) or 0x00EF4444 else 0
            }
            Bitmap.createBitmap(px, smallW, smallH, Bitmap.Config.ARGB_8888)
        }
        maskOverlayBmp = overlay
    }

    val gpuSession = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ProAdjustGpuEffect.Session() else null
    }
    val fastCpuBuffer = remember { ProAdjustmentEngine.FastPreviewBuffer() }
    @OptIn(ExperimentalCoroutinesApi::class)
    val adjustDispatcher = remember { Dispatchers.Default.limitedParallelism(1) }

    DisposableEffect(Unit) {
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gpuSession?.release()
            }
            fastCpuBuffer.release()
        }
    }

    var renderedPreviewBmp by remember(basePreviewBmp) { mutableStateOf(basePreviewBmp) }
    var previewBufferRevision by remember(basePreviewBmp) { mutableIntStateOf(0) }
    var histogramData by remember(basePreviewBmp) {
        mutableStateOf(ProAdjustmentEngine.computeRgbHistogram(basePreviewBmp))
    }

    val latestAdj by rememberUpdatedState(adj)
    val latestShowHist by rememberUpdatedState(showHistogram)

    // Use GPU RenderEffect on Android 13+ whenever no CPU spatial op is active -> 0ms CPU, 60-120fps!
    // Fall back to zero-alloc FastPreviewBuffer on conflated single-thread dispatcher for API < 33 or spatial ops.
    LaunchedEffect(basePreviewBmp) {
        val base = basePreviewBmp ?: return@LaunchedEffect
        snapshotFlow { latestAdj }
            .conflate()
            .collect { curAdj ->
                val usePureGpu = ProAdjustGpuEffect.isFullyGpuAccelerated(curAdj) && curAdj.toneCurve.isIdentity() && curAdj.localMasks.isEmpty()
                if (usePureGpu) {
                    if (renderedPreviewBmp !== base) {
                        renderedPreviewBmp = base
                        previewBufferRevision++
                    }
                    if (latestShowHist) {
                        histogramData = withContext(adjustDispatcher) {
                            val tmp = ProAdjustmentEngine.applyAdjustments(base, curAdj, 220)
                            val h = ProAdjustmentEngine.computeRgbHistogram(tmp)
                            if (tmp !== base && !tmp.isRecycled) tmp.recycle()
                            h
                        }
                    }
                } else {
                    val processed = withContext(adjustDispatcher) {
                        if (curAdj.isIdentity()) base
                        else runCatching { fastCpuBuffer.renderPreview(base, curAdj) }.getOrDefault(base)
                    }
                    renderedPreviewBmp = processed
                    previewBufferRevision++
                    if (latestShowHist) {
                        histogramData = withContext(adjustDispatcher) {
                            ProAdjustmentEngine.computeRgbHistogram(processed)
                        }
                    }
                }
            }
    }

    LaunchedEffect(showHistogram) {
        if (showHistogram) {
            val bmp = renderedPreviewBmp ?: basePreviewBmp
            val curAdj = latestAdj
            histogramData = withContext(adjustDispatcher) {
                if (ProAdjustGpuEffect.isFullyGpuAccelerated(curAdj) && curAdj.toneCurve.isIdentity() && curAdj.localMasks.isEmpty() && bmp != null && !curAdj.isIdentity()) {
                    val tmp = ProAdjustmentEngine.applyAdjustments(bmp, curAdj, 220)
                    val h = ProAdjustmentEngine.computeRgbHistogram(tmp)
                    if (tmp !== bmp && !tmp.isRecycled) tmp.recycle()
                    h
                } else {
                    ProAdjustmentEngine.computeRgbHistogram(bmp)
                }
            }
        }
    }

    fun pushAdj(next: ProAdjustments, recordHistory: Boolean = true) {
        if (recordHistory && next != adj) {
            if (undoStack.size >= 30) undoStack.removeAt(0)
            undoStack.add(adj)
            redoStack.clear()
        }
        adj = next
        if (!isHoldingBefore) onLiveUpdate(next)
    }

    // Only update local preview state during active drag — never trigger hidden 2048px main canvas re-renders per tick!
    fun updateLive(fn: (ProAdjustments) -> ProAdjustments) {
        adj = fn(adj)
    }

    var gestureStartAdj by remember { mutableStateOf<ProAdjustments?>(null) }
    fun onSliderStart() {
        if (gestureStartAdj == null) gestureStartAdj = adj
    }
    fun onSliderFinish() {
        val start = gestureStartAdj ?: return
        gestureStartAdj = null
        if (start != adj) {
            if (undoStack.size >= 30) undoStack.removeAt(0)
            undoStack.add(start)
            redoStack.clear()
            if (!isHoldingBefore) onLiveUpdate(adj)
        }
    }

    val lrDrawerBg = Color(0xD9161616)
    val lrStripBg = Color(0xFF161616)
    val lrBottomBg = Color(0xFF121212)
    val lrActiveTile = Color(0xFF3A3A3A)
    val lrBlue = Color(0xFF2680EB)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(bottom = 4.dp)
    ) {
        // 1. TOP BAR (#000000 / translucent): Undo, Redo, Histogram, Reset All
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(Color(0xEE000000))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clickable(enabled = undoStack.isNotEmpty()) {
                            val prev = undoStack.removeAt(undoStack.lastIndex)
                            redoStack.add(adj)
                            adj = prev
                            onLiveUpdate(prev)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LumaLabIcons.Undo,
                        contentDescription = "Undo",
                        tint = if (undoStack.isNotEmpty()) Color.White else Color(0xFF555555),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clickable(enabled = redoStack.isNotEmpty()) {
                            val next = redoStack.removeAt(redoStack.lastIndex)
                            undoStack.add(adj)
                            adj = next
                            onLiveUpdate(next)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LumaLabIcons.Redo,
                        contentDescription = "Redo",
                        tint = if (redoStack.isNotEmpty()) Color.White else Color(0xFF555555),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (showHistogram) lrActiveTile else Color.Transparent)
                        .clickable { showHistogram = !showHistogram },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LumaLabIcons.HistogramWave,
                        contentDescription = "Histogram",
                        tint = if (showHistogram) lrBlue else Color(0xFFD6D6D6),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { pushAdj(ProAdjustments()) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PixelLabIcon(R.drawable.pl_reset_24, "Reset All", Color(0xFFD6D6D6), Modifier.size(14.dp))
                Text(
                    text = "Reset All",
                    color = Color(0xFFD6D6D6),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // 2. PREVIEW + OVERLAY DRAWER AREA
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black)
        ) {
            var previewViewSize by remember { mutableStateOf(IntSize(1, 1)) }
            var drawerHeightPx by remember { mutableFloatStateOf(0f) }
            val density = LocalDensity.current
            val checkerTilePx = with(density) { 12.dp.toPx().roundToInt().coerceAtLeast(6) }
            val checkerPaint = remember(checkerTilePx) {
                val tile = Bitmap.createBitmap(checkerTilePx * 2, checkerTilePx * 2, Bitmap.Config.ARGB_8888)
                val c = android.graphics.Canvas(tile)
                val pDark = AndroidPaint().apply { color = 0xFF1A1A1A.toInt() }
                val pLight = AndroidPaint().apply { color = 0xFF282828.toInt() }
                c.drawRect(0f, 0f, checkerTilePx * 2f, checkerTilePx * 2f, pDark)
                c.drawRect(0f, 0f, checkerTilePx.toFloat(), checkerTilePx.toFloat(), pLight)
                c.drawRect(checkerTilePx.toFloat(), checkerTilePx.toFloat(), checkerTilePx * 2f, checkerTilePx * 2f, pLight)
                AndroidPaint().apply {
                    shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                }
            }

            val isPureGpu = !isHoldingBefore && ProAdjustGpuEffect.isFullyGpuAccelerated(adj) && !adj.isIdentity() && adj.toneCurve.isIdentity() && adj.localMasks.isEmpty()
            val shownBmp = if (isHoldingBefore || isPureGpu) basePreviewBmp else (renderedPreviewBmp ?: basePreviewBmp)
            val shownImgBmp = remember(shownBmp, previewBufferRevision) {
                shownBmp?.takeIf { !it.isRecycled }?.asImageBitmap()
            }

            // Compute image placement inside previewViewSize so GPU RenderEffect Vignette aligns 1:1
            val (imgLeft, imgTop, imgDrawW, imgDrawH) = remember(
                shownBmp, previewViewSize, drawerHeightPx, showCurveOverlay, userZoom, userPan
            ) {
                val bmp = shownBmp
                if (bmp == null || bmp.isRecycled || previewViewSize.width <= 0 || previewViewSize.height <= 0) {
                    listOf(0f, 0f, 1f, 1f)
                } else {
                    val bw = bmp.width.toFloat().coerceAtLeast(1f)
                    val bh = bmp.height.toFloat().coerceAtLeast(1f)
                    val vw = previewViewSize.width.toFloat()
                    val visibleH = if (showCurveOverlay) previewViewSize.height.toFloat()
                    else (previewViewSize.height.toFloat() - drawerHeightPx).coerceAtLeast(120f)
                    val sc = minOf(vw / bw, visibleH / bh) * userZoom
                    val dw = bw * sc
                    val dh = bh * sc
                    val ox = (vw - dw) / 2f + userPan.x
                    val oy = (visibleH - dh) / 2f + userPan.y
                    listOf(ox, oy, dw, dh)
                }
            }

            val activeGpuEffect = if (isPureGpu && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && gpuSession != null) {
                gpuSession.buildRenderEffect(
                    adj = adj,
                    viewWidth = previewViewSize.width.toFloat(),
                    viewHeight = previewViewSize.height.toFloat(),
                    imgLeft = imgLeft,
                    imgTop = imgTop,
                    imgWidth = imgDrawW,
                    imgHeight = imgDrawH
                )
            } else null

            // Photo Canvas with pinch-to-zoom, pan, press-and-hold "Before", and tap-to-pick/focus
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { previewViewSize = it }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            if (zoom != 1f || userZoom > 1.01f) {
                                userZoom = (userZoom * zoom).coerceIn(1f, 4.5f)
                                if (userZoom <= 1.01f) userPan = Offset.Zero else userPan += pan
                            }
                        }
                    }
                    .pointerInput(hslTargetPickMode, wbEyedropperMode, blurTapToFocusMode, basePreviewBmp) {
                        detectTapGestures(
                            onTap = { pos ->
                                val bmp = basePreviewBmp ?: return@detectTapGestures
                                val vw = previewViewSize.width.toFloat().coerceAtLeast(1f)
                                val visibleH = if (showCurveOverlay) previewViewSize.height.toFloat()
                                else (previewViewSize.height.toFloat() - drawerHeightPx).coerceAtLeast(120f)
                                val sc = minOf(vw / bmp.width, visibleH / bmp.height) * userZoom
                                val dw = bmp.width * sc
                                val dh = bmp.height * sc
                                val ox = (vw - dw) / 2f + userPan.x
                                val oy = (visibleH - dh) / 2f + userPan.y
                                val nx = ((pos.x - ox) / dw).coerceIn(0f, 1f)
                                val ny = ((pos.y - oy) / dh).coerceIn(0f, 1f)

                                when {
                                    blurTapToFocusMode -> {
                                        pushAdj(adj.copy(blurFocusX = nx, blurFocusY = ny))
                                    }
                                    hslTargetPickMode -> {
                                        val px = (nx * (bmp.width - 1)).roundToInt().coerceIn(0, bmp.width - 1)
                                        val py = (ny * (bmp.height - 1)).roundToInt().coerceIn(0, bmp.height - 1)
                                        val col = bmp.getPixel(px, py)
                                        val hsv = FloatArray(3)
                                        AndroidColor.colorToHSV(col, hsv)
                                        activeHslBand = HslBand.entries.minByOrNull { band ->
                                            val d = abs(hsv[0] - band.centerHue)
                                            minOf(d, 360f - d)
                                        } ?: HslBand.RED
                                        hslTargetPickMode = false
                                    }
                                    wbEyedropperMode -> {
                                        val px = (nx * (bmp.width - 1)).roundToInt().coerceIn(0, bmp.width - 1)
                                        val py = (ny * (bmp.height - 1)).roundToInt().coerceIn(0, bmp.height - 1)
                                        val col = bmp.getPixel(px, py)
                                        val r = ((col shr 16) and 0xFF).toFloat()
                                        val g = ((col shr 8) and 0xFF).toFloat()
                                        val b = (col and 0xFF).toFloat()
                                        val nextTemp = ((b - r) * 0.45f).coerceIn(-100f, 100f)
                                        val nextTint = (((r + b) * 0.5f - g) * 0.45f).coerceIn(-100f, 100f)
                                        pushAdj(adj.copy(temperature = nextTemp, tint = nextTint))
                                        wbEyedropperMode = false
                                    }
                                }
                            },
                            onPress = {
                                if (!blurTapToFocusMode && !hslTargetPickMode && !wbEyedropperMode && !showCurveOverlay) {
                                    isHoldingBefore = true
                                    tryAwaitRelease()
                                    isHoldingBefore = false
                                }
                            }
                        )
                    }
            ) {
                // Single-pass GPU checkerboard behind image
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val bmp = shownBmp
                    if (bmp != null && !bmp.isRecycled) {
                        drawIntoCanvas { c ->
                            val nc = c.nativeCanvas
                            nc.save()
                            nc.clipRect(imgLeft, imgTop, imgLeft + imgDrawW, imgTop + imgDrawH)
                            nc.translate(imgLeft, imgTop)
                            nc.drawRect(0f, 0f, imgDrawW, imgDrawH, checkerPaint)
                            nc.restore()
                        }
                    }
                }

                // Image layer (GPU RenderEffect applied here at 60-120fps with zero allocations!)
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            renderEffect = activeGpuEffect
                        }
                ) {
                    @Suppress("UNUSED_EXPRESSION")
                    previewBufferRevision
                    val imgBmp = shownImgBmp
                    val bmp = shownBmp
                    if (imgBmp != null && bmp != null && !bmp.isRecycled) {
                        drawImage(
                            image = imgBmp,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(bmp.width, bmp.height),
                            dstOffset = IntOffset(imgLeft.roundToInt(), imgTop.roundToInt()),
                            dstSize = IntSize(imgDrawW.roundToInt().coerceAtLeast(1), imgDrawH.roundToInt().coerceAtLeast(1))
                        )
                    }
                }

                // Translucent Lightroom Red Mask Overlay when editing a mask
                val mOv = maskOverlayBmp
                if (activeTool == LrAdjustTool.MASKING && showMaskRedOverlay && mOv != null && !mOv.isRecycled) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawImage(
                            image = mOv.asImageBitmap(),
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(mOv.width, mOv.height),
                            dstOffset = IntOffset(imgLeft.roundToInt(), imgTop.roundToInt()),
                            dstSize = IntSize(imgDrawW.roundToInt().coerceAtLeast(1), imgDrawH.roundToInt().coerceAtLeast(1))
                        )
                    }
                }

                // Blur focus ring overlay (drawn crisp on top, unaffected by RenderEffect)
                if (activeTool == LrAdjustTool.BLUR && (adj.blurAmount > 0f || blurTapToFocusMode)) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val fx = imgLeft + adj.blurFocusX * imgDrawW
                        val fy = imgTop + adj.blurFocusY * imgDrawH
                        val r = (adj.blurFocusRange / 100f * minOf(imgDrawW, imgDrawH) * 0.4f).coerceAtLeast(18f)
                        drawCircle(Color(0xAAFFFFFF), r, Offset(fx, fy), style = Stroke(1.5.dp.toPx()))
                        drawCircle(lrBlue, 5.dp.toPx(), Offset(fx, fy))
                    }
                }
            }

            // Top-left Live RGB Histogram overlay
            if (showHistogram) {
                LiveHistogramBox(
                    hist = histogramData,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                )
            }

            if (isHoldingBefore) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xAA000000))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("Before", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }

            // Full-canvas 4x4 Tone Curve Overlay directly over the photo
            if (showCurveOverlay) {
                FullCanvasToneCurveOverlay(
                    toneCurve = adj.toneCurve,
                    activeChannel = activeCurveChannel,
                    parametricMode = curveParametricMode,
                    onSelectChannel = { activeCurveChannel = it },
                    onToggleParametric = { curveParametricMode = !curveParametricMode },
                    onReset = {
                        val defPts = ToneCurveConfig.defaultCurve()
                        val curPts = adj.toneCurve.pointsFor(activeCurveChannel)
                        val nextCurve = if (curPts != defPts) {
                            adj.toneCurve.withChannel(activeCurveChannel, defPts)
                        } else {
                            ToneCurveConfig()
                        }
                        pushAdj(adj.copy(toneCurve = nextCurve))
                    },
                    onPointsChange = { pts ->
                        onSliderStart()
                        updateLive { it.copy(toneCurve = it.toneCurve.withChannel(activeCurveChannel, pts)) }
                    },
                    onPointsCommit = {
                        onSliderFinish()
                    },
                    onDone = {
                        onLiveUpdate(adj)
                        showCurveOverlay = false
                    }
                )
            } else {
                // Translucent Slider Drawer (#D9161616) overlaying bottom of preview
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .heightIn(max = 265.dp)
                        .onSizeChanged { drawerHeightPx = it.height.toFloat() }
                        .background(lrDrawerBg)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    when (activeTool) {
                        LrAdjustTool.MASKING -> {
                            val selMask = adj.localMasks.firstOrNull { it.id == activeMaskId } ?: adj.localMasks.lastOrNull()
                            fun updateSelMask(fn: (LocalMaskAdjustment) -> LocalMaskAdjustment) {
                                val target = selMask ?: return
                                updateLive { a -> a.copy(localMasks = a.localMasks.map { if (it.id == target.id) fn(it) else it }) }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Add New Mask (${adj.localMasks.size})", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                LrColorChip(if (showAddMaskMenu) "Hide List" else "+ Add Mask", showAddMaskMenu, vectorIcon = LumaLabIcons.Add) {
                                    showAddMaskMenu = !showAddMaskMenu
                                }
                            }
                            if (showAddMaskMenu || adj.localMasks.isEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF2B2B2B))
                                        .border(1.dp, Color(0xFF454545), RoundedCornerShape(6.dp))
                                        .padding(vertical = 4.dp)
                                ) {
                                    Text(
                                        "Add New Mask:",
                                        color = Color(0xFFCCCCCC),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                    val menuRows = listOf(
                                        Triple(LrMaskType.SELECT_SUBJECT, ProStudioIcons.SelectSubject, ""),
                                        Triple(LrMaskType.SELECT_SKY, ProStudioIcons.SelectSky, ""),
                                        Triple(LrMaskType.BRUSH, ProStudioIcons.MaskBrush, "(K)"),
                                        Triple(LrMaskType.LINEAR_GRADIENT, ProStudioIcons.LinearGradient, "(M)"),
                                        Triple(LrMaskType.RADIAL_GRADIENT, ProStudioIcons.RadialGradient, "(Shift+M)"),
                                        Triple(LrMaskType.COLOR_RANGE, ProStudioIcons.ColorRange, "(Shift+J)"),
                                        Triple(LrMaskType.LUMINANCE_RANGE, ProStudioIcons.LuminanceRange, "(Shift+Q)"),
                                        Triple(LrMaskType.DEPTH_RANGE, ProStudioIcons.DepthRange, "(Shift+Z)")
                                    )
                                    menuRows.forEachIndexed { idx, (mType, mIcon, shortcut) ->
                                        if (idx == 2 || idx == 5) {
                                            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).height(1.dp).background(Color(0xFF3E3E3E)))
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    val created = LocalMaskAdjustment(type = mType, exposure = 12f)
                                                    pushAdj(adj.copy(localMasks = adj.localMasks + created))
                                                    activeMaskId = created.id
                                                    showAddMaskMenu = false
                                                }
                                                .padding(horizontal = 12.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Icon(mIcon, mType.label, tint = Color(0xFFE5E5E5), modifier = Modifier.size(18.dp))
                                                Text(mType.label, color = Color(0xFFEEEEEE), fontSize = 12.5.sp)
                                            }
                                            if (shortcut.isNotEmpty()) {
                                                Text(shortcut, color = Color(0xFF999999), fontSize = 10.5.sp)
                                            }
                                        }
                                    }
                                }
                            }
                            if (adj.localMasks.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    adj.localMasks.forEachIndexed { idx, m ->
                                        LrColorChip("${idx + 1}. ${m.name}", selMask?.id == m.id) {
                                            activeMaskId = m.id
                                        }
                                    }
                                }
                            }
                            if (selMask != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    LrColorChip(if (showMaskRedOverlay) "Overlay ON" else "Overlay", showMaskRedOverlay, Modifier.weight(1f)) {
                                        showMaskRedOverlay = !showMaskRedOverlay
                                    }
                                    LrColorChip(if (selMask.invert) "Inverted" else "Invert", selMask.invert, Modifier.weight(1f)) {
                                        pushAdj(adj.copy(localMasks = adj.localMasks.map { if (it.id == selMask.id) it.copy(invert = !it.invert) else it }))
                                    }
                                    LrColorChip("Delete", false, Modifier.weight(1f)) {
                                        val next = adj.localMasks.filterNot { it.id == selMask.id }
                                        pushAdj(adj.copy(localMasks = next))
                                        activeMaskId = next.lastOrNull()?.id
                                    }
                                }
                                if (selMask.type == LrMaskType.COLOR_RANGE) {
                                    LightroomSlider("Color Tolerance", selMask.colorTolerance, 5f..100f, bipolar = false, onValueChangeFinished = ::onSliderFinish) {
                                        onSliderStart(); updateSelMask { m -> m.copy(colorTolerance = it) }
                                    }
                                } else if (selMask.type == LrMaskType.LUMINANCE_RANGE) {
                                    LightroomSlider("Lum Min", selMask.lumMin, 0f..95f, bipolar = false, onValueChangeFinished = ::onSliderFinish) {
                                        onSliderStart(); updateSelMask { m -> m.copy(lumMin = it, lumMax = maxOf(m.lumMax, it + 5f)) }
                                    }
                                    LightroomSlider("Lum Max", selMask.lumMax, 5f..100f, bipolar = false, onValueChangeFinished = ::onSliderFinish) {
                                        onSliderStart(); updateSelMask { m -> m.copy(lumMax = it, lumMin = minOf(m.lumMin, it - 5f)) }
                                    }
                                } else if (selMask.type == LrMaskType.DEPTH_RANGE) {
                                    LightroomSlider("Near Depth", selMask.depthNear, 0f..95f, bipolar = false, onValueChangeFinished = ::onSliderFinish) {
                                        onSliderStart(); updateSelMask { m -> m.copy(depthNear = it, depthFar = maxOf(m.depthFar, it + 5f)) }
                                    }
                                    LightroomSlider("Far Depth", selMask.depthFar, 5f..100f, bipolar = false, onValueChangeFinished = ::onSliderFinish) {
                                        onSliderStart(); updateSelMask { m -> m.copy(depthFar = it, depthNear = minOf(m.depthNear, it - 5f)) }
                                    }
                                } else if (selMask.type == LrMaskType.LINEAR_GRADIENT || selMask.type == LrMaskType.RADIAL_GRADIENT) {
                                    LightroomSlider("Feather", selMask.feather * 100f, 5f..95f, bipolar = false, onValueChangeFinished = ::onSliderFinish) {
                                        onSliderStart(); updateSelMask { m -> m.copy(feather = it / 100f) }
                                    }
                                }
                                LightroomSlider("Exposure", selMask.exposure, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                    onSliderStart(); updateSelMask { m -> m.copy(exposure = it) }
                                }
                                LightroomSlider("Contrast", selMask.contrast, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                    onSliderStart(); updateSelMask { m -> m.copy(contrast = it) }
                                }
                                LightroomSlider("Highlights", selMask.highlights, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                    onSliderStart(); updateSelMask { m -> m.copy(highlights = it) }
                                }
                                LightroomSlider("Shadows", selMask.shadows, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                    onSliderStart(); updateSelMask { m -> m.copy(shadows = it) }
                                }
                                LightroomSlider("Temp", selMask.temperature, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                    onSliderStart(); updateSelMask { m -> m.copy(temperature = it) }
                                }
                                LightroomSlider("Tint", selMask.tint, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                    onSliderStart(); updateSelMask { m -> m.copy(tint = it) }
                                }
                                LightroomSlider("Saturation", selMask.saturation, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                    onSliderStart(); updateSelMask { m -> m.copy(saturation = it) }
                                }
                                LightroomSlider("Clarity", selMask.clarity, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                    onSliderStart(); updateSelMask { m -> m.copy(clarity = it) }
                                }
                                LightroomSlider("Dehaze", selMask.dehaze, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                    onSliderStart(); updateSelMask { m -> m.copy(dehaze = it) }
                                }
                                LightroomSlider("Sharpening", selMask.sharpening, 0f..100f, bipolar = false, onValueChangeFinished = ::onSliderFinish) {
                                    onSliderStart(); updateSelMask { m -> m.copy(sharpening = it) }
                                }
                            }
                        }
                        LrAdjustTool.AUTO -> {
                            Text(
                                text = "Tap Auto below to balance Exposure, Contrast, Highlights, Shadows & Vibrance.",
                                color = Color(0xFFD6D6D6),
                                fontSize = 12.sp,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                        LrAdjustTool.LIGHT -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Edit in HDR mode pill toggle
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (adj.hdrMode) Color(0xFF263B59) else Color(0xFF262626))
                                        .border(
                                            1.dp,
                                            if (adj.hdrMode) lrBlue else Color(0xFF555555),
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clickable { pushAdj(adj.copy(hdrMode = !adj.hdrMode)) }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = LumaLabIcons.EffectsTab,
                                        contentDescription = null,
                                        tint = if (adj.hdrMode) Color.White else Color(0xFFD6D6D6),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        "Edit in HDR mode",
                                        color = if (adj.hdrMode) Color.White else Color(0xFFD6D6D6),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }

                                // Top-right Curve button
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF2A2A2A))
                                        .border(1.dp, Color(0xFF555555), RoundedCornerShape(4.dp))
                                        .clickable { showCurveOverlay = true }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = LumaLabIcons.Curve,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text("Curve", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            val ev = adj.exposure / 50f
                            val evStr = if (ev >= 0f) String.format(Locale.US, "+%.2fEV", ev) else String.format(Locale.US, "%.2fEV", ev)
                            LightroomSlider("Exposure", adj.exposure, -100f..175f, evStr, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(exposure = it) }
                            }
                            LightroomSlider("Contrast", adj.contrast, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(contrast = it) }
                            }
                            LightroomSlider("Highlights", adj.highlights, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(highlights = it) }
                            }
                            LightroomSlider("Shadows", adj.shadows, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(shadows = it) }
                            }
                            LightroomSlider("Whites", adj.whites, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(whites = it) }
                            }
                            LightroomSlider("Blacks", adj.blacks, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(blacks = it) }
                            }
                        }
                        LrAdjustTool.COLOR -> {
                            when (colorOverlay) {
                                ColorSubOverlay.NONE -> {
                                    // Top row: [B&W] [WB Preset + Eyedropper] [Grading] [Mix]
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(bottom = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        LrColorChip("B&W", adj.isBnW, vectorIcon = LumaLabIcons.Adjust) { pushAdj(adj.copy(isBnW = !adj.isBnW)) }
                                        LrColorChip("WB Dropper", wbEyedropperMode, drawableRes = R.drawable.ic_pipette) {
                                            wbEyedropperMode = !wbEyedropperMode
                                        }
                                        LrColorChip("Grading", !adj.colorGrading.isIdentity(), drawableRes = R.drawable.pl_controls_color) {
                                            colorOverlay = ColorSubOverlay.GRADING
                                        }
                                        LrColorChip("Mix", adj.hslMix.values.any { !it.isIdentity() }, drawableRes = R.drawable.pl_control_color_filters) {
                                            colorOverlay = ColorSubOverlay.MIX
                                        }
                                    }

                                    LightroomSlider(
                                        label = "Temp",
                                        value = adj.temperature,
                                        valueRange = -100f..100f,
                                        gradientColors = listOf(Color(0xFF3B82F6), Color(0xFF94A3B8), Color(0xFFEAB308)),
                                        onValueChangeFinished = ::onSliderFinish
                                    ) { onSliderStart(); updateLive { a -> a.copy(temperature = it) } }

                                    LightroomSlider(
                                        label = "Tint",
                                        value = adj.tint,
                                        valueRange = -100f..100f,
                                        gradientColors = listOf(Color(0xFF22C55E), Color(0xFF94A3B8), Color(0xFFEC4899)),
                                        onValueChangeFinished = ::onSliderFinish
                                    ) { onSliderStart(); updateLive { a -> a.copy(tint = it) } }

                                    LightroomSlider(
                                        label = "Vibrance",
                                        value = adj.vibrance,
                                        valueRange = -100f..100f,
                                        gradientColors = listOf(Color(0xFF6B7280), Color(0xFF60A5FA), Color(0xFFC084FC)),
                                        onValueChangeFinished = ::onSliderFinish
                                    ) { onSliderStart(); updateLive { a -> a.copy(vibrance = it) } }

                                    LightroomSlider(
                                        label = "Saturation",
                                        value = adj.saturation,
                                        valueRange = -100f..100f,
                                        gradientColors = listOf(Color(0xFF6B7280), Color(0xFFF472B6), Color(0xFFEF4444)),
                                        onValueChangeFinished = ::onSliderFinish
                                    ) { onSliderStart(); updateLive { a -> a.copy(saturation = it) } }
                                }

                                ColorSubOverlay.MIX -> {
                                    // 8 evenly spaced circular color rings + Targeted Crosshair picker + Done pill
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        LrColorChip("Pick", hslTargetPickMode, drawableRes = R.drawable.ic_pipette) { hslTargetPickMode = !hslTargetPickMode }
                                        Text("Color Mix", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        LrDonePill { colorOverlay = ColorSubOverlay.NONE; hslTargetPickMode = false }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        HslBand.entries.forEach { band ->
                                            val sel = activeHslBand == band
                                            Box(
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(band.ringColor))
                                                    .clickable { activeHslBand = band },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (sel) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(5.dp)
                                                            .clip(CircleShape)
                                                            .background(Color.White)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    val curShift = adj.hslMix[activeHslBand] ?: HslShift()
                                    val bandCol = Color(activeHslBand.ringColor)
                                    val prevHue = Color(HslBand.entries[(activeHslBand.ordinal - 1 + HslBand.entries.size) % HslBand.entries.size].ringColor)
                                    val nextHue = Color(HslBand.entries[(activeHslBand.ordinal + 1) % HslBand.entries.size].ringColor)

                                    LightroomSlider(
                                        label = "Hue",
                                        value = curShift.hue,
                                        valueRange = -100f..100f,
                                        gradientColors = listOf(prevHue, bandCol, nextHue),
                                        onValueChangeFinished = ::onSliderFinish
                                    ) {
                                        onSliderStart()
                                        updateLive { a -> a.copy(hslMix = a.hslMix + (activeHslBand to curShift.copy(hue = it))) }
                                    }
                                    LightroomSlider(
                                        label = "Saturation",
                                        value = curShift.saturation,
                                        valueRange = -100f..100f,
                                        gradientColors = listOf(Color(0xFF555555), bandCol),
                                        onValueChangeFinished = ::onSliderFinish
                                    ) {
                                        onSliderStart()
                                        updateLive { a -> a.copy(hslMix = a.hslMix + (activeHslBand to curShift.copy(saturation = it))) }
                                    }
                                    LightroomSlider(
                                        label = "Luminance",
                                        value = curShift.luminance,
                                        valueRange = -100f..100f,
                                        gradientColors = listOf(Color.Black, bandCol, Color.White),
                                        onValueChangeFinished = ::onSliderFinish
                                    ) {
                                        onSliderStart()
                                        updateLive { a -> a.copy(hslMix = a.hslMix + (activeHslBand to curShift.copy(luminance = it))) }
                                    }
                                }

                                ColorSubOverlay.GRADING -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        LrColorChip(
                                            if (gradingSplitBarsMode) "Wheels" else "Split Bars",
                                            gradingSplitBarsMode,
                                            vectorIcon = LumaLabIcons.Adjust
                                        ) {
                                            gradingSplitBarsMode = !gradingSplitBarsMode
                                        }
                                        Text("Color Grading", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        LrDonePill { colorOverlay = ColorSubOverlay.NONE }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val names = if (gradingSplitBarsMode) listOf("Shadows", "Highlights") else listOf("Shadows", "Midtones", "Highlights", "Global")
                                        names.forEachIndexed { idx, lbl ->
                                            val mappedIdx = if (gradingSplitBarsMode && idx == 1) 2 else idx
                                            LrColorChip(lbl, activeGradingIdx == mappedIdx, Modifier.weight(1f), vectorIcon = LumaLabIcons.Palette) {
                                                activeGradingIdx = mappedIdx
                                            }
                                        }
                                    }

                                    val wheel = when (activeGradingIdx) {
                                        0 -> adj.colorGrading.shadows
                                        1 -> adj.colorGrading.midtones
                                        2 -> adj.colorGrading.highlights
                                        else -> adj.colorGrading.global
                                    }
                                    fun setWheel(w: GradingWheel) {
                                        val nextCg = when (activeGradingIdx) {
                                            0 -> adj.colorGrading.copy(shadows = w)
                                            1 -> adj.colorGrading.copy(midtones = w)
                                            2 -> adj.colorGrading.copy(highlights = w)
                                            else -> adj.colorGrading.copy(global = w)
                                        }
                                        updateLive { it.copy(colorGrading = nextCg) }
                                    }

                                    if (!gradingSplitBarsMode) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            LrGradingTouchWheel(
                                                hue = wheel.hue,
                                                sat = wheel.saturation / 100f,
                                                onPick = { h, s ->
                                                    onSliderStart()
                                                    setWheel(wheel.copy(hue = h, saturation = s * 100f))
                                                },
                                                onFinished = ::onSliderFinish,
                                                modifier = Modifier.size(92.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                LightroomSlider("Luminance", wheel.luminance, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                                    onSliderStart(); setWheel(wheel.copy(luminance = it))
                                                }
                                                LightroomSlider("Blending", adj.colorGrading.blending, 0f..100f, defaultValue = 50f, onValueChangeFinished = ::onSliderFinish) {
                                                    onSliderStart(); updateLive { a -> a.copy(colorGrading = a.colorGrading.copy(blending = it)) }
                                                }
                                            }
                                        }
                                    } else {
                                        val rainbow = listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
                                        LightroomSlider("Hue", wheel.hue, 0f..360f, "${wheel.hue.roundToInt()}°", bipolar = false, gradientColors = rainbow, onValueChangeFinished = ::onSliderFinish) {
                                            onSliderStart(); setWheel(wheel.copy(hue = it))
                                        }
                                        LightroomSlider("Saturation", wheel.saturation, 0f..100f, bipolar = false, onValueChangeFinished = ::onSliderFinish) {
                                            onSliderStart(); setWheel(wheel.copy(saturation = it))
                                        }
                                        LightroomSlider("Balance", adj.colorGrading.balance, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                            onSliderStart(); updateLive { a -> a.copy(colorGrading = a.colorGrading.copy(balance = it)) }
                                        }
                                    }
                                }
                            }
                        }
                        LrAdjustTool.BLUR -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LrColorChip("Tap to Focus", blurTapToFocusMode, vectorIcon = LumaLabIcons.Zoom) { blurTapToFocusMode = !blurTapToFocusMode }
                                Text(
                                    "Point: ${(adj.blurFocusX * 100).roundToInt()}%, ${(adj.blurFocusY * 100).roundToInt()}%",
                                    color = Color(0xFFAAAAAA),
                                    fontSize = 11.sp
                                )
                            }
                            LightroomSlider("Blur Amount", adj.blurAmount, 0f..100f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(blurAmount = it) }
                            }
                            LightroomSlider("Focus Range", adj.blurFocusRange, 5f..100f, defaultValue = 35f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(blurFocusRange = it) }
                            }
                        }
                        LrAdjustTool.EFFECTS -> {
                            LightroomSlider("Texture", adj.texture, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(texture = it) }
                            }
                            LightroomSlider("Clarity", adj.clarity, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(clarity = it) }
                            }
                            LightroomSlider("Dehaze", adj.dehaze, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(dehaze = it) }
                            }
                            LightroomSlider("Vignette", adj.vignette, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(vignette = it) }
                            }
                            LightroomSlider("Midpoint", adj.vignetteMidpoint, 10f..95f, defaultValue = 50f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(vignetteMidpoint = it) }
                            }
                            LightroomSlider("Feather", adj.vignetteFeather, 10f..100f, defaultValue = 50f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(vignetteFeather = it) }
                            }
                            LightroomSlider("Roundness", adj.vignetteRoundness, 0f..100f, defaultValue = 50f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(vignetteRoundness = it) }
                            }
                            LightroomSlider("Highlights", adj.vignetteHighlights, 0f..100f, defaultValue = 0f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(vignetteHighlights = it) }
                            }
                            LightroomSlider("Grain", adj.grain, 0f..100f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(grain = it) }
                            }
                            LightroomSlider("Size", adj.grainSize, 0f..100f, defaultValue = 25f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(grainSize = it) }
                            }
                            LightroomSlider("Roughness", adj.grainRoughness, 0f..100f, defaultValue = 50f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(grainRoughness = it) }
                            }
                        }
                        LrAdjustTool.DETAIL -> {
                            LightroomSlider("Sharpening", adj.sharpening, 0f..100f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(sharpening = it) }
                            }
                            LightroomSlider("Radius", adj.sharpenRadius, 0.5f..3.0f, String.format(Locale.US, "%.1f", adj.sharpenRadius), defaultValue = 1.0f, bipolar = false, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(sharpenRadius = it) }
                            }
                            LightroomSlider("Detail", adj.sharpenDetail, 0f..100f, defaultValue = 25f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(sharpenDetail = it) }
                            }
                            LightroomSlider("Masking", adj.sharpenMasking, 0f..100f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(sharpenMasking = it) }
                            }
                            LightroomSlider("Noise Reduction", adj.noiseReduction, 0f..100f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(noiseReduction = it) }
                            }
                            LightroomSlider("Color Noise Reduction", adj.colorNoiseReduction, 0f..100f, defaultValue = 25f, onValueChangeFinished = ::onSliderFinish) {
                                onSliderStart(); updateLive { a -> a.copy(colorNoiseReduction = it) }
                            }
                        }
                        LrAdjustTool.OPTICS -> {
                            LrToggleRow("Remove Chromatic Aberration", adj.removeChromaticAberration) { en ->
                                pushAdj(adj.copy(removeChromaticAberration = en))
                            }
                            LrToggleRow("Enable Lens Corrections", adj.enableLensCorrections) { en ->
                                pushAdj(adj.copy(enableLensCorrections = en))
                            }
                            if (adj.enableLensCorrections) {
                                LightroomSlider("Distortion", adj.lensDistortion, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                    onSliderStart(); updateLive { a -> a.copy(lensDistortion = it) }
                                }
                                LightroomSlider("Vignette", adj.lensVignette, -100f..100f, onValueChangeFinished = ::onSliderFinish) {
                                    onSliderStart(); updateLive { a -> a.copy(lensVignette = it) }
                                }
                            }
                        }
                        LrAdjustTool.PROFILES -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LrProfiles.forEach { prof ->
                                    val sel = adj.profileId == prof.id
                                    Column(
                                        modifier = Modifier
                                            .width(66.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF242424))
                                            .clickable { pushAdj(adj.copy(profileId = prof.id)) },
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(42.dp)
                                                .background(Color(prof.swatchColor))
                                        )
                                        Text(
                                            text = prof.name,
                                            color = if (sel) Color.White else Color(0xFFAAAAAA),
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            modifier = Modifier.padding(vertical = 4.dp)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(3.dp)
                                                .background(if (sel) Color(0xFF2B70E4) else Color.Transparent)
                                        )
                                    }
                                }
                            }
                            if (adj.profileId != "none") {
                                LightroomSlider("Amount", adj.profileAmount, 0f..200f, defaultValue = 100f, onValueChangeFinished = ::onSliderFinish) {
                                    onSliderStart(); updateLive { a -> a.copy(profileAmount = it) }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. EXACT LIGHTROOM HORIZONTAL SUB-TOOL STRIP (64dp, #161616)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(lrStripBg)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LrAdjustTool.entries.forEach { tool ->
                val isActive = activeTool == tool
                val hasEdits = isToolEdited(tool, adj)
                Column(
                    modifier = Modifier
                        .width(60.dp)
                        .height(54.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isActive) lrActiveTile else Color.Transparent)
                        .clickable {
                            showCurveOverlay = false
                            colorOverlay = ColorSubOverlay.NONE
                            blurTapToFocusMode = false
                            if (tool == LrAdjustTool.AUTO) {
                                val src = basePreviewBmp ?: sampleBitmap
                                if (src != null) {
                                    scope.launch {
                                        val auto = withContext(Dispatchers.Default) {
                                            ProAdjustmentEngine.computeAutoAdjustments(src)
                                        }
                                        pushAdj(auto)
                                        activeTool = LrAdjustTool.LIGHT
                                    }
                                }
                            } else {
                                activeTool = tool
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Canvas(modifier = Modifier.size(20.dp)) {
                        drawLightroomToolIcon(tool, if (isActive) Color.White else Color(0xFFD6D6D6))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = tool.label,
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

        // 4. BOTTOM CONFIRM BAR (48dp, #121212): ✕ | Adjust | ✓
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(lrBottomBg)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clickable(onClick = onCancel),
                contentAlignment = Alignment.Center
            ) {
                PixelLabIcon(R.drawable.pl_cancel, "Cancel", Color(0xFFD6D6D6), Modifier.size(18.dp))
            }
            Text(
                text = if (title.contains("Image", true)) "Color Filters" else "Adjust",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clickable { onApply(adj) },
                contentAlignment = Alignment.Center
            ) {
                PixelLabIcon(R.drawable.pl_done, "Apply", lrBlue, Modifier.size(20.dp))
            }
        }
    }

    BackHandler(enabled = true) {
        when {
            showCurveOverlay -> showCurveOverlay = false
            colorOverlay != ColorSubOverlay.NONE -> colorOverlay = ColorSubOverlay.NONE
            else -> showBackConfirm = true
        }
    }

    if (showBackConfirm) {
        BackConfirmAlertDialog(
            onDismissCancel = { showBackConfirm = false },
            onConfirmBack = {
                showBackConfirm = false
                onCancel()
            }
        )
    }
}

private fun isToolEdited(tool: LrAdjustTool, a: ProAdjustments): Boolean = when (tool) {
    LrAdjustTool.AUTO -> false
    LrAdjustTool.MASKING -> a.localMasks.any { it.enabled && it.hasAdjustments() }
    LrAdjustTool.LIGHT -> a.exposure != 0f || a.contrast != 0f || a.highlights != 0f || a.shadows != 0f ||
        a.whites != 0f || a.blacks != 0f || a.hdrMode || !a.toneCurve.isIdentity()
    LrAdjustTool.COLOR -> a.isBnW || a.temperature != 0f || a.tint != 0f || a.vibrance != 0f ||
        a.saturation != 0f || a.hslMix.values.any { !it.isIdentity() } || !a.colorGrading.isIdentity()
    LrAdjustTool.BLUR -> a.blurAmount > 0f
    LrAdjustTool.EFFECTS -> a.texture != 0f || a.clarity != 0f || a.dehaze != 0f || a.vignette != 0f || a.grain > 0f
    LrAdjustTool.DETAIL -> a.sharpening > 0f || a.noiseReduction > 0f
    LrAdjustTool.OPTICS -> a.removeChromaticAberration || a.enableLensCorrections
    LrAdjustTool.PROFILES -> a.profileId != "none" && a.profileAmount > 0f
}

/**
 * Full-canvas 4x4 Tone Curve Overlay with clamped Fritsch-Carlson monotonic spline.
 * - Bottom channel selector dots: Master RGB (White), Red, Green, Blue + Reset + Done
 * - Touch-drag to add/move control points; drag off grid or double-tap interior point to remove
 */
@Composable
private fun FullCanvasToneCurveOverlay(
    toneCurve: ToneCurveConfig,
    activeChannel: CurveChannel,
    parametricMode: Boolean,
    onSelectChannel: (CurveChannel) -> Unit,
    onToggleParametric: () -> Unit,
    onReset: () -> Unit,
    onPointsChange: (List<CurvePoint>) -> Unit,
    onPointsCommit: () -> Unit,
    onDone: () -> Unit
) {
    val points = toneCurve.pointsFor(activeChannel)
    val lineColor = Color(activeChannel.colorInt)
    var boxSize by remember { mutableStateOf(IntSize(1, 1)) }
    var draggingIdx by remember { mutableIntStateOf(-1) }
    var removedDuringDrag by remember { mutableStateOf(false) }
    val currentPts by rememberUpdatedState(points)
    val currentChannel by rememberUpdatedState(activeChannel)
    val density = LocalDensity.current
    val hitRadiusPx = with(density) { 26.dp.toPx() }
    val dragOffMarginPx = with(density) { 28.dp.toPx() }
    var lastTapTimeMs by remember { mutableLongStateOf(0L) }
    var lastTapPointIdx by remember { mutableIntStateOf(-1) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x66000000))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top minimal hint + Reset / Done actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Drag to add/move • Double-tap or drag off to remove",
                color = Color(0xFFB8B8B8),
                fontSize = 10.5.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x881E1E1E))
                        .clickable(onClick = onReset)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PixelLabIcon(R.drawable.pl_reset_24, "Reset", Color(0xFFD6D6D6), Modifier.size(13.dp))
                    Text("Reset", color = Color(0xFFD6D6D6), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
                LrDonePill(onClick = onDone)
            }
        }

        // Clamped 4x4 Fritsch-Carlson Spline Grid
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 10.dp)
                .border(1.dp, Color(0xFF4A4A4A))
                .onSizeChanged { boxSize = it }
                .pointerInput(activeChannel) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val w = boxSize.width.toFloat().coerceAtLeast(1f)
                        val h = boxSize.height.toFloat().coerceAtLeast(1f)
                        val ptsNow = currentPts

                        var nearestIdx = -1
                        var nearestDist = hitRadiusPx
                        for (i in ptsNow.indices) {
                            val px = ptsNow[i].x * w
                            val py = (1f - ptsNow[i].y) * h
                            val d = hypot(down.position.x - px, down.position.y - py)
                            if (d < nearestDist) {
                                nearestDist = d
                                nearestIdx = i
                            }
                        }

                        var moved = false
                        removedDuringDrag = false
                        var activeIdx = nearestIdx
                        if (activeIdx < 0 && ptsNow.size < 14) {
                            val nx = (down.position.x / w).coerceIn(0.03f, 0.97f)
                            val ny = (1f - down.position.y / h).coerceIn(0f, 1f)
                            val tooClose = ptsNow.any { abs(it.x - nx) < 0.035f }
                            if (!tooClose) {
                                val next = (ptsNow + CurvePoint(nx, ny)).sortedBy { it.x }
                                activeIdx = next.indexOfFirst { abs(it.x - nx) < 0.001f && abs(it.y - ny) < 0.001f }
                                onPointsChange(next)
                            }
                        }
                        draggingIdx = activeIdx

                        while (true) {
                            val event = awaitPointerEvent()
                            val ch = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) {
                                ch.consume()
                                break
                            }
                            if (ch.positionChanged() && !removedDuringDrag) {
                                ch.consume()
                                if (hypot(ch.position.x - down.position.x, ch.position.y - down.position.y) > 4f) {
                                    moved = true
                                }
                                val idx = draggingIdx
                                val latestList = currentPts
                                if (idx in latestList.indices) {
                                    val isEndpoint = (idx == 0 || idx == latestList.lastIndex)
                                    val offGrid = !isEndpoint && latestList.size > 2 && (
                                        ch.position.y < -dragOffMarginPx ||
                                            ch.position.y > h + dragOffMarginPx ||
                                            ch.position.x < -dragOffMarginPx ||
                                            ch.position.x > w + dragOffMarginPx
                                        )
                                    if (offGrid) {
                                        val next = latestList.toMutableList()
                                        next.removeAt(idx)
                                        onPointsChange(next)
                                        draggingIdx = -1
                                        removedDuringDrag = true
                                    } else {
                                        val nx = if (idx == 0) 0f else if (idx == latestList.lastIndex) 1f else {
                                            val loX = (latestList[idx - 1].x + 0.03f).coerceIn(0f, 1f)
                                            val hiX = (latestList[idx + 1].x - 0.03f).coerceIn(loX, 1f)
                                            (ch.position.x / w).coerceIn(loX, hiX)
                                        }
                                        val ny = (1f - ch.position.y / h).coerceIn(0f, 1f)
                                        val next = latestList.toMutableList()
                                        next[idx] = CurvePoint(nx, ny)
                                        onPointsChange(next)
                                    }
                                }
                            }
                        }

                        // Double-tap an interior point to remove it
                        if (!moved && !removedDuringDrag && nearestIdx in 1 until currentPts.lastIndex && currentPts.size > 2) {
                            val now = System.currentTimeMillis()
                            if (lastTapPointIdx == nearestIdx && (now - lastTapTimeMs) < 340L) {
                                val next = currentPts.toMutableList()
                                next.removeAt(nearestIdx)
                                onPointsChange(next)
                                lastTapPointIdx = -1
                                lastTapTimeMs = 0L
                            } else {
                                lastTapPointIdx = nearestIdx
                                lastTapTimeMs = now
                            }
                        }
                        draggingIdx = -1
                        removedDuringDrag = false
                        onPointsCommit()
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val gridCol = Color(0x44FFFFFF)
                for (i in 1..3) {
                    val x = size.width * (i / 4f)
                    val y = size.height * (i / 4f)
                    drawLine(gridCol, Offset(x, 0f), Offset(x, size.height), 1f)
                    drawLine(gridCol, Offset(0f, y), Offset(size.width, y), 1f)
                }
                drawLine(Color(0x55AAAAAA), Offset(0f, size.height), Offset(size.width, 0f), 1f)

                CurveChannel.entries.forEach { otherCh ->
                    if (otherCh != activeChannel) {
                        val otherPts = toneCurve.pointsFor(otherCh)
                        if (otherPts != ToneCurveConfig.defaultCurve()) {
                            val oEval = ProAdjustmentEngine.buildFritschCarlsonEvaluator(otherPts)
                            val oPath = Path()
                            for (s in 0..64) {
                                val x = s / 64f
                                val y = oEval(x).coerceIn(0f, 1f)
                                val px = x * size.width
                                val py = (1f - y) * size.height
                                if (s == 0) oPath.moveTo(px, py) else oPath.lineTo(px, py)
                            }
                            drawPath(oPath, Color(otherCh.colorInt).copy(alpha = 0.35f), style = Stroke(1.3.dp.toPx()))
                        }
                    }
                }

                val evaluator = ProAdjustmentEngine.buildFritschCarlsonEvaluator(points)
                val samples = 96
                val curvePath = Path()
                for (s in 0..samples) {
                    val x = s / samples.toFloat()
                    val y = evaluator(x).coerceIn(0f, 1f)
                    val px = x * size.width
                    val py = (1f - y) * size.height
                    if (s == 0) curvePath.moveTo(px, py) else curvePath.lineTo(px, py)
                }
                drawPath(curvePath, lineColor, style = Stroke(2.2.dp.toPx()))

                points.forEachIndexed { idx, pt ->
                    val center = Offset(pt.x.coerceIn(0f, 1f) * size.width, (1f - pt.y.coerceIn(0f, 1f)) * size.height)
                    val isDragging = idx == draggingIdx
                    val r = if (isDragging) 8.5.dp.toPx() else 6.5.dp.toPx()
                    drawCircle(Color(0xFF161616), radius = r, center = center)
                    drawCircle(lineColor, radius = r, center = center, style = Stroke(if (isDragging) 2.6.dp.toPx() else 2.dp.toPx()))
                }
            }
        }

        // Bottom Channel Selector Dots: Master RGB (White), Red, Green, Blue + Parametric toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xCC161616))
                    .border(1.dp, Color(0xFF333333), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (parametricMode) Color(0xFF3A3A3A) else Color(0xFF222222))
                        .border(1.dp, if (parametricMode) Color.White else Color(0xFF555555), CircleShape)
                        .clickable(onClick = onToggleParametric),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(LumaLabIcons.Curve, "Parametric", tint = Color.White, modifier = Modifier.size(16.dp))
                }

                CurveChannel.entries.forEach { ch ->
                    val sel = activeChannel == ch
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(ch.colorInt))
                            .border(
                                width = if (sel) 2.dp else 1.dp,
                                color = if (sel) Color(0xFF2680EB) else Color(0x66FFFFFF),
                                shape = CircleShape
                            )
                            .clickable { onSelectChannel(ch) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (sel) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (ch == CurveChannel.LUMA) Color(0xFF161616) else Color.White)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveHistogramBox(
    hist: Array<IntArray>,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(136.dp)
            .height(64.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xB3000000))
            .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(4.dp))
            .padding(4.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val maxVal = hist.flatMap { it.toList() }.maxOrNull()?.coerceAtLeast(1) ?: 1
            val colors = listOf(Color(0xAAFFFFFF), Color(0x99EF4444), Color(0x9922C55E), Color(0x993B82F6))
            for (ch in 0..3) {
                val bins = hist[ch]
                val p = Path()
                p.moveTo(0f, size.height)
                for (i in bins.indices) {
                    val x = (i / (bins.size - 1).coerceAtLeast(1).toFloat()) * size.width
                    val y = size.height - (bins[i].toFloat() / maxVal).coerceIn(0f, 1f) * size.height
                    p.lineTo(x, y)
                }
                p.lineTo(size.width, size.height)
                p.close()
                drawPath(p, colors[ch])
            }
        }
    }
}

@Composable
private fun LrGradingTouchWheel(
    hue: Float,
    sat: Float,
    onPick: (Float, Float) -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    var sz by remember { mutableStateOf(IntSize.Zero) }
    fun handle(pos: Offset) {
        val cx = sz.width / 2f; val cy = sz.height / 2f
        val r = (minOf(cx, cy) - 6f).coerceAtLeast(1f)
        val dx = pos.x - cx; val dy = pos.y - cy
        val ang = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        onPick(((ang % 360f) + 360f) % 360f, (hypot(dx, dy) / r).coerceIn(0f, 1f))
    }
    Canvas(
        modifier = modifier
            .onSizeChanged { sz = it }
            .pointerInput(Unit) { detectTapGestures { handle(it); onFinished() } }
            .pointerInput(Unit) {
                detectDragGestures(onDragEnd = onFinished, onDragCancel = onFinished) { ch, _ ->
                    ch.consume(); handle(ch.position)
                }
            }
    ) {
        val cx = size.width / 2f; val cy = size.height / 2f
        val r = (size.minDimension / 2f - 6f).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red), Offset(cx, cy)),
            radius = r, center = Offset(cx, cy)
        )
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0xFF444444), Color.Transparent), Offset(cx, cy), r),
            radius = r, center = Offset(cx, cy)
        )
        val rad = Math.toRadians(hue.toDouble())
        val px = cx + (cos(rad) * sat * r).toFloat()
        val py = cy + (sin(rad) * sat * r).toFloat()
        drawCircle(Color.White, 6.dp.toPx(), Offset(px, py), style = Stroke(2.dp.toPx()))
    }
}

@Composable
private fun LrColorChip(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    @DrawableRes drawableRes: Int? = null,
    vectorIcon: ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) Color(0xFF3A3A3A) else Color(0xFF242424))
            .border(1.dp, if (active) Color(0xFF2680EB) else Color(0xFF3D3D3D), RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        val tint = if (active) Color.White else Color(0xFFD6D6D6)
        if (drawableRes != null) {
            PixelLabIcon(drawableRes, null, tint, Modifier.size(13.dp))
            Spacer(Modifier.width(5.dp))
        } else if (vectorIcon != null) {
            Icon(vectorIcon, null, tint = tint, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = label,
            color = tint,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
private fun LrDonePill(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, Color(0xFF888888), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        PixelLabIcon(R.drawable.pl_done, null, Color.White, Modifier.size(13.dp))
        Text("Done", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun LrToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color(0xFFD6D6D6), fontSize = 13.sp)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF2680EB),
                uncheckedThumbColor = Color(0xFF999999),
                uncheckedTrackColor = Color(0xFF2C2C2C)
            )
        )
    }
}

private fun DrawScope.drawLightroomToolIcon(tool: LrAdjustTool, tint: Color) {
    val w = size.width; val h = size.height
    val cx = w / 2f; val cy = h / 2f
    val st = Stroke(width = 1.6.dp.toPx())
    when (tool) {
        LrAdjustTool.MASKING -> {
            drawCircle(tint, w * 0.22f, Offset(cx, cy))
            for (i in 0 until 12) {
                val rad = Math.toRadians(i * 30.0)
                drawCircle(tint, 1.3.dp.toPx(), Offset(cx + (cos(rad) * w * 0.39f).toFloat(), cy + (sin(rad) * h * 0.39f).toFloat()))
            }
        }
        LrAdjustTool.AUTO -> {
            drawRect(tint, Offset(w * 0.15f, h * 0.2f), Size(w * 0.65f, h * 0.65f), style = st)
            drawCircle(tint, 2.dp.toPx(), Offset(w * 0.82f, h * 0.22f))
            drawLine(tint, Offset(w * 0.22f, h * 0.72f), Offset(w * 0.45f, h * 0.46f), st.width)
            drawLine(tint, Offset(w * 0.45f, h * 0.46f), Offset(w * 0.72f, h * 0.72f), st.width)
        }
        LrAdjustTool.LIGHT -> {
            drawCircle(tint, w * 0.2f, Offset(cx, cy), style = st)
            for (i in 0 until 8) {
                val rad = Math.toRadians(i * 45.0)
                drawLine(
                    tint,
                    Offset(cx + (cos(rad) * w * 0.29f).toFloat(), cy + (sin(rad) * h * 0.29f).toFloat()),
                    Offset(cx + (cos(rad) * w * 0.44f).toFloat(), cy + (sin(rad) * h * 0.44f).toFloat()),
                    st.width
                )
            }
        }
        LrAdjustTool.COLOR -> {
            drawCircle(tint, w * 0.16f, Offset(cx, h * 0.74f), style = st)
            drawLine(tint, Offset(cx, h * 0.16f), Offset(cx, h * 0.58f), st.width * 1.4f)
            drawLine(tint, Offset(cx + w * 0.14f, h * 0.26f), Offset(cx + w * 0.24f, h * 0.26f), st.width)
            drawLine(tint, Offset(cx + w * 0.14f, h * 0.42f), Offset(cx + w * 0.24f, h * 0.42f), st.width)
        }
        LrAdjustTool.BLUR -> {
            val drop = Path().apply {
                moveTo(cx, h * 0.12f)
                cubicTo(w * 0.85f, h * 0.52f, w * 0.82f, h * 0.88f, cx, h * 0.88f)
                cubicTo(w * 0.18f, h * 0.88f, w * 0.15f, h * 0.52f, cx, h * 0.12f)
                close()
            }
            drawPath(drop, tint)
        }
        LrAdjustTool.EFFECTS -> {
            drawRect(tint, Offset(w * 0.16f, h * 0.16f), Size(w * 0.68f, h * 0.68f), style = st)
            drawCircle(tint, w * 0.18f, Offset(cx, cy), style = st)
        }
        LrAdjustTool.DETAIL -> {
            val tri = Path().apply {
                moveTo(cx, h * 0.16f)
                lineTo(w * 0.86f, h * 0.84f)
                lineTo(w * 0.14f, h * 0.84f)
                close()
            }
            drawPath(tri, tint)
        }
        LrAdjustTool.OPTICS -> {
            drawCircle(tint, w * 0.36f, Offset(cx, cy), style = st)
            drawCircle(tint, w * 0.18f, Offset(cx, cy), style = st)
        }
        LrAdjustTool.PROFILES -> {
            val sz = w * 0.28f
            drawRect(tint, Offset(w * 0.16f, h * 0.16f), Size(sz, sz), style = st)
            drawRect(tint, Offset(w * 0.56f, h * 0.16f), Size(sz, sz), style = st)
            drawRect(tint, Offset(w * 0.16f, h * 0.56f), Size(sz, sz), style = st)
            drawRect(tint, Offset(w * 0.56f, h * 0.56f), Size(sz, sz), style = st)
        }
    }
}
