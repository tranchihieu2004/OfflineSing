package com.tranchihieu.offlinesing.core.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A named list of songs the user made. */
@Entity(tableName = "playlists")
data class Playlist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdMs: Long,
)

/**
 * One song in a playlist. A song may appear more than once. [position] orders the entries, and
 * an entry whose song was deleted from the device is skipped when the list is shown.
 */
@Entity(tableName = "playlist_entries")
data class PlaylistEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val songId: Long,
    val position: Int,
)
