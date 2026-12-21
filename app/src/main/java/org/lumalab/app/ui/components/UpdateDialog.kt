package org.lumalab.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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

@Composable
fun UpdateDialog(
    update: GitHubReleaseUpdate,
    mode: UpdateDialogMode,
    onUpdateNow: () -> Unit,
    onLater: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenInstallPermissionSettings: () -> Unit
) {
    val sizeMb = if (update.assetSizeBytes > 0L) {
        String.format(Locale.US, "%.1f MB", update.assetSizeBytes / (1024f * 1024f))
    } else {
        "APK"
    }
    val dateStr = if (update.updatedAtEpochMs > 0L) {
        SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.US).format(Date(update.updatedAtEpochMs))
    } else {
        update.updatedAtIso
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
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF1D4ED8).copy(alpha = 0.25f))
                            .border(1.dp, Color(0xFF2680EB), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = update.tagName,
                            color = Color(0xFF60A5FA),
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
                                fontSize = 13.sp,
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
                        val notes = update.releaseNotes.ifBlank {
                            "A newer build of LumaLab is ready with stability improvements and new tools."
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp, max = 210.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF0E1015))
                                .border(1.dp, Color(0xFF282D3B), RoundedCornerShape(8.dp))
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = notes,
                                color = Color(0xFFD6DAE2),
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }

                is UpdateDialogMode.Downloading -> {
                    val p = mode.progress
                    val pct = (p.fraction * 100f).toInt().coerceIn(0, 100)
                    val dlMb = String.format(Locale.US, "%.1f", p.downloadedBytes / (1024f * 1024f))
                    val totMb = if (p.totalBytes > 0L) {
                        String.format(Locale.US, "%.1f MB", p.totalBytes / (1024f * 1024f))
                    } else sizeMb

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Downloading ${update.assetName}...",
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
                            color = Color(0xFF2680EB),
                            trackColor = Color(0xFF282D3B)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "$dlMb MB / $totMb",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.5.sp
                            )
                            Text(
                                text = if (p.totalBytes > 0L) "$pct%" else "...",
                                color = Color(0xFF60A5FA),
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
                            .background(Color(0xFF2680EB))
                            .clickable(onClick = onUpdateNow)
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = "Update Now",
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
                            .background(Color(0xFF2680EB))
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
                            .background(Color(0xFF2680EB))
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
