package com.tranchihieu.offlinesing.feature.library

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.tranchihieu.offlinesing.core.data.library.SongGroup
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
internal fun GroupScreen(group: SongGroup?, type: GroupType, actions: SongActions, onBack: () -> Unit) {
    Scaffold(
        topBar = { BackTopBar(group?.let { groupTitle(it, type) }.orEmpty(), onBack) },
    ) { padding ->
        if (group == null) {
            EmptyMessage(stringResource(R.string.library_empty), Modifier.padding(padding))
        } else {
            SongList(group.songs, actions, Modifier.padding(padding))
        }
    }
}
