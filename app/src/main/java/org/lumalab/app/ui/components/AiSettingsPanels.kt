package org.lumalab.app.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import org.lumalab.app.engine.AcceptanceCheckReport
import org.lumalab.app.engine.AiAcceptanceValidator
import org.lumalab.app.engine.AiBillingMode
import org.lumalab.app.engine.AiConfig
import org.lumalab.app.engine.AiDeviceProfile
import org.lumalab.app.engine.AiDeviceProfiler
import org.lumalab.app.engine.AiDownloadService
import org.lumalab.app.engine.AiHealthCheckItem
import org.lumalab.app.engine.AiKeyStore
import org.lumalab.app.engine.AiLocalBenchmark
import org.lumalab.app.engine.AiModelDownloader
import org.lumalab.app.engine.AiProvider
import org.lumalab.app.engine.AiRouter
import org.lumalab.app.engine.AiStudioEngine
import org.lumalab.app.engine.BenchmarkReport
import org.lumalab.app.engine.BgRemoveProvider
import org.lumalab.app.engine.CustomApiSlot
import org.lumalab.app.engine.FallbackStep
import org.lumalab.app.engine.FontClassifier
import org.lumalab.app.engine.GeminiApiClient
import org.lumalab.app.engine.GeminiConnectionReport
import org.lumalab.app.engine.LocalAiManager
import org.lumalab.app.engine.ModelDownloadProgress
import org.lumalab.app.engine.ModelDownloadState
import org.lumalab.app.model.FontEntry

private val BgSurface = Color(0xFF1C1C1C)
private val BorderSubtle = Color(0xFF3D3D3D)
private val MutedText = Color(0xFF9E9E9E)
private val AccentBg = Color(0xFF262626)

