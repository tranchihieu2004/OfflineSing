package com.tranchihieu.offlinesing.feature.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tranchihieu.offlinesing.core.data.library.SongGroup
import kotlinx.coroutines.launch

private enum class LibraryTab(val title: Int, val groupType: GroupType?) {
    SONGS(R.string.tab_songs, null),
    ALBUMS(R.string.tab_albums, GroupType.ALBUM),
    ARTISTS(R.string.tab_artists, GroupType.ARTIST),
    GENRES(R.string.tab_genres, GroupType.GENRE),
    FOLDERS(R.string.tab_folders, GroupType.FOLDER),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryScreen(
    state: LibraryUiState,
    onOpenGroup: (GroupType, SongGroup) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val pager = rememberPagerState { LibraryTab.entries.size }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.library_title)) },
                actions = {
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
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                state.content.songs.isEmpty() -> EmptyMessage(stringResource(R.string.library_empty))

                else -> HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                    val tab = LibraryTab.entries[page]
                    when (val type = tab.groupType) {
                        null -> LazyColumn(Modifier.fillMaxSize()) {
                            items(state.content.songs, key = { it.id }) { SongRow(it) }
                        }

                        GroupType.ALBUM -> AlbumGrid(state.content.albums) { onOpenGroup(type, it) }

                        else -> GroupList(state.content.groups(type), type) { onOpenGroup(type, it) }
                    }
                }
            }
        }
    }
}
