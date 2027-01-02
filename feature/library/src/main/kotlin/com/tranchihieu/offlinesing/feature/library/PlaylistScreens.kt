package com.tranchihieu.offlinesing.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tranchihieu.offlinesing.core.data.model.Playlist
import com.tranchihieu.offlinesing.core.data.model.Song
import com.tranchihieu.offlinesing.core.ui.LocalBottomBarInset
import com.tranchihieu.offlinesing.core.ui.R as UiR

/** Asks for a name. Confirm is only enabled once the name has text. */
@Composable
internal fun NameDialog(title: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.playlists_name_hint)) },
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.playlists_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) }
        },
    )
}

/** Lists the playlists to add [song] to, or makes a new one holding it. */
@Composable
internal fun AddToPlaylistDialog(
    playlists: List<Playlist>,
    onPick: (Playlist) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var naming by remember { mutableStateOf(false) }
    if (naming) {
        NameDialog(
            title = stringResource(R.string.playlists_new),
            onConfirm = onCreate,
            onDismiss = onDismiss,
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.song_add_to_playlist)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    item {
                        ListItem(
                            leadingContent = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                            modifier = Modifier.clickable { naming = true },
                        ) { Text(stringResource(R.string.playlists_new)) }
                    }
                    items(playlists, key = { it.id }) { playlist ->
                        ListItem(
                            modifier = Modifier.clickable { onPick(playlist) },
                        ) { Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) }
            },
        )
    }
}

/** The menu item that opens the picker for a song. */
internal fun addToPlaylistMenu(onAdd: (Song) -> Unit): @Composable (Song, () -> Unit) -> Unit =
    { song, close ->
        DropdownMenuItem(
            text = { Text(stringResource(R.string.song_add_to_playlist)) },
            onClick = {
                close()
                onAdd(song)
            },
        )
    }

/** The playlists tab: a row to make a playlist, then one row per playlist. */
@Composable
internal fun PlaylistsPage(
    playlists: List<Playlist>,
    onOpen: (Playlist) -> Unit,
    onCreate: (String) -> Unit,
) {
    var naming by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomBarInset.current)) {
        item {
            ListItem(
                leadingContent = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                modifier = Modifier.clickable { naming = true },
            ) { Text(stringResource(R.string.playlists_new)) }
        }
        if (playlists.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.playlists_empty),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        items(playlists, key = { it.id }) { playlist ->
            ListItem(
                modifier = Modifier.clickable { onOpen(playlist) },
            ) { Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
    if (naming) {
        NameDialog(
            title = stringResource(R.string.playlists_new),
            onConfirm = {
                onCreate(it)
                naming = false
            },
            onDismiss = { naming = false },
        )
    }
}

/**
 * One playlist: its songs in order. [playlist] is null once it has been deleted. Removing a song
 * takes out its first entry only.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistScreen(
    playlist: Playlist?,
    songs: List<Song>,
    actions: SongActions,
    favoriteIds: Set<Long>,
    onFavorite: (Song, Boolean) -> Unit,
    onRemove: (Song) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(playlist?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(UiR.drawable.ic_arrow_back),
                            contentDescription = stringResource(UiR.string.back),
                        )
                    }
                },
                actions = {
                    if (songs.isNotEmpty()) {
                        IconButton(onClick = { actions.play(songs, 0, null) }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_play),
                                contentDescription = stringResource(R.string.playlist_play),
                            )
                        }
                    }
                    if (playlist != null) {
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = stringResource(R.string.playlist_delete),
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        when {
            playlist == null -> EmptyMessage(stringResource(R.string.playlists_gone), Modifier.padding(padding))
            songs.isEmpty() -> EmptyMessage(stringResource(R.string.playlist_empty_songs), Modifier.padding(padding))
            else -> SongList(
                songs = songs,
                actions = actions,
                favoriteIds = favoriteIds,
                onFavorite = onFavorite,
                modifier = Modifier.padding(padding),
                extraMenu = { song, close ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.playlist_remove_song)) },
                        onClick = {
                            close()
                            onRemove(song)
                        },
                    )
                },
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(stringResource(R.string.playlist_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text(stringResource(R.string.playlist_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.dialog_cancel)) }
            },
        )
    }
}
