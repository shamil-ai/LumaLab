package org.lumalab.app.ui.dialogs

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.PathParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lumalab.app.engine.*
import org.lumalab.app.model.VectorLayer
import org.lumalab.app.ui.components.RootFullScreenOverlay
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.theme.FlatHDivider
import org.lumalab.app.ui.theme.LumaColors
import org.lumalab.app.ui.theme.PixelLabDialogBox
import org.lumalab.app.ui.theme.PixelLabFlatButton
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

// 1. 4K Tiled Upscaler Dialog
private fun decodeBoundedUri(ctx: android.content.Context, uri: Uri, maxDim: Int = org.lumalab.app.engine.DeviceTierManager.maxEffectEdgePx): Bitmap? =
    org.lumalab.app.engine.BitmapUtils.decodeBoundedUri(ctx, uri, maxDim)

@Composable
fun Upscale4KDialog(
    initialSource: Bitmap?,
    onApplyToCanvas: (Bitmap) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sourceBmp by remember { mutableStateOf(initialSource) }
    var upscaledBmp by remember { mutableStateOf<Bitmap?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var statusText by remember { mutableStateOf("Ready to upscale up to 3840px") }
    var isRunning by remember { mutableStateOf(false) }
    var sharpen by remember { mutableFloatStateOf(0.55f) }
    var denoise by remember { mutableFloatStateOf(0.35f) }
    var showBefore by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val bmp = decodeBoundedUri(ctx, uri, maxDim = 2048)
                if (bmp != null) {
                    withContext(Dispatchers.Main) {
                        sourceBmp = bmp
                        upscaledBmp = null
                    }
                }
            }
        }
    }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = false) {
        Box(
            Modifier.fillMaxSize().background(Color(0xAA000000)).windowInsetsPadding(WindowInsets.safeDrawing).padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(Modifier.fillMaxWidth().heightIn(max = 600.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("4K AI Upscaler (3840px)", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    Text("✕", color = Color(0xFF94A3B8), fontSize = 16.sp, modifier = Modifier.clickable(onClick = onDismiss).padding(4.dp))
                }
                FlatHDivider()
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val previewBmp = if (showBefore) sourceBmp else (upscaledBmp ?: sourceBmp)
                    Box(
                        Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF0E1017)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (previewBmp != null && !previewBmp.isRecycled) {
                            Image(previewBmp.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                        } else {
                            Text("Pick an image to upscale to 4K", color = Color(0xFF94A3B8), fontSize = 11.5.sp)
                        }
                        if (upscaledBmp != null) {
                            Box(
                                Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xCC111827)).clickable { showBefore = !showBefore }.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(if (showBefore) "Before" else "After 4K", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PixelLabFlatButton("Pick Gallery", false, Modifier.weight(1f)) { picker.launch("image/*") }
                        PixelLabFlatButton(if (isRunning) "Upscaling..." else "Run 4K Upscale", !isRunning, Modifier.weight(1f)) {
                            val src = sourceBmp ?: return@PixelLabFlatButton
                            if (isRunning) return@PixelLabFlatButton
                            scope.launch {
                                isRunning = true
                                val res = Tiled4KUpscaler.upscaleTo4K(ctx, src, 3840, sharpen, denoise) { p, msg ->
                                    progress = p; statusText = msg
                                }
                                isRunning = false
                                res.onSuccess { upscaledBmp = it }.onFailure { statusText = it.message ?: "Failed" }
                            }
                        }
                    }

                    Text("Detail Sharpen: ${(sharpen * 100).roundToInt()}%", color = Color(0xFFCBD5E1), fontSize = 10.5.sp)
                    Slider(value = sharpen, onValueChange = { sharpen = it }, valueRange = 0f..1f)
                    Text("Denoise: ${(denoise * 100).roundToInt()}%", color = Color(0xFFCBD5E1), fontSize = 10.5.sp)
                    Slider(value = denoise, onValueChange = { denoise = it }, valueRange = 0f..1f)

                    if (isRunning || progress > 0f) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = LumaColors.AccentBlue)
                        Text("${(progress * 100).roundToInt()}% • $statusText", color = Color(0xFFE5E5E5), fontSize = 10.5.sp)
                    }

                    upscaledBmp?.let { out ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PixelLabFlatButton("Apply to Canvas", true, Modifier.weight(1f)) {
                                onApplyToCanvas(out)
                                onDismiss()
                            }
                            PixelLabFlatButton("Download 4K", false, Modifier.weight(1f)) {
                                scope.launch {
                                    val saved = Tiled4KUpscaler.save4KToPictures(ctx, out)
                                    Toast.makeText(ctx, saved.getOrNull()?.let { "Saved: $it" } ?: "Save failed", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// 2. AI Poster Background Extractor Dialog
@Composable
fun PosterBgExtractorDialog(
    initialPoster: Bitmap?,
    onSetAsCanvasBg: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sourceBmp by remember { mutableStateOf(initialPoster) }
    var extracted by remember { mutableStateOf<PosterBgExtractor.ExtractResult?>(null) }
    var removeText by remember { mutableStateOf(true) }
    var removeSubject by remember { mutableStateOf(true) }
    var showBefore by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Pick a poster or run on current image") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val bmp = decodeBoundedUri(ctx, uri, maxDim = 2048)
                if (bmp != null) withContext(Dispatchers.Main) { sourceBmp = bmp; extracted = null }
            }
        }
    }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = false) {
        Box(
            Modifier.fillMaxSize().background(Color(0xAA000000)).windowInsetsPadding(WindowInsets.safeDrawing).padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(Modifier.fillMaxWidth().heightIn(max = 600.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Extract Clean Poster BG", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    Text("✕", color = Color(0xFF94A3B8), fontSize = 16.sp, modifier = Modifier.clickable(onClick = onDismiss).padding(4.dp))
                }
                FlatHDivider()
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val bmpShow = if (showBefore) (extracted?.original ?: sourceBmp) else (extracted?.cleanedBg ?: sourceBmp)
                    Box(
                        Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF0E1017)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (bmpShow != null && !bmpShow.isRecycled) {
                            Image(bmpShow.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                        } else {
                            Text("Pick a poster to remove text & objects", color = Color(0xFF94A3B8), fontSize = 11.5.sp)
                        }
                        if (extracted != null) {
                            Box(
                                Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xCC111827)).clickable { showBefore = !showBefore }.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(if (showBefore) "Before" else "Clean BG", color = Color(0xFF34D399), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PixelLabFlatButton("Remove Text", removeText, Modifier.weight(1f)) { removeText = !removeText }
                        PixelLabFlatButton("Remove Subject", removeSubject, Modifier.weight(1f)) { removeSubject = !removeSubject }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PixelLabFlatButton("Pick Poster", false, Modifier.weight(1f)) { picker.launch("image/*") }
                        PixelLabFlatButton(if (busy) "Extracting..." else "Extract Clean BG", !busy, Modifier.weight(1f)) {
                            val src = sourceBmp ?: return@PixelLabFlatButton
                            scope.launch {
                                busy = true
                                val res = PosterBgExtractor.extractCleanBackground(ctx, src, removeText, removeSubject) { _, msg ->
                                    status = msg
                                }
                                busy = false
                                res.onSuccess { extracted = it; status = "Clean BG ready (${it.detectedRegions} text boxes cleaned)" }
                                    .onFailure { status = it.message ?: "Failed" }
                            }
                        }
                    }
                    Text(status, color = Color(0xFFE5E5E5), fontSize = 10.5.sp)

                    extracted?.let { res ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PixelLabFlatButton("Set as Canvas BG", true, Modifier.weight(1f)) {
                                scope.launch(Dispatchers.IO) {
                                    val f = File(ctx.filesDir, "poster_bgs/extracted_${System.currentTimeMillis()}.png").apply { parentFile?.mkdirs() }
                                    FileOutputStream(f).use { res.cleanedBg.compress(Bitmap.CompressFormat.PNG, 95, it) }
                                    withContext(Dispatchers.Main) {
                                        onSetAsCanvasBg(f.absolutePath)
                                        onDismiss()
                                    }
                                }
                            }
                            PixelLabFlatButton("Save BG", false, Modifier.weight(1f)) {
                                scope.launch {
                                    val saved = Tiled4KUpscaler.save4KToPictures(ctx, res.cleanedBg, "LumaLab_CleanBG")
                                    Toast.makeText(ctx, saved.getOrNull()?.let { "Saved: $it" } ?: "Failed", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// 3. Vector QR Code & UPI Generator Dialog
@Composable
fun QrCodeGeneratorDialog(
    canvasWidth: Int,
    canvasHeight: Int,
    onInsertQrVector: (VectorLayer) -> Unit,
    onDismiss: () -> Unit
) {
    var presetType by remember { mutableStateOf(QrPresetType.URL) }
    var inputMain by remember { mutableStateOf("https://wa.me/916238986403") }
    var upiName by remember { mutableStateOf("") }
    var upiAmount by remember { mutableStateOf("") }
    var roundedDots by remember { mutableStateOf(false) }
    var centerGap by remember { mutableStateOf(false) }
    var fgColor by remember { mutableIntStateOf(0xFF000000.toInt()) }
    var bgColor by remember { mutableIntStateOf(0xFFFFFFFF.toInt()) }

    val (payload, linkUrl) = remember(presetType, inputMain, upiName, upiAmount) {
        QrCodeGenerator.buildPayload(presetType, inputMain, upiName, upiAmount)
    }
    val previewLayer = remember(payload, fgColor, bgColor, roundedDots, centerGap) {
        QrCodeGenerator.generateVectorLayer(payload, fgColor, bgColor, roundedDots, centerGap, linkUrl, canvasWidth, canvasHeight)
    }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = false) {
        Box(
            Modifier.fillMaxSize().background(Color(0xAA000000)).windowInsetsPadding(WindowInsets.safeDrawing).imePadding().padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(Modifier.fillMaxWidth().heightIn(max = 600.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Vector QR & UPI Generator", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    Text("✕", color = Color(0xFF94A3B8), fontSize = 16.sp, modifier = Modifier.clickable(onClick = onDismiss).padding(4.dp))
                }
                FlatHDivider()
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        QrPresetType.entries.forEach { qt ->
                            val act = presetType == qt
                            Box(
                                Modifier.clip(RoundedCornerShape(14.dp))
                                    .background(if (act) Color(0xFF262626) else Color(0xFF181818))
                                    .border(1.dp, if (act) Color(0xFF737373) else Color(0xFF2D2D2D), RoundedCornerShape(14.dp))
                                    .clickable {
                                        presetType = qt
                                        inputMain = when (qt) {
                                            QrPresetType.URL -> "https://github.com/shamil-ai/LumaLab"
                                            QrPresetType.WHATSAPP -> "916238986403"
                                            QrPresetType.UPI -> "merchant@upi"
                                            QrPresetType.PHONE -> "+916238986403"
                                            QrPresetType.LOCATION -> "Kozhikode, Kerala"
                                            QrPresetType.TEXT -> "LumaLab Studio"
                                        }
                                    }
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Text(qt.label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    BasicTextField(
                        value = inputMain,
                        onValueChange = { inputMain = it },
                        textStyle = TextStyle(color = Color.White, fontSize = 12.5.sp),
                        cursorBrush = SolidColor(LumaColors.AccentBlue),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF171B26))
                            .border(1.dp, Color(0xFF2C3244), RoundedCornerShape(8.dp)).padding(10.dp)
                    )

                    if (presetType == QrPresetType.UPI) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BasicTextField(
                                value = upiName,
                                onValueChange = { upiName = it },
                                textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                                cursorBrush = SolidColor(LumaColors.AccentBlue),
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Color(0xFF171B26))
                                    .border(1.dp, Color(0xFF2C3244), RoundedCornerShape(8.dp)).padding(8.dp),
                                decorationBox = { inner -> if (upiName.isEmpty()) Text("Payee Name", color = Color(0xFF64748B), fontSize = 11.sp); inner() }
                            )
                            BasicTextField(
                                value = upiAmount,
                                onValueChange = { upiAmount = it },
                                textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                                cursorBrush = SolidColor(LumaColors.AccentBlue),
                                modifier = Modifier.width(100.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF171B26))
                                    .border(1.dp, Color(0xFF2C3244), RoundedCornerShape(8.dp)).padding(8.dp),
                                decorationBox = { inner -> if (upiAmount.isEmpty()) Text("₹ Amount", color = Color(0xFF64748B), fontSize = 11.sp); inner() }
                            )
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PixelLabFlatButton("Rounded Dots", roundedDots, Modifier.weight(1f)) { roundedDots = !roundedDots }
                        PixelLabFlatButton("Logo Slot", centerGap, Modifier.weight(1f)) { centerGap = !centerGap }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Ink:", color = Color(0xFF94A3B8), fontSize = 10.5.sp)
                        listOf(0xFF000000.toInt(), 0xFF1E3A8A.toInt(), 0xFF065F46.toInt(), 0xFF991B1B.toInt(), 0xFFFFFFFF.toInt()).forEach { c ->
                            Box(
                                Modifier.size(22.dp).clip(CircleShape).background(Color(c))
                                    .border(if (fgColor == c) 2.dp else 1.dp, if (fgColor == c) Color.White else Color(0xFF475569), CircleShape)
                                    .clickable { fgColor = c }
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("BG:", color = Color(0xFF94A3B8), fontSize = 10.5.sp)
                        listOf(0xFFFFFFFF.toInt(), 0xFF0F172A.toInt(), 0x00000000).forEach { c ->
                            Box(
                                Modifier.size(22.dp).clip(CircleShape).background(if (c == 0) Color(0xFF334155) else Color(c))
                                    .border(if (bgColor == c) 2.dp else 1.dp, if (bgColor == c) Color.White else Color(0xFF475569), CircleShape)
                                    .clickable { bgColor = c }
                            )
                        }
                    }

                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        previewLayer?.let { vl ->
                            Canvas(Modifier.size(140.dp)) {
                                val sx = size.width / vl.sourceWidth.coerceAtLeast(1f)
                                val sy = size.height / vl.sourceHeight.coerceAtLeast(1f)
                                withTransform({ scale(sx, sy, pivot = androidx.compose.ui.geometry.Offset.Zero) }) {
                                    vl.paths.forEach { vp ->
                                        val p = runCatching { PathParser.createPathFromPathData(vp.svgPathData).asComposePath() }.getOrNull()
                                        if (p != null) drawPath(p, color = Color(vp.fillColor))
                                    }
                                }
                            }
                        }
                    }

                    PixelLabFlatButton("Insert Vector QR Code", previewLayer != null, Modifier.fillMaxWidth()) {
                        previewLayer?.let {
                            onInsertQrVector(it)
                            onDismiss()
                        }
                    }
                }
            }
        }
    }
}

// 4. Brand Kit Dialog
@Composable
fun BrandKitDialog(
    onInsertLogo: (String) -> Unit,
    onApplyColorToSelected: (Int) -> Unit,
    onAttachLinkToSelected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    var profiles by remember { mutableStateOf(BrandKitManager.listProfiles(ctx)) }
    var active by remember { mutableStateOf(BrandKitManager.getActiveProfile(ctx)) }
    var editName by remember(active.id) { mutableStateOf(active.brandName) }
    var editWa by remember(active.id) { mutableStateOf(active.whatsappLink) }
    var editPhone by remember(active.id) { mutableStateOf(active.phoneNumber) }
    var editIg by remember(active.id) { mutableStateOf(active.instagramHandle) }
    var editInjectAi by remember(active.id) { mutableStateOf(active.injectIntoAi) }

    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            BrandKitManager.importLogoFromUri(ctx, uri)?.let { p ->
                val updated = active.copy(logoPath = p)
                profiles = BrandKitManager.saveProfile(ctx, updated)
                active = updated
            }
        }
    }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = false) {
        Box(
            Modifier.fillMaxSize().background(Color(0xAA000000)).windowInsetsPadding(WindowInsets.safeDrawing).imePadding().padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Brand Kit Profiles", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    Text("✕", color = Color(0xFF94A3B8), fontSize = 16.sp, modifier = Modifier.clickable(onClick = onDismiss).padding(4.dp))
                }
                FlatHDivider()
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        profiles.forEach { p ->
                            val sel = p.id == active.id
                            Box(
                                Modifier.clip(RoundedCornerShape(14.dp))
                                    .background(if (sel) LumaColors.StudioActive else Color(0xFF181818))
                                    .border(1.dp, if (sel) LumaColors.StudioActiveBorder else Color(0xFF2E2E2E), RoundedCornerShape(14.dp))
                                    .clickable {
                                        active = p
                                        BrandKitManager.setActiveProfileId(ctx, p.id)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(p.brandName, color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Box(
                            Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF047857))
                                .clickable {
                                    val np = BrandKitProfile(brandName = "Brand ${profiles.size + 1}")
                                    profiles = BrandKitManager.saveProfile(ctx, np)
                                    active = np
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text("+ New", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    BasicTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        textStyle = TextStyle(color = Color.White, fontSize = 12.5.sp),
                        cursorBrush = SolidColor(LumaColors.AccentBlue),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF171B26))
                            .border(1.dp, Color(0xFF2C3244), RoundedCornerShape(8.dp)).padding(9.dp)
                    )
                    BasicTextField(
                        value = editWa,
                        onValueChange = { editWa = it },
                        textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                        cursorBrush = SolidColor(LumaColors.AccentBlue),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF171B26))
                            .border(1.dp, Color(0xFF2C3244), RoundedCornerShape(8.dp)).padding(9.dp)
                    )
                    Text("Phone Number (used in AI Posters)", color = Color(0xFF94A3B8), fontSize = 10.sp)
                    BasicTextField(
                        value = editPhone,
                        onValueChange = { editPhone = it },
                        textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                        cursorBrush = SolidColor(LumaColors.AccentBlue),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF171B26))
                            .border(1.dp, Color(0xFF2C3244), RoundedCornerShape(8.dp)).padding(9.dp)
                    )
                    Text("Instagram Handle (e.g. @brand)", color = Color(0xFF94A3B8), fontSize = 10.sp)
                    BasicTextField(
                        value = editIg,
                        onValueChange = { editIg = it },
                        textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                        cursorBrush = SolidColor(LumaColors.AccentBlue),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF171B26))
                            .border(1.dp, Color(0xFF2C3244), RoundedCornerShape(8.dp)).padding(9.dp)
                    )
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF181818))
                            .border(1.dp, Color(0xFF2E2E2E), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-inject into AI Design Agent", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Switch(
                            checked = editInjectAi,
                            onCheckedChange = { editInjectAi = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Color(0xFF404040))
                        )
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Brand Colors (Tap to Apply):", color = Color(0xFF94A3B8), fontSize = 10.5.sp)
                        listOf(active.primaryColor, active.secondaryColor, active.accentColor).forEach { col ->
                            Box(
                                Modifier.size(28.dp).clip(CircleShape).background(Color(col))
                                    .border(1.dp, Color.White, CircleShape)
                                    .clickable {
                                        onApplyColorToSelected(col)
                                        Toast.makeText(ctx, "Applied brand color", Toast.LENGTH_SHORT).show()
                                    }
                            )
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PixelLabFlatButton("Pick Logo", false, Modifier.weight(1f)) { logoPicker.launch("image/*") }
                        PixelLabFlatButton("Insert Logo", active.logoPath != null, Modifier.weight(1f)) {
                            active.logoPath?.let { onInsertLogo(it); onDismiss() }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PixelLabFlatButton("Save Kit", true, Modifier.weight(1f)) {
                            val updated = active.copy(
                                brandName = editName.ifBlank { "Brand" },
                                whatsappLink = editWa,
                                phoneNumber = editPhone.trim(),
                                instagramHandle = editIg.trim(),
                                injectIntoAi = editInjectAi
                            )
                            profiles = BrandKitManager.saveProfile(ctx, updated)
                            active = updated
                            Toast.makeText(ctx, "Brand Kit Saved!", Toast.LENGTH_SHORT).show()
                        }
                        PixelLabFlatButton("Attach WA Link", editWa.isNotBlank(), Modifier.weight(1f)) {
                            if (editWa.isNotBlank()) {
                                onAttachLinkToSelected(editWa)
                                onDismiss()
                            }
                        }
                    }
                }
            }
        }
    }
}

