package com.tranchihieu.offlinesing.core.data.library

import com.tranchihieu.offlinesing.core.data.model.PlayStat
import com.tranchihieu.offlinesing.core.data.song
import org.junit.Assert.assertEquals
import org.junit.Test

class SongCollectionTest {

    private val songs = listOf(
        song(1, title = "Bài A"),
        song(2, title = "Bài B"),
        song(3, title = "Bài C"),
        song(4, title = "Bài D"),
    )

    private val stats = listOf(
        PlayStat(songId = 1, plays = 2, lastPlayedMs = 100),
        PlayStat(songId = 2, plays = 5, lastPlayedMs = 50),
        PlayStat(songId = 3, plays = 5, lastPlayedMs = 300),
        PlayStat(songId = 9, plays = 7, lastPlayedMs = 999), // not in the library any more
    )

    private fun ids(collection: SongCollection, favorites: Set<Long> = emptySet(), sort: SongSort = SongSort.TITLE) =
        songs.inCollection(collection, favorites, stats, sort).map { it.id }

    @Test
    fun allFollowsTheSortAndKeepsEverySong() {
        assertEquals(listOf(1L, 2L, 3L, 4L), ids(SongCollection.ALL))
        assertEquals(listOf(1L, 2L, 3L, 4L), ids(SongCollection.ALL, sort = SongSort.DATE_ADDED).sorted())
    }

    @Test
    fun favoritesAreOnlyTheMarkedSongs() {
        assertEquals(listOf(2L, 4L), ids(SongCollection.FAVORITES, favorites = setOf(2L, 4L, 77L)))
        assertEquals(emptyList<Long>(), ids(SongCollection.FAVORITES))
    }

    @Test
    fun recentIsLatestFirstAndSkipsSongsNotInTheList() {
        // Song 9 has the latest play but is not in the songs given, so it is left out.
        assertEquals(listOf(3L, 1L, 2L), ids(SongCollection.RECENT))
    }

    @Test
    fun mostPlayedIsByCountThenLatest() {
        // Songs 2 and 3 both have 5 plays; 3 was played later. Song 1 has 2 plays.
        assertEquals(listOf(3L, 2L, 1L), ids(SongCollection.MOST_PLAYED))
    }

    @Test
    fun recentAndMostPlayedIgnoreTheSort() {
        assertEquals(listOf(3L, 1L, 2L), ids(SongCollection.RECENT, sort = SongSort.ARTIST))
        assertEquals(listOf(3L, 2L, 1L), ids(SongCollection.MOST_PLAYED, sort = SongSort.ARTIST))
    }

    @Test
    fun aSongWithNoPlaysIsNotRecent() {
        val unplayed = listOf(PlayStat(songId = 1, plays = 0, lastPlayedMs = 0))
        assertEquals(emptyList<Long>(), songs.inCollection(SongCollection.RECENT, emptySet(), unplayed, SongSort.TITLE).map { it.id })
    }

    @Test
    fun listsAreCappedAtTheLimit() {
        val many = (1L..(COLLECTION_LIMIT + 10).toLong()).map { song(it) }
        val counts = many.map { PlayStat(songId = it.id, plays = 1, lastPlayedMs = it.id) }
        assertEquals(COLLECTION_LIMIT, many.inCollection(SongCollection.RECENT, emptySet(), counts, SongSort.TITLE).size)
        assertEquals(COLLECTION_LIMIT, many.inCollection(SongCollection.MOST_PLAYED, emptySet(), counts, SongSort.TITLE).size)
    }
}
