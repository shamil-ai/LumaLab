package org.lumalab.app

import android.app.Activity
import android.content.Intent
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.Surface
import android.view.TextureView
import androidx.lifecycle.ViewModelProvider
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import androidx.core.content.IntentCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lumalab.app.engine.AutoSaveManager
import org.lumalab.app.engine.BitmapUtils
import org.lumalab.app.engine.CanvasRenderer
import org.lumalab.app.engine.ExportManager
import org.lumalab.app.engine.GitHubAutoUpdater
import org.lumalab.app.engine.GitHubReleaseUpdate
import org.lumalab.app.engine.GpuTextureLimits
import org.lumalab.app.engine.LumaAnalytics
import org.lumalab.app.engine.PixelLabStorage
import org.lumalab.app.engine.UpdateCheckResult
import org.lumalab.app.model.*
import org.lumalab.app.state.BatchToolMode
import org.lumalab.app.state.ImportTarget
import org.lumalab.app.state.LumaUiState
import org.lumalab.app.state.LumaViewModel
import org.lumalab.app.state.PastePlacementMode
import org.lumalab.app.state.ToolKey
import org.lumalab.app.ui.canvas.CanvasWorkspace
import org.lumalab.app.ui.components.*
import org.lumalab.app.ui.dialogs.LumaProSuiteHost
import org.lumalab.app.ui.dialogs.ProSuiteDialogType
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.theme.LumaColors
import org.lumalab.app.ui.theme.LumaLabTheme
import org.lumalab.app.ui.theme.PixelLabDialogBox
import org.lumalab.app.ui.theme.PixelLabFlatButton
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val incomingPlpUriState = mutableStateOf<Uri?>(null)

    private fun extractPlpUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractPlpUri(intent)?.let { incomingPlpUriState.value = it }
    }

    override fun onResume() {
        super.onResume()
        LumaAnalytics.onAppResume(applicationContext)
    }

    override fun onPause() {
        LumaAnalytics.onAppPause()
        super.onPause()
    }

    override fun onStop() {
        LumaAnalytics.onAppStop()
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        runCatching { org.lumalab.app.engine.DeviceTierManager.onTrimMemory(level) }
    }

    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.isCtrlPressed) {
            val vm = ViewModelProvider(this)[LumaViewModel::class.java]
            when (event.keyCode) {
                KeyEvent.KEYCODE_Z -> {
                    if (event.isShiftPressed) vm.redo() else vm.undo()
                    return true
                }
                KeyEvent.KEYCODE_Y -> {
                    vm.redo()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractPlpUri(intent)?.let { incomingPlpUriState.value = it }

        val crashMsgState = mutableStateOf<String?>(null)
        if (!crashHandlerInstalled) {
            crashHandlerInstalled = true
            val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { t, e ->
                LumaAnalytics.recordUncaughtCrash(applicationContext, e)
                crashMsgState.value = e.stackTraceToString().take(1800)
                defaultHandler?.uncaughtException(t, e)
            }
        }
        LumaAnalytics.initAndStartSession(applicationContext)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK)
        )
        setContent {
            LumaLabTheme {
                val vm: LumaViewModel = viewModel()
                val isSplashFinished by remember(vm) {
                    vm.ui.map { it.isSplashFinished }.distinctUntilChanged()
                }.collectAsState(initial = vm.ui.value.isSplashFinished)
                Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                    if (!isSplashFinished) {
                        SplashIntroOverlay(
                            onFinished = { vm.markSplashFinished() }
                        )
                    } else {
                        LumaLabScreen(
                            isSplashFinished = true,
                            crashMessage = crashMsgState.value,
                            onDismissCrash = { crashMsgState.value = null },
                            incomingPlpUri = incomingPlpUriState.value,
                            onConsumedIncomingPlp = { incomingPlpUriState.value = null },
                            vm = vm
                        )
                    }
                    LaunchedEffect(isSplashFinished) {
                        if (!isSplashFinished) return@LaunchedEffect
                        val appCtx = this@MainActivity.applicationContext
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            runCatching {
                                org.lumalab.app.engine.FontManager.listBundledFonts(appCtx)
                                org.lumalab.app.engine.FontManager.loadCachedCustomFontsIndex(appCtx)
                                org.lumalab.app.engine.AssetCacheManager.ensureCatalogLoadedAsync(appCtx)
                                org.lumalab.app.engine.BundledAssetManager.loadStickers(appCtx)
                                org.lumalab.app.engine.BundledAssetManager.loadBackgrounds(appCtx)
                                org.lumalab.app.engine.BundledAssetManager.loadTextStyles(appCtx)
                                org.lumalab.app.engine.BundledAssetManager.loadPresets(appCtx)
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        @Volatile
        private var crashHandlerInstalled = false
    }
}

@Composable
private fun SplashIntroOverlay(onFinished: () -> Unit) {
    val context = LocalContext.current
    val hasStarted = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val hasFinished = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val hasFallbackTriggered = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val mediaPlayerRef = remember { mutableStateOf<MediaPlayer?>(null) }
    val surfaceRef = remember { mutableStateOf<Surface?>(null) }
    var videoAspectRatio by remember { mutableFloatStateOf(16f / 9f) }
    var isVideoRenderingStarted by remember { mutableStateOf(false) }
    var showFallbackLogo by remember { mutableStateOf(false) }
    var adaptiveWatchdogMs by remember { mutableLongStateOf(3200L) }
    val splashStartUptimeMs = remember { android.os.SystemClock.uptimeMillis() }
    val fallbackAlpha = remember { androidx.compose.animation.core.Animatable(0f) }
    val instantLogoAlpha by animateFloatAsState(
        targetValue = if (isVideoRenderingStarted) 0f else 1f,
        animationSpec = tween(160),
        label = "instant_splash_logo"
    )
    val videoAlpha by animateFloatAsState(
        targetValue = if (isVideoRenderingStarted) 1f else 0f,
        animationSpec = tween(140),
        label = "splash_video_fade"
    )

    fun finishSplash() {
        if (hasFinished.compareAndSet(false, true)) {
            onFinished()
        }
    }

    fun triggerCodecFallback() {
        if (!hasFinished.get() && hasFallbackTriggered.compareAndSet(false, true)) {
            runCatching { mediaPlayerRef.value?.setSurface(null) }
            runCatching { mediaPlayerRef.value?.release() }
            mediaPlayerRef.value = null
            showFallbackLogo = true
        }
    }

    fun startVideoOnSurface(st: SurfaceTexture) {
        if (!hasStarted.compareAndSet(false, true)) return
        runCatching {
            val surface = Surface(st)
            surfaceRef.value = surface
            val afd = context.resources.openRawResourceFd(R.raw.logo_animation)
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build()
                )
                isLooping = false
                setVolume(0f, 0f)
                setSurface(surface)
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                setOnVideoSizeChangedListener { _, w, h ->
                    if (w > 0 && h > 0) {
                        videoAspectRatio = (w.toFloat() / h.toFloat()).coerceIn(0.4f, 3.0f)
                    }
                }
                setOnInfoListener { _, what, _ ->
                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                        isVideoRenderingStarted = true
                    }
                    false
                }
                setOnPreparedListener { player ->
                    val vw = player.videoWidth
                    val vh = player.videoHeight
                    if (vw > 0 && vh > 0) {
                        videoAspectRatio = (vw.toFloat() / vh.toFloat()).coerceIn(0.4f, 3.0f)
                    }
                    val durMs = runCatching { player.duration }.getOrDefault(0)
                    if (durMs > 0) {
                        adaptiveWatchdogMs = (durMs + 800L).coerceIn(1500L, 4200L)
                    }
                    // logo_animation.mp4 is pre-compressed with 1.5x speed baked in (~2.99s); play natively at 1.0f (no static pre-flash)
                    runCatching { player.start() }.onFailure { triggerCodecFallback() }
                }
                setOnCompletionListener { finishSplash() }
                setOnErrorListener { _, _, _ ->
                    triggerCodecFallback()
                    true
                }
                prepareAsync()
            }
            mediaPlayerRef.value = mp
        }.onFailure {
            triggerCodecFallback()
        }
    }

    // Consume back press cleanly during splash so user never exits prematurely
    androidx.activity.compose.BackHandler(enabled = true) {}

    // Crisp 700ms centered app logo fade fallback if codec fails on an OEM device
    LaunchedEffect(showFallbackLogo) {
        if (showFallbackLogo) {
            fallbackAlpha.animateTo(1f, tween(220))
            delay(280L)
            fallbackAlpha.animateTo(0f, tween(200))
            finishSplash()
        }
    }

    // 3.5s safety watchdog so splash never hangs on OEM devices
    LaunchedEffect(adaptiveWatchdogMs, showFallbackLogo) {
        if (showFallbackLogo) return@LaunchedEffect
        val elapsed = (android.os.SystemClock.uptimeMillis() - splashStartUptimeMs).coerceAtLeast(0L)
        val remaining = (adaptiveWatchdogMs - elapsed).coerceAtLeast(50L)
        delay(remaining)
        finishSplash()
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { mediaPlayerRef.value?.setSurface(null) }
            runCatching { mediaPlayerRef.value?.stop() }
            runCatching { mediaPlayerRef.value?.release() }
            mediaPlayerRef.value = null
            runCatching { surfaceRef.value?.release() }
            surfaceRef.value = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        if (showFallbackLogo) {
            Image(
                painter = androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = "LumaLab",
                modifier = Modifier
                    .size(116.dp)
                    .graphicsLayer { alpha = fallbackAlpha.value }
            )
        } else {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth(0.62f)
                    .aspectRatio(videoAspectRatio)
                    .graphicsLayer { alpha = videoAlpha },
                factory = { ctx ->
                    TextureView(ctx).apply {
                        isOpaque = true
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                                startVideoOnSurface(st)
                            }

                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit

                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                runCatching { mediaPlayerRef.value?.setSurface(null) }
                                runCatching { mediaPlayerRef.value?.release() }
                                mediaPlayerRef.value = null
                                runCatching { surfaceRef.value?.release() }
                                surfaceRef.value = null
                                return true
                            }

                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
                                if (!isVideoRenderingStarted && mediaPlayerRef.value?.isPlaying == true) {
                                    isVideoRenderingStarted = true
                                }
                            }
                        }
                        // Guard against SurfaceTexture already being available before listener attach
                        if (isAvailable) {
                            surfaceTexture?.let { startVideoOnSurface(it) }
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun BoxScope.LumaEditorFullScreenToolsOverlay(
    project: ProjectState,
    ui: LumaUiState,
    vm: LumaViewModel
) {
    val context = LocalContext.current

    // FULL-SCREEN LIGHTROOM PRO ADJUSTMENTS EDITOR
    if (ui.showProAdjustSheet) {
        val targetSel = if (ui.proAdjustForLayer) project.selectedLayer else null
        val originalAdj = remember(ui.showProAdjustSheet, ui.proAdjustForLayer, targetSel?.id) {
            when (targetSel) {
                is ImageLayer -> targetSel.adjustments
                is ShapeLayer -> targetSel.adjustments
                is TextLayer -> targetSel.adjustments
                else -> project.globalEffects.proAdjustments
            }
        }
        val sampleBmp = ui.adjustmentPreviewBitmap ?: remember(ui.showProAdjustSheet, ui.proAdjustForLayer, targetSel?.id) {
            CanvasRenderer.prepareAdjustmentPreviewBitmap(project, ui.proAdjustForLayer)
        }
        fun applyLayerOrGlobalAdj(next: ProAdjustments) {
            if (ui.proAdjustForLayer) {
                when (targetSel) {
                    is ImageLayer -> vm.updateSelectedImage(false) { it.copy(adjustments = next) }
                    is ShapeLayer -> vm.updateSelectedShape(false) { it.copy(adjustments = next) }
                    is TextLayer -> vm.updateSelectedText(false) { it.copy(adjustments = next) }
                    else -> Unit
                }
            } else {
                vm.updateGlobalEffects(false) { it.copy(proAdjustments = next) }
            }
        }
        ProAdjustOverlay(
            title = if (ui.proAdjustForLayer) "Layer Pro Adjustments" else "Global Pro Adjustments",
            initialAdjustments = originalAdj,
            sampleBitmap = sampleBmp,
            onLiveUpdate = { next -> applyLayerOrGlobalAdj(next) },
            onApply = { next ->
                applyLayerOrGlobalAdj(next)
                vm.endGestureBatch()
                vm.closeProAdjust()
            },
            onCancel = {
                applyLayerOrGlobalAdj(originalAdj)
                vm.endGestureBatch()
                vm.closeProAdjust()
            }
        )
    }

    // FULL-SCREEN CLASSIC PIXELLAB ERASER
    if (ui.showEraseEditor) {
        val imgLayer = project.selectedLayer as? ImageLayer
        if (imgLayer != null) {
            val fullDim = remember { GpuTextureLimits.maxTextureSize.coerceIn(2048, 4096) }
            val srcBmp by produceState<android.graphics.Bitmap?>(
                initialValue = BitmapUtils.getCachedBitmap(imgLayer.imagePath, fullDim, allowSyncDecode = false),
                key1 = imgLayer.imagePath,
                key2 = fullDim
            ) {
                value = withContext(Dispatchers.IO) {
                    BitmapUtils.getCachedBitmap(imgLayer.imagePath, fullDim, allowSyncDecode = true)
                }
            }
            val bmpReady = srcBmp
            if (bmpReady != null && !bmpReady.isRecycled) {
                FullScreenEraserEditor(
                    sourceBitmap = bmpReady,
                    onDone = { edited -> vm.commitEditedImageBitmap(imgLayer.id, edited) },
                    onCancel = { vm.setDialogFlags(showEraseEditor = false) }
                )
            } else {
                Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
        } else {
            vm.setDialogFlags(showEraseEditor = false)
        }
    }

    // FULL-SCREEN LIGHTROOM MODERN ERASE (Remove / Heal / Clone)
    if (ui.showModernEraseEditor) {
        val imgLayer = project.selectedLayer as? ImageLayer
        if (imgLayer != null) {
            val fullDim = remember { GpuTextureLimits.maxTextureSize.coerceIn(2048, 4096) }
            val srcBmp by produceState<android.graphics.Bitmap?>(
                initialValue = BitmapUtils.getCachedBitmap(imgLayer.imagePath, fullDim, allowSyncDecode = false),
                key1 = imgLayer.imagePath,
                key2 = fullDim
            ) {
                value = withContext(Dispatchers.IO) {
                    BitmapUtils.getCachedBitmap(imgLayer.imagePath, fullDim, allowSyncDecode = true)
                }
            }
            val bmpReady = srcBmp
            if (bmpReady != null && !bmpReady.isRecycled) {
                ModernEraseScreen(
                    sourceBitmap = bmpReady,
                    onDone = { edited -> vm.commitEditedImageBitmap(imgLayer.id, edited) },
                    onCancel = { vm.setDialogFlags(showModernEraseEditor = false) }
                )
            } else {
                Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
        } else {
            vm.setDialogFlags(showModernEraseEditor = false)
        }
    }

    val shareIntent = ui.pendingSvgShareIntent
    if (shareIntent != null && ui.svgSavedLabel != null) {
        LaunchedEffect(ui.svgSavedLabel) {
            delay(6000)
            vm.dismissSvgShareBanner()
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 60.dp, start = 16.dp, end = 16.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xEE181818))
                .border(1.dp, Color(0xFF737373), RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(LumaLabIcons.VectorPenNodes, null, tint = Color.White, modifier = Modifier.size(16.dp))
            Text(
                text = "Saved ${(ui.svgSavedLabel ?: "").substringAfterLast('/')}",
                color = Color.White,
                fontSize = 11.5.sp,
                modifier = Modifier.weight(1f, fill = false)
            )
            Text(
                text = "SHARE",
                color = Color(0xFFE5E5E5),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clickable {
                        vm.dismissSvgShareBanner()
                        context.startActivity(Intent.createChooser(shareIntent, "Share Vector .SVG"))
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Icon(
                imageVector = LumaLabIcons.Close,
                contentDescription = "Dismiss",
                tint = LumaColors.TextSecondary,
                modifier = Modifier.size(14.dp).clickable { vm.dismissSvgShareBanner() }
            )
        }
    }

    if (ui.isBusy) {
        val prog = ui.operationProgress
        Box(
            modifier = Modifier.fillMaxSize().background(Color(0x99000000)).padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            if (prog != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF151821))
                        .border(1.dp, Color(0xFF2D3748), RoundedCornerShape(10.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(prog.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("${(prog.fraction * 100f).roundToInt()}%", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    LinearProgressIndicator(
                        progress = { prog.fraction.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                        color = Color(0xFFE5E5E5),
                        trackColor = Color(0xFF262626)
                    )
                    Text(prog.step, color = LumaColors.TextSecondary, fontSize = 11.5.sp, maxLines = 2)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        PixelLabFlatButton("Cancel", false, icon = LumaLabIcons.Close) {
                            vm.cancelActiveIoOperation()
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1A1A1A))
                        .border(1.dp, Color(0xFF333333), RoundedCornerShape(12.dp))
                        .padding(horizontal = 22.dp, vertical = 18.dp),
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
                        text = "Processing...",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
fun LumaLabScreen(
    isSplashFinished: Boolean = true,
    crashMessage: String? = null,
    onDismissCrash: () -> Unit = {},
    incomingPlpUri: Uri? = null,
    onConsumedIncomingPlp: () -> Unit = {},
    vm: LumaViewModel = viewModel()
) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val clipboardSummary by vm.clipboardSummary.collectAsState()
    val canUndoBatchAlign by vm.canUndoBatchAlign.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var replaceLayerId by remember { mutableStateOf<String?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var selectedBezierIndex by remember { mutableStateOf<Int?>(null) }

    val galleryLayerPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val targetReplace = replaceLayerId
        replaceLayerId = null
        if (uri != null) vm.stageImageImportForCrop(uri, ImportTarget.LAYER, targetReplace)
    }

    val bgGalleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.stageImageImportForCrop(uri, ImportTarget.BACKGROUND)
    }

    val texturePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.stageImageImportForCrop(uri, ImportTarget.TEXTURE)
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) vm.stageImageImportForCrop(uri, ImportTarget.BACKGROUND)
    }

    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importCustomFont(uri)
    }

    val fontFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.importFontsFromFolder(uri)
    }

    val plpImportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            } catch (_: Throwable) {
            }
            LumaAnalytics.trackEvent("import_project", "uri")
            vm.importProjectFile(uri)
        }
    }

    LaunchedEffect(Unit) {
        if (PixelLabStorage.hasAllFilesAccess(context)) {
            PixelLabStorage.ensureLumaLabDirs(context)
            vm.refreshLibraries()
        } else {
            vm.setShowStoragePermissionDialog(true)
        }
    }

    LaunchedEffect(incomingPlpUri) {
        if (incomingPlpUri != null) {
            vm.importSharedPlpUri(incomingPlpUri)
            onConsumedIncomingPlp()
        }
    }

    var pendingStorageAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val manageStorageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.refreshLibraries(force = true)
        val next = pendingStorageAction
        pendingStorageAction = null
        if (PixelLabStorage.hasAllFilesAccess(context)) {
            next?.invoke()
        }
    }

    fun ensurePixelLabAccessThen(action: () -> Unit) {
        if (PixelLabStorage.hasAllFilesAccess(context)) {
            vm.refreshLibraries()
            action()
        } else {
            pendingStorageAction = action
            vm.setShowStoragePermissionDialog(true)
        }
    }

    // Auto-update state (GitHub Releases)
    var availableUpdate by remember { mutableStateOf<GitHubReleaseUpdate?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var updateDialogMode by remember { mutableStateOf<UpdateDialogMode>(UpdateDialogMode.Prompt) }
    var downloadedApkFile by remember { mutableStateOf<java.io.File?>(null) }
    var pendingInstallPermission by remember { mutableStateOf(false) }
    var updateCheckInFlight by remember { mutableStateOf(false) }
    var autoCheckUpdatesEnabled by remember { mutableStateOf(GitHubAutoUpdater.isAutoCheckEnabled(context)) }
    var updateCheckStatusText by remember {
        mutableStateOf(
            if (GitHubAutoUpdater.isNetworkAvailable(context)) {
                "Ready • v${BuildConfig.VERSION_NAME}"
            } else {
                "Offline • v${BuildConfig.VERSION_NAME}"
            }
        )
    }
    var lastOnlineCheckEpochMs by remember { mutableStateOf(0L) }
    var wasOfflineSinceLastCheck by remember { mutableStateOf(!GitHubAutoUpdater.isNetworkAvailable(context)) }
    var dismissedSessionUpdateKeys by remember { mutableStateOf(emptySet<String>()) }
    var updateDownloadJob by remember { mutableStateOf<Job?>(null) }
    val autoRecheckIntervalMs = 30L * 60L * 1000L

    // Back-press confirmation dialog states
    var showToolBackConfirm by remember { mutableStateOf(false) }
    var showExitEditorConfirm by remember { mutableStateOf(false) }
    var activeProSuiteDialog by remember { mutableStateOf(ProSuiteDialogType.NONE) }

    fun runUpdateCheck(manual: Boolean) {
        if (!manual && !autoCheckUpdatesEnabled) return
        if (updateCheckInFlight) return
        if (!manual && showUpdateDialog) return
        updateCheckInFlight = true
        updateCheckStatusText = "Checking for updates..."
        scope.launch {
            try {
                when (val res = GitHubAutoUpdater.checkForUpdates(context, manualCheck = manual)) {
                    is UpdateCheckResult.UpdateAvailable -> {
                        lastOnlineCheckEpochMs = System.currentTimeMillis()
                        wasOfflineSinceLastCheck = false
                        updateCheckStatusText = "Update available: ${res.update.tagName}"
                        val sessionKey = GitHubAutoUpdater.updateSessionKey(res.update)
                        if (manual || sessionKey !in dismissedSessionUpdateKeys) {
                            availableUpdate = res.update
                            updateDialogMode = UpdateDialogMode.Prompt
                            showUpdateDialog = true
                        }
                    }
                    UpdateCheckResult.UpToDate -> {
                        lastOnlineCheckEpochMs = System.currentTimeMillis()
                        wasOfflineSinceLastCheck = false
                        updateCheckStatusText = "Up to date (v${BuildConfig.VERSION_NAME})"
                        if (manual) vm.showMessage("You're on the latest version (v${BuildConfig.VERSION_NAME})")
                    }
                    is UpdateCheckResult.Error -> {
                        if (!GitHubAutoUpdater.isNetworkAvailable(context)) {
                            wasOfflineSinceLastCheck = true
                            updateCheckStatusText = "Offline • v${BuildConfig.VERSION_NAME}"
                        } else {
                            updateCheckStatusText = res.message
                        }
                        if (manual) vm.showMessage(res.message)
                    }
                }
            } finally {
                updateCheckInFlight = false
            }
        }
    }

    fun toggleAutoCheckUpdates() {
        val next = !autoCheckUpdatesEnabled
        autoCheckUpdatesEnabled = next
        GitHubAutoUpdater.setAutoCheckEnabled(context, next)
        vm.showMessage(if (next) "Auto-Check Updates ON" else "Auto-Check Updates OFF")
        if (next && GitHubAutoUpdater.isNetworkAvailable(context)) {
            val now = System.currentTimeMillis()
            if (wasOfflineSinceLastCheck || lastOnlineCheckEpochMs == 0L || (now - lastOnlineCheckEpochMs) > autoRecheckIntervalMs) {
                runUpdateCheck(manual = false)
            }
        }
    }

    fun startUpdateDownload(update: GitHubReleaseUpdate) {
        updateDownloadJob?.cancel()
        updateDialogMode = UpdateDialogMode.Downloading(
            org.lumalab.app.engine.ApkDownloadProgress(
                downloadedBytes = 0L,
                totalBytes = if (update.isDeltaPatch && update.patchSizeBytes > 0L) update.patchSizeBytes else update.assetSizeBytes,
                statusText = if (update.isDeltaPatch) "Downloading smart update..." else "Downloading ${update.assetName}..."
            )
        )
        updateDownloadJob = scope.launch {
            val res = GitHubAutoUpdater.downloadUpdateApk(context, update) { progress ->
                scope.launch(Dispatchers.Main) {
                    if (updateDialogMode is UpdateDialogMode.Downloading) {
                        updateDialogMode = UpdateDialogMode.Downloading(progress)
                    }
                }
            }
            res.onSuccess { apkFile ->
                downloadedApkFile = apkFile
                GitHubAutoUpdater.markPendingInstall(context, update)
                if (GitHubAutoUpdater.canRequestPackageInstalls(context)) {
                    showUpdateDialog = false
                    if (!GitHubAutoUpdater.launchApkInstaller(context, apkFile)) {
                        updateDialogMode = UpdateDialogMode.Error("Could not open package installer")
                        showUpdateDialog = true
                    }
                } else {
                    pendingInstallPermission = true
                    updateDialogMode = UpdateDialogMode.NeedsInstallPermission
                }
            }.onFailure { err ->
                if (err !is kotlinx.coroutines.CancellationException) {
                    updateDialogMode = UpdateDialogMode.Error(err.message ?: "Download failed")
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (GitHubAutoUpdater.isNetworkAvailable(context)) {
            if (autoCheckUpdatesEnabled) {
                runUpdateCheck(manual = false)
            }
        } else {
            wasOfflineSinceLastCheck = true
            updateCheckStatusText = "Offline • v${BuildConfig.VERSION_NAME}"
        }
    }

    DisposableEffect(context) {
        val cb = GitHubAutoUpdater.registerNetworkAvailableCallback(
            context = context,
            onConnected = {
                scope.launch(Dispatchers.Main) {
                    val now = System.currentTimeMillis()
                    val stale = lastOnlineCheckEpochMs == 0L || (now - lastOnlineCheckEpochMs) > autoRecheckIntervalMs
                    if (autoCheckUpdatesEnabled && (wasOfflineSinceLastCheck || stale)) {
                        runUpdateCheck(manual = false)
                    }
                }
            },
            onDisconnected = {
                scope.launch(Dispatchers.Main) {
                    wasOfflineSinceLastCheck = true
                    if (!updateCheckInFlight) {
                        updateCheckStatusText = "Offline • v${BuildConfig.VERSION_NAME}"
                    }
                }
            }
        )
        onDispose { GitHubAutoUpdater.unregisterNetworkCallback(context, cb) }
    }

    // Auto-refresh libraries & phone fonts whenever user returns from Settings/Storage Access
    val lifecycleOwner = context as? androidx.lifecycle.LifecycleOwner
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
                vm.saveAutosaveNow()
            } else if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                if (PixelLabStorage.hasAllFilesAccess(context)) {
                    PixelLabStorage.ensureLumaLabDirs(context)
                }
                vm.refreshLibraries()
                val apk = downloadedApkFile
                if (pendingInstallPermission && apk != null && GitHubAutoUpdater.canRequestPackageInstalls(context)) {
                    pendingInstallPermission = false
                    showUpdateDialog = false
                    GitHubAutoUpdater.launchApkInstaller(context, apk)
                } else {
                    val netNow = GitHubAutoUpdater.isNetworkAvailable(context)
                    if (!netNow) {
                        wasOfflineSinceLastCheck = true
                        if (!updateCheckInFlight) {
                            updateCheckStatusText = "Offline • v${BuildConfig.VERSION_NAME}"
                        }
                    } else if (autoCheckUpdatesEnabled) {
                        val now = System.currentTimeMillis()
                        val stale = lastOnlineCheckEpochMs == 0L || (now - lastOnlineCheckEpochMs) > autoRecheckIntervalMs
                        if (wasOfflineSinceLastCheck || stale) {
                            runUpdateCheck(manual = false)
                        }
                    }
                }
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    LaunchedEffect(
        ui.showAiStudioDialog,
        ui.showEraseEditor,
        ui.showModernEraseEditor,
        ui.showProjectBrowserDialog,
        ui.showExportSheet
    ) {
        val screenName = when {
            ui.showAiStudioDialog -> "AIStudio"
            ui.showEraseEditor -> "Eraser"
            ui.showModernEraseEditor -> "ModernErase"
            ui.showProjectBrowserDialog -> "MyProjects"
            ui.showExportSheet -> "Export"
            else -> "Editor"
        }
        LumaAnalytics.setCurrentScreen(screenName)
    }

    // Show non-blocking Toast confirmation for Save as PSD / exports / import status
    LaunchedEffect(ui.snackbarMessage) {
        val msg = ui.snackbarMessage
        if (msg != null) {
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
            vm.consumeSnackbar()
        }
    }

    fun triggerShare() {
        scope.launch {
            val shareIntent = ExportManager.shareProjectAsPng(context, project)
            if (shareIntent != null) {
                context.startActivity(Intent.createChooser(shareIntent, "Share via"))
            } else {
                vm.showMessage("Could not prepare share image")
            }
        }
    }

    fun applyMaskShapeToSelected(mask: ShapeMaskConfig, recordHistory: Boolean) {
        vm.updateSelectedLayer(recordHistory) { l ->
            when (l) {
                is ImageLayer -> l.copy(shapeMask = mask)
                is TextLayer -> l.copy(shapeMask = mask)
                is ShapeLayer -> l.copy(shapeMask = mask)
                is VectorLayer -> l.copy(shapeMask = mask)
                else -> l
            }
        }
    }

    fun applyMaskBezierToSelected(bMask: BezierMaskConfig, recordHistory: Boolean) {
        vm.updateSelectedLayer(recordHistory) { l ->
            when (l) {
                is ImageLayer -> l.copy(bezierMask = bMask)
                is TextLayer -> l.copy(bezierMask = bMask)
                is ShapeLayer -> l.copy(bezierMask = bMask)
                is VectorLayer -> l.copy(bezierMask = bMask)
                else -> l
            }
        }
    }

    fun applyRasterMaskToSelected(rMask: RasterMaskConfig, recordHistory: Boolean) {
        vm.updateSelectedLayer(recordHistory) { l ->
            when (l) {
                is ImageLayer -> l.copy(rasterMask = rMask)
                is TextLayer -> l.copy(rasterMask = rMask)
                is ShapeLayer -> l.copy(rasterMask = rMask)
                is VectorLayer -> l.copy(rasterMask = rMask)
                else -> l
            }
        }
    }

    RootOverlayHost {
    Scaffold(
        containerColor = LumaColors.PureBlack,
        contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime)
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LumaColors.PureBlack)
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 1. EXACT FLAT 2-ROW TOP BAR (topmost solid layer, blocks touch passthrough)
                if (!ui.isFullscreenMode) {
                    LumaTopBarHost(
                        vm = vm,
                        project = project,
                        ui = ui,
                        clipboardCount = clipboardSummary?.count ?: 0,
                        autoCheckUpdatesEnabled = autoCheckUpdatesEnabled,
                        updateCheckInFlight = updateCheckInFlight,
                        updateCheckStatusText = updateCheckStatusText,
                        onAddImage = {
                            replaceLayerId = null
                            galleryLayerPicker.launch("image/*")
                        },
                        onShare = { triggerShare() },
                        onUseGalleryBg = { bgGalleryPicker.launch("image/*") },
                        onUseCameraBg = {
                            runCatching {
                                val uri = ExportManager.createCameraTempUri(context)
                                pendingCameraUri = uri
                                cameraLauncher.launch(uri)
                            }.onFailure { vm.showMessage("Camera unavailable") }
                        },
                        onOpenStorageImporter = { ensurePixelLabAccessThen { vm.setDialogFlags(showStorageImportDialog = true) } },
                        onCheckForUpdates = { runUpdateCheck(manual = true) },
                        onToggleAutoCheckUpdates = { toggleAutoCheckUpdates() },
                        onExitApp = { showExitEditorConfirm = true },
                        onOpenProSuiteDialog = { activeProSuiteDialog = it }
                    )
                }

                // 2. CANVAS + LEFT SLIDE-OUT LAYER DRAWER
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    LumaCanvasWorkspaceHost(
                        vm = vm,
                        project = project,
                        ui = ui,
                        selectedBezierIndex = selectedBezierIndex,
                        onSelectBezierIndex = { selectedBezierIndex = it },
                        onUpdateShapeMask = { mask -> applyMaskShapeToSelected(mask, false) },
                        onUpdateBezierMask = { bMask -> applyMaskBezierToSelected(bMask, false) }
                    )

                    // Multi-Page Indicator Chip (only visible when >1 page or rail opened, keeping workspace unobstructed)
                    val allPages by remember { derivedStateOf { project.resolvedPages() } }
                    val curP = project.currentPageIndex.coerceIn(0, allPages.lastIndex.coerceAtLeast(0))
                    if (!ui.isFullscreenMode && (allPages.size > 1 || ui.isPageRailExpanded)) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = if (ui.isRulerEnabled) 26.dp else 8.dp, end = 8.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xCC181818))
                                .border(1.dp, Color(0xFF3A3A3A), RoundedCornerShape(14.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.clickable { vm.togglePageRail() },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(LumaLabIcons.PagesIcon, null, tint = Color.White, modifier = Modifier.size(13.dp))
                                Text(
                                    text = "Page ${curP + 1}/${allPages.size}",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFF262626))
                                    .border(0.8.dp, Color(0xFF737373), RoundedCornerShape(4.dp))
                                    .clickable { vm.addPage() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(LumaLabIcons.Add, "Add Page", tint = Color.White, modifier = Modifier.size(12.dp))
                            }
                        }

                        if (ui.isPageRailExpanded) {
                            MultiPageRail(
                                project = project,
                                pages = allPages,
                                currentIndex = curP,
                                onSelectPage = { vm.switchToPage(it) },
                                onAddPage = { vm.addPage() },
                                onDuplicatePage = { vm.duplicateCurrentPage() },
                                onMovePage = { from, to -> vm.movePage(from, to) },
                                onBeginPageReorder = { vm.beginPageReorderGesture() },
                                onReorderPage = { from, to -> vm.reorderPage(from, to, recordHistory = false) },
                                onEndPageReorder = { vm.endPageReorderGesture() },
                                onDeletePage = { vm.deletePage(it) },
                                onOpenPageLayout = {
                                    vm.setActiveTab(BottomTab.BACKGROUND)
                                    vm.toggleTool(ToolKey.BG_PAGE_LAYOUT)
                                },
                                onClose = { vm.togglePageRail() },
                                modifier = Modifier.align(Alignment.BottomCenter)
                            )
                        }
                    }

                    if (ui.isFullscreenMode) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .background(Color(0xCC000000))
                                .border(1.dp, LumaColors.Divider)
                                .clickable { vm.toggleFullscreen() }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(LumaLabIcons.Fullscreen, null, tint = Color.White, modifier = Modifier.size(14.dp))
                            Text("Exit Fullscreen", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    LumaLayerDrawerHost(
                        vm = vm,
                        project = project,
                        ui = ui,
                        modifier = Modifier.align(Alignment.TopStart)
                    )
                }

                // 3. GRID & MAGNET SNAP BAR
                if (!ui.isFullscreenMode && ui.batchToolMode == BatchToolMode.NONE) {
                    FloatingGridControlBar(
                        visible = ui.isGridEnabled,
                        isGridEditMode = ui.isGridEditMode,
                        magnetEnabled = ui.gridConfig.isMagnetSnapEnabled,
                        hasSelectedGuide = ui.selectedGuide != null,
                        onToggleMagnet = { vm.toggleMagnetSnap() },
                        onToggleGridEditMode = { vm.toggleGridEditMode() },
                        onAddVGuide = { vm.addVerticalGuide() },
                        onAddHGuide = { vm.addHorizontalGuide() },
                        onRemoveGuide = { vm.removeSelectedGuide() },
                        onOpenPositionDialog = { vm.openGuidePositionDialog() },
                        onOpenSettings = { vm.setDialogFlags(showGridSettingsDialog = true) },
                        onResetGuides = { vm.resetGuides() }
                    )
                }

                // Back press safety: Fullscreen -> exit fullscreen; any active tool / loupe / batch / mask / draw -> confirm "Go Back?"; Main canvas -> confirm "Exit Editor?"
                androidx.activity.compose.BackHandler(enabled = ui.isFullscreenMode) {
                    vm.toggleFullscreen()
                }
                val hasActiveEditorTool = !ui.isFullscreenMode && (
                    ui.isEraseLoupeActive ||
                        ui.batchToolMode != BatchToolMode.NONE ||
                        ui.isMaskEditMode ||
                        ui.isDrawMode ||
                        ui.activeTool != ToolKey.NONE
                    )
                androidx.activity.compose.BackHandler(enabled = hasActiveEditorTool) {
                    showToolBackConfirm = true
                }
                androidx.activity.compose.BackHandler(
                    enabled = !ui.isFullscreenMode && !hasActiveEditorTool
                ) {
                    if (ui.isLayerDrawerOpen) {
                        vm.toggleLayerDrawer()
                    } else if (ui.isPageRailExpanded) {
                        vm.togglePageRail()
                    } else {
                        showExitEditorConfirm = true
                    }
                }

                // 4. PIXELLAB NON-BLOCKING LIVE BATCH BAR OR BOTTOM 5-TAB LIQUID GLASS DOCK
                if (!ui.isFullscreenMode && ui.batchToolMode != BatchToolMode.NONE) {
                    LumaBatchBarHost(
                        vm = vm,
                        project = project,
                        ui = ui,
                        canUndoBatchAlign = canUndoBatchAlign,
                        modifier = Modifier.zIndex(25f)
                    )
                } else if (!ui.isFullscreenMode) {
                    LumaBottomDockHost(
                        vm = vm,
                        project = project,
                        ui = ui,
                        selectedBezierIndex = selectedBezierIndex,
                        onSelectBezierIndex = { selectedBezierIndex = it },
                        onUpdateShapeMask = { mask, rec -> applyMaskShapeToSelected(mask, rec) },
                        onUpdateBezierMask = { bMask, rec -> applyMaskBezierToSelected(bMask, rec) },
                        onUpdateRasterMask = { rMask -> applyRasterMaskToSelected(rMask, true) },
                        onPickTexture = { texturePicker.launch("image/*") },
                        onImportImage = {
                            replaceLayerId = null
                            galleryLayerPicker.launch("image/*")
                        },
                        onReselectImage = {
                            replaceLayerId = project.selectedLayerId
                            galleryLayerPicker.launch("image/*")
                        },
                        onPickBgFromGallery = { bgGalleryPicker.launch("image/*") },
                        onPickBgFromCamera = {
                            runCatching {
                                val uri = ExportManager.createCameraTempUri(context)
                                pendingCameraUri = uri
                                cameraLauncher.launch(uri)
                            }.onFailure { vm.showMessage("Camera unavailable") }
                        },
                        onOpenProSuiteDialog = { activeProSuiteDialog = it }
                    )
                }
            }

            LumaEditorFullScreenToolsOverlay(project = project, ui = ui, vm = vm)
        }
    }

    // DIALOGS
    if (ui.showTextInputDialog) {
        val targetLayer = project.layers.firstOrNull { it.id == ui.editingTextLayerId }
        val initialEditStr = when (targetLayer) {
            is TextLayer -> targetLayer.text
            is BezierLayer -> if (targetLayer.inShapeText.enabled && !targetLayer.textOnPathEnabled) {
                val fg = targetLayer.flowGroupId
                val ch = if (fg != null) org.lumalab.app.engine.TextWrapEngine.resolveLinkedChain(project.layers, fg) else emptyList()
                if (ch.isNotEmpty()) org.lumalab.app.engine.TextWrapEngine.resolveChainMasterConfig(ch, targetLayer).text
                else targetLayer.inShapeText.text
            } else targetLayer.pathText
            is ShapeLayer, is ImageLayer -> {
                val fg = org.lumalab.app.engine.TextWrapEngine.flowGroupIdOf(targetLayer)
                val ch = if (fg != null) org.lumalab.app.engine.TextWrapEngine.resolveLinkedChain(project.layers, fg) else emptyList()
                if (ch.isNotEmpty()) org.lumalab.app.engine.TextWrapEngine.resolveChainMasterConfig(ch, targetLayer).text
                else org.lumalab.app.engine.TextWrapEngine.inShapeTextOf(targetLayer)?.text
            }
            else -> null
        }
        if (targetLayer != null && initialEditStr != null) {
            TextEditDialog(
                initialText = initialEditStr,
                onDismiss = { vm.closeTextEditor() },
                onConfirm = { newText -> vm.updateTextContent(targetLayer.id, newText) }
            )
        }
    }

    if (ui.showFontDialog) {
        val selLayer = project.selectedLayer
        val selText = selLayer as? TextLayer
        val selInShape = selLayer?.let { org.lumalab.app.engine.TextWrapEngine.inShapeTextOf(it) }?.takeIf { it.enabled }
        val fontKeyNow = selText?.fontKey ?: selInShape?.fontKey ?: "system:sans-bold"
        val fontSpansNow = selText?.fontSpans ?: selInShape?.fontSpans ?: emptyList()
        val sampleTextNow = selText?.text ?: selInShape?.text ?: "Sample Text"
        FontPickerDialog(
            bundledFonts = ui.bundledFonts,
            userCustomFonts = ui.userCustomFonts,
            recentKeys = ui.recentFontKeys,
            selectedFontKey = fontKeyNow,
            initialFontSpans = fontSpansNow,
            sampleText = sampleTextNow,
            isScanningFonts = ui.isScanningFonts,
            scannedFontCount = ui.scannedFontCount,
            hasAllFilesAccess = ui.hasAllFilesAccessForFonts,
            onRescanFonts = { silent -> vm.rescanDeviceFonts(silent = silent) },
            onSelectFont = { key, s, e -> vm.applyFontSelection(key, s, e) },
            onConfirmFonts = { baseKey, spans -> vm.applyMultiFontSelection(baseKey, spans) },
            onFontUsed = { key -> vm.recordRecentFont(key) },
            onAddFontFile = { fontPicker.launch(arrayOf("*/*")) },
            onAddFontFolder = { fontFolderPicker.launch(null) },
            onDismiss = { vm.setDialogFlags(showFontDialog = false) }
        )
    }

    if (ui.showBezierFontDialog) {
        val selBezier = project.selectedLayer as? BezierLayer
        FontPickerDialog(
            bundledFonts = ui.bundledFonts,
            userCustomFonts = ui.userCustomFonts,
            recentKeys = ui.recentFontKeys,
            selectedFontKey = selBezier?.pathFontKey ?: "system:sans-bold",
            sampleText = selBezier?.pathText ?: "Bezier Text",
            isScanningFonts = ui.isScanningFonts,
            scannedFontCount = ui.scannedFontCount,
            hasAllFilesAccess = ui.hasAllFilesAccessForFonts,
            onRescanFonts = { silent -> vm.rescanDeviceFonts(silent = silent) },
            onSelectFont = { key, _, _ -> vm.applyBezierPathFont(key) },
            onFontUsed = { key -> vm.recordRecentFont(key) },
            onAddFontFile = { fontPicker.launch(arrayOf("*/*")) },
            onAddFontFolder = { fontFolderPicker.launch(null) },
            onDismiss = { vm.setDialogFlags(showBezierFontDialog = false) }
        )
    }

    if (ui.showStickerBrowserDialog) {
        StickerEmojiBrowserDialog(
            typography = ui.typography,
            stickers = ui.stickers,
            proStickers = ui.proStickers,
            onPickItem = { item -> vm.addImageAssetLayer(item.fullAssetPath, item.title) },
            onDismiss = { vm.setDialogFlags(showStickerBrowserDialog = false) },
            selectedImagePath = (project.selectedLayer as? ImageLayer)?.imagePath,
            selectedImageName = (project.selectedLayer as? ImageLayer)?.name,
            onPickCustomSticker = { path, title ->
                vm.addImageAssetLayer(path, title)
                vm.setDialogFlags(showStickerBrowserDialog = false)
            },
            onPickDesignerIcon = { icon ->
                vm.addDesignerVectorIcon(icon)
                vm.setDialogFlags(showStickerBrowserDialog = false)
            }
        )
    }

    if (ui.showBgGalleryDialog) {
        BackgroundGalleryDialog(
            backgrounds = ui.bundledBackgrounds,
            onPickBackground = { item ->
                vm.setBackground(CanvasBackground.Image(item.fullAssetPath))
                vm.setDialogFlags(showBgGalleryDialog = false)
            },
            onPickCustomImage = {
                vm.setDialogFlags(showBgGalleryDialog = false)
                bgGalleryPicker.launch("image/*")
            },
            onDismiss = { vm.setDialogFlags(showBgGalleryDialog = false) }
        )
    }

    if (ui.showTextStylesDialog) {
        TextStylesBrowserDialog(
            styles = ui.plabTextStyles,
            userStyles = ui.userTextStyles,
            onPickStyle = { style -> vm.applyPlabTextStyle(style) },
            onDeleteUserStyle = { style -> vm.deleteUserTextStyle(style) },
            onDismiss = { vm.setDialogFlags(showTextStylesDialog = false) }
        )
    }

    if (ui.showStoragePermissionDialog) {
        PixelLabStoragePermissionDialog(
            onGrantFolderAccess = {
                vm.setShowStoragePermissionDialog(false)
                runCatching { manageStorageLauncher.launch(PixelLabStorage.buildManageStorageIntent(context)) }
                    .onFailure { pendingStorageAction = null }
            },
            onUseSystemPicker = {
                vm.setShowStoragePermissionDialog(false)
                pendingStorageAction = null
                plpImportPicker.launch(arrayOf("*/*"))
            },
            onDismiss = {
                vm.setShowStoragePermissionDialog(false)
                val fallback = pendingStorageAction
                pendingStorageAction = null
                fallback?.invoke()
            }
        )
    }

    if (ui.showProjectBrowserDialog) {
        MyProjectsScreen(
            projects = ui.savedProjects,
            hasStorageAccess = ui.hasAllFilesAccessForFonts,
            isScanning = ui.isScanningProjects,
            isOpeningProject = ui.isOpeningProject,
            openingProjectName = ui.openingProjectName,
            onRefresh = { vm.refreshLibraries(force = true) },
            onRequestStorageAccess = {
                runCatching { manageStorageLauncher.launch(PixelLabStorage.buildManageStorageIntent(context)) }
            },
            onLoadPreset = { vm.loadProject(it) },
            onRenamePreset = { oldFile, newName -> vm.renameSavedProject(oldFile, newName) },
            onDeletePreset = { vm.deleteSavedProject(it) },
            onDeletePresets = { vm.deleteSavedProjects(it) },
            onSharePreset = { fileName, format ->
                scope.launch {
                    val intent = if (format == ExportFormat.PLP) {
                        ExportManager.shareSavedProjectsAsPlp(context, listOf(fileName))
                    } else {
                        ExportManager.shareSavedProjectAsFormat(context, fileName, format)
                    }
                    if (intent != null) {
                        val chooser = Intent.createChooser(intent, "Share Project (.${format.label})").apply {
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { context.startActivity(chooser) }
                            .onFailure { vm.showMessage("No app available to share .${format.label}") }
                    } else {
                        vm.showMessage("Could not share project as .${format.label}")
                    }
                }
            },
            onSharePresets = { fileKeys ->
                scope.launch {
                    val intent = ExportManager.shareSavedProjectsAsPlp(context, fileKeys)
                    if (intent != null) {
                        val title = if (fileKeys.size > 1) "Share ${fileKeys.size} Projects (.plp)" else "Share Project (.plp)"
                        val chooser = Intent.createChooser(intent, title).apply {
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { context.startActivity(chooser) }
                            .onFailure { vm.showMessage("No app available to share .plp") }
                    } else {
                        vm.showMessage("Could not package selected project(s) as .plp")
                    }
                }
            },
            onImportExternal = { vm.setDialogFlags(showStorageImportDialog = true) },
            onDismiss = { if (!ui.isOpeningProject) vm.setDialogFlags(showProjectBrowserDialog = false) }
        )
    }

    if (ui.isOpeningProject) {
        RootFullScreenOverlay(onBack = {}) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xA6000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 210.dp, max = 300.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF16161B))
                        .border(1.dp, Color(0xFF2E323D), RoundedCornerShape(14.dp))
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        color = Color.White,
                        trackColor = Color(0xFF262626),
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "Opening ${ui.openingProjectName ?: "project"}...",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }

    LumaLabProjectAndAiDialogs(
        isSplashFinished = isSplashFinished,
        vm = vm,
        ui = ui,
        project = project,
        onLaunchPlpPicker = { plpImportPicker.launch(arrayOf("*/*")) },
        onOpenUpscale4K = { activeProSuiteDialog = ProSuiteDialogType.UPSCALE_4K },
        onOpenExtractPosterBg = { activeProSuiteDialog = ProSuiteDialogType.EXTRACT_POSTER_BG },
        onCheckUpdatesManual = { runUpdateCheck(manual = true) },
        autoCheckUpdatesEnabled = autoCheckUpdatesEnabled,
        updateCheckInFlight = updateCheckInFlight,
        updateCheckStatusText = updateCheckStatusText,
        onToggleAutoCheckUpdates = { toggleAutoCheckUpdates() }
    )

    if (showToolBackConfirm) {
        BackConfirmAlertDialog(
            title = "Confirmation :",
            message = "Are you sure you want to go back? Unsaved changes will be lost.",
            confirmLabel = "GO BACK",
            cancelLabel = "CANCEL",
            onDismissCancel = { showToolBackConfirm = false },
            onConfirmBack = {
                showToolBackConfirm = false
                when {
                    ui.isEraseLoupeActive -> vm.closeEraseColorLoupe()
                    ui.batchToolMode != BatchToolMode.NONE -> vm.cancelBatchTool()
                    ui.isMaskEditMode -> vm.setDialogFlags(isMaskEditMode = false)
                    ui.isDrawMode -> vm.exitDrawMode(commit = false)
                    ui.activeTool != ToolKey.NONE -> vm.cancelToolDrawer()
                }
            }
        )
    }

    if (showExitEditorConfirm) {
        BackConfirmAlertDialog(
            title = "Confirmation :",
            message = "Are you sure you want to exit the app?",
            confirmLabel = "EXIT",
            cancelLabel = "CANCEL",
            onDismissCancel = { showExitEditorConfirm = false },
            onConfirmBack = {
                showExitEditorConfirm = false
                AutoSaveManager.markCleanExit(context)
                (context as? Activity)?.finish()
            }
        )
    }

    val curUpdate = availableUpdate
    if (isSplashFinished && showUpdateDialog && curUpdate != null) {
        UpdateDialog(
            update = curUpdate,
            mode = updateDialogMode,
            onUpdateNow = { startUpdateDownload(curUpdate) },
            onLater = {
                dismissedSessionUpdateKeys = dismissedSessionUpdateKeys + GitHubAutoUpdater.updateSessionKey(curUpdate)
                showUpdateDialog = false
                pendingInstallPermission = false
            },
            onCancelDownload = {
                updateDownloadJob?.cancel()
                updateDownloadJob = null
                updateDialogMode = UpdateDialogMode.Prompt
            },
            onOpenInstallPermissionSettings = {
                runCatching {
                    context.startActivity(GitHubAutoUpdater.buildManageUnknownSourcesIntent(context))
                }.onFailure {
                    vm.showMessage("Please allow Unknown App Installs in Android Settings")
                }
            }
        )
    }

    LumaLabExportAndErrorDialogs(
        vm = vm,
        ui = ui,
        project = project,
        activeProSuiteDialog = activeProSuiteDialog,
        onDismissProSuite = { activeProSuiteDialog = ProSuiteDialogType.NONE },
        crashMessage = crashMessage,
        onDismissCrash = onDismissCrash
    )
    }
}

