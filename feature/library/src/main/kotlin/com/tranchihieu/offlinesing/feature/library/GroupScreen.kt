package com.tranchihieu.offlinesing.feature.library

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.tranchihieu.offlinesing.core.data.library.SongGroup
import com.tranchihieu.offlinesing.core.data.model.Playlist
import com.tranchihieu.offlinesing.core.data.model.Song
import com.tranchihieu.offlinesing.core.ui.R as UiR

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackTopBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(UiR.drawable.ic_arrow_back),
                    contentDescription = stringResource(UiR.string.back),
                )
            }
        },
    )
}

/** Songs of one album, artist, genre or folder. [group] is null if it no longer exists. */
@Composable
internal fun GroupScreen(
    group: SongGroup?,
    type: GroupType,
    actions: SongActions,
    favoriteIds: Set<Long>,
    onFavorite: (Song, Boolean) -> Unit,
    playlists: List<Playlist>,
    onAddToPlaylist: (Long, List<Song>) -> Unit,
    onCreatePlaylist: (String, Song?) -> Unit,
    onBack: () -> Unit,
) {
    // The song waiting for a playlist to be picked, while the picker is open.
    var pendingSong by remember { mutableStateOf<Song?>(null) }
    pendingSong?.let { song ->
        AddToPlaylistDialog(
            playlists = playlists,
            onPick = {
                onAddToPlaylist(it.id, listOf(song))
                pendingSong = null
            },
            onCreate = { name ->
                onCreatePlaylist(name, song)
                pendingSong = null
            },
            onDismiss = { pendingSong = null },
        )
    }

    Scaffold(
        topBar = { BackTopBar(group?.let { groupTitle(it, type) }.orEmpty(), onBack) },
    ) { padding ->
        if (group == null) {
            EmptyMessage(stringResource(R.string.library_empty), Modifier.padding(padding))
        } else {
            SongList(
                songs = group.songs,
                actions = actions,
                favoriteIds = favoriteIds,
                onFavorite = onFavorite,
                modifier = Modifier.padding(padding),
                extraMenu = addToPlaylistMenu { pendingSong = it },
            )
        }
    }
}
