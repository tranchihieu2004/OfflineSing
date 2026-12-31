package com.tranchihieu.offlinesing.feature.player

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class SharedPartsTest {

    private val onBar = Rect(40f, 1850f, 140f, 1950f)
    private val onScreen = Rect(200f, 300f, 800f, 900f)

    /** Where [rect] is drawn once [transform] has been applied to it. */
    private fun drawn(rect: Rect, transform: PartTransform): Rect {
        fun move(point: Offset) = Offset(
            transform.pivot.x + (point.x - transform.pivot.x) * transform.scaleX + transform.shift.x,
            transform.pivot.y + (point.y - transform.pivot.y) * transform.scaleY + transform.shift.y,
        )
        return Rect(move(rect.topLeft), move(rect.bottomRight))
    }

    private fun assertRect(expected: Rect, actual: Rect) {
        assertEquals(expected.left, actual.left, 0.01f)
        assertEquals(expected.top, actual.top, 0.01f)
        assertEquals(expected.right, actual.right, 0.01f)
        assertEquals(expected.bottom, actual.bottom, 0.01f)
    }

    @Test
    fun aPieceStartsExactlyOnItsPlaceOnTheBar() {
        assertRect(onBar, drawn(onScreen, partTransform(onBar, onScreen, Fit.WHOLE, progress = 0f)))
    }

    @Test
    fun aPieceEndsExactlyOnItsPlaceOnTheScreen() {
        for (fit in Fit.entries) {
            assertRect(onScreen, drawn(onScreen, partTransform(onBar, onScreen, fit, progress = 1f)))
        }
    }

    @Test
    fun thePlayersPieceTakesOverSoonAfterLeavingTheBar() {
        assertEquals(0f, handoverAt(0f), 0f)
        assertEquals(1f, handoverAt(0.2f), 0f)
    }

    @Test
    fun theTimelineChangesItsLengthAndThickness() {
        val bar = Rect(300f, 1890f, 700f, 1900f)
        val screen = Rect(50f, 1500f, 950f, 1540f)

        val start = drawn(screen, partTransform(bar, screen, Fit.LENGTH, progress = 0f))

        assertEquals(bar.left, start.left, 0.01f)
        assertEquals(bar.right, start.right, 0.01f)
        assertEquals(0.4f * screen.height, start.height, 0.01f)
        assertEquals(bar.center.y, start.center.y, 0.01f)
    }

    @Test
    fun theTimelineRisesBeforeItSpreads() {
        val bar = Rect(500f, 1890f, 900f, 1900f)
        val screen = Rect(50f, 1500f, 950f, 1540f)

        val half = drawn(screen, partTransform(bar, screen, Fit.LENGTH, progress = 0.5f, sidewaysLate = true))

        // Three quarters of the way up, but only a quarter of the way out.
        assertEquals(1895f + 0.75f * (1520f - 1895f), half.center.y, 0.01f)
        assertEquals(700f + 0.25f * (500f - 700f), half.center.x, 0.01f)
        assertEquals(400f + 0.5f * 500f, half.width, 0.01f)
    }

    @Test
    fun aLineOfTextKeepsItsStartAndOnlyShrinksALittle() {
        val bar = Rect(160f, 1860f, 400f, 1900f)
        // Two lines on the screen, one on the bar.
        val screen = Rect(300f, 1100f, 700f, 1212f)

        val start = drawn(screen, partTransform(bar, screen, Fit.TEXT, progress = 0f))

        assertEquals(bar.left, start.left, 0.01f)
        assertEquals(bar.center.y, start.center.y, 0.01f)
        assertEquals(0.7f * screen.height, start.height, 0.01f)
    }
}
