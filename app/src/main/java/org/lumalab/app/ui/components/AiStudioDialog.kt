package org.lumalab.app.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.lumalab.app.assets.DesignerIconCatalog
import org.lumalab.app.assets.DesignerVectorIcon
import org.lumalab.app.engine.*
import org.lumalab.app.model.*
import org.lumalab.app.state.LumaUiState
import org.lumalab.app.ui.icons.LumaLabIcons

@Stable
class AiStudioUiStateHolder(initialBillingMode: AiBillingMode) {
    var cfg by mutableStateOf(AiConfig())
    var savedSlots by mutableStateOf<List<CustomApiSlot>>(emptyList())
    var fallbackChain by mutableStateOf<List<FallbackStep>>(emptyList())
    var chatHistory by mutableStateOf<List<AiChatSession>>(emptyList())
    var deviceProfile by mutableStateOf<AiDeviceProfile?>(null)
    var activeBrandProfile by mutableStateOf<BrandKitProfile?>(null)

    var showDrawer by mutableStateOf(false)
    var showSettings by mutableStateOf(false)
    var showModelMenu by mutableStateOf(false)
    var showAiFontPicker by mutableStateOf(false)
    var showBackConfirm by mutableStateOf(false)
    var settingsTab by mutableIntStateOf(0)
    var keyVaultTab by mutableStateOf(initialBillingMode)

    var prompt by mutableStateOf("")
    var activeChip by mutableStateOf(AiActiveChip.DESIGN_AGENT)
    var selectedAspectRatio by mutableStateOf("Canvas")
    var variationsCount by mutableIntStateOf(1)
    var generateThreeLayouts by mutableStateOf(false)
    var attachedRefs by mutableStateOf<List<AiReferenceAttachment>>(emptyList())
    var pendingPaidCostConfirm by mutableStateOf<Pair<PaidCostEstimate, () -> Unit>?>(null)
    var dismissedAutoLayerId by mutableStateOf<String?>(null)
    var targetFraction by mutableFloatStateOf(0.52f)
    var pendingNotifDownload by mutableStateOf<Pair<String, Boolean>?>(null)
}

