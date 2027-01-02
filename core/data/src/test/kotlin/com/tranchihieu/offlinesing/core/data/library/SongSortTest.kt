package com.tranchihieu.offlinesing.core.data.library

import com.tranchihieu.offlinesing.core.data.song
import org.junit.Assert.assertEquals
import org.junit.Test

class SongSortTest {

    private val songs = listOf(
        song(1, title = "Bài C", artist = "Zed", album = "Một", trackNumber = 1, dateAddedSec = 10),
        song(2, title = "Bài A", artist = "Ánh", album = "Hai", trackNumber = 2, dateAddedSec = 30),
        song(3, title = "Bài B", artist = "Ánh", album = "Hai", trackNumber = 1, dateAddedSec = 20),
        song(4, title = "Bài D", artist = "Bình", album = "Ba", trackNumber = 1, dateAddedSec = 5),
    )

    private fun order(sort: SongSort): List<Long> = songs.sortedFor(sort).map { it.id }

    @Test
    fun titleUsesVietnameseCollation() {
        assertEquals(listOf(2L, 3L, 1L, 4L), order(SongSort.TITLE))
    }

    @Test
    fun artistThenAlbumThenTrack() {
        // Ánh (album Hai, track 1 then 2), then Bình, then Zed. Ánh sorts before Bình in Vietnamese.
        assertEquals(listOf(3L, 2L, 4L, 1L), order(SongSort.ARTIST))
    }

    @Test
    fun albumThenTrack() {
        // Ba, Hai (track 1 then 2), Một.
        assertEquals(listOf(4L, 3L, 2L, 1L), order(SongSort.ALBUM))
    }

    @Test
    fun dateAddedNewestFirst() {
        assertEquals(listOf(2L, 3L, 1L, 4L), order(SongSort.DATE_ADDED))
    }

    @Test
    fun sortingKeepsEverySong() {
        SongSort.entries.forEach { sort ->
            assertEquals(songs.map { it.id }.sorted(), songs.sortedFor(sort).map { it.id }.sorted())
        }
    }
}
