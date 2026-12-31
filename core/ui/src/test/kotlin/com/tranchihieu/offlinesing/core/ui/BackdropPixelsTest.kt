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

    /** Hue in degrees, as on the colour wheel. */
    private fun hueOf(argb: Int): Float {
        val red = argb shr 16 and 0xFF
        val green = argb shr 8 and 0xFF
        val blue = argb and 0xFF
        val most = maxOf(red, green, blue)
        val spread = (most - minOf(red, green, blue)).toFloat()
        if (spread == 0f) return 0f
        val sixth = when (most) {
            red -> (green - blue) / spread
            green -> (blue - red) / spread + 2
            else -> (red - green) / spread + 4
        }
        return (sixth * 60 + 360) % 360
    }

    @Test
    fun aBackdropWithoutCoverArtMixesColoursWithBlueLeading() {
        for ((number, palette) in SOFT_PALETTES.withIndex()) for (dark in listOf(true, false)) {
            val field = colorField(palette, size = 64)
            val hues = blurred(IntArray(field.size) { toned(field[it], dark, saturation = 1f) }, size = 64, radius = 5)
                .map { hueOf(it) }
            fun share(range: ClosedFloatingPointRange<Float>) = hues.count { it in range }.toFloat() / hues.size

            val blue = share(190f..250f)
            val rosy = share(255f..345f)
            val mint = share(90f..175f)
            val found = "palette $number, dark $dark: blue $blue, rosy $rosy, mint $mint"
            assertTrue(found, blue in 0.35f..0.65f)
            assertTrue(found, rosy >= 0.12f && mint >= 0.12f)
            assertTrue(found, blue > rosy && blue > mint)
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
        val colours = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFF00.toInt())
        val field = colorField(colours, size = 20)

        assertTrue((field[5 * 20 + 5] shr 16 and 0xFF) > 200)
        assertTrue((field[6 * 20 + 14] shr 8 and 0xFF) > 200)
        assertTrue((field[14 * 20 + 13] and 0xFF) > 200)
        assertTrue((field[13 * 20 + 4] shr 16 and 0xFF) > 200 && (field[13 * 20 + 4] shr 8 and 0xFF) > 200)
    }
}
