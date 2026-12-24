package org.lumalab.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Signature Lightroom Mobile Hollow-Ring Slider:
 * - Height 50dp, label left (13sp, #D6D6D6), tabular value right
 * - 2dp track (#4A4A4A base, #FFFFFF active fill from center 0 for bipolar or left 0 for unipolar)
 * - 16dp hollow circle thumb (1.8dp border, #161616 fill) with a 2dp track break around the ring
 * - Optional color gradient track (Temp, Tint, Vibrance, Saturation, HSL)
 * - Double-tap anywhere on the slider to reset to defaultValue
 */
@Composable
fun LightroomSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    displayValue: String = (if (value.isFinite()) value else 0f).roundToInt().toString(),
    defaultValue: Float = 0f,
    bipolar: Boolean = (valueRange.start < 0f && valueRange.endInclusive > 0f),
    gradientColors: List<Color>? = null,
    nudgeStep: Float? = null,
    allowUnboundedInput: Boolean = true,
    onValueChangeFinished: () -> Unit = {},
    onValueChange: (Float) -> Unit
) {
    val span = (valueRange.endInclusive - valueRange.start).let {
        if (it.isFinite() && it > 0.0001f) it else 0.0001f
    }
    val step = nudgeStep ?: when {
        span <= 10f -> 0.1f
        span >= 180f -> 5f
        else -> 1f
    }
    val safeVal = if (value.isFinite()) value else defaultValue
    val clamped = safeVal.coerceIn(valueRange.start, valueRange.endInclusive)
    val frac = ((clamped - valueRange.start) / span).coerceIn(0f, 1f)
    val zeroFrac = ((0f - valueRange.start) / span).coerceIn(0f, 1f)
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    val curRange by rememberUpdatedState(valueRange)
    val curDefault by rememberUpdatedState(defaultValue)
    var showNumberDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .pointerInput(valueRange, defaultValue) {
                detectTapGestures(
                    onDoubleTap = {
                        onValueChange(curDefault.coerceIn(curRange.start, curRange.endInclusive))
                        onValueChangeFinished()
                    }
                )
            },
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = Color(0xFFD6D6D6),
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal
            )
            Text(
                text = displayValue,
                color = Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF222222))
                    .border(0.8.dp, Color(0xFF3E3E3E), RoundedCornerShape(4.dp))
                    .clickable { showNumberDialog = true }
                    .padding(horizontal = 6.dp, vertical = 1.5.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 40.dp)
                    .clickable {
                        val next = if (allowUnboundedInput && safeVal !in curRange) safeVal - step
                        else (clamped - step).coerceIn(curRange.start, curRange.endInclusive)
                        onValueChange(next)
                        onValueChangeFinished()
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF242424))
                        .border(1.dp, Color(0xFF3A3A3A), RoundedCornerShape(4.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("-", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(valueRange, defaultValue) {
                        val pad = 9.dp.toPx()
                        detectTapGestures(
                            onDoubleTap = {
                                onValueChange(curDefault.coerceIn(curRange.start, curRange.endInclusive))
                                onValueChangeFinished()
                            },
                            onTap = { off ->
                                val usable = (trackWidthPx - pad * 2f).coerceAtLeast(1f)
                                val f = ((off.x - pad) / usable).coerceIn(0f, 1f)
                                onValueChange(curRange.start + f * (curRange.endInclusive - curRange.start))
                                onValueChangeFinished()
                            }
                        )
                    }
                    .pointerInput(valueRange) {
                        val pad = 9.dp.toPx()
                        detectDragGestures(
                            onDragEnd = { onValueChangeFinished() },
                            onDragCancel = { onValueChangeFinished() }
                        ) { change, _ ->
                            change.consume()
                            val usable = (trackWidthPx - pad * 2f).coerceAtLeast(1f)
                            val f = ((change.position.x - pad) / usable).coerceIn(0f, 1f)
                            onValueChange(curRange.start + f * (curRange.endInclusive - curRange.start))
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val pad = 9.dp.toPx()
                    val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
                    val cy = size.height / 2f
                    val trackH = 2.dp.toPx()
                    val thumbR = 8.dp.toPx() // 16dp diameter hollow circle
                    val breakGap = 2.dp.toPx()
                    val cx = pad + frac * usableW

                    if (gradientColors != null && gradientColors.size >= 2) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = gradientColors,
                                startX = pad,
                                endX = pad + usableW
                            ),
                            topLeft = Offset(pad, cy - trackH / 2f),
                            size = Size(usableW, trackH)
                        )
                    } else {
                        // Inactive base track
                        drawRect(
                            color = Color(0xFF4A4A4A),
                            topLeft = Offset(pad, cy - trackH / 2f),
                            size = Size(usableW, trackH)
                        )
                        // Active white fill from center (bipolar) or left (unipolar)
                        val activeStart = if (bipolar) minOf(pad + zeroFrac * usableW, cx) else pad
                        val activeEnd = if (bipolar) maxOf(pad + zeroFrac * usableW, cx) else cx
                        val activeW = (activeEnd - activeStart).coerceAtLeast(0f)
                        if (activeW > 0f) {
                            drawRect(
                                color = Color.White,
                                topLeft = Offset(activeStart, cy - trackH / 2f),
                                size = Size(activeW, trackH)
                            )
                        }
                    }

                    // 2dp track break around the hollow ring
                    drawCircle(
                        color = Color(0xFF161616),
                        radius = thumbR + breakGap,
                        center = Offset(cx, cy)
                    )
                    // Hollow ring thumb (#161616 fill, 1.8dp crisp white/light border)
                    drawCircle(
                        color = Color(0xFF161616),
                        radius = thumbR,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = Color(0xFFE5E5E5),
                        radius = thumbR,
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.8.dp.toPx())
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 40.dp)
                    .clickable {
                        val next = if (allowUnboundedInput && safeVal !in curRange) safeVal + step
                        else (clamped + step).coerceIn(curRange.start, curRange.endInclusive)
                        onValueChange(next)
                        onValueChangeFinished()
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF242424))
                        .border(1.dp, Color(0xFF3A3A3A), RoundedCornerShape(4.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("+", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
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
