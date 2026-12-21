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
    onShare: (ExportFormat, Int, Int, String, ExportPageScope, String, Boolean, Int, String) -> Unit,
    onExport: (ExportFormat, Int, Int, String, ExportPageScope, String, Boolean, Int, String) -> Unit
) {
    var selectedCategory by remember { mutableStateOf(ExportCategory.IMAGE) }
    var selectedFormat by remember { mutableStateOf(ExportFormat.PNG) }
    var selectedQuality by remember { mutableStateOf(ExportQuality.HIGH) }
    var outlineText by remember { mutableStateOf(true) }
    var dpi by remember { mutableIntStateOf(300) }
    var colorMode by remember { mutableStateOf("RGB") }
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
    var widthText by remember { mutableStateOf((canvasWidth * selectedQuality.scale).roundToInt().toString()) }
    var heightText by remember { mutableStateOf((canvasHeight * selectedQuality.scale).roundToInt().toString()) }

    fun applyQuality(q: ExportQuality) {
        selectedQuality = q
        if (q != ExportQuality.CUSTOM) {
            widthText = (canvasWidth * q.scale).roundToInt().coerceIn(64, 4096).toString()
            heightText = (canvasHeight * q.scale).roundToInt().coerceIn(64, 4096).toString()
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
                        PixelLabIcon(R.drawable.pl_action_save, null, Color(0xFF2680EB), Modifier.size(18.dp))
                        Text("Export As", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(modifier = Modifier.size(28.dp).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                        PixelLabIcon(R.drawable.pl_cancel, "Close", LumaColors.TextSecondary, Modifier.size(14.dp))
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
                                .background(if (active) Color(0xFF2680EB) else Color(0xFF1A1A1A))
                                .border(1.dp, if (active) Color(0xFF2680EB) else Color(0xFF2A2A2A), RoundedCornerShape(6.dp))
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
                                        .background(if (active) Color(0xFF2680EB) else LumaColors.SubtleBox)
                                        .border(1.dp, if (active) Color(0xFF38BDF8) else LumaColors.Divider, RoundedCornerShape(6.dp))
                                        .clickable {
                                        selectedFormat = fmt
                                        colorMode = if (fmt == ExportFormat.CMYK_PDF) "CMYK" else if (fmt !in listOf(ExportFormat.PDF, ExportFormat.TIFF)) "RGB" else colorMode
                                    }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = ".${fmt.label}",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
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
                    if (selectedFormat != ExportFormat.PLP) {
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
                                    val multStr = if (selectedQuality == ExportQuality.CUSTOM) "" else " (${selectedQuality.scale.let { if (it == it.toInt().toFloat()) "${it.toInt()}x" else "${it}x" }})"
                                    Text("${selectedQuality.label}$multStr", color = Color.White, fontSize = 12.sp)
                                    Icon(LumaLabIcons.ArrowDown, null, tint = LumaColors.TextSecondary, modifier = Modifier.size(14.dp))
                                }
                                DropdownMenu(
                                    expanded = showQualityMenu,
                                    onDismissRequest = { showQualityMenu = false },
                                    containerColor = LumaColors.PureBlack
                                ) {
                                    ExportQuality.entries.forEach { q ->
                                        DropdownMenuItem(
                                            text = { Text(q.label, color = Color.White, fontSize = 12.sp) },
                                            leadingIcon = { PixelLabIcon(R.drawable.pl_resize_image, null, Color.White, Modifier.size(15.dp)) },
                                            onClick = { applyQuality(q); showQualityMenu = false }
                                        )
                                    }
                                }
                            }
                        }

                        // Width & Height inputs
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Width (px)", color = LumaColors.TextMuted, fontSize = 11.sp)
                                BasicTextField(
                                    value = widthText,
                                    onValueChange = {
                                        widthText = it.filter { ch -> ch.isDigit() }
                                        selectedQuality = ExportQuality.CUSTOM
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                    cursorBrush = SolidColor(LumaColors.AccentBlue),
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                )
                                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(LumaColors.AccentBlue))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Height (px)", color = LumaColors.TextMuted, fontSize = 11.sp)
                                BasicTextField(
                                    value = heightText,
                                    onValueChange = {
                                        heightText = it.filter { ch -> ch.isDigit() }
                                        selectedQuality = ExportQuality.CUSTOM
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
                    val maxDimLimit = if (selectedFormat == ExportFormat.PSB) 16384 else 4096
                    val resolvedW = widthText.toIntOrNull()?.coerceIn(64, maxDimLimit) ?: canvasWidth
                    val resolvedH = heightText.toIntOrNull()?.coerceIn(64, maxDimLimit) ?: canvasHeight
                    val resolvedName = if (customFileNameEnabled) fileName else "LumaLab_${System.currentTimeMillis()}"

                    val effectiveColorMode = if (selectedFormat == ExportFormat.CMYK_PDF) "CMYK" else colorMode

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(LumaColors.SliderBlue)
                            .clickable(enabled = !isBusy) {
                                onExport(selectedFormat, resolvedW, resolvedH, resolvedName, pageScope, customRange, outlineText, dpi, effectiveColorMode)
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
                                onShare(selectedFormat, resolvedW, resolvedH, resolvedName, pageScope, customRange, outlineText, dpi, effectiveColorMode)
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
