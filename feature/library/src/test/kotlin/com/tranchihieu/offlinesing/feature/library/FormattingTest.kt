package com.tranchihieu.offlinesing.feature.library

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattingTest {
    @Test
    fun `formats minutes and hours`() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("3:07", formatDuration(187_900))
        assertEquals("1:02:03", formatDuration(3_723_000))
    }
}
