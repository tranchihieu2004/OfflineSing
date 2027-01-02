package com.tranchihieu.offlinesing.core.data.library

import com.tranchihieu.offlinesing.core.data.model.PlaylistEntry
import com.tranchihieu.offlinesing.core.data.model.Song

/**
 * The songs of a playlist in its order. An entry whose song is not in [library] is dropped, so a
 * file deleted from the device leaves the list without an error.
 */
fun List<PlaylistEntry>.playlistSongs(library: List<Song>): List<Song> {
    val byId = library.associateBy { it.id }
    return sortedWith(compareBy<PlaylistEntry> { it.position }.thenBy { it.id })
        .mapNotNull { byId[it.songId] }
}