@Composable
fun AiSettingsPanel(
    ctx: Context,
    cfg: AiConfig,
    settingsTab: Int,
    keyVaultTab: AiBillingMode,
    deviceProfile: AiDeviceProfile?,
    savedSlots: List<CustomApiSlot>,
    fallbackChain: List<FallbackStep>,
    onDemandDownloads: Map<String, ModelDownloadProgress>,
    modelsRevision: Int,
    allFonts: List<FontEntry>,
    onSelectTab: (Int) -> Unit,
    onChangeVaultTab: (AiBillingMode) -> Unit,
    onUpdateConfig: (AiConfig) -> Unit,
    onUpdateSlots: (List<CustomApiSlot>) -> Unit,
    onUpdateFallbackChain: (List<FallbackStep>) -> Unit,
    onTriggerDownload: (String, Boolean) -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            listOf("Cloud APIs", "Local AI", "BG API", "More Settings (${fallbackChain.size})").forEachIndexed { idx, title ->
                val active = settingsTab == idx
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (active) AccentBg else BgSurface)
                        .border(1.dp, if (active) Color(0xFFE5E5E5) else BorderSubtle, RoundedCornerShape(18.dp))
                        .clickable { onSelectTab(idx) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(title, color = Color.White, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AiDiagnosticsCard(ctx = ctx)
            when (settingsTab) {
                0 -> AiCloudVaultSettings(
                    ctx = ctx,
                    cfg = cfg,
                    keyVaultTab = keyVaultTab,
                    deviceProfile = deviceProfile,
                    savedSlots = savedSlots,
                    onChangeVaultTab = onChangeVaultTab,
                    onUpdateConfig = onUpdateConfig,
                    onUpdateSlots = onUpdateSlots,
                    onOpenUrl = onOpenUrl
                )
                1 -> AiLocalModelsSettings(
                    ctx = ctx,
                    cfg = cfg,
                    deviceProfile = deviceProfile,
                    onDemandDownloads = onDemandDownloads,
                    modelsRevision = modelsRevision,
                    allFonts = allFonts,
                    onUpdateConfig = onUpdateConfig,
                    onTriggerDownload = onTriggerDownload
                )
                2 -> AiBgApiSettings(
                    ctx = ctx,
                    cfg = cfg,
                    onUpdateConfig = onUpdateConfig,
                    onOpenUrl = onOpenUrl
                )
                else -> AiFallbackChainSettings(
                    ctx = ctx,
                    cfg = cfg,
                    savedSlots = savedSlots,
                    fallbackChain = fallbackChain,
                    onUpdateConfig = onUpdateConfig,
                    onUpdateFallbackChain = onUpdateFallbackChain
                )
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun AiDiagnosticsCard(ctx: Context) {
    val scope = rememberCoroutineScope()
    var diagRunning by remember { mutableStateOf(false) }
    var diagResults by remember { mutableStateOf<List<AiHealthCheckItem>>(emptyList()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(BgSurface)
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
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
                Text("Check Local, Offline OCR/CV & Online APIs live", color = MutedText, fontSize = 10.5.sp)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (diagRunning) Color(0xFF334155) else AccentBg)
                    .border(1.dp, Color(0xFF525252), RoundedCornerShape(16.dp))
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

@Composable
private fun AiCloudVaultSettings(
    ctx: Context,
    cfg: AiConfig,
    keyVaultTab: AiBillingMode,
    deviceProfile: AiDeviceProfile?,
    savedSlots: List<CustomApiSlot>,
    onChangeVaultTab: (AiBillingMode) -> Unit,
    onUpdateConfig: (AiConfig) -> Unit,
    onUpdateSlots: (List<CustomApiSlot>) -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var slotName by remember { mutableStateOf("") }
    var geminiTesting by remember { mutableStateOf(false) }
    var geminiReport by remember { mutableStateOf<GeminiConnectionReport?>(null) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF12141B))
            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(AiBillingMode.FREE to "Free API Keys", AiBillingMode.PAID to "Paid API Keys").forEach { (tabMode, label) ->
            val sel = keyVaultTab == tabMode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (sel) AccentBg else Color.Transparent)
                    .border(1.dp, if (sel) Color.White else Color.Transparent, RoundedCornerShape(9.dp))
                    .clickable {
                        onChangeVaultTab(tabMode)
                        AiRouter.saveBillingMode(ctx, tabMode)
                        val reloaded = AiStudioEngine.loadConfig(ctx).copy(
                            effortLevel = cfg.effortLevel,
                            pinnedHeadingFontKey = cfg.pinnedHeadingFontKey,
                            pinnedBodyFontKey = cfg.pinnedBodyFontKey
                        )
                        onUpdateConfig(reloaded)
                    }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (sel) Color.White else MutedText, fontSize = 12.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }

    val profVault = deviceProfile ?: AiDeviceProfiler.probe(ctx)
    val vaultProviders = if (keyVaultTab == AiBillingMode.FREE) {
        listOf(AiProvider.GEMINI, AiProvider.GROQ, AiProvider.OPENROUTER, AiProvider.MISTRAL, AiProvider.HUGGINGFACE, AiProvider.POLLINATIONS, AiProvider.TOGETHER)
    } else {
        listOf(AiProvider.GEMINI, AiProvider.OPENAI, AiProvider.CLAUDE, AiProvider.XAI, AiProvider.DEEPSEEK, AiProvider.OPENROUTER, AiProvider.TOGETHER, AiProvider.CUSTOM)
    }
    val activeVaultProv = if (cfg.provider in vaultProviders) cfg.provider else vaultProviders.first()

    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        vaultProviders.forEach { prov ->
            val sel = activeVaultProv == prov
            val hasKey = AiKeyStore.loadProviderKey(ctx, prov, keyVaultTab).isNotBlank()
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (sel) AccentBg else BgSurface)
                    .border(1.dp, if (sel) Color.White else BorderSubtle, RoundedCornerShape(12.dp))
                    .clickable {
                        val loaded = AiStudioEngine.loadConfigForProvider(ctx, prov, keyVaultTab).copy(
                            effortLevel = cfg.effortLevel,
                            pinnedHeadingFontKey = cfg.pinnedHeadingFontKey,
                            pinnedBodyFontKey = cfg.pinnedBodyFontKey
                        )
                        AiStudioEngine.saveConfig(ctx, loaded)
                        onUpdateConfig(loaded)
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(prov.displayName + if (hasKey) " ✓" else "", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (keyVaultTab == AiBillingMode.FREE && prov == AiProvider.POLLINATIONS) "ZERO-KEY / OPT"
                    else if (keyVaultTab == AiBillingMode.PAID) "PAID VAULT"
                    else prov.badge,
                    color = if (sel) Color(0xFFE5E5E5) else MutedText,
                    fontSize = 9.5.sp
                )
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BgSurface)
            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
            .clickable { onOpenUrl(activeVaultProv.apiKeyUrl) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Get ${activeVaultProv.displayName} (${keyVaultTab.label}) Key", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            Text(activeVaultProv.apiKeyUrl, color = MutedText, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(AccentBg).border(1.dp, Color(0xFF737373), RoundedCornerShape(16.dp)).padding(horizontal = 10.dp, vertical = 5.dp)) {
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
                    .background(if (active) Color.White else BgSurface)
                    .border(1.dp, if (active) Color.White else BorderSubtle, RoundedCornerShape(16.dp))
                    .clickable {
                        val desc = AiRouter.modelRegistry.firstOrNull { it.provider == activeVaultProv && it.modelId == m }
                        val next = if (desc?.isImageOnly == true) {
                            cfg.copy(provider = activeVaultProv, imageProvider = activeVaultProv, imageModel = m, autoFailover = false)
                        } else {
                            cfg.copy(provider = activeVaultProv, model = m, autoFailover = false)
                        }
                        AiStudioEngine.saveConfig(ctx, next)
                        onUpdateConfig(next)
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
                        .background(if (active) Color.White else BgSurface)
                        .border(1.dp, if (active) Color.White else BorderSubtle, RoundedCornerShape(12.dp))
                        .clickable {
                            val next = cfg.copy(imageProvider = desc.provider, imageModel = desc.modelId)
                            AiStudioEngine.saveConfig(ctx, next)
                            onUpdateConfig(next)
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) { Text(desc.displayName, color = if (active) Color.Black else Color.White, fontSize = 10.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal) }
            }
        }
    }

    val keyVal = if (cfg.provider == activeVaultProv) cfg.apiKey else AiKeyStore.loadProviderKey(ctx, activeVaultProv, keyVaultTab)
    GeminiDarkField(
        label = "${activeVaultProv.displayName} (${keyVaultTab.label} Key)",
        value = keyVal,
        placeholder = if (activeVaultProv == AiProvider.POLLINATIONS && keyVaultTab == AiBillingMode.FREE) "Optional Pollinations Free key..." else "Paste ${keyVaultTab.label} API key..."
    ) { onUpdateConfig(cfg.copy(provider = activeVaultProv, billingMode = keyVaultTab, apiKey = it)) }

    GeminiDarkField(
        label = "Custom Model ID (Override)",
        value = cfg.model,
        placeholder = catalogModelsForProv.firstOrNull() ?: activeVaultProv.defaultModel
    ) { onUpdateConfig(cfg.copy(provider = activeVaultProv, model = it)) }

    if (activeVaultProv == AiProvider.CUSTOM || (keyVaultTab == AiBillingMode.PAID && activeVaultProv == AiProvider.POLLINATIONS)) {
        GeminiDarkField("Custom Endpoint URL", cfg.customBaseUrl, "https://api.openai.com/v1/chat/completions") {
            onUpdateConfig(cfg.copy(customBaseUrl = it))
        }
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(AccentBg)
                .border(1.dp, Color(0xFF737373), RoundedCornerShape(12.dp))
                .clickable {
                    val toSave = cfg.copy(provider = activeVaultProv, billingMode = keyVaultTab)
                    AiStudioEngine.saveConfig(ctx, toSave)
                    onUpdateConfig(toSave)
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
                Text(if (geminiTesting) "Testing..." else "Test Connection & Models", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    geminiReport?.let { rep ->
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF1A1A1A))
                .border(1.dp, if (rep.ok) Color(0xFF737373) else Color(0xFF7F1D1D), RoundedCornerShape(10.dp)).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(rep.summary, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            rep.checks.forEach { (label, ok) ->
                Text((if (ok) "✓ " else "• ") + label, color = if (ok) Color(0xFF86EFAC) else MutedText, fontSize = 10.5.sp)
            }
        }
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        Box(modifier = Modifier.weight(1f)) { GeminiDarkField("Save Extra Slot", slotName, "e.g. ${activeVaultProv.displayName} Slot") { slotName = it } }
        Box(
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(AccentBg).border(1.dp, Color(0xFF737373), RoundedCornerShape(10.dp))
                .clickable {
                    if (cfg.apiKey.isBlank()) Toast.makeText(ctx, "Paste API Key first", Toast.LENGTH_SHORT).show()
                    else {
                        val s = CustomApiSlot(
                            name = slotName.ifBlank { "${activeVaultProv.displayName} #${savedSlots.size + 1}" },
                            provider = activeVaultProv,
                            apiKey = cfg.apiKey.trim(),
                            model = cfg.model.ifBlank { activeVaultProv.defaultModel },
                            baseUrl = cfg.customBaseUrl.ifBlank { activeVaultProv.defaultBaseUrl }
                        )
                        onUpdateSlots(AiStudioEngine.saveSlot(ctx, s))
                        slotName = ""
                        Toast.makeText(ctx, "Saved Slot: ${s.name}", Toast.LENGTH_SHORT).show()
                    }
                }
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) { Text("+ Slot", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun AiLocalModelsSettings(
    ctx: Context,
    cfg: AiConfig,
    deviceProfile: AiDeviceProfile?,
    onDemandDownloads: Map<String, ModelDownloadProgress>,
    modelsRevision: Int,
    allFonts: List<FontEntry>,
    onUpdateConfig: (AiConfig) -> Unit,
    onTriggerDownload: (String, Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    var localRefreshKey by remember { mutableIntStateOf(0) }
    var customLocalName by remember { mutableStateOf("") }
    var customLocalUrl by remember { mutableStateOf("") }
    var benchmarkRunning by remember { mutableStateOf(false) }
    var benchmarkProgressText by remember { mutableStateOf("") }
    var benchmarkReport by remember { mutableStateOf<BenchmarkReport?>(null) }
    var acceptanceRunning by remember { mutableStateOf(false) }
    var acceptanceReport by remember { mutableStateOf<AcceptanceCheckReport?>(null) }

    val hw = deviceProfile ?: AiDeviceProfiler.probe(ctx)
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF151821)).border(1.dp, BorderSubtle, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(hw.tierDisplayBadge, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        Text(hw.localRamTier.summary, color = Color(0xFF9CA3AF), fontSize = 11.sp, lineHeight = 15.sp)
        Text("Free RAM: ${hw.availRamMb} MB • Free Storage: ${hw.freeStorageMb} MB • SoC: ${hw.socModel}", color = MutedText, fontSize = 10.sp)
    }

    Text("On-Demand Local Weights (filesDir/ai_models • Background Service)", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    @Suppress("UNUSED_EXPRESSION")
    localRefreshKey
    @Suppress("UNUSED_EXPRESSION")
    modelsRevision
    AiModelDownloader.availableForProfile(hw).forEach { m ->
        val isDone = AiModelDownloader.isDownloaded(ctx, m)
        val dlState = onDemandDownloads[m.id]
        val isActiveDl = dlState != null && (dlState.state == ModelDownloadState.DOWNLOADING || dlState.state == ModelDownloadState.VERIFYING)
        val isPaused = dlState != null && dlState.state == ModelDownloadState.PAUSED
        val isError = dlState != null && dlState.state == ModelDownloadState.ERROR
        val isSelected = cfg.provider == AiProvider.LOCAL && cfg.model == m.id
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(if (isSelected) Color(0xFF222222) else BgSurface)
                .border(1.dp, if (isSelected) Color.White else BorderSubtle, RoundedCornerShape(12.dp))
                .clickable {
                    val next = cfg.copy(provider = AiProvider.LOCAL, model = m.id, autoFailover = false)
                    AiStudioEngine.saveConfig(ctx, next)
                    onUpdateConfig(next)
                }
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(m.name + if (m.isExperimental) " [Experimental]" else "", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                            else -> MutedText
                        },
                        fontSize = 10.5.sp
                    )
                    Text(m.licenseNote, color = Color(0xFF6B7280), fontSize = 9.5.sp)
                }
                when {
                    isActiveDl && dlState != null -> Text("${(dlState.progress * 100f).toInt().coerceIn(0, 100)}%", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    isDone -> Text("Delete", color = Color(0xFFF87171), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { AiModelDownloader.deleteModel(ctx, m); localRefreshKey++ }.padding(4.dp))
                    !isPaused && !isError -> Box(
                        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(AccentBg).border(1.dp, Color(0xFF525252), RoundedCornerShape(14.dp))
                            .clickable { onTriggerDownload(m.id, false) }.padding(horizontal = 11.dp, vertical = 6.dp)
                    ) { Text("↓ Download", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                }
            }
            if (dlState != null && !isDone) {
                LinearProgressIndicator(
                    progress = { dlState.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = if (isPaused) Color(0xFF9CA3AF) else if (isError) Color(0xFFEF4444) else Color.White,
                    trackColor = AccentBg
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isActiveDl) {
                        Box(modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(AccentBg).border(1.dp, Color(0xFF525252), RoundedCornerShape(10.dp)).clickable { AiDownloadService.pauseDownload(ctx, m.id) }.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                            Text("⏸ Pause", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Box(modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(AccentBg).border(1.dp, Color.White, RoundedCornerShape(10.dp)).clickable { onTriggerDownload(m.id, true) }.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                            Text(if (isError) "▶ Retry" else "▶ Resume", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Box(modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1A1A1A)).border(1.dp, Color(0xFF525252), RoundedCornerShape(10.dp)).clickable { AiDownloadService.stopDownload(ctx, m.id); localRefreshKey++ }.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                        Text("✕ Stop", color = Color(0xFFE5E5E5), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF141720)).border(1.dp, BorderSubtle, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("AI Verification & Diagnostics", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(AccentBg).border(1.dp, Color(0xFF404040), RoundedCornerShape(10.dp))
                    .clickable(enabled = !benchmarkRunning) {
                        benchmarkRunning = true; benchmarkReport = null
                        scope.launch {
                            benchmarkReport = AiLocalBenchmark.run20CommandBenchmark(ctx, allFonts) { done, tot -> benchmarkProgressText = "$done/$tot" }
                            benchmarkRunning = false
                        }
                    }.padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) { Text(if (benchmarkRunning) "Running $benchmarkProgressText..." else "Run 20-Cmd Benchmark", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
            Box(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(AccentBg).border(1.dp, Color(0xFF404040), RoundedCornerShape(10.dp))
                    .clickable(enabled = !acceptanceRunning) {
                        acceptanceRunning = true; acceptanceReport = null
                        scope.launch {
                            acceptanceReport = AiAcceptanceValidator.runAcceptanceCheck(ctx, allFonts)
                            acceptanceRunning = false
                        }
                    }.padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) { Text(if (acceptanceRunning) "Verifying..." else "Acceptance Test", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
        }
        benchmarkReport?.let { br ->
            Text("${br.passedCount}/${br.totalCount} • ${br.summary}", color = if (br.ranRealModel) Color(0xFF86EFAC) else Color(0xFFFDE047), fontSize = 10.5.sp)
        }
        acceptanceReport?.let { ar ->
            Text(ar.summary, color = if (ar.allPassed) Color(0xFF86EFAC) else Color(0xFFFCA5A5), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            ar.checks.forEach { (lbl, ok) -> Text((if (ok) "✓ " else "✕ ") + lbl, color = if (ok) Color(0xFF86EFAC) else Color(0xFFFCA5A5), fontSize = 10.sp) }
        }
    }

    GeminiDarkField("Custom GGUF Model Name", customLocalName, "e.g. Gemma 4 Custom") { customLocalName = it }
    GeminiDarkField("Direct GGUF URL", customLocalUrl, "https://huggingface.co/.../model.gguf") { customLocalUrl = it }
    Box(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AccentBg)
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

@Composable
private fun AiBgApiSettings(
    ctx: Context,
    cfg: AiConfig,
    onUpdateConfig: (AiConfig) -> Unit,
    onOpenUrl: (String) -> Unit
) {
    Text("Cloud BG Remove APIs (On-device AI works automatically too)", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        BgRemoveProvider.entries.forEach { bp ->
            val sel = cfg.bgProvider == bp
            Column(
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
                    .background(if (sel) Color(0xFF0D9488) else BgSurface)
                    .border(1.dp, if (sel) Color(0xFF2DD4BF) else BorderSubtle, RoundedCornerShape(12.dp))
                    .clickable { onUpdateConfig(cfg.copy(bgProvider = bp)) }.padding(horizontal = 11.dp, vertical = 7.dp)
            ) {
                Text(bp.displayName, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(bp.badge, color = Color(0xFF99F6E4), fontSize = 9.5.sp)
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF0C2224))
            .border(1.dp, Color(0xFF134E4A), RoundedCornerShape(12.dp))
            .clickable { onOpenUrl(cfg.bgProvider.apiKeyUrl) }.padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Get ${cfg.bgProvider.displayName} API Key", color = Color(0xFF5EEAD4), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        Text("Get API ↗", color = Color(0xFF2DD4BF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    GeminiDarkField("${cfg.bgProvider.displayName} Key", cfg.bgApiKey, "Paste BG Remove API key...") {
        onUpdateConfig(cfg.copy(bgApiKey = it))
    }
    if (cfg.bgProvider == BgRemoveProvider.CUSTOM_BG) {
        GeminiDarkField("Custom BG Endpoint URL", cfg.bgCustomUrl, "https://your-api/remove-bg") {
            onUpdateConfig(cfg.copy(bgCustomUrl = it))
        }
    }
    Box(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF0D9488))
            .clickable {
                AiStudioEngine.saveConfig(ctx, cfg)
                Toast.makeText(ctx, "Saved BG Remove Key!", Toast.LENGTH_SHORT).show()
            }.padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) { Text("Save BG Remove Key", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun AiFallbackChainSettings(
    ctx: Context,
    cfg: AiConfig,
    savedSlots: List<CustomApiSlot>,
    fallbackChain: List<FallbackStep>,
    onUpdateConfig: (AiConfig) -> Unit,
    onUpdateFallbackChain: (List<FallbackStep>) -> Unit
) {
    var showAddChainMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(BgSurface)
            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Auto Chain Fallback Order", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text("Used when Auto Chain is selected in the model picker", color = MutedText, fontSize = 11.sp)
        }
        Switch(
            checked = cfg.autoFailover,
            onCheckedChange = {
                val next = cfg.copy(autoFailover = it)
                AiStudioEngine.saveConfig(ctx, next)
                onUpdateConfig(next)
            },
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AccentBg)
        )
    }

    Box {
        Box(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF059669))
                .clickable { showAddChainMenu = true }.padding(vertical = 11.dp),
            contentAlignment = Alignment.Center
        ) { Text("+ Add AI Step to Auto Chain", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold) }
        DropdownMenu(expanded = showAddChainMenu, onDismissRequest = { showAddChainMenu = false }, containerColor = Color(0xFF171921), modifier = Modifier.widthIn(min = 240.dp, max = 310.dp)) {
            LocalAiManager.allModels(ctx).forEach { loc ->
                DropdownMenuItem(text = { Text("📱 Local: ${loc.name}", color = Color(0xFF34D399), fontSize = 12.sp) }, onClick = {
                    onUpdateFallbackChain(AiStudioEngine.saveFallbackChain(ctx, fallbackChain + FallbackStep(label = "Local: ${loc.name}", provider = AiProvider.LOCAL, model = loc.id)))
                    showAddChainMenu = false
                })
            }
            savedSlots.forEach { slot ->
                DropdownMenuItem(text = { Text("★ Slot: ${slot.name} (${slot.provider.displayName})", color = Color(0xFFFDE047), fontSize = 12.sp) }, onClick = {
                    onUpdateFallbackChain(AiStudioEngine.saveFallbackChain(ctx, fallbackChain + FallbackStep(label = slot.name, provider = slot.provider, model = slot.model, apiKey = slot.apiKey, baseUrl = slot.baseUrl)))
                    showAddChainMenu = false
                })
            }
            AiProvider.entries.filter { it != AiProvider.AUTO && it != AiProvider.LOCAL }.forEach { prov ->
                DropdownMenuItem(text = { Text("☁ ${prov.displayName} (${prov.badge})", color = Color.White, fontSize = 12.sp) }, onClick = {
                    val pc = AiStudioEngine.loadConfigForProvider(ctx, prov)
                    onUpdateFallbackChain(AiStudioEngine.saveFallbackChain(ctx, fallbackChain + FallbackStep(label = prov.displayName, provider = prov, model = pc.model, apiKey = pc.apiKey, baseUrl = pc.customBaseUrl.ifBlank { prov.defaultBaseUrl })))
                    showAddChainMenu = false
                })
            }
        }
    }

    fallbackChain.forEachIndexed { idx, step ->
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(BgSurface)
                .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(modifier = Modifier.clip(CircleShape).background(if (step.provider == AiProvider.LOCAL) Color(0xFF065F46) else AccentBg).padding(horizontal = 8.dp, vertical = 3.dp), contentAlignment = Alignment.Center) {
                Text("${idx + 1}", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(step.label, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${step.provider.displayName} • ${step.model}", color = MutedText, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (idx > 0) Text("↑", color = Color(0xFFE5E5E5), fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                val m = fallbackChain.toMutableList(); val t = m[idx - 1]; m[idx - 1] = m[idx]; m[idx] = t
                onUpdateFallbackChain(AiStudioEngine.saveFallbackChain(ctx, m))
            }.padding(horizontal = 5.dp, vertical = 2.dp))
            if (idx < fallbackChain.lastIndex) Text("↓", color = Color(0xFFE5E5E5), fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                val m = fallbackChain.toMutableList(); val t = m[idx + 1]; m[idx + 1] = m[idx]; m[idx] = t
                onUpdateFallbackChain(AiStudioEngine.saveFallbackChain(ctx, m))
            }.padding(horizontal = 5.dp, vertical = 2.dp))
            Text("✕", color = Color(0xFFF87171), fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                onUpdateFallbackChain(AiStudioEngine.saveFallbackChain(ctx, fallbackChain.filterNot { it.id == step.id }))
            }.padding(horizontal = 5.dp, vertical = 2.dp))
        }
    }
}

@Composable
fun AiFontPickerDialog(
    allInstalledFonts: List<FontEntry>,
    pinnedHeadingFontKey: String?,
    pinnedBodyFontKey: String?,
    onResetAuto: () -> Unit,
    onSelectFont: (isHeading: Boolean, key: String) -> Unit,
    onDismiss: () -> Unit
) {
    var fontQuery by remember { mutableStateOf("") }
    var fontScriptTab by remember { mutableStateOf("All") }
    var assignTarget by remember { mutableIntStateOf(0) }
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

    Dialog(onDismissRequest = onDismiss) {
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
                Text("Reset Auto", color = Color(0xFFD1D5DB), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onResetAuto(); onDismiss() }.padding(4.dp))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "Heading Font", 1 to "Body Font").forEach { (idx, lbl) ->
                    val sel = assignTarget == idx
                    Box(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                            .background(if (sel) AccentBg else Color(0xFF1A1A1A))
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
                            .background(if (sel) Color.White else AccentBg)
                            .clickable { fontScriptTab = tab }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(filteredFonts, key = { it.key }) { entry ->
                    val isPinned = (assignTarget == 0 && pinnedHeadingFontKey == entry.key) ||
                        (assignTarget == 1 && pinnedBodyFontKey == entry.key)
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(if (isPinned) AccentBg else Color(0xFF1A1A1A))
                            .border(1.dp, if (isPinned) Color.White else AccentBg, RoundedCornerShape(8.dp))
                            .clickable { onSelectFont(assignTarget == 0, entry.key); onDismiss() }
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

@Composable
fun GeminiDarkField(label: String, value: String, placeholder: String, onValueChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Color(0xFF94A3B8), fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp).clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF13151B)).border(1.dp, Color(0xFF282C38), RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) Text(placeholder, color = Color(0xFF4B5563), fontSize = 12.5.sp)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
