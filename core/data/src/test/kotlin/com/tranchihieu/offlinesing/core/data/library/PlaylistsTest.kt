package com.tranchihieu.offlinesing.core.data.library

import com.tranchihieu.offlinesing.core.data.model.PlaylistEntry
import com.tranchihieu.offlinesing.core.data.song
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistsTest {

    private val library = listOf(song(1), song(2), song(3))

    @Test
    fun entriesFollowTheirPositionNotTheOrderTheyWereRead() {
        val entries = listOf(
            PlaylistEntry(id = 1, playlistId = 9, songId = 3, position = 2),
            PlaylistEntry(id = 2, playlistId = 9, songId = 1, position = 0),
            PlaylistEntry(id = 3, playlistId = 9, songId = 2, position = 1),
        )
        assertEquals(listOf(1L, 2L, 3L), entries.playlistSongs(library).map { it.id })
    }

    @Test
    fun aSongMayAppearMoreThanOnce() {
        val entries = listOf(
            PlaylistEntry(id = 1, playlistId = 9, songId = 2, position = 0),
            PlaylistEntry(id = 2, playlistId = 9, songId = 2, position = 1),
        )
        assertEquals(listOf(2L, 2L), entries.playlistSongs(library).map { it.id })
    }

    @Test
    fun entriesWhoseSongIsGoneAreSkipped() {
        val entries = listOf(
            PlaylistEntry(id = 1, playlistId = 9, songId = 7, position = 0),
            PlaylistEntry(id = 2, playlistId = 9, songId = 3, position = 1),
        )
        assertEquals(listOf(3L), entries.playlistSongs(library).map { it.id })
    }

    @Test
    fun emptyPlaylistGivesNoSongs() {
        assertEquals(emptyList<Long>(), emptyList<PlaylistEntry>().playlistSongs(library).map { it.id })
    }
}
