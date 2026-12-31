package com.tranchihieu.offlinesing.core.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropPixelsTest {

    /** Black, white, the pure colours and everything in between. */
    private val colors = buildList {
        val steps = listOf(0, 40, 90, 140, 200, 255)
        for (red in steps) for (green in steps) for (blue in steps) {
            add((0xFF shl 24) or (red shl 16) or (green shl 8) or blue)
        }
    }

    private fun contrast(first: Float, second: Float): Float =
        (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)

    @Test
    fun secondaryTextCanBeReadOnAnyColourOfADarkTheme() {
        val text = luminanceOf(0xFFBFC8CA.toInt())

        colors.forEach { assertTrue(contrast(text, luminanceOf(toned(it, dark = true))) >= 4.5f) }
    }

    @Test
    fun secondaryTextCanBeReadOnAnyColourOfALightTheme() {
        val text = luminanceOf(0xFF3F484A.toInt())

        colors.forEach { assertTrue(contrast(text, luminanceOf(toned(it, dark = false))) >= 4.5f) }
    }

    @Test
    fun aColourKeepsItsHue() {
        val red = toned(0xFFFF0000.toInt(), dark = true)

        assertTrue((red shr 16 and 0xFF) > 3 * (red shr 8 and 0xFF))
        assertTrue((red shr 16 and 0xFF) > 3 * (red and 0xFF))
    }

    @Test
    fun aMutedColourStillShowsInALightTheme() {
        val pink = toned(0xFF8C6E78.toInt(), dark = false)

        assertTrue((pink shr 16 and 0xFF) - (pink shr 8 and 0xFF) > 40)
    }

    @Test
    fun musicWithoutCoverArtGetsABluishBackdropInBothThemes() {
        for (palette in SOFT_PALETTES) for (dark in listOf(true, false)) {
            val shown = colorField(palette, size = 16).map { toned(it, dark, saturation = 1f) }

            assertTrue(shown.sumOf { it and 0xFF } > shown.sumOf { it shr 16 and 0xFF })
        }
    }

    @Test
    fun blurringOneColourChangesNothing() {
        val flat = IntArray(64) { 0xFF336699.toInt() }

        assertArrayEquals(flat, blurred(flat, size = 8, radius = 2))
    }

    @Test
    fun blurringSpreadsASharpEdge() {
        val halves = IntArray(64) { if (it % 8 < 4) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }

        val middle = blurred(halves, size = 8, radius = 1)[3] and 0xFF

        assertTrue(middle in 1..254)
    }

    @Test
    fun aSoftenedPictureIsSolidInTheMiddleAndClearAtTheCorners() {
        val soft = softened(IntArray(64 * 64) { 0xFF112233.toInt() }, size = 64)

        assertEquals(0xFF, soft[32 * 64 + 32] ushr 24)
        assertEquals(0, soft[0] ushr 24)
    }

    @Test
    fun aColourFieldShowsItsColoursInDifferentPlaces() {
        val field = colorField(intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt()), size = 20)

        assertTrue((field[4 * 20 + 4] shr 16 and 0xFF) > 200)
        assertTrue((field[7 * 20 + 16] shr 8 and 0xFF) > 200)
        assertTrue((field[16 * 20 + 6] and 0xFF) > 200)
    }
}
