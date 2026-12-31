package com.tranchihieu.offlinesing.feature.library

import com.tranchihieu.offlinesing.core.data.model.Song

/** What the library can ask the player to do. */
class SongActions(
    val play: (songs: List<Song>, startIndex: Int) -> Unit,
    val playNext: (Song) -> Unit,
    val addToQueue: (Song) -> Unit,
)
