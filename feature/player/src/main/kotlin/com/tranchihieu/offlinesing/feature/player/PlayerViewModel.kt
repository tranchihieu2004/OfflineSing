package com.tranchihieu.offlinesing.feature.player

import androidx.lifecycle.ViewModel
import com.tranchihieu.offlinesing.core.playback.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(val connection: PlayerConnection) : ViewModel() {
    // Lives on when the activity is recreated, unlike anything the activity itself holds.
    private val hold = ScreenHold(connection::connect, connection::release)

    fun onShown() = hold.shown()

    /** @param recreating the activity is about to be replaced by a new one of the same screen */
    fun onHidden(recreating: Boolean) = hold.hidden(recreating)

    override fun onCleared() = hold.drop()
}