@Composable
fun AiStudioDialog(
    ui: LumaUiState,
    project: ProjectState = ProjectState(),
    hasSelectedImage: Boolean,
    selectedLayer: CanvasLayer? = null,
    onDismiss: () -> Unit,
    onRunDesignPrompt: (String, AiConfig, Bitmap?, Boolean) -> Unit,
    onRunAiChipCommand: (String, AiConfig, AiActiveChip, List<AiReferenceAttachment>, String, Int, Boolean) -> Unit = { _, _, _, _, _, _, _ -> },
    onApplyLayoutBlueprint: (String, List<AiReferenceAttachment>) -> Unit = { _, _ -> },
    onMagicResize: (Int, Int) -> Unit = { _, _ -> },
    onGenerateImage: (String, AiConfig) -> Unit,
    onRemoveBgApi: (AiConfig) -> Unit,
    onApplyBlur: (Int) -> Unit = {},
    onNewChat: () -> Unit = {},
    onLoadChatSession: (AiChatSession) -> Unit = {},
    onCancelAi: () -> Unit = {},
    onOpenUpscale4K: () -> Unit = {},
    onOpenExtractPosterBg: () -> Unit = {},
    onInsertVectorIcon: (DesignerVectorIcon) -> Unit = {},
    onAddTextFromAi: (String) -> Unit = {},
    onApply4KToCanvas: (String, String?) -> Unit = { _, _ -> },
    onDownload4K: (String) -> Unit = {},
    onUndoAiEdit: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.toFloat().coerceAtLeast(600f)
    val state = remember { AiStudioUiStateHolder(AiRouter.loadBillingMode(ctx)) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            AiModelDownloader.restorePausedStates(ctx)
        }
        val (loadedCfg, loadedSlots, loadedChain, prof) = withContext(Dispatchers.IO) {
            listOf(
                AiStudioEngine.loadConfig(ctx),
                AiStudioEngine.loadSavedSlots(ctx),
                AiStudioEngine.loadFallbackChain(ctx),
                AiDeviceProfiler.probe(ctx)
            )
        }
        @Suppress("UNCHECKED_CAST")
        run {
            state.cfg = loadedCfg as AiConfig
            state.savedSlots = loadedSlots as List<CustomApiSlot>
            state.fallbackChain = loadedChain as List<FallbackStep>
            state.deviceProfile = prof as AiDeviceProfile
        }
        state.activeBrandProfile = withContext(Dispatchers.IO) { BrandKitManager.getActiveProfile(ctx) }
    }
    LaunchedEffect(ui.aiChatMessages.size) {
        state.chatHistory = withContext(Dispatchers.IO) { AiStudioEngine.loadChatSessions(ctx) }
    }
    LaunchedEffect(selectedLayer?.id) { state.dismissedAutoLayerId = null }
    LaunchedEffect(state.showSettings, state.showDrawer) {
        if (state.showSettings || state.showDrawer) state.targetFraction = 1.0f
    }

    val sheetFraction by animateFloatAsState(
        targetValue = state.targetFraction.coerceIn(0.36f, 1.0f),
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
        label = "ai_sheet_fraction"
    )
    val isFullScreen = sheetFraction >= 0.92f
    val onDemandDownloads by AiModelDownloader.activeDownloads.collectAsState()
    val modelsRevision by AiModelDownloader.modelsRevision.collectAsState()

    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        state.pendingNotifDownload?.let { (id, isRes) ->
            if (isRes) AiDownloadService.resumeDownload(ctx, id) else AiDownloadService.startDownload(ctx, id)
        }
        state.pendingNotifDownload = null
    }
    val multiImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val remaining = (6 - state.attachedRefs.size).coerceAtLeast(0)
        if (remaining == 0) {
            Toast.makeText(ctx, "Max 6 reference images attached", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        scope.launch(Dispatchers.IO) {
            val added = uris.take(remaining).mapIndexedNotNull { idx, u ->
                BitmapUtils.decodeBoundedUri(ctx, u, minOf(1440, DeviceTierManager.maxEffectEdgePx))?.let {
                    AiReferenceAttachment(tag = AiRefTag.PHOTO, bitmap = it, label = "Photo ${state.attachedRefs.size + idx + 1}")
                }
            }
            if (added.isNotEmpty()) {
                withContext(Dispatchers.Main) { state.attachedRefs = (state.attachedRefs + added).take(6) }
            }
        }
    }

    BackHandler(enabled = true) {
        when {
            state.showDrawer -> state.showDrawer = false
            state.showSettings -> state.showSettings = false
            isFullScreen -> state.targetFraction = 0.52f
            else -> state.showBackConfirm = true
        }
    }

    val activeAutoLayer = selectedLayer?.takeIf { it.id != state.dismissedAutoLayerId }
    val autoSelectedImage = activeAutoLayer as? ImageLayer
    val autoSelectedThumb by produceState<Bitmap?>(
        initialValue = autoSelectedImage?.imagePath?.let { BitmapUtils.getCachedBitmap(it, 220, allowSyncDecode = false) },
        key1 = autoSelectedImage?.imagePath
    ) {
        val path = autoSelectedImage?.imagePath ?: run { value = null; return@produceState }
        value = withContext(Dispatchers.IO) { BitmapUtils.getCachedBitmap(path, 220, allowSyncDecode = true) }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(ui.aiChatMessages.size, ui.aiBusy) {
        if (ui.aiChatMessages.isNotEmpty()) listState.animateScrollToItem(ui.aiChatMessages.lastIndex)
    }

    val allInstalledFonts = remember(ui.userCustomFonts, ui.bundledFonts) {
        (ui.userCustomFonts + ui.bundledFonts).distinctBy { it.key }
    }

    fun triggerDownload(modelId: String, isResume: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            state.pendingNotifDownload = modelId to isResume
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            if (isResume) AiDownloadService.resumeDownload(ctx, modelId) else AiDownloadService.startDownload(ctx, modelId)
        }
    }

    fun openUrl(url: String) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(ctx, url, Toast.LENGTH_LONG).show() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(120f)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        val topCorner = if (isFullScreen) 0.dp else 22.dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(sheetFraction)
                .clip(RoundedCornerShape(topStart = topCorner, topEnd = topCorner))
                .background(if (isFullScreen) Color(0xFF0E0E0E) else Color(0xFF141414))
                .border(
                    width = if (isFullScreen) 0.dp else 1.dp,
                    color = if (isFullScreen) Color.Transparent else Color(0xFF3D3D3D),
                    shape = RoundedCornerShape(topStart = topCorner, topEnd = topCorner)
                )
                .clickable(enabled = false) {}
        ) {
            AiSheetDragHandle(
                screenHeightDp = screenHeightDp,
                isFullScreen = isFullScreen,
                onDragFractionDelta = { delta -> state.targetFraction = (state.targetFraction + delta).coerceIn(0.25f, 1.0f) },
                onDragSettled = {
                    when {
                        state.targetFraction < 0.34f -> onDismiss()
                        state.targetFraction > 0.72f -> state.targetFraction = 1.0f
                        else -> state.targetFraction = 0.52f
                    }
                },
                onToggleSize = { state.targetFraction = if (isFullScreen) 0.52f else 1.0f }
            )

            AiStudioTopBar(
                ctx = ctx,
                state = state,
                onNewChat = {
                    onNewChat()
                    state.chatHistory = AiStudioEngine.loadChatSessions(ctx)
                },
                onDismiss = onDismiss
            )

            // Direct lightweight branch (replaces oversized AnimatedContent lambda that caused Android 17 VerifyError)
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (state.showSettings) {
                    AiSettingsPanel(
                        ctx = ctx,
                        cfg = state.cfg,
                        settingsTab = state.settingsTab,
                        keyVaultTab = state.keyVaultTab,
                        deviceProfile = state.deviceProfile,
                        savedSlots = state.savedSlots,
                        fallbackChain = state.fallbackChain,
                        onDemandDownloads = onDemandDownloads,
                        modelsRevision = modelsRevision,
                        allFonts = allInstalledFonts,
                        onSelectTab = { state.settingsTab = it },
                        onChangeVaultTab = { state.keyVaultTab = it },
                        onUpdateConfig = { state.cfg = it },
                        onUpdateSlots = { state.savedSlots = it },
                        onUpdateFallbackChain = { state.fallbackChain = it },
                        onTriggerDownload = ::triggerDownload,
                        onOpenUrl = ::openUrl
                    )
                } else {
                    AiStudioChatPanel(
                        ctx = ctx,
                        ui = ui,
                        state = state,
                        isFullScreen = isFullScreen,
                        listState = listState,
                        activeAutoLayer = activeAutoLayer,
                        autoSelectedThumb = autoSelectedThumb,
                        allInstalledFonts = allInstalledFonts,
                        onPickImages = { multiImagePicker.launch("image/*") },
                        onRunAiChipCommand = onRunAiChipCommand,
                        onApplyLayoutBlueprint = onApplyLayoutBlueprint,
                        onMagicResize = onMagicResize,
                        onCancelAi = onCancelAi,
                        onInsertVectorIcon = onInsertVectorIcon,
                        onAddTextFromAi = onAddTextFromAi,
                        onApply4KToCanvas = onApply4KToCanvas,
                        onDownload4K = onDownload4K,
                        onUndoAiEdit = onUndoAiEdit
                    )
                }
            }
        }

        AiHistoryDrawerOverlay(
            ctx = ctx,
            ui = ui,
            state = state,
            onNewChat = onNewChat,
            onLoadChatSession = onLoadChatSession,
            modifier = Modifier.align(Alignment.CenterStart)
        )
    }

    if (state.showAiFontPicker) {
        AiFontPickerDialog(
            allInstalledFonts = allInstalledFonts,
            pinnedHeadingFontKey = state.cfg.pinnedHeadingFontKey,
            pinnedBodyFontKey = state.cfg.pinnedBodyFontKey,
            onResetAuto = { state.cfg = state.cfg.copy(pinnedHeadingFontKey = null, pinnedBodyFontKey = null) },
            onSelectFont = { isHeading, key ->
                state.cfg = if (isHeading) state.cfg.copy(pinnedHeadingFontKey = key)
                else state.cfg.copy(pinnedBodyFontKey = key)
                AiStudioEngine.saveConfig(ctx, state.cfg)
            },
            onDismiss = { state.showAiFontPicker = false }
        )
    }

    if (state.showBackConfirm) {
        BackConfirmAlertDialog(
            onDismissCancel = { state.showBackConfirm = false },
            onConfirmBack = { state.showBackConfirm = false; onDismiss() }
        )
    }

    state.pendingPaidCostConfirm?.let { (est, onProceed) ->
        AiPaidCostConfirmDialog(
            est = est,
            onDismiss = { state.pendingPaidCostConfirm = null },
            onConfirm = { state.pendingPaidCostConfirm = null; onProceed() }
        )
    }
}

