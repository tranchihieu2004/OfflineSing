package com.tranchihieu.offlinesing.separation

import kotlin.math.PI
import kotlin.math.cos

/** [frames] rows of [bins] complex values, stored one frame after the other. */
internal class Spectrum(val frames: Int, val bins: Int) {
    val re = FloatArray(frames * bins)
    val im = FloatArray(frames * bins)
}

/**
 * Short-time Fourier transform with a periodic Hann window, matching the transform the models
 * were exported with. With [center], the signal is mirrored by half a window at both ends.
 */
internal class Stft(private val size: Int, private val hop: Int, private val center: Boolean) {
    private val fft = Fft(size)
    private val window = FloatArray(size) { (0.5 - 0.5 * cos(2 * PI * it / size)).toFloat() }
    private val re = FloatArray(size)
    private val im = FloatArray(size)
    val bins = size / 2 + 1

    fun analyze(signal: FloatArray, from: Int = 0, length: Int = signal.size): Spectrum {
        val samples = if (center) mirrored(signal, from, length) else signal.copyOfRange(from, from + length)
        val spectrum = Spectrum(1 + (samples.size - size) / hop, bins)
        for (frame in 0 until spectrum.frames) {
            val start = frame * hop
            for (i in 0 until size) {
                re[i] = samples[start + i] * window[i]
                im[i] = 0f
            }
            fft.forward(re, im)
            re.copyInto(spectrum.re, frame * bins, 0, bins)
            im.copyInto(spectrum.im, frame * bins, 0, bins)
        }
        return spectrum
    }

    fun synthesize(spectrum: Spectrum): FloatArray {
        val out = FloatArray(size + (spectrum.frames - 1) * hop)
        val weight = FloatArray(out.size)
        for (frame in 0 until spectrum.frames) {
            spectrum.re.copyInto(re, 0, frame * bins, (frame + 1) * bins)
            spectrum.im.copyInto(im, 0, frame * bins, (frame + 1) * bins)
            // The signal is real, so the upper half mirrors the lower one.
            for (i in bins until size) {
                re[i] = re[size - i]
                im[i] = -im[size - i]
            }
            fft.inverse(re, im)
            val start = frame * hop
            for (i in 0 until size) {
                out[start + i] += re[i] * window[i]
                weight[start + i] += window[i] * window[i]
            }
        }
        for (i in out.indices) if (weight[i] != 0f) out[i] /= weight[i]
        return if (center) out.copyOfRange(size / 2, out.size - size / 2) else out
    }

    private fun mirrored(signal: FloatArray, from: Int, length: Int): FloatArray {
        val half = size / 2
        val out = FloatArray(length + size)
        signal.copyInto(out, half, from, from + length)
        for (i in 1..half) {
            out[half - i] = signal[from + i]
            out[half + length - 1 + i] = signal[from + length - 1 - i]
        }
        return out
    }
}
