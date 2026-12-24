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
                        color = Color(0xFFE5E5E5),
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
                            Text("${preset.width} × ${preset.height}", color = Color(0xFFD4D4D4), fontSize = 10.sp)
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
                                    .background(if (act) Color(0xFF262626) else Color(0xFF181818))
                                    .border(1.dp, if (act) Color(0xFF737373) else Color(0xFF2E2E2E), RoundedCornerShape(14.dp))
                                    .clickable { cat = c }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(c, color = Color.White, fontSize = 10.sp)
                            }
                        }
                    }
                    if (loading) {
                        Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color.White)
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
