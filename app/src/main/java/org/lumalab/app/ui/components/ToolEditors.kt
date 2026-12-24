package org.lumalab.app.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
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
import kotlin.math.*

val RecentCustomColors = mutableStateListOf<Int>()
val RecentCustomGradients = mutableStateListOf<GradientConfig>()

fun recordRecentCustomColor(argb: Int) {
    RecentCustomColors.remove(argb)
    RecentCustomColors.add(0, argb)
    if (RecentCustomColors.size > 10) RecentCustomColors.removeAt(RecentCustomColors.lastIndex)
}

fun recordRecentCustomGradient(grad: GradientConfig) {
    RecentCustomGradients.remove(grad)
    RecentCustomGradients.add(0, grad)
    if (RecentCustomGradients.size > 10) RecentCustomGradients.removeAt(RecentCustomGradients.lastIndex)
}

val LumaPaletteColors: List<Int> = listOf(
    0xFFFFFFFF.toInt(),
    0xFF000000.toInt(),
    0xFFBDBDBD.toInt(),
    0xFF616161.toInt(),
    0xFF2196F3.toInt(),
    0xFF2962FF.toInt(),
    0xFF00BCD4.toInt(),
    0xFF009688.toInt(),
    0xFF4CAF50.toInt(),
    0xFF8BC34A.toInt(),
    0xFFFFEB3B.toInt(),
    0xFFFFC107.toInt(),
    0xFFFF9800.toInt(),
    0xFFFF5722.toInt(),
    0xFFF44336.toInt(),
    0xFFE91E63.toInt(),
    0xFF9C27B0.toInt(),
    0xFF673AB7.toInt()
)

val LumaPresetGradients: List<GradientConfig> = listOf(
    GradientConfig(0xFF2962FF.toInt(), 0xFF00BCD4.toInt(), GradientType.LINEAR, 90f),
    GradientConfig(0xFFE91E63.toInt(), 0xFF673AB7.toInt(), GradientType.LINEAR, 135f),
    GradientConfig(0xFFFFC107.toInt(), 0xFFF44336.toInt(), GradientType.LINEAR, 135f),
    GradientConfig(0xFF4CAF50.toInt(), 0xFF00BCD4.toInt(), GradientType.LINEAR, 90f),
    GradientConfig(0xFFFFFFFF.toInt(), 0xFF757575.toInt(), GradientType.LINEAR, 90f),
    GradientConfig(0xFF0F172A.toInt(), 0xFF1E3A8A.toInt(), GradientType.RADIAL, 0f),
    GradientConfig(0xFF1F1032.toInt(), 0xFF000000.toInt(), GradientType.LINEAR, 160f),
    GradientConfig(0xFFFFEB3B.toInt(), 0xFFFF9800.toInt(), GradientType.LINEAR, 90f)
)

/**
 * Authentic PixelLab Flat Black Slider:
 * - Pure #000000 background
 * - Label + value on top-left (e.g. `tolerance : 10`) in crisp 12sp #CCCCCC
 * - Thin 2dp active track (#2962FF or color gradient) + 2dp inactive track (#444444)
 * - Small 12dp solid circular thumb
 * - Flat `-` button on left and `+` button on right for 1-unit fine nudging
 */
