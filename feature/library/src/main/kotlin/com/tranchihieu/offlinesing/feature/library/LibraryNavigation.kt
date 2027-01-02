package com.tranchihieu.offlinesing.feature.library

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.tranchihieu.offlinesing.core.data.model.KaraokeJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

const val LIBRARY_ROUTE = "library"
private const val ROUTE_SETTINGS = "settings"
private const val ARG_TYPE = "type"
private const val ARG_KEY = "key"
private const val ROUTE_GROUP = "group/{$ARG_TYPE}/{$ARG_KEY}"
private const val ARG_ID = "id"
private const val ROUTE_PLAYLIST = "playlist/{$ARG_ID}"

fun NavGraphBuilder.libraryGraph(
    navigation: NavHostController,
    viewModel: LibraryViewModel,
    actions: SongActions,
    savedKaraoke: List<SavedKaraokeItem> = emptyList(),
    reseparatingSongId: Long? = null,
    // A flow, not a value: the graph is built once, so the screen must read the latest jobs itself.
    karaokeJobs: StateFlow<List<KaraokeJob>> = MutableStateFlow(emptyList()),
    karaokeActions: KaraokeTabActions? = null,
) {
    composable(LIBRARY_ROUTE) {
        val library by viewModel.library.collectAsStateWithLifecycle()
        val jobs by karaokeJobs.collectAsStateWithLifecycle()
        val playlists by viewModel.playlists.collectAsStateWithLifecycle()
        LibraryScreen(
            state = library,
            actions = actions,
            savedKaraoke = savedKaraoke,
            reseparatingSongId = reseparatingSongId,
            karaokeJobs = jobs,
            karaokeActions = karaokeActions,
            onOpenGroup = { type, group ->
                // Folder keys contain slashes, so they are encoded into one path segment.
                navigation.navigate("group/${type.name}/${Uri.encode(group.key)}") {
                    launchSingleTop = true
                }
            },
            onOpenSettings = { navigation.navigate(ROUTE_SETTINGS) { launchSingleTop = true } },
            onQuery = viewModel::setQuery,
            onSort = viewModel::setSort,
            onCollection = viewModel::setCollection,
            onFavorite = viewModel::setFavorite,
            playlists = playlists,
            onOpenPlaylist = { playlist ->
                navigation.navigate("playlist/${playlist.id}") { launchSingleTop = true }
            },
            onCreatePlaylist = viewModel::createPlaylist,
            onAddToPlaylist = viewModel::addToPlaylist,
        )
    }
    composable(ROUTE_GROUP) { entry ->
        val library by viewModel.library.collectAsStateWithLifecycle()
        val type = GroupType.valueOf(entry.arguments?.getString(ARG_TYPE).orEmpty())
        val key = entry.arguments?.getString(ARG_KEY).orEmpty()
        val playlists by viewModel.playlists.collectAsStateWithLifecycle()
        GroupScreen(
            group = library.content.groups(type).firstOrNull { it.key == key },
            type = type,
            actions = actions,
            favoriteIds = library.favoriteIds,
            onFavorite = viewModel::setFavorite,
            playlists = playlists,
            onAddToPlaylist = viewModel::addToPlaylist,
            onCreatePlaylist = viewModel::createPlaylist,
            onBack = { navigation.popBackStack() },
        )
    }
    composable(ROUTE_PLAYLIST) { entry ->
        val playlistId = entry.arguments?.getString(ARG_ID)?.toLongOrNull() ?: 0L
        val library by viewModel.library.collectAsStateWithLifecycle()
        val playlists by viewModel.playlists.collectAsStateWithLifecycle()
        val songs by remember(playlistId) { viewModel.playlistSongs(playlistId) }
            .collectAsStateWithLifecycle(initialValue = emptyList())
        PlaylistScreen(
            playlist = playlists.firstOrNull { it.id == playlistId },
            songs = songs,
            actions = actions,
            favoriteIds = library.favoriteIds,
            onFavorite = viewModel::setFavorite,
            onRemove = { song -> viewModel.removeFromPlaylist(playlistId, song) },
            onDelete = {
                viewModel.deletePlaylist(playlistId)
                navigation.popBackStack()
            },
            onBack = { navigation.popBackStack() },
        )
    }
    composable(ROUTE_SETTINGS) {
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        SettingsScreen(
            state = settings,
            onThemeMode = viewModel::setThemeMode,
            onMinDuration = viewModel::setMinDuration,
            onFolderExcluded = viewModel::setFolderExcluded,
            onRescan = viewModel::rescan,
            onKaraokeModel = viewModel::setKaraokeModel,
            onProcessor = viewModel::setProcessor,
            onPrepareAhead = viewModel::setPrepareAhead,
            onWaitForVoice = viewModel::setWaitForVoice,
            onBack = { navigation.popBackStack() },
        )
    }
}
