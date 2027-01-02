package com.tranchihieu.offlinesing.separation

private const val HOP = 1024
private const val MODEL_FRAMES = 256

// Real and imaginary part of the left channel, then of the right one.
private const val PLANES = 4

/**
 * MDX-Net models from Ultimate Vocal Remover. They take the complex spectrum of about six seconds
 * and return that of the voice. Neighbouring pieces overlap by one window, which is cut off.
 *
 * @param window transform size, 4096 or 6144 depending on the model
 * @param modelBins how many of the lowest bins the model sees
 */
class MdxSeparator internal constructor(
    private val network: MdxNetwork,
    private val window: Int,
    private val modelBins: Int,
) : VocalSeparator() {

    private val stft = Stft(window, HOP, center = true)

    override val onGpu get() = network is GpuNetwork
    override val onNpu get() = network is NpuNetwork

    override fun vocals(mix: Stereo): Stereo {
        val samples = HOP * (MODEL_FRAMES - 1)
        val trim = window / 2
        val kept = samples - 2 * trim
        val pad = kept - mix.size % kept

        val padded = listOf(mix.left, mix.right).map { channel ->
            FloatArray(trim + mix.size + pad + trim).also { channel.copyInto(it, trim) }
        }
        val voice = List(2) { FloatArray(mix.size) }

        val values = PLANES * modelBins * MODEL_FRAMES
        val input = FloatArray(values)
        val output = FloatArray(values)
        // Where a plane starts, and how far apart its bins and its frames lie.
        val planeStep = if (network.planesLast) 1 else modelBins * MODEL_FRAMES
        val binStep = if (network.planesLast) MODEL_FRAMES * PLANES else MODEL_FRAMES
        val frameStep = if (network.planesLast) PLANES else 1

        for (start in 0 until mix.size + pad step kept) {
            val spectra = padded.map { stft.analyze(it, start, samples) }
            // The model wants each plane frequency by frequency, the transform gives frames.
            spectra.forEachIndexed { channel, spectrum ->
                arrayOf(spectrum.re, spectrum.im).forEachIndexed { part, values ->
                    val plane = (2 * channel + part) * planeStep
                    for (bin in 0 until modelBins) {
                        for (frame in 0 until MODEL_FRAMES) {
                            input[plane + bin * binStep + frame * frameStep] = values[frame * spectrum.bins + bin]
                        }
                    }
                }
            }
            val started = System.nanoTime()
            network.run(input, output)
            inferenceNanos += System.nanoTime() - started

            spectra.forEachIndexed { channel, spectrum ->
                arrayOf(spectrum.re, spectrum.im).forEachIndexed { part, values ->
                    val plane = (2 * channel + part) * planeStep
                    values.fill(0f)
                    for (bin in 0 until modelBins) {
                        for (frame in 0 until MODEL_FRAMES) {
                            values[frame * spectrum.bins + bin] = output[plane + bin * binStep + frame * frameStep]
                        }
                    }
                }
                val piece = stft.synthesize(spectrum)
                if (start < mix.size) {
                    piece.copyInto(voice[channel], start, trim, trim + minOf(kept, mix.size - start))
                }
            }
        }
        return Stereo(voice[0], voice[1])
    }

    override fun close() = network.close()
}
