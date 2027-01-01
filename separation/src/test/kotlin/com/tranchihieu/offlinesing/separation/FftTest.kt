package com.tranchihieu.offlinesing.separation

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class FftTest {

    @Test
    fun `power of two matches the direct sum`() = assertMatchesDirectSum(64)

    @Test
    fun `three times a power of two matches the direct sum`() = assertMatchesDirectSum(96)

    @Test
    fun `inverse undoes forward`() {
        val fft = Fft(6144)
        val original = noise(6144)
        val re = original.copyOf()
        val im = FloatArray(6144)
        fft.forward(re, im)
        fft.inverse(re, im)
        for (i in original.indices) assertEquals(original[i], re[i], 1e-4f)
    }

    private fun assertMatchesDirectSum(size: Int) {
        val signal = noise(size)
        val re = signal.copyOf()
        val im = FloatArray(size)
        Fft(size).forward(re, im)
        for (k in 0 until size) {
            var sumRe = 0.0
            var sumIm = 0.0
            for (n in 0 until size) {
                val angle = -2 * PI * k * n / size
                sumRe += signal[n] * cos(angle)
                sumIm += signal[n] * sin(angle)
            }
            assertEquals(sumRe.toFloat(), re[k], 1e-3f)
            assertEquals(sumIm.toFloat(), im[k], 1e-3f)
        }
    }

    private fun noise(size: Int): FloatArray {
        val random = Random(size)
        return FloatArray(size) { random.nextFloat() * 2 - 1 }
    }
}
