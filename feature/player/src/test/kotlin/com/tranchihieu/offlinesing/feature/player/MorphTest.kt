package com.tranchihieu.offlinesing.feature.player

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MorphTest {

    private val screen = Size(1000f, 2000f)
    private val row = Rect(0f, 600f, 1000f, 750f)
    private val bar = Rect(20f, 1850f, 980f, 1980f)

    @Test
    fun anOpenCardFillsTheScreen() {
        val frame = morphFrame(bar, screen, progress = 1f, corner = 50f)

        assertEquals(MorphFrame(left = 0f, top = 0f, width = 1000f, height = 2000f, scale = 1f, corner = 0f, alpha = 1f), frame)
    }

    @Test
    fun aClosedCardLiesExactlyOnItsAnchorAndCannotBeSeen() {
        val frame = morphFrame(bar, screen, progress = 0f, corner = 50f)

        assertEquals(bar.left, frame.left, 0.01f)
        assertEquals(bar.top, frame.top, 0.01f)
        assertEquals(bar.width, frame.width, 0.01f)
        assertEquals(bar.height, frame.height, 0.01f)
        assertEquals(0f, frame.alpha, 0f)
    }

    @Test
    fun itGrowsOutOfTheRowThatWasTapped() {
        val early = morphFrame(row, screen, progress = 0.1f, corner = 50f)

        assertTrue(early.top in 400f..600f)
        assertTrue(early.height < 500f)
    }

    @Test
    fun aCardOnItsWayIsDrawnInAndRounded() {
        val frame = morphFrame(row, screen, progress = 0.5f, corner = 50f)

        assertTrue(frame.width < screen.width)
        assertEquals(50f, frame.corner, 0f)
        assertEquals(1f, frame.alpha, 0f)
    }

    @Test
    fun theContentShrinksWithTheCardInsteadOfBeingCutOff() {
        for (anchor in listOf(row, bar)) {
            for (step in 1..9) {
                val frame = morphFrame(anchor, screen, progress = step / 10f, corner = 50f)

                assertTrue(screen.height * frame.scale <= frame.height + 0.5f)
            }
        }
    }
}
