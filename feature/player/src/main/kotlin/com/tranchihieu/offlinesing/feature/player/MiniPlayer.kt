package com.tranchihieu.offlinesing.feature.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tranchihieu.offlinesing.core.playback.PlayerConnection
import com.tranchihieu.offlinesing.core.playback.PlayerState
import com.tranchihieu.offlinesing.core.ui.Artwork
import com.tranchihieu.offlinesing.core.ui.glass
import com.tranchihieu.offlinesing.core.ui.rememberGlassPane
import com.tranchihieu.offlinesing.core.ui.R as UiR

/** The bar at the bottom of the library that shows what is playing. */
@Composable
internal fun MiniPlayer(
    player: PlayerConnection,
    state: PlayerState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val song = state.current ?: return
    val position = rememberPosition(player, state)

    val bar = @Composable { progressModifier: Modifier ->
        LinearProgressIndicator(
            progress = { if (song.durationMs > 0) position.toFloat() / song.durationMs else 0f },
            modifier = progressModifier.fillMaxWidth(),
            drawStopIndicator = {},
        )
        Row(
            modifier = Modifier.clickable(onClick = onOpen).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(song.artwork, Modifier.size(44.dp))
            Column(Modifier.weight(1f)) {
                Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = song.artist.ifEmpty { stringResource(UiR.string.unknown_artist) },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = player::togglePlay) { PlayPauseIcon(state.showPause) }
            IconAction(R.drawable.ic_skip_next, R.string.next_song, player::next)
        }
    }

    val shape = RoundedCornerShape(28.dp)
    val pane = rememberGlassPane(shape)
    if (pane == null) {
        Surface(modifier, tonalElevation = 3.dp) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding()) { bar(Modifier) }
        }
    } else {
        // A pane floating over the list, so that the songs can be seen bending behind it.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(
                modifier.navigationBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                    .fillMaxWidth()
                    .glass(pane)
                    .clip(shape),
            ) {
                // Inset so that the rounded corners do not cut the line off.
                bar(Modifier.padding(horizontal = 28.dp).padding(top = 6.dp))
            }
        }
    }
}
