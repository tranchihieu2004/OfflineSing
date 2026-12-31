package com.tranchihieu.offlinesing.core.data

import com.tranchihieu.offlinesing.core.data.db.SongDao
import com.tranchihieu.offlinesing.core.data.library.diffLibrary
import com.tranchihieu.offlinesing.core.data.library.sortedByTitle
import com.tranchihieu.offlinesing.core.data.library.visibleWith
import com.tranchihieu.offlinesing.core.data.model.Song
import com.tranchihieu.offlinesing.core.data.settings.LibrarySettingsStore
import com.tranchihieu.offlinesing.core.data.source.MediaSource
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// MediaStore reports one change per file, so bursts are collapsed into one rescan.
private const val CHANGE_DEBOUNCE_MS = 500L

@Singleton
class LibraryRepository @Inject constructor(
    private val source: MediaSource,
    private val dao: SongDao,
    settingsStore: LibrarySettingsStore,
) {
    private val syncLock = Mutex()

    /** Every indexed song, including ones hidden by the user's filters. */
    val allSongs: Flow<List<Song>> = dao.observeAll()

    /** Songs that pass the filters, ordered by title. */
    val songs: Flow<List<Song>> = combine(allSongs, settingsStore.settings) { songs, settings ->
        songs.visibleWith(settings).sortedByTitle()
    }

    /** Brings the database in line with the device. Returns false if the device was unreadable. */
    suspend fun sync(): Boolean = syncLock.withLock {
        val found = source.readSongs() ?: return false
        val diff = diffLibrary(dao.getAll(), found)
        if (!diff.isEmpty) dao.applyChanges(diff.upserts, diff.removedIds)
        true
    }

    /** Syncs now and after every change on the device, until cancelled. */
    @OptIn(FlowPreview::class)
    suspend fun keepInSync(onSynced: () -> Unit) {
        source.changes()
            .onStart { emit(Unit) }
            .debounce(CHANGE_DEBOUNCE_MS)
            .conflate()
            .collect {
                sync()
                onSynced()
            }
    }
}
