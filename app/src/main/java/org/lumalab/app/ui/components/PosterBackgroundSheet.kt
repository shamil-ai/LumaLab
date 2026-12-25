package org.lumalab.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lumalab.app.engine.*
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.theme.FlatHDivider
import org.lumalab.app.ui.theme.LumaColors
import org.lumalab.app.ui.theme.PixelLabDialogBox
import java.io.File
import java.io.FileOutputStream

@Composable
fun PosterBackgroundDialog(
    canvasWidth: Int,
    canvasHeight: Int,
    onApplyBackgroundPath: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val autoDownloadOn by AssetCacheManager.autoDownloadEnabled.collectAsState()
    var tab by remember { mutableIntStateOf(0) } // 0=Offline Minimal, 1=Search Online
    var searchQuery by remember { mutableStateOf("minimal") }
    var isSearching by remember { mutableStateOf(false) }
    var isApplying by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var onlineResults by remember { mutableStateOf<List<OnlinePosterBgResult>>(emptyList()) }
    var selectedOnline by remember { mutableStateOf<OnlinePosterBgResult?>(null) }

    fun runSearch(q: String) {
        scope.launch {
            isSearching = true
            statusText = ""
            val res = PosterBackgroundEngine.searchOnlineBackgrounds(q)
            res.onSuccess { list ->
                onlineResults = list
                if (list.isEmpty()) statusText = "No backgrounds found for \"$q\""
            }.onFailure { err ->
                statusText = err.message ?: "Search failed (check internet)"
            }
            isSearching = false
        }
    }

    LaunchedEffect(tab) {
        if (tab == 1 && onlineResults.isEmpty() && !isSearching) {
            runSearch(searchQuery)
        }
    }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(LumaLabIcons.BackgroundTab, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text("Poster Backgrounds", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (autoDownloadOn) Color(0xFF262626) else Color(0xFF141414))
                                .border(1.dp, if (autoDownloadOn) Color.White else Color(0xFF333333), RoundedCornerShape(8.dp))
                                .clickable { AssetCacheManager.setAutoDownloadEnabled(ctx, !autoDownloadOn) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (autoDownloadOn) "Auto: ON" else "Auto: OFF",
                                color = if (autoDownloadOn) Color.White else Color(0xFF94A3B8),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            "✕",
                            color = Color(0xFF94A3B8),
                            fontSize = 16.sp,
                            modifier = Modifier.clickable(onClick = onDismiss).padding(6.dp)
                        )
                    }
                }
                FlatHDivider()

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Offline Minimal (9)", "Search Online").forEachIndexed { idx, label ->
                        val active = tab == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) Color(0xFF262626) else Color(0xFF181818))
                                .border(1.dp, if (active) Color.White else Color(0xFF333333), RoundedCornerShape(8.dp))
                                .clickable { tab = idx }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }

                if (isApplying) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        Text(statusText.ifBlank { "Preparing background..." }, color = Color(0xFFE5E5E5), fontSize = 11.sp)
                    }
                }

                if (tab == 0) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(PosterBackgroundEngine.offlinePresets, key = { it.id }, contentType = { "bg_preset" }) { preset ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color(0xFF141720))
                                    .border(1.dp, Color(0xFF272D3E), RoundedCornerShape(9.dp))
                                    .clickable(enabled = !isApplying) {
                                        scope.launch {
                                            isApplying = true
                                            statusText = "Rendering ${preset.title}..."
                                            val path = PosterBackgroundEngine.getOrRenderOfflineBg(ctx, preset.id, canvasWidth, canvasHeight)
                                            isApplying = false
                                            if (path != null) {
                                                onApplyBackgroundPath(path)
                                                onDismiss()
                                            }
                                        }
                                    }
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(68.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(preset.previewColor))
                                )
                                Text(preset.title, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(preset.subtitle, color = Color(0xFF94A3B8), fontSize = 8.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(color = Color.White, fontSize = 12.5.sp),
                                cursorBrush = SolidColor(LumaColors.AccentBlue),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF191D28))
                                    .border(1.dp, Color(0xFF2D3345), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(LumaColors.StudioActive)
                                    .border(1.dp, LumaColors.StudioActiveBorder, RoundedCornerShape(8.dp))
                                    .clickable(enabled = !isSearching) { runSearch(searchQuery) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text("Search", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            PosterBackgroundEngine.onlinePresets.forEach { chip ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (searchQuery == chip) Color(0xFF262626) else Color(0xFF181818))
                                        .border(1.dp, if (searchQuery == chip) Color(0xFF737373) else Color(0xFF2E2E2E), RoundedCornerShape(14.dp))
                                        .clickable { searchQuery = chip; runSearch(chip) }
                                        .padding(horizontal = 9.dp, vertical = 4.dp)
                                ) {
                                    Text(chip, color = Color.White, fontSize = 9.5.sp, maxLines = 1)
                                }
                            }
                        }

                        if (isSearching) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = Color.White)
                            }
                        } else if (statusText.isNotBlank() && onlineResults.isEmpty()) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Text(statusText, color = Color(0xFF94A3B8), fontSize = 11.5.sp)
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(onlineResults, key = { it.id }, contentType = { "bg_online" }) { item ->
                                    val isSel = selectedOnline?.id == item.id
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isSel) Color(0xFF262626) else Color(0xFF141720))
                                            .border(1.dp, if (isSel) Color.White else Color(0xFF262D3E), RoundedCornerShape(8.dp))
                                            .clickable { selectedOnline = item }
                                            .padding(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        OnlineThumbPreview(item.thumbUrl, Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(6.dp)))
                                        Text(item.title, color = Color.White, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(item.source, color = Color(0xFFD4D4D4), fontSize = 8.5.sp)
                                    }
                                }
                            }
                        }

                        selectedOnline?.let { sel ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(LumaColors.AccentBlue)
                                        .clickable(enabled = !isApplying) {
                                            scope.launch {
                                                isApplying = true
                                                statusText = "Downloading background..."
                                                val fileName = "bg_${sel.id.hashCode().toUInt().toString(16)}.jpg"
                                                val path = AssetCacheManager.downloadFullAssetPriority(
                                                    ctx, "backgrounds", searchQuery.ifBlank { "online" }, fileName, sel.imageUrl
                                                ) ?: PosterBackgroundEngine.downloadOnlineImage(ctx, sel.imageUrl)
                                                isApplying = false
                                                if (path != null) {
                                                    onApplyBackgroundPath(path)
                                                    onDismiss()
                                                } else {
                                                    Toast.makeText(ctx, "Download failed", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
                                        .padding(vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Use as BG", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF047857))
                                        .clickable(enabled = !isApplying) {
                                            scope.launch {
                                                isApplying = true
                                                statusText = "Cleaning text & objects..."
                                                val path = PosterBackgroundEngine.downloadOnlineImage(ctx, sel.imageUrl)
                                                val cleanedPath = if (path != null) {
                                                    withContext(Dispatchers.Default) {
                                                        val bmp = org.lumalab.app.engine.BitmapUtils.decodeFileSafe(
                                                            path,
                                                            org.lumalab.app.engine.DeviceTierManager.maxEffectEdgePx
                                                        ) ?: return@withContext null
                                                        val ex = PosterBgExtractor.extractCleanBackground(ctx, bmp).getOrNull()
                                                        if (!bmp.isRecycled) bmp.recycle()
                                                        if (ex != null) {
                                                            val outF = File(ctx.cacheDir, "clean_bg_${System.currentTimeMillis()}.png")
                                                            FileOutputStream(outF).use { ex.cleanedBg.compress(Bitmap.CompressFormat.PNG, 95, it) }
                                                            if (!ex.cleanedBg.isRecycled) ex.cleanedBg.recycle()
                                                            outF.absolutePath
                                                        } else null
                                                    }
                                                } else null
                                                isApplying = false
                                                if (cleanedPath != null) {
                                                    onApplyBackgroundPath(cleanedPath)
                                                    onDismiss()
                                                } else {
                                                    Toast.makeText(ctx, "Could not clean background", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
                                        .padding(vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Clean Text -> BG", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineThumbPreview(url: String, modifier: Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(initialValue = null, key1 = url) {
        value = AssetCacheManager.getOrFetchUrlTempThumb(ctx, url, maxDim = 128)
    }
    if (bmp != null && !bmp!!.isRecycled) {
        Image(bmp!!.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
    } else {
        Box(modifier.background(Color(0xFF1E2433)), contentAlignment = Alignment.Center) {
            Text("...", color = Color(0xFF64748B), fontSize = 10.sp)
        }
    }
}
