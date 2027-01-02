package com.tranchihieu.offlinesing.core.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class RankCandidatesTest {
    private fun candidate(id: Long, duration: Double, synced: String?, plain: String?) =
        LyricsCandidate(id, "t", "a", null, duration, synced, plain)

    @Test
    fun syncedLyricsComeFirstThenTheClosestLength() {
        val ranked = rankCandidates(
            listOf(
                candidate(1, 200.0, null, "plain far"),
                candidate(2, 240.0, "[00:01.00]x", null),
                candidate(3, 181.0, "[00:01.00]y", null),
                candidate(4, 182.0, null, "plain near"),
            ),
            durationSec = 180.0,
        )
        assertEquals(listOf(3L, 2L, 4L, 1L), ranked.map { it.id })
    }

    @Test
    fun emptyAndDuplicateResultsAreDropped() {
        val ranked = rankCandidates(
            listOf(
                candidate(1, 180.0, "", " "),
                candidate(2, 180.0, "[00:01.00]x", null),
                candidate(2, 180.0, "[00:01.00]x", null),
            ),
            durationSec = null,
        )
        assertEquals(listOf(2L), ranked.map { it.id })
    }
}
