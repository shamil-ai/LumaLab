package org.lumalab.app.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.lumalab.app.R
import org.lumalab.app.model.GradientConfig
import org.lumalab.app.model.GradientStop
import org.lumalab.app.model.GradientType
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.icons.PixelLabIcon
import org.lumalab.app.ui.theme.FlatHDivider
import org.lumalab.app.ui.theme.LumaColors
import org.lumalab.app.ui.theme.PixelLabDialogBox
import org.lumalab.app.ui.theme.PixelLabRedCapHeader
import java.util.Locale
import kotlin.math.*

data class EyedropperSource(
    val id: String,
    val label: String,
    val loadBitmap: () -> Bitmap?
)

/**
 * Full-Screen PixelLab Color Picker Dialog (#000000):
 * - Top centered live color preview circle
 * - `─── Color Picker Dialog ───` header line with red end caps
 * - `#RRGGBB - (A,R,G,B)` readout on left + `[Eyedropper]` and `[Pencil Hex Input]` square buttons on right
 * - Large smooth circular HSV Color Wheel filling screen width with hollow circular ring
 * - 3 full-width horizontal gradient bars: Hue/Saturation tint, Brightness/Value, Checkered Alpha
 * - Bottom-right CANCEL / OK
 */
private enum class ColorPickerMode(val label: String) {
    HSV_WHEEL("HSV Wheel"),
    RGB("RGB"),
    CMYK("CMYK Print")
}

private fun rgbToCmyk(rInt: Int, gInt: Int, bInt: Int): FloatArray {
    val r = rInt.coerceIn(0, 255) / 255f
    val g = gInt.coerceIn(0, 255) / 255f
    val b = bInt.coerceIn(0, 255) / 255f
    val k = 1f - maxOf(r, maxOf(g, b))
    if (k >= 0.999f) return floatArrayOf(0f, 0f, 0f, 100f)
    val denom = (1f - k).coerceAtLeast(1e-4f)
    val c = ((1f - r - k) / denom).coerceIn(0f, 1f) * 100f
    val m = ((1f - g - k) / denom).coerceIn(0f, 1f) * 100f
    val y = ((1f - b - k) / denom).coerceIn(0f, 1f) * 100f
    return floatArrayOf(c, m, y, k * 100f)
}

