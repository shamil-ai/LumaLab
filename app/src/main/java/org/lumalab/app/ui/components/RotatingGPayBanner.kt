package org.lumalab.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun RotatingGPayBanner(
    gpayNumber: String = "6238986403",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val messages = remember {
        listOf(
            "സപ്പോർട്ട് • GPay",
            "Support • GPay",
            "ادعمنا • GPay",
            "सपोर्ट • GPay"
        )
    }
    var msgIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(3000L)
            msgIndex = (msgIndex + 1) % messages.size
        }
    }

    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF141820))
            .border(1.dp, Color(0xFF263244), RoundedCornerShape(6.dp))
            .clickable {
                runCatching {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("GPay Number", gpayNumber))
                    Toast.makeText(context, "GPay Copied: $gpayNumber", Toast.LENGTH_SHORT).show()
                }
            }
            .padding(horizontal = 5.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Crossfade(
                targetState = messages[msgIndex],
                animationSpec = tween(durationMillis = 650),
                label = "gpay_lang_fade"
            ) { label ->
                Text(
                    text = label,
                    color = Color(0xFF93C5FD),
                    fontSize = 8.sp,
                    lineHeight = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
            Text(
                text = gpayNumber,
                color = Color.White,
                fontSize = 10.sp,
                lineHeight = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
