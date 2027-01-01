package com.tranchihieu.offlinesing.separation

import kotlin.math.sqrt

private const val WINDOW = 4096
private const val HOP = 1024

// The models see the lowest 1024 bins (up to about 11 kHz) of 512 frames at a time.
private const val MODEL_BINS = 1024
private const val MODEL_FRAMES = 512
private const val CHANNEL_VALUES = MODEL_FRAMES * MODEL_BINS
private const val EPSILON = 1e-10f

/**
 * Spleeter 2 stems. One model estimates the voice and one the accompaniment, and the share of the
 * voice in each time and frequency cell is then applied to the original. Frequencies above what
 * the models see count as accompaniment.
 */
class SpleeterSeparator(
    vocalsModel: String,
    accompanimentModel: String,
    threads: Int,
    lowMemory: Boolean = false,
) : VocalSeparator() {
    private val vocalsSession = openSession(vocalsModel, threads, lowMemory)
    private val accompanimentSession = openSession(accompanimentModel, threads, lowMemory)
    private val stft = Stft(WINDOW, HOP, center = false)

    override fun vocals(mix: Stereo): Stereo {
        // One window of silence at both ends, so that every sample is covered by full windows.
        val spectra = listOf(mix.left, mix.right).map { channel ->
            val padded = FloatArray(channel.size + 2 * WINDOW)
            channel.copyInto(padded, WINDOW)
            stft.analyze(padded)
        }
        val frames = spectra[0].frames

        val input = directFloats(2 * CHANNEL_VALUES)
        val magnitudes = FloatArray(2 * CHANNEL_VALUES)
        val voice = FloatArray(2 * CHANNEL_VALUES)
        val accompaniment = FloatArray(2 * CHANNEL_VALUES)
        val shape = longArrayOf(2, 1, MODEL_FRAMES.toLong(), MODEL_BINS.toLong())

        for (first in 0 until frames step MODEL_FRAMES) {
            val count = minOf(MODEL_FRAMES, frames - first)
            magnitudes.fill(0f)
            spectra.forEachIndexed { channel, spectrum ->
                for (frame in 0 until count) {
                    val source = (first + frame) * spectrum.bins
                    val target = channel * CHANNEL_VALUES + frame * MODEL_BINS
                    for (bin in 0 until MODEL_BINS) {
                        val re = spectrum.re[source + bin]
                        val im = spectrum.im[source + bin]
                        magnitudes[target + bin] = sqrt(re * re + im * im)
                    }
                }
            }
            input.clear()
            input.put(magnitudes).flip()
            vocalsSession.runFloats(input, shape, voice)
            accompanimentSession.runFloats(input, shape, accompaniment)

            spectra.forEachIndexed { channel, spectrum ->
                for (frame in 0 until count) {
                    val target = (first + frame) * spectrum.bins
                    val source = channel * CHANNEL_VALUES + frame * MODEL_BINS
                    for (bin in 0 until spectrum.bins) {
                        val mask = if (bin < MODEL_BINS) {
                            val v = voice[source + bin] * voice[source + bin]
                            val a = accompaniment[source + bin] * accompaniment[source + bin]
                            (v + EPSILON / 2) / (v + a + EPSILON)
                        } else {
                            0f
                        }
                        spectrum.re[target + bin] *= mask
                        spectrum.im[target + bin] *= mask
                    }
                }
            }
        }

        val (left, right) = spectra.map { stft.synthesize(it).copyOfRange(WINDOW, WINDOW + mix.size) }
        return Stereo(left, right)
    }

    override fun close() {
        vocalsSession.close()
        accompanimentSession.close()
    }
}
