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
class MdxSeparator(
    model: String,
    private val window: Int,
    private val modelBins: Int,
    threads: Int,
    lowMemory: Boolean = false,
) : VocalSeparator() {

    private val session = openSession(model, threads, lowMemory)
    private val stft = Stft(window, HOP, center = true)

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
        val input = directFloats(values)
        val output = FloatArray(values)
        val shape = longArrayOf(1, PLANES.toLong(), modelBins.toLong(), MODEL_FRAMES.toLong())

        for (start in 0 until mix.size + pad step kept) {
            val spectra = padded.map { stft.analyze(it, start, samples) }
            // The model wants each plane frequency by frequency, the transform gives frames.
            var at = 0
            for (spectrum in spectra) {
                for (part in arrayOf(spectrum.re, spectrum.im)) {
                    for (bin in 0 until modelBins) {
                        for (frame in 0 until MODEL_FRAMES) input.put(at++, part[frame * spectrum.bins + bin])
                    }
                }
            }
            session.runFloats(input, shape, output)

            at = 0
            spectra.forEachIndexed { channel, spectrum ->
                for (part in arrayOf(spectrum.re, spectrum.im)) {
                    part.fill(0f)
                    for (bin in 0 until modelBins) {
                        for (frame in 0 until MODEL_FRAMES) part[frame * spectrum.bins + bin] = output[at++]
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

    override fun close() = session.close()
}
