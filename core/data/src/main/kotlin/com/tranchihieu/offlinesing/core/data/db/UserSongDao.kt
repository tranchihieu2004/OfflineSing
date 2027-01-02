package com.tranchihieu.offlinesing.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.tranchihieu.offlinesing.core.data.model.Favorite
import com.tranchihieu.offlinesing.core.data.model.PlayStat
import kotlinx.coroutines.flow.Flow

@Dao
interface UserSongDao {
    @Query("SELECT songId FROM favorites")
    fun observeFavoriteIds(): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addFavorite(favorite: Favorite)

    @Query("DELETE FROM favorites WHERE songId = :songId")
    suspend fun removeFavorite(songId: Long)

    @Query("SELECT * FROM play_stats")
    fun observeStats(): Flow<List<PlayStat>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStatIfMissing(stat: PlayStat)

    @Query("UPDATE play_stats SET plays = plays + 1, lastPlayedMs = :nowMs WHERE songId = :songId")
    suspend fun countPlay(songId: Long, nowMs: Long)

    /**
     * Counts one play. SQLite on API 29 has no upsert, so the row is created first and then
     * updated, both in one transaction.
     */
    @Transaction
    suspend fun recordPlay(songId: Long, nowMs: Long) {
        insertStatIfMissing(PlayStat(songId = songId, plays = 0, lastPlayedMs = 0))
        countPlay(songId, nowMs)
    }
}
