package com.tranchihieu.offlinesing.feature.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetDragTest {

    @Test
    fun aFlickDecidesByItsDirection() {
        assertTrue(opensAfterDrag(wasOpen = false, hidden = 0.95f, velocity = -2f))
        assertFalse(opensAfterDrag(wasOpen = true, hidden = 0.05f, velocity = 2f))
    }

    @Test
    fun aSlowDragMustCoverAFifthOfTheScreen() {
        assertFalse(opensAfterDrag(wasOpen = false, hidden = 0.9f, velocity = 0f))
        assertTrue(opensAfterDrag(wasOpen = false, hidden = 0.7f, velocity = 0f))
        assertTrue(opensAfterDrag(wasOpen = true, hidden = 0.1f, velocity = 0f))
        assertFalse(opensAfterDrag(wasOpen = true, hidden = 0.3f, velocity = 0f))
    }
}
