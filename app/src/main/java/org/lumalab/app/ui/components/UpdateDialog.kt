package org.lumalab.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import org.lumalab.app.engine.ApkDownloadProgress
import org.lumalab.app.engine.GitHubAutoUpdater
import org.lumalab.app.engine.GitHubReleaseUpdate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface UpdateDialogMode {
    data object Prompt : UpdateDialogMode
    data class Downloading(val progress: ApkDownloadProgress) : UpdateDialogMode
    data class Error(val message: String) : UpdateDialogMode
    data object NeedsInstallPermission : UpdateDialogMode
}

enum class UpdateChangelogLanguage(val label: String, val code: String) {
    ALL("All", "all"),
    ML("മലയാളം", "ml"),
    EN("English", "en"),
    AR("العربية", "ar"),
    HI("हिन्दी", "hi")
}

@Composable
fun UpdateDialog(
    update: GitHubReleaseUpdate,
    mode: UpdateDialogMode,
    onUpdateNow: () -> Unit,
    onLater: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenInstallPermissionSettings: () -> Unit
) {
    val displayDownloadBytes = if (update.isDeltaPatch && update.patchSizeBytes > 0L) {
        update.patchSizeBytes
    } else {
        update.assetSizeBytes
    }
    val sizeMb = if (displayDownloadBytes > 0L) {
        String.format(Locale.US, "%.1f MB", displayDownloadBytes / (1024f * 1024f))
    } else {
        "APK"
    }
    val savedPct = if (update.isDeltaPatch && update.patchSizeBytes > 0L && update.assetSizeBytes > update.patchSizeBytes) {
        (((update.assetSizeBytes - update.patchSizeBytes).toDouble() / update.assetSizeBytes.toDouble()) * 100.0)
            .toInt()
            .coerceIn(1, 99)
    } else 0
    val dateStr = if (update.updatedAtEpochMs > 0L) {
        SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.US).format(Date(update.updatedAtEpochMs))
    } else {
        update.updatedAtIso
    }

    val parsedNotes = remember(update.releaseNotes) {
        GitHubAutoUpdater.parseMultilingualReleaseNotes(update.releaseNotes)
    }
    var selectedLang by remember(update.releaseId, update.updatedAtIso) {
        mutableStateOf(UpdateChangelogLanguage.ALL)
    }

    AlertDialog(
        onDismissRequest = {
            when (mode) {
                UpdateDialogMode.Prompt, is UpdateDialogMode.Error -> onLater()
                UpdateDialogMode.NeedsInstallPermission -> onLater()
                is UpdateDialogMode.Downloading -> Unit
            }
        },
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        containerColor = Color(0xFF16181F),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFD6DAE2),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "New Update Available",
                    color = Color.White,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF262626))
                            .border(1.dp, Color(0xFF737373), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = update.tagName,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF222630))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = sizeMb,
                            color = Color(0xFFCBD5E1),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (update.isDeltaPatch && savedPct > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF14532D).copy(alpha = 0.55f))
                                .border(1.dp, Color(0xFF22C55E), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Smart Patch · saves $savedPct%",
                                color = Color(0xFF86EFAC),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        },
        text = {
            when (mode) {
                UpdateDialogMode.Prompt -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (update.releaseTitle.isNotBlank() && update.releaseTitle != update.tagName) {
                            Text(
                                text = update.releaseTitle,
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (dateStr.isNotBlank()) {
                            Text(
                                text = "Released: $dateStr",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp
                            )
                        }
                        val dlBadgeText = if (update.isDeltaPatch && update.patchSizeBytes > 0L) {
                            "Smart Update: $sizeMb ($savedPct% data saved)"
                        } else {
                            "Full Update: $sizeMb"
                        }
                        Text(
                            text = dlBadgeText,
                            color = if (update.isDeltaPatch) Color(0xFF86EFAC) else Color(0xFFCBD5E1),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )

                        // Language selector pills (All | മലയാളം | English | العربية | हिन्दी)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UpdateChangelogLanguage.entries.forEach { lang ->
                                val active = selectedLang == lang
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) Color(0xFF262626) else Color(0xFF1A1A1A))
                                        .border(
                                            1.dp,
                                            if (active) Color(0xFF737373) else Color(0xFF333333),
                                            RoundedCornerShape(6.dp)
                                        )
                                        .clickable { selectedLang = lang }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = lang.label,
                                        color = if (active) Color.White else Color(0xFFCBD5E1),
                                        fontSize = 10.5.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 60.dp, max = 215.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF0E1015))
                                .border(1.dp, Color(0xFF282D3B), RoundedCornerShape(8.dp))
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            if (!parsedNotes.hasStructuredLanguages) {
                                val fallback = parsedNotes.rawFallback.ifBlank {
                                    "A newer build of LumaLab is ready with stability improvements and new tools."
                                }
                                Text(
                                    text = fallback,
                                    color = Color(0xFFD6DAE2),
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (selectedLang == UpdateChangelogLanguage.ALL || selectedLang == UpdateChangelogLanguage.ML) {
                                        if (parsedNotes.ml.isNotBlank()) {
                                            LanguageNotesBlock("മലയാളം", parsedNotes.ml, isRtl = false)
                                        }
                                    }
                                    if (selectedLang == UpdateChangelogLanguage.ALL || selectedLang == UpdateChangelogLanguage.EN) {
                                        if (parsedNotes.en.isNotBlank()) {
                                            LanguageNotesBlock("English", parsedNotes.en, isRtl = false)
                                        }
                                    }
                                    if (selectedLang == UpdateChangelogLanguage.ALL || selectedLang == UpdateChangelogLanguage.AR) {
                                        if (parsedNotes.ar.isNotBlank()) {
                                            LanguageNotesBlock("العربية", parsedNotes.ar, isRtl = true)
                                        }
                                    }
                                    if (selectedLang == UpdateChangelogLanguage.ALL || selectedLang == UpdateChangelogLanguage.HI) {
                                        if (parsedNotes.hi.isNotBlank()) {
                                            LanguageNotesBlock("हिन्दी", parsedNotes.hi, isRtl = false)
                                        }
                                    }
                                }
                            }
                        }

                        DeveloperUpdateContactCard(selectedLang = selectedLang)
                    }
                }

                is UpdateDialogMode.Downloading -> {
                    val p = mode.progress
                    val pct = (p.fraction * 100f).toInt().coerceIn(0, 100)
                    val isApplyingPatch = p.statusText.contains("patch", ignoreCase = true) && p.statusText.contains("Applying", ignoreCase = true)
                    val isVerifying = p.statusText.contains("Verifying", ignoreCase = true)
                    val dlMb = String.format(Locale.US, "%.1f", p.downloadedBytes / (1024f * 1024f))
                    val totMb = if (p.totalBytes > 0L) {
                        String.format(Locale.US, "%.1f MB", p.totalBytes / (1024f * 1024f))
                    } else sizeMb

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = p.statusText.ifBlank { "Downloading ${update.assetName}..." },
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        LinearProgressIndicator(
                            progress = { if (p.totalBytes > 0L) p.fraction else 0f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = Color(0xFFE5E5E5),
                            trackColor = Color(0xFF262626)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = when {
                                    isVerifying -> "Checking SHA-256 checksum..."
                                    isApplyingPatch -> "Reconstructing APK locally..."
                                    else -> "$dlMb MB / $totMb"
                                },
                                color = Color(0xFF94A3B8),
                                fontSize = 11.5.sp
                            )
                            Text(
                                text = if (p.totalBytes > 0L) "$pct%" else "...",
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                is UpdateDialogMode.Error -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Update download could not complete.",
                            color = Color(0xFFF87171),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = mode.message,
                            color = Color(0xFFD6DAE2),
                            fontSize = 11.5.sp
                        )
                        DeveloperUpdateContactCard(selectedLang = selectedLang)
                    }
                }

                UpdateDialogMode.NeedsInstallPermission -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Permission Required",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "To install the update, please allow LumaLab to install unknown apps in Android Settings. The installer will open automatically when you return.",
                            color = Color(0xFFD6DAE2),
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (mode) {
                UpdateDialogMode.Prompt -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF262626))
                            .border(1.dp, Color(0xFF737373), RoundedCornerShape(8.dp))
                            .clickable(onClick = onUpdateNow)
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = "Update Now ($sizeMb)",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                is UpdateDialogMode.Downloading -> Unit
                is UpdateDialogMode.Error -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF262626))
                            .border(1.dp, Color(0xFF737373), RoundedCornerShape(8.dp))
                            .clickable(onClick = onUpdateNow)
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = "Retry",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                UpdateDialogMode.NeedsInstallPermission -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF262626))
                            .border(1.dp, Color(0xFF737373), RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenInstallPermissionSettings)
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = "Open Settings",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        dismissButton = {
            when (mode) {
                UpdateDialogMode.Prompt, is UpdateDialogMode.Error, UpdateDialogMode.NeedsInstallPermission -> {
                    TextButton(onClick = onLater) {
                        Text("Later", color = Color(0xFF94A3B8), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
                is UpdateDialogMode.Downloading -> {
                    TextButton(onClick = onCancelDownload) {
                        Text("Cancel", color = Color(0xFF94A3B8), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    )
}

@Composable
private fun LanguageNotesBlock(
    heading: String,
    content: String,
    isRtl: Boolean
) {
    CompositionLocalProvider(
        LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = heading,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = content,
                color = Color(0xFFD6DAE2),
                fontSize = 11.5.sp,
                lineHeight = 16.5.sp
            )
        }
    }
}

@Composable
fun DeveloperUpdateContactCard(
    selectedLang: UpdateChangelogLanguage = UpdateChangelogLanguage.ALL,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val promptLabel = when (selectedLang) {
        UpdateChangelogLanguage.EN -> "Need help or report an issue? +91 6238986403 — Tap for WhatsApp"
        UpdateChangelogLanguage.ML -> "സഹായം അല്ലെങ്കിൽ പുതിയ മാറ്റങ്ങൾക്കായി: +91 6238986403 — WhatsApp ചെയ്യുക"
        UpdateChangelogLanguage.AR -> "تحتاج مساعدة أو الإبلاغ عن مشكلة؟ +91 6238986403 — اضغط للواتساب"
        UpdateChangelogLanguage.HI -> "मदद चाहिए या समस्या बतानी है? +91 6238986403 — WhatsApp के लिए टैप करें"
        UpdateChangelogLanguage.ALL -> "Need help or report an issue? +91 6238986403 — Tap for WhatsApp"
    }
    val isRtl = selectedLang == UpdateChangelogLanguage.AR
    val launchWhatsApp: () -> Unit = {
        runCatching {
            context.startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://wa.me/916238986403?text=" + Uri.encode("Hi LumaLab Support, "))
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF10131A))
            .border(1.dp, Color(0xFF263042), RoundedCornerShape(8.dp))
            .clickable(onClick = launchWhatsApp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CompositionLocalProvider(
            LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        ) {
            Text(
                text = promptLabel,
                color = Color(0xFF86EFAC),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 14.sp,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "+91 6238986403",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = launchWhatsApp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                ContactChip("WhatsApp", Color(0xFF16A34A), onClick = launchWhatsApp)
                ContactChip("Telegram", Color(0xFF262626)) {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/+916238986403"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                ContactChip("Call", Color(0xFF262626)) {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_DIAL, Uri.parse("tel:+916238986403"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactChip(
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(accent.copy(alpha = 0.22f))
            .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
