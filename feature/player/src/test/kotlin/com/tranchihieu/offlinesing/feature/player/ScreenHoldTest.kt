package com.tranchihieu.offlinesing.feature.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenHoldTest {
    private var acquired = 0
    private var released = 0
    private val hold = ScreenHold(acquire = { acquired++ }, release = { released++ })

    @Test
    fun recreatingTheScreenKeepsTheOneHold() {
        hold.shown()
        hold.hidden(recreating = true)
        hold.shown()

        assertEquals(1, acquired)
        assertEquals(0, released)
    }

    @Test
    fun leavingTheScreenLetsGoAndComingBackTakesHoldAgain() {
        hold.shown()
        hold.hidden(recreating = false)
        assertEquals(1, released)

        hold.shown()
        assertEquals(2, acquired)
    }

    @Test
    fun aScreenThatIsGoneForGoodLetsGoOnlyOnce() {
        hold.shown()
        hold.hidden(recreating = true)
        hold.drop()
        hold.drop()

        assertEquals(1, released)
    }
}
