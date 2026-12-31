package com.tranchihieu.offlinesing.feature.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tranchihieu.offlinesing.core.playback.PlayerConnection

/**
 * Lays the player over [content]: a bar at the bottom while something is queued, and the full
 * player, which slides up when the bar is tapped or swiped up and leaves when swiped down.
 */
@Composable
fun PlayerHost(player: PlayerConnection, content: @Composable (Modifier) -> Unit) {
    val state by player.state.collectAsStateWithLifecycle()
    val hasSong = state.current != null
    val sheet = rememberSheetState()
    var showQueue by rememberSaveable { mutableStateOf(false) }
    val visible by remember(sheet) { derivedStateOf { sheet.hidden < 1f } }
    val drag = rememberDraggableState(sheet::dragBy)
    val swipe = Modifier.draggable(
        state = drag,
        orientation = Orientation.Vertical,
        enabled = !showQueue,
        onDragStopped = { velocity -> sheet.release(velocity) },
    )

    // An emptied queue leaves nothing to show.
    LaunchedEffect(hasSong) {
        if (!hasSong) {
            showQueue = false
            sheet.close()
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { sheet.height = it.height }) {
        // Screen readers must not reach what the open player covers.
        val covered = if (sheet.isOpen) Modifier.clearAndSetSemantics {} else Modifier
        Column(Modifier.fillMaxSize().then(covered)) {
            content(
                // The mini player covers the navigation bar area, so screens above must not pad for it.
                Modifier.weight(1f).then(
                    if (hasSong) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier,
                ),
            )
            if (hasSong) MiniPlayer(player, state, onOpen = sheet::open, modifier = swipe)
        }

        if (hasSong && visible) {
            BackHandler {
                if (showQueue) showQueue = false else sheet.close()
            }
            // The gesture is read by a box that stays put, while the surface inside it moves.
            Box(Modifier.fillMaxSize().then(swipe)) {
                Surface(Modifier.fillMaxSize().graphicsLayer { translationY = sheet.hidden * size.height }) {
                    if (showQueue) {
                        QueueScreen(state, player, onBack = { showQueue = false })
                    } else {
                        NowPlayingScreen(
                            state = state,
                            player = player,
                            onBack = sheet::close,
                            onOpenQueue = { showQueue = true },
                        )
                    }
                }
            }
        }
    }
}
