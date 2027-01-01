package com.tranchihieu.offlinesing.separation

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val HALF_TAPS = 16
private const val PHASES = 1024

/**
 * Band-limited resampling at exact times: output frame `n` is the input at `n * inputRate /
 * outputRate`, with no delay. Any part can be asked for on its own and comes out the same as it
 * would as part of the whole, which is what lets a voice be taken out sample for sample.
 */
class Resampler(private val inputRate: Int, private val outputRate: Int) {
    // One row of weights for every fraction of a sample an output can fall on.
    private val table: Array<FloatArray> by lazy {
        // Below the lower of the two Nyquist frequencies, or it would fold back as noise.
        val cutoff = minOf(1.0, outputRate.toDouble() / inputRate)
        Array(PHASES + 1) { phase ->
            val row = DoubleArray(2 * HALF_TAPS) { tap ->
                val x = phase.toDouble() / PHASES + HALF_TAPS - 1 - tap
                val sinc = if (x == 0.0) cutoff else sin(PI * cutoff * x) / (PI * x)
                // A Hann window fades the ideal filter out at its ends.
                sinc * (0.5 + 0.5 * cos(PI * x / HALF_TAPS))
            }
            val sum = row.sum()
            FloatArray(row.size) { (row[it] / sum).toFloat() }
        }
    }

    /** The input frames needed for outputs `from until from + length`. */
    fun inputFrames(from: Long, length: Int): LongRange {
        val first = from * inputRate / outputRate - HALF_TAPS + 1
        val last = (from + length - 1) * inputRate / outputRate + HALF_TAPS
        return first..last
    }

    /**
     * @param input holds the input from frame [inputStart]; what lies outside it counts as silence
     * @return outputs `from until from + length`
     */
    fun resample(input: FloatArray, inputStart: Long, from: Long, length: Int): FloatArray {
        if (inputRate == outputRate) {
            return FloatArray(length) { input.getOrElse((from + it - inputStart).toInt()) { 0f } }
        }
        val output = FloatArray(length)
        for (i in 0 until length) {
            val time = (from + i) * inputRate
            val whole = time / outputRate
            val phase = ((time % outputRate) * PHASES + outputRate / 2) / outputRate
            val weights = table[phase.toInt()]
            val first = (whole - HALF_TAPS + 1 - inputStart).toInt()
            var sum = 0f
            for (tap in weights.indices) {
                val at = first + tap
                if (at >= 0 && at < input.size) sum += input[at] * weights[tap]
            }
            output[i] = sum
        }
        return output
    }
}
