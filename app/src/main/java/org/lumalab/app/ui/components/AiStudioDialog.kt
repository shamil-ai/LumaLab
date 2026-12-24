package org.lumalab.app.ui.components

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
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

@Composable
fun AiStudioDialog(
    ui: LumaUiState,
    project: ProjectState = ProjectState(),
    hasSelectedImage: Boolean,
    selectedLayer: CanvasLayer? = null,
    onDismiss: () -> Unit,
    onRunDesignPrompt: (String, AiConfig, Bitmap?, Boolean) -> Unit,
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
    onDownload4K: (String) -> Unit = {}
) {
    val ctx = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.toFloat().coerceAtLeast(600f)

    var cfg by remember { mutableStateOf(AiStudioEngine.loadConfig(ctx)) }
    var savedSlots by remember { mutableStateOf(AiStudioEngine.loadSavedSlots(ctx)) }
    var fallbackChain by remember { mutableStateOf(AiStudioEngine.loadFallbackChain(ctx)) }
    var chatHistory by remember(ui.aiChatMessages.size) { mutableStateOf(AiStudioEngine.loadChatSessions(ctx)) }

    var showDrawer by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showModelMenu by remember { mutableStateOf(false) }
    var showAddChainMenu by remember { mutableStateOf(false) }
    var settingsTab by remember { mutableIntStateOf(0) }

    var prompt by remember { mutableStateOf("") }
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
    val autoSelectedThumb = remember(autoSelectedImage?.imagePath) {
        autoSelectedImage?.imagePath?.let { path ->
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
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            pickerScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val decoded = runCatching {
                    val bOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bOpts) }
                    var sample = 1
                    val maxD = maxOf(bOpts.outWidth, bOpts.outHeight)
                    while (maxD / sample > 1600) sample *= 2
                    val dOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, dOpts) }
                }.getOrNull()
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

    val bgBlack = Color(0xFF000000)
    val bgSheet = Color(0xFF08090D)
    val bgSurface = Color(0xFF13151B)
    val bgComposer = Color(0xFF1A1C23)
    val bgUserBubble = Color(0xFF20232D)
    val borderSubtle = Color(0xFF282C38)
    val geminiBlue = Color(0xFF4285F4)
    val geminiCyan = Color(0xFF7CB2FF)
    val mutedText = Color(0xFF8E94A4)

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
                                    text = "$shortProv • ${cfg.effortLevel}",
                                    color = Color.White,
                                    fontSize = 15.sp,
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
                                modifier = Modifier.widthIn(min = 250.dp, max = 310.dp)
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                    Text("Mode / Effort", color = mutedText, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.height(6.dp))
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
                                        Text((if (active) "● " else "") + "⚡ Auto Chain (More Settings)", color = geminiCyan, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    },
                                    onClick = { cfg = AiStudioEngine.loadConfigForProvider(ctx, AiProvider.AUTO).copy(effortLevel = cfg.effortLevel, autoFailover = true); AiStudioEngine.saveConfig(ctx, cfg); showModelMenu = false }
                                )
                                LocalAiManager.allModels(ctx).forEach { loc ->
                                    val dl = LocalAiManager.isDownloaded(ctx, loc)
                                    DropdownMenuItem(
                                        text = { Text("📱 ${loc.name}" + if (dl) " ✓" else "", color = if (dl) Color(0xFF34D399) else Color(0xFFD1D5DB), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        onClick = { cfg = cfg.copy(provider = AiProvider.LOCAL, model = loc.id); AiStudioEngine.saveConfig(ctx, cfg); showModelMenu = false }
                                    )
                                }
                                savedSlots.forEach { slot ->
                                    DropdownMenuItem(
                                        text = { Text("★ ${slot.name} (${slot.provider.displayName})", color = Color(0xFFFDE047), fontSize = 12.sp) },
                                        onClick = { cfg = cfg.copy(provider = slot.provider, apiKey = slot.apiKey, model = slot.model, customBaseUrl = slot.baseUrl); AiStudioEngine.saveConfig(ctx, cfg); showModelMenu = false }
                                    )
                                }
                                AiProvider.entries.filter { it != AiProvider.AUTO && it != AiProvider.LOCAL }.forEach { prov ->
                                    val ready = !prov.needsKey || AiStudioEngine.loadConfigForProvider(ctx, prov).apiKey.isNotBlank()
                                    val isSelectedProv = cfg.provider == prov
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                (if (isSelectedProv) "● " else "☁ ") + "${prov.displayName} (${prov.badge})" + if (ready) " ✓" else "",
                                                color = when {
                                                    isSelectedProv -> geminiCyan
                                                    ready -> Color.White
                                                    else -> mutedText
                                                },
                                                fontSize = 12.sp,
                                                fontWeight = if (isSelectedProv) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            cfg = AiStudioEngine.loadConfigForProvider(ctx, prov).copy(
                                                effortLevel = cfg.effortLevel,
                                                autoFailover = false
                                            )
                                            AiStudioEngine.saveConfig(ctx, cfg)
                                            showModelMenu = false
                                        }
                                    )
                                }
                                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(borderSubtle))
                                DropdownMenuItem(
                                    text = { Text("⚙ API Keys, Local Models & More Settings", color = geminiCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                                    onClick = { showModelMenu = false; showSettings = true }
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
                                    Text("Cloud AI Providers (Free & Paid)", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                        AiProvider.entries.filter { it != AiProvider.LOCAL }.forEach { prov ->
                                            val sel = cfg.provider == prov
                                            Column(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(if (sel) geminiBlue else bgSurface)
                                                    .border(1.dp, if (sel) geminiCyan else borderSubtle, RoundedCornerShape(12.dp))
                                                    .clickable { cfg = AiStudioEngine.loadConfigForProvider(ctx, prov).copy(effortLevel = cfg.effortLevel); AiStudioEngine.saveConfig(ctx, cfg) }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                            ) {
                                                Text(prov.displayName, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                Text(prov.badge, color = if (sel) Color(0xFFDBEAFE) else geminiCyan, fontSize = 9.5.sp)
                                            }
                                        }
                                    }

                                    if (cfg.provider.needsKey) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF101B2E))
                                                .border(1.dp, Color(0xFF1E3A63), RoundedCornerShape(12.dp))
                                                .clickable { openUrl(cfg.provider.apiKeyUrl) }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Get ${cfg.provider.displayName} API Key", color = geminiCyan, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                                Text(cfg.provider.apiKeyUrl, color = mutedText, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            Box(modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(geminiBlue).padding(horizontal = 10.dp, vertical = 5.dp)) {
                                                Text("Get API ↗", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }

                                        Text("Select Model", color = Color(0xFFE2E8F0), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            cfg.provider.models.forEach { m ->
                                                val active = cfg.model == m
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .background(if (active) Color.White else bgSurface)
                                                        .border(1.dp, if (active) Color.White else borderSubtle, RoundedCornerShape(16.dp))
                                                        .clickable { cfg = cfg.copy(model = m); AiStudioEngine.saveConfig(ctx, cfg) }
                                                        .padding(horizontal = 11.dp, vertical = 6.dp)
                                                ) { Text(m, color = if (active) Color.Black else Color.White, fontSize = 11.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal) }
                                            }
                                        }

                                        GeminiDarkField("API Key (${cfg.provider.displayName})", cfg.apiKey, "Paste API key...") { cfg = cfg.copy(apiKey = it) }
                                        if (cfg.provider == AiProvider.CUSTOM) {
                                            GeminiDarkField("Custom Model ID", cfg.model, "gpt-4o-mini") { cfg = cfg.copy(model = it) }
                                            GeminiDarkField("Custom Endpoint URL", cfg.customBaseUrl, "https://api.openai.com/v1/chat/completions") { cfg = cfg.copy(customBaseUrl = it) }
                                        }
                                        Box(
                                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(geminiBlue)
                                                .clickable { AiStudioEngine.saveConfig(ctx, cfg); Toast.makeText(ctx, "Saved ${cfg.provider.displayName}!", Toast.LENGTH_SHORT).show() }
                                                .padding(vertical = 12.dp),
                                            contentAlignment = Alignment.Center
                                        ) { Text("Save Active API Key", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }

                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                                            Box(modifier = Modifier.weight(1f)) { GeminiDarkField("Save Extra Slot", slotName, "e.g. Gemini Key 2") { slotName = it } }
                                            Box(
                                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF059669))
                                                    .clickable {
                                                        if (cfg.apiKey.isBlank()) Toast.makeText(ctx, "Paste API Key first", Toast.LENGTH_SHORT).show()
                                                        else {
                                                            val s = CustomApiSlot(
                                                                name = slotName.ifBlank { "${cfg.provider.displayName} #${savedSlots.size + 1}" },
                                                                provider = cfg.provider, apiKey = cfg.apiKey.trim(),
                                                                model = cfg.model.ifBlank { cfg.provider.defaultModel },
                                                                baseUrl = cfg.customBaseUrl.ifBlank { cfg.provider.defaultBaseUrl }
                                                            )
                                                            savedSlots = AiStudioEngine.saveSlot(ctx, s); slotName = ""
                                                            Toast.makeText(ctx, "Saved Slot: ${s.name}", Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 11.dp)
                                            ) { Text("+ Slot", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                                        }
                                    }
                                }

                                1 -> {
                                    Text("Local AI Models (Download any size on demand)", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    @Suppress("UNUSED_EXPRESSION")
                                    localRefreshKey
                                    LocalAiManager.allModels(ctx).forEach { opt ->
                                        val isDone = LocalAiManager.isDownloaded(ctx, opt)
                                        val isDl = downloadingId == opt.id
                                        val isSelected = cfg.provider == AiProvider.LOCAL && cfg.model == opt.id
                                        Column(
                                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                                .background(if (isSelected) Color(0xFF13223D) else bgSurface)
                                                .border(1.dp, if (isSelected) geminiCyan else borderSubtle, RoundedCornerShape(12.dp))
                                                .clickable { cfg = cfg.copy(provider = AiProvider.LOCAL, model = opt.id); AiStudioEngine.saveConfig(ctx, cfg); Toast.makeText(ctx, "Selected ${opt.name}", Toast.LENGTH_SHORT).show() }
                                                .padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(opt.name + if (isSelected) " (Active)" else "", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                                    Text(if (isDone) "Downloaded • Ready Offline" else opt.sizeLabel, color = if (isDone) Color(0xFF34D399) else mutedText, fontSize = 11.sp)
                                                }
                                                if (isDl) Text(downloadLabel.ifBlank { "0%" }, color = geminiCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                else if (isDone) Text("Delete", color = Color(0xFFF87171), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { LocalAiManager.deleteModel(ctx, opt); localRefreshKey++ }.padding(4.dp))
                                                else Box(
                                                    modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFF059669))
                                                        .clickable(enabled = downloadingId == null) {
                                                            downloadingId = opt.id; downloadFrac = 0f; downloadLabel = "0%"
                                                            scope.launch {
                                                                val r = LocalAiManager.downloadModel(ctx, opt) { f, lbl -> downloadFrac = f; downloadLabel = lbl }
                                                                downloadingId = null; localRefreshKey++
                                                                if (r.isSuccess) Toast.makeText(ctx, "Downloaded ${opt.name}!", Toast.LENGTH_SHORT).show()
                                                                else Toast.makeText(ctx, "Error: ${r.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                                                            }
                                                        }.padding(horizontal = 12.dp, vertical = 6.dp)
                                                ) { Text("↓ Download", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                                            }
                                            if (isDl) LinearProgressIndicator(progress = { downloadFrac }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)), color = geminiCyan, trackColor = Color(0xFF1F2433))
                                        }
                                    }
                                    GeminiDarkField("Custom Model Name", customLocalName, "e.g. Gemma 2 9B") { customLocalName = it }
                                    GeminiDarkField("Direct GGUF URL (Any GB)", customLocalUrl, "https://huggingface.co/.../model.gguf") { customLocalUrl = it }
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
                                            "Ask in English, മലയാളം, العربية, हिन्दी — tap any image above to auto-attach, or use Pro AI tools:",
                                            color = Color(0xFF9CA3AF),
                                            fontSize = 12.5.sp,
                                            lineHeight = 17.sp
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color(0xFF262626))
                                                    .border(1.dp, Color(0xFF4D4D4D), RoundedCornerShape(10.dp))
                                                    .clickable {
                                                        AiStudioEngine.saveConfig(ctx, cfg)
                                                        onRunDesignPrompt("upscale 4k", cfg, manualAttachedBitmap, autoSelectedImage != null)
                                                    }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text("✦ 4K Upscale", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color(0xFF1D1836))
                                                    .border(1.dp, Color(0xFF3E3170), RoundedCornerShape(10.dp))
                                                    .clickable {
                                                        AiStudioEngine.saveConfig(ctx, cfg)
                                                        onRunDesignPrompt("animate", cfg, null, false)
                                                    }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text("▶ Animate Reels", color = Color(0xFFC4B5FD), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color(0xFF112622))
                                                    .border(1.dp, Color(0xFF1E4E44), RoundedCornerShape(10.dp))
                                                    .clickable { onDismiss(); onOpenExtractPosterBg() }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text("✂ Clean Poster BG", color = Color(0xFF6EE7B7), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color(0xFF231932))
                                                    .border(1.dp, Color(0xFF452E69), RoundedCornerShape(10.dp))
                                                    .clickable { prompt = "WhatsApp icon" }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text("◆ Vector Icon Finder", color = Color(0xFFD8B4FE), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
                                                Text("✦ ${st.label}", color = geminiCyan, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                                Text(st.durationSec, color = mutedText, fontSize = 10.sp)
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
                                        if (msg.actionType == "animation_ready") {
                                            var animPlaying by remember(msg.id) { mutableStateOf(true) }
                                            var animBmp by remember(msg.id) { mutableStateOf<Bitmap?>(null) }
                                            var mp4Busy by remember(msg.id) { mutableStateOf(false) }
                                            var mp4Prog by remember(msg.id) { mutableFloatStateOf(0f) }
                                            var mp4Status by remember(msg.id) { mutableStateOf("") }

                                            LaunchedEffect(animPlaying, project) {
                                                if (animPlaying) {
                                                    val tStart = System.currentTimeMillis()
                                                    while (animPlaying) {
                                                        val elapsed = (System.currentTimeMillis() - tStart) % 4500L
                                                        val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                                            val frame = PosterAnimatorEngine.computeAnimatedState(project, elapsed)
                                                            val pw = 320
                                                            val ph = ((320f * frame.canvasHeight) / frame.canvasWidth.coerceAtLeast(1)).toInt().coerceIn(160, 480)
                                                            val out = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
                                                            val c = android.graphics.Canvas(out)
                                                            c.scale(pw.toFloat() / frame.canvasWidth.coerceAtLeast(1), ph.toFloat() / frame.canvasHeight.coerceAtLeast(1))
                                                            CanvasRenderer.renderProject(c, frame, 420, synchronous = true)
                                                            out
                                                        }
                                                        animBmp = bmp
                                                        kotlinx.coroutines.delay(42L)
                                                    }
                                                }
                                            }

                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color(0xFF10131C))
                                                    .border(1.dp, Color(0xFF2D3348), RoundedCornerShape(10.dp))
                                                    .padding(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(7.dp)
                                            ) {
                                                animBmp?.takeIf { !it.isRecycled }?.let { bmp ->
                                                    Image(
                                                        bitmap = bmp.asImageBitmap(),
                                                        contentDescription = "Animation Preview",
                                                        contentScale = ContentScale.Fit,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(135.dp)
                                                            .clip(RoundedCornerShape(7.dp))
                                                            .background(Color.Black)
                                                    )
                                                }
                                                if (mp4Busy) {
                                                    LinearProgressIndicator(progress = { mp4Prog }, modifier = Modifier.fillMaxWidth(), color = geminiBlue)
                                                }
                                                if (mp4Status.isNotBlank()) {
                                                    Text(mp4Status, color = Color(0xFF86EFAC), fontSize = 10.5.sp)
                                                }
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(Color(0xFF1E2536))
                                                            .clickable { animPlaying = !animPlaying }
                                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                                    ) {
                                                        Text(if (animPlaying) "Pause Preview" else "Play Preview", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(if (mp4Busy) Color(0xFF1A1A1A) else Color(0xFF262626))
                                                            .border(1.dp, Color(0xFF737373), RoundedCornerShape(8.dp))
                                                            .clickable(enabled = !mp4Busy) {
                                                                animPlaying = false
                                                                scope.launch {
                                                                    mp4Busy = true
                                                                    val res = PosterAnimatorEngine.exportMp4(ctx, project, 5, 1280) { p, s ->
                                                                        mp4Prog = p; mp4Status = s
                                                                    }
                                                                    mp4Busy = false
                                                                    mp4Status = res.getOrNull()?.let { "Saved MP4: $it" }
                                                                        ?: (res.exceptionOrNull()?.message ?: "Export failed")
                                                                }
                                                            }
                                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                                    ) {
                                                        Text(if (mp4Busy) "Exporting MP4..." else "Export MP4", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                    }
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
                                                        .background(Color(0xFF142238))
                                                        .border(1.dp, Color(0xFF284776), RoundedCornerShape(8.dp))
                                                        .clickable { onAddTextFromAi(headline) }
                                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                                ) {
                                                    Text("+ Add Text to Canvas", color = geminiCyan, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (ui.aiBusy) {
                                item {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                                        CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = geminiCyan)
                                        Text(
                                            text = ui.aiStatusMessage?.takeIf { it.isNotBlank() } ?: "Thinking...",
                                            color = geminiCyan.copy(alpha = pulseAlpha),
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }
                        }

                        // BOTTOM GEMINI PILL COMPOSER WITH AUTO-ATTACHED SELECTED IMAGE / LAYER!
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
                            // Show Manual Attachment OR Auto-Attached Selected Canvas Layer inside the Typing Box!
                            val shownThumb = manualAttachedBitmap?.takeIf { !it.isRecycled } ?: autoSelectedThumb?.takeIf { !it.isRecycled }
                            if (manualAttachedBitmap != null || activeAutoLayer != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF11141C))
                                        .border(1.dp, Color(0xFF26324A), RoundedCornerShape(12.dp))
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
                                                .background(Color(0xFF161E2E))
                                                .border(1.dp, Color(0xFF2E4774), RoundedCornerShape(8.dp))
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
                            } else if (ui.aiChatMessages.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        "✦ 4K Upscale",
                                        color = Color(0xFF93C5FD),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF131D2E))
                                            .clickable {
                                                AiStudioEngine.saveConfig(ctx, cfg)
                                                onRunDesignPrompt("upscale 4k", cfg, manualAttachedBitmap, autoSelectedImage != null)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                    Text(
                                        "▶ Animate",
                                        color = Color(0xFFC4B5FD),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF1D1836))
                                            .clickable {
                                                AiStudioEngine.saveConfig(ctx, cfg)
                                                onRunDesignPrompt("animate", cfg, null, false)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                    Text(
                                        "✂ Clean Poster BG",
                                        color = Color(0xFF6EE7B7),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF102420))
                                            .clickable { onDismiss(); onOpenExtractPosterBg() }
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier.size(32.dp).clip(CircleShape).clickable { imagePicker.launch("image/*") },
                                    contentAlignment = Alignment.Center
                                ) { Text("+", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Light) }

                                Box(
                                    modifier = Modifier.weight(1f).heightIn(min = 32.dp, max = 96.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (prompt.isEmpty()) {
                                        Text(
                                            text = if (autoSelectedImage != null) "Edit '${autoSelectedImage.name}'..." else "Ask LumaLab AI",
                                            color = Color(0xFF8E94A4),
                                            fontSize = 14.5.sp,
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

                                val canSend = !ui.aiBusy && (prompt.isNotBlank() || manualAttachedBitmap != null)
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
                                                val pText = prompt.trim().ifBlank { "Full editable akkuka" }
                                                val isFromSelectedLayer = manualAttachedBitmap == null && autoSelectedImage != null
                                                val imgToSend = manualAttachedBitmap ?: autoSelectedImage?.imagePath?.let { path ->
                                                    BitmapUtils.getCachedBitmap(path, 1280, allowSyncDecode = true)
                                                }
                                                prompt = ""
                                                manualAttachedBitmap = null
                                                onRunDesignPrompt(pText, cfg, imgToSend, isFromSelectedLayer)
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

    if (showBackConfirm) {
        BackConfirmAlertDialog(
            onDismissCancel = { showBackConfirm = false },
            onConfirmBack = {
                showBackConfirm = false
                onDismiss()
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
            BasicTextField(value = value, onValueChange = onValueChange, textStyle = TextStyle(color = Color.White, fontSize = 13.sp), cursorBrush = SolidColor(Color(0xFF7CB2FF)), modifier = Modifier.fillMaxWidth())
        }
    }
}
