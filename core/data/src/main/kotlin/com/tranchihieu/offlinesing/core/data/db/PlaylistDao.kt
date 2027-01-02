package com.tranchihieu.offlinesing.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.tranchihieu.offlinesing.core.data.model.Playlist
import com.tranchihieu.offlinesing.core.data.model.PlaylistEntry
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY createdMs DESC")
    fun observePlaylists(): Flow<List<Playlist>>

    @Insert
    suspend fun insertPlaylist(playlist: Playlist): Long

    @Query("SELECT * FROM playlist_entries WHERE playlistId = :playlistId ORDER BY position, id")
    fun observeEntries(playlistId: Long): Flow<List<PlaylistEntry>>

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_entries WHERE playlistId = :playlistId")
    suspend fun lastPosition(playlistId: Long): Int

    @Insert
    suspend fun insertEntries(entries: List<PlaylistEntry>)

    @Query(
        "SELECT id FROM playlist_entries WHERE playlistId = :playlistId AND songId = :songId " +
            "ORDER BY position, id LIMIT 1",
    )
    suspend fun firstEntryId(playlistId: Long, songId: Long): Long?

    @Query("DELETE FROM playlist_entries WHERE id = :entryId")
    suspend fun deleteEntry(entryId: Long)

    @Query("DELETE FROM playlist_entries WHERE playlistId = :playlistId")
    suspend fun deleteEntriesOf(playlistId: Long)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    /** Appends [songIds] after the last entry, in the order given. */
    @Transaction
    suspend fun append(playlistId: Long, songIds: List<Long>) {
        if (songIds.isEmpty()) return
        val start = lastPosition(playlistId) + 1
        insertEntries(
            songIds.mapIndexed { index, songId ->
                PlaylistEntry(playlistId = playlistId, songId = songId, position = start + index)
            },
        )
    }

    @Transaction
    suspend fun delete(playlistId: Long) {
        deleteEntriesOf(playlistId)
        deletePlaylist(playlistId)
    }
}