@Composable
fun PixelLabSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    displayValue: String = (if (value.isFinite()) value else valueRange.start).roundToInt().toString(),
    nudgeStep: Float = 1f,
    resetValue: Float? = null,
    trackColors: List<Color>? = null,
    allowUnboundedInput: Boolean = true,
    onValueChangeFinished: () -> Unit = {},
    onValueChange: (Float) -> Unit
) {
    val span = (valueRange.endInclusive - valueRange.start).let {
        if (it.isFinite() && it > 0.0001f) it else 0.0001f
    }
    val safeVal = if (value.isFinite()) value else (resetValue ?: valueRange.start)
    val clamped = safeVal.coerceIn(valueRange.start, valueRange.endInclusive)
    val frac = ((clamped - valueRange.start) / span).coerceIn(0f, 1f)
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    val curRange by rememberUpdatedState(valueRange)
    var showNumberDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LumaColors.PureBlack)
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier
                .padding(start = 2.dp)
                .clickable { showNumberDialog = true },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$label : ",
                color = LumaColors.TextSecondary,
                fontSize = 10.5.sp
            )
            Text(
                text = displayValue,
                color = Color.White,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF1A1A1A))
                    .border(0.8.dp, Color(0xFF3A3A3A), RoundedCornerShape(4.dp))
                    .clickable { showNumberDialog = true }
                    .padding(horizontal = 6.dp, vertical = 1.5.dp)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clickable {
                        val next = if (allowUnboundedInput && safeVal !in valueRange) safeVal - nudgeStep
                        else (clamped - nudgeStep).coerceIn(valueRange.start, valueRange.endInclusive)
                        onValueChange(next)
                        onValueChangeFinished()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(LumaLabIcons.Minus, "Decrease", tint = LumaColors.TextPrimary, modifier = Modifier.size(16.dp))
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(valueRange, resetValue) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (resetValue != null) {
                                    onValueChange(resetValue.coerceIn(curRange.start, curRange.endInclusive))
                                    onValueChangeFinished()
                                }
                            },
                            onTap = { off ->
                                val f = (off.x / trackWidthPx).coerceIn(0f, 1f)
                                onValueChange(curRange.start + f * (curRange.endInclusive - curRange.start))
                                onValueChangeFinished()
                            }
                        )
                    }
                    .pointerInput(valueRange) {
                        detectDragGestures(
                            onDragEnd = { onValueChangeFinished() },
                            onDragCancel = { onValueChangeFinished() }
                        ) { change, _ ->
                            change.consume()
                            val f = (change.position.x / trackWidthPx).coerceIn(0f, 1f)
                            onValueChange(curRange.start + f * (curRange.endInclusive - curRange.start))
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cy = size.height / 2f
                    val trackH = 2.5.dp.toPx()
                    val thumbR = 6.dp.toPx() // 12dp diameter solid circle
                    val cx = (frac * size.width).coerceIn(0f, size.width)

                    if (trackColors != null && trackColors.size >= 2) {
                        drawRect(
                            brush = Brush.horizontalGradient(trackColors),
                            topLeft = Offset(0f, cy - trackH / 2f),
                            size = Size(size.width, trackH)
                        )
                    } else {
                        drawRect(
                            color = Color(0xFF262626),
                            topLeft = Offset(0f, cy - trackH / 2f),
                            size = Size(size.width, trackH)
                        )
                        drawRect(
                            color = Color(0xFF3D3D3D),
                            topLeft = Offset(0f, cy - trackH / 2f),
                            size = Size(size.width, trackH),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.8.dp.toPx())
                        )
                        if (valueRange.start < 0f && valueRange.endInclusive > 0f) {
                            val zeroFrac = ((0f - valueRange.start) / span).coerceIn(0f, 1f)
                            val zeroX = zeroFrac * size.width
                            val activeStart = minOf(zeroX, cx)
                            val activeEnd = maxOf(zeroX, cx)
                            if (activeEnd > activeStart) {
                                drawRect(
                                    color = Color(0xFFE5E5E5),
                                    topLeft = Offset(activeStart, cy - trackH / 2f),
                                    size = Size(activeEnd - activeStart, trackH)
                                )
                            }
                        } else {
                            drawRect(
                                color = Color(0xFFE5E5E5),
                                topLeft = Offset(0f, cy - trackH / 2f),
                                size = Size(cx, trackH)
                            )
                        }
                    }
                    drawCircle(
                        color = Color(0xFFFFFFFF),
                        radius = thumbR,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = Color(0xFF262626),
                        radius = thumbR,
                        center = Offset(cx, cy),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.4.dp.toPx())
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clickable {
                        val next = if (allowUnboundedInput && safeVal !in valueRange) safeVal + nudgeStep
                        else (clamped + nudgeStep).coerceIn(valueRange.start, valueRange.endInclusive)
                        onValueChange(next)
                        onValueChangeFinished()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(LumaLabIcons.Add, "Increase", tint = LumaColors.TextPrimary, modifier = Modifier.size(16.dp))
            }
        }
    }

    if (showNumberDialog) {
        NumericValueInputDialog(
            title = label,
            initialValue = safeVal,
            minValue = if (allowUnboundedInput) -1_000_000f else valueRange.start,
            maxValue = if (allowUnboundedInput) 1_000_000f else valueRange.endInclusive,
            onDismiss = { showNumberDialog = false },
            onConfirm = { typed ->
                showNumberDialog = false
                onValueChange(typed)
                onValueChangeFinished()
            }
        )
    }
}