private fun cmykToArgbInt(cPct: Float, mPct: Float, yPct: Float, kPct: Float, alphaFraction: Float): Int {
    val c = (cPct / 100f).coerceIn(0f, 1f)
    val m = (mPct / 100f).coerceIn(0f, 1f)
    val y = (yPct / 100f).coerceIn(0f, 1f)
    val k = (kPct / 100f).coerceIn(0f, 1f)
    val r = ((1f - c) * (1f - k) * 255f).roundToInt().coerceIn(0, 255)
    val g = ((1f - m) * (1f - k) * 255f).roundToInt().coerceIn(0, 255)
    val b = ((1f - y) * (1f - k) * 255f).roundToInt().coerceIn(0, 255)
    val a = (alphaFraction.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
    return AndroidColor.argb(a, r, g, b)
}

/** Approximates SWOP/FOGRA offset print gamut from CMYK ink coverage. */
private fun simulateCmykPrintPreview(cPct: Float, mPct: Float, yPct: Float, kPct: Float, alphaFraction: Float): Int {
    val c = (cPct / 100f).coerceIn(0f, 1f)
    val m = (mPct / 100f).coerceIn(0f, 1f)
    val y = (yPct / 100f).coerceIn(0f, 1f)
    val k = (kPct / 100f).coerceIn(0f, 1f)
    // Simulate coated paper absorption & subtractive ink impurities (warm paper base + ink cross-absorption)
    val cMat = 0.88f * c + 0.08f * m + 0.02f * y
    val mMat = 0.06f * c + 0.86f * m + 0.07f * y
    val yMat = 0.03f * c + 0.08f * m + 0.88f * y
    val r = ((1f - cMat.coerceIn(0f, 1f)) * (1f - k * 0.94f) * 250f).roundToInt().coerceIn(12, 250)
    val g = ((1f - mMat.coerceIn(0f, 1f)) * (1f - k * 0.94f) * 249f).roundToInt().coerceIn(12, 249)
    val b = ((1f - yMat.coerceIn(0f, 1f)) * (1f - k * 0.94f) * 245f).roundToInt().coerceIn(12, 245)
    val a = (alphaFraction.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
    return AndroidColor.argb(a, r, g, b)
}

@Composable
fun CustomColorPickerDialog(
    initialColor: Int,
    onRequestEyedropperBitmap: (() -> Bitmap?)? = null,
    onRequestEyedropperSources: (() -> List<EyedropperSource>)? = null,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val initHsv = remember(initialColor) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialColor, it) }
    }
    var hue by remember { mutableFloatStateOf(initHsv[0]) }
    var sat by remember { mutableFloatStateOf(initHsv[1]) }
    var bri by remember { mutableFloatStateOf(initHsv[2]) }
    var alpha by remember { mutableFloatStateOf(((initialColor ushr 24) and 0xFF) / 255f) }
    var pickerMode by remember { mutableStateOf(ColorPickerMode.HSV_WHEEL) }

    val currentColor = remember(hue, sat, bri, alpha) {
        val aInt = (alpha * 255f).roundToInt().coerceIn(0, 255)
        AndroidColor.HSVToColor(aInt, floatArrayOf(hue, sat, bri))
    }

    val aInt = (currentColor ushr 24) and 0xFF
    val rInt = (currentColor ushr 16) and 0xFF
    val gInt = (currentColor ushr 8) and 0xFF
    val bInt = currentColor and 0xFF
    val cmykVals = remember(rInt, gInt, bInt) { rgbToCmyk(rInt, gInt, bInt) }
    val printGamutColor = remember(cmykVals[0], cmykVals[1], cmykVals[2], cmykVals[3], alpha) {
        simulateCmykPrintPreview(cmykVals[0], cmykVals[1], cmykVals[2], cmykVals[3], alpha)
    }

    fun applyArgb(argb: Int) {
        val arr = FloatArray(3)
        AndroidColor.colorToHSV(argb, arr)
        hue = arr[0]; sat = arr[1]; bri = arr[2]
        alpha = ((argb ushr 24) and 0xFF) / 255f
    }

    val hexPart = if (aInt < 255) {
        String.format(Locale.US, "#%02X%02X%02X%02X", aInt, rInt, gInt, bInt)
    } else {
        String.format(Locale.US, "#%02X%02X%02X", rInt, gInt, bInt)
    }
    val readoutText = if (pickerMode == ColorPickerMode.CMYK) {
        String.format(
            Locale.US,
            "CMYK(%d%%, %d%%, %d%%, %d%%) • %s",
            cmykVals[0].roundToInt(),
            cmykVals[1].roundToInt(),
            cmykVals[2].roundToInt(),
            cmykVals[3].roundToInt(),
            hexPart
        )
    } else {
        "$hexPart - ($aInt,$rInt,$gInt,$bInt)"
    }

    var showHexInputDialog by remember { mutableStateOf(false) }
    var showEyedropper by remember { mutableStateOf(false) }

    val pureHueColor = remember(hue) {
        Color(AndroidColor.HSVToColor(255, floatArrayOf(hue, 1f, 1f)))
    }
    val fullBriColor = remember(hue, sat) {
        Color(AndroidColor.HSVToColor(255, floatArrayOf(hue, sat, 1f)))
    }
    val opaqueColor = remember(hue, sat, bri) {
        Color(AndroidColor.HSVToColor(255, floatArrayOf(hue, sat, bri)))
    }

    val hasEyedropper = onRequestEyedropperSources != null || onRequestEyedropperBitmap != null

    LumaFullScreenScaffoldOverlay(
        onBack = onDismiss,
        confirmOnBack = true,
        containerColor = LumaColors.PureBlack,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LumaColors.PureBlack)
                    .padding(horizontal = 16.dp)
            ) {
                Spacer(modifier = Modifier.height(4.dp))
                // Top centered live color preview circle (+ Print-Gamut preview circle when CMYK active)
                Row(
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .border(1.dp, Color(0xFF555555), CircleShape)
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCheckerboard(8.dp.toPx())
                            drawCircle(Color(currentColor))
                        }
                    }
                    if (pickerMode == ColorPickerMode.CMYK) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, Color.White, CircleShape)
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    drawCheckerboard(6.dp.toPx())
                                    drawCircle(Color(printGamutColor))
                                }
                            }
                            Text("Print Gamut", color = Color(0xFF94A3B8), fontSize = 9.sp)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                // Mode Tabs: HSV Wheel | RGB | CMYK Print
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF121215), RoundedCornerShape(6.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ColorPickerMode.entries.forEach { m ->
                        val active = pickerMode == m
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) Color(0xFF262626) else Color.Transparent)
                                .border(1.dp, if (active) Color(0xFF737373) else Color.Transparent, RoundedCornerShape(4.dp))
                                .clickable { pickerMode = m }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = m.label,
                                color = if (active) Color.White else Color(0xFF94A3B8),
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                PixelLabRedCapHeader("Color Picker Dialog", modifier = Modifier.padding(horizontal = 0.dp))
                // Hex + ARGB readout on left + Eyedropper & Pencil Hex Input on right
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = readoutText,
                        color = Color(0xFFE0E0E0),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasEyedropper) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                                    .background(Color(0xFF1A1A1A))
                                    .clickable { showEyedropper = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = LumaLabIcons.TrueEyedropper,
                                    contentDescription = "Eyedropper",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                                .background(Color(0xFF1A1A1A))
                                .clickable { showHexInputDialog = true },
                            contentAlignment = Alignment.Center
                        ) {
                            PixelLabIcon(
                                resId = R.drawable.pl_controls_edit,
                                contentDescription = "Hex Input",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LumaColors.PureBlack)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (pickerMode == ColorPickerMode.HSV_WHEEL) {
                    ColorPickerGradientBar(
                        fraction = sat,
                        colors = listOf(Color.White, pureHueColor),
                        checkered = false,
                        onFractionChange = { sat = it }
                    )
                    ColorPickerGradientBar(
                        fraction = bri,
                        colors = listOf(Color.Black, fullBriColor),
                        checkered = false,
                        onFractionChange = { bri = it }
                    )
                    ColorPickerGradientBar(
                        fraction = alpha,
                        colors = listOf(Color.Transparent, opaqueColor),
                        checkered = true,
                        onFractionChange = { alpha = it }
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("CANCEL", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.width(28.dp))
                    Box(
                        modifier = Modifier
                            .clickable { onConfirm(currentColor) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("OK", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    ) {
        when (pickerMode) {
            ColorPickerMode.HSV_WHEEL -> {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val wheelDim = minOf(maxWidth, maxHeight)
                    HueSaturationWheel(
                        hue = hue,
                        sat = sat,
                        onPick = { h, s ->
                            hue = h
                            sat = s
                        },
                        modifier = Modifier.size(wheelDim)
                    )
                }
            }
            ColorPickerMode.RGB -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PixelLabSlider(
                        label = "Red (R)",
                        value = rInt.toFloat(),
                        valueRange = 0f..255f,
                        displayValue = "$rInt",
                        nudgeStep = 1f,
                        allowUnboundedInput = true
                    ) { v ->
                        applyArgb(AndroidColor.argb(aInt, v.roundToInt().coerceIn(0, 255), gInt, bInt))
                    }
                    PixelLabSlider(
                        label = "Green (G)",
                        value = gInt.toFloat(),
                        valueRange = 0f..255f,
                        displayValue = "$gInt",
                        nudgeStep = 1f,
                        allowUnboundedInput = true
                    ) { v ->
                        applyArgb(AndroidColor.argb(aInt, rInt, v.roundToInt().coerceIn(0, 255), bInt))
                    }
                    PixelLabSlider(
                        label = "Blue (B)",
                        value = bInt.toFloat(),
                        valueRange = 0f..255f,
                        displayValue = "$bInt",
                        nudgeStep = 1f,
                        allowUnboundedInput = true
                    ) { v ->
                        applyArgb(AndroidColor.argb(aInt, rInt, gInt, v.roundToInt().coerceIn(0, 255)))
                    }
                    PixelLabSlider(
                        label = "Opacity (A)",
                        value = (alpha * 100f),
                        valueRange = 0f..100f,
                        displayValue = "${(alpha * 100f).roundToInt()}%",
                        nudgeStep = 2f,
                        allowUnboundedInput = true
                    ) { v ->
                        alpha = (v / 100f).coerceIn(0f, 1f)
                    }
                }
            }
            ColorPickerMode.CMYK -> {
                val cVal = cmykVals[0]
                val mVal = cmykVals[1]
                val yVal = cmykVals[2]
                val kVal = cmykVals[3]
                val totalInk = (cVal + mVal + yVal + kVal).roundToInt()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PixelLabSlider(
                        label = "Cyan (C)",
                        value = cVal,
                        valueRange = 0f..100f,
                        displayValue = "${cVal.roundToInt()}%",
                        nudgeStep = 1f,
                        allowUnboundedInput = true
                    ) { v ->
                        applyArgb(cmykToArgbInt(v, mVal, yVal, kVal, alpha))
                    }
                    PixelLabSlider(
                        label = "Magenta (M)",
                        value = mVal,
                        valueRange = 0f..100f,
                        displayValue = "${mVal.roundToInt()}%",
                        nudgeStep = 1f,
                        allowUnboundedInput = true
                    ) { v ->
                        applyArgb(cmykToArgbInt(cVal, v, yVal, kVal, alpha))
                    }
                    PixelLabSlider(
                        label = "Yellow (Y)",
                        value = yVal,
                        valueRange = 0f..100f,
                        displayValue = "${yVal.roundToInt()}%",
                        nudgeStep = 1f,
                        allowUnboundedInput = true
                    ) { v ->
                        applyArgb(cmykToArgbInt(cVal, mVal, v, kVal, alpha))
                    }
                    PixelLabSlider(
                        label = "Black Key (K)",
                        value = kVal,
                        valueRange = 0f..100f,
                        displayValue = "${kVal.roundToInt()}%",
                        nudgeStep = 1f,
                        allowUnboundedInput = true
                    ) { v ->
                        applyArgb(cmykToArgbInt(cVal, mVal, yVal, v, alpha))
                    }
                    PixelLabSlider(
                        label = "Opacity (A)",
                        value = (alpha * 100f),
                        valueRange = 0f..100f,
                        displayValue = "${(alpha * 100f).roundToInt()}%",
                        nudgeStep = 2f,
                        allowUnboundedInput = true
                    ) { v ->
                        alpha = (v / 100f).coerceIn(0f, 1f)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF14171F), RoundedCornerShape(8.dp))
                            .border(1.dp, Color(0xFF283044), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Total Ink Coverage: $totalInk%${if (totalInk > 300) " (High Ink)" else " (Print Safe)"}",
                            color = if (totalInk > 300) Color(0xFFFBBF24) else Color(0xFF34D399),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Match Gamut",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF262626))
                                .border(1.dp, Color(0xFF737373), RoundedCornerShape(4.dp))
                                .clickable { applyArgb(printGamutColor) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }

    if (showHexInputDialog) {
        HexColorInputDialog(
            initialHex = hexPart,
            onDismiss = { showHexInputDialog = false },
            onApplyColor = { parsed ->
                val arr = FloatArray(3)
                AndroidColor.colorToHSV(parsed, arr)
                hue = arr[0]; sat = arr[1]; bri = arr[2]
                alpha = ((parsed ushr 24) and 0xFF) / 255f
                showHexInputDialog = false
            }
        )
    }

    if (showEyedropper) {
        val sources = remember(onRequestEyedropperSources, onRequestEyedropperBitmap) {
            val fromSources = onRequestEyedropperSources?.invoke().orEmpty()
            if (fromSources.isNotEmpty()) fromSources
            else listOfNotNull(
                onRequestEyedropperBitmap?.let { fn -> EyedropperSource("canvas", "Canvas", fn) }
            )
        }
        if (sources.isNotEmpty()) {
            CanvasEyedropperDialog(
                sources = sources,
                onDismiss = { showEyedropper = false },
                onPickColor = { picked ->
                    val arr = FloatArray(3)
                    AndroidColor.colorToHSV(picked, arr)
                    hue = arr[0]; sat = arr[1]; bri = arr[2]
                    alpha = ((picked ushr 24) and 0xFF) / 255f
                    showEyedropper = false
                }
            )
        } else {
            showEyedropper = false
        }
    }
}

@Composable
private fun HexColorInputDialog(
    initialHex: String,
    onDismiss: () -> Unit,
    onApplyColor: (Int) -> Unit
) {
    var text by remember(initialHex) { mutableStateOf(initialHex) }
    val parsedColor = remember(text) {
        val clean = text.trim().removePrefix("#")
        if (clean.length == 6 || clean.length == 8) {
            runCatching {
                val c = AndroidColor.parseColor("#$clean")
                if (clean.length == 6) (0xFF shl 24) or (c and 0x00FFFFFF) else c
            }.getOrNull()
        } else null
    }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(modifier = Modifier.heightIn(max = 520.dp)) {
            Text(
                "Enter Hex Color",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(14.dp)
            )
            FlatHDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(parsedColor ?: 0xFF000000.toInt()))
                        .border(1.dp, Color.White, CircleShape)
                )
                Column(modifier = Modifier.weight(1f)) {
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it.uppercase() },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                        cursorBrush = SolidColor(LumaColors.AccentBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(LumaColors.AccentBlue)
                    )
                }
            }
            FlatHDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    PixelLabIcon(R.drawable.pl_cancel, null, LumaColors.TextSecondary, Modifier.size(13.dp))
                    Text("CANCEL", color = LumaColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Row(
                    modifier = Modifier
                        .clickable(enabled = parsedColor != null) {
                            parsedColor?.let(onApplyColor)
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val okCol = if (parsedColor != null) LumaColors.AccentBlue else LumaColors.TextMuted
                    PixelLabIcon(R.drawable.pl_done, null, okCol, Modifier.size(14.dp))
                    Text("OK", color = okCol, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            }
        }
    }
}

@Composable
private fun ColorPickerGradientBar(
    fraction: Float,
    colors: List<Color>,
    checkered: Boolean,
    onFractionChange: (Float) -> Unit
) {
    var barW by remember { mutableFloatStateOf(1f) }
    val clamped = fraction.coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .onSizeChanged { barW = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    val pad = 11.dp.toPx()
                    val span = (barW - pad * 2f).coerceAtLeast(1f)
                    onFractionChange(((pos.x - pad) / span).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val pad = 11.dp.toPx()
                    val span = (barW - pad * 2f).coerceAtLeast(1f)
                    onFractionChange(((change.position.x - pad) / span).coerceIn(0f, 1f))
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pad = 11.dp.toPx()
            val barH = 22.dp.toPx()
            val top = (size.height - barH) / 2f
            val barWidth = (size.width - pad * 2f).coerceAtLeast(1f)

            if (checkered) {
                drawCheckerboardRect(pad, top, barWidth, barH, 6.dp.toPx())
            }
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = colors,
                    startX = pad,
                    endX = pad + barWidth
                ),
                topLeft = Offset(pad, top),
                size = Size(barWidth, barH)
            )
            drawRect(
                color = Color(0xFFAAAAAA),
                topLeft = Offset(pad, top),
                size = Size(barWidth, barH),
                style = Stroke(1.dp.toPx())
            )

            val thumbX = pad + clamped * barWidth
            val thumbY = size.height / 2f
            val thumbR = 11.dp.toPx() // 22dp solid white circular thumb
            drawCircle(Color(0xAA000000), radius = thumbR + 1.5.dp.toPx(), center = Offset(thumbX, thumbY))
            drawCircle(Color.White, radius = thumbR, center = Offset(thumbX, thumbY))
        }
    }
}

