package com.tranchihieu.offlinesing.core.data

import com.tranchihieu.offlinesing.core.data.db.PlaylistDao
import com.tranchihieu.offlinesing.core.data.library.playlistSongs
import com.tranchihieu.offlinesing.core.data.model.Playlist
import com.tranchihieu.offlinesing.core.data.model.PlaylistEntry
import com.tranchihieu.offlinesing.core.data.model.Song
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

@Singleton
class PlaylistRepository @Inject constructor(
    private val dao: PlaylistDao,
) {
    val playlists: Flow<List<Playlist>> = dao.observePlaylists()

    fun entries(playlistId: Long): Flow<List<PlaylistEntry>> = dao.observeEntries(playlistId)

    /** The playlist's songs in order, skipping entries whose song is no longer on the device. */
    fun songs(playlistId: Long, library: Flow<List<Song>>): Flow<List<Song>> =
        combine(entries(playlistId), library) { entries, songs -> entries.playlistSongs(songs) }

    /** Creates an empty playlist and returns its id. The name is trimmed and must not be blank. */
    suspend fun create(name: String, nowMs: Long = System.currentTimeMillis()): Long {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "A playlist needs a name" }
        return dao.insertPlaylist(Playlist(name = trimmed, createdMs = nowMs))
    }

    suspend fun addSongs(playlistId: Long, songIds: List<Long>) {
        dao.append(playlistId, songIds)
    }

    suspend fun removeEntry(entryId: Long) {
        dao.deleteEntry(entryId)
    }

    /** Removes the first occurrence of [songId] from the playlist. */
    suspend fun removeSong(playlistId: Long, songId: Long) {
        dao.firstEntryId(playlistId, songId)?.let { dao.deleteEntry(it) }
    }

    suspend fun delete(playlistId: Long) {
        dao.delete(playlistId)
    }
}
