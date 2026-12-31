package com.tranchihieu.offlinesing.feature.player

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.tranchihieu.offlinesing.core.playback.PlayerConnection

const val NOW_PLAYING_ROUTE = "now_playing"
const val QUEUE_ROUTE = "queue"

fun NavGraphBuilder.playerGraph(navigation: NavHostController, player: PlayerConnection) {
    composable(NOW_PLAYING_ROUTE) {
        val state by player.state.collectAsStateWithLifecycle()
        NowPlayingScreen(
            state = state,
            player = player,
            onBack = { navigation.popBackStack() },
            onOpenQueue = { navigation.navigate(QUEUE_ROUTE) { launchSingleTop = true } },
        )
    }
    composable(QUEUE_ROUTE) {
        val state by player.state.collectAsStateWithLifecycle()
        QueueScreen(state = state, player = player, onBack = { navigation.popBackStack() })
    }
}