// 5. Offline 1-Tap Background Remover Dialog with Keep/Erase Touch Refinement + Undo + Edge Softness
@Composable
fun OfflineBgRemoveDialog(
    sourceBitmap: Bitmap,
    onApplyCutout: (Bitmap) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var feather by remember { mutableFloatStateOf(2.5f) }
    var resultBmp by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    // 0 = view, 1 = Keep (FG), 2 = Erase (BG)
    var refineMode by remember { mutableIntStateOf(0) }
    var brushSizeNorm by remember { mutableFloatStateOf(0.055f) }

    val hintW = 160
    val hintH = ((160f * sourceBitmap.height) / sourceBitmap.width.coerceAtLeast(1)).roundToInt().coerceIn(64, 240)
    var hintMask by remember(sourceBitmap) { mutableStateOf(ByteArray(hintW * hintH)) }
    val hintHistory = remember(sourceBitmap) { mutableStateListOf<ByteArray>() }

    fun paintHintPoint(nx: Float, ny: Float, mode: Int, workingMask: ByteArray) {
        if (mode != 1 && mode != 2) return
        val cx = (nx * hintW).toInt()
        val cy = (ny * hintH).toInt()
        val rad = (brushSizeNorm * maxOf(hintW, hintH)).roundToInt().coerceIn(2, 26)
        val r2 = rad * rad
        for (y in (cy - rad).coerceAtLeast(0)..(cy + rad).coerceAtMost(hintH - 1)) {
            val dy = y - cy
            for (x in (cx - rad).coerceAtLeast(0)..(cx + rad).coerceAtMost(hintW - 1)) {
                val dx = x - cx
                if (dx * dx + dy * dy <= r2) {
                    workingMask[y * hintW + x] = mode.toByte()
                }
            }
        }
    }

    fun runCutout(hints: ByteArray = hintMask) {
        scope.launch {
            busy = true
            val hasAny = hints.any { it.toInt() != 0 }
            val res = OfflineBgRemover.removeBackground(
                source = sourceBitmap,
                featherPx = feather,
                userMaskHints = if (hasAny) hints else null,
                maskHintW = hintW,
                maskHintH = hintH
            )
            busy = false
            res.onSuccess { resultBmp = it }
        }
    }

    LaunchedEffect(Unit) { runCutout() }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = false) {
        Box(
            Modifier.fillMaxSize().background(Color(0xAA000000)).windowInsetsPadding(WindowInsets.safeDrawing).padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(Modifier.fillMaxWidth().heightIn(max = 620.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto Remove BG + Refine", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    Text("✕", color = Color(0xFF94A3B8), fontSize = 16.sp, modifier = Modifier.clickable(onClick = onDismiss).padding(4.dp))
                }
                FlatHDivider()
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    var boxW by remember { mutableFloatStateOf(1f) }
                    var boxH by remember { mutableFloatStateOf(1f) }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(230.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1A1E28))
                            .onSizeChanged {
                                boxW = it.width.toFloat().coerceAtLeast(1f)
                                boxH = it.height.toFloat().coerceAtLeast(1f)
                            }
                            .pointerInput(refineMode, brushSizeNorm, sourceBitmap) {
                                if (refineMode == 0) return@pointerInput
                                detectDragGestures(
                                    onDragStart = { pos ->
                                        hintHistory.add(hintMask.copyOf())
                                        if (hintHistory.size > 20) hintHistory.removeAt(0)
                                        val next = hintMask.copyOf()
                                        paintHintPoint((pos.x / boxW).coerceIn(0f, 1f), (pos.y / boxH).coerceIn(0f, 1f), refineMode, next)
                                        hintMask = next
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val next = hintMask.copyOf()
                                        paintHintPoint((change.position.x / boxW).coerceIn(0f, 1f), (change.position.y / boxH).coerceIn(0f, 1f), refineMode, next)
                                        hintMask = next
                                    },
                                    onDragEnd = { runCutout(hintMask) }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val show = resultBmp ?: sourceBitmap
                        if (!show.isRecycled) {
                            Image(show.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                        }
                        if (busy) {
                            Box(
                                Modifier.fillMaxSize().background(Color(0x66000000)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = Color(0xFF38BDF8), strokeWidth = 2.5.dp)
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PixelLabFlatButton("Keep", refineMode == 1, Modifier.weight(1f)) {
                            refineMode = if (refineMode == 1) 0 else 1
                        }
                        PixelLabFlatButton("Erase", refineMode == 2, Modifier.weight(1f)) {
                            refineMode = if (refineMode == 2) 0 else 2
                        }
                        PixelLabFlatButton("Undo", hintHistory.isNotEmpty(), Modifier.weight(1f)) {
                            if (hintHistory.isNotEmpty()) {
                                val prev = hintHistory.removeAt(hintHistory.lastIndex)
                                hintMask = prev
                                runCutout(prev)
                            }
                        }
                    }

                    Text("Edge Softness: ${String.format(java.util.Locale.US, "%.1f", feather)} px", color = Color(0xFFCBD5E1), fontSize = 11.sp)
                    Slider(value = feather, onValueChange = { feather = it }, valueRange = 0f..10f, onValueChangeFinished = { runCutout() })
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PixelLabFlatButton(if (busy) "Processing..." else "Re-Run", !busy, Modifier.weight(1f)) { runCutout() }
                        PixelLabFlatButton("Apply ✓", resultBmp != null && !busy, Modifier.weight(1f)) {
                            resultBmp?.let { onApplyCutout(it); onDismiss() }
                        }
                    }
                }
            }
        }
    }
}
