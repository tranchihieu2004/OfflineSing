package com.tranchihieu.offlinesing.core.data.library

import com.tranchihieu.offlinesing.core.data.song
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchTest {

    @Test
    fun foldRemovesToneMarksAndMapsDStroke() {
        assertEquals("tinh yeu", foldForSearch("Tình yêu"))
        assertEquals("dem", foldForSearch("Đêm"))
        assertEquals("duong toi ve", foldForSearch("Đường tôi về"))
    }

    @Test
    fun foldHandlesDecomposedInput() {
        // "e" followed by a combining circumflex and a combining acute, the form some file names use.
        assertEquals("yeu", foldForSearch("ye\u0302\u0301u"))
        assertEquals(listOf(1L), listOf(song(1, title = "ye\u0302\u0301u")).matchingSongs("yeu").map { it.id })
    }

    @Test
    fun matchingIgnoresAccentsAndCase() {
        val songs = listOf(
            song(1, title = "Tình yêu"),
            song(2, title = "Đêm nay"),
            song(3, title = "Anh"),
        )
        assertEquals(listOf(1L), songs.matchingSongs("tinh yeu").map { it.id })
        assertEquals(listOf(2L), songs.matchingSongs("DEM").map { it.id })
        assertEquals(listOf(2L), songs.matchingSongs("đêm").map { it.id })
    }

    @Test
    fun everyWordMustAppearButTheyMayMatchDifferentFields() {
        val songs = listOf(
            song(1, title = "Chuyện lòng", artist = "Sơn Tùng"),
            song(2, title = "Chuyện lòng", artist = "Khác"),
        )
        assertEquals(listOf(1L), songs.matchingSongs("chuyen son").map { it.id })
        assertEquals(listOf(1L, 2L), songs.matchingSongs("chuyen").map { it.id })
        assertEquals(emptyList<Long>(), songs.matchingSongs("chuyen xyz").map { it.id })
    }

    @Test
    fun emptyOrBlankQueryKeepsEverything() {
        val songs = listOf(song(1), song(2))
        assertEquals(songs, songs.matchingSongs(""))
        assertEquals(songs, songs.matchingSongs("   "))
    }

    @Test
    fun albumArtistAndAlbumAreSearched() {
        val songs = listOf(song(1, album = "Hoàng Hôn", albumArtist = "Ban nhạc"))
        assertEquals(listOf(1L), songs.matchingSongs("hoang hon").map { it.id })
        assertEquals(listOf(1L), songs.matchingSongs("ban nhac").map { it.id })
    }
}