@Composable
private fun AiSheetDragHandle(
    screenHeightDp: Float,
    isFullScreen: Boolean,
    onDragFractionDelta: (Float) -> Unit,
    onDragSettled: () -> Unit,
    onToggleSize: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        onDragFractionDelta(-dragAmount / (screenHeightDp * density))
                    },
                    onDragEnd = onDragSettled
                )
            }
            .clickable(onClick = onToggleSize)
            .padding(top = 8.dp, bottom = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0xFF42485E))
        )
    }
}

@Composable
private fun AiStudioTopBar(
    ctx: Context,
    state: AiStudioUiStateHolder,
    onNewChat: () -> Unit,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier.size(34.dp).clip(CircleShape).clickable {
                    if (state.showSettings) state.showSettings = false
                    else {
                        state.chatHistory = AiStudioEngine.loadChatSessions(ctx)
                        state.showDrawer = true
                    }
                },
                contentAlignment = Alignment.Center
            ) {
                Text(if (state.showSettings) "←" else "≡", color = Color.White, fontSize = if (state.showSettings) 19.sp else 23.sp)
            }
            if (state.showSettings) {
                Text("AI Settings", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            } else {
                Box {
                    val prof = state.deviceProfile ?: AiDeviceProfiler.probe(ctx)
                    val activeModelLabel = resolveActiveHeaderModelLabel(state.cfg, state.activeChip, prof)
                    Row(
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { state.showModelMenu = true }
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "$activeModelLabel • ${state.cfg.billingMode.label} • ${state.cfg.effortLevel}",
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text("▾", color = Color(0xFF9E9E9E), fontSize = 13.sp)
                    }
                    AiModelPickerMenu(
                        expanded = state.showModelMenu,
                        ctx = ctx,
                        cfg = state.cfg,
                        activeChip = state.activeChip,
                        deviceProfile = prof,
                        savedSlots = state.savedSlots,
                        onDismiss = { state.showModelMenu = false },
                        onConfigUpdated = { state.cfg = it },
                        onBillingModeChanged = { state.keyVaultTab = it },
                        onOpenSettings = {
                            state.keyVaultTab = state.cfg.billingMode
                            state.showSettings = true
                        }
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!state.showSettings) {
                Box(modifier = Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onNewChat), contentAlignment = Alignment.Center) {
                    Text("✎", color = Color.White, fontSize = 17.sp)
                }
            }
            Box(modifier = Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                Text("✕", color = Color.White, fontSize = 16.sp)
            }
        }
    }
}

private fun resolveActiveHeaderModelLabel(
    cfg: AiConfig,
    chip: AiActiveChip,
    prof: AiDeviceProfile
): String {
    val isImgChip = chip == AiActiveChip.GENERATE_IMAGE || chip == AiActiveChip.EDIT_IMAGE
    if (isImgChip && cfg.imageProvider != AiProvider.AUTO && cfg.imageModel.isNotBlank()) {
        return AiRouter.modelRegistry.firstOrNull {
            it.provider == cfg.imageProvider && it.modelId == cfg.imageModel && it.billingMode == cfg.billingMode
        }?.displayName?.substringBefore(" (") ?: cfg.imageModel
    }
    if (cfg.provider == AiProvider.AUTO) return "Auto Chain"
    return AiRouter.modelRegistry.firstOrNull {
        it.provider == cfg.provider && it.modelId == cfg.model && it.billingMode == cfg.billingMode
    }?.displayName?.substringBefore(" (")
        ?: cfg.model.ifBlank { cfg.provider.displayName }
}

