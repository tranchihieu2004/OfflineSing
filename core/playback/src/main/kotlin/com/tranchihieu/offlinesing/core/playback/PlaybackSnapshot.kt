package com.tranchihieu.offlinesing.core.playback

/** One place in the queue. The same song can be queued twice, so places have their own [uid]. */
internal data class QueueRef(val uid: Long, val songId: Long)

/** Where playback was, enough to continue later. */
internal data class PlaybackSnapshot(
    val queue: List<QueueRef> = emptyList(),
    val index: Int = 0,
    val positionMs: Long = 0,
    val repeatMode: Int = 0,
)

/**
 * Drops songs that are no longer on the device. If the current song is gone,
 * playback continues with the one that followed it, from its beginning.
 */
internal fun PlaybackSnapshot.keepOnly(songIds: Set<Long>): PlaybackSnapshot {
    val kept = queue.filter { it.songId in songIds }
    val current = queue.getOrNull(index)
    val keptBefore = queue.take(index).count { it.songId in songIds }
    val currentSurvived = current != null && current.songId in songIds
    return copy(
        queue = kept,
        index = keptBefore.coerceAtMost((kept.size - 1).coerceAtLeast(0)),
        positionMs = if (currentSurvived) positionMs else 0,
    )
}

internal fun encodeQueue(queue: List<QueueRef>): String =
    queue.joinToString(",") { "${it.uid}:${it.songId}" }

internal fun decodeQueue(text: String): List<QueueRef> = text.split(',').mapNotNull { entry ->
    val uid = entry.substringBefore(':', "").toLongOrNull()
    val songId = entry.substringAfter(':', "").toLongOrNull()
    if (uid == null || songId == null) null else QueueRef(uid, songId)
}
