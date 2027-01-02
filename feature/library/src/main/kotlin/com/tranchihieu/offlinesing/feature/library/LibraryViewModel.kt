package com.tranchihieu.offlinesing.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tranchihieu.offlinesing.core.data.LibraryRepository
import com.tranchihieu.offlinesing.core.data.PlaylistRepository
import com.tranchihieu.offlinesing.core.data.UserSongsRepository
import com.tranchihieu.offlinesing.core.data.library.SongCollection
import com.tranchihieu.offlinesing.core.data.library.SongGroup
import com.tranchihieu.offlinesing.core.data.library.SongSort
import com.tranchihieu.offlinesing.core.data.library.albumsOf
import com.tranchihieu.offlinesing.core.data.library.artistsOf
import com.tranchihieu.offlinesing.core.data.library.foldersOf
import com.tranchihieu.offlinesing.core.data.library.genresOf
import com.tranchihieu.offlinesing.core.data.library.inCollection
import com.tranchihieu.offlinesing.core.data.library.matchingSongs
import com.tranchihieu.offlinesing.core.data.model.PlayStat
import com.tranchihieu.offlinesing.core.data.model.Playlist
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
import kotlinx.coroutines.flow.Flow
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
    /** Every song the filters allow, whatever the search says. The karaoke tab picks from these. */
    val library: List<Song> = emptyList(),
    /** The songs that match the search. Albums, artists, genres and folders are built from them. */
    val matched: List<Song> = emptyList(),
    /** What the songs tab shows: the matches, narrowed to the chosen list and sorted. */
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
    /** The search text. The content holds only the songs that match it. */
    val query: String = "",
    val sort: SongSort = SongSort.TITLE,
    val collection: SongCollection = SongCollection.ALL,
    val favoriteIds: Set<Long> = emptySet(),
    val content: LibraryContent = LibraryContent(),
)

private data class Choice(val query: String, val sort: SongSort, val collection: SongCollection)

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
    private val userSongs: UserSongsRepository,
    private val playlistRepository: PlaylistRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    val playlists: StateFlow<List<Playlist>> = playlistRepository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** The songs of one playlist. Collected by the playlist screen while it is shown. */
    fun playlistSongs(playlistId: Long): Flow<List<Song>> =
        playlistRepository.songs(playlistId, repository.allSongs)

    private val syncedOnce = MutableStateFlow(false)
    private val query = MutableStateFlow("")
    private val sort = MutableStateFlow(SongSort.TITLE)
    private val collection = MutableStateFlow(SongCollection.ALL)
    private var syncJob: Job? = null

    private val choice: Flow<Choice> = combine(query, sort, collection) { text, order, list ->
        Choice(text, order, list)
    }

    private val userMarks: Flow<Pair<Set<Long>, List<PlayStat>>> =
        combine(userSongs.favoriteIds, userSongs.stats) { favorites, stats -> favorites to stats }

    val library: StateFlow<LibraryUiState> =
        combine(repository.songs, repository.allSongs, syncedOnce, choice, userMarks) { visible, allSongs, synced, c, marks ->
            val (favorites, stats) = marks
            // Groups are built from the matching songs, so a search narrows albums, artists and genres too.
            val matched = visible.matchingSongs(c.query)
            LibraryUiState(
                // An empty database before the first scan is not yet an empty library.
                loading = allSongs.isEmpty() && !synced,
                allHidden = visible.isEmpty() && allSongs.isNotEmpty(),
                query = c.query,
                sort = c.sort,
                collection = c.collection,
                favoriteIds = favorites,
                content = LibraryContent(
                    library = visible,
                    matched = matched,
                    songs = matched.inCollection(c.collection, favorites, stats, c.sort),
                    albums = albumsOf(matched),
                    artists = artistsOf(matched),
                    genres = genresOf(matched),
                    folders = foldersOf(matched),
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

    fun setQuery(text: String) {
        query.value = text
    }

    fun setSort(order: SongSort) {
        sort.value = order
    }

    fun setCollection(list: SongCollection) {
        collection.value = list
    }

    fun setFavorite(song: Song, favorite: Boolean) {
        viewModelScope.launch { userSongs.setFavorite(song.id, favorite) }
    }

    /** Makes a playlist with a name that is not blank. If [song] is given, it is the first song in it. */
    fun createPlaylist(name: String, song: Song? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = playlistRepository.create(name)
            if (song != null) playlistRepository.addSongs(id, listOf(song.id))
        }
    }

    fun addToPlaylist(playlistId: Long, songs: List<Song>) {
        viewModelScope.launch { playlistRepository.addSongs(playlistId, songs.map { it.id }) }
    }

    fun removeFromPlaylist(playlistId: Long, song: Song) {
        viewModelScope.launch { playlistRepository.removeSong(playlistId, song.id) }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch { playlistRepository.delete(playlistId) }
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
