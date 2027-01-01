package com.tranchihieu.offlinesing.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HoldersTest {
    private var isOpen = false
    private var closes = 0
    private val holders = Holders(
        open = { isOpen = true },
        close = {
            isOpen = false
            closes++
        },
    )

    @Test
    fun staysOpenWhenTheReplacedHolderLetsGoLate() {
        holders.acquire()
        holders.acquire()
        holders.release()

        assertTrue(isOpen)

        holders.release()

        assertFalse(isOpen)
    }

    @Test
    fun opensAgainAfterEveryoneHasLetGo() {
        holders.acquire()
        holders.release()
        holders.acquire()

        assertTrue(isOpen)
    }

    @Test
    fun ignoresAReleaseThatNothingMatches() {
        holders.release()
        holders.acquire()
        holders.release()

        assertEquals(1, closes)
    }
}
