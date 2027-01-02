package com.tranchihieu.offlinesing.core.data.model

/**
 * A song chosen to be separated for the karaoke tab. [percent] is how much is made, or null while it
 * waits for its turn. A [paused] song keeps what it made and can go on later.
 */
data class KaraokeJob(
    val song: Song,
    val percent: Int?,
    val paused: Boolean,
)
