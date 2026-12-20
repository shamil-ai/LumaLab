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
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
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

@Composable
fun RootFullScreenOverlay(
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    val registry = LocalRootOverlayRegistry.current
    val curBack by rememberUpdatedState(onBack)
    val curContentState = rememberUpdatedState<@Composable () -> Unit> {
        BackHandler(enabled = true) { curBack() }
        content()
    }
    if (registry != null) {
        DisposableEffect(registry) {
            val id = registry.add(curContentState)
            onDispose { registry.remove(id) }
        }
    } else {
        BackHandler(enabled = true) { curBack() }
        content()
    }
}

@Composable
fun LumaFullScreenScaffoldOverlay(
    onBack: () -> Unit,
    containerColor: Color = Color.Black,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable BoxScope.() -> Unit
) {
    RootFullScreenOverlay(onBack = onBack) {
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