@Composable
private fun LumaLabProjectAndAiDialogs(
    isSplashFinished: Boolean,
    vm: LumaViewModel,
    ui: LumaUiState,
    project: ProjectState,
    onLaunchPlpPicker: () -> Unit,
    onOpenUpscale4K: () -> Unit,
    onOpenExtractPosterBg: () -> Unit,
    onCheckUpdatesManual: () -> Unit,
    autoCheckUpdatesEnabled: Boolean,
    updateCheckInFlight: Boolean,
    updateCheckStatusText: String,
    onToggleAutoCheckUpdates: () -> Unit
) {
    if (ui.showStorageImportDialog) {
        StorageFilePickerDialog(
            onPickFile = { file ->
                LumaAnalytics.trackEvent("import_project", file.extension.ifBlank { "file" })
                vm.importProjectFromFile(file)
            },
            onLaunchSystemPicker = {
                vm.setDialogFlags(showStorageImportDialog = false)
                onLaunchPlpPicker()
            },
            onDismiss = { vm.setDialogFlags(showStorageImportDialog = false) }
        )
    }

    val pendingImport = ui.pendingImportProject
    if (pendingImport != null && ui.pendingImportStep != 0) {
        ProjectImportTwoStepDialog(
            fileName = pendingImport.displayName,
            step = ui.pendingImportStep,
            onSelectMode = { addToProjects -> vm.selectPendingImportMode(addToProjects) },
            onConfirmOpen = { vm.confirmPendingImportProject() },
            onCancel = { vm.cancelPendingImportProject() }
        )
    }

    if (ui.showGridSettingsDialog) {
        GridSettingsDialog(
            initialH = ui.gridConfig.horizontalCount,
            initialV = ui.gridConfig.verticalCount,
            initialHapticSnap = ui.gridConfig.isHapticSnapEnabled,
            onToggleHapticSnap = { vm.toggleHapticSnap() },
            onDismiss = { vm.setDialogFlags(showGridSettingsDialog = false) },
            onConfirm = { h, v -> vm.setGridCounts(h, v) }
        )
    }

    val selGuideForPos = ui.selectedGuide
    if (ui.showGuidePositionDialog && selGuideForPos != null) {
        val originalFrac = remember(ui.showGuidePositionDialog, selGuideForPos) {
            when (selGuideForPos) {
                is SelectedGuide.Horizontal -> ui.gridConfig.horizontalGuides.getOrNull(selGuideForPos.index)
                is SelectedGuide.Vertical -> ui.gridConfig.verticalGuides.getOrNull(selGuideForPos.index)
            }
        }
        if (originalFrac != null) {
            GuidePositionDialog(
                initialFraction = originalFrac,
                isHorizontal = selGuideForPos is SelectedGuide.Horizontal,
                onLiveMove = { frac -> vm.moveGuide(selGuideForPos, frac) },
                onDismissCancel = { vm.closeGuidePositionDialog() },
                onConfirmOk = { vm.closeGuidePositionDialog() }
            )
        } else {
            vm.closeGuidePositionDialog()
        }
    }

    if (ui.showQuoteDialog) {
        QuotesPickerDialog(
            onPickQuote = { q ->
                vm.setDialogFlags(showQuoteDialog = false)
                vm.addTextLayer(initialText = q, openEditor = false, withHighContrastShadow = true)
            },
            onDismiss = { vm.setDialogFlags(showQuoteDialog = false) }
        )
    }

    if (isSplashFinished && ui.showRecoverSessionDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { vm.dismissRecoverSessionDialog(discardAutosave = false) },
            properties = androidx.compose.ui.window.DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            ),
            containerColor = androidx.compose.ui.graphics.Color(0xFF1A1A1E),
            title = {
                androidx.compose.material3.Text(
                    text = "Confirmation",
                    color = androidx.compose.ui.graphics.Color.White
                )
            },
            text = {
                androidx.compose.material3.Text(
                    text = "Would you like to recover your last session?",
                    color = androidx.compose.ui.graphics.Color(0xFFD6DAE2)
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    vm.recoverAutosave()
                }) {
                    androidx.compose.material3.Text("OK", color = androidx.compose.ui.graphics.Color.White)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = {
                    vm.dismissRecoverSessionDialog(discardAutosave = true)
                }) {
                    androidx.compose.material3.Text("CANCEL", color = androidx.compose.ui.graphics.Color(0xFF9E9E9E))
                }
            }
        )
    }
    if (ui.showAiStudioDialog) {
        AiStudioDialog(
            ui = ui,
            project = project,
            hasSelectedImage = project.selectedLayer is ImageLayer,
            selectedLayer = project.selectedLayer,
            onDismiss = { vm.setDialogFlags(showAiStudioDialog = false) },
            onRunDesignPrompt = { p, cfg, img, fromSel -> vm.runAiDesignCommand(p, cfg, img, fromSel) },
            onGenerateImage = { p, cfg -> vm.generateAiImageLayer(p, cfg) },
            onRemoveBgApi = { cfg -> vm.removeSelectedBgWithApi(cfg) },
            onApplyBlur = { r -> vm.blurSelectedImageForAi(r) },
            onNewChat = { vm.startNewAiChat() },
            onLoadChatSession = { s -> vm.loadAiChatSession(s) },
            onCancelAi = { vm.cancelAiCommand() },
            onOpenUpscale4K = onOpenUpscale4K,
            onOpenExtractPosterBg = onOpenExtractPosterBg,
            onInsertVectorIcon = { vm.addDesignerVectorIcon(it) },
            onAddTextFromAi = { txt -> vm.addTextLayer(initialText = txt, openEditor = false) },
            onApply4KToCanvas = { path, lid -> vm.applyAi4KUpscaledToCanvas(path, lid) },
            onDownload4K = { path -> vm.downloadAi4KToGallery(path) },
            onUndoAiEdit = { vm.undo() }
        )
    }
    if (ui.showAboutDialog) {
        AboutLumaLabDialog(
            onCheckForUpdates = onCheckUpdatesManual,
            autoCheckUpdatesEnabled = autoCheckUpdatesEnabled,
            isCheckingUpdates = updateCheckInFlight,
            updateCheckStatusText = updateCheckStatusText,
            onToggleAutoCheckUpdates = onToggleAutoCheckUpdates,
            onDismiss = { vm.setDialogFlags(showAboutDialog = false) }
        )
    }
}

