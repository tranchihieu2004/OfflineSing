package com.tranchihieu.offlinesing.feature.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tranchihieu.offlinesing.core.playback.PlayerConnection
import com.tranchihieu.offlinesing.core.playback.PlayerState
import com.tranchihieu.offlinesing.core.playback.QueueItem
import com.tranchihieu.offlinesing.core.playback.RepeatMode
import com.tranchihieu.offlinesing.core.ui.R as UiR
import com.tranchihieu.offlinesing.core.ui.formatDuration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NowPlayingScreen(
    state: PlayerState,
    player: PlayerConnection,
    onBack: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val sheet = LocalSheet.current
    val moving by remember(sheet) { derivedStateOf { sheet != null && sheet.hidden > 0f } }
    Scaffold(
        // The card behind paints the background, which fades on its own.
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        topBar = {
            TopAppBar(
                modifier = Modifier.ridesCard().arrivesLate(),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = { Text(stringResource(R.string.now_playing)) },
                navigationIcon = { IconAction(R.drawable.ic_collapse, R.string.close_now_playing, onBack) },
                actions = { SleepTimerButton(player.sleepTimer) },
            )
        },
    ) { padding ->
        val song = state.current ?: return@Scaffold
        val position = rememberPosition(player, state)
        val duration = song.durationMs.coerceAtLeast(1)
        // While dragging, the thumb and the needle follow the finger rather than playback.
        var dragged by remember(song.uid) { mutableStateOf<Float?>(null) }
        val shown = dragged ?: position.coerceIn(0, duration).toFloat()
        val seek = SeekBarState(
            shown = shown,
            duration = duration,
            onDrag = { dragged = it },
            onRelease = {
                dragged?.let { player.seekTo(it.toLong()) }
                dragged = null
            },
        )
        val turntable = @Composable { modifier: Modifier ->
            Turntable(song.artwork, state.isPlaying, shown / duration, seeking = dragged != null, modifier)
        }
        // Little vertical padding, because a phone held sideways is short.
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp, vertical = 8.dp)) {
            // Landscape phones and tablets have the record beside the controls.
            if (maxWidth > maxHeight) {
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    turntable(Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true))
                    val scroll = rememberScrollState()
                    Column(
                        // A scrolling column cuts off what leaves it, and the pieces leave it on their way.
                        modifier = Modifier.weight(1f).fillMaxSize()
                            .then(if (moving) Modifier else Modifier.verticalScroll(scroll)),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Controls(song, state, player, seek, onOpenQueue)
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        turntable(Modifier.widthIn(max = 480.dp).aspectRatio(1f))
                    }
                    Spacer(Modifier.size(16.dp))
                    Controls(song, state, player, seek, onOpenQueue)
                    Spacer(Modifier.size(24.dp))
                }
            }
        }
    }
}

@Composable
private fun Controls(
    song: QueueItem,
    state: PlayerState,
    player: PlayerConnection,
    seek: SeekBarState,
    onOpenQueue: () -> Unit,
) {
    val sheet = LocalSheet.current
    val atRest by remember(sheet) { derivedStateOf { sheet == null || sheet.hidden <= 0f } }
    // A finger moving up or down among the controls must not pull the whole player away.
    val kept = Modifier.draggable(rememberDraggableState {}, Orientation.Vertical)
    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().then(kept)) {
        Text(
            text = song.title,
            modifier = Modifier.fillMaxWidth()
                .playerPart(Part.TITLE)
                .basicMarquee(iterations = if (atRest) Int.MAX_VALUE else 0),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Column(Modifier.comesWith(Part.TITLE)) {
            Text(
                text = song.artist.ifEmpty { stringResource(UiR.string.unknown_artist) },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            SeekBar(seek)
        }
        Transport(state, player, onOpenQueue)
    }
}

private class SeekBarState(
    val shown: Float,
    val duration: Long,
    val onDrag: (Float) -> Unit,
    val onRelease: () -> Unit,
)

/** A thin line with a dot to drag, and the times under its ends. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekBar(seek: SeekBarState) {
    val range = 0f..seek.duration.toFloat()
    val line = remember(range) { SliderState(seek.shown, trackRange = range) }
    line.value = seek.shown
    Slider(
        state = line,
        onValueChange = seek.onDrag,
        onValueChangeFinished = seek.onRelease,
        modifier = Modifier.padding(top = 8.dp),
        thumb = { Box(Modifier.size(12.dp).background(MaterialTheme.colorScheme.primary, CircleShape)) },
        track = { slider ->
            SliderDefaults.Track(
                sliderState = slider,
                modifier = Modifier.height(3.dp),
                thumbTrackGapSize = 0.dp,
                trackInsideCornerSize = 0.dp,
                drawStopIndicator = null,
            )
        },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        Text(formatDuration(seek.shown.toLong()), style = MaterialTheme.typography.labelSmall, color = quiet)
        Text(formatDuration(seek.duration), style = MaterialTheme.typography.labelSmall, color = quiet)
    }
}

@Composable
private fun Transport(state: PlayerState, player: PlayerConnection, onOpenQueue: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Toggle(
            icon = if (state.repeatMode == RepeatMode.ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
            label = when (state.repeatMode) {
                RepeatMode.OFF -> R.string.repeat_off
                RepeatMode.ALL -> R.string.repeat_all
                RepeatMode.ONE -> R.string.repeat_one
            },
            active = state.repeatMode != RepeatMode.OFF,
            onClick = player::cycleRepeat,
        )
        IconAction(R.drawable.ic_skip_previous, R.string.previous_song, player::previous, Modifier.comesWith(Part.PLAY))
        OutlinedIconButton(
            onClick = player::togglePlay,
            modifier = Modifier.size(60.dp).playerPart(Part.PLAY),
            border = BorderStroke(1.5.dp, LocalContentColor.current),
        ) {
            PlayPauseIcon(state.showPause, Modifier.size(30.dp))
        }
        IconAction(R.drawable.ic_skip_next, R.string.next_song, player::next, Modifier.playerPart(Part.NEXT))
        IconAction(R.drawable.ic_queue, R.string.queue, onOpenQueue, Modifier.playerPart(Part.QUEUE))
    }
}

@Composable
private fun Toggle(icon: Int, label: Int, active: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.comesWith(Part.PLAY)) {
        Icon(
            painter = painterResource(icon),
            contentDescription = stringResource(label),
            tint = if (active) MaterialTheme.colorScheme.primary else LocalContentColor.current.copy(alpha = 0.5f),
        )
    }
}
