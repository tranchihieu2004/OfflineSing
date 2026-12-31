package com.tranchihieu.offlinesing.core.playback

import kotlin.random.Random

/*
 * Shuffling reorders the queue itself, so what the queue screen shows is what plays next.
 * The order from before is kept as a list of entry ids, to be restored when shuffle is turned off.
 */

/** The entry at [first] stays in front, all others follow in random order. */
internal fun <T> shuffledFrom(entries: List<T>, first: Int, random: Random): List<T> {
    if (first !in entries.indices) return entries.shuffled(random)
    val rest = entries.filterIndexed { index, _ -> index != first }
    return listOf(entries[first]) + rest.shuffled(random)
}

/** Sorts [queue] back into [originalOrder]. Ids that are not in it keep their order at the end. */
internal fun unshuffled(queue: List<Long>, originalOrder: List<Long>): List<Long> {
    val position = originalOrder.withIndex().associate { (index, id) -> id to index }
    return queue.sortedBy { position[it] ?: Int.MAX_VALUE }
}

/** [originalOrder] with [id] placed right after [anchor], or at the end if [anchor] is unknown. */
internal fun insertedAfter(originalOrder: List<Long>, anchor: Long?, id: Long): List<Long> {
    val index = originalOrder.indexOf(anchor)
    if (index < 0) return originalOrder + id
    return originalOrder.subList(0, index + 1) + id + originalOrder.subList(index + 1, originalOrder.size)
}

/** Positions of queued songs that are no longer in [library], last first so they can be removed in turn. */
internal fun positionsToDrop(queuedSongIds: List<Long>, library: Set<Long>): List<Int> =
    queuedSongIds.indices.filter { queuedSongIds[it] !in library }.reversed()
