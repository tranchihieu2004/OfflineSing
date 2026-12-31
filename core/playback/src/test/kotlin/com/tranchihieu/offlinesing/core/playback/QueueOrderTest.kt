package com.tranchihieu.offlinesing.core.playback

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class QueueOrderTest {

    private val queue = (1L..20L).toList()

    @Test
    fun shuffleKeepsChosenEntryFirstAndLosesNothing() {
        val shuffled = shuffledFrom(queue, first = 7, random = Random(1))

        assertEquals(queue[7], shuffled.first())
        assertEquals(queue, shuffled.sorted())
    }

    @Test
    fun unshuffleRestoresTheEarlierOrder() {
        val shuffled = shuffledFrom(queue, first = 3, random = Random(1))

        assertEquals(queue, unshuffled(shuffled, originalOrder = queue))
    }

    @Test
    fun unshuffleIgnoresRemovedEntriesAndKeepsUnknownOnesLast() {
        assertEquals(listOf(1L, 3L, 9L, 8L), unshuffled(listOf(9L, 3L, 8L, 1L), listOf(1L, 2L, 3L)))
    }

    @Test
    fun deletedSongsAreDroppedFromTheEndFirst() {
        assertEquals(listOf(3, 1), positionsToDrop(listOf(5L, 6L, 7L, 6L), library = setOf(5L, 7L)))
        assertEquals(emptyList<Int>(), positionsToDrop(listOf(5L), library = setOf(5L)))
    }

    @Test
    fun insertionFollowsTheAnchor() {
        assertEquals(listOf(1L, 2L, 9L, 3L), insertedAfter(listOf(1L, 2L, 3L), anchor = 2L, id = 9L))
        assertEquals(listOf(1L, 2L, 9L), insertedAfter(listOf(1L, 2L), anchor = 5L, id = 9L))
        assertEquals(listOf(9L), insertedAfter(emptyList(), anchor = null, id = 9L))
    }
}
