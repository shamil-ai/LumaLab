package org.lumalab.app.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.lumalab.app.engine.AiActiveChip
import org.lumalab.app.engine.AiBillingMode
import org.lumalab.app.engine.AiConfig
import org.lumalab.app.engine.AiDeviceProfile
import org.lumalab.app.engine.AiKeyStore
import org.lumalab.app.engine.AiModelDescriptor
import org.lumalab.app.engine.AiModelDownloader
import org.lumalab.app.engine.AiProvider
import org.lumalab.app.engine.AiRouter
import org.lumalab.app.engine.AiStudioEngine
import org.lumalab.app.engine.CustomApiSlot

/**
 * Grouped per-model dropdown picker strictly separated by API Key billing tier (`Free` vs `Paid`).
 * - Zero in-app subscriptions & zero locked/greyed-out `(Paid Only)` rows.
 * - Shows every individual model grouped cleanly under its provider header.
 */
@Composable
fun AiModelPickerMenu(
    expanded: Boolean,
    ctx: Context,
    cfg: AiConfig,
    activeChip: AiActiveChip,
    deviceProfile: AiDeviceProfile,
    savedSlots: List<CustomApiSlot>,
    onDismiss: () -> Unit,
    onConfigUpdated: (AiConfig) -> Unit,
    onBillingModeChanged: (AiBillingMode) -> Unit,
    onOpenSettings: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF171921),
        modifier = Modifier
            .widthIn(min = 295.dp, max = 355.dp)
            .heightIn(max = 490.dp)
    ) {
        AiModelPickerHeaderControls(
            ctx = ctx,
            cfg = cfg,
            onConfigUpdated = onConfigUpdated,
            onBillingModeChanged = onBillingModeChanged
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .height(1.dp)
                .background(Color(0xFF3D3D3D))
        )
        AiGroupedModelsList(
            ctx = ctx,
            cfg = cfg,
            activeChip = activeChip,
            deviceProfile = deviceProfile,
            savedSlots = savedSlots,
            onConfigUpdated = onConfigUpdated,
            onDismiss = onDismiss
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .height(1.dp)
                .background(Color(0xFF3D3D3D))
        )
        DropdownMenuItem(
            text = {
                Text(
                    "⚙ API Keys (${cfg.billingMode.label}), Local Models & Settings",
                    color = Color(0xFFE5E5E5),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            onClick = {
                onDismiss()
                onOpenSettings()
            }
        )
    }
}

@Composable
private fun AiModelPickerHeaderControls(
    ctx: Context,
    cfg: AiConfig,
    onConfigUpdated: (AiConfig) -> Unit,
    onBillingModeChanged: (AiBillingMode) -> Unit
) {
    Column(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF12141B))
                .padding(3.dp),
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
                            onBillingModeChanged(mode)
                            val reloaded = AiStudioEngine.loadConfig(ctx).copy(
                                effortLevel = cfg.effortLevel,
                                pinnedHeadingFontKey = cfg.pinnedHeadingFontKey,
                                pinnedBodyFontKey = cfg.pinnedBodyFontKey
                            )
                            onConfigUpdated(reloaded)
                        }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label.uppercase(),
                        color = if (sel) Color.White else Color(0xFF9E9E9E),
                        fontSize = 11.5.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
        Text(
            text = if (cfg.billingMode == AiBillingMode.FREE) {
                "Free API Key & Local models only (100% free to use)"
            } else {
                "Paid API Key tier (Gemini Paid, OpenAI, Claude, Grok, DeepSeek)"
            },
            color = Color(0xFF9CA3AF),
            fontSize = 10.sp
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Effort:", color = Color(0xFF9E9E9E), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            listOf("Low", "Medium", "High").forEach { lvl ->
                val sel = cfg.effortLevel == lvl
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (sel) Color(0xFF262626) else Color(0xFF232734))
                        .border(1.dp, if (sel) Color.White else Color.Transparent, RoundedCornerShape(12.dp))
                        .clickable {
                            val next = cfg.copy(effortLevel = lvl)
                            AiStudioEngine.saveConfig(ctx, next)
                            onConfigUpdated(next)
                        }
                        .padding(vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(lvl, color = Color.White, fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun AiGroupedModelsList(
    ctx: Context,
    cfg: AiConfig,
    activeChip: AiActiveChip,
    deviceProfile: AiDeviceProfile,
    savedSlots: List<CustomApiSlot>,
    onConfigUpdated: (AiConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val grouped = AiRouter.groupedModelsForMode(cfg.billingMode, deviceProfile)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 310.dp)
            .verticalScroll(rememberScrollState())
    ) {
        grouped.forEach { (header, models) ->
            Text(
                text = header,
                color = Color(0xFF9CA3AF),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
            )
            models.forEach { desc ->
                AiModelPickerRow(
                    ctx = ctx,
                    cfg = cfg,
                    desc = desc,
                    activeChip = activeChip,
                    onSelect = { next ->
                        AiStudioEngine.saveConfig(ctx, next)
                        onConfigUpdated(next)
                        onDismiss()
                    }
                )
            }
        }
        val modeSlots = savedSlots.filter { AiRouter.isProviderAllowedInMode(it.provider, it.model, cfg.billingMode) }
        if (modeSlots.isNotEmpty()) {
            Text(
                text = "Saved Custom Slots",
                color = Color(0xFF9CA3AF),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
            )
            modeSlots.forEach { slot ->
                val isSel = cfg.provider == slot.provider && cfg.model == slot.model && cfg.apiKey == slot.apiKey
                DropdownMenuItem(
                    text = {
                        Text(
                            text = (if (isSel) "● " else "★ ") + "${slot.name} (${slot.model})",
                            color = Color(0xFFFDE047),
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    onClick = {
                        val next = cfg.copy(
                            provider = slot.provider,
                            apiKey = slot.apiKey,
                            model = slot.model,
                            customBaseUrl = slot.baseUrl,
                            autoFailover = false
                        )
                        AiStudioEngine.saveConfig(ctx, next)
                        onConfigUpdated(next)
                        onDismiss()
                    }
                )
            }
        }
    }
}

@Composable
private fun AiModelPickerRow(
    ctx: Context,
    cfg: AiConfig,
    desc: AiModelDescriptor,
    activeChip: AiActiveChip,
    onSelect: (AiConfig) -> Unit
) {
    val isImageChip = activeChip == AiActiveChip.GENERATE_IMAGE || activeChip == AiActiveChip.EDIT_IMAGE
    val isSelected = when {
        desc.provider == AiProvider.AUTO -> cfg.provider == AiProvider.AUTO
        desc.isImageOnly -> cfg.imageProvider == desc.provider && cfg.imageModel == desc.modelId
        else -> cfg.provider == desc.provider && cfg.model == desc.modelId
    }
    val isReady = when (desc.provider) {
        AiProvider.AUTO -> true
        AiProvider.LOCAL -> AiModelDownloader.downloadedFileFor(ctx, desc.modelId) != null
        AiProvider.POLLINATIONS -> true
        AiProvider.CUSTOM -> AiStudioEngine.loadConfigForProvider(ctx, AiProvider.CUSTOM, cfg.billingMode).customBaseUrl.isNotBlank()
        else -> AiKeyStore.loadProviderKey(ctx, desc.provider, cfg.billingMode).isNotBlank()
    }
    DropdownMenuItem(
        text = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = (if (isSelected) "● " else "") + desc.displayName + if (isReady && desc.provider != AiProvider.AUTO) " ✓" else "",
                    color = when {
                        isSelected -> Color.White
                        desc.provider == AiProvider.LOCAL && isReady -> Color(0xFF34D399)
                        isReady -> Color(0xFFE5E7EB)
                        else -> Color(0xFF9CA3AF)
                    },
                    fontSize = 11.8.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (isSelected) Color(0xFF262626) else Color(0xFF222632))
                        .border(0.5.dp, if (isSelected) Color.White else Color(0xFF3B4254), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(desc.capabilityBadge, color = Color(0xFFD1D5DB), fontSize = 9.sp)
                }
            }
        },
        onClick = {
            val next = if (desc.provider == AiProvider.AUTO) {
                AiStudioEngine.loadConfigForProvider(ctx, AiProvider.AUTO, cfg.billingMode).copy(
                    provider = AiProvider.AUTO,
                    model = "auto-chain",
                    imageProvider = AiProvider.AUTO,
                    imageModel = "",
                    effortLevel = cfg.effortLevel,
                    autoFailover = true,
                    pinnedHeadingFontKey = cfg.pinnedHeadingFontKey,
                    pinnedBodyFontKey = cfg.pinnedBodyFontKey
                )
            } else if (desc.isImageOnly) {
                val base = if (isImageChip) {
                    AiStudioEngine.loadConfigForProvider(ctx, desc.provider, cfg.billingMode).copy(model = desc.modelId)
                } else cfg
                base.copy(
                    imageProvider = desc.provider,
                    imageModel = desc.modelId,
                    autoFailover = false,
                    effortLevel = cfg.effortLevel,
                    pinnedHeadingFontKey = cfg.pinnedHeadingFontKey,
                    pinnedBodyFontKey = cfg.pinnedBodyFontKey
                )
            } else {
                val loaded = AiStudioEngine.loadConfigForProvider(ctx, desc.provider, cfg.billingMode)
                val targetModel = if (desc.provider == AiProvider.CUSTOM) {
                    loaded.model.ifBlank { desc.modelId }
                } else desc.modelId
                val keepImgValid = cfg.imageProvider != AiProvider.AUTO &&
                    AiRouter.isProviderAllowedInMode(cfg.imageProvider, cfg.imageModel, cfg.billingMode)
                loaded.copy(
                    model = targetModel,
                    autoFailover = false,
                    effortLevel = cfg.effortLevel,
                    imageProvider = if (keepImgValid) cfg.imageProvider else AiProvider.AUTO,
                    imageModel = if (keepImgValid) cfg.imageModel else "",
                    pinnedHeadingFontKey = cfg.pinnedHeadingFontKey,
                    pinnedBodyFontKey = cfg.pinnedBodyFontKey
                )
            }
            onSelect(next)
        }
    )
}