@Composable
private fun LumaLabExportAndErrorDialogs(
    vm: LumaViewModel,
    ui: LumaUiState,
    project: ProjectState,
    activeProSuiteDialog: ProSuiteDialogType,
    onDismissProSuite: () -> Unit,
    crashMessage: String?,
    onDismissCrash: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    if (ui.showSaveProjectDialog) {
        SaveProjectDialog(
            initialName = project.projectName,
            onDismiss = { vm.setDialogFlags(showSaveProjectDialog = false) },
            onConfirm = { vm.saveProject(it) }
        )
    }

    if (ui.showCustomBgSizeDialog) {
        ImageSizeDialog(
            currentWidth = project.canvasWidth,
            currentHeight = project.canvasHeight,
            pageCount = project.resolvedPages().size,
            onDismiss = { vm.setDialogFlags(showCustomBgSizeDialog = false) },
            onConfirm = { w, h, dontRecrop, scopeMode, range ->
                vm.setCanvasSize(w, h, dontRecrop, scopeMode, range)
                vm.setDialogFlags(showCustomBgSizeDialog = false)
            }
        )
    }

    val importCropBmp = ui.pendingImportCropBitmap
    if (importCropBmp != null && !importCropBmp.isRecycled) {
        ImageCropDialog(
            sourceBitmap = importCropBmp,
            initialCrop = NormalizedRect(),
            alwaysReturnCroppedBitmap = true,
            onDismiss = { vm.cancelPendingImportCrop() },
            onConfirmResult = { crop, croppedBmp ->
                if (croppedBmp != null) {
                    vm.confirmPendingImportCrop(croppedBmp, crop)
                } else {
                    vm.cancelPendingImportCrop()
                }
            }
        )
    }

    if (ui.showCropDialog) {
        val bgImg = if (ui.cropIsForBackground) project.background as? CanvasBackground.Image else null
        val imgLayer = if (!ui.cropIsForBackground) project.selectedLayer as? ImageLayer else null
        val path = bgImg?.imagePath ?: imgLayer?.imagePath
        val srcBmp = path?.let { BitmapUtils.getCachedBitmap(it, 1536) }
        if (srcBmp != null) {
            ImageCropDialog(
                sourceBitmap = srcBmp,
                initialCrop = imgLayer?.cropRect ?: NormalizedRect(),
                alwaysReturnCroppedBitmap = ui.cropIsForBackground,
                onDismiss = { vm.setDialogFlags(showCropDialog = false) },
                onConfirmResult = { crop, transformedBmp ->
                    vm.commitCropResult(ui.cropIsForBackground, crop, transformedBmp)
                }
            )
        } else {
            vm.setDialogFlags(showCropDialog = false)
        }
    }

    if (ui.showExportSheet) {
        ExportBottomSheet(
            projectName = project.projectName,
            canvasWidth = project.canvasWidth,
            canvasHeight = project.canvasHeight,
            pageCount = project.resolvedPages().size,
            isBusy = ui.isBusy,
            onDismiss = { vm.setDialogFlags(showExportSheet = false) },
            onShare = { fmt, w, h, name, scopeMode, range, outlineText, dpi, colorMode, targetPdfBytes, bleedMarks ->
                vm.setDialogFlags(showExportSheet = false)
                scope.launch {
                    val intent = ExportManager.shareExportedProject(
                        context = context,
                        state = project,
                        format = fmt,
                        targetWidth = w,
                        targetHeight = h,
                        rawFileName = name,
                        pageScope = scopeMode,
                        customRange = range,
                        options = org.lumalab.app.engine.ExportOptions(
                            dpi = dpi,
                            outlineText = outlineText,
                            colorMode = colorMode,
                            targetPdfBytes = targetPdfBytes,
                            showBleedCropMarks = bleedMarks
                        )
                    )
                    if (intent != null) {
                        context.startActivity(Intent.createChooser(intent, "Share via"))
                    } else {
                        vm.showMessage("Could not prepare share file")
                    }
                }
            },
            onExport = { fmt, w, h, name, scopeMode, range, outlineText, dpi, colorMode, targetPdfBytes, bleedMarks ->
                LumaAnalytics.trackEvent("export_image", "${fmt.label} ${w}x${h} ($scopeMode)")
                vm.exportProject(
                    fmt, w, h, name, scopeMode, range,
                    outlineText = outlineText,
                    dpi = dpi,
                    colorMode = colorMode,
                    targetPdfBytes = targetPdfBytes,
                    showBleedCropMarks = bleedMarks
                )
            }
        )
    }

    LumaProSuiteHost(
        activeDialog = activeProSuiteDialog,
        project = project,
        vm = vm,
        onDismiss = onDismissProSuite
    )

    val fileErr = ui.fileErrorReport
    if (fileErr != null) {
        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
        RootFullScreenOverlay(onBack = { vm.dismissFileErrorReport() }) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xAA000000)).padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                PixelLabDialogBox {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(fileErr.title, color = LumaColors.Danger, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(fileErr.message, color = Color.White, fontSize = 12.sp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp, max = 160.dp)
                                .background(Color(0xFF0E1015))
                                .border(1.dp, Color(0xFF2B3140))
                                .padding(8.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(fileErr.diagnosticLog, color = LumaColors.TextMuted, fontSize = 10.sp)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PixelLabFlatButton("Copy Diagnostic Log", false, Modifier.weight(1f)) {
                                clipboard.setText(androidx.compose.ui.text.AnnotatedString(fileErr.diagnosticLog))
                                vm.showMessage("Diagnostic log copied")
                            }
                            PixelLabFlatButton("Dismiss", true, Modifier.weight(1f)) {
                                vm.dismissFileErrorReport()
                            }
                        }
                    }
                }
            }
        }
    }

    if (crashMessage != null) {
        RootFullScreenOverlay(onBack = onDismissCrash) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0x99000000)).padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                PixelLabDialogBox {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Diagnostic Crash Log", color = LumaColors.Danger, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(crashMessage, color = LumaColors.TextSecondary, fontSize = 10.sp)
                        PixelLabFlatButton("Dismiss", true, onClick = onDismissCrash)
                    }
                }
            }
        }
    }
}

