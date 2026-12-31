package com.tranchihieu.offlinesing.feature.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
            Turntable(song.artwork, state.isPlaying, shown / duration, modifier)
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
    Box(Modifier.fillMaxWidth().jelly(jelly)) {
        // Behind the controls rather than around them, so that it can fade while they move.
        Box(Modifier.matchParentSize().arrivesLate().glass(pane))
        Column(Modifier.fillMaxWidth().padding(inset), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = song.title,
                modifier = Modifier.playerPart(Part.TITLE),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song.artist.ifEmpty { stringResource(UiR.string.unknown_artist) },
                modifier = Modifier.playerPart(Part.ARTIST),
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
        modifier = Modifier.padding(top = 8.dp).playerPart(Part.TIMELINE),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = formatDuration(seek.shown.toLong()),
            modifier = Modifier.playerPart(Part.ELAPSED),
            style = MaterialTheme.typography.labelMedium,
        )
        Text(
            text = formatDuration(seek.duration),
            modifier = Modifier.playerPart(Part.DURATION),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun Transport(state: PlayerState, player: PlayerConnection, onOpenQueue: () -> Unit) {
    Row(
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(R.drawable.ic_queue, R.string.queue, onOpenQueue, Modifier.arrivesLate())
        IconAction(R.drawable.ic_skip_previous, R.string.previous_song, player::previous, Modifier.arrivesLate())
        FilledIconButton(onClick = player::togglePlay, modifier = Modifier.size(72.dp).playerPart(Part.PLAY)) {
            PlayPauseIcon(state.showPause, Modifier.size(36.dp))
        }
        IconAction(R.drawable.ic_skip_next, R.string.next_song, player::next, Modifier.playerPart(Part.NEXT))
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
    IconButton(onClick = onClick, modifier = Modifier.arrivesLate()) {
        Icon(
            painter = painterResource(icon),
            contentDescription = stringResource(label),
            tint = if (active) MaterialTheme.colorScheme.primary else LocalContentColor.current.copy(alpha = 0.5f),
        )
    }
}
