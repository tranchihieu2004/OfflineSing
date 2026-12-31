package com.tranchihieu.offlinesing.feature.library

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

private const val ROUTE_LIBRARY = "library"
private const val ROUTE_SETTINGS = "settings"
private const val ARG_TYPE = "type"
private const val ARG_KEY = "key"
private const val ROUTE_GROUP = "group/{$ARG_TYPE}/{$ARG_KEY}"

@Composable
fun LibraryApp() {
    PermissionGate {
        val viewModel: LibraryViewModel = hiltViewModel()
        LaunchedEffect(viewModel) { viewModel.startSync() }

        val navigation = rememberNavController()
        val library by viewModel.library.collectAsStateWithLifecycle()

        NavHost(navigation, startDestination = ROUTE_LIBRARY) {
            composable(ROUTE_LIBRARY) {
                LibraryScreen(
                    state = library,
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
                val type = GroupType.valueOf(entry.arguments?.getString(ARG_TYPE).orEmpty())
                val key = entry.arguments?.getString(ARG_KEY).orEmpty()
                GroupScreen(
                    group = library.content.groups(type).firstOrNull { it.key == key },
                    type = type,
                    onBack = { navigation.popBackStack() },
                )
            }
            composable(ROUTE_SETTINGS) {
                val settings by viewModel.settings.collectAsStateWithLifecycle()
                SettingsScreen(
                    state = settings,
                    onMinDuration = viewModel::setMinDuration,
                    onFolderExcluded = viewModel::setFolderExcluded,
                    onRescan = viewModel::rescan,
                    onBack = { navigation.popBackStack() },
                )
            }
        }
    }
}
