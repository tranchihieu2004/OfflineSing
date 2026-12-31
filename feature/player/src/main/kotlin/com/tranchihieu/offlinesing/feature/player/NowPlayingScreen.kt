package com.tranchihieu.offlinesing.feature.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tranchihieu.offlinesing.core.playback.PlayerConnection
import com.tranchihieu.offlinesing.core.playback.PlayerState
import com.tranchihieu.offlinesing.core.playback.QueueItem
import com.tranchihieu.offlinesing.core.playback.RepeatMode
import com.tranchihieu.offlinesing.core.ui.formatDuration
import com.tranchihieu.offlinesing.core.ui.glass
import com.tranchihieu.offlinesing.core.ui.jelly
import com.tranchihieu.offlinesing.core.ui.rememberGlassPane
import com.tranchihieu.offlinesing.core.ui.rememberJelly
import com.tranchihieu.offlinesing.core.ui.R as UiR

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NowPlayingScreen(
    state: PlayerState,
    player: PlayerConnection,
    onBack: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.now_playing)) },
                navigationIcon = { IconAction(R.drawable.ic_collapse, R.string.close_now_playing, onBack) },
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
            Turntable(song.artwork, state.isPlaying, shown / duration, modifier)
        }
        // Little vertical padding, because a phone held sideways is short.
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp, vertical = 8.dp)) {
            // Landscape phones and tablets have the record beside the controls.
            if (maxWidth > maxHeight) {
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    turntable(Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true))
                    Column(
                        modifier = Modifier.weight(1f).fillMaxSize().verticalScroll(rememberScrollState()),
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
    // In the liquid glass theme the controls sit on one pane.
    val pane = rememberGlassPane(RoundedCornerShape(32.dp))
    val inset = if (pane != null) 16.dp else 0.dp
    val jelly = rememberJelly()
    Column(Modifier.fillMaxWidth().jelly(jelly).glass(pane).padding(inset), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = song.title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = song.artist.ifEmpty { stringResource(UiR.string.unknown_artist) },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        SeekBar(seek)
        Transport(state, player, onOpenQueue)
    }
}

private class SeekBarState(
    val shown: Float,
    val duration: Long,
    val onDrag: (Float) -> Unit,
    val onRelease: () -> Unit,
)

@Composable
private fun SeekBar(seek: SeekBarState) {
    Slider(
        value = seek.shown,
        onValueChange = seek.onDrag,
        onValueChangeFinished = seek.onRelease,
        valueRange = 0f..seek.duration.toFloat(),
        modifier = Modifier.padding(top = 8.dp),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatDuration(seek.shown.toLong()), style = MaterialTheme.typography.labelMedium)
        Text(formatDuration(seek.duration), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Transport(state: PlayerState, player: PlayerConnection, onOpenQueue: () -> Unit) {
    Row(
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(R.drawable.ic_queue, R.string.queue, onOpenQueue)
        IconAction(R.drawable.ic_skip_previous, R.string.previous_song, player::previous)
        FilledIconButton(onClick = player::togglePlay, modifier = Modifier.size(72.dp)) {
            PlayPauseIcon(state.showPause, Modifier.size(36.dp))
        }
        IconAction(R.drawable.ic_skip_next, R.string.next_song, player::next)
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
    }
}

@Composable
private fun Toggle(icon: Int, label: Int, active: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            painter = painterResource(icon),
            contentDescription = stringResource(label),
            tint = if (active) MaterialTheme.colorScheme.primary else LocalContentColor.current.copy(alpha = 0.5f),
        )
    }
}
