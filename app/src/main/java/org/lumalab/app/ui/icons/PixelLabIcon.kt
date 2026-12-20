package org.lumalab.app.ui.icons

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource

@Composable
fun PixelLabIcon(
    @DrawableRes resId: Int,
    contentDescription: String?,
    tint: Color = Color.White,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isValidRes = remember(resId) {
        resId != 0 && runCatching {
            context.resources.getResourceTypeName(resId).isNotBlank()
        }.getOrDefault(false)
    }
    if (isValidRes) {
        Image(
            painter = painterResource(id = resId),
            contentDescription = contentDescription,
            colorFilter = ColorFilter.tint(tint),
            contentScale = ContentScale.Fit,
            modifier = modifier
        )
    } else {
        Icon(
            imageVector = LumaLabIcons.Adjust,
            contentDescription = contentDescription,
            tint = tint,
            modifier = modifier
        )
    }
}
