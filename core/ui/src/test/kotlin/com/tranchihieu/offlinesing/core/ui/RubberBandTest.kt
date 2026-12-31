package com.tranchihieu.offlinesing.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RubberBandTest {

    @Test
    fun aSmallPullIsFollowedAlmostExactly() {
        assertEquals(1f, rubberBand(1f, limit = 100f), 0.02f)
    }

    @Test
    fun aLongPullGivesLessAndLessAndStaysWithinTheLimit() {
        val near = rubberBand(100f, limit = 100f)
        val far = rubberBand(10_000f, limit = 100f)

        assertTrue(near < far)
        assertTrue(far < 100f)
    }

    @Test
    fun bothDirectionsGiveTheSame() {
        assertEquals(-rubberBand(40f, limit = 100f), rubberBand(-40f, limit = 100f), 0f)
    }

    @Test
    fun nothingPulledIsNothingMoved() {
        assertEquals(0f, rubberBand(0f, limit = 100f), 0f)
    }
}
