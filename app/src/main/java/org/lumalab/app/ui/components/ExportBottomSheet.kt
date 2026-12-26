package org.lumalab.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.lumalab.app.R
import org.lumalab.app.engine.BitmapUtils
import org.lumalab.app.engine.PdfSizeTarget
import org.lumalab.app.model.ExportCategory
import org.lumalab.app.model.ExportFormat
import org.lumalab.app.model.ExportPageScope
import org.lumalab.app.model.ExportQuality
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.icons.PixelLabIcon
import org.lumalab.app.ui.theme.FlatHDivider
import org.lumalab.app.ui.theme.LumaColors
import org.lumalab.app.ui.theme.PixelLabDialogBox
import org.lumalab.app.ui.theme.PixelLabFlatButton
import kotlin.math.roundToInt

@Composable
fun ExportBottomSheet(
    projectName: String,
    canvasWidth: Int,
    canvasHeight: Int,
    pageCount: Int = 1,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onShare: (ExportFormat, Int, Int, String, ExportPageScope, String, Boolean, Int, String, Long?, Boolean, Int, Boolean) -> Unit,
    onExport: (ExportFormat, Int, Int, String, ExportPageScope, String, Boolean, Int, String, Long?, Boolean, Int, Boolean) -> Unit
) {
    var selectedCategory by remember { mutableStateOf(ExportCategory.IMAGE) }
    var selectedFormat by remember { mutableStateOf(ExportFormat.PNG) }
    var selectedQuality by remember { mutableStateOf(ExportQuality.HIGH) }
    var compressionQuality by remember { mutableIntStateOf(95) }
    var transparentBg by remember { mutableStateOf(false) }
    var outlineText by remember { mutableStateOf(true) }
    var dpi by remember { mutableIntStateOf(300) }
    var colorMode by remember { mutableStateOf("RGB") }
    var pdfSizeTarget by remember { mutableStateOf(PdfSizeTarget.FULL) }
    var showBleedCropMarks by remember { mutableStateOf(false) }
    var pageScope by remember(pageCount) {
        mutableStateOf(if (pageCount > 1) ExportPageScope.ALL_PAGES else ExportPageScope.CURRENT_PAGE)
    }
    var customRange by remember(pageCount) { mutableStateOf("1-$pageCount") }
    var showQualityMenu by remember { mutableStateOf(false) }

    var customFileNameEnabled by remember { mutableStateOf(false) }
    var fileName by remember {
        mutableStateOf(
            projectName.trim().ifBlank { "LumaLab_Art" }.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        )
    }
    var aspectLocked by remember { mutableStateOf(true) }

    val maxDimLimit = when (selectedFormat) {
        ExportFormat.PSB -> 16384
        else -> 8192
    }

    fun resolveProportionalDims(scale: Float, capDim: Int = maxDimLimit): Pair<Int, Int> {
        val safeW = canvasWidth.coerceAtLeast(1)
        val safeH = canvasHeight.coerceAtLeast(1)
        val rawW = (safeW * scale).coerceAtLeast(1f)
        val rawH = (safeH * scale).coerceAtLeast(1f)
        val capRatio = minOf(1f, capDim.toFloat() / maxOf(rawW, rawH))
        val outW = (rawW * capRatio).roundToInt().coerceAtLeast(1)
        val outH = (rawH * capRatio).roundToInt().coerceAtLeast(1)
        return outW to outH
    }

    fun resolvePresetDims(q: ExportQuality, capDim: Int = maxDimLimit): Pair<Int, Int> {
        val safeW = canvasWidth.coerceAtLeast(1)
        val safeH = canvasHeight.coerceAtLeast(1)
        val targetLong = q.targetLongEdge ?: return resolveProportionalDims(q.scale, capDim)
        val cappedLong = minOf(targetLong, capDim)
        return if (q == ExportQuality.ULTRA_4X) {
            val rawW = (safeW * q.scale).coerceAtLeast(1f)
            val rawH = (safeH * q.scale).coerceAtLeast(1f)
            val capRatio = minOf(1f, cappedLong.toFloat() / maxOf(rawW, rawH))
            (rawW * capRatio).roundToInt().coerceAtLeast(1) to (rawH * capRatio).roundToInt().coerceAtLeast(1)
        } else {
            val scaleToLong = cappedLong.toFloat() / maxOf(safeW, safeH).toFloat()
            (safeW * scaleToLong).roundToInt().coerceAtLeast(1) to (safeH * scaleToLong).roundToInt().coerceAtLeast(1)
        }
    }

    val initialDims = remember(canvasWidth, canvasHeight) {
        resolvePresetDims(ExportQuality.HIGH, maxDimLimit)
    }
    var widthText by remember { mutableStateOf(initialDims.first.toString()) }
    var heightText by remember { mutableStateOf(initialDims.second.toString()) }

    fun applyQuality(q: ExportQuality, capDim: Int = maxDimLimit) {
        selectedQuality = q
        if (q != ExportQuality.CUSTOM) {
            val (outW, outH) = resolvePresetDims(q, capDim)
            widthText = outW.toString()
            heightText = outH.toString()
        }
    }

    val categoryFormats = remember(selectedCategory) {
        ExportFormat.entries.filter { it.category == selectedCategory }
    }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            PixelLabDialogBox(modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PixelLabIcon(R.drawable.pl_action_save, null, Color.White, Modifier.size(18.dp))
                        Text("Export As", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(modifier = Modifier.size(28.dp).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                            PixelLabIcon(R.drawable.pl_cancel, "Close", LumaColors.TextSecondary, Modifier.size(14.dp))
                        }
                    }
                }
                FlatHDivider()

                // 3 Category Tabs: Image | Vector & Print | Project & Layers
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0D0D0D))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExportCategory.entries.forEach { cat ->
                        val active = selectedCategory == cat
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (active) Color(0xFF262626) else Color(0xFF1A1A1A))
                                .border(1.dp, if (active) Color(0xFF737373) else Color(0xFF2A2A2A), RoundedCornerShape(6.dp))
                                .clickable {
                                    selectedCategory = cat
                                    if (selectedFormat.category != cat) {
                                        selectedFormat = ExportFormat.entries.first { it.category == cat }
                                        if (selectedFormat == ExportFormat.CMYK_PDF) colorMode = "CMYK"
                                    }
                                }
                                .padding(vertical = 7.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = cat.label,
                                color = if (active) Color.White else LumaColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
                FlatHDivider()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Format selector chips
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Format (${selectedFormat.extension.uppercase()})", color = LumaColors.TextSecondary, fontSize = 11.5.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            categoryFormats.forEach { fmt ->
                                val active = selectedFormat == fmt
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) Color(0xFF262626) else LumaColors.SubtleBox)
                                        .border(1.dp, if (active) Color.White else LumaColors.Divider, RoundedCornerShape(6.dp))
                                        .clickable {
                                        selectedFormat = fmt
                                        colorMode = if (fmt == ExportFormat.CMYK_PDF) "CMYK" else if (fmt !in listOf(ExportFormat.PDF, ExportFormat.TIFF)) "RGB" else colorMode
                                        if (selectedQuality != ExportQuality.CUSTOM) {
                                            val newCap = if (fmt == ExportFormat.PSB) 16384 else 8192
                                            applyQuality(selectedQuality, newCap)
                                        }
                                    }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (fmt == ExportFormat.PNG) ".PNG (Transparent)" else ".${fmt.label}",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    // Prominent Export Document / Design quick selector (.llp, .psd, .pdf, .svg, .pptx, .docx)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Export Document / Design", color = LumaColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        val docDesignFormats = listOf(
                            ExportFormat.LLP,
                            ExportFormat.PSD,
                            ExportFormat.PDF,
                            ExportFormat.SVG,
                            ExportFormat.PPTX,
                            ExportFormat.DOCX
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            docDesignFormats.forEach { fmt ->
                                val active = selectedFormat == fmt
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) Color(0xFF262626) else Color(0xFF141414))
                                        .border(1.dp, if (active) Color.White else Color(0xFF333333), RoundedCornerShape(6.dp))
                                        .clickable {
                                            selectedCategory = fmt.category
                                            selectedFormat = fmt
                                            colorMode = "RGB"
                                            if (selectedQuality != ExportQuality.CUSTOM) {
                                                applyQuality(selectedQuality, 8192)
                                            }
                                        }
                                        .padding(horizontal = 11.dp, vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = ".${fmt.label}",
                                        color = Color.White,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    if (selectedFormat == ExportFormat.PNG || selectedFormat == ExportFormat.WEBP) {
                        PixelLabToggleRow("Transparent Background", transparentBg) {
                            transparentBg = it
                        }
                    }

                    if (selectedFormat == ExportFormat.JPEG || selectedFormat == ExportFormat.WEBP) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            PixelLabSlider(
                                label = "${selectedFormat.label} Quality ($compressionQuality%)",
                                value = compressionQuality.toFloat(),
                                valueRange = 10f..100f,
                                displayValue = "$compressionQuality%",
                                allowUnboundedInput = false
                            ) {
                                compressionQuality = it.roundToInt().coerceIn(10, 100)
                            }
                        }
                    }

                    // Multi-page scope when > 1 page
                    if (pageCount > 1) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Page Scope ($pageCount pages)", color = LumaColors.TextSecondary, fontSize = 12.sp)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ExportPageScope.entries.forEach { sc ->
                                    PixelLabFlatButton(
                                        text = when (sc) {
                                            ExportPageScope.ALL_PAGES -> "All"
                                            ExportPageScope.CURRENT_PAGE -> "Current"
                                            ExportPageScope.CUSTOM_RANGE -> "Range"
                                        },
                                        active = pageScope == sc,
                                        modifier = Modifier.weight(1f),
                                        icon = LumaLabIcons.PagesIcon
                                    ) { pageScope = sc }
                                }
                            }
                            if (pageScope == ExportPageScope.CUSTOM_RANGE) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text("Page Range (e.g. 1-$pageCount or 1,3-4)", color = LumaColors.TextMuted, fontSize = 10.sp)
                                    BasicTextField(
                                        value = customRange,
                                        onValueChange = { customRange = it },
                                        singleLine = true,
                                        textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                                        cursorBrush = SolidColor(LumaColors.AccentBlue),
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                    )
                                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(LumaColors.AccentBlue))
                                }
                            }
                        }
                    }

                    // Quality / Resolution presets
                    if (selectedFormat !in listOf(ExportFormat.LLP, ExportFormat.LUMA, ExportFormat.PLP, ExportFormat.PST)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Quality / Scale", color = LumaColors.TextSecondary, fontSize = 12.sp)
                            Box {
                                Row(
                                    modifier = Modifier
                                        .width(160.dp)
                                        .background(LumaColors.SubtleBox)
                                        .border(1.dp, LumaColors.Divider)
                                        .clickable { showQualityMenu = true }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(selectedQuality.label, color = Color.White, fontSize = 11.5.sp, maxLines = 1)
                                    Icon(LumaLabIcons.ArrowDown, null, tint = LumaColors.TextSecondary, modifier = Modifier.size(14.dp))
                                }
                                DropdownMenu(
                                    expanded = showQualityMenu,
                                    onDismissRequest = { showQualityMenu = false },
                                    containerColor = LumaColors.PureBlack
                                ) {
                                    ExportQuality.entries.forEach { q ->
                                        val itemLabel = if (q == ExportQuality.CUSTOM) {
                                            q.label
                                        } else {
                                            val (pw, ph) = resolvePresetDims(q, maxDimLimit)
                                            "${q.label}  (${pw}×${ph})"
                                        }
                                        DropdownMenuItem(
                                            text = { Text(itemLabel, color = Color.White, fontSize = 12.sp) },
                                            leadingIcon = { PixelLabIcon(R.drawable.pl_resize_image, null, Color.White, Modifier.size(15.dp)) },
                                            onClick = { applyQuality(q); showQualityMenu = false }
                                        )
                                    }
                                }
                            }
                        }

                        // Width & Height inputs with Aspect-Ratio Lock
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Width (px)", color = LumaColors.TextMuted, fontSize = 11.sp)
                                BasicTextField(
                                    value = widthText,
                                    onValueChange = { raw ->
                                        val clean = raw.filter { ch -> ch.isDigit() }
                                        widthText = clean
                                        selectedQuality = ExportQuality.CUSTOM
                                        if (aspectLocked) {
                                            val w = clean.toIntOrNull()
                                            if (w != null && w > 0) {
                                                val h = ((w.toFloat() / canvasWidth.coerceAtLeast(1)) * canvasHeight.coerceAtLeast(1))
                                                    .roundToInt().coerceAtLeast(1)
                                                heightText = h.toString()
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                    cursorBrush = SolidColor(LumaColors.AccentBlue),
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                )
                                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(LumaColors.AccentBlue))
                            }
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (aspectLocked) Color(0xFF262626) else Color(0xFF1A1A1A))
                                    .border(1.dp, if (aspectLocked) Color(0xFF737373) else LumaColors.Divider, RoundedCornerShape(6.dp))
                                    .clickable { aspectLocked = !aspectLocked },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (aspectLocked) LumaLabIcons.Lock else LumaLabIcons.Unlock,
                                    contentDescription = if (aspectLocked) "Aspect Locked" else "Aspect Unlocked",
                                    tint = if (aspectLocked) LumaColors.AccentBlue else LumaColors.TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Height (px)", color = LumaColors.TextMuted, fontSize = 11.sp)
                                BasicTextField(
                                    value = heightText,
                                    onValueChange = { raw ->
                                        val clean = raw.filter { ch -> ch.isDigit() }
                                        heightText = clean
                                        selectedQuality = ExportQuality.CUSTOM
                                        if (aspectLocked) {
                                            val h = clean.toIntOrNull()
                                            if (h != null && h > 0) {
                                                val w = ((h.toFloat() / canvasHeight.coerceAtLeast(1)) * canvasWidth.coerceAtLeast(1))
                                                    .roundToInt().coerceAtLeast(1)
                                                widthText = w.toString()
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                    cursorBrush = SolidColor(LumaColors.AccentBlue),
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                )
                                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(LumaColors.AccentBlue))
                            }
                        }

                        // Live proportional dimension & megapixel readout
                        val previewW = (widthText.toIntOrNull() ?: canvasWidth).coerceAtLeast(1)
                        val previewH = (heightText.toIntOrNull() ?: canvasHeight).coerceAtLeast(1)
                        val (effW, effH) = if (aspectLocked || selectedQuality != ExportQuality.CUSTOM) {
                            val ratioCap = minOf(1f, maxDimLimit.toFloat() / maxOf(previewW, previewH).toFloat())
                            (previewW * ratioCap).roundToInt().coerceAtLeast(1) to (previewH * ratioCap).roundToInt().coerceAtLeast(1)
                        } else {
                            previewW.coerceIn(16, maxDimLimit) to previewH.coerceIn(16, maxDimLimit)
                        }
                        val mp = (effW.toLong() * effH.toLong()) / 1_000_000.0
                        Text(
                            text = "Output: ${effW} × ${effH} px  •  ${String.format(java.util.Locale.US, "%.1f", mp)} MP",
                            color = Color(0xFFE5E5E5),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (selectedFormat == ExportFormat.EPS || selectedFormat == ExportFormat.AI) {
                        PixelLabToggleRow("Outline Text (Convert Fonts to Curves)", outlineText) {
                            outlineText = it
                        }
                    }

                    if (selectedFormat in listOf(ExportFormat.PSD, ExportFormat.PSB, ExportFormat.EPS, ExportFormat.AI, ExportFormat.PDF, ExportFormat.CMYK_PDF, ExportFormat.TIFF)) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Document Resolution ($dpi DPI)", color = LumaColors.TextSecondary, fontSize = 11.5.sp)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(72, 150, 300, 600).forEach { optDpi ->
                                    PixelLabFlatButton("$optDpi DPI", dpi == optDpi, Modifier.weight(1f)) { dpi = optDpi }
                                }
                            }
                        }
                    }

                    if (selectedFormat in listOf(ExportFormat.PDF, ExportFormat.CMYK_PDF, ExportFormat.TIFF)) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Print Color Profile", color = LumaColors.TextSecondary, fontSize = 11.5.sp)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val forceCmyk = selectedFormat == ExportFormat.CMYK_PDF
                                PixelLabFlatButton("RGB (Digital)", !forceCmyk && colorMode == "RGB", Modifier.weight(1f)) {
                                    if (!forceCmyk) colorMode = "RGB"
                                }
                                PixelLabFlatButton("CMYK (Print)", forceCmyk || colorMode == "CMYK", Modifier.weight(1f)) {
                                    colorMode = "CMYK"
                                }
                            }
                        }
                    }

                    if (selectedFormat == ExportFormat.PDF || selectedFormat == ExportFormat.CMYK_PDF) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Smart PDF Size Target", color = LumaColors.TextSecondary, fontSize = 11.5.sp)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                PdfSizeTarget.entries.forEach { target ->
                                    PixelLabFlatButton(target.label, pdfSizeTarget == target, Modifier.weight(1f)) {
                                        pdfSizeTarget = target
                                    }
                                }
                            }
                        }
                        PixelLabToggleRow("Include Bleed & Crop Marks", showBleedCropMarks) {
                            showBleedCropMarks = it
                        }
                    }

                    PixelLabToggleRow("Custom File Name", customFileNameEnabled) {
                        customFileNameEnabled = it
                    }
                    if (customFileNameEnabled) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text("File Name", color = LumaColors.TextMuted, fontSize = 11.sp)
                            BasicTextField(
                                value = fileName,
                                onValueChange = { fileName = it },
                                singleLine = true,
                                textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                cursorBrush = SolidColor(LumaColors.AccentBlue),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            )
                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(LumaColors.AccentBlue))
                        }
                    }
                }

                FlatHDivider()
                // Pinned bottom actions above navigationBarsPadding()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val rawW = (widthText.toIntOrNull() ?: canvasWidth).coerceAtLeast(16)
                    val rawH = (heightText.toIntOrNull() ?: canvasHeight).coerceAtLeast(16)
                    val (resolvedW, resolvedH) = if (aspectLocked || selectedQuality != ExportQuality.CUSTOM) {
                        val capRatio = minOf(1f, maxDimLimit.toFloat() / maxOf(rawW, rawH).toFloat())
                        (rawW * capRatio).roundToInt().coerceAtLeast(1) to (rawH * capRatio).roundToInt().coerceAtLeast(1)
                    } else {
                        rawW.coerceIn(16, maxDimLimit) to rawH.coerceIn(16, maxDimLimit)
                    }
                    val resolvedName = if (customFileNameEnabled) fileName else "LumaLab_${System.currentTimeMillis()}"

                    val effectiveColorMode = if (selectedFormat == ExportFormat.CMYK_PDF) "CMYK" else colorMode

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF262626))
                            .border(1.dp, Color(0xFF737373), RoundedCornerShape(6.dp))
                            .clickable(enabled = !isBusy) {
                                onExport(selectedFormat, resolvedW, resolvedH, resolvedName, pageScope, customRange, outlineText, dpi, effectiveColorMode, pdfSizeTarget.maxBytes, showBleedCropMarks, compressionQuality, transparentBg)
                            },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PixelLabIcon(R.drawable.pl_action_save, null, Color.White, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isBusy) "EXPORTING..." else "SAVE TO LUMALAB",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier
                            .width(100.dp)
                            .height(42.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(LumaColors.SubtleBox)
                            .border(1.dp, LumaColors.Divider, RoundedCornerShape(6.dp))
                            .clickable(enabled = !isBusy) {
                                onShare(selectedFormat, resolvedW, resolvedH, resolvedName, pageScope, customRange, outlineText, dpi, effectiveColorMode, pdfSizeTarget.maxBytes, showBleedCropMarks, compressionQuality, transparentBg)
                            },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PixelLabIcon(R.drawable.pl_ic_share, null, Color.White, Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("SHARE", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
