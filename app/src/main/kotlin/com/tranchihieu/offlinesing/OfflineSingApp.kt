package com.tranchihieu.offlinesing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.tranchihieu.offlinesing.feature.library.LIBRARY_ROUTE
import com.tranchihieu.offlinesing.feature.library.LibraryViewModel
import com.tranchihieu.offlinesing.feature.library.PermissionGate
import com.tranchihieu.offlinesing.feature.library.SongActions
import com.tranchihieu.offlinesing.feature.library.libraryGraph
import com.tranchihieu.offlinesing.feature.player.MiniPlayer
import com.tranchihieu.offlinesing.feature.player.NOW_PLAYING_ROUTE
import com.tranchihieu.offlinesing.feature.player.PlayerViewModel
import com.tranchihieu.offlinesing.feature.player.QUEUE_ROUTE
import com.tranchihieu.offlinesing.feature.player.playerGraph

@Composable
fun OfflineSingApp() {
    PermissionGate {
        val library: LibraryViewModel = hiltViewModel()
        val player = hiltViewModel<PlayerViewModel>().connection
        LaunchedEffect(library) { library.startSync() }
        // Connected only while visible, so that the service can stop when nothing is playing.
        LifecycleStartEffect(player) {
            player.connect()
            onStopOrDispose { player.release() }
        }

        val navigation = rememberNavController()
        val playback by player.state.collectAsStateWithLifecycle()
        val destination by navigation.currentBackStackEntryAsState()
        val route = destination?.destination?.route
        val showMiniPlayer =
            playback.current != null && route != NOW_PLAYING_ROUTE && route != QUEUE_ROUTE
        val actions = remember(player) {
            SongActions(play = player::play, playNext = player::playNext, addToQueue = player::addToQueue)
        }

        Surface {
            Column(Modifier.fillMaxSize()) {
                NavHost(
                    navController = navigation,
                    startDestination = LIBRARY_ROUTE,
                    // The mini player covers the navigation bar area, so screens above must not pad for it.
                    modifier = Modifier.weight(1f).then(
                        if (showMiniPlayer) {
                            Modifier.consumeWindowInsets(WindowInsets.navigationBars)
                        } else {
                            Modifier
                        },
                    ),
                ) {
                    libraryGraph(navigation, library, actions)
                    playerGraph(navigation, player)
                }
                if (showMiniPlayer) {
                    MiniPlayer(player, playback) {
                        navigation.navigate(NOW_PLAYING_ROUTE) { launchSingleTop = true }
                    }
                }
            }
        }
    }
}