@Composable
private fun HueSaturationWheel(
    hue: Float,
    sat: Float,
    onPick: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var wheelSize by remember { mutableStateOf(IntSize.Zero) }

    fun handleTouch(pos: Offset) {
        val cx = wheelSize.width / 2f
        val cy = wheelSize.height / 2f
        val radius = (minOf(cx, cy) - 16f).coerceAtLeast(1f)
        val dx = pos.x - cx
        val dy = pos.y - cy
        val angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        val h = ((angle % 360f) + 360f) % 360f
        val s = (hypot(dx, dy) / radius).coerceIn(0f, 1f)
        onPick(h, s)
    }

    Canvas(
        modifier = modifier
            .onSizeChanged { wheelSize = it }
            .pointerInput(Unit) {
                detectTapGestures { handleTouch(it) }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    handleTouch(change.position)
                }
            }
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = (size.minDimension / 2f - 16f).coerceAtLeast(1f)

        val sweepColors = listOf(
            Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red
        )
        drawCircle(
            brush = Brush.sweepGradient(sweepColors, center = Offset(cx, cy)),
            radius = radius,
            center = Offset(cx, cy)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White, Color.Transparent),
                center = Offset(cx, cy),
                radius = radius
            ),
            radius = radius,
            center = Offset(cx, cy)
        )
        drawCircle(Color(0xFF444444), radius = radius, center = Offset(cx, cy), style = Stroke(2f))

        val rad = Math.toRadians(hue.toDouble())
        val px = cx + (cos(rad) * sat * radius).toFloat()
        val py = cy + (sin(rad) * sat * radius).toFloat()
        // Crisp hollow circular picker ring inside the wheel
        drawCircle(Color.Black, radius = 12.dp.toPx(), center = Offset(px, py), style = Stroke(3.dp.toPx()))
        drawCircle(Color.White, radius = 12.dp.toPx(), center = Offset(px, py), style = Stroke(1.8.dp.toPx()))
    }
}

