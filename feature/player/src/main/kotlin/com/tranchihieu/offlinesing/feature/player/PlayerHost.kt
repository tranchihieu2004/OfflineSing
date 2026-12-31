package com.tranchihieu.offlinesing.feature.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tranchihieu.offlinesing.core.playback.PlayerConnection
import com.tranchihieu.offlinesing.core.ui.GlassBackdrop
import com.tranchihieu.offlinesing.core.ui.LocalBottomBarInset
import com.tranchihieu.offlinesing.core.ui.LocalGlassBase
import com.tranchihieu.offlinesing.core.ui.LocalHazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * Lays the player over [content]: a bar at the bottom while something is queued, and the full
 * player, which grows out of the bar, or out of what [content] names, and shrinks back into the bar
 * when swiped down.
 */
@Composable
fun PlayerHost(player: PlayerConnection, content: @Composable (Modifier, openPlayer: (from: Rect?) -> Unit) -> Unit) {
    val state by player.state.collectAsStateWithLifecycle()
    val hasSong = state.current != null
    val sheet = rememberSheetState()
    val openPlayer = remember(sheet) { { from: Rect? -> sheet.open(from) } }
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

    val glass = LocalGlassBase.current != null
    val barHaze = rememberHazeState()
    var measuredBar by remember { mutableIntStateOf(0) }
    val seed = state.current?.fileUri?.toString()
    val hiddenBehindPlayer by remember(sheet) { derivedStateOf { sheet.hidden <= 0f } }
    val barHeight = with(LocalDensity.current) { (if (hasSong) measuredBar else 0).toDp() }

    Box(Modifier.fillMaxSize().onSizeChanged { sheet.height = it.height }) {
        // Screen readers must not reach what the open player covers.
        val covered = if (sheet.isOpen) Modifier.clearAndSetSemantics {} else Modifier
        Box(Modifier.fillMaxSize().then(covered)) {
            Box(if (glass) Modifier.fillMaxSize().hazeSource(barHaze) else Modifier.fillMaxSize()) {
                GlassBackdrop(state.current?.artwork, seed, moving = state.isPlaying && !hiddenBehindPlayer)
                // Screens scroll behind a glass bar, but end above a solid one.
                CompositionLocalProvider(LocalBottomBarInset provides if (glass) barHeight else 0.dp) {
                    content(
                        Modifier.fillMaxSize()
                            .padding(bottom = if (glass) 0.dp else barHeight)
                            // The mini player covers the navigation bar area, so screens must not pad for it.
                            .then(
                                if (hasSong) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier,
                            ),
                        openPlayer,
                    )
                }
            }
            if (hasSong) {
                CompositionLocalProvider(LocalHazeState provides barHaze.takeIf { glass }) {
                    MiniPlayer(
                        player = player,
                        state = state,
                        onOpen = { sheet.open() },
                        onPlaced = { sheet.bar = it },
                        modifier = Modifier.align(Alignment.BottomCenter)
                            .onSizeChanged { measuredBar = it.height }
                            // Gives way to the player growing out of it.
                            .graphicsLayer { alpha = 1f - fadeAt(1f - sheet.hidden) }
                            .then(swipe),
                    )
                }
            }
        }

        if (hasSong && visible) {
            BackHandler {
                if (showQueue) showQueue = false else sheet.close()
            }
            // The gesture is read by a box that stays put, while the surface inside it moves.
            Box(Modifier.fillMaxSize().then(swipe)) {
                Surface(Modifier.fillMaxSize().morphCard(sheet)) {
                    val sheetHaze = rememberHazeState()
                    Box {
                        // The backdrop fills the card, whatever its shape; only what lies on it shrinks.
                        GlassBackdrop(
                            art = state.current?.artwork,
                            seed = seed,
                            moving = state.isPlaying,
                            modifier = Modifier.hazeSource(sheetHaze),
                        )
                        CompositionLocalProvider(LocalHazeState provides sheetHaze.takeIf { glass }) {
                            Box(Modifier.fillMaxSize().morphContent(sheet)) {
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
        }
    }
}
