package com.tranchihieu.offlinesing.feature.library

import androidx.compose.ui.geometry.Rect
import com.tranchihieu.offlinesing.core.data.model.Song
import java.io.File

/** What the library can ask the player to do. */
class SongActions(
    /** [from] is where on the screen the choice was made. */
    val play: (songs: List<Song>, startIndex: Int, from: Rect?) -> Unit,
    val playNext: (Song) -> Unit,
    val addToQueue: (Song) -> Unit,
)

/** UI representation of a persistently saved 0%-mic karaoke track. */
data class SavedKaraokeItem(
    val songId: Long,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val modelKey: String,
    val sizeBytes: Long,
    val savedAtMs: Long,
    val file: File?,
)

class KaraokeTabActions(
    val play: (SavedKaraokeItem, Rect?) -> Unit,
    val reseparate: (SavedKaraokeItem, String) -> Unit,
    val delete: (SavedKaraokeItem) -> Unit,
    /** Separates a song chosen from the library and lists it in the tab. */
    val add: (Song) -> Unit,
    /** Stops a song being separated; what it made is kept and it can be resumed. */
    val pause: (Long) -> Unit,
    val resume: (Long) -> Unit,
    /** Stops a song being separated and deletes what it made. */
    val cancel: (Long) -> Unit,
)
