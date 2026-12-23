package org.lumalab.app.ui.dialogs

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.lumalab.app.engine.*
import org.lumalab.app.model.*
import org.lumalab.app.ui.components.RootFullScreenOverlay
import org.lumalab.app.ui.theme.FlatHDivider
import org.lumalab.app.ui.theme.LumaColors
import org.lumalab.app.ui.theme.PixelLabDialogBox
import org.lumalab.app.ui.theme.PixelLabFlatButton
import java.io.File
import java.io.FileOutputStream

// 1. Bulk Certificate / ID Card Generator Dialog
@Composable
fun BulkGeneratorDialog(
    project: ProjectState,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val placeholders = remember(project) { BulkGeneratorEngine.findPlaceholders(project) }
    var rawCsv by remember { mutableStateOf("name,role\nAmina K,Designer\nRahul M,Developer\nSara Ali,Director") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { rawCsv = it }
        }
    }

    val records = remember(rawCsv, placeholders) { BulkGeneratorEngine.parseRecords(rawCsv, placeholders) }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = false) {
        Box(
            Modifier.fillMaxSize().background(Color(0xAA000000)).windowInsetsPadding(WindowInsets.safeDrawing).imePadding().padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(Modifier.fillMaxWidth().heightIn(max = 580.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Bulk Generator (CSV / Tags)", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    Text("✕", color = Color(0xFF94A3B8), fontSize = 16.sp, modifier = Modifier.clickable(onClick = onDismiss).padding(4.dp))
                }
                FlatHDivider()
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (placeholders.isEmpty()) "Tip: Use {{name}}, {{role}}, {{id}} inside Text layers."
                        else "Detected tags: ${placeholders.joinToString { "{{$it}}" }}",
                        color = Color(0xFF60A5FA),
                        fontSize = 11.sp
                    )
                    BasicTextField(
                        value = rawCsv,
                        onValueChange = { rawCsv = it },
                        textStyle = TextStyle(color = Color.White, fontSize = 11.5.sp),
                        cursorBrush = SolidColor(LumaColors.AccentBlue),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 200.dp).clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF151924)).border(1.dp, Color(0xFF2B3245), RoundedCornerShape(8.dp)).padding(10.dp)
                    )
                    Text("Records ready: ${records.size}", color = Color(0xFFCBD5E1), fontSize = 11.sp)
                    if (status.isNotBlank()) Text(status, color = Color(0xFF86EFAC), fontSize = 10.5.sp)

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PixelLabFlatButton("Import .CSV", false, Modifier.weight(1f)) { csvPicker.launch("text/*") }
                        PixelLabFlatButton("Multi-Page PDF", !busy && records.isNotEmpty(), Modifier.weight(1f)) {
                            scope.launch {
                                busy = true
                                val res = BulkGeneratorEngine.exportBulkPdf(ctx, project, records) { cur, tot ->
                                    status = "Generating PDF page $cur/$tot..."
                                }
                                busy = false
                                status = res.getOrNull()?.let { "Saved PDF: $it" } ?: (res.exceptionOrNull()?.message ?: "Failed")
                            }
                        }
                    }
                    PixelLabFlatButton("Export PNG Folder (${records.size})", !busy && records.isNotEmpty(), Modifier.fillMaxWidth()) {
                        scope.launch {
                            busy = true
                            val res = BulkGeneratorEngine.exportBulkPngFolder(ctx, project, records) { cur, tot ->
                                status = "Rendering PNG $cur/$tot..."
                            }
                            busy = false
                            status = res.getOrNull()?.let { "Saved PNGs: $it" } ?: (res.exceptionOrNull()?.message ?: "Failed")
                        }
                    }
                }
            }
        }
    }
}