@Composable
private fun MultiPageRail(
    project: ProjectState,
    pages: List<PageState>,
    currentIndex: Int,
    onSelectPage: (Int) -> Unit,
    onAddPage: () -> Unit,
    onDuplicatePage: () -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onBeginPageReorder: () -> Unit,
    onReorderPage: (Int, Int) -> Unit,
    onEndPageReorder: () -> Unit,
    onDeletePage: (Int) -> Unit,
    onOpenPageLayout: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val cardWidthDp = 64.dp
    val spacingDp = 8.dp
    val stepPx = with(density) { (cardWidthDp + spacingDp).toPx() }

    val thumbCache = remember(project.projectId) { mutableStateMapOf<String, android.graphics.Bitmap>() }
    var draggingPageId by remember { mutableStateOf<String?>(null) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    val currentPages by rememberUpdatedState(pages)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xEE121212))
            .border(1.dp, Color(0xFF333333))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(LumaLabIcons.PagesIcon, null, tint = Color(0xFF2680EB), modifier = Modifier.size(15.dp))
                Text("Pages (${pages.size})", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                if (pages.size > 1) {
                    Text("Hold & drag", color = Color(0xFF94A3B8), fontSize = 10.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallPageActionBtn(LumaLabIcons.Grid, "Page Layout") { onOpenPageLayout() }
                SmallPageActionBtn(LumaLabIcons.Add, "Add Blank Page") { onAddPage() }
                SmallPageActionBtn(LumaLabIcons.Copy, "Duplicate Page") { onDuplicatePage() }
                if (currentIndex > 0) {
                    SmallPageActionBtn(LumaLabIcons.ArrowLeft, "Move Left") { onMovePage(currentIndex, currentIndex - 1) }
                }
                if (currentIndex < pages.lastIndex) {
                    SmallPageActionBtn(LumaLabIcons.ArrowRight, "Move Right") { onMovePage(currentIndex, currentIndex + 1) }
                }
                if (pages.size > 1) {
                    SmallPageActionBtn(LumaLabIcons.Delete, "Delete", LumaColors.Danger) { onDeletePage(currentIndex) }
                }
                SmallPageActionBtn(LumaLabIcons.Close, "Close") { onClose() }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState(), enabled = draggingPageId == null)
                .padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(spacingDp)
        ) {
            pages.forEachIndexed { idx, p ->
                key(p.id) {
                    val active = idx == currentIndex
                    val isDragging = draggingPageId == p.id
                    val scale by animateFloatAsState(
                        targetValue = if (isDragging) 1.06f else 1f,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "pageCardScale"
                    )
                    val thumbKey = remember(p.id, p.canvasWidth, p.canvasHeight, p.background, p.layers, p.globalEffects) {
                        listOf(p.id, p.canvasWidth, p.canvasHeight, p.background, p.layers, p.globalEffects)
                    }
                    val renderedThumbKeyMap = remember(project.projectId) { mutableMapOf<String, Any>() }
                    val renderThumbState by produceState<android.graphics.Bitmap?>(
                        initialValue = thumbCache[p.id],
                        key1 = thumbKey
                    ) {
                        if (thumbCache[p.id] != null && renderedThumbKeyMap[p.id] == thumbKey) {
                            value = thumbCache[p.id]
                            return@produceState
                        }
                        delay(380)
                        val rendered = withContext(Dispatchers.Default) {
                            runCatching {
                                val pageProj = project.copy(
                                    canvasWidth = p.canvasWidth,
                                    canvasHeight = p.canvasHeight,
                                    background = p.background,
                                    layers = p.layers,
                                    selectedLayerId = null,
                                    globalEffects = p.globalEffects,
                                    pages = currentPages,
                                    currentPageIndex = idx
                                )
                                CanvasRenderer.renderProjectThumbnail(pageProj, 144)
                            }.getOrNull()
                        }
                        if (rendered != null) {
                            renderedThumbKeyMap[p.id] = thumbKey
                            thumbCache[p.id] = rendered
                            value = rendered
                        }
                    }

                    val borderCol = when {
                        isDragging -> Color.White
                        active -> Color(0xFF737373)
                        else -> Color(0xFF3A3A3A)
                    }

                    Column(
                        modifier = Modifier
                            .zIndex(if (isDragging) 10f else 0f)
                            .graphicsLayer {
                                translationX = if (isDragging) dragOffsetX else 0f
                                scaleX = scale
                                scaleY = scale
                            }
                            .width(cardWidthDp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isDragging) Color(0xFF333333) else if (active) Color(0xFF262626) else Color(0xFF1E1E1E))
                            .border(if (isDragging) 2.dp else 1.5.dp, borderCol, RoundedCornerShape(6.dp))
                            .pointerInput(p.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggingPageId = p.id
                                        dragOffsetX = 0f
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onBeginPageReorder()
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        if (draggingPageId != p.id) return@detectDragGesturesAfterLongPress
                                        dragOffsetX += dragAmount.x
                                        val listNow = currentPages
                                        var curIdx = listNow.indexOfFirst { it.id == p.id }
                                        if (curIdx < 0) return@detectDragGesturesAfterLongPress

                                        while (dragOffsetX > stepPx * 0.5f && curIdx < listNow.lastIndex) {
                                            onReorderPage(curIdx, curIdx + 1)
                                            dragOffsetX -= stepPx
                                            curIdx++
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        while (dragOffsetX < -stepPx * 0.5f && curIdx > 0) {
                                            onReorderPage(curIdx, curIdx - 1)
                                            dragOffsetX += stepPx
                                            curIdx--
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        val minBound = if (curIdx == 0) -stepPx * 0.35f else -stepPx
                                        val maxBound = if (curIdx == listNow.lastIndex) stepPx * 0.35f else stepPx
                                        dragOffsetX = dragOffsetX.coerceIn(minBound, maxBound)
                                    },
                                    onDragEnd = {
                                        if (draggingPageId == p.id) {
                                            draggingPageId = null
                                            dragOffsetX = 0f
                                            onEndPageReorder()
                                        }
                                    },
                                    onDragCancel = {
                                        if (draggingPageId == p.id) {
                                            draggingPageId = null
                                            dragOffsetX = 0f
                                            onEndPageReorder()
                                        }
                                    }
                                )
                            }
                            .clickable(enabled = draggingPageId == null) { onSelectPage(idx) }
                            .padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF141414)),
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = renderThumbState ?: thumbCache[p.id]
                            if (bmp != null && !bmp.isRecycled) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Page ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Text(
                            text = "${idx + 1}",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LumaTopBarHost(
    vm: LumaViewModel,
    project: ProjectState,
    ui: LumaUiState,
    clipboardCount: Int,
    autoCheckUpdatesEnabled: Boolean,
    updateCheckInFlight: Boolean,
    updateCheckStatusText: String,
    onAddImage: () -> Unit,
    onShare: () -> Unit,
    onUseGalleryBg: () -> Unit,
    onUseCameraBg: () -> Unit,
    onOpenStorageImporter: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onToggleAutoCheckUpdates: () -> Unit,
    onExitApp: () -> Unit,
    onOpenProSuiteDialog: (ProSuiteDialogType) -> Unit
) {
    TopGlassBar(
        modifier = Modifier
            .zIndex(20f)
            .background(LumaColors.PureBlack)
            .pointerInput(Unit) {},
        hasSelection = project.selectedLayer != null,
        multiSelectCount = ui.multiSelectedIds.size,
        clipboardCount = clipboardCount,
        canUndo = ui.canUndo,
        canRedo = ui.canRedo,
        isZoomMode = ui.isZoomMode,
        autoResetZoomOnOff = ui.autoResetZoomOnOff,
        zoomPercent = ui.zoomLevelPercent,
        zoomPercentFlow = vm.zoomPercentFlow,
        isRulerEnabled = ui.isRulerEnabled,
        rulerUnit = ui.rulerUnit,
        isGridEnabled = ui.isGridEnabled,
        isPrintBleedEnabled = ui.gridConfig.showPrintBleed,
        isLayerDrawerOpen = ui.isLayerDrawerOpen,
        layerCount = project.layers.size,
        onAddText = { vm.addTextLayer(openEditor = true) },
        onAddDate = {
            val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
            vm.addTextLayer(initialText = dateStr, openEditor = false)
        },
        onAddSticker = { vm.openStickerDrawer() },
        onAddShape = {
            vm.setActiveTab(BottomTab.ELEMENTS)
            vm.selectLayer(null)
            vm.toggleTool(ToolKey.SHAPE_PICKER)
        },
        onAddImage = onAddImage,
        onAddDraw = { vm.enterDrawMode() },
        currentProjectName = ui.currentProjectDisplayName,
        onSaveCurrentProject = { vm.saveCurrentProjectInPlace() },
        onSaveProject = { vm.setDialogFlags(showSaveProjectDialog = true) },
        onSaveAsPsd = { vm.saveCurrentProjectAsPsd() },
        onExportImage = { vm.setDialogFlags(showExportSheet = true) },
        onShare = onShare,
        onOpenQuotes = { vm.setDialogFlags(showQuoteDialog = true) },
        onUseGalleryBg = onUseGalleryBg,
        onUseCameraBg = onUseCameraBg,
        onToggleFullscreen = { vm.toggleFullscreen() },
        onOpenImageSize = { vm.setDialogFlags(showCustomBgSizeDialog = true) },
        onRecoverAutosave = { vm.recoverAutosave() },
        onOpenStorageImporter = onOpenStorageImporter,
        onOpenAbout = { vm.setDialogFlags(showAboutDialog = true) },
        onCheckForUpdates = onCheckForUpdates,
        autoCheckUpdatesEnabled = autoCheckUpdatesEnabled,
        isCheckingUpdates = updateCheckInFlight,
        updateCheckStatusText = updateCheckStatusText,
        onToggleAutoCheckUpdates = onToggleAutoCheckUpdates,
        onExitApp = onExitApp,
        onQuickCopy = { project.selectedLayerId?.let { vm.duplicateLayer(it) } },
        onCopyToClipboard = { vm.copySelectedToClipboard() },
        onPasteFromClipboard = { vm.pasteFromClipboard() },
        onPasteInPlace = { vm.pasteFromClipboard(PastePlacementMode.IN_PLACE) },
        onPasteCentered = { vm.pasteFromClipboard(PastePlacementMode.CENTERED) },
        onClearClipboard = { vm.clearClipboard() },
        onQuickToFront = { project.selectedLayerId?.let { vm.bringToFront(it) } },
        onQuickToBack = { project.selectedLayerId?.let { vm.sendToBack(it) } },
        onQuickEditText = {
            val sel = project.selectedLayer
            if (sel is TextLayer) vm.openTextEditor(sel.id)
        },
        onDeleteSelected = { project.selectedLayerId?.let { vm.deleteLayer(it) } },
        onUndo = { vm.undo() },
        onRedo = { vm.redo() },
        onToggleZoom = { vm.toggleZoomMode() },
        onResetZoom = { vm.resetZoomTo100() },
        onToggleAutoResetZoom = { vm.toggleAutoResetZoom() },
        onToggleRuler = { vm.toggleRuler() },
        onSelectRulerUnit = { vm.setRulerUnit(it) },
        onToggleGrid = { vm.toggleGrid() },
        onTogglePrintBleed = { vm.toggleShowPrintBleed() },
        onOpenQrGenerator = { onOpenProSuiteDialog(ProSuiteDialogType.QR_GENERATOR) },
        onOpenBrandKit = { onOpenProSuiteDialog(ProSuiteDialogType.BRAND_KIT) },
        onOpenTemplateStore = { onOpenProSuiteDialog(ProSuiteDialogType.TEMPLATE_STORE) },
        onOpenBulkGenerator = { onOpenProSuiteDialog(ProSuiteDialogType.BULK_GENERATOR) },
        onOpenMagicResize = { onOpenProSuiteDialog(ProSuiteDialogType.MAGIC_RESIZE) },
        onOpenAiStudio = {
            LumaAnalytics.trackEvent("use_ai_studio", "open")
            vm.setDialogFlags(showAiStudioDialog = true)
        },
        onToggleLayers = { vm.toggleLayerDrawer() },
        onOpenPages = { vm.togglePageRail() }
    )
}

@Composable
private fun LumaCanvasWorkspaceHost(
    vm: LumaViewModel,
    project: ProjectState,
    ui: LumaUiState,
    selectedBezierIndex: Int?,
    onSelectBezierIndex: (Int?) -> Unit,
    onUpdateShapeMask: (ShapeMaskConfig) -> Unit,
    onUpdateBezierMask: (BezierMaskConfig) -> Unit
) {
    val activePsFilter by remember {
        derivedStateOf {
            when (val sel = project.selectedLayer) {
                is ImageLayer -> sel.psFilter
                is TextLayer -> sel.psFilter
                is ShapeLayer -> sel.psFilter
                else -> null
            }
        }
    }
    val isLiquifyActive by remember {
        derivedStateOf {
            (ui.activeTool == ToolKey.LAYER_FILTER || ui.activeTool == ToolKey.TEXT_FILTER) &&
                activePsFilter?.filterType?.category == FilterCategory.LIQUIFY
        }
    }
    val liqModeInt = when (activePsFilter?.filterType) {
        PhotoshopFilterType.LIQUIFY_BLOAT -> 1
        PhotoshopFilterType.LIQUIFY_PUCKER -> 2
        PhotoshopFilterType.LIQUIFY_TWIRL -> 3
        else -> 0
    }
    val isGlobalFxTool = ui.activeTool in listOf(
        ToolKey.FX_VIGNETTE, ToolKey.FX_NOISE, ToolKey.FX_STRIPES,
        ToolKey.FX_BRIGHTNESS, ToolKey.FX_CONTRAST, ToolKey.FX_HUE, ToolKey.FX_SATURATION
    )
    val isLayerFilterTool = ui.activeTool == ToolKey.LAYER_FILTER || ui.activeTool == ToolKey.TEXT_FILTER
    val isFilterBrushInteractive = ui.filterBrushActive && (
        (isGlobalFxTool && project.globalEffects.filterBrushEnabled) ||
            (isLayerFilterTool && activePsFilter?.brushMaskEnabled == true)
        )
    val isAnyToolActive = ui.isDrawMode ||
        ui.isMaskEditMode ||
        ui.isEraseLoupeActive ||
        ui.batchToolMode != BatchToolMode.NONE ||
        isFilterBrushInteractive ||
        isLiquifyActive

    val onExitZoomModeCb = remember(vm) { { if (vm.ui.value.isZoomMode) vm.toggleZoomMode() } }
    val onSelectRulerUnitCb = remember(vm) { { u: RulerUnit -> vm.setRulerUnit(u) } }
    val onSelectBezierNodeCb = remember(vm) { { i: Int? -> vm.selectBezierNode(i) } }
    val onUpdateBezierLayerCb = remember(vm) { { fn: (BezierLayer) -> BezierLayer -> vm.updateSelectedBezier(false, fn) } }
    val onPaintRasterMaskCb = remember(vm) { { x0: Float, y0: Float, x1: Float, y1: Float, p: Boolean -> vm.paintRasterMaskStroke(x0, y0, x1, y1, p) } }
    val onAddLiquifyOpCb = remember(vm) { { op: LiquifyWarpOp -> vm.addLiquifyOp(op) } }
    val onUpdatePerspectiveCb = remember(vm) { { pCfg: PerspectiveConfig -> vm.updateSelectedLayer(false) { l -> l.withCommon(perspective = pCfg) } } }
    val onSelectGuideCb = remember(vm) { { g: SelectedGuide? -> vm.selectGuide(g) } }
    val onMoveGuideCb = remember(vm) { { g: SelectedGuide, p: Float -> vm.moveGuide(g, p) } }
    val onAddRulerGuideCb = remember(vm) { { isH: Boolean, p: Float -> vm.addRulerGuide(isH, p) } }
    val onMoveRulerGuideCb = remember(vm) { { isH: Boolean, idx: Int, p: Float -> vm.moveRulerGuide(isH, idx, p) } }
    val onSelectRulerGuideCb = remember(vm) { { g: SelectedRulerGuide? -> vm.selectRulerGuide(g) } }
    val onRemoveRulerGuideCb = remember(vm) { { isH: Boolean, idx: Int -> vm.removeRulerGuide(isH, idx) } }
    val onRemoveSelectedRulerGuideCb = remember(vm) { { vm.removeSelectedRulerGuide() } }
    val onClearAllRulerGuidesCb = remember(vm) { { vm.clearAllRulerGuides() } }
    val onToggleMagnetSnapCb = remember(vm) { { vm.toggleMagnetSnap() } }
    val onZoomPercentChangedCb = remember(vm) { { p: Int -> vm.updateZoomPercent(p) } }
    val onSelectLayerCb = remember(vm) { { id: String? -> vm.selectLayer(id) } }
    val onEditTextLayerCb = remember(vm) { { id: String -> vm.openTextEditor(id) } }
    val onEditShapeOrVectorAsPenToolCb = remember(vm) { { id: String -> vm.convertLayerToBezierPenTool(id) } }
    val onBeginGestureCb = remember(vm) { { vm.beginGestureBatch() } }
    val onEndGestureCb = remember(vm) { { vm.endGestureBatch() } }
    val onTransformLayerCb = remember(vm) { { x: Float?, y: Float?, sx: Float?, sy: Float?, rot: Float? -> vm.updateSelectedLayerTransform(x, y, sx, sy, rot, recordHistory = false) } }
    val onUpdateShapeGeometryCb = remember(vm) { { x: Float, y: Float, w: Float, h: Float, cr: Float, crPct: Float? -> vm.updateSelectedShapeGeometry(x, y, w, h, cr, crPct, recordHistory = false) } }
    val onUpdateBezierGeometryCb = remember(vm) { { x: Float, y: Float, w: Float, h: Float, sx: Float, sy: Float -> vm.updateSelectedBezierGeometry(x, y, w, h, sx, sy, recordHistory = false) } }
    val onUpdateTextBoxCb = remember(vm) { { w: Float?, fs: Float?, ah: Float? -> vm.updateSelectedTextBox(w, fs, ah, recordHistory = false) } }
    val onCommitTextCornerResizeCb = remember(vm) { { x: Float, y: Float, r: Float, a: Int -> vm.commitTextCornerResize(x, y, r, a) } }
    val onCommitDrawStrokeCb = remember(vm) { { s: DrawStroke -> vm.commitDrawStroke(s) } }
    val onCancelEraseLoupeCb = remember(vm) { { vm.closeEraseColorLoupe() } }
    val onTwoFingerUndoCb = remember(vm) { { vm.undo() } }
    val onClickOverflowBadgeCb = remember(vm) { { _: String -> vm.addLinkedTextFrameFromSelected() } }
    val onUpdateWrapEdgePointsCb = remember(vm) { { lid: String, pts: List<StrokePoint>, rec: Boolean -> vm.updateWrapEdgePoints(lid, pts, rec) } }

    CanvasWorkspace(
        project = project,
        isZoomMode = ui.isZoomMode,
        activeTool = ui.activeTool,
        onExitZoomMode = onExitZoomModeCb,
        isToolActive = isAnyToolActive,
        isRulerEnabled = ui.isRulerEnabled,
        rulerUnit = ui.rulerUnit,
        onSelectRulerUnit = onSelectRulerUnitCb,
        isGridEnabled = ui.isGridEnabled,
        isGridEditMode = ui.isGridEditMode,
        isPreviewMode = ui.isPreviewMode,
        gridConfig = ui.gridConfig,
        selectedGuide = ui.selectedGuide,
        rulerVerticalGuides = ui.rulerVerticalGuides,
        rulerHorizontalGuides = ui.rulerHorizontalGuides,
        selectedRulerGuide = ui.selectedRulerGuide,
        isDrawMode = ui.isDrawMode,
        drawColor = ui.drawColor,
        drawSize = ui.drawSize,
        drawIsEraser = ui.drawIsEraser,
        drawSmoothness = ui.drawSmoothness,
        drawFillInside = ui.drawFillInside,
        drawIsDashed = ui.drawIsDashed,
        drawIsNeon = ui.drawIsNeon,
        drawNeonRadius = ui.drawNeonRadius,
        isBezierLayerEditMode = (ui.activeTool == ToolKey.BEZIER_EDITOR && project.selectedLayer is BezierLayer && !ui.bezierTextMode),
        bezierEditMode = ui.bezierEditMode,
        selectedBezierNodeIdx = ui.selectedBezierNodeIdx,
        onSelectBezierNode = onSelectBezierNodeCb,
        onUpdateBezierLayer = onUpdateBezierLayerCb,
        isMaskEditMode = ui.isMaskEditMode,
        maskEditTabIsBezier = ui.maskEditTabIsBezier,
        maskEditMode = ui.maskEditMode,
        maskBrushSize = ui.maskBrushSize,
        onPaintRasterMaskStroke = onPaintRasterMaskCb,
        selectedBezierIndex = selectedBezierIndex,
        onSelectBezierIndex = onSelectBezierIndex,
        onUpdateShapeMask = onUpdateShapeMask,
        onUpdateBezierMask = onUpdateBezierMask,
        isFilterBrushInteractive = isFilterBrushInteractive,
        isFilterBrushGlobal = isGlobalFxTool,
        filterBrushSize = ui.filterBrushSize,
        onPaintFilterBrushStroke = { x0, y0, x1, y1, persist ->
            if (isGlobalFxTool) vm.paintGlobalFilterBrushStroke(x0, y0, x1, y1, persist)
            else vm.paintLayerFilterBrushStroke(x0, y0, x1, y1, persist)
        },
        isLiquifyInteractive = isLiquifyActive,
        liquifyMode = liqModeInt,
        liquifyBrushNorm = ((activePsFilter?.param1 ?: 45f) / 100f * 0.30f).coerceIn(0.05f, 0.36f),
        liquifyStrength = ((activePsFilter?.param2 ?: 65f) / 100f).coerceIn(0.1f, 1f),
        onAddLiquifyOp = onAddLiquifyOpCb,
        isPerspectiveEditMode = (ui.activeTool == ToolKey.LAYER_PERSPECTIVE || ui.activeTool == ToolKey.TEXT_PERSPECTIVE),
        onUpdatePerspective = onUpdatePerspectiveCb,
        vectorizePreview = ui.vectorizePreview,
        onSelectGuide = onSelectGuideCb,
        onMoveGuide = onMoveGuideCb,
        onAddRulerGuide = onAddRulerGuideCb,
        onMoveRulerGuide = onMoveRulerGuideCb,
        onSelectRulerGuide = onSelectRulerGuideCb,
        onRemoveRulerGuide = onRemoveRulerGuideCb,
        onRemoveSelectedRulerGuide = onRemoveSelectedRulerGuideCb,
        onClearAllRulerGuides = onClearAllRulerGuidesCb,
        onToggleMagnetSnap = onToggleMagnetSnapCb,
        onZoomPercentChanged = onZoomPercentChangedCb,
        resetZoomTrigger = ui.resetZoomTrigger,
        onSelectLayer = onSelectLayerCb,
        onEditTextLayer = onEditTextLayerCb,
        onEditShapeOrVectorAsPenTool = onEditShapeOrVectorAsPenToolCb,
        onBeginGesture = onBeginGestureCb,
        onEndGesture = onEndGestureCb,
        onTransformLayer = onTransformLayerCb,
        onUpdateShapeGeometry = onUpdateShapeGeometryCb,
        onUpdateBezierGeometry = onUpdateBezierGeometryCb,
        onUpdateTextBox = onUpdateTextBoxCb,
        onCommitTextCornerResize = onCommitTextCornerResizeCb,
        onCommitDrawStroke = onCommitDrawStrokeCb,
        isEraseLoupeActive = ui.isEraseLoupeActive,
        onConfirmEraseLoupe = { picked -> vm.applyEraseLoupeColor(ui.eraseLoupeRuleIndex, picked) },
        onCancelEraseLoupe = onCancelEraseLoupeCb,
        liveTransformFlow = vm.liveTransform,
        onTwoFingerUndo = onTwoFingerUndoCb,
        onClickOverflowBadge = onClickOverflowBadgeCb,
        onUpdateWrapEdgePoints = onUpdateWrapEdgePointsCb,
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun LumaBottomDockHost(
    vm: LumaViewModel,
    project: ProjectState,
    ui: LumaUiState,
    selectedBezierIndex: Int?,
    onSelectBezierIndex: (Int?) -> Unit,
    onUpdateShapeMask: (ShapeMaskConfig, Boolean) -> Unit,
    onUpdateBezierMask: (BezierMaskConfig, Boolean) -> Unit,
    onUpdateRasterMask: (RasterMaskConfig) -> Unit,
    onPickTexture: () -> Unit,
    onImportImage: () -> Unit,
    onReselectImage: () -> Unit,
    onPickBgFromGallery: () -> Unit,
    onPickBgFromCamera: () -> Unit,
    onOpenProSuiteDialog: (ProSuiteDialogType) -> Unit
) {
    BottomGlassDock(
        modifier = Modifier.zIndex(20f),
        project = project,
        ui = ui,
        selectedBezierIndex = selectedBezierIndex,
        onSelectBezierIndex = onSelectBezierIndex,
        onSelectTab = { vm.setActiveTab(it) },
        onToggleTool = { vm.toggleTool(it) },
        onApplyToolDrawer = { vm.applyToolDrawer() },
        onCancelToolDrawer = { vm.cancelToolDrawer() },
        onAddText = { vm.addTextLayer(openEditor = true) },
        onEditText = { vm.openTextEditor(it) },
        onOpenProjectBrowser = {
            vm.refreshLibraries()
            vm.setDialogFlags(showProjectBrowserDialog = true)
        },
        onStartDefaultProject = { vm.startDefaultProject() },
        onOpenProAdjust = { forLayer -> vm.openProAdjust(forLayer) },
        onOpenEraseEditor = {
            LumaAnalytics.trackEvent("use_eraser", "classic")
            vm.setDialogFlags(showEraseEditor = true)
        },
        onOpenModernErase = {
            LumaAnalytics.trackEvent("use_eraser", "modern")
            vm.setDialogFlags(showModernEraseEditor = true)
        },
        onOpenMaskMode = { isBezier ->
            vm.setDialogFlags(isMaskEditMode = true, maskEditMode = if (isBezier) 1 else 0)
        },
        onOpenEraseColorLoupe = { ruleIdx -> vm.openEraseColorLoupe(ruleIdx) },
        onCloseMaskMode = { vm.setDialogFlags(isMaskEditMode = false) },
        onSelectMaskTab = { tab -> vm.setDialogFlags(maskEditMode = tab) },
        onUpdateShapeMask = onUpdateShapeMask,
        onUpdateBezierMask = onUpdateBezierMask,
        onUpdateRasterMask = onUpdateRasterMask,
        onUpdateMaskBrush = { sz, hard, rev -> vm.updateMaskBrushSettings(sz, hard, rev) },
        onClearRasterMask = { vm.clearRasterMask() },
        onToggleFilterBrush = { isGlobal -> vm.toggleFilterBrush(isGlobal = isGlobal) },
        onUpdateFilterBrush = { sz, er -> vm.updateFilterBrushSettings(sz, er) },
        onClearFilterBrush = { isGlobal ->
            if (isGlobal) vm.clearGlobalFilterBrushMask() else vm.clearLayerFilterBrushMask()
        },
        onPickTexture = onPickTexture,
        onBeginGesture = { vm.beginGestureBatch() },
        onEndGesture = { vm.endGestureBatch() },
        onUpdateText = { record, fn -> vm.updateSelectedText(record, fn) },
        onUpdateLayer = { record, fn -> vm.updateSelectedLayer(record, fn) },
        onUpdateShape = { record, fn -> vm.updateSelectedShape(record, fn) },
        onUpdateImage = { record, fn -> vm.updateSelectedImage(record, fn) },
        onUpdateTransform = { x, y, sx, sy, rot, rec ->
            vm.updateSelectedLayerTransform(x, y, sx, sy, rot, rec)
        },
        liveTransformFlow = vm.liveTransform,
        onUpdateLiveTransform = { id, x, y, sx, sy, rot, fs ->
            vm.updateLiveTransform(id, x, y, sx, sy, rot, fs)
        },
        onCommitLiveTransform = { vm.commitLiveTransform() },
        onDuplicateSelected = { project.selectedLayerId?.let { vm.duplicateLayer(it) } },
        onDeleteSelected = { project.selectedLayerId?.let { vm.deleteLayer(it) } },
        onToFrontSelected = { project.selectedLayerId?.let { vm.bringToFront(it) } },
        onToBackSelected = { project.selectedLayerId?.let { vm.sendToBack(it) } },
        onAlignRelative = { h, v, alignTo ->
            vm.alignSelectedRelative(h, v, alignTo, recordHistory = (ui.activeTool == ToolKey.NONE))
        },
        onDistributeLayers = { mode, alignTo, gap ->
            vm.distributeLayers(mode, alignTo, gap, recordHistory = (ui.activeTool == ToolKey.NONE))
        },
        onImportImage = onImportImage,
        onReselectImage = onReselectImage,
        onOpenCrop = { vm.setDialogFlags(showCropDialog = true, cropIsForBackground = false) },
        onAddShape = { vm.addShapeLayer(it) },
        onOpenStickers = { vm.openStickerDrawer() },
        onAddStickerItem = { item -> vm.addImageAssetLayer(item.fullAssetPath, item.title) },
        onAddCustomSticker = { path, title -> vm.addImageAssetLayer(path, title) },
        onOpenBezierCreator = { vm.openBezierCreator() },
        onSetBezierEditMode = { vm.setBezierEditMode(it) },
        onToggleBezierTextMode = { vm.setBezierTextMode(!ui.bezierTextMode) },
        onOpenBezierFontDialog = { vm.setDialogFlags(showBezierFontDialog = true) },
        onSelectBezierNode = { vm.selectBezierNode(it) },
        onUpdateBezierLayer = { record, fn -> vm.updateSelectedBezier(record, fn) },
        onOpenArrowCreator = { vm.openArrowCreator() },
        onUpdateArrowLayer = { record, fn -> vm.updateSelectedArrow(record, fn) },
        onUpdateVectorLayer = { record, fn -> vm.updateSelectedVector(record, fn) },
        onOpenImageTrace = { isColor -> vm.openImageTrace(isColor) },
        onUpdateVectorizeParams = { m, c, s, rb, thr, inv, desp, gs, sg, cf ->
            vm.updateVectorizeParams(m, c, s, rb, thr, inv, desp, gs, sg, cf)
        },
        onApplyVectorize = { vm.applyVectorizeToCanvas(openNodeEditor = false) },
        onApplyVectorizeAndEditNodes = { vm.applyVectorizeToCanvas(openNodeEditor = true) },
        onConvertLayerToEditNodes = { lid -> vm.convertLayerToBezierPenTool(lid) },
        onSelectSiblingBezier = { delta -> vm.selectSiblingBezierInGroup(delta) },
        onSaveVectorSvg = { fmt -> vm.saveVectorizeAsSvg(fmt) },
        onEnterDrawMode = { vm.enterDrawMode() },
        onExitDrawMode = { commit -> vm.exitDrawMode(commit) },
        onUpdateBrush = { c, s, e, sm, fi, da, ne, nr ->
            vm.updateBrushSettings(c, s, e, sm, fi, da, ne, nr)
        },
        onUndoDrawStroke = { vm.undoLastDrawStroke() },
        onSetBackground = { vm.setBackground(it) },
        onOpenImageSize = { vm.setDialogFlags(showCustomBgSizeDialog = true) },
        onOpenBgCrop = { vm.setDialogFlags(showCropDialog = true, cropIsForBackground = true) },
        onOpenBgGallery = { vm.setDialogFlags(showBgGalleryDialog = true) },
        onPickBgFromGallery = onPickBgFromGallery,
        onPickBgFromCamera = onPickBgFromCamera,
        onRotateCanvas90 = { vm.rotateCanvas90Step() },
        onUpdateEffects = { record, fn -> vm.updateGlobalEffects(record, fn) },
        onApplyPreset = { vm.applyPreset(it) },
        onApplyPlabPreset = { vm.applyPlabPreset(it) },
        onResizeCanvas = { w, h -> vm.setCanvasSize(w, h, dontRecrop = false) },
        onOpenTextStylesBrowser = {
            vm.refreshLibraries()
            vm.setDialogFlags(showTextStylesDialog = true)
        },
        onUngroupLayer = { gid -> vm.ungroupLayer(gid) },
        onEditInsideGroup = { gid -> vm.selectChildInsideGroup(gid) },
        onSelectParentGroup = { lid -> vm.selectParentGroup(lid) },
        onSaveTextStyle = { vm.saveCurrentTextStyle() },
        onOpenProSuiteDialog = onOpenProSuiteDialog,
        onAutoFitTextFontSize = { vm.autoFitSelectedTextSize() },
        onPickDesignerIcon = { vm.addDesignerVectorIcon(it) },
        onCommitEditedImageBitmap = { lid, bmp -> vm.commitEditedImageBitmap(lid, bmp) },
        onOpenTextFrame = {
            LumaAnalytics.trackEvent("text_frame", "create")
            vm.openTextFrameCreator()
        },
        onAddLinkedTextFrame = { vm.addLinkedTextFrameFromSelected() },
        onLinkFramesFlow = { ids -> vm.linkFramesIntoFlow(ids) },
        onUnlinkFrameFlow = { vm.unlinkSelectedFrameFromFlow() },
        onUpdateInShapeText = { rec, sync, fn -> vm.updateSelectedInShapeText(rec, sync, fn) },
        onOpenInShapeFontDialog = { vm.setDialogFlags(showFontDialog = true) },
        onSelectLayerById = { lid -> vm.selectLayer(lid) },
        onTogglePreviewMode = { vm.togglePreviewMode() },
        onUpdateGridConfig = { updater -> vm.updateGridConfig(updater) },
        onInsertColumnBreak = { vm.insertBreakTokenInSelectedText(org.lumalab.app.engine.TextWrapEngine.CHAR_COLUMN_BREAK) },
        onInsertBoxBreak = { vm.insertBreakTokenInSelectedText(org.lumalab.app.engine.TextWrapEngine.CHAR_BOX_BREAK) }
    )
}

@Composable
private fun LumaLayerDrawerHost(
    vm: LumaViewModel,
    project: ProjectState,
    ui: LumaUiState,
    modifier: Modifier = Modifier
) {
    SlideOutLayerDrawer(
        visible = ui.isLayerDrawerOpen && !ui.isFullscreenMode && ui.batchToolMode == BatchToolMode.NONE,
        layers = project.layers,
        selectedLayerId = project.selectedLayerId,
        multiSelectedIds = ui.multiSelectedIds,
        isMultiSelectMode = ui.isMultiSelectMode,
        isBatchMenuExpanded = ui.isBatchMenuExpanded,
        onEnterMultiSelect = { vm.enterMultiSelectMode() },
        onExitMultiSelect = { vm.exitMultiSelectMode() },
        onToggleBatchMenu = { vm.toggleBatchMenuExpanded() },
        onUpdateMultiSelectedIds = { vm.setMultiSelectedLayerIds(it) },
        onOpenBatchTool = { vm.openBatchTool(it) },
        onSelectLayer = { vm.selectLayer(it) },
        onToggleVisibility = { vm.toggleLayerVisibility(it) },
        onToggleLock = { vm.toggleLayerLock(it) },
        onToggleClippingMask = { vm.toggleLayerClippingMask(it) },
        onUpdateLayerClipAdjust = { lid, px, py, z, rec -> vm.updateLayerClipAdjust(lid, px, py, z, rec) },
        onDuplicateLayer = { vm.duplicateLayer(it) },
        onOpenLayerSize = { lid ->
            val target = project.layers.firstOrNull { it.id == lid }
            val key = if (target is TextLayer) ToolKey.TEXT_SIZE else ToolKey.LAYER_SIZE
            vm.openToolForLayer(lid, key)
        },
        onOpenLayerRotate = { lid ->
            val target = project.layers.firstOrNull { it.id == lid }
            val key = if (target is TextLayer) ToolKey.TEXT_ROTATE else ToolKey.LAYER_ROTATE
            vm.openToolForLayer(lid, key)
        },
        onDeleteLayer = { vm.deleteLayer(it) },
        onBringToFront = { vm.bringToFront(it) },
        onSendToBack = { vm.sendToBack(it) },
        onMoveLayerOrder = { from, to -> vm.moveLayerOrder(from, to) },
        onReorderLayerWithParent = { lid, toIdx, pid -> vm.reorderLayerWithParent(lid, toIdx, pid) },
        onGroupLayers = { ids -> vm.groupSelectedLayers(ids) },
        onAddLayersToGroup = { ids, gid -> vm.addLayersToGroup(ids, gid) },
        onRemoveFromFolder = { lid -> vm.removeLayerFromGroup(lid) },
        onMergeLayers = { ids -> vm.mergeLayers(ids) },
        onEditInsideGroup = { gid -> vm.selectChildInsideGroup(gid) },
        onBatchDelete = { ids -> vm.batchDeleteLayers(ids) },
        onBatchMove = { ids, dx, dy, rec -> vm.batchMoveLayers(ids, dx, dy, rec) },
        onBatchScale = { ids, f, rec -> vm.batchScaleLayers(ids, f, rec) },
        onBatchRotate = { ids, deg, rec -> vm.batchRotateLayers(ids, deg, rec) },
        onBatchAlignRelative = { ids, h, v -> vm.batchAlignRelative(ids, h, v) },
        onBatchToggleVisibility = { ids -> vm.batchToggleVisibility(ids) },
        onBatchToggleLock = { ids -> vm.batchToggleLock(ids) },
        onBatchDuplicate = { ids -> vm.batchDuplicateLayers(ids) },
        onBatchCopyToClipboard = { ids -> vm.copySelectedToClipboard(ids) },
        onBatchOpacity = { ids, op, rec -> vm.batchUpdateOpacity(ids, op, rec) },
        onBeginGesture = { vm.beginGestureBatch() },
        onEndGesture = { vm.endGestureBatch() },
        onCreateGroup = { ids -> vm.createGroup(ids) },
        onToggleGroupExpanded = { gid -> vm.toggleGroupExpanded(gid) },
        onUngroupLayer = { gid -> vm.ungroupLayer(gid) },
        onRenameLayer = { lid, name -> vm.renameLayer(lid, name) },
        onMoveLayerToGroup = { lid, gid -> vm.moveLayerToGroup(lid, gid) },
        onUpdateLayerBlendMode = { lid, bm -> vm.updateLayerBlendMode(lid, bm) },
        onUpdateLayerOpacity = { lid, op, rec -> vm.updateLayerOpacity(lid, op, rec) },
        onLinkTextFrames = { ids -> vm.linkFramesIntoFlow(ids) },
        modifier = modifier
    )
}

@Composable
private fun LumaBatchBarHost(
    vm: LumaViewModel,
    project: ProjectState,
    ui: LumaUiState,
    canUndoBatchAlign: Boolean,
    modifier: Modifier = Modifier
) {
    PixelLabBatchBottomBar(
        mode = ui.batchToolMode,
        layers = project.layers,
        selectedIds = ui.multiSelectedIds,
        onSwitchMode = { vm.switchBatchTool(it) },
        onMove = { dx, dy -> vm.batchMoveLayers(ui.multiSelectedIds, dx, dy, recordHistory = false) },
        onScale = { factor -> vm.batchScaleLayers(ui.multiSelectedIds, factor, recordHistory = false) },
        onScaleTotal = { factor -> vm.batchScaleToFactor(ui.multiSelectedIds, factor, recordHistory = false) },
        onRotate = { deg -> vm.batchRotateLayers(ui.multiSelectedIds, deg, recordHistory = false) },
        onAlignElements = { h, v -> vm.batchAlignElements(ui.multiSelectedIds, h, v, recordHistory = false) },
        onAlignRelative = { h, v -> vm.batchAlignRelative(ui.multiSelectedIds, h, v, recordHistory = false) },
        onOpacity = { op -> vm.batchUpdateOpacity(ui.multiSelectedIds, op, recordHistory = false) },
        canUndoStep = canUndoBatchAlign,
        onUndoStep = { vm.undoBatchAlignStep() },
        onConfirm = { vm.commitBatchTool() },
        onCancel = { vm.cancelBatchTool() },
        modifier = modifier
    )
}

@Composable
private fun SmallPageActionBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .background(Color(0xFF222222))
            .border(1.dp, Color(0xFF3A3A3A))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(14.dp))
    }
}
