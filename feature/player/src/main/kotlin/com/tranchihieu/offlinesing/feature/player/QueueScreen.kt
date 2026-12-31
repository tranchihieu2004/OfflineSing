package com.tranchihieu.offlinesing.feature.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tranchihieu.offlinesing.core.playback.PlayerConnection
import com.tranchihieu.offlinesing.core.playback.PlayerState
import com.tranchihieu.offlinesing.core.playback.QueueItem
import com.tranchihieu.offlinesing.core.ui.Artwork
import com.tranchihieu.offlinesing.core.ui.R as UiR
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QueueScreen(state: PlayerState, player: PlayerConnection, onBack: () -> Unit) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = state.currentIndex.coerceAtLeast(0))
    // Shuffling moves the current song, so the list follows it once the new order arrives.
    var scrollToCurrent by remember { mutableStateOf(false) }
    LaunchedEffect(state.queue) {
        if (scrollToCurrent) {
            list.scrollToItem(state.currentIndex.coerceAtLeast(0))
            scrollToCurrent = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.queue)) },
                navigationIcon = { IconAction(UiR.drawable.ic_arrow_back, UiR.string.back, onBack) },
                actions = {
                    FilterChip(
                        selected = state.shuffle,
                        onClick = {
                            scrollToCurrent = true
                            player.toggleShuffle()
                        },
                        label = { Text(stringResource(R.string.shuffle)) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_shuffle),
                                contentDescription = null,
                                modifier = Modifier.size(FilterChipDefaults.IconSize),
                            )
                        },
                        modifier = Modifier.padding(end = 12.dp),
                    )
                },
            )
        },
    ) { padding ->
        if (state.queue.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.queue_empty))
            }
            return@Scaffold
        }

        // A copy that follows the finger during a drag; the player is told once, on release.
        var shown by remember(state.queue) { mutableStateOf(state.queue) }
        val queue by rememberUpdatedState(state.queue)
        val haptics = LocalHapticFeedback.current
        val reorder = rememberReorderableLazyListState(list) { from, to ->
            shown = shown.toMutableList().apply { add(to.index, removeAt(from.index)) }
        }

        fun drop(uid: Long) {
            val from = queue.indexOfFirst { it.uid == uid }
            val to = shown.indexOfFirst { it.uid == uid }
            if (from >= 0 && to >= 0 && from != to) player.move(from, to)
        }

        LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(padding)) {
            itemsIndexed(shown, key = { _, item -> item.uid }) { index, item ->
                ReorderableItem(reorder, key = item.uid) { dragging ->
                    val elevation by animateDpAsState(if (dragging) 6.dp else 0.dp, label = "elevation")
                    QueueRow(
                        item = item,
                        elevation = elevation,
                        // Holding a row picks it up. It follows the click so that it sees touches first.
                        modifier = Modifier.longPressDraggableHandle(
                            onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                            onDragStopped = { drop(item.uid) },
                        ),
                        current = item.uid == state.current?.uid,
                        onClick = { player.skipTo(index) },
                        onRemove = { player.remove(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    item: QueueItem,
    current: Boolean,
    elevation: Dp,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListItem(
        modifier = Modifier.shadow(elevation).clickable(onClick = onClick).then(modifier),
        colors = ListItemDefaults.colors(
            containerColor = when {
                current -> MaterialTheme.colorScheme.secondaryContainer
                // A lifted row must hide the ones it passes over.
                elevation > 0.dp -> MaterialTheme.colorScheme.surfaceContainerHigh
                else -> MaterialTheme.colorScheme.surface
            },
        ),
        leadingContent = { Artwork(item.artwork, Modifier.size(48.dp)) },
        supportingContent = {
            Text(
                text = item.artist.ifEmpty { stringResource(UiR.string.unknown_artist) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = { IconAction(R.drawable.ic_close, R.string.remove_from_queue, onRemove) },
    ) {
        Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
