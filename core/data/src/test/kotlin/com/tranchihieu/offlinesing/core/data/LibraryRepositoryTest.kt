package com.tranchihieu.offlinesing.core.data

import com.tranchihieu.offlinesing.core.data.db.SongDao
import com.tranchihieu.offlinesing.core.data.model.Song
import com.tranchihieu.offlinesing.core.data.settings.LibrarySettings
import com.tranchihieu.offlinesing.core.data.settings.LibrarySettingsStore
import com.tranchihieu.offlinesing.core.data.source.MediaSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeDao : SongDao {
    val rows = MutableStateFlow(emptyList<Song>())
    var writes = 0

    override fun observeAll(): Flow<List<Song>> = rows

    override suspend fun getAll(): List<Song> = rows.value

    override suspend fun getById(id: Long): Song? = rows.value.firstOrNull { it.id == id }

    override suspend fun upsert(songs: List<Song>) {
        writes++
        rows.update { current -> (current.associateBy { it.id } + songs.associateBy { it.id }).values.toList() }
    }

    override suspend fun deleteByIds(ids: List<Long>) {
        rows.update { current -> current.filterNot { it.id in ids } }
    }
}

private class FakeSource : MediaSource {
    var songs: List<Song>? = emptyList()
    val events = MutableSharedFlow<Unit>()

    override suspend fun readSongs(): List<Song>? = songs

    override fun changes(): Flow<Unit> = events
}

private class FakeSettings : LibrarySettingsStore {
    override val settings = MutableStateFlow(LibrarySettings())

    override suspend fun setMinDuration(seconds: Int) {
        settings.update { it.copy(minDurationSec = seconds) }
    }

    override suspend fun setFolderExcluded(folderKey: String, excluded: Boolean) {
        settings.update {
            val folders = if (excluded) it.excludedFolders + folderKey else it.excludedFolders - folderKey
            it.copy(excludedFolders = folders)
        }
    }
}

class LibraryRepositoryTest {
    private val dao = FakeDao()
    private val source = FakeSource()
    private val settings = FakeSettings()
    private val repository = LibraryRepository(source, dao, settings)

    @Test
    fun `sync adds, updates and removes songs`() = runTest {
        source.songs = listOf(song(1), song(2))
        repository.sync()

        source.songs = listOf(song(2, title = "Renamed"), song(3))
        repository.sync()

        assertEquals(setOf(2L, 3L), dao.rows.value.map { it.id }.toSet())
        assertEquals("Renamed", dao.rows.value.first { it.id == 2L }.title)
    }

    @Test
    fun `unreadable library keeps stored songs`() = runTest {
        source.songs = listOf(song(1))
        repository.sync()

        source.songs = null
        val synced = repository.sync()

        assertFalse(synced)
        assertEquals(listOf(1L), dao.rows.value.map { it.id })
    }

    @Test
    fun `unchanged library is not rewritten`() = runTest {
        source.songs = listOf(song(1))
        repository.sync()
        repository.sync()

        assertEquals(1, dao.writes)
    }

    @Test
    fun `songs follow filter changes without a rescan`() = runTest {
        source.songs = listOf(song(1), song(2, durationMs = 10_000))
        assertTrue(repository.sync())
        assertEquals(listOf(1L), repository.songs.first().map { it.id })

        settings.setMinDuration(0)

        assertEquals(listOf(1L, 2L), repository.songs.first().map { it.id })
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `keepInSync rescans after a change on the device`() = runTest {
        source.songs = listOf(song(1))
        var syncs = 0
        val job = launch { repository.keepInSync { syncs++ } }
        advanceUntilIdle()

        source.songs = listOf(song(1), song(2))
        source.events.emit(Unit)
        source.events.emit(Unit)
        advanceUntilIdle()

        assertEquals(2, syncs)
        assertEquals(2, dao.rows.value.size)
        job.cancel()
    }
}
