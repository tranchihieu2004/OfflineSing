package com.tranchihieu.offlinesing.feature.player

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.tranchihieu.offlinesing.core.playback.PlayerConnection
import com.tranchihieu.offlinesing.core.playback.PlayerState
import com.tranchihieu.offlinesing.core.playback.QueueItem
import com.tranchihieu.offlinesing.core.ui.AudioArt
import kotlinx.coroutines.delay

private const val POSITION_POLL_MS = 200L

internal val QueueItem.artwork: AudioArt? get() = fileUri?.let { AudioArt(it, artVersion) }

/** The playback position, refreshed while it advances. */
@Composable
internal fun rememberPosition(player: PlayerConnection, state: PlayerState): Long {
    var position by remember { mutableLongStateOf(player.position()) }
    LaunchedEffect(player, state.current?.uid, state.isPlaying, state.seekCount) {
        do {
            position = player.position()
            delay(POSITION_POLL_MS)
        } while (state.isPlaying)
    }
    return position
}

@Composable
internal fun IconAction(icon: Int, label: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(painter = painterResource(icon), contentDescription = stringResource(label))
    }
}

@Composable
internal fun PlayPauseIcon(showPause: Boolean, modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(if (showPause) R.drawable.ic_pause else R.drawable.ic_play),
        contentDescription = stringResource(if (showPause) R.string.pause else R.string.play),
        modifier = modifier,
    )
}
