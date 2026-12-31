package com.tranchihieu.offlinesing.core.ui

import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * The colour work behind the glass backdrop, on plain ARGB pixels of a small square picture.
 */

/** Cover art is often dull once blurred, so its colours are strengthened. */
internal const val COVER_SATURATION = 2.2f

/**
 * The colours used for music without cover art. Each set is gentle and mixed, with blue leading: its
 * first and third colour are blues, the second leans towards pink or violet, the fourth towards mint.
 */
internal val SOFT_PALETTES = listOf(
    intArrayOf(0xFF6FA8DC.toInt(), 0xFFE8A6C8.toInt(), 0xFF86AEEA.toInt(), 0xFF8FD8B8.toInt()),
    intArrayOf(0xFF76B4E4.toInt(), 0xFFCCA0E4.toInt(), 0xFF8EC9E8.toInt(), 0xFF9FDDA8.toInt()),
    intArrayOf(0xFF86AEEA.toInt(), 0xFFDBA4DC.toInt(), 0xFF7FC0E4.toInt(), 0xFF88DCC0.toInt()),
)

// Relative luminance that keeps the secondary text of a theme at a contrast of 4.5 or better.
internal const val DARK_FLOOR = 0.006f
internal const val DARK_CEILING = 0.08f
internal const val LIGHT_FLOOR = 0.48f

private fun linear(channel: Int): Float {
    val value = channel / 255f
    return if (value <= 0.04045f) value / 12.92f else ((value + 0.055f) / 1.055f).pow(2.4f)
}

private fun encoded(value: Float): Int {
    val curved = if (value <= 0.0031308f) value * 12.92f else 1.055f * value.pow(1 / 2.4f) - 0.055f
    return (curved * 255f).roundToInt().coerceIn(0, 255)
}

private fun luminance(red: Float, green: Float, blue: Float) = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/** Relative luminance as WCAG defines it. */
internal fun luminanceOf(argb: Int): Float =
    luminance(linear(argb shr 16 and 0xFF), linear(argb shr 8 and 0xFF), linear(argb and 0xFF))

private fun argb(alpha: Int, red: Int, green: Int, blue: Int) =
    (alpha shl 24) or (red shl 16) or (green shl 8) or blue

/**
 * [color] with its saturation multiplied by [saturation] and then brought into the brightness that text can be read on: deep shades
 * for a dark theme, pale ones for a light theme.
 */
internal fun toned(color: Int, dark: Boolean, saturation: Float = COVER_SATURATION): Int {
    var red = linear(color shr 16 and 0xFF)
    var green = linear(color shr 8 and 0xFF)
    var blue = linear(color and 0xFF)
    val original = luminance(red, green, blue)
    red = (original + (red - original) * saturation).coerceIn(0f, 1f)
    green = (original + (green - original) * saturation).coerceIn(0f, 1f)
    blue = (original + (blue - original) * saturation).coerceIn(0f, 1f)

    val current = luminance(red, green, blue)
    val target = if (dark) {
        DARK_FLOOR + (DARK_CEILING - DARK_FLOOR) * sqrt(current)
    } else {
        LIGHT_FLOOR + (1f - LIGHT_FLOOR) * current
    }
    // Scaling keeps the hue as strong as it was, so it goes as far as the strongest channel allows.
    // Only what is still missing after that is made up with white, which fades the colour.
    val strongest = maxOf(red, green, blue)
    if (current > 0f) {
        val scale = minOf(target / current, 1f / strongest)
        red *= scale
        green *= scale
        blue *= scale
    }
    val reached = luminance(red, green, blue)
    if (reached < target && reached < 1f) {
        val white = (target - reached) / (1f - reached)
        red += (1f - red) * white
        green += (1f - green) * white
        blue += (1f - blue) * white
    }
    return argb(0xFF, encoded(red), encoded(green), encoded(blue))
}

/** A box blur run a few times, which looks close to a Gaussian one. Edge pixels are repeated. */
internal fun blurred(pixels: IntArray, size: Int, radius: Int, passes: Int = 3): IntArray {
    var source = pixels.copyOf()
    var target = IntArray(pixels.size)
    repeat(passes * 2) { turn ->
        // Rows and columns take turns.
        val step = if (turn % 2 == 0) 1 else size
        val stride = if (turn % 2 == 0) size else 1
        for (line in 0 until size) {
            for (at in 0 until size) {
                var alpha = 0
                var red = 0
                var green = 0
                var blue = 0
                for (offset in -radius..radius) {
                    val color = source[line * stride + (at + offset).coerceIn(0, size - 1) * step]
                    alpha += color ushr 24
                    red += color shr 16 and 0xFF
                    green += color shr 8 and 0xFF
                    blue += color and 0xFF
                }
                val count = radius * 2 + 1
                target[line * stride + at * step] = argb(alpha / count, red / count, green / count, blue / count)
            }
        }
        source = target.also { target = source }
    }
    return source
}

/** Fades the picture out towards its edges, so that a copy laid over another leaves no outline. */
internal fun softened(pixels: IntArray, size: Int): IntArray = IntArray(pixels.size) { index ->
    val x = (index % size + 0.5f) / size - 0.5f
    val y = (index / size + 0.5f) / size - 0.5f
    val fade = ((0.5f - hypot(x, y)) / 0.3f).coerceIn(0f, 1f)
    val alpha = (fade * fade * (3 - 2 * fade) * 255).roundToInt()
    (alpha shl 24) or (pixels[index] and 0xFFFFFF)
}

// Where each colour of a generated picture is strongest, as shares of its side. They stay near the
// middle, which is the part a tall screen shows.
private val ANCHORS = listOf(0.3f to 0.25f, 0.75f to 0.3f, 0.7f to 0.75f, 0.25f to 0.7f)

/** A picture of patches of [colors] running into each other, for music without cover art. */
internal fun colorField(colors: IntArray, size: Int): IntArray = IntArray(size * size) { index ->
    val x = (index % size + 0.5f) / size
    val y = (index / size + 0.5f) / size
    var total = 0f
    var red = 0f
    var green = 0f
    var blue = 0f
    colors.forEachIndexed { number, color ->
        val (atX, atY) = ANCHORS[number % ANCHORS.size]
        val weight = 1f / (0.02f + (x - atX) * (x - atX) + (y - atY) * (y - atY)).let { it * it }
        total += weight
        red += (color shr 16 and 0xFF) * weight
        green += (color shr 8 and 0xFF) * weight
        blue += (color and 0xFF) * weight
    }
    argb(0xFF, (red / total).roundToInt(), (green / total).roundToInt(), (blue / total).roundToInt())
}
