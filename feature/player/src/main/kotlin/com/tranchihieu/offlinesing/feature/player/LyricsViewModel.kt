package com.tranchihieu.offlinesing.feature.player

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tranchihieu.offlinesing.core.data.lyrics.LrclibClient
import com.tranchihieu.offlinesing.core.data.lyrics.LyricLine
import com.tranchihieu.offlinesing.core.data.lyrics.LyricsCandidate
import com.tranchihieu.offlinesing.core.data.lyrics.LyricsStore
import com.tranchihieu.offlinesing.core.data.lyrics.parseLrc
import com.tranchihieu.offlinesing.core.data.lyrics.plainLines
import com.tranchihieu.offlinesing.core.data.lyrics.rankCandidates
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException

/** The song whose lyrics are wanted. */
data class LyricsTrack(
    val key: String,
    val title: String,
    val artist: String,
    val durationSec: Double,
    val audio: Uri?,
)

/** The lyrics of a song: the timed lines when it has time stamps, and the plain lines either way. */
data class Lyrics(val timed: List<LyricLine>, val plain: List<String>) {
    companion object {
        fun of(text: String): Lyrics? {
            val timed = parseLrc(text)
            val plain = plainLines(text)
            return if (timed.isEmpty() && plain.isEmpty()) null else Lyrics(timed, plain)
        }
    }
}

/** What is kept for the song playing. */
sealed interface Held {
    data object Loading : Held
    data object None : Held
    data class Have(val lyrics: Lyrics) : Held
}

/** The online search shown in the sheet. */
sealed interface Search {
    data object Idle : Search
    data object Busy : Search
    data class Found(val results: List<LyricsCandidate>) : Search
    data object Offline : Search
}

/** Finds, downloads and keeps the lyrics of the song playing. */
@HiltViewModel
class LyricsViewModel @Inject constructor(
    private val store: LyricsStore,
    private val client: LrclibClient,
) : ViewModel() {
    private var track: LyricsTrack? = null
    private var searching: Job? = null

    private val mutableHeld = MutableStateFlow<Held>(Held.Loading)
    val held: StateFlow<Held> = mutableHeld.asStateFlow()

    private val mutableSearch = MutableStateFlow<Search>(Search.Idle)
    val search: StateFlow<Search> = mutableSearch.asStateFlow()

    // Short messages for the screen to show, as string resource ids.
    private val mutableNotices = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val notices: SharedFlow<Int> = mutableNotices.asSharedFlow()

    /** Shows the lyrics of [next]; it does nothing when they are already shown. */
    fun open(next: LyricsTrack) {
        if (next.key == track?.key) return
        track = next
        searching?.cancel()
        mutableSearch.value = Search.Idle
        mutableHeld.value = Held.Loading
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { store.read(next.key, next.audio) }
            if (track?.key == next.key) mutableHeld.value = text?.let { Lyrics.of(it) }?.let { Held.Have(it) } ?: Held.None
        }
    }

    /** Looks for the song's lyrics on LRCLIB: the exact match first, then the closest by name and length. */
    fun findOnline() {
        val now = track ?: return
        searchWith { client.find(now.title, now.artist, now.durationSec) }
    }

    /** Looks again with the name and artist the listener typed; the closest length comes first. */
    fun searchAgain(title: String, artist: String) {
        val now = track ?: return
        searchWith { rankCandidates(client.search(title, artist), now.durationSec) }
    }

    private fun searchWith(find: suspend () -> List<LyricsCandidate>) {
        searching?.cancel()
        mutableSearch.value = Search.Busy
        searching = viewModelScope.launch {
            mutableSearch.value = try {
                Search.Found(find())
            } catch (failure: IOException) {
                Search.Offline
            } catch (failure: JSONException) {
                Search.Offline
            }
        }
    }

    /** Keeps the lyrics of a result as the song's, and shows them. */
    fun choose(candidate: LyricsCandidate) {
        val text = candidate.synced?.takeIf { it.isNotBlank() } ?: candidate.plain ?: return
        keep(text)
    }

    /** Keeps the text of a file the listener picked, when it holds lyrics. */
    fun importText(text: String) {
        if (Lyrics.of(text) == null) {
            mutableNotices.tryEmit(R.string.lyrics_not_lyrics)
            return
        }
        keep(text)
    }

    private fun keep(text: String) {
        val now = track ?: return
        val lyrics = Lyrics.of(text) ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.save(now.key, text) }
            if (track?.key == now.key) mutableHeld.value = Held.Have(lyrics)
            mutableSearch.value = Search.Idle
            mutableNotices.tryEmit(R.string.lyrics_saved)
        }
    }
}
