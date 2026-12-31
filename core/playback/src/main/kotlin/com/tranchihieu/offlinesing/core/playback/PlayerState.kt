package com.tranchihieu.offlinesing.core.playback

import android.net.Uri

data class QueueItem(
    val uid: Long,
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val fileUri: Uri?,
    val artVersion: Long,
)

enum class RepeatMode { OFF, ALL, ONE }

data class PlayerState(
    val queue: List<QueueItem> = emptyList(),
    val currentIndex: Int = 0,
    /** Playback was asked for, so the main button should offer to pause. */
    val showPause: Boolean = false,
    /** The position is advancing. */
    val isPlaying: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffle: Boolean = false,
    /** Grows on every jump in position, such as a seek. */
    val seekCount: Int = 0,
) {
    val current: QueueItem? get() = queue.getOrNull(currentIndex)
}
