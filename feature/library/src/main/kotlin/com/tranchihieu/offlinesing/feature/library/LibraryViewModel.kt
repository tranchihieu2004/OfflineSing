package com.tranchihieu.offlinesing.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tranchihieu.offlinesing.core.data.LibraryRepository
import com.tranchihieu.offlinesing.core.data.library.SongGroup
import com.tranchihieu.offlinesing.core.data.library.albumsOf
import com.tranchihieu.offlinesing.core.data.library.artistsOf
import com.tranchihieu.offlinesing.core.data.library.foldersOf
import com.tranchihieu.offlinesing.core.data.library.genresOf
import com.tranchihieu.offlinesing.core.data.model.Song
import com.tranchihieu.offlinesing.core.data.settings.AppearanceStore
import com.tranchihieu.offlinesing.core.data.settings.KaraokePreferences
import com.tranchihieu.offlinesing.core.data.settings.KaraokeStore
import com.tranchihieu.offlinesing.core.data.settings.LibrarySettings
import com.tranchihieu.offlinesing.core.data.settings.LibrarySettingsStore
import com.tranchihieu.offlinesing.core.data.settings.ThemeMode
import com.tranchihieu.offlinesing.separation.npuSupported
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val STOP_TIMEOUT_MS = 5_000L

enum class GroupType { ALBUM, ARTIST, GENRE, FOLDER }

data class LibraryContent(
    val songs: List<Song> = emptyList(),
    val albums: List<SongGroup> = emptyList(),
    val artists: List<SongGroup> = emptyList(),
    val genres: List<SongGroup> = emptyList(),
    val folders: List<SongGroup> = emptyList(),
) {
    fun groups(type: GroupType): List<SongGroup> = when (type) {
        GroupType.ALBUM -> albums
        GroupType.ARTIST -> artists
        GroupType.GENRE -> genres
        GroupType.FOLDER -> folders
    }
}

data class LibraryUiState(
    val loading: Boolean = true,
    /** The device has music, but the user's filters hide every song. */
    val allHidden: Boolean = false,
    val content: LibraryContent = LibraryContent(),
)

/** A folder that holds music, with whether the user has hidden it. */
data class FolderOption(val key: String, val path: String, val songCount: Int, val excluded: Boolean)

data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val minDurationSec: Int = LibrarySettings.DEFAULT_MIN_DURATION_SEC,
    val folders: List<FolderOption> = emptyList(),
    val karaoke: KaraokePreferences = KaraokePreferences(),
    /** Whether this phone has a neural processor that can run the separation models. */
    val npuAvailable: Boolean = false,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: LibraryRepository,
    private val settingsStore: LibrarySettingsStore,
    private val appearanceStore: AppearanceStore,
    private val karaokeStore: KaraokeStore,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val syncedOnce = MutableStateFlow(false)
    private var syncJob: Job? = null

    val library: StateFlow<LibraryUiState> =
        combine(repository.songs, repository.allSongs, syncedOnce) { songs, allSongs, synced ->
            LibraryUiState(
                // An empty database before the first scan is not yet an empty library.
                loading = allSongs.isEmpty() && !synced,
                allHidden = songs.isEmpty() && allSongs.isNotEmpty(),
                content = LibraryContent(
                    songs = songs,
                    albums = albumsOf(songs),
                    artists = artistsOf(songs),
                    genres = genresOf(songs),
                    folders = foldersOf(songs),
                ),
            )
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LibraryUiState())

    val settings: StateFlow<SettingsUiState> =
        combine(
            repository.allSongs.map(::foldersOf),
            settingsStore.settings,
            appearanceStore.themeMode,
            karaokeStore.karaoke,
        ) { folders, settings, themeMode, karaoke ->
            SettingsUiState(
                themeMode = themeMode,
                karaoke = karaoke,
                npuAvailable = npuSupported(context),
                minDurationSec = settings.minDurationSec,
                folders = folders.map { folder ->
                    FolderOption(
                        key = folder.key,
                        path = folder.subtitle,
                        songCount = folder.songs.size,
                        excluded = folder.key in settings.excludedFolders,
                    )
                }.sortedBy { it.path.lowercase() },
            )
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SettingsUiState())

    /** Call once the audio permission is granted. */
    fun startSync() {
        if (syncJob?.isActive == true) return
        syncJob = viewModelScope.launch {
            repository.keepInSync { syncedOnce.value = true }
        }
    }

    fun rescan() {
        viewModelScope.launch { repository.sync() }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { appearanceStore.setThemeMode(mode) }
    }

    fun setKaraokeModel(model: String) {
        viewModelScope.launch { karaokeStore.setKaraokeModel(model) }
    }

    fun setProcessor(name: String) {
        viewModelScope.launch { karaokeStore.setProcessor(name) }
    }

    fun setPrepareAhead(on: Boolean) {
        viewModelScope.launch { karaokeStore.setPrepareAhead(on) }
    }

    fun setWaitForVoice(on: Boolean) {
        viewModelScope.launch { karaokeStore.setWaitForVoice(on) }
    }

    fun setMinDuration(seconds: Int) {
        viewModelScope.launch { settingsStore.setMinDuration(seconds) }
    }

    fun setFolderExcluded(folderKey: String, excluded: Boolean) {
        viewModelScope.launch { settingsStore.setFolderExcluded(folderKey, excluded) }
    }
}
