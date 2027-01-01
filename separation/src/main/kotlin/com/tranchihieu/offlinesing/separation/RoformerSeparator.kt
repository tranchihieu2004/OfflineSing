package com.tranchihieu.offlinesing.separation

import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

private const val ROFORMER_META_MAGIC = 0x524F4631

/** Parsed metadata exported by scripts/export_roformer_gpu.py. */
internal class RoformerMeta(
    val nFft: Int,
    val hop: Int,
    val chunkSize: Int,
    val timeFrames: Int,
    val freqIndices: IntArray,
    val numBandsPerFreq: FloatArray,
) {
    val bins: Int get() = nFft / 2 + 1

    companion object {
        fun read(file: File): RoformerMeta {
            val bytes = file.readBytes()
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val magic = buf.int
            require(magic == ROFORMER_META_MAGIC) { "Bad RoFormer meta magic: 0x${magic.toString(16)}" }
            val nFft = buf.int
            val hop = buf.int
            val chunkSize = buf.int
            val timeFrames = buf.int
            val nFreqIndices = buf.int
            val nFreqs = buf.int
            val freqIndices = IntArray(nFreqIndices) { buf.int }
            val numBandsPerFreq = FloatArray(nFreqs) { buf.float }
            return RoformerMeta(nFft, hop, chunkSize, timeFrames, freqIndices, numBandsPerFreq)
        }
    }
}

/**
 * Mel-Band RoFormer vocal separator backed by LiteRT GPU (FP16 by default for lower RAM and
 * faster throughput on mobile GPUs). STFT, band gathering, mask scatter-add, and iSTFT run in
 * Kotlin using the existing [Stft] implementation.
 */
