package com.tranchihieu.offlinesing.core.data

import com.tranchihieu.offlinesing.core.data.db.UserSongDao
import com.tranchihieu.offlinesing.core.data.model.Favorite
import com.tranchihieu.offlinesing.core.data.model.PlayStat
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Favourites and play counts, which the user creates rather than the device. */
@Singleton
class UserSongsRepository @Inject constructor(
    private val dao: UserSongDao,
) {
    val favoriteIds: Flow<Set<Long>> = dao.observeFavoriteIds().map { it.toSet() }

    val stats: Flow<List<PlayStat>> = dao.observeStats()

    suspend fun setFavorite(songId: Long, favorite: Boolean) {
        if (favorite) dao.addFavorite(Favorite(songId)) else dao.removeFavorite(songId)
    }

    /** Counts a song starting to play. */
    suspend fun recordPlay(songId: Long, nowMs: Long = System.currentTimeMillis()) {
        dao.recordPlay(songId, nowMs)
    }
}
