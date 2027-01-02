package com.tranchihieu.offlinesing.feature.player

import com.tranchihieu.offlinesing.core.data.lyrics.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Test

class ActiveLineTest {
    private val lines = listOf(
        LyricLine(1_000, "a"),
        LyricLine(5_000, "b"),
        LyricLine(9_000, "c"),
    )

    @Test
    fun noLinesMeansNoActiveLine() {
        assertEquals(-1, activeLine(emptyList(), 3_000))
    }

    @Test
    fun beforeTheFirstLineNothingIsActive() {
        assertEquals(-1, activeLine(lines, 999))
    }

    @Test
    fun aLineIsActiveFromItsOwnTimeOn() {
        assertEquals(0, activeLine(lines, 1_000))
        assertEquals(0, activeLine(lines, 4_999))
        assertEquals(1, activeLine(lines, 5_000))
        assertEquals(2, activeLine(lines, 9_000))
    }

    @Test
    fun theLastLineStaysActiveAfterTheEnd() {
        assertEquals(2, activeLine(lines, 60_000))
    }
}
