package org.lumalab.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.lumalab.app.R
import org.lumalab.app.ui.icons.PixelLabIcon
import org.lumalab.app.ui.theme.FlatHDivider
import org.lumalab.app.ui.theme.LumaColors

@Composable
fun FloatingGridControlBar(
    visible: Boolean,
    magnetEnabled: Boolean,
    hasSelectedGuide: Boolean,
    onToggleMagnet: () -> Unit,
    onOpenSettings: () -> Unit,
    onAddHGuide: () -> Unit,
    onAddVGuide: () -> Unit,
    onRemoveGuide: () -> Unit,
    onCenterH: () -> Unit,
    onCenterV: () -> Unit,
    onResetGuides: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = visible, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(LumaColors.PureBlack)
        ) {
            FlatHDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                GridFlatBtn(R.drawable.pl_magnet_24, "Magnet Snap", magnetEnabled, true, onToggleMagnet)
                GridFlatBtn(R.drawable.pl_config_grid_24, "Grid Settings", false, true, onOpenSettings)
                GridFlatBtn(R.drawable.pl_add_h_24, "Add H Guide", false, true, onAddHGuide)
                GridFlatBtn(R.drawable.pl_add_v_24, "Add V Guide", false, true, onAddVGuide)
                GridFlatBtn(R.drawable.pl_rem_guide_24, "Remove Guide", false, hasSelectedGuide, onRemoveGuide)
                GridFlatBtn(R.drawable.pl_align_horizontal_center, "Center H", false, true, onCenterH)
                GridFlatBtn(R.drawable.pl_align_vertical_center, "Center V", false, true, onCenterV)
                GridFlatBtn(R.drawable.pl_reset_24, "Reset Guides", false, true, onResetGuides)
            }
        }
    }
}

@Composable
private fun GridFlatBtn(
    @DrawableRes iconRes: Int,
    desc: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        PixelLabIcon(
            resId = iconRes,
            contentDescription = desc,
            tint = if (active) LumaColors.AccentBlue else Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}
