package org.lumalab.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex

/**
 * Root-level overlay registry replacing androidx.compose.ui.window.Dialog for full-screen
 * and popup modals so Android 14 / ColorOS 14 system bars & gesture navigation insets never
 * miscalculate window height or push bottom rows (Crop Row 3, CANCEL/OK) off-screen.
 */
class RootOverlayRegistry {
    private var nextId = 1
    val entries = mutableStateListOf<Pair<Int, State<@Composable () -> Unit>>>()

    fun add(contentState: State<@Composable () -> Unit>): Int {
        val id = nextId++
        entries.add(id to contentState)
        return id
    }

    fun remove(id: Int) {
        entries.removeAll { it.first == id }
    }
}

val LocalRootOverlayRegistry = staticCompositionLocalOf<RootOverlayRegistry?> { null }

@Composable
fun RootOverlayHost(content: @Composable () -> Unit) {
    val registry = remember { RootOverlayRegistry() }
    CompositionLocalProvider(LocalRootOverlayRegistry provides registry) {
        Box(modifier = Modifier.fillMaxSize()) {
            content()
            registry.entries.forEach { (id, slotState) ->
                key(id) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(400f + (id % 50))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                    ) {
                        slotState.value.invoke()
                    }
                }
            }
        }
    }
}

/**
 * PixelLab-style dark confirmation dialog card (#121212, 1dp dark-grey border, 5dp corner radius,
 * bold warm amber/yellow "Confirmation :" title, crisp white message, uppercase right-aligned actions).
 */
@Composable
fun BackConfirmAlertDialog(
    title: String = "Confirmation :",
    message: String = "Are you sure you want to go back? Unsaved changes will be lost.",
    confirmLabel: String = "GO BACK",
    cancelLabel: String = "CANCEL",
    dismissOnBackPress: Boolean = true,
    onDismissCancel: () -> Unit,
    onConfirmBack: () -> Unit
) {
    Dialog(
        onDismissRequest = { if (dismissOnBackPress) onDismissCancel() },
        properties = DialogProperties(
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(min = 280.dp, max = 420.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFF121212))
                    .border(1.dp, Color(0xFF333333), RoundedCornerShape(5.dp))
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = title,
                    color = Color(0xFFFBBF24),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = message,
                    color = Color.White,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = cancelLabel.uppercase(),
                        color = Color(0xFFD1D5DB),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(onClick = onDismissCancel)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                    Text(
                        text = confirmLabel.uppercase(),
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(onClick = onConfirmBack)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun RootFullScreenOverlay(
    onBack: () -> Unit,
    confirmOnBack: Boolean = false,
    confirmTitle: String = "Confirmation :",
    confirmMessage: String = "Are you sure you want to go back? Unsaved changes will be lost.",
    content: @Composable () -> Unit
) {
    val registry = LocalRootOverlayRegistry.current
    val curBack by rememberUpdatedState(onBack)
    var showBackConfirm by remember { mutableStateOf(false) }
    val curContentState = rememberUpdatedState<@Composable () -> Unit> {
        BackHandler(enabled = true) {
            if (confirmOnBack) showBackConfirm = true else curBack()
        }
        content()
        if (showBackConfirm) {
            BackConfirmAlertDialog(
                title = confirmTitle,
                message = confirmMessage,
                onDismissCancel = { showBackConfirm = false },
                onConfirmBack = {
                    showBackConfirm = false
                    curBack()
                }
            )
        }
    }
    if (registry != null) {
        DisposableEffect(registry) {
            val id = registry.add(curContentState)
            onDispose { registry.remove(id) }
        }
    } else {
        BackHandler(enabled = true) {
            if (confirmOnBack) showBackConfirm = true else curBack()
        }
        content()
        if (showBackConfirm) {
            BackConfirmAlertDialog(
                title = confirmTitle,
                message = confirmMessage,
                onDismissCancel = { showBackConfirm = false },
                onConfirmBack = {
                    showBackConfirm = false
                    curBack()
                }
            )
        }
    }
}

@Composable
fun LumaFullScreenScaffoldOverlay(
    onBack: () -> Unit,
    confirmOnBack: Boolean = false,
    confirmTitle: String = "Confirmation :",
    confirmMessage: String = "Are you sure you want to go back? Unsaved changes will be lost.",
    containerColor: Color = Color.Black,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable BoxScope.() -> Unit
) {
    RootFullScreenOverlay(
        onBack = onBack,
        confirmOnBack = confirmOnBack,
        confirmTitle = confirmTitle,
        confirmMessage = confirmMessage
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(containerColor)
                .statusBarsPadding()
                .navigationBarsPadding(),
            containerColor = containerColor,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = topBar,
            bottomBar = bottomBar
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .clipToBounds(),
                content = content
            )
        }
    }
}
