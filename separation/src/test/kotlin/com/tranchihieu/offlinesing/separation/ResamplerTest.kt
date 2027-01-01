package com.tranchihieu.offlinesing.separation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun tone(rate: Int, length: Int, hertz: Double = 1_000.0) =
    FloatArray(length) { (0.5 * sin(2 * PI * hertz * it / rate)).toFloat() }

class ResamplerTest {

    @Test
    fun `a tone keeps its time and level going up and down`() {
        for ((from, to) in listOf(44_100 to 48_000, 48_000 to 44_100, 22_050 to 44_100, 96_000 to 44_100)) {
            val input = tone(from, from)
            val output = Resampler(from, to).resample(input, 0, 0, to)
            val wanted = tone(to, to)
            // Away from the ends, where the filter has audio on both sides.
            val worst = (100 until to - 100).maxOf { abs(output[it] - wanted[it]) }
            assertTrue("$from to $to: off by $worst", worst < 0.002f)
        }
    }

    @Test
    fun `a part comes out as it would within the whole`() {
        val input = tone(48_000, 48_000, hertz = 3_333.0)
        val resampler = Resampler(48_000, 44_100)
        val whole = resampler.resample(input, 0, 0, 44_100)
        val needed = resampler.inputFrames(10_000, 5_000)
        val part = resampler.resample(
            input.copyOfRange(needed.first.toInt(), needed.last.toInt() + 1),
            needed.first,
            10_000,
            5_000,
        )
        assertArrayEquals(whole.copyOfRange(10_000, 15_000), part, 0f)
    }
}
