package com.tranchihieu.offlinesing.core.data.library

import com.tranchihieu.offlinesing.core.data.model.PlayStat
import com.tranchihieu.offlinesing.core.data.model.Song

/** How many songs the recent and most played lists show. */
const val COLLECTION_LIMIT = 50

/** The songs tab can show the whole library or one of the lists the user builds up. */
enum class SongCollection { ALL, FAVORITES, RECENT, MOST_PLAYED }

/**
 * The songs of [collection], taken from [songs] (already filtered by the search). Favourites and all
 * songs follow [sort]. Recent and most played have an order of their own and ignore it.
 */
fun List<Song>.inCollection(
    collection: SongCollection,
    favorites: Set<Long>,
    stats: List<PlayStat>,
    sort: SongSort,
): List<Song> {
    val byId = associateBy { it.id }
    return when (collection) {
        SongCollection.ALL -> sortedFor(sort)
        SongCollection.FAVORITES -> filter { it.id in favorites }.sortedFor(sort)
        SongCollection.RECENT -> stats
            .filter { it.plays > 0 }
            .sortedByDescending { it.lastPlayedMs }
            .mapNotNull { byId[it.songId] }
            .take(COLLECTION_LIMIT)
        SongCollection.MOST_PLAYED -> stats
            .filter { it.plays > 0 }
            .sortedWith(compareByDescending<PlayStat> { it.plays }.thenByDescending { it.lastPlayedMs })
            .mapNotNull { byId[it.songId] }
            .take(COLLECTION_LIMIT)
    }
}
