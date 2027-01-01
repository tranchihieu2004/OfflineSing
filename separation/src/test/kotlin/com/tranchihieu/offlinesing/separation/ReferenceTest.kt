package com.tranchihieu.offlinesing.separation

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

private val directory = File("models")

/**
 * Compares with what sherpa-onnx makes of the same clip. Skipped until the models are fetched
 * and `scripts/separate_reference.py reference` has run.
 */
class ReferenceTest {

    @Test
    fun spleeter() = assertMatchesReference(Model.SPLEETER)

    @Test
    fun mdx9482() = assertMatchesReference(Model.MDX_9482)

    @Test
    fun mdxVocFt() = assertMatchesReference(Model.MDX_VOC_FT)

    private fun assertMatchesReference(model: Model) {
        val input = File(directory, "reference_input.f32")
        val reference = File(directory, "reference_${model.key}.f32")
        assumeTrue("no reference files", input.exists() && reference.exists())

        val found = model.open(directory, threads = 4).use { it.vocals(read(input)) }
        val expected = read(reference)
        val ratio = minOf(ratio(expected.left, found.left), ratio(expected.right, found.right))
        println("${model.key}: signal to difference $ratio dB")
        assertTrue("only $ratio dB", ratio > 60)
    }

    private fun read(file: File): Stereo {
        val floats = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        val half = floats.remaining() / 2
        return Stereo(FloatArray(half).also { floats.get(it) }, FloatArray(half).also { floats.get(it) })
    }

    /** How far the difference lies below the expected signal. */
    private fun ratio(expected: FloatArray, found: FloatArray): Double {
        assertTrue(expected.size == found.size)
        var signal = 0.0
        var difference = 0.0
        for (i in expected.indices) {
            signal += expected[i] * expected[i].toDouble()
            difference += (expected[i] - found[i]) * (expected[i] - found[i]).toDouble()
        }
        return 10 * log10(signal / difference)
    }
}
