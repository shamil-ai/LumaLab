package org.lumalab.app.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import org.lumalab.app.assets.DesignerIconCatalog
import org.lumalab.app.assets.DesignerVectorIcon
import org.lumalab.app.engine.*
import org.lumalab.app.model.*
import org.lumalab.app.state.LumaUiState
import org.lumalab.app.ui.icons.LumaLabIcons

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
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.toFloat().coerceAtLeast(600f)

    var cfg by remember { mutableStateOf(org.lumalab.app.engine.AiConfig()) }
    var savedSlots by remember { mutableStateOf<List<org.lumalab.app.engine.CustomApiSlot>>(emptyList()) }
    var fallbackChain by remember { mutableStateOf<List<org.lumalab.app.engine.FallbackStep>>(emptyList()) }
    var chatHistory by remember { mutableStateOf<List<AiChatSession>>(emptyList()) }
    var deviceProfile by remember { mutableStateOf<AiDeviceProfile?>(null) }
    var activeBrandProfile by remember { mutableStateOf<BrandKitProfile?>(null) }

    LaunchedEffect(Unit) {
        val (loadedCfg, loadedSlots, loadedChain, prof) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            listOf(
                AiStudioEngine.loadConfig(ctx),
                AiStudioEngine.loadSavedSlots(ctx),
                AiStudioEngine.loadFallbackChain(ctx),
                AiDeviceProfiler.probe(ctx)
            )
        }
        @Suppress("UNCHECKED_CAST")
        run {
            cfg = loadedCfg as AiConfig
            savedSlots = loadedSlots as List<CustomApiSlot>
            fallbackChain = loadedChain as List<FallbackStep>
            deviceProfile = prof as AiDeviceProfile
        }
        activeBrandProfile = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            BrandKitManager.getActiveProfile(ctx)
        }
    }
    LaunchedEffect(ui.aiChatMessages.size) {
        chatHistory = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            AiStudioEngine.loadChatSessions(ctx)
        }
    }

    var showDrawer by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showModelMenu by remember { mutableStateOf(false) }
    var showAddChainMenu by remember { mutableStateOf(false) }
    var showAiFontPicker by remember { mutableStateOf(false) }
    var settingsTab by remember { mutableIntStateOf(0) }
    var keyVaultTab by remember { mutableStateOf(AiRouter.loadBillingMode(ctx)) }

    var prompt by remember { mutableStateOf("") }
    var activeChip by remember { mutableStateOf(AiActiveChip.DESIGN_AGENT) }
    var selectedAspectRatio by remember { mutableStateOf("Canvas") }
    var variationsCount by remember { mutableIntStateOf(1) }
    var generateThreeLayouts by remember { mutableStateOf(false) }
    var attachedRefs by remember { mutableStateOf<List<AiReferenceAttachment>>(emptyList()) }
    var pendingPaidCostConfirm by remember { mutableStateOf<Pair<PaidCostEstimate, () -> Unit>?>(null) }

    var slotName by remember { mutableStateOf("") }
    var customLocalName by remember { mutableStateOf("") }
    var customLocalUrl by remember { mutableStateOf("") }
    var manualAttachedBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // Auto-attach currently selected canvas layer (Image / Text / Shape) right into the typing box!
    var dismissedAutoLayerId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selectedLayer?.id) {
        dismissedAutoLayerId = null
    }
    val activeAutoLayer = selectedLayer?.takeIf { it.id != dismissedAutoLayerId }
    val autoSelectedImage = activeAutoLayer as? ImageLayer
    val autoSelectedThumb by produceState<Bitmap?>(
        initialValue = autoSelectedImage?.imagePath?.let { BitmapUtils.getCachedBitmap(it, 220, allowSyncDecode = false) },
        key1 = autoSelectedImage?.imagePath
    ) {
        val path = autoSelectedImage?.imagePath ?: run { value = null; return@produceState }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            BitmapUtils.getCachedBitmap(path, 220, allowSyncDecode = true)
        }
    }

    // Half-screen by default (~0.52f) -> Drag handle UP for Full-Screen Gemini UI (1.0f)!
    var targetFraction by remember { mutableFloatStateOf(0.52f) }
    LaunchedEffect(showSettings, showDrawer) {
        if (showSettings || showDrawer) targetFraction = 1.0f
    }
    val sheetFraction by animateFloatAsState(
        targetValue = targetFraction.coerceIn(0.36f, 1.0f),
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
        label = "ai_sheet_fraction"
    )
    val isFullScreen = sheetFraction >= 0.92f

    var downloadingId by remember { mutableStateOf<String?>(null) }
    var downloadFrac by remember { mutableFloatStateOf(0f) }
    var downloadLabel by remember { mutableStateOf("") }
    var localRefreshKey by remember { mutableIntStateOf(0) }
    var diagRunning by remember { mutableStateOf(false) }
    var diagResults by remember { mutableStateOf<List<AiHealthCheckItem>>(emptyList()) }
    var geminiTesting by remember { mutableStateOf(false) }
    var geminiReport by remember { mutableStateOf<GeminiConnectionReport?>(null) }
    val onDemandDownloads by AiModelDownloader.activeDownloads.collectAsState()
    val modelsRevision by AiModelDownloader.modelsRevision.collectAsState()
    var pendingNotifDownload by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        pendingNotifDownload?.let { (id, isRes) ->
            if (isRes) AiDownloadService.resumeDownload(ctx, id) else AiDownloadService.startDownload(ctx, id)
        }
        pendingNotifDownload = null
    }
    fun triggerBackgroundModelDownload(modelId: String, isResume: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingNotifDownload = modelId to isResume
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            if (isResume) AiDownloadService.resumeDownload(ctx, modelId) else AiDownloadService.startDownload(ctx, modelId)
        }
    }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            AiModelDownloader.restorePausedStates(ctx)
        }
    }
    var benchmarkRunning by remember { mutableStateOf(false) }
    var benchmarkProgressText by remember { mutableStateOf("") }
    var benchmarkReport by remember { mutableStateOf<BenchmarkReport?>(null) }
    var acceptanceRunning by remember { mutableStateOf(false) }
    var acceptanceReport by remember { mutableStateOf<AcceptanceCheckReport?>(null) }

    var showBackConfirm by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        when {
            showDrawer -> showDrawer = false
            showSettings -> showSettings = false
            isFullScreen -> targetFraction = 0.52f
            else -> showBackConfirm = true
        }
    }

    val inf = rememberInfiniteTransition(label = "gemini_pulse")
    val pulseAlpha by inf.animateFloat(
        initialValue = 0.4f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse_a"
    )

    val listState = rememberLazyListState()
    LaunchedEffect(ui.aiChatMessages.size, ui.aiBusy) {
        if (ui.aiChatMessages.isNotEmpty()) listState.animateScrollToItem(ui.aiChatMessages.lastIndex)
    }

    val pickerScope = rememberCoroutineScope()
    val multiImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val remaining = (6 - attachedRefs.size).coerceAtLeast(0)
            if (remaining == 0) {
                Toast.makeText(ctx, "Max 6 reference images attached", Toast.LENGTH_SHORT).show()
                return@rememberLauncherForActivityResult
            }
            pickerScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val added = ArrayList<AiReferenceAttachment>()
                for ((idx, u) in uris.take(remaining).withIndex()) {
                    val decoded = org.lumalab.app.engine.BitmapUtils.decodeBoundedUri(
                        ctx,
                        u,
                        minOf(1440, org.lumalab.app.engine.DeviceTierManager.maxEffectEdgePx)
                    )
                    if (decoded != null) {
                        added.add(
                            AiReferenceAttachment(
                                tag = AiRefTag.PHOTO,
                                bitmap = decoded,
                                label = "Photo ${attachedRefs.size + idx + 1}"
                            )
                        )
                    }
                }
                if (added.isNotEmpty()) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        attachedRefs = (attachedRefs + added).take(6)
                        if (manualAttachedBitmap == null) manualAttachedBitmap = added.first().bitmap
                    }
                }
            }
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            pickerScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val decoded = org.lumalab.app.engine.BitmapUtils.decodeBoundedUri(
                    ctx,
                    uri,
                    minOf(1600, org.lumalab.app.engine.DeviceTierManager.maxEffectEdgePx)
                )
                if (decoded != null) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        manualAttachedBitmap = decoded
                    }
                }
            }
        }
    }

    fun openUrl(url: String) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(ctx, url, Toast.LENGTH_LONG).show() }
    }

    val bgBlack = Color(0xFF0E0E0E)
    val bgSheet = Color(0xFF141414)
    val bgSurface = Color(0xFF1C1C1C)
    val bgComposer = Color(0xFF1F1F1F)
    val bgUserBubble = Color(0xFF262626)
    val borderSubtle = Color(0xFF3D3D3D)
    val geminiBlue = Color(0xFF262626)
    val geminiCyan = Color(0xFFE5E5E5)
    val mutedText = Color(0xFF9E9E9E)

    // IMPORTANT: Outer Box has NO clickable modifier when half-screen,
    // so touches on the canvas ABOVE the sheet pass straight through to select images/layers!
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
                .background(if (isFullScreen) bgBlack else bgSheet)
                .border(
                    width = if (isFullScreen) 0.dp else 1.dp,
                    color = if (isFullScreen) Color.Transparent else borderSubtle,
                    shape = RoundedCornerShape(topStart = topCorner, topEnd = topCorner)
                )
                .clickable(enabled = false) {}
        ) {
            // DRAGGABLE HANDLE BAR (Drag UP -> Fullscreen Gemini UI, Drag DOWN -> Half-Screen / Close)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val delta = -dragAmount / (screenHeightDp * density)
                                targetFraction = (targetFraction + delta).coerceIn(0.25f, 1.0f)
                            },
                            onDragEnd = {
                                when {
                                    targetFraction < 0.34f -> onDismiss()
                                    targetFraction > 0.72f -> targetFraction = 1.0f
                                    else -> targetFraction = 0.52f
                                }
                            }
                        )
                    }
                    .clickable { targetFraction = if (isFullScreen) 0.52f else 1.0f }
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

            // ==================================================================
            // 1. EXACT GEMINI TOP BAR: [ ≡ ]  [ Model • Medium ▾ ]    [ ✎ ] [ ✕ ]
            // ==================================================================
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (showSettings) showSettings = false
                                else {
                                    chatHistory = AiStudioEngine.loadChatSessions(ctx)
                                    showDrawer = true
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (showSettings) "←" else "≡",
                            color = Color.White,
                            fontSize = if (showSettings) 19.sp else 23.sp
                        )
                    }

                    if (showSettings) {
                        Text("AI Settings", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    } else {
                        Box {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showModelMenu = true }
                                    .padding(horizontal = 6.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                val shortProv = when (cfg.provider) {
                                    AiProvider.AUTO -> "Auto"
                                    AiProvider.LOCAL -> LocalAiManager.allModels(ctx).firstOrNull { it.id == cfg.model }?.name?.substringBefore(" (") ?: "Local AI"
                                    else -> cfg.provider.displayName.replace("Google ", "").replace("Anthropic ", "")
                                }
                                Text(
                                    text = "$shortProv • ${cfg.billingMode.label} • ${cfg.effortLevel}",
                                    color = Color.White,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text("▾", color = mutedText, fontSize = 13.sp)
                            }

                            DropdownMenu(
                                expanded = showModelMenu,
                                onDismissRequest = { showModelMenu = false },
                                containerColor = Color(0xFF171921),
                                modifier = Modifier.widthIn(min = 275.dp, max = 340.dp)
                            ) {
                                val prof = deviceProfile ?: AiDeviceProfiler.probe(ctx)
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    // Prominent FREE | PAID Switch (strict isolated key vaults & catalogs)
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF12141B)).padding(3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        AiBillingMode.entries.forEach { mode ->
                                            val sel = cfg.billingMode == mode
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(if (sel) Color(0xFF262626) else Color.Transparent)
                                                    .border(1.dp, if (sel) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
                                                    .clickable {
                                                        AiRouter.saveBillingMode(ctx, mode)
                                                        keyVaultTab = mode
                                                        cfg = AiStudioEngine.loadConfig(ctx).copy(
                                                            effortLevel = cfg.effortLevel,
                                                            pinnedHeadingFontKey = cfg.pinnedHeadingFontKey,
                                                            pinnedBodyFontKey = cfg.pinnedBodyFontKey
                                                        )
                                                    }
                                                    .padding(vertical = 6.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(mode.label.uppercase(), color = if (sel) Color.White else mutedText, fontSize = 11.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
                                            }
                                        }
                                    }
                                    Text(
                                        text = if (cfg.billingMode == AiBillingMode.FREE) "Free mode: Free APIs + Local only (never reads Paid keys)" else "Paid mode: Dedicated Paid Chat/Vision + Paid Image models",
                                        color = Color(0xFF9CA3AF),
                                        fontSize = 10.sp
                                    )
                                    if (cfg.billingMode == AiBillingMode.PAID) {
                                        Text("Agent Model (Chat / Vision)", color = mutedText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            AiRouter.chatModelsForMode(AiBillingMode.PAID, prof).forEach { desc ->
                                                val sel = cfg.provider == desc.provider && cfg.model == desc.modelId
                                                Box(
                                                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                                        .background(if (sel) Color.White else Color(0xFF232734))
                                                        .clickable {
                                                            cfg = AiStudioEngine.loadConfigForProvider(ctx, desc.provider, AiBillingMode.PAID).copy(
                                                                model = desc.modelId,
                                                                effortLevel = cfg.effortLevel,
                                                                autoFailover = false,
                                                                imageProvider = cfg.imageProvider,
                                                                imageModel = cfg.imageModel,
                                                                pinnedHeadingFontKey = cfg.pinnedHeadingFontKey,
                                                                pinnedBodyFontKey = cfg.pinnedBodyFontKey
                                                            )
                                                            AiStudioEngine.saveConfig(ctx, cfg)
                                                        }
                                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                                ) {
                                                    Text(desc.modelId, color = if (sel) Color.Black else Color.White, fontSize = 10.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                                                }
                                            }
                                        }
                                        Text("Image Model (Gen / Edit)", color = mutedText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            AiRouter.imageModelsForMode(AiBillingMode.PAID, prof).forEach { desc ->
                                                val sel = cfg.imageProvider == desc.provider && cfg.imageModel == desc.modelId
                                                Box(
                                                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                                        .background(if (sel) Color.White else Color(0xFF232734))
                                                        .clickable {
                                                            cfg = cfg.copy(imageProvider = desc.provider, imageModel = desc.modelId)
                                                            AiStudioEngine.saveConfig(ctx, cfg)
                                                        }
                                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                                ) {
                                                    Text(desc.modelId, color = if (sel) Color.Black else Color.White, fontSize = 10.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                                                }
                                            }
                                        }
                                    }
                                    Text("Mode / Effort", color = mutedText, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf("Low", "Medium", "High").forEach { lvl ->
                                            val sel = cfg.effortLevel == lvl
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f).clip(RoundedCornerShape(14.dp))
                                                    .background(if (sel) geminiBlue else Color(0xFF232734))
                                                    .clickable { cfg = cfg.copy(effortLevel = lvl); AiStudioEngine.saveConfig(ctx, cfg) }
                                                    .padding(vertical = 6.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(lvl, color = Color.White, fontSize = 11.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                                            }
                                        }
                                    }
                                }
                                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(borderSubtle))
                                DropdownMenuItem(
                                    text = {
                                        val active = cfg.provider == AiProvider.AUTO
                                        Text((if (active) "● " else "") + "⚡ Auto Chain (${cfg.billingMode.label})", color = geminiCyan, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    },
                                    onClick = { cfg = AiStudioEngine.loadConfigForProvider(ctx, AiProvider.AUTO, cfg.billingMode).copy(effortLevel = cfg.effortLevel, autoFailover = true, pinnedHeadingFontKey = cfg.pinnedHeadingFontKey, pinnedBodyFontKey = cfg.pinnedBodyFontKey); AiStudioEngine.saveConfig(ctx, cfg); showModelMenu = false }
                                )
                                if (cfg.billingMode == AiBillingMode.FREE) {
                                    AiRouter.modelsForModeAndChip(AiBillingMode.FREE, activeChip, prof).filter { it.provider == AiProvider.LOCAL }.forEach { locDesc ->
                                        val dl = AiModelDownloader.downloadedFileFor(ctx, locDesc.modelId) != null
                                        val isSel = cfg.provider == AiProvider.LOCAL && cfg.model == locDesc.modelId
                                        DropdownMenuItem(
                                            text = { Text((if (isSel) "● " else "📱 ") + locDesc.displayName + if (dl) " ✓" else "", color = if (dl) Color(0xFF34D399) else Color(0xFFD1D5DB), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            onClick = { cfg = cfg.copy(provider = AiProvider.LOCAL, model = locDesc.modelId); AiStudioEngine.saveConfig(ctx, cfg); showModelMenu = false }
                                        )
                                    }
                                }
                                savedSlots.filter { AiRouter.isProviderAllowedInMode(it.provider, it.model, cfg.billingMode) }.forEach { slot ->
                                    val capable = AiRouter.isProviderCapable(slot.provider, cfg.billingMode, activeChip, prof)
                                    DropdownMenuItem(
                                        enabled = capable,
                                        text = { Text("★ ${slot.name} (${slot.provider.displayName})", color = if (capable) Color(0xFFFDE047) else Color(0xFF525866), fontSize = 12.sp) },
                                        onClick = { cfg = cfg.copy(provider = slot.provider, apiKey = slot.apiKey, model = slot.model, customBaseUrl = slot.baseUrl); AiStudioEngine.saveConfig(ctx, cfg); showModelMenu = false }
                                    )
                                }
                                val menuProviders = if (cfg.billingMode == AiBillingMode.FREE) {
                                    listOf(AiProvider.GEMINI, AiProvider.OPENROUTER, AiProvider.GROQ, AiProvider.POLLINATIONS, AiProvider.HUGGINGFACE, AiProvider.MISTRAL, AiProvider.TOGETHER)
                                } else {
                                    listOf(AiProvider.GEMINI, AiProvider.OPENAI, AiProvider.CLAUDE, AiProvider.OPENROUTER, AiProvider.POLLINATIONS, AiProvider.CUSTOM, AiProvider.DEEPSEEK, AiProvider.XAI)
                                }
                                menuProviders.forEach { prov ->
                                    val ready = !prov.needsKey || AiKeyStore.loadProviderKey(ctx, prov, cfg.billingMode).isNotBlank()
                                    val capableForChip = AiRouter.isProviderCapable(prov, cfg.billingMode, activeChip, prof)
                                    val isSelectedProv = cfg.provider == prov
                                    DropdownMenuItem(
                                        enabled = capableForChip,
                                        text = {
                                            val suffix = when {
                                                !capableForChip -> " (N/A for ${activeChip.label})"
                                                ready -> " ✓"
                                                else -> ""
                                            }
                                            Text(
                                                (if (isSelectedProv) "● " else "☁ ") + "${prov.displayName}$suffix",
                                                color = when {
                                                    !capableForChip -> Color(0xFF525866)
                                                    isSelectedProv -> geminiCyan
                                                    ready -> Color.White
                                                    else -> mutedText
                                                },
                                                fontSize = 12.sp,
                                                fontWeight = if (isSelectedProv) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            val next = AiStudioEngine.loadConfigForProvider(ctx, prov, cfg.billingMode).copy(
                                                effortLevel = cfg.effortLevel,
                                                autoFailover = false,
                                                pinnedHeadingFontKey = cfg.pinnedHeadingFontKey,
                                                pinnedBodyFontKey = cfg.pinnedBodyFontKey
                                            )
                                            cfg = next
                                            AiStudioEngine.saveConfig(ctx, next)
                                            showModelMenu = false
                                        }
                                    )
                                }
                                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(borderSubtle))
                                DropdownMenuItem(
                                    text = { Text("⚙ API Keys (${cfg.billingMode.label}), Local Models & Settings", color = geminiCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                                    onClick = { showModelMenu = false; keyVaultTab = cfg.billingMode; showSettings = true }
                                )
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!showSettings) {
                        Box(
                            modifier = Modifier.size(34.dp).clip(CircleShape).clickable { onNewChat(); chatHistory = AiStudioEngine.loadChatSessions(ctx) },
                            contentAlignment = Alignment.Center
                        ) { Text("✎", color = Color.White, fontSize = 17.sp) }
                    }
                    Box(
                        modifier = Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) { Text("✕", color = Color.White, fontSize = 16.sp) }
                }
            }

            // ==================================================================
            // 2. BODY: SETTINGS OR GEMINI CHAT
            // ==================================================================
            AnimatedContent(targetState = showSettings, modifier = Modifier.weight(1f), label = "gemini_body") { isSettings ->
                if (isSettings) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            listOf("Cloud APIs", "Local AI", "BG API", "More Settings (${fallbackChain.size})").forEachIndexed { idx, title ->
                                val active = settingsTab == idx
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(if (active) geminiBlue else bgSurface)
                                        .border(1.dp, if (active) geminiCyan else borderSubtle, RoundedCornerShape(18.dp))
                                        .clickable { settingsTab = idx }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text(title, color = Color.White, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Full Local + Offline + Online Live System Check Card
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(bgSurface)
                                    .border(1.dp, borderSubtle, RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("AI System Diagnostics", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Text("Check Local, Offline OCR/CV & Online APIs live", color = mutedText, fontSize = 10.5.sp)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(if (diagRunning) Color(0xFF334155) else geminiBlue)
                                            .clickable(enabled = !diagRunning) {
                                                diagRunning = true
                                                scope.launch {
                                                    diagResults = AiStudioEngine.runFullSystemCheck(ctx)
                                                    diagRunning = false
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 7.dp)
                                    ) {
                                        Text(
                                            if (diagRunning) "Checking..." else "⚡ Check All",
                                            color = Color.White,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                if (diagResults.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        diagResults.forEach { item ->
                                            val icon = when {
                                                item.ok && !item.warning -> "✅"
                                                item.warning -> "⚠️"
                                                else -> "❌"
                                            }
                                            val dCol = when {
                                                item.ok && !item.warning -> Color(0xFF86EFAC)
                                                item.warning -> Color(0xFFFDE047)
                                                else -> Color(0xFFFCA5A5)
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color(0xFF11141C))
                                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                                            ) {
                                                Text(icon, fontSize = 12.sp)
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text("[${item.category}] ${item.name}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                                    Text(item.detail, color = dCol, fontSize = 10.sp, lineHeight = 13.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            when (settingsTab) {
                                0 -> {
                                    // Strictly separated Free API Keys vs Paid API Keys Vault Tabs
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF12141B)).border(1.dp, borderSubtle, RoundedCornerShape(12.dp)).padding(4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(AiBillingMode.FREE to "Free API Keys", AiBillingMode.PAID to "Paid API Keys").forEach { (tabMode, label) ->
                                            val sel = keyVaultTab == tabMode
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(9.dp))
                                                    .background(if (sel) Color(0xFF262626) else Color.Transparent)
                                                    .border(1.dp, if (sel) Color.White else Color.Transparent, RoundedCornerShape(9.dp))
                                                    .clickable {
                                                        keyVaultTab = tabMode
                                                        AiRouter.saveBillingMode(ctx, tabMode)
                                                        cfg = AiStudioEngine.loadConfig(ctx).copy(
                                                            effortLevel = cfg.effortLevel,
                                                            pinnedHeadingFontKey = cfg.pinnedHeadingFontKey,
                                                            pinnedBodyFontKey = cfg.pinnedBodyFontKey
                                                        )
                                                    }
                                                    .padding(vertical = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(label, color = if (sel) Color.White else mutedText, fontSize = 12.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
                                            }
                                        }
                                    }

                                    val profVault = deviceProfile ?: AiDeviceProfiler.probe(ctx)
                                    val vaultProviders = if (keyVaultTab == AiBillingMode.FREE) {
                                        listOf(AiProvider.GEMINI, AiProvider.OPENROUTER, AiProvider.GROQ, AiProvider.POLLINATIONS, AiProvider.HUGGINGFACE, AiProvider.MISTRAL, AiProvider.TOGETHER)
                                    } else {
                                        listOf(AiProvider.GEMINI, AiProvider.OPENAI, AiProvider.CLAUDE, AiProvider.OPENROUTER, AiProvider.POLLINATIONS, AiProvider.CUSTOM, AiProvider.DEEPSEEK, AiProvider.XAI)
                                    }
                                    val activeVaultProv = if (cfg.provider in vaultProviders) cfg.provider else vaultProviders.first()

                                    Text(
                                        if (keyVaultTab == AiBillingMode.FREE) "Free API Providers (free_ encrypted vault)" else "Paid API Providers (paid_ encrypted vault)",
                                        color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold
                                    )
                                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                        vaultProviders.forEach { prov ->
                                            val sel = activeVaultProv == prov
                                            val hasKey = AiKeyStore.loadProviderKey(ctx, prov, keyVaultTab).isNotBlank()
                                            Column(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(if (sel) Color(0xFF262626) else bgSurface)
                                                    .border(1.dp, if (sel) Color.White else borderSubtle, RoundedCornerShape(12.dp))
                                                    .clickable {
                                                        cfg = AiStudioEngine.loadConfigForProvider(ctx, prov, keyVaultTab).copy(
                                                            effortLevel = cfg.effortLevel,
                                                            pinnedHeadingFontKey = cfg.pinnedHeadingFontKey,
                                                            pinnedBodyFontKey = cfg.pinnedBodyFontKey
                                                        )
                                                        AiStudioEngine.saveConfig(ctx, cfg)
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                            ) {
                                                Text(prov.displayName + if (hasKey) " ✓" else "", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                Text(
                                                    if (keyVaultTab == AiBillingMode.FREE && prov == AiProvider.POLLINATIONS) "OPTIONAL / ZERO-KEY" else if (keyVaultTab == AiBillingMode.PAID) "PAID VAULT" else prov.badge,
                                                    color = if (sel) Color(0xFFE5E5E5) else mutedText, fontSize = 9.5.sp
                                                )
                                            }
                                        }
                                    }

                                    if (keyVaultTab == AiBillingMode.FREE && activeVaultProv == AiProvider.POLLINATIONS) {
                                        Text(
                                            "Pollinations Free Key (enter.pollinations.ai -> gen.pollinations.ai) is optional. Zero-Key Classic mode (image.pollinations.ai) works out-of-the-box with NO key!",
                                            color = Color(0xFF9CA3AF),
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp
                                        )
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF1C1C1C))
                                            .border(1.dp, borderSubtle, RoundedCornerShape(12.dp))
                                            .clickable { openUrl(activeVaultProv.apiKeyUrl) }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Get ${activeVaultProv.displayName} (${keyVaultTab.label}) Key", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                            Text(activeVaultProv.apiKeyUrl, color = mutedText, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Box(modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFF262626)).border(1.dp, Color(0xFF737373), RoundedCornerShape(16.dp)).padding(horizontal = 10.dp, vertical = 5.dp)) {
                                            Text("Get API ↗", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }

                                    val catalogModelsForProv = AiRouter.modelRegistry.filter {
                                        it.provider == activeVaultProv && it.billingMode == keyVaultTab
                                    }.map { it.modelId }.ifEmpty { activeVaultProv.models }.distinct()

                                    Text("Select ${keyVaultTab.label} Model", color = Color(0xFFE5E5E5), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        catalogModelsForProv.forEach { m ->
                                            val active = cfg.model == m || cfg.imageModel == m
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .background(if (active) Color.White else bgSurface)
                                                    .border(1.dp, if (active) Color.White else borderSubtle, RoundedCornerShape(16.dp))
                                                    .clickable {
                                                        val desc = AiRouter.modelRegistry.firstOrNull { it.provider == activeVaultProv && it.modelId == m }
                                                        val isImgOnly = desc != null && AiCapability.CHAT !in desc.capabilities && (AiCapability.IMAGE_GENERATE in desc.capabilities || AiCapability.IMAGE_EDIT in desc.capabilities)
                                                        cfg = if (isImgOnly) {
                                                            cfg.copy(provider = activeVaultProv, imageProvider = activeVaultProv, imageModel = m)
                                                        } else {
                                                            cfg.copy(provider = activeVaultProv, model = m)
                                                        }
                                                        AiStudioEngine.saveConfig(ctx, cfg)
                                                    }
                                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                                            ) { Text(m, color = if (active) Color.Black else Color.White, fontSize = 11.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal) }
                                        }
                                    }

                                    if (keyVaultTab == AiBillingMode.PAID) {
                                        Text("Active Paid Image Model (Gen / Edit)", color = Color(0xFFE5E5E5), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            AiRouter.imageModelsForMode(AiBillingMode.PAID, profVault).forEach { desc ->
                                                val active = cfg.imageProvider == desc.provider && cfg.imageModel == desc.modelId
                                                Box(
                                                    modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                                        .background(if (active) Color.White else bgSurface)
                                                        .border(1.dp, if (active) Color.White else borderSubtle, RoundedCornerShape(12.dp))
                                                        .clickable {
                                                            cfg = cfg.copy(imageProvider = desc.provider, imageModel = desc.modelId)
                                                            AiStudioEngine.saveConfig(ctx, cfg)
                                                        }
                                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                                ) { Text(desc.displayName, color = if (active) Color.Black else Color.White, fontSize = 10.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal) }
                                            }
                                        }
                                    }

                                    val keyLabel = "${activeVaultProv.displayName} (${keyVaultTab.label} Key)"
                                    val keyVal = if (cfg.provider == activeVaultProv) cfg.apiKey else AiKeyStore.loadProviderKey(ctx, activeVaultProv, keyVaultTab)
                                    GeminiDarkField(keyLabel, keyVal, if (activeVaultProv == AiProvider.POLLINATIONS && keyVaultTab == AiBillingMode.FREE) "Optional Pollinations Free key..." else "Paste ${keyVaultTab.label} API key...") {
                                        cfg = cfg.copy(provider = activeVaultProv, billingMode = keyVaultTab, apiKey = it)
                                    }
                                    GeminiDarkField("Custom Model ID (Override)", cfg.model, catalogModelsForProv.firstOrNull() ?: activeVaultProv.defaultModel) {
                                        cfg = cfg.copy(provider = activeVaultProv, model = it)
                                    }
                                    if (activeVaultProv == AiProvider.CUSTOM || (keyVaultTab == AiBillingMode.PAID && activeVaultProv == AiProvider.POLLINATIONS)) {
                                        GeminiDarkField("Custom Endpoint URL", cfg.customBaseUrl, "https://api.openai.com/v1/chat/completions") { cfg = cfg.copy(customBaseUrl = it) }
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Box(
                                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Color(0xFF262626))
                                                .border(1.dp, Color(0xFF737373), RoundedCornerShape(12.dp))
                                                .clickable {
                                                    val toSave = cfg.copy(provider = activeVaultProv, billingMode = keyVaultTab)
                                                    cfg = toSave
                                                    AiStudioEngine.saveConfig(ctx, toSave)
                                                    Toast.makeText(ctx, "Saved ${activeVaultProv.displayName} (${keyVaultTab.label})!", Toast.LENGTH_SHORT).show()
                                                }
                                                .padding(vertical = 12.dp),
                                            contentAlignment = Alignment.Center
                                        ) { Text("Save ${keyVaultTab.label} Key", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold) }

                                        if (activeVaultProv == AiProvider.GEMINI) {
                                            Box(
                                                modifier = Modifier.weight(1.3f).clip(RoundedCornerShape(12.dp)).background(Color(0xFF1F1F1F))
                                                    .border(1.dp, Color(0xFFE5E5E5), RoundedCornerShape(12.dp))
                                                    .clickable(enabled = !geminiTesting) {
                                                        val toSave = cfg.copy(provider = AiProvider.GEMINI, billingMode = keyVaultTab)
                                                        AiStudioEngine.saveConfig(ctx, toSave)
                                                        geminiTesting = true
                                                        scope.launch {
                                                            geminiReport = GeminiApiClient.testConnectionAndModels(toSave.apiKey, toSave.customBaseUrl)
                                                            geminiTesting = false
                                                        }
                                                    }
                                                    .padding(vertical = 12.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    if (geminiTesting) "Testing..." else "Test Connection & Models",
                                                    color = Color.White,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    geminiReport?.let { rep ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFF1A1A1A))
                                                .border(1.dp, if (rep.ok) Color(0xFF737373) else Color(0xFF7F1D1D), RoundedCornerShape(10.dp))
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(rep.summary, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                            rep.checks.forEach { (label, ok) ->
                                                Text(
                                                    text = (if (ok) "✓ " else "• ") + label,
                                                    color = if (ok) Color(0xFF86EFAC) else mutedText,
                                                    fontSize = 10.5.sp
                                                )
                                            }
                                        }
                                    }

                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                                        Box(modifier = Modifier.weight(1f)) { GeminiDarkField("Save Extra Slot", slotName, "e.g. ${activeVaultProv.displayName} Slot") { slotName = it } }
                                        Box(
                                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF262626)).border(1.dp, Color(0xFF737373), RoundedCornerShape(10.dp))
                                                .clickable {
                                                    if (cfg.apiKey.isBlank()) Toast.makeText(ctx, "Paste API Key first", Toast.LENGTH_SHORT).show()
                                                    else {
                                                        val s = CustomApiSlot(
                                                            name = slotName.ifBlank { "${activeVaultProv.displayName} #${savedSlots.size + 1}" },
                                                            provider = activeVaultProv, apiKey = cfg.apiKey.trim(),
                                                            model = cfg.model.ifBlank { activeVaultProv.defaultModel },
                                                            baseUrl = cfg.customBaseUrl.ifBlank { activeVaultProv.defaultBaseUrl }
                                                        )
                                                        savedSlots = AiStudioEngine.saveSlot(ctx, s); slotName = ""
                                                        Toast.makeText(ctx, "Saved Slot: ${s.name}", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                                .padding(horizontal = 14.dp, vertical = 11.dp)
                                        ) { Text("+ Slot", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                                    }
                                }

                                1 -> {
                                    val hw = deviceProfile ?: AiDeviceProfiler.probe(ctx)
                                    // Hardware RAM Tier Probe Card
                                    Column(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFF151821)).border(1.dp, borderSubtle, RoundedCornerShape(12.dp)).padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(hw.tierDisplayBadge, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                        Text(hw.localRamTier.summary, color = Color(0xFF9CA3AF), fontSize = 11.sp, lineHeight = 15.sp)
                                        Text(
                                            "Free RAM: ${hw.availRamMb} MB • Free Storage: ${hw.freeStorageMb} MB • SoC: ${hw.socModel}",
                                            color = mutedText, fontSize = 10.sp
                                        )
                                    }

                                    Text("On-Demand Local Weights (filesDir/ai_models • Background Service)", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    @Suppress("UNUSED_EXPRESSION")
                                    localRefreshKey
                                    @Suppress("UNUSED_EXPRESSION")
                                    modelsRevision
                                    val availableWeights = AiModelDownloader.availableForProfile(hw)
                                    availableWeights.forEach { m ->
                                        val isDone = AiModelDownloader.isDownloaded(ctx, m)
                                        val dlState = onDemandDownloads[m.id]
                                        val isActiveDl = dlState != null && (dlState.state == ModelDownloadState.DOWNLOADING || dlState.state == ModelDownloadState.VERIFYING)
                                        val isPaused = dlState != null && dlState.state == ModelDownloadState.PAUSED
                                        val isError = dlState != null && dlState.state == ModelDownloadState.ERROR
                                        val isSelected = cfg.provider == AiProvider.LOCAL && cfg.model == m.id
                                        Column(
                                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                                .background(if (isSelected) Color(0xFF222222) else bgSurface)
                                                .border(1.dp, if (isSelected) Color.White else borderSubtle, RoundedCornerShape(12.dp))
                                                .clickable {
                                                    cfg = cfg.copy(provider = AiProvider.LOCAL, model = m.id)
                                                    AiStudioEngine.saveConfig(ctx, cfg)
                                                }
                                                .padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(7.dp)
                                        ) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    val expTag = if (m.isExperimental) " [Experimental]" else ""
                                                    Text(m.name + expTag, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                                    Text(
                                                        when {
                                                            isDone -> "Downloaded & Verified • ${m.sizeLabel}"
                                                            dlState != null -> dlState.statusText
                                                            else -> "${m.sizeLabel} • ${m.backendNote}"
                                                        },
                                                        color = when {
                                                            isDone -> Color(0xFF34D399)
                                                            isError -> Color(0xFFFCA5A5)
                                                            isActiveDl -> Color.White
                                                            isPaused -> Color(0xFFD1D5DB)
                                                            else -> mutedText
                                                        },
                                                        fontSize = 10.5.sp
                                                    )
                                                    Text(m.licenseNote, color = Color(0xFF6B7280), fontSize = 9.5.sp)
                                                }
                                                when {
                                                    isActiveDl && dlState != null -> {
                                                        Text(
                                                            "${(dlState.progress * 100f).toInt().coerceIn(0, 100)}%",
                                                            color = Color.White,
                                                            fontSize = 11.5.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                    isDone -> {
                                                        Text(
                                                            "Delete",
                                                            color = Color(0xFFF87171),
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.clickable {
                                                                AiModelDownloader.deleteModel(ctx, m)
                                                                localRefreshKey++
                                                            }.padding(4.dp)
                                                        )
                                                    }
                                                    !isPaused && !isError -> {
                                                        Box(
                                                            modifier = Modifier.clip(RoundedCornerShape(14.dp))
                                                                .background(Color(0xFF262626))
                                                                .border(1.dp, Color(0xFF525252), RoundedCornerShape(14.dp))
                                                                .clickable { triggerBackgroundModelDownload(m.id, isResume = false) }
                                                                .padding(horizontal = 11.dp, vertical = 6.dp)
                                                        ) { Text("↓ Download", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                                    }
                                                }
                                            }
                                            if (dlState != null && !isDone) {
                                                LinearProgressIndicator(
                                                    progress = { dlState.progress.coerceIn(0f, 1f) },
                                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                                                    color = if (isPaused) Color(0xFF9CA3AF) else if (isError) Color(0xFFEF4444) else Color.White,
                                                    trackColor = Color(0xFF262626)
                                                )
                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    if (isActiveDl) {
                                                        Box(
                                                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                                                .background(Color(0xFF262626))
                                                                .border(1.dp, Color(0xFF525252), RoundedCornerShape(10.dp))
                                                                .clickable { AiDownloadService.pauseDownload(ctx, m.id) }
                                                                .padding(vertical = 7.dp),
                                                            contentAlignment = Alignment.Center
                                                        ) { Text("⏸ Pause", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                                    } else {
                                                        Box(
                                                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                                                .background(Color(0xFF262626))
                                                                .border(1.dp, Color.White, RoundedCornerShape(10.dp))
                                                                .clickable { triggerBackgroundModelDownload(m.id, isResume = true) }
                                                                .padding(vertical = 7.dp),
                                                            contentAlignment = Alignment.Center
                                                        ) { Text(if (isError) "▶ Retry" else "▶ Resume", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                                    }
                                                    Box(
                                                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                                            .background(Color(0xFF1A1A1A))
                                                            .border(1.dp, Color(0xFF525252), RoundedCornerShape(10.dp))
                                                            .clickable { AiDownloadService.stopDownload(ctx, m.id); localRefreshKey++ }
                                                            .padding(vertical = 7.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) { Text("✕ Stop", color = Color(0xFFE5E5E5), fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                                }
                                            }
                                        }
                                    }

                                    // 20-Command Benchmark & Phase 4 Acceptance Test Harness
                                    Column(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFF141720)).border(1.dp, borderSubtle, RoundedCornerShape(12.dp)).padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text("AI Verification & Diagnostics", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Box(
                                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF262626)).border(1.dp, Color(0xFF404040), RoundedCornerShape(10.dp))
                                                    .clickable(enabled = !benchmarkRunning) {
                                                        benchmarkRunning = true; benchmarkReport = null
                                                        scope.launch {
                                                            val fonts = ui.userCustomFonts + ui.bundledFonts
                                                            benchmarkReport = AiLocalBenchmark.run20CommandBenchmark(ctx, fonts) { done, tot ->
                                                                benchmarkProgressText = "$done/$tot"
                                                            }
                                                            benchmarkRunning = false
                                                        }
                                                    }.padding(vertical = 9.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(if (benchmarkRunning) "Running $benchmarkProgressText..." else "Run 20-Cmd Benchmark", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                            Box(
                                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF262626)).border(1.dp, Color(0xFF404040), RoundedCornerShape(10.dp))
                                                    .clickable(enabled = !acceptanceRunning) {
                                                        acceptanceRunning = true; acceptanceReport = null
                                                        scope.launch {
                                                            val fonts = ui.userCustomFonts + ui.bundledFonts
                                                            acceptanceReport = AiAcceptanceValidator.runAcceptanceCheck(ctx, fonts)
                                                            acceptanceRunning = false
                                                        }
                                                    }.padding(vertical = 9.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(if (acceptanceRunning) "Verifying..." else "Acceptance Test", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                        benchmarkReport?.let { br ->
                                            Text("${br.passedCount}/${br.totalCount} • ${br.summary}", color = if (br.ranRealModel) Color(0xFF86EFAC) else Color(0xFFFDE047), fontSize = 10.5.sp)
                                        }
                                        acceptanceReport?.let { ar ->
                                            Text(ar.summary, color = if (ar.allPassed) Color(0xFF86EFAC) else Color(0xFFFCA5A5), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            ar.checks.forEach { (lbl, ok) ->
                                                Text((if (ok) "✓ " else "✕ ") + lbl, color = if (ok) Color(0xFF86EFAC) else Color(0xFFFCA5A5), fontSize = 10.sp)
                                            }
                                        }
                                    }

                                    GeminiDarkField("Custom GGUF Model Name", customLocalName, "e.g. Gemma 4 Custom") { customLocalName = it }
                                    GeminiDarkField("Direct GGUF URL", customLocalUrl, "https://huggingface.co/.../model.gguf") { customLocalUrl = it }
                                    Box(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(geminiBlue)
                                            .clickable {
                                                if (customLocalUrl.isNotBlank()) {
                                                    LocalAiManager.addCustomModel(ctx, customLocalName, customLocalUrl)
                                                    customLocalName = ""; customLocalUrl = ""; localRefreshKey++
                                                    Toast.makeText(ctx, "Added custom model!", Toast.LENGTH_SHORT).show()
                                                }
                                            }.padding(vertical = 11.dp),
                                        contentAlignment = Alignment.Center
                                    ) { Text("+ Add Custom Local Model", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold) }
                                }

                                2 -> {
                                    Text("Cloud BG Remove APIs (Offline AI works automatically too)", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                        BgRemoveProvider.entries.forEach { bp ->
                                            val sel = cfg.bgProvider == bp
                                            Column(
                                                modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                                    .background(if (sel) Color(0xFF0D9488) else bgSurface)
                                                    .border(1.dp, if (sel) Color(0xFF2DD4BF) else borderSubtle, RoundedCornerShape(12.dp))
                                                    .clickable { cfg = cfg.copy(bgProvider = bp) }.padding(horizontal = 11.dp, vertical = 7.dp)
                                            ) {
                                                Text(bp.displayName, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                Text(bp.badge, color = Color(0xFF99F6E4), fontSize = 9.5.sp)
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF0C2224))
                                            .border(1.dp, Color(0xFF134E4A), RoundedCornerShape(12.dp))
                                            .clickable { openUrl(cfg.bgProvider.apiKeyUrl) }.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Get ${cfg.bgProvider.displayName} API Key", color = Color(0xFF5EEAD4), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                        Text("Get API ↗", color = Color(0xFF2DD4BF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    GeminiDarkField("${cfg.bgProvider.displayName} Key", cfg.bgApiKey, "Paste BG Remove API key...") { cfg = cfg.copy(bgApiKey = it) }
                                    if (cfg.bgProvider == BgRemoveProvider.CUSTOM_BG) {
                                        GeminiDarkField("Custom BG Endpoint URL", cfg.bgCustomUrl, "https://your-api/remove-bg") { cfg = cfg.copy(bgCustomUrl = it) }
                                    }
                                    Box(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF0D9488))
                                            .clickable { AiStudioEngine.saveConfig(ctx, cfg); Toast.makeText(ctx, "Saved BG Remove Key!", Toast.LENGTH_SHORT).show() }
                                            .padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) { Text("Save BG Remove Key", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                                }

                                else -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bgSurface)
                                            .border(1.dp, borderSubtle, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Auto-Switch Fallback Chain", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                            Text("If #1 fails or hits limit, automatically switch to #2 → #3...", color = mutedText, fontSize = 11.sp)
                                        }
                                        Switch(checked = cfg.autoFailover, onCheckedChange = { cfg = cfg.copy(autoFailover = it); AiStudioEngine.saveConfig(ctx, cfg) }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = geminiBlue))
                                    }

                                    Box {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF059669))
                                                .clickable { showAddChainMenu = true }.padding(vertical = 11.dp),
                                            contentAlignment = Alignment.Center
                                        ) { Text("+ Add AI Step to Chain (Local / Free / Paid API)", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold) }
                                        DropdownMenu(expanded = showAddChainMenu, onDismissRequest = { showAddChainMenu = false }, containerColor = Color(0xFF171921), modifier = Modifier.widthIn(min = 240.dp, max = 310.dp)) {
                                            LocalAiManager.allModels(ctx).forEach { loc ->
                                                DropdownMenuItem(text = { Text("📱 Local: ${loc.name}", color = Color(0xFF34D399), fontSize = 12.sp) }, onClick = {
                                                    fallbackChain = AiStudioEngine.saveFallbackChain(ctx, fallbackChain + FallbackStep(label = "Local: ${loc.name}", provider = AiProvider.LOCAL, model = loc.id)); showAddChainMenu = false
                                                })
                                            }
                                            savedSlots.forEach { slot ->
                                                DropdownMenuItem(text = { Text("★ Slot: ${slot.name} (${slot.provider.displayName})", color = Color(0xFFFDE047), fontSize = 12.sp) }, onClick = {
                                                    fallbackChain = AiStudioEngine.saveFallbackChain(ctx, fallbackChain + FallbackStep(label = slot.name, provider = slot.provider, model = slot.model, apiKey = slot.apiKey, baseUrl = slot.baseUrl)); showAddChainMenu = false
                                                })
                                            }
                                            AiProvider.entries.filter { it != AiProvider.AUTO && it != AiProvider.LOCAL }.forEach { prov ->
                                                DropdownMenuItem(text = { Text("☁ ${prov.displayName} (${prov.badge})", color = Color.White, fontSize = 12.sp) }, onClick = {
                                                    val pc = AiStudioEngine.loadConfigForProvider(ctx, prov)
                                                    fallbackChain = AiStudioEngine.saveFallbackChain(ctx, fallbackChain + FallbackStep(label = prov.displayName, provider = prov, model = pc.model, apiKey = pc.apiKey, baseUrl = pc.customBaseUrl.ifBlank { prov.defaultBaseUrl })); showAddChainMenu = false
                                                })
                                            }
                                        }
                                    }

                                    fallbackChain.forEachIndexed { idx, step ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bgSurface)
                                                .border(1.dp, borderSubtle, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(modifier = Modifier.size(26.dp).clip(CircleShape).background(if (step.provider == AiProvider.LOCAL) Color(0xFF065F46) else Color(0xFF262626)), contentAlignment = Alignment.Center) {
                                                Text("${idx + 1}", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(step.label, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("${step.provider.displayName} • ${step.model}", color = mutedText, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            if (idx > 0) Text("↑", color = geminiCyan, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                                                val m = fallbackChain.toMutableList(); val t = m[idx - 1]; m[idx - 1] = m[idx]; m[idx] = t; fallbackChain = AiStudioEngine.saveFallbackChain(ctx, m)
                                            }.padding(horizontal = 5.dp, vertical = 2.dp))
                                            if (idx < fallbackChain.lastIndex) Text("↓", color = geminiCyan, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                                                val m = fallbackChain.toMutableList(); val t = m[idx + 1]; m[idx + 1] = m[idx]; m[idx] = t; fallbackChain = AiStudioEngine.saveFallbackChain(ctx, m)
                                            }.padding(horizontal = 5.dp, vertical = 2.dp))
                                            Text("✕", color = Color(0xFFF87171), fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                                                fallbackChain = AiStudioEngine.saveFallbackChain(ctx, fallbackChain.filterNot { it.id == step.id })
                                            }.padding(horizontal = 5.dp, vertical = 2.dp))
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(20.dp))
                        }
                    }
                } else {
                    // ==================================================================
                    // GEMINI CHAT VIEW (Half-Screen or Full-Screen + Auto-Selected Layer Pill)
                    // ==================================================================
                    Column(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            if (ui.aiChatMessages.isEmpty()) {
                                item {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(top = if (isFullScreen) 48.dp else 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text("✦ Hello!", color = geminiCyan, fontSize = if (isFullScreen) 24.sp else 19.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "Ask in English, മലയാളം, العربية, हिन्दी — attach up to 6 Photo/Style refs, or tap a quick starter:",
                                            color = Color(0xFF9CA3AF),
                                            fontSize = 12.5.sp,
                                            lineHeight = 17.sp
                                        )
                                        // Monochrome Empty-Chat Suggestion Chips with matching LumaLab icons
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            listOf(
                                                Triple("Festival Offer Poster", LumaLabIcons.TemplateStore) {
                                                    activeChip = AiActiveChip.DESIGN_AGENT
                                                    prompt = "Christmas offer poster, 2160x2700, heading ക്രിസ്മസ് പാപ്പ തിരക്കിലാണ്, Posters starting at ₹500, with Instagram and phone at the bottom."
                                                },
                                                Triple("Remove BG + Studio Look", LumaLabIcons.Eraser) {
                                                    activeChip = AiActiveChip.EDIT_IMAGE
                                                    if (autoSelectedImage != null || attachedRefs.isNotEmpty()) {
                                                        onRunAiChipCommand("remove background cleanly", cfg, AiActiveChip.EDIT_IMAGE, attachedRefs, selectedAspectRatio, 1, false)
                                                    } else {
                                                        prompt = "remove background cleanly"
                                                    }
                                                },
                                                Triple("Magic Resize to Story", LumaLabIcons.ResizeMagic) {
                                                    onMagicResize(1080, 1920)
                                                    Toast.makeText(ctx, "Resized canvas to Story 1080×1920 (1 Undo)", Toast.LENGTH_SHORT).show()
                                                },
                                                Triple("4K Upscale Selected", LumaLabIcons.FullSizeArrows) {
                                                    activeChip = AiActiveChip.UPSCALE_4K
                                                    onRunAiChipCommand("4K Tiled Upscale", cfg, AiActiveChip.UPSCALE_4K, attachedRefs, selectedAspectRatio, 1, false)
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
                            }

                            items(ui.aiChatMessages, key = { it.id }, contentType = { if (it.isUser) "ai_user" else "ai_bot" }) { msg ->
                                if (msg.isUser) {
                                    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        msg.previewBitmap?.takeIf { !it.isRecycled }?.let { bmp ->
                                            Image(
                                                bitmap = bmp.asImageBitmap(), contentDescription = "Attached", contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, borderSubtle, RoundedCornerShape(10.dp))
                                            )
                                        }
                                        Box(
                                            modifier = Modifier.widthIn(max = 285.dp).clip(RoundedCornerShape(18.dp))
                                                .background(bgUserBubble).padding(horizontal = 14.dp, vertical = 10.dp)
                                        ) { Text(msg.text, color = Color.White, fontSize = 14.sp, lineHeight = 19.sp) }
                                    }
                                } else {
                                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        msg.steps.forEach { st ->
                                            Row(
                                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF141720)).padding(horizontal = 9.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text("${if (st.done) "✓" else "✦"} ${st.label}", color = if (st.done) Color(0xFF86EFAC) else geminiCyan, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                                Text(st.durationSec, color = mutedText, fontSize = 10.sp)
                                            }
                                        }
                                        msg.telemetryBadge?.takeIf { it.isNotBlank() }?.let { badge ->
                                            Text(
                                                text = badge,
                                                color = Color(0xFF9CA3AF),
                                                fontSize = 10.sp,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color(0xFF161616))
                                                    .border(0.5.dp, Color(0xFF333333), RoundedCornerShape(6.dp))
                                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                        msg.layoutOptionsJson?.takeIf { it.isNotBlank() }?.let { rawOpt ->
                                            val optsArr = remember(rawOpt) { runCatching { org.json.JSONArray(rawOpt) }.getOrNull() }
                                            if (optsArr != null && optsArr.length() > 0) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).horizontalScroll(rememberScrollState()),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    for (oi in 0 until optsArr.length()) {
                                                        val obj = optsArr.optJSONObject(oi) ?: continue
                                                        val title = obj.optString("title", "Layout ${oi + 1}")
                                                        val sub = obj.optString("subtitle", "Editable layers")
                                                        val pJson = obj.optString("planJson", "")
                                                        Column(
                                                            modifier = Modifier
                                                                .width(148.dp)
                                                                .clip(RoundedCornerShape(10.dp))
                                                                .background(Color(0xFF1D1D1D))
                                                                .border(1.dp, Color(0xFF444444), RoundedCornerShape(10.dp))
                                                                .clickable(enabled = pJson.isNotBlank() && !ui.aiBusy) {
                                                                    onApplyLayoutBlueprint(pJson, attachedRefs)
                                                                }
                                                                .padding(9.dp),
                                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                                        ) {
                                                            Text(title, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text(sub, color = Color(0xFF9CA3AF), fontSize = 10.sp, maxLines = 2)
                                                            Text("Apply Blueprint →", color = Color(0xFFE5E5E5), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        val cleanMsgText = if (msg.isError) {
                                            msg.text.lineSequence().firstOrNull { it.isNotBlank() }?.take(220) ?: "AI request failed. Check network or API key in Settings."
                                        } else msg.text
                                        Text(
                                            text = cleanMsgText,
                                            color = if (msg.isError) Color(0xFFFCA5A5) else Color(0xFFE8EAED),
                                            fontSize = 14.sp, lineHeight = 20.sp
                                        )
                                        if (msg.actionType == "upscale_4k" && !msg.actionBitmapPath.isNullOrBlank()) {
                                            msg.previewBitmap?.takeIf { !it.isRecycled }?.let { bmp ->
                                                Image(
                                                    bitmap = bmp.asImageBitmap(),
                                                    contentDescription = "4K Preview",
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(max = 160.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(Color(0xFF0E1017))
                                                        .border(1.dp, Color(0xFF4D4D4D), RoundedCornerShape(10.dp))
                                                )
                                            }
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(9.dp))
                                                        .background(Color(0xFF262626))
                                                        .border(1.dp, Color(0xFF737373), RoundedCornerShape(9.dp))
                                                        .clickable {
                                                            onApply4KToCanvas(msg.actionBitmapPath, msg.actionTargetLayerId)
                                                        }
                                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                                ) {
                                                    Text("Apply to Canvas", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(9.dp))
                                                        .background(Color(0xFF1A1A1A))
                                                        .border(1.dp, Color(0xFF4D4D4D), RoundedCornerShape(9.dp))
                                                        .clickable { onDownload4K(msg.actionBitmapPath) }
                                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                                ) {
                                                    Text("Download 4K", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                        if (!msg.isError && msg.text.isNotBlank()) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(Color(0xFF161923))
                                                        .border(1.dp, borderSubtle, RoundedCornerShape(8.dp))
                                                        .clickable {
                                                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(msg.text))
                                                            Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
                                                        }
                                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                                ) {
                                                    Text("Copy", color = Color(0xFFCBD5E1), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                                val headline = msg.text.lineSequence()
                                                    .map { it.trim().trim('"', '*', '#', '-') }
                                                    .firstOrNull { it.length in 2..120 } ?: msg.text.take(80)
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(Color(0xFF262626))
                                                        .border(1.dp, Color(0xFF525252), RoundedCornerShape(8.dp))
                                                        .clickable { onAddTextFromAi(headline) }
                                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                                ) {
                                                    Text("+ Add Text to Canvas", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                                if (msg.canUndoEdit) {
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(Color(0xFF262626))
                                                            .border(1.dp, Color.White, RoundedCornerShape(8.dp))
                                                            .clickable {
                                                                onUndoAiEdit()
                                                                Toast.makeText(ctx, "Undid AI edit", Toast.LENGTH_SHORT).show()
                                                            }
                                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                                    ) {
                                                        Text("↶ Undo AI Edit", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (ui.aiBusy) {
                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = geminiCyan)
                                            Text(
                                                text = ui.aiStatusMessage?.takeIf { it.isNotBlank() } ?: "Thinking...",
                                                color = geminiCyan.copy(alpha = pulseAlpha),
                                                fontSize = 13.sp
                                            )
                                        }
                                        if (ui.aiTileProgressText != null) {
                                            Text(ui.aiTileProgressText, color = Color(0xFFCBD5E1), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        }
                                        if (ui.aiLiveSteps.isNotEmpty()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                ui.aiLiveSteps.forEach { step ->
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(if (step.done) Color(0xFF1A2920) else Color(0xFF1C1C1C))
                                                            .border(1.dp, if (step.done) Color(0xFF34D399) else Color(0xFF404040), RoundedCornerShape(8.dp))
                                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                                    ) {
                                                        Text(
                                                            "${if (step.done) "✓" else "◌"} ${step.label}",
                                                            color = if (step.done) Color(0xFF86EFAC) else Color(0xFFD1D5DB),
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Medium
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // BOTTOM GEMINI PILL COMPOSER WITH UP TO 6 TAGGED REFS & AUTO-SELECTED LAYER!
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(bgComposer)
                                .border(1.dp, borderSubtle, RoundedCornerShape(24.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            // Up to 6 Reference Images (each toggleable Photo | Style)
                            if (attachedRefs.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    attachedRefs.forEach { ref ->
                                        Box(modifier = Modifier.size(width = 56.dp, height = 62.dp)) {
                                            Image(
                                                bitmap = ref.bitmap.asImageBitmap(),
                                                contentDescription = ref.label,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .border(1.dp, Color(0xFF525252), RoundedCornerShape(10.dp))
                                            )
                                            // Tap bottom pill to switch Photo <-> Style
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .fillMaxWidth()
                                                    .background(Color(0xCC121212))
                                                    .clickable {
                                                        val nextTag = if (ref.tag == AiRefTag.PHOTO) AiRefTag.STYLE else AiRefTag.PHOTO
                                                        attachedRefs = attachedRefs.map { if (it.id == ref.id) it.copy(tag = nextTag) else it }
                                                    }
                                                    .padding(vertical = 2.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(ref.tag.label, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .size(18.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xCC000000))
                                                    .clickable {
                                                        attachedRefs = attachedRefs.filterNot { it.id == ref.id }
                                                        if (attachedRefs.isEmpty()) manualAttachedBitmap = null
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) { Text("✕", color = Color.White, fontSize = 10.sp) }
                                        }
                                    }
                                    Text("${attachedRefs.size}/6", color = mutedText, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 4.dp))
                                }
                            }
                            // Show Auto-Attached Selected Canvas Layer inside the Typing Box!
                            val shownThumb = autoSelectedThumb?.takeIf { !it.isRecycled }
                            if (activeAutoLayer != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF181818))
                                        .border(1.dp, borderSubtle, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (shownThumb != null) {
                                        Image(
                                            bitmap = shownThumb.asImageBitmap(),
                                            contentDescription = "Selected",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp))
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1E293B)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = if (activeAutoLayer is TextLayer) "T" else "◆",
                                                color = geminiCyan,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        val titleText = when {
                                            manualAttachedBitmap != null -> "Attached Image"
                                            activeAutoLayer is ImageLayer -> "Canvas Image: ${activeAutoLayer.name}"
                                            activeAutoLayer is TextLayer -> "Canvas Text: ${activeAutoLayer.text.take(26)}"
                                            activeAutoLayer != null -> "Canvas Layer: ${activeAutoLayer.name}"
                                            else -> ""
                                        }
                                        Text(titleText, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("Ready to edit via prompt", color = geminiCyan, fontSize = 10.sp)
                                    }
                                    Text(
                                        text = "✕",
                                        color = mutedText,
                                        fontSize = 13.sp,
                                        modifier = Modifier.clickable {
                                            if (manualAttachedBitmap != null) manualAttachedBitmap = null
                                            else dismissedAutoLayerId = selectedLayer?.id
                                        }.padding(4.dp)
                                    )
                                }
                            }

                            // Quick Pro Tools + Live Vector Icon Finder while typing
                            val liveIconMatches = remember(prompt) {
                                val q = prompt.trim()
                                if (q.length >= 2) DesignerIconCatalog.search(q).take(6) else emptyList()
                            }
                            if (liveIconMatches.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Vector Icons:", color = geminiCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    liveIconMatches.forEach { ic ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color(0xFF262626))
                                                .border(1.dp, Color(0xFF525252), RoundedCornerShape(8.dp))
                                                .clickable {
                                                    onInsertVectorIcon(ic)
                                                    prompt = ""
                                                    Toast.makeText(ctx, "Inserted '${ic.title}' vector", Toast.LENGTH_SHORT).show()
                                                }
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Text("＋ ${ic.title}", color = Color.White, fontSize = 10.5.sp, maxLines = 1)
                                        }
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AiActiveChip.entries.forEach { chip ->
                                        val sel = activeChip == chip
                                        Text(
                                            chip.label,
                                            color = if (sel) Color.Black else Color.White,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (sel) Color.White else Color(0xFF262626))
                                                .border(1.dp, if (sel) Color.White else Color(0xFF404040), RoundedCornerShape(8.dp))
                                                .clickable { activeChip = chip }
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    if (activeChip == AiActiveChip.DESIGN_AGENT) {
                                        Text(
                                            if (generateThreeLayouts) "✓ 3 Layouts" else "3 Layouts",
                                            color = if (generateThreeLayouts) Color(0xFF86EFAC) else Color(0xFFD1D5DB),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color(0xFF1A1A1A))
                                                .border(1.dp, if (generateThreeLayouts) Color(0xFF34D399) else Color(0xFF404040), RoundedCornerShape(8.dp))
                                                .clickable { generateThreeLayouts = !generateThreeLayouts }
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                        val pinnedFontLabel = remember(cfg.pinnedHeadingFontKey, cfg.pinnedBodyFontKey, ui.userCustomFonts, ui.bundledFonts) {
                                            val allF = ui.userCustomFonts + ui.bundledFonts
                                            val hName = cfg.pinnedHeadingFontKey?.let { k -> allF.firstOrNull { it.key == k }?.displayName }
                                            if (hName != null) "Fonts: ${hName.take(12)}" else "Fonts: Auto"
                                        }
                                        Text(
                                            pinnedFontLabel,
                                            color = if (cfg.pinnedHeadingFontKey != null || cfg.pinnedBodyFontKey != null) Color.White else Color(0xFFD1D5DB),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (cfg.pinnedHeadingFontKey != null || cfg.pinnedBodyFontKey != null) Color(0xFF262626) else Color(0xFF1A1A1A))
                                                .border(1.dp, if (cfg.pinnedHeadingFontKey != null || cfg.pinnedBodyFontKey != null) Color.White else Color(0xFF404040), RoundedCornerShape(8.dp))
                                                .clickable { showAiFontPicker = true }
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    if (activeBrandProfile?.injectIntoAi == true) {
                                        Text(
                                            "Kit: ${activeBrandProfile?.brandName}",
                                            color = Color(0xFFFDE047),
                                            fontSize = 10.sp,
                                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF181818)).padding(horizontal = 6.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                if (activeChip == AiActiveChip.GENERATE_IMAGE) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Ratio:", color = mutedText, fontSize = 10.sp)
                                        listOf("Canvas", "1:1", "4:5", "9:16", "16:9", "A3").forEach { ar ->
                                            val selAr = selectedAspectRatio == ar
                                            Text(
                                                ar,
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = if (selAr) FontWeight.Bold else FontWeight.Normal,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(if (selAr) Color(0xFF404040) else Color(0xFF181818))
                                                    .border(0.5.dp, if (selAr) Color.White else Color(0xFF333333), RoundedCornerShape(6.dp))
                                                    .clickable { selectedAspectRatio = ar }
                                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                                            )
                                        }
                                        Text("Var:", color = mutedText, fontSize = 10.sp, modifier = Modifier.padding(start = 4.dp))
                                        listOf(1, 2, 3, 4).forEach { v ->
                                            val selV = variationsCount == v
                                            Text(
                                                "${v}x",
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = if (selV) FontWeight.Bold else FontWeight.Normal,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(if (selV) Color(0xFF404040) else Color(0xFF181818))
                                                    .border(0.5.dp, if (selV) Color.White else Color(0xFF333333), RoundedCornerShape(6.dp))
                                                    .clickable { variationsCount = v }
                                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier.size(32.dp).clip(CircleShape).clickable { multiImagePicker.launch("image/*") },
                                    contentAlignment = Alignment.Center
                                ) { Text("+", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Light) }

                                Box(
                                    modifier = Modifier.weight(1f).heightIn(min = 32.dp, max = 96.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (prompt.isEmpty()) {
                                        Text(
                                            text = when (activeChip) {
                                                AiActiveChip.DESIGN_AGENT -> "Describe your poster or edit (Malayalam / English)..."
                                                AiActiveChip.GENERATE_IMAGE -> "Describe image to generate ($selectedAspectRatio)..."
                                                AiActiveChip.EDIT_IMAGE -> if (autoSelectedImage != null) "Edit '${autoSelectedImage.name}' or type 'remove bg'..." else "Instruction to edit selected layer..."
                                                AiActiveChip.UPSCALE_4K -> "Tap ↑ to run Tiled 4K Upscale..."
                                            },
                                            color = Color(0xFF8E94A4),
                                            fontSize = 13.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = prompt,
                                        onValueChange = { prompt = it },
                                        textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                                        cursorBrush = SolidColor(geminiCyan),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                val canSend = !ui.aiBusy && (prompt.isNotBlank() || attachedRefs.isNotEmpty() || manualAttachedBitmap != null || activeChip == AiActiveChip.UPSCALE_4K || activeChip == AiActiveChip.EDIT_IMAGE)
                                if (ui.aiBusy) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp).clip(CircleShape)
                                            .background(Color(0xFFDC2626))
                                            .clickable { onCancelAi() },
                                        contentAlignment = Alignment.Center
                                    ) { Text("■", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp).clip(CircleShape)
                                            .background(if (canSend) geminiBlue else Color(0xFF282C38))
                                            .clickable(enabled = canSend) {
                                                AiStudioEngine.saveConfig(ctx, cfg)
                                                val pText = prompt.trim()
                                                val refsSnapshot = attachedRefs.toList()
                                                val runAction: () -> Unit = {
                                                    prompt = ""
                                                    onRunAiChipCommand(
                                                        pText,
                                                        cfg,
                                                        activeChip,
                                                        refsSnapshot,
                                                        selectedAspectRatio,
                                                        variationsCount,
                                                        generateThreeLayouts
                                                    )
                                                }
                                                val needsPaidConfirm = cfg.billingMode == AiBillingMode.PAID && (
                                                    activeChip == AiActiveChip.GENERATE_IMAGE ||
                                                        (activeChip == AiActiveChip.EDIT_IMAGE && !pText.contains("remove bg", true) && !pText.contains("cutout", true))
                                                    )
                                                if (needsPaidConfirm) {
                                                    val estProv = cfg.imageProvider.takeIf { it != AiProvider.AUTO } ?: cfg.provider
                                                    val estMdl = cfg.imageModel.ifBlank { cfg.model.ifBlank { estProv.defaultModel } }
                                                    val est = AiRouter.estimatePaidImageCost(
                                                        provider = estProv,
                                                        modelId = estMdl,
                                                        variations = if (activeChip == AiActiveChip.GENERATE_IMAGE) variationsCount else 1,
                                                        isEdit = activeChip == AiActiveChip.EDIT_IMAGE
                                                    )
                                                    pendingPaidCostConfirm = est to runAction
                                                } else {
                                                    runAction()
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) { Text("↑", color = if (canSend) Color.White else mutedText, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ======================================================================
        // 3. EXACT GEMINI SLIDE-OVER HISTORY & SETTINGS DRAWER
        // ======================================================================
        AnimatedVisibility(visible = showDrawer, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
            Box(modifier = Modifier.fillMaxSize().background(Color(0x99000000)).clickable { showDrawer = false })
        }

        AnimatedVisibility(
            visible = showDrawer,
            enter = slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween(220)),
            exit = slideOutHorizontally(targetOffsetX = { -it }, animationSpec = tween(200)),
            modifier = Modifier.align(Alignment.CenterStart)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.82f)
                    .background(bgBlack)
                    .border(0.5.dp, borderSubtle)
                    .clickable(enabled = false) {}
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("LumaLab AI", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Box(modifier = Modifier.size(34.dp).clip(CircleShape).clickable { showDrawer = false }, contentAlignment = Alignment.Center) {
                        Text("✕", color = Color.White, fontSize = 18.sp)
                    }
                }
                Spacer(Modifier.height(16.dp))
                DrawerMenuRow("⚙", "API Keys & Cloud Models") { showDrawer = false; settingsTab = 0; showSettings = true }
                DrawerMenuRow("📱", "Local AI Models (Download)") { showDrawer = false; settingsTab = 1; showSettings = true }
                DrawerMenuRow("✂", "Remove BG API") { showDrawer = false; settingsTab = 2; showSettings = true }
                DrawerMenuRow("⛓", "More Settings (Fallback Chain)") { showDrawer = false; settingsTab = 3; showSettings = true }
                Spacer(Modifier.height(12.dp))
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(borderSubtle))
                Spacer(Modifier.height(10.dp))
                Text("All", color = mutedText, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))

                LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (chatHistory.isEmpty()) {
                        item { Text("No past chats yet.", color = Color(0xFF525866), fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp)) }
                    }
                    items(chatHistory, key = { it.id }, contentType = { "chat_sess" }) { sess ->
                        val active = sess.id == ui.currentAiSessionId
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .background(if (active) Color(0xFF1A1E29) else Color.Transparent)
                                .clickable { onLoadChatSession(sess); showDrawer = false; showSettings = false }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(sess.title, color = if (active) Color.White else Color(0xFFD1D5DB), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text("✕", color = mutedText, fontSize = 12.sp, modifier = Modifier.clickable { chatHistory = AiStudioEngine.deleteChatSession(ctx, sess.id) }.padding(start = 8.dp))
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(44.dp).clip(CircleShape).background(bgSurface).border(1.dp, borderSubtle, CircleShape)
                            .clickable { showDrawer = false; showSettings = true },
                        contentAlignment = Alignment.Center
                    ) { Text("⚙", color = Color.White, fontSize = 20.sp) }

                    Row(
                        modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(geminiBlue)
                            .clickable { onNewChat(); showDrawer = false; showSettings = false }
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

    if (showAiFontPicker) {
        val allInstalledFonts = remember(ui.userCustomFonts, ui.bundledFonts) {
            (ui.userCustomFonts + ui.bundledFonts).distinctBy { it.key }
        }
        var fontQuery by remember { mutableStateOf("") }
        var fontScriptTab by remember { mutableStateOf("All") }
        var assignTarget by remember { mutableIntStateOf(0) } // 0 = Heading, 1 = Body
        val filteredFonts = remember(allInstalledFonts, fontQuery, fontScriptTab) {
            allInstalledFonts.filter { entry ->
                val scriptOk = when (fontScriptTab) {
                    "All" -> true
                    "Malayalam" -> (entry.languageCategory.equals("Malayalam", true) || entry.folderGroup.contains("Malayalam", true)) &&
                        !FontClassifier.isLegacyAsciiFontName(entry.displayName)
                    "Arabic" -> entry.languageCategory.equals("Arabic", true) || entry.languageCategory.equals("Urdu", true) || entry.folderGroup.contains("Arabic", true)
                    "Hindi" -> entry.languageCategory.equals("Hindi", true) && !FontClassifier.isLegacyAsciiFontName(entry.displayName)
                    else -> entry.languageCategory.equals("English", true) || entry.folderGroup in listOf("Basic", "Display", "Modern")
                }
                val qOk = fontQuery.isBlank() || entry.displayName.contains(fontQuery, ignoreCase = true)
                scriptOk && qOk
            }.take(120)
        }
        androidx.compose.ui.window.Dialog(onDismissRequest = { showAiFontPicker = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF141414))
                    .border(1.dp, Color(0xFF333333), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("AI Design Agent Fonts", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("Reset Auto", color = Color(0xFFD1D5DB), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable {
                        cfg = cfg.copy(pinnedHeadingFontKey = null, pinnedBodyFontKey = null)
                        showAiFontPicker = false
                    }.padding(4.dp))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Heading Font", 1 to "Body Font").forEach { (idx, lbl) ->
                        val sel = assignTarget == idx
                        Box(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                                .background(if (sel) Color(0xFF262626) else Color(0xFF1A1A1A))
                                .border(1.dp, if (sel) Color.White else Color(0xFF333333), RoundedCornerShape(8.dp))
                                .clickable { assignTarget = idx }.padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) { Text(lbl, color = Color.White, fontSize = 11.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal) }
                    }
                }
                GeminiDarkField("Search installed fonts", fontQuery, "Type font name...") { fontQuery = it }
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("All", "Malayalam", "English", "Arabic", "Hindi").forEach { tab ->
                        val sel = fontScriptTab == tab
                        Text(
                            tab,
                            color = if (sel) Color.Black else Color.White,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                .background(if (sel) Color.White else Color(0xFF262626))
                                .clickable { fontScriptTab = tab }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
                LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(filteredFonts, key = { it.key }) { entry ->
                        val isPinned = (assignTarget == 0 && cfg.pinnedHeadingFontKey == entry.key) ||
                            (assignTarget == 1 && cfg.pinnedBodyFontKey == entry.key)
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(if (isPinned) Color(0xFF262626) else Color(0xFF1A1A1A))
                                .border(1.dp, if (isPinned) Color.White else Color(0xFF262626), RoundedCornerShape(8.dp))
                                .clickable {
                                    cfg = if (assignTarget == 0) cfg.copy(pinnedHeadingFontKey = entry.key)
                                    else cfg.copy(pinnedBodyFontKey = entry.key)
                                    showAiFontPicker = false
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.displayName, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${entry.languageCategory} • ${entry.styleCategory}", color = Color(0xFF9CA3AF), fontSize = 9.5.sp)
                            }
                            if (isPinned) Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showBackConfirm) {
        BackConfirmAlertDialog(
            onDismissCancel = { showBackConfirm = false },
            onConfirmBack = {
                showBackConfirm = false
                onDismiss()
            }
        )
    }

    pendingPaidCostConfirm?.let { (est, onProceed) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingPaidCostConfirm = null },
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
                Text(
                    "CANCEL",
                    color = Color(0xFFCBD5E1),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { pendingPaidCostConfirm = null }.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            },
            confirmButton = {
                Text(
                    "OK",
                    color = Color(0xFFFBBF24),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable {
                        pendingPaidCostConfirm = null
                        onProceed()
                    }.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        )
    }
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

@Composable
private fun GeminiDarkField(label: String, value: String, placeholder: String, onValueChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Color(0xFF94A3B8), fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp).clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF13151B)).border(1.dp, Color(0xFF282C38), RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) Text(placeholder, color = Color(0xFF4B5563), fontSize = 12.5.sp)
            BasicTextField(value = value, onValueChange = onValueChange, textStyle = TextStyle(color = Color.White, fontSize = 13.sp), cursorBrush = SolidColor(Color.White), modifier = Modifier.fillMaxWidth())
        }
    }
}