class RoformerSeparator internal constructor(
    private val meta: RoformerMeta,
    modelPath: String,
    private val precision: CompiledModel.GpuOptions.Precision = CompiledModel.GpuOptions.Precision.FP16,
    cacheDir: File? = null,
    cacheKey: String? = null,
    private val gpu: Boolean = true,
) : VocalSeparator() {
    private val stft = Stft(meta.nFft, meta.hop, center = true)
    private val compiled = CompiledModel.create(
        modelPath,
        if (gpu) {
            CompiledModel.Options(Accelerator.GPU).apply {
                gpuOptions = CompiledModel.GpuOptions(
                    precision = precision,
                    backend = CompiledModel.GpuOptions.Backend.OPENCL,
                    serializationDir = cacheDir?.also { it.mkdirs() }?.absolutePath,
                    modelCacheKey = cacheKey,
                    serializeProgramCache = if (cacheDir != null) true else null,
                )
            }
        } else {
            CompiledModel.Options(Accelerator.CPU)
        },
    )
    private val inputs = compiled.createInputBuffers()
    private val outputs = compiled.createOutputBuffers()
    val fullyAccelerated: Boolean = compiled.isFullyAccelerated()

    private val nFreqIdx = meta.freqIndices.size
    private val featureDim = nFreqIdx * 2
    private val modelInput = FloatArray(meta.timeFrames * featureDim)
    private val modelOutput = FloatArray(meta.timeFrames * featureDim)
    private val paddedLeft = FloatArray(meta.chunkSize)
    private val paddedRight = FloatArray(meta.chunkSize)
    private val sumRe = Array(2) { FloatArray(meta.timeFrames * meta.bins) }
    private val sumIm = Array(2) { FloatArray(meta.timeFrames * meta.bins) }

    override val onGpu: Boolean get() = gpu

    /** Runs the raw neural network directly on pre-gathered (1, T, 2*nFreqIdx) floats. */
    internal fun runRaw(bandsIn: FloatArray): FloatArray {
        val started = System.nanoTime()
        inputs[0].writeFloat(bandsIn)
        compiled.run(inputs, outputs)
        val out = outputs[0].readFloat()
        inferenceNanos += System.nanoTime() - started
        return out
    }

    override fun vocals(mix: Stereo): Stereo {
        val chunk = meta.chunkSize
        if (mix.size <= chunk) {
            return separateChunk(mix.left, mix.right, 0, mix.size)
        }
        // Fallback for direct calls longer than one chunk: 50% overlap-add with linear crossfade.
        val outLeft = FloatArray(mix.size)
        val outRight = FloatArray(mix.size)
        val weight = FloatArray(mix.size)
        val step = chunk / 2
        val fade = FloatArray(chunk) { i ->
            when {
                i < step -> (i + 1f) / (step + 1f)
                else -> (chunk - i).toFloat() / (chunk - step + 1f)
            }
        }
        var start = 0
        while (start < mix.size) {
            val len = minOf(chunk, mix.size - start)
            val piece = separateChunk(mix.left, mix.right, start, len)
            for (i in 0 until len) {
                val w = fade[i]
                outLeft[start + i] += piece.left[i] * w
                outRight[start + i] += piece.right[i] * w
                weight[start + i] += w
            }
            if (start + len >= mix.size) break
            start += step
        }
        for (i in outLeft.indices) {
            if (weight[i] > 0f) {
                outLeft[i] /= weight[i]
                outRight[i] /= weight[i]
            }
        }
        return Stereo(outLeft, outRight)
    }

    private fun separateChunk(left: FloatArray, right: FloatArray, offset: Int, length: Int): Stereo {
        val chunk = meta.chunkSize
        paddedLeft.fill(0f)
        paddedRight.fill(0f)
        left.copyInto(paddedLeft, 0, offset, offset + length)
        right.copyInto(paddedRight, 0, offset, offset + length)

        val specL = stft.analyze(paddedLeft)
        val specR = stft.analyze(paddedRight)
        val spectra = arrayOf(specL, specR)
        val bins = meta.bins
        val tFrames = meta.timeFrames
        val indices = meta.freqIndices

        // Gather (2, bins, T, 2) -> (1, T, nFreqIdx * 2).
        for (t in 0 until tFrames) {
            val rowOut = t * featureDim
            val rowSpec = t * bins
            for (j in 0 until nFreqIdx) {
                val idx = indices[j]
                val freq = idx ushr 1
                val ch = idx and 1
                val pos = rowSpec + freq
                val dst = rowOut + j * 2
                modelInput[dst] = spectra[ch].re[pos]
                modelInput[dst + 1] = spectra[ch].im[pos]
            }
        }

        val started = System.nanoTime()
        inputs[0].writeFloat(modelInput)
        compiled.run(inputs, outputs)
        outputs[0].readFloat().copyInto(modelOutput)
        inferenceNanos += System.nanoTime() - started

        // Scatter-add band masks back to (2, bins, T).
        sumRe[0].fill(0f)
        sumRe[1].fill(0f)
        sumIm[0].fill(0f)
        sumIm[1].fill(0f)
        for (t in 0 until tFrames) {
            val rowIn = t * featureDim
            val rowSpec = t * bins
            for (j in 0 until nFreqIdx) {
                val idx = indices[j]
                val freq = idx ushr 1
                val ch = idx and 1
                val pos = rowSpec + freq
                val src = rowIn + j * 2
                sumRe[ch][pos] += modelOutput[src]
                sumIm[ch][pos] += modelOutput[src + 1]
            }
        }

        val counts = meta.numBandsPerFreq
        for (ch in 0..1) {
            val spec = spectra[ch]
            val srArr = sumRe[ch]
            val siArr = sumIm[ch]
            for (t in 0 until tFrames) {
                val rowSpec = t * bins
                for (freq in 0 until bins) {
                    val pos = rowSpec + freq
                    val d = max(counts[freq], 1e-8f)
                    val mr = srArr[pos] / d
                    val mi = siArr[pos] / d
                    val xr = spec.re[pos]
                    val xi = spec.im[pos]
                    spec.re[pos] = xr * mr - xi * mi
                    spec.im[pos] = xr * mi + xi * mr
                }
            }
        }

        val outL = stft.synthesize(specL)
        val outR = stft.synthesize(specR)
        return Stereo(outL.copyOfRange(0, length), outR.copyOfRange(0, length))
    }

    override fun close() {
        inputs.forEach { it.close() }
        outputs.forEach { it.close() }
        compiled.close()
    }
}
