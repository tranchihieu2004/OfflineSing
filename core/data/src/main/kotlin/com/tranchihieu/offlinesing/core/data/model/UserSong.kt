package com.tranchihieu.offlinesing.core.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A song the user marked as a favourite. The song itself lives in the library table. */
@Entity(tableName = "favorites")
data class Favorite(
    @PrimaryKey val songId: Long,
)

/**
 * How often and when a song started playing. One row per song, so the recent and most played lists
 * stay small however long the app is used.
 */
@Entity(tableName = "play_stats")
data class PlayStat(
    @PrimaryKey val songId: Long,
    val plays: Int,
    val lastPlayedMs: Long,
)
