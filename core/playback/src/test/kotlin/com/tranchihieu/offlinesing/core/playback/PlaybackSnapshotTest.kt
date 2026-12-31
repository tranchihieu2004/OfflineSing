package com.tranchihieu.offlinesing.core.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSnapshotTest {

    private val snapshot = PlaybackSnapshot(
        queue = listOf(QueueRef(10, 1), QueueRef(11, 2), QueueRef(12, 3)),
        index = 1,
        positionMs = 5_000,
    )

    @Test
    fun queueSurvivesEncoding() {
        assertEquals(snapshot.queue, decodeQueue(encodeQueue(snapshot.queue)))
        assertEquals(emptyList<QueueRef>(), decodeQueue(""))
        assertEquals(listOf(QueueRef(1, 2)), decodeQueue("1:2,broken,3:"))
    }

    @Test
    fun removingAnEarlierSongKeepsTheCurrentOneAndItsPosition() {
        val kept = snapshot.keepOnly(setOf(2, 3))

        assertEquals(0, kept.index)
        assertEquals(5_000, kept.positionMs)
    }

    @Test
    fun removingTheCurrentSongContinuesWithTheNextFromItsStart() {
        val kept = snapshot.keepOnly(setOf(1, 3))

        assertEquals(QueueRef(12, 3), kept.queue[kept.index])
        assertEquals(0, kept.positionMs)
    }

    @Test
    fun removingTheLastAndCurrentSongStaysInRange() {
        val kept = snapshot.copy(index = 2).keepOnly(setOf(1))

        assertEquals(0, kept.index)
        assertEquals(0, kept.positionMs)
    }

    @Test
    fun nothingLeftGivesAnEmptyQueue() {
        val kept = snapshot.keepOnly(emptySet())

        assertEquals(emptyList<QueueRef>(), kept.queue)
        assertEquals(0, kept.index)
    }
}
