package com.tranchihieu.offlinesing.core.data

import com.tranchihieu.offlinesing.core.data.library.albumsOf
import com.tranchihieu.offlinesing.core.data.library.foldersOf
import com.tranchihieu.offlinesing.core.data.library.sortedByTitle
import com.tranchihieu.offlinesing.core.data.library.visibleWith
import com.tranchihieu.offlinesing.core.data.settings.LibrarySettings
import com.tranchihieu.offlinesing.core.data.source.cleanFolder
import com.tranchihieu.offlinesing.core.data.source.cleanTag
import com.tranchihieu.offlinesing.core.data.source.discOf
import com.tranchihieu.offlinesing.core.data.source.trackOf
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryViewsTest {
    @Test
    fun `titles sort in Vietnamese order ignoring case`() {
        val songs = listOf("Em", "đêm", "Anh", "Dòng", "ân").mapIndexed { i, title ->
            song(i.toLong(), title = title)
        }

        assertEquals(listOf("Anh", "ân", "Dòng", "đêm", "Em"), songs.sortedByTitle().map { it.title })
    }

    @Test
    fun `excluding a folder hides only the songs directly in it`() {
        val songs = listOf(
            song(1, folder = "Download"),
            song(2, folder = "Download/Zalo"),
            song(3, folder = "Downloads"),
            song(4, folder = "Download", volume = "1234-abcd"),
        )
        val settings = LibrarySettings(excludedFolders = setOf("external_primary:Download"))

        assertEquals(listOf(2L, 3L, 4L), songs.visibleWith(settings).map { it.id })
    }

    @Test
    fun `excluding the storage root keeps other folders`() {
        val songs = listOf(song(1, folder = ""), song(2, folder = "Music"))
        val settings = LibrarySettings(excludedFolders = setOf("external_primary:"))

        assertEquals(listOf(2L), songs.visibleWith(settings).map { it.id })
    }

    @Test
    fun `short files are hidden`() {
        val songs = listOf(song(1, durationMs = 29_999), song(2, durationMs = 30_000))

        assertEquals(listOf(2L), songs.visibleWith(LibrarySettings()).map { it.id })
    }

    @Test
    fun `album songs follow disc then track number`() {
        val songs = listOf(
            song(1, discNumber = 2, trackNumber = 1),
            song(2, discNumber = 1, trackNumber = 2),
            song(3, discNumber = 1, trackNumber = 1),
        )

        assertEquals(listOf(3L, 2L, 1L), albumsOf(songs).single().songs.map { it.id })
    }

    @Test
    fun `album artist wins and mixed artists give no subtitle`() {
        val compilation = listOf(song(1, artist = "A"), song(2, artist = "B"))
        val tagged = listOf(song(3, artist = "A", albumArtist = "Various", albumId = 2))

        val albums = albumsOf(compilation + tagged).associateBy { it.key }

        assertEquals("", albums.getValue("1").subtitle)
        assertEquals("Various", albums.getValue("2").subtitle)
    }

    @Test
    fun `folders with the same name on different paths stay separate`() {
        val folders = foldersOf(listOf(song(1, folder = "Music/Rock"), song(2, folder = "Download/Rock")))

        assertEquals(listOf("Rock", "Rock"), folders.map { it.name })
        assertEquals(2, folders.map { it.key }.distinct().size)
    }

    @Test
    fun `raw MediaStore values are normalised`() {
        assertEquals(2, discOf(2007))
        assertEquals(7, trackOf(2007))
        assertEquals("", cleanTag("<unknown>"))
        assertEquals("", cleanTag(null))
        assertEquals("Music/Rock", cleanFolder("Music/Rock/"))
    }
}
