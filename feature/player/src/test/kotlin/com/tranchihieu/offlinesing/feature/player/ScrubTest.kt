package com.tranchihieu.offlinesing.feature.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ScrubTest {

    @Test
    fun holdingStillKeepsThePosition() {
        assertEquals(30_000, scrubTarget(30_000, draggedPx = 0f, widthPx = 1000, durationMs = 200_000))
    }

    @Test
    fun draggingMovesInProportionToTheBar() {
        assertEquals(80_000, scrubTarget(30_000, draggedPx = 250f, widthPx = 1000, durationMs = 200_000))
        assertEquals(10_000, scrubTarget(30_000, draggedPx = -100f, widthPx = 1000, durationMs = 200_000))
    }

    @Test
    fun theSongHasEnds() {
        assertEquals(0, scrubTarget(30_000, draggedPx = -900f, widthPx = 1000, durationMs = 200_000))
        assertEquals(200_000, scrubTarget(30_000, draggedPx = 900f, widthPx = 1000, durationMs = 200_000))
    }

    @Test
    fun aBarThatIsNotMeasuredYetMovesNothing() {
        assertEquals(30_000, scrubTarget(30_000, draggedPx = 250f, widthPx = 0, durationMs = 200_000))
    }
}