@Composable
private fun AiStudioChatPanel(
    ctx: Context,
    ui: LumaUiState,
    state: AiStudioUiStateHolder,
    isFullScreen: Boolean,
    listState: LazyListState,
    activeAutoLayer: CanvasLayer?,
    autoSelectedThumb: Bitmap?,
    allInstalledFonts: List<FontEntry>,
    onPickImages: () -> Unit,
    onRunAiChipCommand: (String, AiConfig, AiActiveChip, List<AiReferenceAttachment>, String, Int, Boolean) -> Unit,
    onApplyLayoutBlueprint: (String, List<AiReferenceAttachment>) -> Unit,
    onMagicResize: (Int, Int) -> Unit,
    onCancelAi: () -> Unit,
    onInsertVectorIcon: (DesignerVectorIcon) -> Unit,
    onAddTextFromAi: (String) -> Unit,
    onApply4KToCanvas: (String, String?) -> Unit,
    onDownload4K: (String) -> Unit,
    onUndoAiEdit: () -> Unit
) {
    val inf = rememberInfiniteTransition(label = "gemini_pulse")
    val pulseAlpha by inf.animateFloat(
        initialValue = 0.4f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse_a"
    )

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            if (ui.aiChatMessages.isEmpty()) {
                item {
                    AiEmptyChatStarter(
                        ctx = ctx,
                        isFullScreen = isFullScreen,
                        hasAutoImg = activeAutoLayer is ImageLayer,
                        state = state,
                        onRunAiChipCommand = onRunAiChipCommand,
                        onMagicResize = onMagicResize
                    )
                }
            }
            items(ui.aiChatMessages, key = { it.id }, contentType = { if (it.isUser) "ai_user" else "ai_bot" }) { msg ->
                AiChatMessageBubble(
                    ctx = ctx,
                    msg = msg,
                    aiBusy = ui.aiBusy,
                    attachedRefs = state.attachedRefs,
                    onApplyLayoutBlueprint = onApplyLayoutBlueprint,
                    onApply4KToCanvas = onApply4KToCanvas,
                    onDownload4K = onDownload4K,
                    onAddTextFromAi = onAddTextFromAi,
                    onUndoAiEdit = onUndoAiEdit
                )
            }
            if (ui.aiBusy) {
                item { AiBusyProgressRow(ui = ui, pulseAlpha = pulseAlpha) }
            }
        }

        AiComposerBar(
            ctx = ctx,
            ui = ui,
            state = state,
            activeAutoLayer = activeAutoLayer,
            autoSelectedThumb = autoSelectedThumb,
            allInstalledFonts = allInstalledFonts,
            onPickImages = onPickImages,
            onRunAiChipCommand = onRunAiChipCommand,
            onCancelAi = onCancelAi,
            onInsertVectorIcon = onInsertVectorIcon
        )
    }
}

