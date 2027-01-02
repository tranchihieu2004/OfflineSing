package com.tranchihieu.offlinesing.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tranchihieu.offlinesing.core.data.model.Song
import com.tranchihieu.offlinesing.core.ui.Artwork
import com.tranchihieu.offlinesing.core.ui.LocalBottomBarInset
import com.tranchihieu.offlinesing.core.ui.artwork
import com.tranchihieu.offlinesing.core.ui.formatDuration
import com.tranchihieu.offlinesing.core.ui.R as UiR

/**
 * Tapping a song plays this list from that song on. [favoriteIds] marks the favourites, and
 * [onFavorite] is called with the new state when the menu changes one. [extraMenu] adds items to
 * the menu of each song; the item calls its second argument to close the menu.
 */
@Composable
internal fun SongList(
    songs: List<Song>,
    actions: SongActions,
    favoriteIds: Set<Long>,
    onFavorite: (Song, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    extraMenu: (@Composable (Song, () -> Unit) -> Unit)? = null,
) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomBarInset.current)) {
        itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
            // Kept so that the player can grow out of the row that was tapped.
            val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
            SongRow(
                song = song,
                actions = actions,
                favorite = song.id in favoriteIds,
                onFavorite = onFavorite,
                extraMenu = extraMenu,
                modifier = Modifier.onGloballyPositioned { place[0] = it }
                    .clickable { actions.play(songs, index, place[0]?.boundsInRoot()) },
            )
        }
    }
}

@Composable
private fun SongRow(
    song: Song,
    actions: SongActions,
    favorite: Boolean,
    onFavorite: (Song, Boolean) -> Unit,
    extraMenu: (@Composable (Song, () -> Unit) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val artist = song.artist.ifEmpty { stringResource(UiR.string.unknown_artist) }
    ListItem(
        modifier = modifier,
        leadingContent = { Artwork(song.artwork, Modifier.size(48.dp)) },
        supportingContent = { Text(artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatDuration(song.durationMs))
                SongMenu(song, actions, favorite, onFavorite, extraMenu)
            }
        },
    ) {
        Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SongMenu(
    song: Song,
    actions: SongActions,
    favorite: Boolean,
    onFavorite: (Song, Boolean) -> Unit,
    extraMenu: (@Composable (Song, () -> Unit) -> Unit)?,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                painter = painterResource(R.drawable.ic_more_vert),
                contentDescription = stringResource(R.string.more_options),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.play_next)) },
                onClick = {
                    open = false
                    actions.playNext(song)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.add_to_queue)) },
                onClick = {
                    open = false
                    actions.addToQueue(song)
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (favorite) R.string.favorite_remove else R.string.favorite_add,
                        ),
                    )
                },
                onClick = {
                    open = false
                    onFavorite(song, !favorite)
                },
            )
            extraMenu?.invoke(song) { open = false }
        }
    }
}

@Composable
internal fun EmptyMessage(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, modifier = Modifier.padding(32.dp), style = MaterialTheme.typography.bodyLarge)
    }
}