// 2. Mockup Preview Studio Dialog
@Composable
fun MockupStudioDialog(
    project: ProjectState,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var scene by remember { mutableStateOf(MockupSceneType.BUSINESS_CARD) }
    var bmp by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(scene, project) {
        bmp = MockupStudioEngine.renderMockup(project, scene, 1080)
    }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = false) {
        Box(
            Modifier.fillMaxSize().background(Color(0xAA000000)).windowInsetsPadding(WindowInsets.safeDrawing).padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Mockup Preview Studio", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    Text("✕", color = Color(0xFF94A3B8), fontSize = 16.sp, modifier = Modifier.clickable(onClick = onDismiss).padding(4.dp))
                }
                FlatHDivider()
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MockupSceneType.entries.forEach { sc ->
                            val act = scene == sc
                            Box(
                                Modifier.clip(RoundedCornerShape(14.dp))
                                    .background(if (act) LumaColors.AccentBlue else Color(0xFF1A1E29))
                                    .border(1.dp, Color(0xFF2B3245), RoundedCornerShape(14.dp))
                                    .clickable { scene = sc }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(sc.label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    Box(
                        Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF0E1017)),
                        contentAlignment = Alignment.Center
                    ) {
                        val b = bmp
                        if (b != null && !b.isRecycled) {
                            Image(b.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                        } else {
                            CircularProgressIndicator(color = Color(0xFF60A5FA))
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PixelLabFlatButton("Save Mockup", bmp != null, Modifier.weight(1f)) {
                            bmp?.let { out ->
                                scope.launch {
                                    val res = Tiled4KUpscaler.save4KToPictures(ctx, out, "LumaLab_Mockup_${scene.name}")
                                    Toast.makeText(ctx, res.getOrNull()?.let { "Saved: $it" } ?: "Save failed", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                        PixelLabFlatButton("Share", bmp != null, Modifier.weight(1f)) {
                            bmp?.let { out ->
                                scope.launch {
                                    val f = File(ctx.cacheDir, "mockup_${System.currentTimeMillis()}.png")
                                    FileOutputStream(f).use { out.compress(Bitmap.CompressFormat.PNG, 95, it) }
                                    val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
                                    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "image/png"
                                        putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    ctx.startActivity(android.content.Intent.createChooser(intent, "Share Mockup"))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// 3. Magic Resize Dialog
@Composable
fun MagicResizeDialog(
    currentW: Int,
    currentH: Int,
    onApplyResize: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = false) {
        Box(
            Modifier.fillMaxSize().background(Color(0xAA000000)).windowInsetsPadding(WindowInsets.safeDrawing).padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Magic Resize (${currentW}×${currentH})", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    Text("✕", color = Color(0xFF94A3B8), fontSize = 16.sp, modifier = Modifier.clickable(onClick = onDismiss).padding(4.dp))
                }
                FlatHDivider()
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(MagicResizePreset.entries) { preset ->
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(Color(0xFF151924))
                                .border(1.dp, Color(0xFF2B3245), RoundedCornerShape(9.dp))
                                .clickable {
                                    onApplyResize(preset.width, preset.height)
                                    onDismiss()
                                }
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(preset.label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("${preset.width} × ${preset.height}", color = Color(0xFF60A5FA), fontSize = 10.sp)
                            Text(preset.tag, color = Color(0xFF94A3B8), fontSize = 9.5.sp)
                        }
                    }
                }
            }
        }
    }
}

// 4. GitHub Template Store Dialog
@Composable
fun TemplateStoreDialog(
    onOpenTemplate: (ProjectState) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var cat by remember { mutableStateOf("All") }
    var templates by remember { mutableStateOf<List<RemoteTemplateEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        templates = TemplateStoreManager.fetchTemplateIndex(ctx).getOrDefault(emptyList())
        loading = false
    }

    val shown = remember(templates, cat) {
        if (cat == "All") templates else templates.filter { it.category.equals(cat, ignoreCase = true) }
    }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = false) {
        Box(
            Modifier.fillMaxSize().background(Color(0xAA000000)).windowInsetsPadding(WindowInsets.safeDrawing).padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(Modifier.fillMaxWidth().heightIn(max = 580.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Free Template Store", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    Text("✕", color = Color(0xFF94A3B8), fontSize = 16.sp, modifier = Modifier.clickable(onClick = onDismiss).padding(4.dp))
                }
                FlatHDivider()
                Column(Modifier.weight(1f, fill = false).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        TemplateStoreManager.categories.forEach { c ->
                            val act = cat == c
                            Box(
                                Modifier.clip(RoundedCornerShape(14.dp))
                                    .background(if (act) LumaColors.AccentBlue else Color(0xFF181C26))
                                    .border(1.dp, Color(0xFF2B3245), RoundedCornerShape(14.dp))
                                    .clickable { cat = c }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(c, color = Color.White, fontSize = 10.sp)
                            }
                        }
                    }
                    if (loading) {
                        Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color(0xFF60A5FA))
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(shown, key = { it.id }, contentType = { "tpl_item" }) { tpl ->
                                val accentCol = runCatching { Color(android.graphics.Color.parseColor(tpl.previewAccentHex)) }.getOrDefault(Color(0xFF2563EB))
                                Column(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(Color(0xFF151924))
                                        .border(1.dp, Color(0xFF2B3245), RoundedCornerShape(9.dp))
                                        .clickable {
                                            scope.launch {
                                                loading = true
                                                val loaded = TemplateStoreManager.downloadAndLoadTemplate(ctx, tpl).getOrNull()
                                                loading = false
                                                if (loaded != null) {
                                                    onOpenTemplate(loaded)
                                                    onDismiss()
                                                } else {
                                                    Toast.makeText(ctx, "Could not load template", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(6.dp)).background(accentCol.copy(alpha = 0.28f))
                                            .border(1.dp, accentCol, RoundedCornerShape(6.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(tpl.category, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Text(tpl.title, color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${tpl.width}×${tpl.height}", color = Color(0xFF94A3B8), fontSize = 9.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// 5. Poster Animation -> MP4 Reels/Status Studio Dialog
@Composable
fun AnimationStudioDialog(
    project: ProjectState,
    onUpdateLayerAnim: (String, LayerAnimationType, Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var durationSec by remember { mutableIntStateOf(5) }
    var resEdge by remember { mutableIntStateOf(1280) }
    var playing by remember { mutableStateOf(false) }
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var exportBusy by remember { mutableStateOf(false) }
    var exportProg by remember { mutableFloatStateOf(0f) }
    var exportMsg by remember { mutableStateOf("") }

    LaunchedEffect(playing, project) {
        if (playing) {
            val start = System.currentTimeMillis()
            while (playing) {
                val elapsed = (System.currentTimeMillis() - start) % (durationSec * 1000L)
                val frameState = PosterAnimatorEngine.computeAnimatedState(project, elapsed)
                val w = 360
                val h = ((360f * frameState.canvasHeight) / frameState.canvasWidth.coerceAtLeast(1)).toInt().coerceIn(180, 640)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = android.graphics.Canvas(bmp)
                c.scale(w.toFloat() / frameState.canvasWidth.coerceAtLeast(1), h.toFloat() / frameState.canvasHeight.coerceAtLeast(1))
                CanvasRenderer.renderProject(c, frameState, 480, synchronous = true)
                previewBmp = bmp
                delay(42L)
            }
        }
    }

    RootFullScreenOverlay(onBack = { playing = false; onDismiss() }, confirmOnBack = false) {
        Box(
            Modifier.fillMaxSize().background(Color(0xAA000000)).windowInsetsPadding(WindowInsets.safeDrawing).padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(Modifier.fillMaxWidth().heightIn(max = 620.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Poster Animation -> MP4", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    Text("✕", color = Color(0xFF94A3B8), fontSize = 16.sp, modifier = Modifier.clickable { playing = false; onDismiss() }.padding(4.dp))
                }
                FlatHDivider()
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (previewBmp != null && !previewBmp!!.isRecycled) {
                        Image(
                            previewBmp!!.asImageBitmap(), null, contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black)
                        )
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PixelLabFlatButton(if (playing) "Stop Preview" else "Play Preview", playing, Modifier.weight(1f)) { playing = !playing }
                        listOf(5, 8, 10).forEach { sec ->
                            PixelLabFlatButton("${sec}s", durationSec == sec, Modifier.width(52.dp)) { durationSec = sec }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PixelLabFlatButton("720p HD", resEdge == 1280, Modifier.weight(1f)) { resEdge = 1280 }
                        PixelLabFlatButton("1080p Full HD", resEdge == 1920, Modifier.weight(1f)) { resEdge = 1920 }
                    }

                    Text("Layer Entrance Animations (Tap to Cycle):", color = Color(0xFF94A3B8), fontSize = 10.5.sp)
                    project.layers.filter { it !is GroupLayer }.forEachIndexed { idx, l ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).background(Color(0xFF161A24))
                                .clickable {
                                    val nextAnim = LayerAnimationType.entries[(l.animEntrance.ordinal + 1) % LayerAnimationType.entries.size]
                                    onUpdateLayerAnim(l.id, nextAnim, 650, idx * 220)
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(l.name, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(
                                "${l.animEntrance.label} (+${l.animDelayMs}ms)",
                                color = if (l.animEntrance == LayerAnimationType.NONE) Color(0xFF64748B) else Color(0xFF60A5FA),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (exportBusy || exportMsg.isNotBlank()) {
                        if (exportBusy) LinearProgressIndicator(progress = { exportProg }, modifier = Modifier.fillMaxWidth(), color = LumaColors.AccentBlue)
                        Text(exportMsg, color = Color(0xFF86EFAC), fontSize = 10.5.sp)
                    }

                    PixelLabFlatButton(if (exportBusy) "Encoding MP4..." else "Export MP4 to Movies/LumaLab", !exportBusy, Modifier.fillMaxWidth()) {
                        playing = false
                        scope.launch {
                            exportBusy = true
                            val res = PosterAnimatorEngine.exportMp4(ctx, project, durationSec, resEdge) { p, m ->
                                exportProg = p; exportMsg = m
                            }
                            exportBusy = false
                            exportMsg = res.getOrNull()?.let { "Saved MP4: $it" } ?: (res.exceptionOrNull()?.message ?: "Export failed")
                        }
                    }
                }
            }
        }
    }
}
