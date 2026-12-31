package com.tranchihieu.offlinesing.feature.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tranchihieu.offlinesing.core.playback.PlayerConnection
import com.tranchihieu.offlinesing.core.playback.PlayerState
import com.tranchihieu.offlinesing.core.playback.QueueItem
import com.tranchihieu.offlinesing.core.ui.Artwork
import com.tranchihieu.offlinesing.core.ui.formatDuration
import com.tranchihieu.offlinesing.core.ui.glass
import com.tranchihieu.offlinesing.core.ui.jelly
import com.tranchihieu.offlinesing.core.ui.rememberGlassPane
import com.tranchihieu.offlinesing.core.ui.rememberJelly
import com.tranchihieu.offlinesing.core.ui.R as UiR

/** From this width the timeline fits between the title and the buttons. */
private val WIDE_BAR = 600.dp

// Large enough to read and hit at arm's length.
private val COVER = 56.dp
private val BUTTON = 52.dp
private val BUTTON_ICON = 30.dp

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

    val sheet = LocalSheet.current
    // The click comes before the hold, so that the hold sees touches first.
    val body = @Composable {
        BoxWithConstraints(
            Modifier.onPlaced { sheet?.barContent = it }.clickable(onClick = onOpen).then(scrubbing),
        ) {
            val timeline = @Composable { timelineModifier: Modifier ->
                Timeline(shown, duration, scrubbing = scrub != null, modifier = timelineModifier)
            }
            val padding = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            if (maxWidth >= WIDE_BAR) {
                Row(
                    modifier = padding.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(song.artwork, Modifier.size(COVER).barPart(Part.COVER))
                    TitleAndArtist(song, Modifier.width(240.dp))
                    timeline(Modifier.weight(1f))
                    Buttons(player, state)
                }
            } else {
                Column(padding.fillMaxWidth()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Artwork(song.artwork, Modifier.size(COVER).barPart(Part.COVER))
                        TitleAndArtist(song, Modifier.weight(1f))
                        Buttons(player, state)
                    }
                    timeline(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp))
                }
            }
        }
    }

    val shape = RoundedCornerShape(32.dp)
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

@Composable
private fun TitleAndArtist(song: QueueItem, modifier: Modifier) {
    Column(modifier) {
        Text(
            text = song.title,
            modifier = Modifier.barPart(Part.TITLE),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = song.artist.ifEmpty { stringResource(UiR.string.unknown_artist) },
            modifier = Modifier.barPart(Part.ARTIST),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Buttons(player: PlayerConnection, state: PlayerState) {
    Row {
        IconButton(onClick = player::togglePlay, modifier = Modifier.size(BUTTON).barPart(Part.PLAY)) {
            PlayPauseIcon(state.showPause, Modifier.size(BUTTON_ICON))
        }
        IconButton(onClick = player::next, modifier = Modifier.size(BUTTON).barPart(Part.NEXT)) {
            Icon(
                painter = painterResource(R.drawable.ic_skip_next),
                contentDescription = stringResource(R.string.next_song),
                modifier = Modifier.size(BUTTON_ICON),
            )
        }
    }
}

/** Time played, the line, and the length of the song. The line swells while it is being held. */
@Composable
private fun Timeline(shownMs: Long, durationMs: Long, scrubbing: Boolean, modifier: Modifier = Modifier) {
    val thickness by animateDpAsState(if (scrubbing) 12.dp else 6.dp, label = "thickness")
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = formatDuration(shownMs),
            modifier = Modifier.barPart(Part.ELAPSED),
            style = MaterialTheme.typography.labelMedium,
        )
        LinearProgressIndicator(
            progress = { if (durationMs > 0) shownMs.toFloat() / durationMs else 0f },
            modifier = Modifier.weight(1f).height(thickness).barPart(Part.TIMELINE),
            drawStopIndicator = {},
        )
        Text(
            text = formatDuration(durationMs),
            modifier = Modifier.barPart(Part.DURATION),
            style = MaterialTheme.typography.labelMedium,
        )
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
