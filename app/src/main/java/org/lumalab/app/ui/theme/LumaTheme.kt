package org.lumalab.app.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.lumalab.app.ui.icons.PixelLabIcon

object LumaColors {
    val PureBlack = Color(0xFF000000)
    val WorkspaceBg = Color(0xFF202020)
    val CanvasOutline = Color(0xFF444444)
    val CheckerPaperWhite = Color(0xFFFFFFFF)
    val CheckerPaperGrey = Color(0xFFD4D4D4)
    val PanelBg = Color(0xFF000000)
    val RowBg = Color(0xFF0A0A0A)
    val SubRowBg = Color(0xFF0D0D0D)
    val SubtleBox = Color(0xFF1A1A1A)
    val Divider = Color(0xFF262626)

    val SliderBlue = Color(0xFFE5E5E5)
    val SliderInactive = Color(0xFF262626)
    val AccentBlue = Color(0xFFFFFFFF)
    val ElectricBlue = Color(0xFFD4D4D4)
    val NeonCyan = Color(0xFFFFFFFF)
    val StudioActive = Color(0xFF262626)
    val StudioActiveBorder = Color(0xFF737373)

    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFCCCCCC)
    val TextMuted = Color(0xFF777777)

    val SegmentedActiveBg = Color(0xFFBDBDBD)
    val SegmentedActiveText = Color(0xFF111111)
    val SegmentedInactiveBg = Color(0xFF222222)
    val SegmentedInactiveText = Color(0xFFAAAAAA)

    val ToastBg = Color(0xCC1E1E1E)
    val Danger = Color(0xFFEF4444)
    val Success = Color(0xFF22C55E)
    val CheckerLight = Color(0xFF262626)
    val CheckerDark = Color(0xFF1A1A1A)
}

private val PixelLabDarkScheme = darkColorScheme(
    primary = LumaColors.StudioActive,
    secondary = LumaColors.StudioActiveBorder,
    background = LumaColors.PureBlack,
    surface = LumaColors.PureBlack,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = LumaColors.TextPrimary,
    onSurface = LumaColors.TextPrimary
)

@Composable
fun LumaLabTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PixelLabDarkScheme,
        content = content
    )
}

@Composable
fun FlatHDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(LumaColors.Divider)
    )
}

@Composable
fun FlatVDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .width(1.dp)
            .fillMaxHeight()
            .background(LumaColors.Divider)
    )
}

@Composable
fun PixelLabDialogBox(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(LumaColors.PureBlack)
            .border(1.dp, LumaColors.Divider),
        content = content
    )
}

@Composable
fun PixelLabFlatButton(
    text: String,
    active: Boolean = false,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    @DrawableRes iconRes: Int? = null,
    onClick: () -> Unit
) {
    val contentTint = if (active) Color.White else LumaColors.TextSecondary
    Row(
        modifier = modifier
            .background(if (active) LumaColors.StudioActive else LumaColors.SubtleBox)
            .border(1.dp, if (active) LumaColors.StudioActiveBorder else LumaColors.Divider)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (iconRes != null) {
            PixelLabIcon(iconRes, null, contentTint, Modifier.size(16.dp))
            if (text.isNotEmpty()) Spacer(Modifier.width(5.dp))
        } else if (icon != null) {
            Icon(icon, null, tint = contentTint, modifier = Modifier.size(16.dp))
            if (text.isNotEmpty()) Spacer(Modifier.width(5.dp))
        }
        if (text.isNotEmpty()) {
            Text(
                text = text,
                color = contentTint,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
fun PixelLabRedCapHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(24.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(Color(0xFFE53935))
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(Color.White)
        )
        Text(
            text = "  $title  ",
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(Color.White)
        )
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(Color(0xFFE53935))
        )
    }
}