@Composable
private fun AiEmptyChatStarter(
    ctx: Context,
    isFullScreen: Boolean,
    hasAutoImg: Boolean,
    state: AiStudioUiStateHolder,
    onRunAiChipCommand: (String, AiConfig, AiActiveChip, List<AiReferenceAttachment>, String, Int, Boolean) -> Unit,
    onMagicResize: (Int, Int) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = if (isFullScreen) 48.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("✦ Hello!", color = Color(0xFFE5E5E5), fontSize = if (isFullScreen) 24.sp else 19.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Ask in English, മലയാളം, العربية, हिन्दी — attach up to 6 Photo/Style refs, or tap a quick starter:",
            color = Color(0xFF9CA3AF),
            fontSize = 12.5.sp,
            lineHeight = 17.sp
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                Triple("Festival Offer Poster", LumaLabIcons.TemplateStore) {
                    state.activeChip = AiActiveChip.DESIGN_AGENT
                    state.prompt = "Christmas offer poster, 2160x2700, heading ക്രിസ്മസ് പാപ്പ തിരക്കിലാണ്, Posters starting at ₹500, with Instagram and phone at the bottom."
                },
                Triple("Remove BG + Studio Look", LumaLabIcons.Eraser) {
                    state.activeChip = AiActiveChip.EDIT_IMAGE
                    if (hasAutoImg || state.attachedRefs.isNotEmpty()) {
                        onRunAiChipCommand("remove background cleanly", state.cfg, AiActiveChip.EDIT_IMAGE, state.attachedRefs, state.selectedAspectRatio, 1, false)
                    } else {
                        state.prompt = "remove background cleanly"
                    }
                },
                Triple("Magic Resize to Story", LumaLabIcons.ResizeMagic) {
                    onMagicResize(1080, 1920)
                    Toast.makeText(ctx, "Resized canvas to Story 1080×1920 (1 Undo)", Toast.LENGTH_SHORT).show()
                },
                Triple("4K Upscale Selected", LumaLabIcons.FullSizeArrows) {
                    state.activeChip = AiActiveChip.UPSCALE_4K
                    onRunAiChipCommand("4K Tiled Upscale", state.cfg, AiActiveChip.UPSCALE_4K, state.attachedRefs, state.selectedAspectRatio, 1, false)
                }
            ).forEach { (chipLabel, chipIcon, onTap) ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1F1F1F))
                        .border(1.dp, Color(0xFF3F3F3F), RoundedCornerShape(12.dp))
                        .clickable(onClick = onTap)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(imageVector = chipIcon, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Text(chipLabel, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun AiChatMessageBubble(
    ctx: Context,
    msg: AiChatMessage,
    aiBusy: Boolean,
    attachedRefs: List<AiReferenceAttachment>,
    onApplyLayoutBlueprint: (String, List<AiReferenceAttachment>) -> Unit,
    onApply4KToCanvas: (String, String?) -> Unit,
    onDownload4K: (String) -> Unit,
    onAddTextFromAi: (String) -> Unit,
    onUndoAiEdit: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    if (msg.isUser) {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            msg.previewBitmap?.takeIf { !it.isRecycled }?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(), contentDescription = "Attached", contentScale = ContentScale.Crop,
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, Color(0xFF3D3D3D), RoundedCornerShape(10.dp))
                )
            }
            Box(
                modifier = Modifier.widthIn(max = 285.dp).clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF262626)).padding(horizontal = 14.dp, vertical = 10.dp)
            ) { Text(msg.text, color = Color.White, fontSize = 14.sp, lineHeight = 19.sp) }
        }
        return
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        msg.steps.forEach { st ->
            Row(
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF141720)).padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("${if (st.done) "✓" else "✦"} ${st.label}", color = if (st.done) Color(0xFF86EFAC) else Color(0xFFE5E5E5), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                Text(st.durationSec, color = Color(0xFF9E9E9E), fontSize = 10.sp)
            }
        }
        msg.telemetryBadge?.takeIf { it.isNotBlank() }?.let { badge ->
            Text(
                text = badge,
                color = Color(0xFF9CA3AF),
                fontSize = 10.sp,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF161616))
                    .border(0.5.dp, Color(0xFF333333), RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
        msg.layoutOptionsJson?.takeIf { it.isNotBlank() }?.let { rawOpt ->
            val optsArr = remember(rawOpt) { runCatching { JSONArray(rawOpt) }.getOrNull() }
            if (optsArr != null && optsArr.length() > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (oi in 0 until optsArr.length()) {
                        val obj = optsArr.optJSONObject(oi) ?: continue
                        val pJson = obj.optString("planJson", "")
                        Column(
                            modifier = Modifier.width(148.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1D1D1D))
                                .border(1.dp, Color(0xFF444444), RoundedCornerShape(10.dp))
                                .clickable(enabled = pJson.isNotBlank() && !aiBusy) { onApplyLayoutBlueprint(pJson, attachedRefs) }
                                .padding(9.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(obj.optString("title", "Layout ${oi + 1}"), color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(obj.optString("subtitle", "Editable layers"), color = Color(0xFF9CA3AF), fontSize = 10.sp, maxLines = 2)
                            Text("Apply Blueprint →", color = Color(0xFFE5E5E5), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        val cleanMsgText = if (msg.isError) {
            msg.text.lineSequence().firstOrNull { it.isNotBlank() }?.take(260) ?: "AI request failed. Check network or API key in Settings."
        } else msg.text
        Text(
            text = cleanMsgText,
            color = if (msg.isError) Color(0xFFFCA5A5) else Color(0xFFE8EAED),
            fontSize = 14.sp,
            lineHeight = 20.sp
        )
        if (msg.actionType == "upscale_4k" && !msg.actionBitmapPath.isNullOrBlank()) {
            msg.previewBitmap?.takeIf { !it.isRecycled }?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(), contentDescription = "4K Preview", contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp).clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0E1017)).border(1.dp, Color(0xFF4D4D4D), RoundedCornerShape(10.dp))
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(Color(0xFF262626)).border(1.dp, Color(0xFF737373), RoundedCornerShape(9.dp))
                        .clickable { onApply4KToCanvas(msg.actionBitmapPath, msg.actionTargetLayerId) }.padding(horizontal = 12.dp, vertical = 7.dp)
                ) { Text("Apply to Canvas", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(Color(0xFF1A1A1A)).border(1.dp, Color(0xFF4D4D4D), RoundedCornerShape(9.dp))
                        .clickable { onDownload4K(msg.actionBitmapPath) }.padding(horizontal = 12.dp, vertical = 7.dp)
                ) { Text("Download 4K", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
        if (!msg.isError && msg.text.isNotBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF161923)).border(1.dp, Color(0xFF3D3D3D), RoundedCornerShape(8.dp))
                        .clickable { clipboard.setText(AnnotatedString(msg.text)); Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) { Text("Copy", color = Color(0xFFCBD5E1), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold) }
                val headline = msg.text.lineSequence().map { it.trim().trim('"', '*', '#', '-') }.firstOrNull { it.length in 2..120 } ?: msg.text.take(80)
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF262626)).border(1.dp, Color(0xFF525252), RoundedCornerShape(8.dp))
                        .clickable { onAddTextFromAi(headline) }.padding(horizontal = 8.dp, vertical = 4.dp)
                ) { Text("+ Add Text to Canvas", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold) }
                if (msg.canUndoEdit) {
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF262626)).border(1.dp, Color.White, RoundedCornerShape(8.dp))
                            .clickable { onUndoAiEdit(); Toast.makeText(ctx, "Undid AI edit", Toast.LENGTH_SHORT).show() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) { Text("↶ Undo AI Edit", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun AiBusyProgressRow(ui: LumaUiState, pulseAlpha: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = Color(0xFFE5E5E5))
            Text(
                text = ui.aiStatusMessage?.takeIf { it.isNotBlank() } ?: "Thinking...",
                color = Color(0xFFE5E5E5).copy(alpha = pulseAlpha),
                fontSize = 13.sp
            )
        }
        ui.aiTileProgressText?.let { Text(it, color = Color(0xFFCBD5E1), fontSize = 11.sp, fontWeight = FontWeight.Medium) }
        if (ui.aiLiveSteps.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ui.aiLiveSteps.forEach { step ->
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(8.dp))
                            .background(if (step.done) Color(0xFF1A2920) else Color(0xFF1C1C1C))
                            .border(1.dp, if (step.done) Color(0xFF34D399) else Color(0xFF404040), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("${if (step.done) "✓" else "◌"} ${step.label}", color = if (step.done) Color(0xFF86EFAC) else Color(0xFFD1D5DB), fontSize = 10.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun AiComposerBar(
    ctx: Context,
    ui: LumaUiState,
    state: AiStudioUiStateHolder,
    activeAutoLayer: CanvasLayer?,
    autoSelectedThumb: Bitmap?,
    allInstalledFonts: List<FontEntry>,
    onPickImages: () -> Unit,
    onRunAiChipCommand: (String, AiConfig, AiActiveChip, List<AiReferenceAttachment>, String, Int, Boolean) -> Unit,
    onCancelAi: () -> Unit,
    onInsertVectorIcon: (DesignerVectorIcon) -> Unit
) {
    val autoSelectedImage = activeAutoLayer as? ImageLayer
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(24.dp)).background(Color(0xFF1F1F1F))
            .border(1.dp, Color(0xFF3D3D3D), RoundedCornerShape(24.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        if (state.attachedRefs.isNotEmpty()) {
            AiAttachedRefsStrip(state = state)
        }
        if (activeAutoLayer != null) {
            AiAutoLayerPill(activeAutoLayer = activeAutoLayer, thumb = autoSelectedThumb) {
                state.dismissedAutoLayerId = activeAutoLayer.id
            }
        }
        val liveIconMatches = remember(state.prompt) {
            val q = state.prompt.trim()
            if (q.length >= 2) DesignerIconCatalog.search(q).take(6) else emptyList()
        }
        if (liveIconMatches.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Vector Icons:", color = Color(0xFFE5E5E5), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                liveIconMatches.forEach { ic ->
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF262626))
                            .border(1.dp, Color(0xFF525252), RoundedCornerShape(8.dp))
                            .clickable { onInsertVectorIcon(ic); state.prompt = ""; Toast.makeText(ctx, "Inserted '${ic.title}' vector", Toast.LENGTH_SHORT).show() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) { Text("＋ ${ic.title}", color = Color.White, fontSize = 10.5.sp, maxLines = 1) }
                }
            }
        } else {
            AiChipsControlRow(state = state, allInstalledFonts = allInstalledFonts)
            if (state.activeChip == AiActiveChip.GENERATE_IMAGE) {
                AiAspectAndVarRow(state = state)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onPickImages), contentAlignment = Alignment.Center) {
                Text("+", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Light)
            }
            Box(modifier = Modifier.weight(1f).heightIn(min = 32.dp, max = 96.dp), contentAlignment = Alignment.CenterStart) {
                if (state.prompt.isEmpty()) {
                    val hint = when (state.activeChip) {
                        AiActiveChip.DESIGN_AGENT -> "Describe your poster or edit (Malayalam / English)..."
                        AiActiveChip.GENERATE_IMAGE -> "Describe image to generate (${state.selectedAspectRatio})..."
                        AiActiveChip.EDIT_IMAGE -> if (autoSelectedImage != null) "Edit '${autoSelectedImage.name}' or type 'remove bg'..." else "Instruction to edit selected layer..."
                        AiActiveChip.UPSCALE_4K -> "Tap ↑ to run Tiled 4K Upscale..."
                    }
                    Text(hint, color = Color(0xFF8E94A4), fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BasicTextField(
                    value = state.prompt,
                    onValueChange = { state.prompt = it },
                    textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                    cursorBrush = SolidColor(Color(0xFFE5E5E5)),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            val canSend = !ui.aiBusy && (state.prompt.isNotBlank() || state.attachedRefs.isNotEmpty() || state.activeChip == AiActiveChip.UPSCALE_4K || state.activeChip == AiActiveChip.EDIT_IMAGE)
            if (ui.aiBusy) {
                Box(modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0xFFDC2626)).clickable(onClick = onCancelAi), contentAlignment = Alignment.Center) {
                    Text("■", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Box(
                    modifier = Modifier.size(34.dp).clip(CircleShape).background(if (canSend) Color(0xFF262626) else Color(0xFF282C38))
                        .clickable(enabled = canSend) {
                            AiStudioEngine.saveConfig(ctx, state.cfg)
                            val pText = state.prompt.trim()
                            val refsSnapshot = state.attachedRefs.toList()
                            val runAction: () -> Unit = {
                                state.prompt = ""
                                onRunAiChipCommand(pText, state.cfg, state.activeChip, refsSnapshot, state.selectedAspectRatio, state.variationsCount, state.generateThreeLayouts)
                            }
                            val needsPaidConfirm = state.cfg.billingMode == AiBillingMode.PAID && (
                                state.activeChip == AiActiveChip.GENERATE_IMAGE ||
                                    (state.activeChip == AiActiveChip.EDIT_IMAGE && !pText.contains("remove bg", true) && !pText.contains("cutout", true))
                                )
                            if (needsPaidConfirm) {
                                val estProv = state.cfg.imageProvider.takeIf { it != AiProvider.AUTO } ?: state.cfg.provider
                                val estMdl = state.cfg.imageModel.ifBlank { state.cfg.model.ifBlank { estProv.defaultModel } }
                                val est = AiRouter.estimatePaidImageCost(estProv, estMdl, if (state.activeChip == AiActiveChip.GENERATE_IMAGE) state.variationsCount else 1, state.activeChip == AiActiveChip.EDIT_IMAGE)
                                state.pendingPaidCostConfirm = est to runAction
                            } else {
                                runAction()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) { Text("↑", color = if (canSend) Color.White else Color(0xFF9E9E9E), fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun AiAttachedRefsStrip(state: AiStudioUiStateHolder) {
    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        state.attachedRefs.forEach { ref ->
            Box(modifier = Modifier.size(width = 56.dp, height = 62.dp)) {
                Image(
                    bitmap = ref.bitmap.asImageBitmap(), contentDescription = ref.label, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).border(1.dp, Color(0xFF525252), RoundedCornerShape(10.dp))
                )
                Box(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xCC121212))
                        .clickable {
                            val nextTag = if (ref.tag == AiRefTag.PHOTO) AiRefTag.STYLE else AiRefTag.PHOTO
                            state.attachedRefs = state.attachedRefs.map { if (it.id == ref.id) it.copy(tag = nextTag) else it }
                        }.padding(vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) { Text(ref.tag.label, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold) }
                Box(
                    modifier = Modifier.align(Alignment.TopEnd).size(18.dp).clip(CircleShape).background(Color(0xCC000000))
                        .clickable { state.attachedRefs = state.attachedRefs.filterNot { it.id == ref.id } },
                    contentAlignment = Alignment.Center
                ) { Text("✕", color = Color.White, fontSize = 10.sp) }
            }
        }
        Text("${state.attachedRefs.size}/6", color = Color(0xFF9E9E9E), fontSize = 10.sp, modifier = Modifier.padding(horizontal = 4.dp))
    }
}

@Composable
private fun AiAutoLayerPill(activeAutoLayer: CanvasLayer, thumb: Bitmap?, onDismissLayer: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF181818))
            .border(1.dp, Color(0xFF3D3D3D), RoundedCornerShape(12.dp)).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val validThumb = thumb?.takeIf { !it.isRecycled }
        if (validThumb != null) {
            Image(bitmap = validThumb.asImageBitmap(), contentDescription = "Selected", contentScale = ContentScale.Crop, modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)))
        } else {
            Box(modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1E293B)), contentAlignment = Alignment.Center) {
                Text(if (activeAutoLayer is TextLayer) "T" else "◆", color = Color(0xFFE5E5E5), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            val titleText = when (activeAutoLayer) {
                is ImageLayer -> "Canvas Image: ${activeAutoLayer.name}"
                is TextLayer -> "Canvas Text: ${activeAutoLayer.text.take(26)}"
                else -> "Canvas Layer: ${activeAutoLayer.name}"
            }
            Text(titleText, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Ready to edit via prompt", color = Color(0xFFE5E5E5), fontSize = 10.sp)
        }
        Text("✕", color = Color(0xFF9E9E9E), fontSize = 13.sp, modifier = Modifier.clickable(onClick = onDismissLayer).padding(4.dp))
    }
}

@Composable
private fun AiChipsControlRow(state: AiStudioUiStateHolder, allInstalledFonts: List<FontEntry>) {
    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        AiActiveChip.entries.forEach { chip ->
            val sel = state.activeChip == chip
            Text(
                chip.label,
                color = if (sel) Color.Black else Color.White,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (sel) Color.White else Color(0xFF262626))
                    .border(1.dp, if (sel) Color.White else Color(0xFF404040), RoundedCornerShape(8.dp))
                    .clickable { state.activeChip = chip }.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        if (state.activeChip == AiActiveChip.DESIGN_AGENT) {
            Text(
                if (state.generateThreeLayouts) "✓ 3 Layouts" else "3 Layouts",
                color = if (state.generateThreeLayouts) Color(0xFF86EFAC) else Color(0xFFD1D5DB),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF1A1A1A))
                    .border(1.dp, if (state.generateThreeLayouts) Color(0xFF34D399) else Color(0xFF404040), RoundedCornerShape(8.dp))
                    .clickable { state.generateThreeLayouts = !state.generateThreeLayouts }.padding(horizontal = 8.dp, vertical = 4.dp)
            )
            val pinnedFontLabel = remember(state.cfg.pinnedHeadingFontKey, state.cfg.pinnedBodyFontKey, allInstalledFonts) {
                val hName = state.cfg.pinnedHeadingFontKey?.let { k -> allInstalledFonts.firstOrNull { it.key == k }?.displayName }
                if (hName != null) "Fonts: ${hName.take(12)}" else "Fonts: Auto"
            }
            Text(
                pinnedFontLabel,
                color = if (state.cfg.pinnedHeadingFontKey != null || state.cfg.pinnedBodyFontKey != null) Color.White else Color(0xFFD1D5DB),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                    .background(if (state.cfg.pinnedHeadingFontKey != null || state.cfg.pinnedBodyFontKey != null) Color(0xFF262626) else Color(0xFF1A1A1A))
                    .border(1.dp, if (state.cfg.pinnedHeadingFontKey != null || state.cfg.pinnedBodyFontKey != null) Color.White else Color(0xFF404040), RoundedCornerShape(8.dp))
                    .clickable { state.showAiFontPicker = true }.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        if (state.activeBrandProfile?.injectIntoAi == true) {
            Text(
                "Kit: ${state.activeBrandProfile?.brandName}",
                color = Color(0xFFFDE047),
                fontSize = 10.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF181818)).padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun AiAspectAndVarRow(state: AiStudioUiStateHolder) {
    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Ratio:", color = Color(0xFF9E9E9E), fontSize = 10.sp)
        listOf("Canvas", "1:1", "4:5", "9:16", "16:9", "A3").forEach { ar ->
            val selAr = state.selectedAspectRatio == ar
            Text(
                ar, color = Color.White, fontSize = 10.sp, fontWeight = if (selAr) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (selAr) Color(0xFF404040) else Color(0xFF181818))
                    .border(0.5.dp, if (selAr) Color.White else Color(0xFF333333), RoundedCornerShape(6.dp))
                    .clickable { state.selectedAspectRatio = ar }.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
        Text("Var:", color = Color(0xFF9E9E9E), fontSize = 10.sp, modifier = Modifier.padding(start = 4.dp))
        listOf(1, 2, 3, 4).forEach { v ->
            val selV = state.variationsCount == v
            Text(
                "${v}x", color = Color.White, fontSize = 10.sp, fontWeight = if (selV) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (selV) Color(0xFF404040) else Color(0xFF181818))
                    .border(0.5.dp, if (selV) Color.White else Color(0xFF333333), RoundedCornerShape(6.dp))
                    .clickable { state.variationsCount = v }.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun AiHistoryDrawerOverlay(
    ctx: Context,
    ui: LumaUiState,
    state: AiStudioUiStateHolder,
    onNewChat: () -> Unit,
    onLoadChatSession: (AiChatSession) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = state.showDrawer, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0x99000000)).clickable { state.showDrawer = false })
    }
    AnimatedVisibility(
        visible = state.showDrawer,
        enter = slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween(220)),
        exit = slideOutHorizontally(targetOffsetX = { -it }, animationSpec = tween(200)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.fillMaxHeight().fillMaxWidth(0.82f).background(Color(0xFF0E0E0E))
                .border(0.5.dp, Color(0xFF3D3D3D)).clickable(enabled = false) {}
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("LumaLab AI", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Box(modifier = Modifier.size(34.dp).clip(CircleShape).clickable { state.showDrawer = false }, contentAlignment = Alignment.Center) {
                    Text("✕", color = Color.White, fontSize = 18.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            DrawerMenuRow("⚙", "API Keys & Cloud Models") { state.showDrawer = false; state.settingsTab = 0; state.showSettings = true }
            DrawerMenuRow("📱", "Local AI Models (Download)") { state.showDrawer = false; state.settingsTab = 1; state.showSettings = true }
            DrawerMenuRow("✂", "Remove BG API") { state.showDrawer = false; state.settingsTab = 2; state.showSettings = true }
            DrawerMenuRow("⛓", "More Settings (Fallback Chain)") { state.showDrawer = false; state.settingsTab = 3; state.showSettings = true }
            Spacer(Modifier.height(12.dp))
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF3D3D3D)))
            Spacer(Modifier.height(10.dp))
            Text("All", color = Color(0xFF9E9E9E), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))

            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (state.chatHistory.isEmpty()) {
                    item { Text("No past chats yet.", color = Color(0xFF525866), fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp)) }
                }
                items(state.chatHistory, key = { it.id }, contentType = { "chat_sess" }) { sess ->
                    val active = sess.id == ui.currentAiSessionId
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(if (active) Color(0xFF1A1E29) else Color.Transparent)
                            .clickable { onLoadChatSession(sess); state.showDrawer = false; state.showSettings = false }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(sess.title, color = if (active) Color.White else Color(0xFFD1D5DB), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("✕", color = Color(0xFF9E9E9E), fontSize = 12.sp, modifier = Modifier.clickable { state.chatHistory = AiStudioEngine.deleteChatSession(ctx, sess.id) }.padding(start = 8.dp))
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF1C1C1C)).border(1.dp, Color(0xFF3D3D3D), CircleShape)
                        .clickable { state.showDrawer = false; state.showSettings = true },
                    contentAlignment = Alignment.Center
                ) { Text("⚙", color = Color.White, fontSize = 20.sp) }
                Row(
                    modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xFF262626))
                        .clickable { onNewChat(); state.showDrawer = false; state.showSettings = false }
                        .padding(horizontal = 20.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("✎", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("Chat", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun AiPaidCostConfirmDialog(
    est: PaidCostEstimate,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF121212),
        title = { Text("Confirmation :", color = Color(0xFFFBBF24), fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Text(
                "Paid API call (${est.provider.displayName} • ${est.modelId}):\n${est.formattedSummary}\n\nProceed with Paid API request?",
                color = Color.White,
                fontSize = 13.sp
            )
        },
        dismissButton = {
            Text("CANCEL", color = Color(0xFFCBD5E1), fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onDismiss).padding(horizontal = 12.dp, vertical = 8.dp))
        },
        confirmButton = {
            Text("OK", color = Color(0xFFFBBF24), fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onConfirm).padding(horizontal = 12.dp, vertical = 8.dp))
        }
    )
}

@Composable
private fun DrawerMenuRow(icon: String, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(icon, color = Color(0xFFD1D5DB), fontSize = 16.sp)
        Text(label, color = Color(0xFFE5E7EB), fontSize = 14.sp)
    }
}
