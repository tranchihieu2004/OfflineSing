package com.tranchihieu.offlinesing.core.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import com.tranchihieu.offlinesing.core.data.model.Favorite
import com.tranchihieu.offlinesing.core.data.model.PlayStat
import com.tranchihieu.offlinesing.core.data.model.Playlist
import com.tranchihieu.offlinesing.core.data.model.PlaylistEntry
import com.tranchihieu.offlinesing.core.data.model.Song
import kotlinx.coroutines.flow.Flow

// SQLite on API 29 accepts at most 999 bound parameters per statement.
private const val MAX_QUERY_ARGS = 900

@Dao
interface SongDao {
    @Query("SELECT * FROM songs")
    fun observeAll(): Flow<List<Song>>

    @Query("SELECT * FROM songs")
    suspend fun getAll(): List<Song>

    @Query("SELECT * FROM songs WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): Song?

    @Upsert
    suspend fun upsert(songs: List<Song>)

    @Query("DELETE FROM songs WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Transaction
    suspend fun applyChanges(upserts: List<Song>, removedIds: List<Long>) {
        removedIds.chunked(MAX_QUERY_ARGS).forEach { deleteByIds(it) }
        upsert(upserts)
    }
}

@Database(entities = [Song::class, Favorite::class, PlayStat::class, Playlist::class, PlaylistEntry::class], version = 3)
abstract class SongDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun userSongDao(): UserSongDao
    abstract fun playlistDao(): PlaylistDao
}
