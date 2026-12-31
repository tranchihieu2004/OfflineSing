package com.tranchihieu.offlinesing.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tranchihieu.offlinesing.core.data.library.SongGroup
import com.tranchihieu.offlinesing.core.ui.Artwork
import com.tranchihieu.offlinesing.core.ui.LocalBottomBarInset
import com.tranchihieu.offlinesing.core.ui.artwork
import com.tranchihieu.offlinesing.core.ui.R as UiR

@Composable
internal fun groupTitle(group: SongGroup, type: GroupType): String = group.name.ifEmpty {
    stringResource(
        when (type) {
            GroupType.ALBUM -> R.string.unknown_album
            GroupType.ARTIST -> UiR.string.unknown_artist
            GroupType.GENRE -> R.string.unknown_genre
            GroupType.FOLDER -> R.string.root_folder
        },
    )
}

@Composable
private fun songCount(group: SongGroup): String =
    pluralStringResource(R.plurals.song_count, group.songs.size, group.songs.size)

@Composable
internal fun AlbumGrid(albums: List<SongGroup>, onOpen: (SongGroup) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalBottomBarInset.current),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(albums, key = { it.key }) { album ->
            Column(Modifier.clickable { onOpen(album) }) {
                Artwork(
                    art = album.songs.first().artwork,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                )
                Text(
                    text = groupTitle(album, GroupType.ALBUM),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = album.subtitle.ifEmpty { songCount(album) },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun GroupList(groups: List<SongGroup>, type: GroupType, onOpen: (SongGroup) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomBarInset.current)) {
        items(groups, key = { it.key }) { group ->
            val details = if (type == GroupType.FOLDER && group.subtitle.isNotEmpty()) {
                "${songCount(group)} • ${group.subtitle}"
            } else {
                songCount(group)
            }
            ListItem(
                modifier = Modifier.clickable { onOpen(group) },
                leadingContent = { Artwork(group.songs.first().artwork, Modifier.size(48.dp)) },
                supportingContent = { Text(details, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            ) {
                Text(groupTitle(group, type), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
