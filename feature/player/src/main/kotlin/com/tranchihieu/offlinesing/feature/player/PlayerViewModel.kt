package com.tranchihieu.offlinesing.feature.player

import androidx.lifecycle.ViewModel
import com.tranchihieu.offlinesing.core.playback.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(val connection: PlayerConnection) : ViewModel()
