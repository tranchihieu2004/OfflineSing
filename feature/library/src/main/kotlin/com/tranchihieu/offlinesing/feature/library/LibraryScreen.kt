package com.tranchihieu.offlinesing.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tranchihieu.offlinesing.core.data.library.SongCollection
import com.tranchihieu.offlinesing.core.data.library.SongGroup
import com.tranchihieu.offlinesing.core.data.library.SongSort
import com.tranchihieu.offlinesing.core.data.model.KaraokeJob
import com.tranchihieu.offlinesing.core.data.model.Playlist
import com.tranchihieu.offlinesing.core.data.model.Song
import com.tranchihieu.offlinesing.core.ui.R as UiR
import kotlinx.coroutines.launch

private enum class LibraryTab(val title: Int, val groupType: GroupType?) {
    SONGS(R.string.tab_songs, null),
    KARAOKE(R.string.tab_karaoke, null),
    PLAYLISTS(R.string.tab_playlists, null),
    ALBUMS(R.string.tab_albums, GroupType.ALBUM),
    ARTISTS(R.string.tab_artists, GroupType.ARTIST),
    GENRES(R.string.tab_genres, GroupType.GENRE),
    FOLDERS(R.string.tab_folders, GroupType.FOLDER),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryScreen(
    state: LibraryUiState,
    actions: SongActions,
    savedKaraoke: List<SavedKaraokeItem> = emptyList(),
    reseparatingSongId: Long? = null,
    karaokeJobs: List<KaraokeJob> = emptyList(),
    karaokeActions: KaraokeTabActions? = null,
    onOpenGroup: (GroupType, SongGroup) -> Unit,
    onOpenSettings: () -> Unit,
    onQuery: (String) -> Unit = {},
    onSort: (SongSort) -> Unit = {},
    onCollection: (SongCollection) -> Unit = {},
    onFavorite: (Song, Boolean) -> Unit = { _, _ -> },
    playlists: List<Playlist> = emptyList(),
    onOpenPlaylist: (Playlist) -> Unit = {},
    onCreatePlaylist: (String, Song?) -> Unit = { _, _ -> },
    onAddToPlaylist: (Long, List<Song>) -> Unit = { _, _ -> },
) {
    val pager = rememberPagerState { LibraryTab.entries.size }
    val scope = rememberCoroutineScope()
    var searching by rememberSaveable { mutableStateOf(false) }
    val currentTab = LibraryTab.entries[pager.currentPage]
    val searchable = currentTab != LibraryTab.KARAOKE && currentTab != LibraryTab.PLAYLISTS
    // The karaoke and playlist tabs do not search, so leaving for them closes the search.
    LaunchedEffect(searchable) {
        if (!searchable && searching) {
            searching = false
            onQuery("")
        }
    }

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
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        SearchField(initial = state.query, onChange = onQuery)
                    } else {
                        Text(stringResource(R.string.library_title))
                    }
                },
                navigationIcon = {
                    if (searching) {
                        IconButton(onClick = {
                            searching = false
                            onQuery("")
                        }) {
                            Icon(
                                painter = painterResource(UiR.drawable.ic_arrow_back),
                                contentDescription = stringResource(R.string.search_close),
                            )
                        }
                    }
                },
                actions = {
                    if (searchable && !searching) {
                        IconButton(onClick = { searching = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_search),
                                contentDescription = stringResource(R.string.search_open),
                            )
                        }
                    }
                    if (currentTab == LibraryTab.SONGS && state.collection.sortable) {
                        SortMenu(current = state.sort, onSort = onSort)
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings),
                            contentDescription = stringResource(R.string.settings_title),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryScrollableTabRow(selectedTabIndex = pager.currentPage, edgePadding = 8.dp) {
                LibraryTab.entries.forEach { tab ->
                    Tab(
                        selected = pager.currentPage == tab.ordinal,
                        onClick = { scope.launch { pager.animateScrollToPage(tab.ordinal) } },
                        text = { Text(stringResource(tab.title)) },
                    )
                }
            }
            // The pager stays in place when there is nothing to list, so tabs and swipes keep working.
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                val tab = LibraryTab.entries[page]
                val type = tab.groupType
                when {
                    tab == LibraryTab.KARAOKE -> KaraokeSavedList(
                        items = savedKaraoke,
                        reseparatingSongId = reseparatingSongId,
                        jobs = karaokeJobs,
                        librarySongs = state.content.library,
                        actions = karaokeActions,
                    )

                    // Playlists do not depend on the library scan, so the tab shows even while it runs.
                    tab == LibraryTab.PLAYLISTS -> PlaylistsPage(
                        playlists = playlists,
                        onOpen = onOpenPlaylist,
                        onCreate = { onCreatePlaylist(it, null) },
                    )

                    state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }

                    state.content.library.isEmpty() -> EmptyLibrary(state.allHidden, onOpenSettings)

                    type == null -> SongsPage(state, actions, onCollection, onFavorite) { pendingSong = it }

                    state.content.matched.isEmpty() ->
                        EmptyMessage(stringResource(R.string.search_no_match, state.query))

                    type == GroupType.ALBUM -> AlbumGrid(state.content.albums) { onOpenGroup(type, it) }

                    else -> GroupList(state.content.groups(type), type) { onOpenGroup(type, it) }
                }
            }
        }
    }
}

