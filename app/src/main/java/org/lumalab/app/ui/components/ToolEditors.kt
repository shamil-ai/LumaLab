package org.lumalab.app.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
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
    textAlign: TextAlign = TextAlign.Start,
    textDirection: TextDirection = TextDirection.Content,
    fontFamily: FontFamily = FontFamily.Default,
    spanFontFamilies: List<Triple<Int, Int, FontFamily>> = emptyList(),
    canvasSoftWrapBreaks: List<Int> = emptyList(),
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

        // For Text layers: multi-line canvas-matched Selection dual-handle range box directly below swatches
        if (textForSelection != null && textForSelection.isNotEmpty() && onSelectionRangeChange != null) {
            val maxIdx = textForSelection.length
            val safeS = selStart.coerceIn(0, (maxIdx - 1).coerceAtLeast(0))
            val safeE = selEnd.coerceIn(safeS + 1, maxIdx)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LumaColors.RowBg)
                    .border(1.dp, LumaColors.Divider)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Selection", color = Color(0xFFB5A98A), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${safeS + 1}..$safeE / $maxIdx",
                            color = LumaColors.TextMuted,
                            fontSize = 10.sp
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF1A1A1A))
                                .border(1.dp, Color(0xFF333333), RoundedCornerShape(4.dp))
                                .clickable {
                                    onSelectionRangeChange(0, maxIdx)
                                    onResetSpans?.invoke()
                                }
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text("All", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                MultiLineTextRangeSelector(
                    text = textForSelection,
                    startIndex = safeS,
                    endIndex = safeE,
                    fontSize = 14.sp,
                    fontFamily = fontFamily,
                    spanFontFamilies = spanFontFamilies,
                    textAlign = textAlign,
                    textDirection = textDirection,
                    canvasSoftWrapBreaks = canvasSoftWrapBreaks,
                    maxPreviewHeight = 84.dp,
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

private fun isIndicViramaOrJoinerCodePoint(cp: Int): Boolean {
    return cp == 0x094D || // Devanagari
        cp == 0x09CD || // Bengali
        cp == 0x0A4D || // Gurmukhi
        cp == 0x0ACD || // Gujarati
        cp == 0x0B4D || // Oriya
        cp == 0x0BCD || // Tamil
        cp == 0x0C4D || // Telugu
        cp == 0x0CCD || // Kannada
        cp == 0x0D4D || // Malayalam
        cp == 0x0DCA    // Sinhala
}

/**
 * Builds valid grapheme-cluster UTF-16 boundary offsets via BreakIterator.getCharacterInstance()
 * while also keeping Indic virama conjuncts and ZWJ sequences intact so Malayalam chillu/vowel signs
 * and conjuncts never split mid-glyph.
 */
private fun buildGraphemeBoundaries(text: String): IntArray {
    if (text.isEmpty()) return intArrayOf(0)
    val bi = java.text.BreakIterator.getCharacterInstance()
    bi.setText(text)
    val raw = ArrayList<Int>(text.length + 1)
    var s = bi.first()
    var e = bi.next()
    raw.add(0)
    while (e != java.text.BreakIterator.DONE) {
        raw.add(e)
        s = e
        e = bi.next()
    }
    if (raw.last() != text.length) raw.add(text.length)
    if (raw.size <= 2) return raw.toIntArray()

    val merged = ArrayList<Int>(raw.size)
    merged.add(0)
    var idx = 0
    while (idx < raw.size - 1) {
        var clusterEnd = raw[idx + 1]
        while (idx + 1 < raw.size - 1) {
            val prevCp = Character.codePointBefore(text, clusterEnd)
            val nextCp = Character.codePointAt(text, clusterEnd)
            if (isIndicViramaOrJoinerCodePoint(prevCp) || nextCp == 0x200D) {
                idx++
                clusterEnd = raw[idx + 1]
            } else {
                break
            }
        }
        if (clusterEnd > merged.last()) merged.add(clusterEnd)
        idx++
    }
    return merged.toIntArray()
}

private fun snapOffsetToBoundary(bounds: IntArray, raw: Int): Int {
    if (bounds.isEmpty()) return 0
    val clamped = raw.coerceIn(bounds.first(), bounds.last())
    val pos = bounds.binarySearch(clamped)
    if (pos >= 0) return bounds[pos]
    val ins = -pos - 1
    if (ins <= 0) return bounds.first()
    if (ins >= bounds.size) return bounds.last()
    val lo = bounds[ins - 1]
    val hi = bounds[ins]
    return if (clamped - lo <= hi - clamped) lo else hi
}

private fun stepBoundaryBackward(bounds: IntArray, cur: Int): Int {
    if (bounds.size <= 1) return 0
    val pos = bounds.binarySearch(cur)
    val idx = if (pos >= 0) (pos - 1).coerceAtLeast(0) else ((-pos - 1) - 1).coerceAtLeast(0)
    return bounds[idx]
}

private fun stepBoundaryForward(bounds: IntArray, cur: Int): Int {
    if (bounds.size <= 1) return bounds.firstOrNull() ?: 0
    val pos = bounds.binarySearch(cur)
    val idx = if (pos >= 0) (pos + 1).coerceAtMost(bounds.lastIndex) else (-pos - 1).coerceAtMost(bounds.lastIndex)
    return bounds[idx]
}

private fun clampGraphemeRange(bounds: IntArray, rawStart: Int, rawEnd: Int, maxIdx: Int): Pair<Int, Int> {
    if (maxIdx <= 0 || bounds.size < 2) return 0 to 0
    val maxStart = bounds[bounds.lastIndex - 1]
    val s = snapOffsetToBoundary(bounds, rawStart.coerceIn(0, maxStart)).coerceAtMost(maxStart)
    val minEnd = stepBoundaryForward(bounds, s)
    val e = snapOffsetToBoundary(bounds, rawEnd.coerceIn(minEnd, maxIdx)).coerceIn(minEnd, maxIdx)
    return s to e
}

private fun isWordTokenSlice(slice: String): Boolean {
    for (ch in slice) {
        if (ch.isWhitespace()) continue
        val t = Character.getType(ch)
        if (t != Character.OTHER_PUNCTUATION.toInt() &&
            t != Character.DASH_PUNCTUATION.toInt() &&
            t != Character.START_PUNCTUATION.toInt() &&
            t != Character.END_PUNCTUATION.toInt() &&
            t != Character.CONNECTOR_PUNCTUATION.toInt() &&
            t != Character.INITIAL_QUOTE_PUNCTUATION.toInt() &&
            t != Character.FINAL_QUOTE_PUNCTUATION.toInt()
        ) {
            return true
        }
    }
    return false
}

private fun findWordRangeAt(text: String, bounds: IntArray, rawOffset: Int): Pair<Int, Int> {
    val len = text.length
    if (len == 0 || bounds.size < 2) return 0 to 0
    val probe = rawOffset.coerceIn(0, (len - 1).coerceAtLeast(0))
    val wordBi = java.text.BreakIterator.getWordInstance()
    wordBi.setText(text)
    var we = wordBi.following(probe)
    if (we == java.text.BreakIterator.DONE) we = len
    var ws = wordBi.previous()
    if (ws == java.text.BreakIterator.DONE) ws = 0

    if (!isWordTokenSlice(text.substring(ws, we))) {
        val prevEnd = ws
        val prevStart = wordBi.previous()
        val nextStart = we
        val nextEnd = if (nextStart < len) wordBi.following(nextStart) else java.text.BreakIterator.DONE

        val hasPrev = prevStart != java.text.BreakIterator.DONE && prevStart < prevEnd && isWordTokenSlice(text.substring(prevStart, prevEnd))
        val hasNext = nextEnd != java.text.BreakIterator.DONE && nextStart < nextEnd && isWordTokenSlice(text.substring(nextStart, nextEnd))

        when {
            hasPrev && hasNext -> {
                if (probe - prevEnd <= nextStart - probe) {
                    ws = prevStart; we = prevEnd
                } else {
                    ws = nextStart; we = nextEnd
                }
            }
            hasPrev -> { ws = prevStart; we = prevEnd }
            hasNext -> { ws = nextStart; we = nextEnd }
            else -> {
                val gs = snapOffsetToBoundary(bounds, probe).coerceAtMost(bounds[bounds.lastIndex - 1])
                val ge = stepBoundaryForward(bounds, gs)
                return gs to ge
            }
        }
    }
    return clampGraphemeRange(bounds, ws, we, len)
}

private fun safeCursorRect(layout: TextLayoutResult, offset: Int): androidx.compose.ui.geometry.Rect {
    val len = layout.layoutInput.text.length
    return layout.getCursorRect(offset.coerceIn(0, len))
}

private fun mapPositionToOffset(layout: TextLayoutResult, posInText: Offset, maxIdx: Int): Int {
    if (layout.lineCount <= 0 || maxIdx <= 0) return 0
    val clampedY = posInText.y.coerceIn(0f, layout.size.height.toFloat().coerceAtLeast(1f))
    val line = layout.getLineForVerticalPosition(clampedY).coerceIn(0, layout.lineCount - 1)
    val lineLeft = layout.getLineLeft(line)
    val lineRight = layout.getLineRight(line)
    val isRtl = layout.getParagraphDirection(line) == ResolvedTextDirection.Rtl
    return when {
        !isRtl && posInText.x <= lineLeft + 2f -> layout.getLineStart(line).coerceIn(0, maxIdx)
        !isRtl && posInText.x >= lineRight - 2f -> {
            if (line == layout.lineCount - 1) maxIdx
            else layout.getLineEnd(line, visibleEnd = true).coerceIn(0, maxIdx)
        }
        isRtl && posInText.x >= lineRight - 2f -> layout.getLineStart(line).coerceIn(0, maxIdx)
        isRtl && posInText.x <= lineLeft + 2f -> {
            if (line == layout.lineCount - 1) maxIdx
            else layout.getLineEnd(line, visibleEnd = true).coerceIn(0, maxIdx)
        }
        else -> layout.getOffsetForPosition(Offset(posInText.x, clampedY)).coerceIn(0, maxIdx)
    }
}

/**
 * Multi-line canvas-matched text range selector with crisp highlight across all spanned lines,
 * vertical scrolling for long paragraphs, word-tap selection, and Malayalam/Indic/Arabic
 * grapheme-cluster-safe Start/End teardrop handles anchored via TextLayoutResult.getCursorRect().
 */
private data class PreviewDisplayLineMap(
    val displayText: String,
    val origToDisplay: IntArray,
    val displayToOrig: IntArray
)

private fun buildPreviewDisplayLineMap(origText: String, softWrapBreaks: List<Int>): PreviewDisplayLineMap {
    val n = origText.length
    if (softWrapBreaks.isEmpty()) {
        val identity = IntArray(n + 1) { it }
        return PreviewDisplayLineMap(origText, identity, identity)
    }
    val breakSet = HashSet<Int>(softWrapBreaks.size)
    for (b in softWrapBreaks) {
        if (b in 1 until n && origText[b - 1] != '\n') {
            breakSet.add(b)
        }
    }
    if (breakSet.isEmpty()) {
        val identity = IntArray(n + 1) { it }
        return PreviewDisplayLineMap(origText, identity, identity)
    }
    val sb = StringBuilder(n + breakSet.size)
    val origToDisp = IntArray(n + 1)
    val dispToOrig = ArrayList<Int>(n + breakSet.size + 1)
    for (i in 0..n) {
        if (i in breakSet) {
            if (origText[i - 1] == ' ' && sb.isNotEmpty() && sb[sb.length - 1] == ' ') {
                sb.setCharAt(sb.length - 1, '\n')
            } else {
                dispToOrig.add(i)
                sb.append('\n')
            }
        }
        origToDisp[i] = sb.length
        dispToOrig.add(i)
        if (i < n) {
            sb.append(origText[i])
        }
    }
    return PreviewDisplayLineMap(
        displayText = sb.toString(),
        origToDisplay = origToDisp,
        displayToOrig = dispToOrig.toIntArray()
    )
}

@Composable
fun MultiLineTextRangeSelector(
    text: String,
    startIndex: Int,
    endIndex: Int,
    fontSize: TextUnit = 14.sp,
    fontFamily: FontFamily = FontFamily.Default,
    spanFontFamilies: List<Triple<Int, Int, FontFamily>> = emptyList(),
    textAlign: TextAlign = TextAlign.Start,
    textDirection: TextDirection = TextDirection.Content,
    canvasSoftWrapBreaks: List<Int> = emptyList(),
    maxPreviewHeight: Dp = 88.dp,
    onRangeChange: (Int, Int) -> Unit
) {
    val rawText = remember(text) { text.ifEmpty { " " } }
    val maxIdx = rawText.length
    val graphemeBounds = remember(rawText) { buildGraphemeBoundaries(rawText) }
    val (safeS, safeE) = remember(rawText, graphemeBounds, startIndex, endIndex) {
        clampGraphemeRange(graphemeBounds, startIndex, endIndex, maxIdx)
    }
    val lineMap = remember(rawText, canvasSoftWrapBreaks) {
        buildPreviewDisplayLineMap(rawText, canvasSoftWrapBreaks)
    }
    val displayText = lineMap.displayText
    val dispMaxIdx = displayText.length
    val dispS = lineMap.origToDisplay[safeS.coerceIn(0, maxIdx)].coerceIn(0, dispMaxIdx)
    val dispE = lineMap.origToDisplay[safeE.coerceIn(0, maxIdx)].coerceIn(dispS, dispMaxIdx)

    val resolvedStyle = remember(fontSize, fontFamily, textAlign, textDirection) {
        TextStyle(
            fontSize = fontSize,
            fontWeight = FontWeight.Medium,
            fontFamily = fontFamily,
            lineHeight = (fontSize.value * 1.42f).sp,
            textAlign = textAlign,
            textDirection = textDirection
        )
    }

    val annotatedSel = remember(displayText, dispS, dispE, spanFontFamilies, lineMap) {
        buildAnnotatedString {
            append(displayText)
            if (dispS > 0) {
                addStyle(SpanStyle(color = Color(0xFF9E9E9E)), 0, dispS)
            }
            if (dispS < dispE) {
                addStyle(SpanStyle(color = Color.White, background = Color(0x735B9BFF)), dispS, dispE)
            }
            if (dispE < displayText.length) {
                addStyle(SpanStyle(color = Color(0xFF9E9E9E)), dispE, displayText.length)
            }
            for ((s0, e0, ff) in spanFontFamilies) {
                val cs = lineMap.origToDisplay[s0.coerceIn(0, maxIdx)].coerceIn(0, dispMaxIdx)
                val ce = lineMap.origToDisplay[e0.coerceIn(0, maxIdx)].coerceIn(0, dispMaxIdx)
                if (cs < ce) {
                    addStyle(SpanStyle(fontFamily = ff), cs, ce)
                }
            }
        }
    }

    val scrollState = rememberScrollState()
    var layoutResult by remember(displayText) { mutableStateOf<TextLayoutResult?>(null) }
    var viewportHeightPx by remember { mutableFloatStateOf(0f) }
    var contentWidthPx by remember { mutableFloatStateOf(1f) }
    var draggingHandle by remember { mutableIntStateOf(-1) } // 0=start, 1=end
    var autoScrollDir by remember { mutableIntStateOf(0) } // -1=up, 1=down
    var autoScrollSpeedPx by remember { mutableFloatStateOf(8f) }
    var dragViewportY by remember { mutableFloatStateOf(0f) }
    var dragPointerX by remember { mutableFloatStateOf(0f) }
    var dragGrabOff by remember { mutableStateOf(Offset.Zero) }

    val curStart by rememberUpdatedState(safeS)
    val curEnd by rememberUpdatedState(safeE)
    val curLayout by rememberUpdatedState(layoutResult)
    val curViewportH by rememberUpdatedState(viewportHeightPx)
    val curContentW by rememberUpdatedState(contentWidthPx)
    val curOnRangeChange by rememberUpdatedState(onRangeChange)
    val curLineMap by rememberUpdatedState(lineMap)

    val density = LocalDensity.current
    val hPadDp = 14.dp
    val topPadDp = 8.dp
    val bottomPadDp = 28.dp
    val hPadPx = with(density) { hPadDp.toPx() }
    val topPadPx = with(density) { topPadDp.toPx() }
    val bulbDropPx = with(density) { 13.dp.toPx() }
    val leanPx = with(density) { 2.dp.toPx() }
    val rPx = with(density) { 6.5.dp.toPx() }
    val clampMarginPx = rPx + leanPx + with(density) { 1.5.dp.toPx() }

    LaunchedEffect(draggingHandle, autoScrollDir) {
        if (draggingHandle != -1 && autoScrollDir != 0) {
            while (true) {
                val scrolled = scrollState.scrollBy(autoScrollDir * autoScrollSpeedPx)
                val layout = curLayout
                if (layout != null && kotlin.math.abs(scrolled) > 0.05f) {
                    val lm = curLineMap
                    val targetContentY = (dragViewportY + scrollState.value).coerceIn(0f, layout.size.height.toFloat() + topPadPx)
                    val targetTextPos = Offset(dragPointerX, targetContentY) + dragGrabOff - Offset(hPadPx, topPadPx)
                    val rawDispOff = mapPositionToOffset(layout, targetTextPos, lm.displayText.length)
                    val rawOrigOff = lm.displayToOrig[rawDispOff.coerceIn(0, lm.displayToOrig.lastIndex)]
                    if (draggingHandle == 0) {
                        val maxStart = stepBoundaryBackward(graphemeBounds, curEnd)
                        val snapped = snapOffsetToBoundary(graphemeBounds, rawOrigOff).coerceIn(0, maxStart)
                        if (snapped != curStart) curOnRangeChange(snapped, curEnd)
                    } else {
                        val minEnd = stepBoundaryForward(graphemeBounds, curStart)
                        val snapped = snapOffsetToBoundary(graphemeBounds, rawOrigOff).coerceIn(minEnd, maxIdx)
                        if (snapped != curEnd) curOnRangeChange(curStart, snapped)
                    }
                }
                kotlinx.coroutines.delay(16L)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(maxPreviewHeight)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF0A0A0A))
            .border(1.dp, Color(0xFF262626), RoundedCornerShape(6.dp))
            .onSizeChanged { viewportHeightPx = it.height.toFloat() }
            .verticalScroll(scrollState)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { contentWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(displayText, graphemeBounds) {
                    val touchSlop = viewConfiguration.touchSlop
                    val bulbHitRadius = 26.dp.toPx()
                    val tipHitRadius = 22.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val layout = curLayout?.takeIf { it.layoutInput.text.text == displayText }
                        if (layout == null) return@awaitEachGesture
                        val lm = curLineMap
                        val dS = lm.origToDisplay[curStart.coerceIn(0, maxIdx)].coerceIn(0, lm.displayText.length)
                        val dE = lm.origToDisplay[curEnd.coerceIn(0, maxIdx)].coerceIn(dS, lm.displayText.length)

                        val sRect = safeCursorRect(layout, dS)
                        val eRect = safeCursorRect(layout, dE)
                        val sTipX = (hPadPx + sRect.left).coerceIn(clampMarginPx, (curContentW - clampMarginPx).coerceAtLeast(clampMarginPx))
                        val sTipY = topPadPx + sRect.bottom
                        val eTipX = (hPadPx + eRect.left).coerceIn(clampMarginPx, (curContentW - clampMarginPx).coerceAtLeast(clampMarginPx))
                        val eTipY = topPadPx + eRect.bottom
                        val sBulb = Offset(sTipX - leanPx, sTipY + bulbDropPx)
                        val eBulb = Offset(eTipX + leanPx, eTipY + bulbDropPx)

                        val distSBulb = (down.position - sBulb).getDistance()
                        val distEBulb = (down.position - eBulb).getDistance()
                        val distS = minOf((down.position - Offset(sTipX, sTipY)).getDistance(), distSBulb)
                        val distE = minOf((down.position - Offset(eTipX, eTipY)).getDistance(), distEBulb)

                        val candidateHandle = when {
                            distS <= bulbHitRadius && distE <= bulbHitRadius -> if (distS <= distE) 0 else 1
                            distS <= bulbHitRadius -> 0
                            distE <= bulbHitRadius -> 1
                            else -> -1
                        }
                        val grabOffset = if (candidateHandle == 0) {
                            Offset(sTipX - down.position.x, (topPadPx + (sRect.top + sRect.bottom) * 0.5f) - down.position.y)
                        } else if (candidateHandle == 1) {
                            Offset(eTipX - down.position.x, (topPadPx + (eRect.top + eRect.bottom) * 0.5f) - down.position.y)
                        } else {
                            Offset.Zero
                        }
                        val tappedOnBulb = distSBulb <= bulbHitRadius || distEBulb <= bulbHitRadius

                        var maxDist = 0f
                        var lastPos = down.position
                        var lastUptime = down.uptimeMillis
                        var dragActive = false

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                lastPos = change?.position ?: lastPos
                                lastUptime = change?.uptimeMillis ?: lastUptime
                                break
                            }
                            lastPos = change.position
                            lastUptime = change.uptimeMillis
                            val moveDist = (change.position - down.position).getDistance()
                            if (moveDist > maxDist) maxDist = moveDist

                            val shouldDragHandle = candidateHandle != -1 &&
                                (dragActive || tappedOnBulb || (moveDist > touchSlop * 0.5f && distS.coerceAtMost(distE) <= tipHitRadius))

                            if (shouldDragHandle) {
                                dragActive = true
                                draggingHandle = candidateHandle
                                change.consume()

                                val vpY = change.position.y - scrollState.value
                                dragPointerX = change.position.x
                                dragViewportY = vpY
                                dragGrabOff = grabOffset

                                val targetTextPos = change.position + grabOffset - Offset(hPadPx, topPadPx)
                                val rawDispOff = mapPositionToOffset(layout, targetTextPos, lm.displayText.length)
                                val rawOrigOff = lm.displayToOrig[rawDispOff.coerceIn(0, lm.displayToOrig.lastIndex)]
                                if (candidateHandle == 0) {
                                    val maxStart = stepBoundaryBackward(graphemeBounds, curEnd)
                                    val snapped = snapOffsetToBoundary(graphemeBounds, rawOrigOff).coerceIn(0, maxStart)
                                    if (snapped != curStart) {
                                        curOnRangeChange(snapped, curEnd)
                                    }
                                } else {
                                    val minEnd = stepBoundaryForward(graphemeBounds, curStart)
                                    val snapped = snapOffsetToBoundary(graphemeBounds, rawOrigOff).coerceIn(minEnd, maxIdx)
                                    if (snapped != curEnd) {
                                        curOnRangeChange(curStart, snapped)
                                    }
                                }

                                val edgeMargin = 20.dp.toPx()
                                when {
                                    vpY < edgeMargin && scrollState.value > 0 -> {
                                        autoScrollDir = -1
                                        val over = (edgeMargin - vpY).coerceAtLeast(1f)
                                        autoScrollSpeedPx = ((over / edgeMargin) * 10f).coerceIn(4f, 15f)
                                    }
                                    curViewportH > 0f && vpY > curViewportH - edgeMargin && scrollState.value < scrollState.maxValue -> {
                                        autoScrollDir = 1
                                        val over = (vpY - (curViewportH - edgeMargin)).coerceAtLeast(1f)
                                        autoScrollSpeedPx = ((over / edgeMargin) * 10f).coerceIn(4f, 15f)
                                    }
                                    else -> {
                                        autoScrollDir = 0
                                    }
                                }
                            }
                        }

                        draggingHandle = -1
                        autoScrollDir = 0

                        if (!dragActive && !tappedOnBulb && maxDist < touchSlop && (lastUptime - down.uptimeMillis) < 450L) {
                            val tapInText = lastPos - Offset(hPadPx, topPadPx)
                            val tapDispOff = mapPositionToOffset(layout, tapInText, lm.displayText.length)
                            val tapOrigOff = lm.displayToOrig[tapDispOff.coerceIn(0, lm.displayToOrig.lastIndex)]
                            val (ws, we) = findWordRangeAt(rawText, graphemeBounds, tapOrigOff)
                            curOnRangeChange(ws, we)
                        }
                    }
                }
        ) {
            Text(
                text = annotatedSel,
                style = resolvedStyle,
                softWrap = true,
                maxLines = Int.MAX_VALUE,
                overflow = TextOverflow.Clip,
                onTextLayout = { layoutResult = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = hPadDp, end = hPadDp, top = topPadDp, bottom = bottomPadDp)
            )

            Canvas(modifier = Modifier.matchParentSize()) {
                val layout = layoutResult?.takeIf { it.layoutInput.text.text == displayText } ?: return@Canvas
                val sRect = safeCursorRect(layout, dispS)
                val eRect = safeCursorRect(layout, dispE)

                fun drawHandle(rect: androidx.compose.ui.geometry.Rect, leanSign: Float) {
                    val rawX = hPadPx + rect.left
                    val tipX = rawX.coerceIn(clampMarginPx, (size.width - clampMarginPx).coerceAtLeast(clampMarginPx))
                    val lineTopY = topPadPx + rect.top
                    val lineBotY = topPadPx + rect.bottom
                    val tipY = lineBotY + 1.dp.toPx()
                    val bulbY = tipY + bulbDropPx
                    val bulbCx = tipX + leanSign * leanPx

                    // Crisp caret bar on exact character boundary
                    drawLine(
                        color = Color(0xFF141414),
                        start = Offset(tipX, lineTopY),
                        end = Offset(tipX, lineBotY),
                        strokeWidth = 3.dp.toPx()
                    )
                    drawLine(
                        color = Color.White,
                        start = Offset(tipX, lineTopY),
                        end = Offset(tipX, lineBotY),
                        strokeWidth = 1.6.dp.toPx()
                    )

                    val drop = Path().apply {
                        moveTo(tipX, tipY)
                        cubicTo(
                            tipX + (bulbCx - tipX) * 0.4f + rPx * 0.55f,
                            tipY + 4.5.dp.toPx(),
                            bulbCx + rPx,
                            bulbY - rPx * 0.4f,
                            bulbCx + rPx,
                            bulbY
                        )
                        cubicTo(bulbCx + rPx, bulbY + rPx, bulbCx - rPx, bulbY + rPx, bulbCx - rPx, bulbY)
                        cubicTo(
                            bulbCx - rPx,
                            bulbY - rPx * 0.4f,
                            tipX + (bulbCx - tipX) * 0.4f - rPx * 0.55f,
                            tipY + 4.5.dp.toPx(),
                            tipX,
                            tipY
                        )
                        close()
                    }
                    drawPath(drop, Color(0xFF141414), style = Stroke(width = 2.4.dp.toPx()))
                    drawPath(drop, Color.White)
                }

                drawHandle(sRect, -1f)
                drawHandle(eRect, 1f)
            }
        }
    }
}

/**
 * Character-anchored text selection delegating to [MultiLineTextRangeSelector].
 */
@Composable
fun CharacterAnchoredTextSelection(
    text: String,
    startIndex: Int,
    endIndex: Int,
    fontSize: TextUnit = 14.sp,
    fontFamily: FontFamily = FontFamily.Default,
    spanFontFamilies: List<Triple<Int, Int, FontFamily>> = emptyList(),
    onRangeChange: (Int, Int) -> Unit
) {
    MultiLineTextRangeSelector(
        text = text,
        startIndex = startIndex,
        endIndex = endIndex,
        fontSize = fontSize,
        fontFamily = fontFamily,
        spanFontFamilies = spanFontFamilies,
        onRangeChange = onRangeChange
    )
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