@Composable
fun NumericValueInputDialog(
    title: String,
    initialValue: Float,
    minValue: Float,
    maxValue: Float,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit
) {
    val initText = if (abs(initialValue - initialValue.roundToInt()) < 0.05f) {
        initialValue.roundToInt().toString()
    } else {
        String.format(java.util.Locale.US, "%.1f", initialValue)
    }
    var textVal by remember { mutableStateOf(initText) }
    var showBackConfirm by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    fun submit() {
        val parsed = textVal.trim().toFloatOrNull()
        if (parsed != null && parsed.isFinite()) {
            onConfirm(parsed.coerceIn(minValue, maxValue))
        } else {
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = { showBackConfirm = true },
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1A1A1A))
                .border(1.dp, Color(0xFF333333), RoundedCornerShape(8.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Set $title",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF0E0E0E))
                    .border(1.dp, Color(0xFF737373), RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 9.dp)
            ) {
                BasicTextField(
                    value = textVal,
                    onValueChange = { s ->
                        if (s.all { it.isDigit() || it == '.' || it == '-' }) textVal = s
                    },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CANCEL",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "OK",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable { submit() }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }

    if (showBackConfirm) {
        BackConfirmAlertDialog(
            onDismissCancel = { showBackConfirm = false },
            onConfirmBack = {
                showBackConfirm = false
                onDismiss()
            }
        )
    }
}

@Composable
fun PixelLabToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(LumaColors.PureBlack)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = LumaColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
        // Compact PixelLab custom toggle (38dp x 20dp)
        Box(
            modifier = Modifier
                .size(width = 38.dp, height = 20.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                .background(if (checked) Color(0xFF262626) else Color(0xFF333333))
                .border(1.dp, if (checked) Color.White else Color(0xFF555555), androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                .clickable { onCheckedChange(!checked) }
                .padding(horizontal = 3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(if (checked) Color.White else Color(0xFFAAAAAA))
            )
        }
    }
}

@Composable
fun ColorSwatchStrip(
    selectedColor: Int?,
    modifier: Modifier = Modifier,
    onRequestEyedropperBitmap: (() -> Bitmap?)? = null,
    onRequestEyedropperSources: (() -> List<EyedropperSource>)? = null,
    onSelectColor: (Int) -> Unit
) {
    var showCustomPicker by remember { mutableStateOf(false) }
    val colorOptions = remember(RecentCustomColors.size) {
        (RecentCustomColors + LumaPaletteColors).distinct()
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LazyRow(
            modifier = Modifier.weight(1f).height(48.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(colorOptions, key = { it }, contentType = { "color_dot" }) { argb ->
                val isSelected = selectedColor == argb
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) Color.White else Color(0xFF444444),
                            shape = CircleShape
                        )
                        .clickable { onSelectColor(argb) }
                )
            }
        }

        Box(
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .width(8.dp)
                .height(38.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Black, Color(0xFFCCCCCC), Color.Black)
                    )
                )
        )

        // Palette Extractor chip (extracts 6 dominant colors from active project/image)
        if (onRequestEyedropperBitmap != null) {
            val palCtx = androidx.compose.ui.platform.LocalContext.current
            val palScope = androidx.compose.runtime.rememberCoroutineScope()
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(Color(0xFF121212))
                    .border(1.dp, Color(0xFF2A2A2A))
                    .clickable {
                        palScope.launch {
                            val bmp = onRequestEyedropperBitmap() ?: return@launch
                            val extracted = org.lumalab.app.engine.ColorPaletteExtractor.extractDominantColors(bmp, 6)
                            if (!bmp.isRecycled) bmp.recycle()
                            if (extracted.isNotEmpty()) {
                                org.lumalab.app.engine.ColorPaletteExtractor.saveActivePalette(palCtx, extracted)
                                extracted.reversed().forEach { recordRecentCustomColor(it) }
                                onSelectColor(extracted.first())
                                android.widget.Toast.makeText(palCtx, "Extracted ${extracted.size} palette colors!", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(LumaLabIcons.Palette, "Extract Palette", tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }

        // Permanently pinned 48dp x 48dp dark square '+' button on far right
        Box(
            modifier = Modifier
                .size(48.dp)
                .background(Color(0xFF121212))
                .border(1.dp, Color(0xFF2A2A2A))
                .clickable { showCustomPicker = true },
            contentAlignment = Alignment.Center
        ) {
            Icon(LumaLabIcons.Add, "Custom Color", tint = Color.White, modifier = Modifier.size(24.dp))
        }
    }

    if (showCustomPicker) {
        CustomColorPickerDialog(
            initialColor = selectedColor ?: 0xFF2196F3.toInt(),
            onRequestEyedropperBitmap = onRequestEyedropperBitmap,
            onRequestEyedropperSources = onRequestEyedropperSources,
            onDismiss = { showCustomPicker = false },
            onConfirm = { c ->
                showCustomPicker = false
                recordRecentCustomColor(c)
                onSelectColor(c)
            }
        )
    }
}

@Composable
fun ColorOrGradientSelector(
    selectedColor: Int,
    selectedGradient: GradientConfig?,
    textForSelection: String? = null,
    selStart: Int = 0,
    selEnd: Int = textForSelection?.length ?: 0,
    onSelectionRangeChange: ((Int, Int) -> Unit)? = null,
    onResetSpans: (() -> Unit)? = null,
    onRequestEyedropperBitmap: (() -> Bitmap?)? = null,
    onRequestEyedropperSources: (() -> List<EyedropperSource>)? = null,
    onSelectSolid: (Int) -> Unit,
    onSelectGradient: (GradientConfig) -> Unit
) {
    var modeGradient by remember { mutableStateOf(selectedGradient != null) }
    LaunchedEffect(selectedGradient) {
        if (selectedGradient != null) modeGradient = true
    }
    var showCustomColor by remember { mutableStateOf(false) }
    var showGradientDialog by remember { mutableStateOf(false) }
    val colorOptions = remember(RecentCustomColors.size) {
        (RecentCustomColors + LumaPaletteColors).distinct()
    }
    val gradientOptions = remember(RecentCustomGradients.size) {
        (RecentCustomGradients + LumaPresetGradients).distinct()
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Compact PixelLab horizontal toggle tabs: Color (Solid) | Gradient
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                    .background(Color(0xFF141414))
                    .border(1.dp, Color(0xFF444444), androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(if (!modeGradient) LumaColors.StudioActive else Color.Transparent)
                        .clickable { modeGradient = false },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Color",
                        color = if (!modeGradient) Color.White else Color(0xFF999999),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(Color(0xFF444444)))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(if (modeGradient) LumaColors.StudioActive else Color.Transparent)
                        .clickable { modeGradient = true },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Gradient",
                        color = if (modeGradient) Color.White else Color(0xFF999999),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (textForSelection != null && textForSelection.isNotEmpty() && onSelectionRangeChange != null && onResetSpans != null) {
                Row(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                        .background(Color(0xFF141414))
                        .border(1.dp, Color(0xFF2B2B2B), androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                        .clickable {
                            onSelectionRangeChange(0, textForSelection.length)
                            onResetSpans()
                        }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(LumaLabIcons.SelectAll, null, tint = LumaColors.AccentBlue, modifier = Modifier.size(13.dp))
                    Text("All", color = LumaColors.AccentBlue, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Horizontally scrollable circular swatches + pinned '+' button on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!modeGradient) {
                LazyRow(
                    modifier = Modifier.weight(1f).height(42.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(colorOptions, key = { it }, contentType = { "solid_dot" }) { argb ->
                        val isSel = selectedGradient == null && selectedColor == argb
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (isSel) 2.2.dp else 1.dp,
                                    color = if (isSel) Color.White else Color(0xFF444444),
                                    shape = CircleShape
                                )
                                .clickable { onSelectSolid(argb) }
                        )
                    }
                }
            } else {
                LazyRow(
                    modifier = Modifier.weight(1f).height(42.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(gradientOptions.indices.toList(), key = { idx -> gradientOptions[idx].hashCode() * 31 + idx }, contentType = { "grad_dot" }) { idx ->
                        val grad = gradientOptions[idx]
                        val isSel = selectedGradient == grad
                        val cols = grad.resolvedStops().map { Color(it.color) }
                        val brush = if (grad.type == GradientType.RADIAL) {
                            Brush.radialGradient(cols)
                        } else {
                            Brush.linearGradient(cols)
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(brush)
                                .border(
                                    width = if (isSel) 2.2.dp else 1.dp,
                                    color = if (isSel) Color.White else Color(0xFF444444),
                                    shape = CircleShape
                                )
                                .clickable { onSelectGradient(grad) }
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .width(6.dp)
                    .height(32.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.Black, Color(0xFFCCCCCC), Color.Black)
                        )
                    )
            )

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF181818))
                    .border(1.dp, Color(0xFF444444), CircleShape)
                    .clickable {
                        if (!modeGradient) showCustomColor = true else showGradientDialog = true
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = LumaLabIcons.Add,
                    contentDescription = if (!modeGradient) "Custom Color" else "Custom Gradient",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // For Text layers: compact Selection dual-handle range slider directly below swatches
        if (textForSelection != null && textForSelection.isNotEmpty() && onSelectionRangeChange != null) {
            val maxIdx = textForSelection.length
            val safeS = selStart.coerceIn(0, (maxIdx - 1).coerceAtLeast(0))
            val safeE = selEnd.coerceIn(safeS + 1, maxIdx)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LumaColors.RowBg)
                    .border(1.dp, LumaColors.Divider)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Selection", color = Color(0xFFB5A98A), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "${safeS + 1}..$safeE / $maxIdx",
                        color = LumaColors.TextMuted,
                        fontSize = 10.sp
                    )
                }
                CharacterAnchoredTextSelection(
                    text = textForSelection,
                    startIndex = safeS,
                    endIndex = safeE,
                    fontSize = 16.sp,
                    fontFamily = FontFamily.Default,
                    onRangeChange = onSelectionRangeChange
                )
            }
        }
    }

    if (showCustomColor) {
        CustomColorPickerDialog(
            initialColor = selectedColor,
            onRequestEyedropperBitmap = onRequestEyedropperBitmap,
            onRequestEyedropperSources = onRequestEyedropperSources,
            onDismiss = { showCustomColor = false },
            onConfirm = { c ->
                showCustomColor = false
                recordRecentCustomColor(c)
                onSelectSolid(c)
            }
        )
    }

    if (showGradientDialog) {
        GradientColorDialog(
            initialGradient = selectedGradient ?: GradientConfig(
                startColor = selectedColor,
                endColor = 0xFF000000.toInt()
            ),
            onRequestEyedropperBitmap = onRequestEyedropperBitmap,
            onRequestEyedropperSources = onRequestEyedropperSources,
            onDismiss = { showGradientDialog = false },
            onConfirm = { g ->
                showGradientDialog = false
                recordRecentCustomGradient(g)
                onSelectGradient(g)
            }
        )
    }
}

/**
 * Character-anchored text selection with light-blue highlight (#80B4D8FF) and
 * two blue teardrop handles anchored directly beneath the exact start/end character positions.
 */
@Composable
fun CharacterAnchoredTextSelection(
    text: String,
    startIndex: Int,
    endIndex: Int,
    fontSize: TextUnit = 18.sp,
    fontFamily: FontFamily = FontFamily.Default,
    spanFontFamilies: List<Triple<Int, Int, FontFamily>> = emptyList(),
    onRangeChange: (Int, Int) -> Unit
) {
    val displayStr = remember(text) { text.replace('\n', ' ').ifEmpty { " " } }
    val maxIdx = displayStr.length
    val safeS = startIndex.coerceIn(0, (maxIdx - 1).coerceAtLeast(0))
    val safeE = endIndex.coerceIn(safeS + 1, maxIdx)

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var boxWidthPx by remember { mutableFloatStateOf(1f) }

    val baseMeasureAnnotated = remember(displayStr, spanFontFamilies) {
        buildAnnotatedString {
            append(displayStr)
            for ((s0, e0, ff) in spanFontFamilies) {
                val cs = s0.coerceIn(0, displayStr.length)
                val ce = e0.coerceIn(0, displayStr.length)
                if (cs < ce) {
                    addStyle(SpanStyle(fontFamily = ff), cs, ce)
                }
            }
        }
    }

    val resolvedStyle = remember(fontSize, fontFamily, boxWidthPx, baseMeasureAnnotated) {
        val baseStyle = TextStyle(
            fontSize = fontSize,
            fontWeight = FontWeight.Medium,
            fontFamily = fontFamily,
            lineHeight = (fontSize.value * 1.45f).sp
        )
        val probe = textMeasurer.measure(baseMeasureAnnotated, style = baseStyle, maxLines = 1, softWrap = false)
        val maxAllowed = (boxWidthPx - with(density) { 28.dp.toPx() }).coerceAtLeast(48f)
        if (probe.size.width > maxAllowed && probe.size.width > 0) {
            val scale = (maxAllowed / probe.size.width.toFloat()).coerceIn(0.45f, 1f)
            val scaledSp = (fontSize.value * scale)
            baseStyle.copy(fontSize = scaledSp.sp, lineHeight = (scaledSp * 1.45f).sp)
        } else {
            baseStyle
        }
    }

    val layoutResult = remember(baseMeasureAnnotated, resolvedStyle) {
        textMeasurer.measure(
            text = baseMeasureAnnotated,
            style = resolvedStyle,
            maxLines = 1,
            softWrap = false
        )
    }

    val textW = layoutResult.size.width.toFloat().coerceAtLeast(1f)
    val textLeft = ((boxWidthPx - textW) / 2f).coerceAtLeast(0f)
    val sLocalX = layoutResult.getHorizontalPosition(safeS, usePrimaryDirection = true)
    val eLocalX = layoutResult.getHorizontalPosition(safeE, usePrimaryDirection = true)
    val sX = textLeft + sLocalX
    val eX = textLeft + eLocalX

    val annotatedSel = remember(displayStr, safeS, safeE, spanFontFamilies) {
        buildAnnotatedString {
            append(displayStr)
            if (safeS > 0) {
                addStyle(SpanStyle(color = Color(0xFF999999)), 0, safeS)
            }
            addStyle(SpanStyle(color = Color.White, background = Color(0x80B4D8FF)), safeS, safeE)
            if (safeE < displayStr.length) {
                addStyle(SpanStyle(color = Color(0xFF999999)), safeE, displayStr.length)
            }
            for ((s0, e0, ff) in spanFontFamilies) {
                val cs = s0.coerceIn(0, displayStr.length)
                val ce = e0.coerceIn(0, displayStr.length)
                if (cs < ce) {
                    addStyle(SpanStyle(fontFamily = ff), cs, ce)
                }
            }
        }
    }

    var draggingHandle by remember { mutableIntStateOf(-1) } // 0=start, 1=end
    val curStart by rememberUpdatedState(safeS)
    val curEnd by rememberUpdatedState(safeE)
    val curTextLeft by rememberUpdatedState(textLeft)
    val curTextW by rememberUpdatedState(textW)
    val curLayout by rememberUpdatedState(layoutResult)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { boxWidthPx = it.width.toFloat().coerceAtLeast(1f) },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = annotatedSel,
            style = resolvedStyle,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 6.dp)
        )

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .pointerInput(displayStr) {
                    detectTapGestures { pos ->
                        val relX = (pos.x - curTextLeft).coerceIn(0f, curTextW)
                        val idx = if (relX >= curTextW - 3f) maxIdx
                        else curLayout.getOffsetForPosition(Offset(relX, curLayout.size.height / 2f)).coerceIn(0, maxIdx)
                        val curSX = curTextLeft + curLayout.getHorizontalPosition(curStart, true)
                        val curEX = curTextLeft + curLayout.getHorizontalPosition(curEnd, true)
                        if (abs(pos.x - curSX) <= abs(pos.x - curEX)) {
                            onRangeChange(idx.coerceAtMost(curEnd - 1), curEnd)
                        } else {
                            onRangeChange(curStart, idx.coerceAtLeast(curStart + 1))
                        }
                    }
                }
                .pointerInput(displayStr) {
                    detectDragGestures(
                        onDragStart = { pos ->
                            val curSX = curTextLeft + curLayout.getHorizontalPosition(curStart, true)
                            val curEX = curTextLeft + curLayout.getHorizontalPosition(curEnd, true)
                            draggingHandle = if (abs(pos.x - curSX) <= abs(pos.x - curEX)) 0 else 1
                        },
                        onDragEnd = { draggingHandle = -1 },
                        onDragCancel = { draggingHandle = -1 },
                        onDrag = { change, _ ->
                            change.consume()
                            val relX = (change.position.x - curTextLeft).coerceIn(0f, curTextW)
                            val idx = if (relX >= curTextW - 3f) maxIdx
                            else curLayout.getOffsetForPosition(Offset(relX, curLayout.size.height / 2f)).coerceIn(0, maxIdx)
                            if (draggingHandle == 0) {
                                onRangeChange(idx.coerceAtMost(curEnd - 1), curEnd)
                            } else if (draggingHandle == 1) {
                                onRangeChange(curStart, idx.coerceAtLeast(curStart + 1))
                            }
                        }
                    )
                }
        ) {
            fun drawTeardrop(cx: Float) {
                val tipY = 1.dp.toPx()
                val bulbY = tipY + 13.dp.toPx()
                val r = 6.5.dp.toPx()
                val drop = Path().apply {
                    moveTo(cx, tipY)
                    cubicTo(cx + r * 0.6f, tipY + 4.5.dp.toPx(), cx + r, bulbY - r * 0.4f, cx + r, bulbY)
                    cubicTo(cx + r, bulbY + r, cx - r, bulbY + r, cx - r, bulbY)
                    cubicTo(cx - r, bulbY - r * 0.4f, cx - r * 0.6f, tipY + 4.5.dp.toPx(), cx, tipY)
                    close()
                }
                drawPath(drop, LumaColors.AccentBlue)
                drawPath(drop, Color.White, style = Stroke(1.1.dp.toPx()))
            }

            drawTeardrop(sX)
            drawTeardrop(eX)
        }
    }
}

@Composable
fun EmbossLightDial(
    angleDegrees: Float,
    onAngleChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Light Angle :", color = LumaColors.TextSecondary, fontSize = 12.sp)
        Canvas(
            modifier = Modifier
                .size(54.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val ang = Math.toDegrees(atan2((change.position.y - cy).toDouble(), (change.position.x - cx).toDouble())).toFloat()
                        onAngleChange(((ang % 360f) + 360f) % 360f)
                    }
                }
        ) {
            val r = size.minDimension / 2f - 4f
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(LumaColors.Divider, r, center, style = Stroke(2f))
            val rad = Math.toRadians(angleDegrees.toDouble())
            val kx = center.x + (cos(rad) * r * 0.72f).toFloat()
            val ky = center.y + (sin(rad) * r * 0.72f).toFloat()
            drawLine(LumaColors.AccentBlue, center, Offset(kx, ky), 2.5f)
            drawCircle(LumaColors.AccentBlue, 5f, Offset(kx, ky))
        }
        Text("${angleDegrees.roundToInt()}°", color = LumaColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