@Composable
private fun EmptyLibrary(allHidden: Boolean, onOpenSettings: () -> Unit) {
    // Scrollable so that the pager receives swipes over the whole page.
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(if (allHidden) R.string.library_all_hidden else R.string.library_empty),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        if (allHidden) {
            Button(onClick = onOpenSettings) { Text(stringResource(R.string.settings_title)) }
        }
    }
}

@Composable
private fun SearchField(initial: String, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    // The field owns what is typed. The ViewModel's copy arrives later, so binding the
    // field to it lets a stale value overwrite new keystrokes (cursor jumps, lost characters).
    var text by rememberSaveable { mutableStateOf(initial) }
    TextField(
        value = text,
        onValueChange = {
            text = it
            onChange(it)
        },
        singleLine = true,
        placeholder = { Text(stringResource(R.string.search_hint)) },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
}

@Composable
private fun SortMenu(current: SongSort, onSort: (SongSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                painter = painterResource(R.drawable.ic_sort),
                contentDescription = stringResource(R.string.sort_by),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SongSort.entries.forEach { order ->
                DropdownMenuItem(
                    text = { Text(stringResource(order.label)) },
                    leadingIcon = { RadioButton(selected = order == current, onClick = null) },
                    onClick = {
                        open = false
                        onSort(order)
                    },
                )
            }
        }
    }
}

@Composable
private fun SongsPage(
    state: LibraryUiState,
    actions: SongActions,
    onCollection: (SongCollection) -> Unit,
    onFavorite: (Song, Boolean) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        CollectionChips(selected = state.collection, onSelect = onCollection)
        when {
            state.content.songs.isNotEmpty() -> SongList(
                songs = state.content.songs,
                actions = actions,
                favoriteIds = state.favoriteIds,
                onFavorite = onFavorite,
                modifier = Modifier.weight(1f),
                extraMenu = addToPlaylistMenu(onAddToPlaylist),
            )

            state.query.isNotBlank() -> EmptyMessage(
                stringResource(R.string.search_no_match, state.query),
                Modifier.weight(1f),
            )

            else -> EmptyMessage(stringResource(state.collection.emptyText), Modifier.weight(1f))
        }
    }
}

@Composable
private fun CollectionChips(selected: SongCollection, onSelect: (SongCollection) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SongCollection.entries.forEach { collection ->
            FilterChip(
                selected = collection == selected,
                onClick = { onSelect(collection) },
                label = { Text(stringResource(collection.label)) },
            )
        }
    }
}

/** Favourites and the whole library follow the sort. Recent and most played have an order of their own. */
private val SongCollection.sortable: Boolean
    get() = this == SongCollection.ALL || this == SongCollection.FAVORITES

private val SongCollection.label: Int
    get() = when (this) {
        SongCollection.ALL -> R.string.collection_all
        SongCollection.FAVORITES -> R.string.collection_favorites
        SongCollection.RECENT -> R.string.collection_recent
        SongCollection.MOST_PLAYED -> R.string.collection_most_played
    }

private val SongCollection.emptyText: Int
    get() = when (this) {
        SongCollection.ALL -> R.string.library_empty
        SongCollection.FAVORITES -> R.string.collection_favorites_empty
        SongCollection.RECENT -> R.string.collection_recent_empty
        SongCollection.MOST_PLAYED -> R.string.collection_most_played_empty
    }

private val SongSort.label: Int
    get() = when (this) {
        SongSort.TITLE -> R.string.sort_title
        SongSort.ARTIST -> R.string.sort_artist
        SongSort.ALBUM -> R.string.sort_album
        SongSort.DATE_ADDED -> R.string.sort_added
    }
