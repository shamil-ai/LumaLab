package org.lumalab.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import org.lumalab.app.R
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.icons.PixelLabIcon
import org.lumalab.app.ui.theme.FlatHDivider
import org.lumalab.app.ui.theme.LumaColors

@Composable
fun FloatingGridControlBar(
    visible: Boolean,
    isGridEditMode: Boolean,
    magnetEnabled: Boolean,
    hasSelectedGuide: Boolean,
    onToggleMagnet: () -> Unit,
    onToggleGridEditMode: () -> Unit,
    onAddVGuide: () -> Unit,
    onAddHGuide: () -> Unit,
    onRemoveGuide: () -> Unit,
    onOpenPositionDialog: () -> Unit,
    onOpenSettings: () -> Unit,
    onResetGuides: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        if (!isGridEditMode) {
            // Compact 2-Icon Floating Pill Bar directly above the bottom tab bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp, top = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xEE14171F))
                        .border(1.dp, Color(0xFF2D3342), RoundedCornerShape(20.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GridPillIconBtn(
                        resId = R.drawable.pl_magnet_24,
                        desc = "Magnet Snap",
                        active = magnetEnabled,
                        onClick = onToggleMagnet
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(18.dp)
                            .background(Color(0xFF2D3342))
                    )
                    GridPillVectorBtn(
                        icon = LumaLabIcons.GridEditGear,
                        desc = "Grid Edit Mode",
                        active = false,
                        onClick = onToggleGridEditMode
                    )
                }
            }
        } else {
            // Full Expanded PixelLab Grid Edit Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0A0C10))
            ) {
                FlatHDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    // 1. Magnet Snap Toggle
                    GridFlatBtn(R.drawable.pl_magnet_24, "Magnet Snap", magnetEnabled, onClick = onToggleMagnet)
                    // 2. Grid Edit Mode Toggle (highlighted active)
                    GridFlatVectorBtn(LumaLabIcons.GridEditGear, "Exit Grid Edit", true, onClick = onToggleGridEditMode)
                    // 3. Add Vertical Guide
                    GridFlatBtn(R.drawable.pl_add_v_24, "Add V Guide", false, onClick = onAddVGuide)
                    // 4. Add Horizontal Guide
                    GridFlatBtn(R.drawable.pl_add_h_24, "Add H Guide", false, onClick = onAddHGuide)
                    // 5. Delete Selected Guide
                    GridFlatBtn(
                        iconRes = R.drawable.pl_rem_guide_24,
                        desc = "Delete Guide",
                        active = false,
                        dimmed = !hasSelectedGuide,
                        onClick = onRemoveGuide
                    )
                    // 6. Exact Position Slider Dialog (|<->|)
                    GridFlatVectorBtn(
                        icon = LumaLabIcons.GuidePosition,
                        desc = "Guide Position",
                        active = false,
                        dimmed = !hasSelectedGuide,
                        onClick = onOpenPositionDialog
                    )
                    // 7. Grid Count Settings Dialog
                    GridFlatBtn(R.drawable.pl_config_grid_24, "Grid Settings", false, onClick = onOpenSettings)
                    // 8. Reset Grid
                    GridFlatBtn(R.drawable.pl_reset_24, "Reset Grid", false, onClick = onResetGuides)
                }
            }
        }
    }
}

@Composable
private fun GridPillIconBtn(
    @DrawableRes resId: Int,
    desc: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) Color(0xFF162B4D) else Color.Transparent)
            .border(
                width = if (active) 1.dp else 0.dp,
                color = if (active) LumaColors.AccentBlue else Color.Transparent,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        PixelLabIcon(
            resId = resId,
            contentDescription = desc,
            tint = if (active) LumaColors.AccentBlue else Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun GridPillVectorBtn(
    icon: ImageVector,
    desc: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) Color(0xFF162B4D) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (active) LumaColors.AccentBlue else Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun GridFlatBtn(
    @DrawableRes iconRes: Int,
    desc: String,
    active: Boolean,
    enabled: Boolean = true,
    dimmed: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) Color(0xFF162B4D) else Color.Transparent)
            .border(
                width = if (active) 1.dp else 0.dp,
                color = if (active) LumaColors.AccentBlue else Color.Transparent,
                shape = RoundedCornerShape(6.dp)
            )
            .alpha(if (enabled && !dimmed) 1f else 0.42f)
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

@Composable
private fun GridFlatVectorBtn(
    icon: ImageVector,
    desc: String,
    active: Boolean,
    enabled: Boolean = true,
    dimmed: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) Color(0xFF162B4D) else Color.Transparent)
            .border(
                width = if (active) 1.dp else 0.dp,
                color = if (active) LumaColors.AccentBlue else Color.Transparent,
                shape = RoundedCornerShape(6.dp)
            )
            .alpha(if (enabled && !dimmed) 1f else 0.42f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (active) LumaColors.AccentBlue else Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}
