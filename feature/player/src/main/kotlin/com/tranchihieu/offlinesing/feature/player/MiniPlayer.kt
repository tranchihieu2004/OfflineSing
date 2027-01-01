package com.tranchihieu.offlinesing.feature.player

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tranchihieu.offlinesing.core.playback.PlayerConnection
import com.tranchihieu.offlinesing.core.playback.PlayerState
import com.tranchihieu.offlinesing.core.ui.Artwork
import com.tranchihieu.offlinesing.core.ui.formatDuration
import com.tranchihieu.offlinesing.core.ui.glass
import com.tranchihieu.offlinesing.core.ui.jelly
import com.tranchihieu.offlinesing.core.ui.rememberGlassPane
import com.tranchihieu.offlinesing.core.ui.rememberJelly
import com.tranchihieu.offlinesing.core.ui.R as UiR

private val BAR_HEIGHT = 56.dp
private val COVER = 48.dp
private val BUTTON = 40.dp
private val RING = 34.dp

/** A held drag along the bar: where it started and where it has got to. */
private data class Scrub(val fromMs: Long, val draggedPx: Float, val targetMs: Long)

/**
 * The bar at the bottom of the library that shows what is playing. Tapping it opens the player,
 * and holding it then sliding sideways moves through the song without leaving the library.
 */
@Composable
internal fun MiniPlayer(
    player: PlayerConnection,
    state: PlayerState,
    onOpen: () -> Unit,
    onOpenQueue: () -> Unit,
    onPlaced: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val song = state.current ?: return
    val position = rememberPosition(player, state)
    var scrub by remember(song.uid) { mutableStateOf<Scrub?>(null) }
    val duration = song.durationMs.coerceAtLeast(0)
    val shown = scrub?.targetMs ?: position.coerceIn(0, duration)

    val latestPosition by rememberUpdatedState(position)
    val haptics = LocalHapticFeedback.current
    val scrubbing = Modifier.pointerInput(song.uid) {
        detectHoldAndSlide(
            onHold = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                scrub = Scrub(latestPosition, 0f, latestPosition)
            },
            onSlide = { amount, width ->
                scrub = scrub?.let {
                    val dragged = it.draggedPx + amount
                    it.copy(draggedPx = dragged, targetMs = scrubTarget(it.fromMs, dragged, width, duration))
                }
            },
            onRelease = {
                // A hold without a slide leaves playback where it is.
                scrub?.takeIf { it.draggedPx != 0f }?.let { player.seekTo(it.targetMs) }
                scrub = null
            },
            onCancel = { scrub = null },
        )
    }

    // A song held for its voice is on its way: it shows as playing, and says how long it will be.
    val holding by player.karaoke.holding.collectAsStateWithLifecycle()

    val sheet = LocalSheet.current
    // Text does not scroll behind an open player.
    val inSight by remember(sheet) { derivedStateOf { sheet == null || sheet.hidden >= 1f } }
    val artist = song.artist.ifEmpty { stringResource(UiR.string.unknown_artist) }
    // The click comes before the hold, so that the hold sees touches first.
    val body = @Composable {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides BUTTON) {
            Row(
                modifier = Modifier.onPlaced { sheet?.barContent = it }
                    .clickable(onClick = onOpen)
                    .then(scrubbing)
                    .fillMaxWidth()
                    .height(BAR_HEIGHT)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(song.artwork, Modifier.size(COVER).barPart(Part.COVER).clip(RoundedCornerShape(16.dp)))
                Text(
                    text = holding?.let { stringResource(R.string.separating_wait_short, it) }
                        ?: "${song.title} - $artist",
                    modifier = Modifier.weight(1f)
                        .padding(horizontal = 10.dp)
                        .barPart(Part.TITLE)
                        .basicMarquee(iterations = if (inSight) Int.MAX_VALUE else 0),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                )
                PlayButton(
                    player = player,
                    showPause = state.showPause || holding != null,
                    progress = { if (duration > 0) shown.toFloat() / duration else 0f },
                    modifier = Modifier.barPart(Part.PLAY),
                )
                IconAction(R.drawable.ic_skip_next, R.string.next_song, player::next, Modifier.barPart(Part.NEXT))
                IconAction(R.drawable.ic_queue, R.string.queue, onOpenQueue, Modifier.barPart(Part.QUEUE))
            }
        }
    }

    val shape = RoundedCornerShape(20.dp)
    val pane = rememberGlassPane(shape)
    val jelly = rememberJelly()
    if (pane == null) {
        Surface(modifier.onGloballyPositioned { onPlaced(it.boundsInRoot()) }, tonalElevation = 3.dp) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                Box {
                    body()
                    scrub?.let { ScrubTime(it.targetMs, duration, Modifier.align(Alignment.TopCenter)) }
                }
            }
        }
    } else {
        // A pane floating over the list, so that the songs can be seen bending behind it.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Box(
                modifier.navigationBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                    .fillMaxWidth(),
            ) {
                // Measured before the jelly moves it, so that the player returns to where the bar rests.
                Box(Modifier.onGloballyPositioned { onPlaced(it.boundsInRoot()) }.jelly(jelly).glass(pane).clip(shape)) {
                    body()
                }
                scrub?.let { ScrubTime(it.targetMs, duration, Modifier.align(Alignment.TopCenter)) }
            }
        }
    }
}

/** Play or pause, inside a ring that shows how far the song has got. */
@Composable
private fun PlayButton(player: PlayerConnection, showPause: Boolean, progress: () -> Float, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = progress,
            modifier = Modifier.size(RING),
            strokeWidth = 2.dp,
            trackColor = LocalContentColor.current.copy(alpha = 0.15f),
            gapSize = 0.dp,
        )
        IconButton(onClick = player::togglePlay, modifier = Modifier.size(BUTTON)) {
            PlayPauseIcon(showPause, Modifier.size(20.dp))
        }
    }
}

/** The time under the finger, large and above the bar where the hand does not cover it. */
@Composable
private fun ScrubTime(targetMs: Long, durationMs: Long, modifier: Modifier = Modifier) {
    Surface(
        // Takes no height, so that the bar and the list above it do not move.
        modifier = modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, 0) { placeable.place(0, -placeable.height - 12.dp.roundToPx()) }
        },
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.inverseSurface,
    ) {
        Text(
            text = "${formatDuration(targetMs)} / ${formatDuration(durationMs)}",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }
}
