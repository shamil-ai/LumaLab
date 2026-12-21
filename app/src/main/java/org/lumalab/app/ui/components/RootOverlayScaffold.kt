package org.lumalab.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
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
 * Reusable English dark confirmation AlertDialog shown whenever system Back is pressed
 * inside any tool, dialog, overlay, or on the main editor canvas.
 */
@Composable
fun BackConfirmAlertDialog(
    title: String = "Go Back?",
    message: String = "Are you sure you want to go back? Unsaved changes in this tool may be lost.",
    confirmLabel: String = "Go Back",
    cancelLabel: String = "Cancel",
    onDismissCancel: () -> Unit,
    onConfirmBack: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismissCancel,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        ),
        containerColor = Color(0xFF1A1A1E),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFD6DAE2),
        title = {
            Text(
                text = title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = message,
                color = Color(0xFFD6DAE2),
                fontSize = 13.5.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirmBack) {
                Text(
                    text = confirmLabel,
                    color = Color(0xFFEF4444),
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissCancel) {
                Text(
                    text = cancelLabel,
                    color = Color(0xFF94A3B8)
                )
            }
        }
    )
}

@Composable
fun RootFullScreenOverlay(
    onBack: () -> Unit,
    confirmOnBack: Boolean = false,
    confirmTitle: String = "Go Back?",
    confirmMessage: String = "Are you sure you want to go back? Unsaved changes in this tool may be lost.",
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
    confirmTitle: String = "Go Back?",
    confirmMessage: String = "Are you sure you want to go back? Unsaved changes in this tool may be lost.",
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
