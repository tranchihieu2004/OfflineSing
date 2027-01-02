package com.tranchihieu.offlinesing

import androidx.activity.compose.LocalActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.tranchihieu.offlinesing.feature.library.KaraokeTabActions
import com.tranchihieu.offlinesing.feature.library.LIBRARY_ROUTE
import com.tranchihieu.offlinesing.feature.library.LibraryViewModel
import com.tranchihieu.offlinesing.feature.library.PermissionGate
import com.tranchihieu.offlinesing.feature.library.SavedKaraokeItem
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

        val libraryState by library.library.collectAsStateWithLifecycle()
        val savedList by player.savedKaraoke.collectAsStateWithLifecycle()
        val reseparatingSongId by player.reseparatingSongId.collectAsStateWithLifecycle()
        val savedItems = remember(savedList, player) {
            savedList.map {
                SavedKaraokeItem(
                    songId = it.songId,
                    title = it.title,
                    artist = it.artist,
                    durationMs = it.durationMs,
                    modelKey = it.modelKey,
                    sizeBytes = it.sizeBytes,
                    savedAtMs = it.savedAtMs,
                    file = player.savedKaraokeFile(it),
                )
            }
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
                val karaokeActions = remember(player, openPlayer, savedList, libraryState.content.library) {
                    KaraokeTabActions(
                        play = { item, from ->
                            val saved = savedList.firstOrNull { it.songId == item.songId } ?: return@KaraokeTabActions
                            player.playSavedKaraoke(saved, libraryState.content.library)
                            openPlayer(from)
                        },
                        reseparate = { item, modelKey ->
                            val saved = savedList.firstOrNull { it.songId == item.songId } ?: return@KaraokeTabActions
                            player.reseparateKaraoke(saved, modelKey)
                        },
                        delete = { item ->
                            player.deleteSavedKaraoke(item.songId)
                        },
                        add = player::addKaraoke,
                        pause = player::pauseKaraoke,
                        resume = player::resumeKaraoke,
                        cancel = player::cancelKaraoke,
                    )
                }
                NavHost(navigation, startDestination = LIBRARY_ROUTE, modifier = modifier) {
                    libraryGraph(
                        navigation = navigation,
                        viewModel = library,
                        actions = actions,
                        savedKaraoke = savedItems,
                        reseparatingSongId = reseparatingSongId,
                        karaokeJobs = player.karaokeJobs,
                        karaokeActions = karaokeActions,
                    )
                }
            }
        }
    }
}