/**
 * Full-Screen Layer Color Eyedropper Screen (#000000):
 * - Top bar: `[Zoom 🔍]` on left-center, `[✕]`, `[✓]`, and live picked color circle on right
 * - Second row: Horizontal strip of square thumbnails showing Background and EVERY image/layer currently in the canvas
 * - Main area: Full-width display of selected image/layer with draggable circular hollow ring picker
 */
@Composable
fun CanvasEyedropperDialog(
    bitmap: Bitmap,
    onDismiss: () -> Unit,
    onPickColor: (Int) -> Unit
) {
    CanvasEyedropperDialog(
        sources = listOf(EyedropperSource("canvas", "Canvas") { bitmap }),
        onDismiss = onDismiss,
        onPickColor = onPickColor
    )
}

@Composable
fun CanvasEyedropperDialog(
    sources: List<EyedropperSource>,
    onDismiss: () -> Unit,
    onPickColor: (Int) -> Unit
) {
    val loadedBitmaps = remember(sources) {
        sources.map { src -> src to src.loadBitmap() }
    }
    var selectedIdx by remember(loadedBitmaps) {
        val defaultIdx = loadedBitmaps.indexOfLast { it.second != null && it.first.id != "bg" }
            .takeIf { it >= 0 } ?: 0
        mutableIntStateOf(defaultIdx.coerceIn(0, (loadedBitmaps.size - 1).coerceAtLeast(0)))
    }
    val activeBitmap = loadedBitmaps.getOrNull(selectedIdx)?.second ?: loadedBitmaps.firstOrNull { it.second != null }?.second

    var ptX by remember(selectedIdx) { mutableFloatStateOf(0.5f) }
    var ptY by remember(selectedIdx) { mutableFloatStateOf(0.5f) }
    var isZoomed by remember { mutableStateOf(false) }
    var viewSize by remember { mutableStateOf(IntSize(1, 1)) }

    val pickedColor = remember(ptX, ptY, activeBitmap) {
        if (activeBitmap == null || activeBitmap.isRecycled) 0xFFFFFFFF.toInt()
        else {
            val bx = (ptX * (activeBitmap.width - 1)).roundToInt().coerceIn(0, activeBitmap.width - 1)
            val by = (ptY * (activeBitmap.height - 1)).roundToInt().coerceIn(0, activeBitmap.height - 1)
            activeBitmap.getPixel(bx, by)
        }
    }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = true) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(LumaColors.PureBlack)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(bottom = 8.dp)
        ) {
            // Top bar: [Zoom 🔍] on left-center, [✕], [✓], and live picked color circle on right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .background(LumaColors.PureBlack)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Spacer(modifier = Modifier.width(36.dp))

                Row(
                    modifier = Modifier
                        .background(if (isZoomed) Color(0xFF162238) else LumaColors.SubtleBox)
                        .border(1.dp, if (isZoomed) LumaColors.AccentBlue else LumaColors.Divider)
                        .clickable { isZoomed = !isZoomed }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PixelLabIcon(
                        resId = R.drawable.pl_action_zoom,
                        contentDescription = "Zoom",
                        tint = if (isZoomed) LumaColors.AccentBlue else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isZoomed) "2.5x" else "Zoom",
                        color = if (isZoomed) LumaColors.AccentBlue else Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        PixelLabIcon(R.drawable.pl_cancel, "Cancel", Color.White, Modifier.size(18.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clickable { onPickColor(pickedColor) },
                        contentAlignment = Alignment.Center
                    ) {
                        PixelLabIcon(R.drawable.pl_done, "Confirm", Color.White, Modifier.size(20.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .border(2.dp, Color.White, CircleShape)
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCheckerboard(6.dp.toPx())
                            drawCircle(Color(pickedColor))
                        }
                    }
                }
            }

            FlatHDivider()

            // Second row: Horizontal strip of square thumbnails (Background + every layer)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .background(LumaColors.RowBg)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                loadedBitmaps.forEachIndexed { idx, (src, bmp) ->
                    val isSel = idx == selectedIdx
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .background(LumaColors.CheckerDark)
                            .border(
                                width = if (isSel) 2.dp else 1.dp,
                                color = if (isSel) LumaColors.AccentBlue else LumaColors.Divider
                            )
                            .clickable { selectedIdx = idx },
                        contentAlignment = Alignment.Center
                    ) {
                        if (bmp != null && !bmp.isRecycled) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = src.label,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color(0xAA000000))
                                .padding(horizontal = 2.dp, vertical = 1.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = src.label,
                                color = Color.White,
                                fontSize = 8.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            FlatHDivider()

            // Main area: Full-width display of selected image/layer with draggable circular hollow ring picker
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(LumaColors.PureBlack)
                    .clipToBounds()
                    .onSizeChanged { viewSize = it }
                    .pointerInput(selectedIdx, activeBitmap, isZoomed) {
                        val bmp = activeBitmap ?: return@pointerInput
                        fun computeImageRect(vw: Float, vh: Float): androidx.compose.ui.geometry.Rect {
                            val bw = bmp.width.toFloat().coerceAtLeast(1f)
                            val bh = bmp.height.toFloat().coerceAtLeast(1f)
                            val baseScale = minOf(vw / bw, vh / bh)
                            val scale = if (isZoomed) baseScale * 2.5f else baseScale
                            val dw = bw * scale
                            val dh = bh * scale
                            val ox = if (isZoomed) {
                                (vw / 2f) - ptX * dw
                            } else {
                                (vw - dw) / 2f
                            }
                            val oy = if (isZoomed) {
                                (vh / 2f) - ptY * dh
                            } else {
                                (vh - dh) / 2f
                            }
                            return androidx.compose.ui.geometry.Rect(ox, oy, ox + dw, oy + dh)
                        }

                        detectTapGestures { pos ->
                            val r = computeImageRect(viewSize.width.toFloat(), viewSize.height.toFloat())
                            ptX = ((pos.x - r.left) / r.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                            ptY = ((pos.y - r.top) / r.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        }
                    }
                    .pointerInput(selectedIdx, activeBitmap, isZoomed) {
                        val bmp = activeBitmap ?: return@pointerInput
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val vw = viewSize.width.toFloat().coerceAtLeast(1f)
                            val vh = viewSize.height.toFloat().coerceAtLeast(1f)
                            val bw = bmp.width.toFloat().coerceAtLeast(1f)
                            val bh = bmp.height.toFloat().coerceAtLeast(1f)
                            val baseScale = minOf(vw / bw, vh / bh)
                            if (isZoomed) {
                                val dw = bw * baseScale * 2.5f
                                val dh = bh * baseScale * 2.5f
                                ptX = (ptX + dragAmount.x / dw).coerceIn(0f, 1f)
                                ptY = (ptY + dragAmount.y / dh).coerceIn(0f, 1f)
                            } else {
                                val dw = bw * baseScale
                                val dh = bh * baseScale
                                val ox = (vw - dw) / 2f
                                val oy = (vh - dh) / 2f
                                ptX = ((change.position.x - ox) / dw).coerceIn(0f, 1f)
                                ptY = ((change.position.y - oy) / dh).coerceIn(0f, 1f)
                            }
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val bmp = activeBitmap
                    if (bmp != null && !bmp.isRecycled) {
                        val bw = bmp.width.toFloat().coerceAtLeast(1f)
                        val bh = bmp.height.toFloat().coerceAtLeast(1f)
                        val baseScale = minOf(size.width / bw, size.height / bh)
                        val scale = if (isZoomed) baseScale * 2.5f else baseScale
                        val dw = bw * scale
                        val dh = bh * scale
                        val ox = if (isZoomed) (size.width / 2f) - ptX * dw else (size.width - dw) / 2f
                        val oy = if (isZoomed) (size.height / 2f) - ptY * dh else (size.height - dh) / 2f

                        drawCheckerboardRect(ox, oy, dw, dh, 12.dp.toPx())
                        drawImage(
                            image = bmp.asImageBitmap(),
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(bmp.width, bmp.height),
                            dstOffset = IntOffset(ox.roundToInt(), oy.roundToInt()),
                            dstSize = IntSize(dw.roundToInt().coerceAtLeast(1), dh.roundToInt().coerceAtLeast(1))
                        )

                        val cx = ox + ptX * dw
                        val cy = oy + ptY * dh
                        val ringR = 18.dp.toPx()
                        // Hollow circular ring picker (transparent interior so pixel is visible)
                        drawCircle(Color.Black, ringR + 1.5.dp.toPx(), Offset(cx, cy), style = Stroke(3.dp.toPx()))
                        drawCircle(Color.White, ringR, Offset(cx, cy), style = Stroke(2.dp.toPx()))
                        drawCircle(Color.White, 2.dp.toPx(), Offset(cx, cy))
                    }
                }
            }
        }
    }
}

