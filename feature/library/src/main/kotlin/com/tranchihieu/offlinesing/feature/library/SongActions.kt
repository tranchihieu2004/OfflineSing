package com.tranchihieu.offlinesing.feature.library

import androidx.compose.ui.geometry.Rect
import com.tranchihieu.offlinesing.core.data.model.Song

/** What the library can ask the player to do. */
class SongActions(
    /** [from] is where on the screen the choice was made. */
    val play: (songs: List<Song>, startIndex: Int, from: Rect?) -> Unit,
    val playNext: (Song) -> Unit,
    val addToQueue: (Song) -> Unit,
)
