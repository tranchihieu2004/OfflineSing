package com.tranchihieu.offlinesing.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tranchihieu.offlinesing.core.data.library.SongGroup
import com.tranchihieu.offlinesing.core.data.model.KaraokeJob
import kotlinx.coroutines.launch

private enum class LibraryTab(val title: Int, val groupType: GroupType?) {
    SONGS(R.string.tab_songs, null),
    KARAOKE(R.string.tab_karaoke, null),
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
            // The pager stays in place when there is nothing to list, so tabs and swipes keep working.
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                val tab = LibraryTab.entries[page]
                val type = tab.groupType
                when {
                    tab == LibraryTab.KARAOKE -> KaraokeSavedList(
                        items = savedKaraoke,
                        reseparatingSongId = reseparatingSongId,
                        jobs = karaokeJobs,
                        librarySongs = state.content.songs,
                        actions = karaokeActions,
                    )

                    state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }

                    state.content.songs.isEmpty() -> EmptyLibrary(state.allHidden, onOpenSettings)

                    type == null -> SongList(state.content.songs, actions)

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