/**
 * Full-Screen PixelLab Gradient Color Dialog (#000000):
 * - Header: `─── Gradient Color Dialog ───` with red end caps
 * - Row of 6 direction preset squares (Left-Right, Top-Bottom, Diagonal, Radial Center, Radial Edge, Reflected)
 * - Center large full-width gradient preview canvas with properly padded draggable white circular start/end handles + directional arrow line
 * - Below preview: Full-width horizontal gradient bar with draggable bottom-pointed stop markers (orange outline on active stop)
 * - Below bar: 6 dark square buttons: `[+]`, `[-]`, `[<]`, `[<>]`, `[>]`, `[Paint Bucket]`
 * - Bottom-right: `CANCEL` and `OK`
 */
@Composable
fun GradientColorDialog(
    initialGradient: GradientConfig,
    onRequestEyedropperBitmap: (() -> Bitmap?)? = null,
    onRequestEyedropperSources: (() -> List<EyedropperSource>)? = null,
    onDismiss: () -> Unit,
    onConfirm: (GradientConfig) -> Unit
) {
    var gradType by remember(initialGradient) { mutableStateOf(initialGradient.type) }
    var startX by remember(initialGradient) { mutableFloatStateOf(initialGradient.startX ?: 0.08f) }
    var startY by remember(initialGradient) { mutableFloatStateOf(initialGradient.startY ?: 0.5f) }
    var endX by remember(initialGradient) { mutableFloatStateOf(initialGradient.endX ?: 0.92f) }
    var endY by remember(initialGradient) { mutableFloatStateOf(initialGradient.endY ?: 0.5f) }

    var stops by remember(initialGradient) { mutableStateOf(initialGradient.resolvedStops()) }
    var activeStopIdx by remember { mutableIntStateOf(0) }
    var showStopColorPicker by remember { mutableStateOf(false) }

    val sortedStops = remember(stops) { stops.sortedBy { it.position } }

    fun applyDirectionPreset(idx: Int) {
        when (idx) {
            0 -> { gradType = GradientType.LINEAR; startX = 0.0f; startY = 0.5f; endX = 1.0f; endY = 0.5f } // Left-Right
            1 -> { gradType = GradientType.LINEAR; startX = 0.5f; startY = 0.0f; endX = 0.5f; endY = 1.0f } // Top-Bottom
            2 -> { gradType = GradientType.LINEAR; startX = 0.0f; startY = 0.0f; endX = 1.0f; endY = 1.0f } // Diagonal
            3 -> { gradType = GradientType.RADIAL; startX = 0.5f; startY = 0.5f; endX = 1.0f; endY = 0.5f } // Radial Center
            4 -> { gradType = GradientType.RADIAL; startX = 0.1f; startY = 0.1f; endX = 1.0f; endY = 1.0f } // Radial Edge
            5 -> { gradType = GradientType.REFLECTED; startX = 0.0f; startY = 0.5f; endX = 1.0f; endY = 0.5f } // Reflected
        }
    }

    LumaFullScreenScaffoldOverlay(
        onBack = onDismiss,
        confirmOnBack = true,
        containerColor = LumaColors.PureBlack,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().background(LumaColors.PureBlack)) {
                Spacer(modifier = Modifier.height(4.dp))
                PixelLabRedCapHeader("Gradient Color Dialog")

                // Row of 6 direction preset squares (38.dp x 38.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val presetIcons = listOf(
                        GradientPresetPreview(GradientType.LINEAR, 0f, 0.5f, 1f, 0.5f),
                        GradientPresetPreview(GradientType.LINEAR, 0.5f, 0f, 0.5f, 1f),
                        GradientPresetPreview(GradientType.LINEAR, 0f, 0f, 1f, 1f),
                        GradientPresetPreview(GradientType.RADIAL, 0.5f, 0.5f, 1f, 0.5f),
                        GradientPresetPreview(GradientType.RADIAL, 0.1f, 0.1f, 1f, 1f),
                        GradientPresetPreview(GradientType.REFLECTED, 0f, 0.5f, 1f, 0.5f)
                    )
                    presetIcons.forEachIndexed { idx, p ->
                        val isPresetActive = gradType == p.type &&
                            abs(startX - p.sx) < 0.12f && abs(startY - p.sy) < 0.12f &&
                            abs(endX - p.ex) < 0.12f && abs(endY - p.ey) < 0.12f
                        Canvas(
                            modifier = Modifier
                                .size(38.dp)
                                .border(
                                    width = if (isPresetActive) 2.dp else 1.dp,
                                    color = if (isPresetActive) Color.White else Color(0xFFAAAAAA)
                                )
                                .clickable { applyDirectionPreset(idx) }
                        ) {
                            val blueStops = arrayOf(0f to Color(0xFF81D4FA), 1f to Color(0xFF0D47A1))
                            val brush = when (p.type) {
                                GradientType.RADIAL -> Brush.radialGradient(
                                    *blueStops,
                                    center = Offset(p.sx * size.width, p.sy * size.height),
                                    radius = (size.maxDimension * 0.72f).coerceAtLeast(1f)
                                )
                                GradientType.REFLECTED -> Brush.linearGradient(
                                    *blueStops,
                                    start = Offset(p.sx * size.width, p.sy * size.height),
                                    end = Offset(
                                        (p.sx + (p.ex - p.sx) * 0.5f) * size.width,
                                        (p.sy + (p.ey - p.sy) * 0.5f) * size.height
                                    ),
                                    tileMode = TileMode.Mirror
                                )
                                GradientType.LINEAR -> Brush.linearGradient(
                                    *blueStops,
                                    start = Offset(p.sx * size.width, p.sy * size.height),
                                    end = Offset(p.ex * size.width, p.ey * size.height)
                                )
                            }
                            drawRect(brush)
                        }
                    }
                }
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LumaColors.PureBlack)
                    .padding(bottom = 4.dp)
            ) {
                var barSize by remember { mutableStateOf(IntSize(1, 1)) }
                val curStops by rememberUpdatedState(stops)
                val curActive by rememberUpdatedState(activeStopIdx)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 12.dp)
                        .onSizeChanged { barSize = it }
                        .pointerInput(Unit) {
                            val pad = 10.dp.toPx()
                            detectTapGestures { pos ->
                                val span = (barSize.width - pad * 2f).coerceAtLeast(1f)
                                val frac = ((pos.x - pad) / span).coerceIn(0f, 1f)
                                val nearest = curStops.indices.minByOrNull { abs(curStops[it].position - frac) }
                                if (nearest != null) activeStopIdx = nearest
                            }
                        }
                        .pointerInput(Unit) {
                            val pad = 10.dp.toPx()
                            detectDragGestures(
                                onDragStart = { pos ->
                                    val span = (barSize.width - pad * 2f).coerceAtLeast(1f)
                                    val frac = ((pos.x - pad) / span).coerceIn(0f, 1f)
                                    val nearest = curStops.indices.minByOrNull { abs(curStops[it].position - frac) }
                                    if (nearest != null) activeStopIdx = nearest
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val span = (barSize.width - pad * 2f).coerceAtLeast(1f)
                                    val frac = ((change.position.x - pad) / span).coerceIn(0f, 1f)
                                    val idx = curActive
                                    if (idx in curStops.indices) {
                                        val next = curStops.toMutableList()
                                        next[idx] = next[idx].copy(position = frac)
                                        stops = next
                                    }
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val pad = 12.dp.toPx()
                        val innerW = (size.width - pad * 2f).coerceAtLeast(1f)
                        val barH = 24.dp.toPx()
                        val safeStops = if (sortedStops.size >= 2) sortedStops else listOf(
                            sortedStops.firstOrNull()?.copy(position = 0f) ?: GradientStop(0f, 0xFF000000.toInt()),
                            sortedStops.lastOrNull()?.copy(position = 1f) ?: GradientStop(1f, 0xFFFFFFFF.toInt())
                        )
                        val colorStops = safeStops.map { it.position.coerceIn(0f, 1f) to Color(it.color) }.toTypedArray()

                        drawCheckerboardRect(pad, 2.dp.toPx(), innerW, barH, 6.dp.toPx())
                        drawRect(
                            brush = Brush.linearGradient(*colorStops, start = Offset(pad, 0f), end = Offset(pad + innerW, 0f)),
                            topLeft = Offset(pad, 2.dp.toPx()),
                            size = Size(innerW, barH)
                        )
                        drawRect(Color(0xFFAAAAAA), Offset(pad, 2.dp.toPx()), Size(innerW, barH), style = Stroke(1.dp.toPx()))

                        val orangeActive = Color(0xFFFF9800)
                        stops.forEachIndexed { idx, st ->
                            val mx = pad + st.position.coerceIn(0f, 1f) * innerW
                            val isSel = idx == activeStopIdx
                            val markerTop = barH + 3.dp.toPx()
                            val markerMid = markerTop + 6.dp.toPx()
                            val markerBot = size.height - 1.dp.toPx()
                            val halfW = 12.dp.toPx()
                            val marker = Path().apply {
                                moveTo(mx, markerTop)
                                lineTo(mx + halfW, markerMid)
                                lineTo(mx + halfW, markerBot)
                                lineTo(mx - halfW, markerBot)
                                lineTo(mx - halfW, markerMid)
                                close()
                            }
                            drawPath(marker, Color(st.color))
                            drawPath(
                                marker,
                                color = if (isSel) orangeActive else Color.White,
                                style = Stroke(if (isSel) 2.2.dp.toPx() else 1.2.dp.toPx())
                            )
                        }
                    }
                }

                // 6 dark square icon buttons: [+], [-], [<], [<>], [>], [Paint Bucket]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GradStopToolBtn(LumaLabIcons.Add, "Add Stop") {
                        val cur = stops.getOrNull(activeStopIdx)
                        val baseColor = cur?.color ?: 0xFFFFFFFF.toInt()
                        val newPos = if (cur != null) ((cur.position + 0.5f) / 2f).coerceIn(0.05f, 0.95f) else 0.5f
                        stops = stops + GradientStop(newPos, baseColor)
                        activeStopIdx = stops.lastIndex
                    }
                    GradStopToolBtn(LumaLabIcons.Minus, "Remove Stop") {
                        if (stops.size > 2 && activeStopIdx in stops.indices) {
                            stops = stops.toMutableList().apply { removeAt(activeStopIdx) }
                            activeStopIdx = activeStopIdx.coerceIn(0, stops.lastIndex)
                        }
                    }
                    GradStopToolBtn(LumaLabIcons.ChevronLeft, "Move Stop Left") {
                        if (activeStopIdx in stops.indices) {
                            val next = stops.toMutableList()
                            next[activeStopIdx] = next[activeStopIdx].copy(
                                position = (next[activeStopIdx].position - 0.05f).coerceIn(0f, 1f)
                            )
                            stops = next
                        }
                    }
                    GradStopToolBtn(LumaLabIcons.SwapHoriz, "Reverse Gradient") {
                        stops = stops.map { it.copy(position = 1f - it.position) }
                        val tx = startX; val ty = startY
                        startX = endX; startY = endY
                        endX = tx; endY = ty
                    }
                    GradStopToolBtn(LumaLabIcons.ChevronRight, "Move Stop Right") {
                        if (activeStopIdx in stops.indices) {
                            val next = stops.toMutableList()
                            next[activeStopIdx] = next[activeStopIdx].copy(
                                position = (next[activeStopIdx].position + 0.05f).coerceIn(0f, 1f)
                            )
                            stops = next
                        }
                    }
                    val activeCol = stops.getOrNull(activeStopIdx)?.color ?: 0xFFFFFFFF.toInt()
                    Box(
                        modifier = Modifier
                            .size(width = 42.dp, height = 38.dp)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                            .background(Color(0xFF1A1A1A))
                            .clickable { showStopColorPicker = true },
                        contentAlignment = Alignment.Center
                    ) {
                        PixelLabIcon(
                            resId = R.drawable.ic_paint_bucket,
                            contentDescription = "Stop Color",
                            tint = Color.White,
                            modifier = Modifier
                                .padding(bottom = 4.dp)
                                .size(20.dp)
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 4.dp, start = 6.dp, end = 6.dp)
                                .fillMaxWidth()
                                .height(3.5.dp)
                                .background(Color(activeCol))
                        )
                    }
                }

                // Pinned Bottom-right CANCEL and OK
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("CANCEL", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.width(28.dp))
                    Box(
                        modifier = Modifier
                            .clickable {
                                val finalStops = stops.sortedBy { it.position }
                                val deg = Math.toDegrees(atan2((endY - startY).toDouble(), (endX - startX).toDouble())).toFloat()
                                onConfirm(
                                    GradientConfig(
                                        startColor = finalStops.first().color,
                                        endColor = finalStops.last().color,
                                        type = gradType,
                                        angleDegrees = deg,
                                        stops = finalStops,
                                        startX = startX,
                                        startY = startY,
                                        endX = endX,
                                        endY = endY
                                    )
                                )
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("OK", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    ) {
        var previewSize by remember { mutableStateOf(IntSize(1, 1)) }
        var draggingPoint by remember { mutableIntStateOf(-1) }
        val curSx by rememberUpdatedState(startX)
        val curSy by rememberUpdatedState(startY)
        val curEx by rememberUpdatedState(endX)
        val curEy by rememberUpdatedState(endY)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 4.dp)
                .onSizeChanged { previewSize = it }
                .pointerInput(Unit) {
                    val pad = 12.dp.toPx()
                    detectDragGestures(
                        onDragStart = { pos ->
                            val innerW = (previewSize.width - pad * 2f).coerceAtLeast(1f)
                            val innerH = (previewSize.height - pad * 2f).coerceAtLeast(1f)
                            val dStart = hypot(pos.x - (pad + curSx * innerW), pos.y - (pad + curSy * innerH))
                            val dEnd = hypot(pos.x - (pad + curEx * innerW), pos.y - (pad + curEy * innerH))
                            draggingPoint = if (dStart <= dEnd) 0 else 1
                        },
                        onDragEnd = { draggingPoint = -1 },
                        onDragCancel = { draggingPoint = -1 },
                        onDrag = { change, _ ->
                            change.consume()
                            val innerW = (previewSize.width - pad * 2f).coerceAtLeast(1f)
                            val innerH = (previewSize.height - pad * 2f).coerceAtLeast(1f)
                            val nx = ((change.position.x - pad) / innerW).coerceIn(0f, 1f)
                            val ny = ((change.position.y - pad) / innerH).coerceIn(0f, 1f)
                            if (draggingPoint == 0) {
                                startX = nx; startY = ny
                            } else if (draggingPoint == 1) {
                                endX = nx; endY = ny
                            }
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pad = 12.dp.toPx()
                val innerW = (size.width - pad * 2f).coerceAtLeast(1f)
                val innerH = (size.height - pad * 2f).coerceAtLeast(1f)

                val sx = pad + startX * innerW
                val sy = pad + startY * innerH
                var ex = pad + endX * innerW
                var ey = pad + endY * innerH

                val safeStops = if (sortedStops.size >= 2) sortedStops else listOf(
                    sortedStops.firstOrNull()?.copy(position = 0f) ?: GradientStop(0f, 0xFF000000.toInt()),
                    sortedStops.lastOrNull()?.copy(position = 1f) ?: GradientStop(1f, 0xFFFFFFFF.toInt())
                )
                val colorStops = safeStops.map { it.position.coerceIn(0f, 1f) to Color(it.color) }.toTypedArray()
                val brush = when (gradType) {
                    GradientType.RADIAL -> {
                        val r = hypot(ex - sx, ey - sy).coerceAtLeast(16f)
                        Brush.radialGradient(*colorStops, center = Offset(sx, sy), radius = r)
                    }
                    GradientType.REFLECTED -> {
                        var mx = sx + (ex - sx) * 0.5f
                        var my = sy + (ey - sy) * 0.5f
                        if (abs(mx - sx) < 0.5f && abs(my - sy) < 0.5f) my = sy + 1f
                        Brush.linearGradient(*colorStops, start = Offset(sx, sy), end = Offset(mx, my), tileMode = TileMode.Mirror)
                    }
                    GradientType.LINEAR -> {
                        if (abs(ex - sx) < 0.5f && abs(ey - sy) < 0.5f) ey = sy + 1f
                        Brush.linearGradient(*colorStops, start = Offset(sx, sy), end = Offset(ex, ey))
                    }
                }

                drawCheckerboardRect(pad, pad, innerW, innerH, 10.dp.toPx())
                drawRect(brush, topLeft = Offset(pad, pad), size = Size(innerW, innerH))
                drawRect(LumaColors.Divider, topLeft = Offset(pad, pad), size = Size(innerW, innerH), style = Stroke(1.dp.toPx()))

                val endHandleX = pad + endX * innerW
                val endHandleY = pad + endY * innerH
                drawLine(Color.White, Offset(sx, sy), Offset(endHandleX, endHandleY), strokeWidth = 1.5.dp.toPx())

                val handleR = 8.dp.toPx()
                val ringStroke = 1.6.dp.toPx()
                drawCircle(Color(0x88000000), handleR + 0.8.dp.toPx(), Offset(sx, sy), style = Stroke(ringStroke + 1.dp.toPx()))
                drawCircle(Color.White, handleR, Offset(sx, sy), style = Stroke(ringStroke))

                drawCircle(Color(0x88000000), handleR + 0.8.dp.toPx(), Offset(endHandleX, endHandleY), style = Stroke(ringStroke + 1.dp.toPx()))
                drawCircle(Color.White, handleR, Offset(endHandleX, endHandleY), style = Stroke(ringStroke))
            }
        }
    }

    if (showStopColorPicker) {
        val initCol = stops.getOrNull(activeStopIdx)?.color ?: 0xFFFFFFFF.toInt()
        CustomColorPickerDialog(
            initialColor = initCol,
            onRequestEyedropperBitmap = onRequestEyedropperBitmap,
            onRequestEyedropperSources = onRequestEyedropperSources,
            onDismiss = { showStopColorPicker = false },
            onConfirm = { picked ->
                if (activeStopIdx in stops.indices) {
                    val next = stops.toMutableList()
                    next[activeStopIdx] = next[activeStopIdx].copy(color = picked)
                    stops = next
                }
                showStopColorPicker = false
            }
        )
    }
}

private data class GradientPresetPreview(
    val type: GradientType,
    val sx: Float,
    val sy: Float,
    val ex: Float,
    val ey: Float
)

@Composable
private fun GradStopToolBtn(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = 42.dp, height = 38.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
            .background(Color(0xFF1A1A1A))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

private fun DrawScope.drawCheckerboard(step: Float) {
    drawCheckerboardRect(0f, 0f, size.width, size.height, step)
}

private fun DrawScope.drawCheckerboardRect(left: Float, top: Float, width: Float, height: Float, step: Float) {
    drawRect(LumaColors.CheckerDark, topLeft = Offset(left, top), size = Size(width, height))
    val cols = ceil(width / step).toInt().coerceAtLeast(1)
    val rows = ceil(height / step).toInt().coerceAtLeast(1)
    for (r in 0 until rows) {
        for (c in 0 until cols) {
            if ((r + c) % 2 == 0) {
                val x0 = left + c * step
                val y0 = top + r * step
                val w = minOf(step, left + width - x0)
                val h = minOf(step, top + height - y0)
                if (w > 0f && h > 0f) {
                    drawRect(LumaColors.CheckerLight, topLeft = Offset(x0, y0), size = Size(w, h))
                }
            }
        }
    }
}
