package com.tranchihieu.offlinesing.feature.library

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable

const val LIBRARY_ROUTE = "library"
private const val ROUTE_SETTINGS = "settings"
private const val ARG_TYPE = "type"
private const val ARG_KEY = "key"
private const val ROUTE_GROUP = "group/{$ARG_TYPE}/{$ARG_KEY}"

fun NavGraphBuilder.libraryGraph(
    navigation: NavHostController,
    viewModel: LibraryViewModel,
    actions: SongActions,
    savedKaraoke: List<SavedKaraokeItem> = emptyList(),
    reseparatingSongId: Long? = null,
    karaokeSeparating: Set<Long> = emptySet(),
    karaokeActions: KaraokeTabActions? = null,
) {
    composable(LIBRARY_ROUTE) {
        val library by viewModel.library.collectAsStateWithLifecycle()
        LibraryScreen(
            state = library,
            actions = actions,
            savedKaraoke = savedKaraoke,
            reseparatingSongId = reseparatingSongId,
            karaokeSeparating = karaokeSeparating,
            karaokeActions = karaokeActions,
            onOpenGroup = { type, group ->
                // Folder keys contain slashes, so they are encoded into one path segment.
                navigation.navigate("group/${type.name}/${Uri.encode(group.key)}") {
                    launchSingleTop = true
                }
            },
            onOpenSettings = { navigation.navigate(ROUTE_SETTINGS) { launchSingleTop = true } },
        )
    }
    composable(ROUTE_GROUP) { entry ->
        val library by viewModel.library.collectAsStateWithLifecycle()
        val type = GroupType.valueOf(entry.arguments?.getString(ARG_TYPE).orEmpty())
        val key = entry.arguments?.getString(ARG_KEY).orEmpty()
        GroupScreen(
            group = library.content.groups(type).firstOrNull { it.key == key },
            type = type,
            actions = actions,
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
