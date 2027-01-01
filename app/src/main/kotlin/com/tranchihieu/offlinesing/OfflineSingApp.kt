package com.tranchihieu.offlinesing

import androidx.activity.compose.LocalActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.tranchihieu.offlinesing.feature.library.LIBRARY_ROUTE
import com.tranchihieu.offlinesing.feature.library.LibraryViewModel
import com.tranchihieu.offlinesing.feature.library.PermissionGate
import com.tranchihieu.offlinesing.feature.library.SongActions
import com.tranchihieu.offlinesing.feature.library.libraryGraph
import com.tranchihieu.offlinesing.feature.player.PlayerHost
import com.tranchihieu.offlinesing.feature.player.PlayerViewModel

@Composable
fun OfflineSingApp() {
    PermissionGate {
        val library: LibraryViewModel = hiltViewModel()
        val playerModel = hiltViewModel<PlayerViewModel>()
        val player = playerModel.connection
        val activity = LocalActivity.current
        LaunchedEffect(library) { library.startSync() }
        // Connected only while visible, so that the service can stop when nothing is playing.
        LifecycleStartEffect(playerModel) {
            playerModel.onShown()
            onStopOrDispose { playerModel.onHidden(recreating = activity?.isChangingConfigurations == true) }
        }

        val navigation = rememberNavController()
        Surface {
            PlayerHost(player) { modifier, openPlayer ->
                val actions = remember(player, openPlayer) {
                    SongActions(
                        // Choosing a song shows it straight away.
                        play = { songs, index, from ->
                            player.play(songs, index)
                            openPlayer(from)
                        },
                        playNext = player::playNext,
                        addToQueue = player::addToQueue,
                    )
                }
                NavHost(navigation, startDestination = LIBRARY_ROUTE, modifier = modifier) {
                    libraryGraph(navigation, library, actions)
                }
            }
        }
    }
}
