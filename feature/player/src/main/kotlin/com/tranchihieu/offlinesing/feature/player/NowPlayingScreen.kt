package com.tranchihieu.offlinesing.feature.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tranchihieu.offlinesing.core.ui.LocalGlassBase
import com.tranchihieu.offlinesing.core.ui.LocalHazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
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
    var sleepOpen by remember { mutableStateOf(false) }
    val glass = LocalGlassBase.current != null
    val screenHaze = rememberHazeState()
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            modifier = if (glass) Modifier.hazeSource(screenHaze) else Modifier,
            // The card behind paints the background, which fades on its own.
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            topBar = {
                TopAppBar(
                    modifier = Modifier.ridesCard().arrivesLate(),
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    title = { Text(stringResource(R.string.now_playing)) },
                    navigationIcon = { IconAction(R.drawable.ic_collapse, R.string.close_now_playing, onBack) },
                    actions = { SleepTimerButton(player.sleepTimer) { sleepOpen = !sleepOpen } },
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
                playing = state.isPlaying,
                onDrag = { dragged = it },
                onRelease = {
                    dragged?.let { player.seekTo(it.toLong()) }
                    dragged = null
                },
            )
            val turntable = @Composable { modifier: Modifier ->
                Turntable(song.artwork, state.isPlaying, shown / duration, seeking = dragged != null, modifier)
            }
            val lyricsPage = @Composable { modifier: Modifier ->
                LyricsPage(
                    item = song,
                    isPlaying = state.isPlaying,
                    seekCount = state.seekCount,
                    player = player,
                    modifier = modifier,
                )
            }
            // Little vertical padding, because a phone held sideways is short.
            BoxWithConstraints(Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp, vertical = 8.dp)) {
                // Landscape phones and tablets have the record beside the controls.
                if (maxWidth > maxHeight) {
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        RecordPager(Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true), turntable, lyricsPage)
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
                            RecordPager(Modifier.widthIn(max = 480.dp).aspectRatio(1f), turntable, lyricsPage)
                        }
                        Controls(song, state, player, seek, onOpenQueue)
                        Spacer(Modifier.size(24.dp))
                    }
                }
            }
        }
    CompositionLocalProvider(LocalHazeState provides screenHaze.takeIf { glass }) {
        SleepMenu(sleepOpen, player.sleepTimer, onDismiss = { sleepOpen = false })
    }
    }
}

/** The record, with the lyrics on the page beside it: swipe sideways between the two. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecordPager(
    modifier: Modifier,
    record: @Composable (Modifier) -> Unit,
    lyrics: @Composable (Modifier) -> Unit,
) {
    val pages = rememberPagerState(pageCount = { 2 })
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(state = pages, modifier = Modifier.fillMaxWidth().weight(1f)) { page ->
            if (page == 0) record(Modifier.fillMaxSize()) else lyrics(Modifier.fillMaxSize())
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageDot(selected = pages.currentPage == 0, label = R.string.page_record)
            PageDot(selected = pages.currentPage == 1, label = R.string.page_lyrics)
        }
    }
}

/** A small dot for a page of [RecordPager]; the one for the page shown is brighter. */
@Composable
private fun PageDot(selected: Boolean, label: Int) {
    val description = stringResource(label)
    val color = if (selected) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
    }
    Box(Modifier.size(6.dp).background(color, CircleShape).semantics { contentDescription = description })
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
        val failedSong by player.karaoke.failed.collectAsStateWithLifecycle()
        val settings by player.karaoke.settings.collectAsStateWithLifecycle()
        val failed = settings.enabled && failedSong == song.songId
        val holding by player.karaoke.holding.collectAsStateWithLifecycle()
        // The singer's microphone is on the title's own line; the pill it opens into rises above it.
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = song.title,
                    modifier = Modifier.weight(1f)
                        .playerPart(Part.TITLE)
                        .basicMarquee(iterations = if (atRest) Int.MAX_VALUE else 0),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                VoiceControl(
                    songId = song.songId,
                    playing = state.isPlaying,
                    karaoke = player.karaoke,
                    // The line below ends a little inside the edge, and the pill ends with it.
                    modifier = Modifier.padding(start = 16.dp, end = 6.dp).comesWith(Part.PLAY),
                )
            }
            Text(
                text = when {
                    failed -> stringResource(R.string.separation_failed)
                    holding != null -> stringResource(R.string.separating_wait, holding ?: 0)
                    else -> song.artist.ifEmpty { stringResource(UiR.string.unknown_artist) }
                },
                modifier = Modifier.comesWith(Part.TITLE),
                style = MaterialTheme.typography.bodyLarge,
                color = if (failed) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(Modifier.comesWith(Part.TITLE)) {
            SeekBar(seek)
        }
        Transport(state, player, onOpenQueue)
    }
}

private class SeekBarState(
    val shown: Float,
    val duration: Long,
    val playing: Boolean,
    val onDrag: (Float) -> Unit,
    val onRelease: () -> Unit,
)

/** The line through the song, and the times under its ends. */
@Composable
private fun SeekBar(seek: SeekBarState) {
    SeekLine(
        position = seek.shown,
        duration = seek.duration.toFloat(),
        playing = seek.playing,
        onDrag = seek.onDrag,
        onRelease = seek.onRelease,
        modifier = Modifier.padding(top = 4.dp),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        Text(formatDuration(seek.shown.toLong()), style = MaterialTheme.typography.labelSmall, color = quiet)
        Text(formatDuration(seek.duration), style = MaterialTheme.typography.labelSmall, color = quiet)
    }
}

@Composable
private fun Transport(state: PlayerState, player: PlayerConnection, onOpenQueue: () -> Unit) {
    val holding by player.karaoke.holding.collectAsStateWithLifecycle()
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
            PlayPauseIcon(state.showPause || holding != null, Modifier.size(30.dp))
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
