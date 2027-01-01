package com.tranchihieu.offlinesing.separation

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

private val directory = File("models")

class SegmentsTest {

    @Test
    fun `pieces cover the whole piece in order and unchanged`() {
        val total = 300_000
        val song = Stereo(FloatArray(total) { it % 1000 / 1000f }, FloatArray(total) { -(it % 777) / 777f })
        // A separator that returns its input makes any gap, repeat or shift show.
        val echo = object : VocalSeparator() {
            override fun vocals(mix: Stereo) = mix
            override fun close() = Unit
        }
        val mixed = mutableListOf<Float>()
        val voiced = mutableListOf<Float>()
        echo.separateInSegments(
            segmentSize = 100_000,
            total = total,
            read = { from, length ->
                Stereo(song.left.copyOfRange(from, from + length), song.right.copyOfRange(from, from + length))
            },
        ) { mix, voice ->
            mixed += mix.left.asList()
            voiced += voice.left.asList()
        }

        assertArrayEquals(song.left, mixed.toFloatArray(), 0f)
        assertArrayEquals(song.left, voiced.toFloatArray(), 1e-6f)
    }

    @Test
    fun `pieces asked for in any order land where they belong`() {
        val total = 300_000
        val song = Stereo(FloatArray(total) { it % 1000 / 1000f }, FloatArray(total) { -(it % 777) / 777f })
        val echo = object : VocalSeparator() {
            override fun vocals(mix: Stereo) = mix
            override fun close() = Unit
        }
        val segmenter = Segmenter(echo, segmentSize = 100_000, total = total) { from, length ->
            Stereo(song.left.copyOfRange(from, from + length), song.right.copyOfRange(from, from + length))
        }
        val step = segmentStep(100_000)
        assertEquals((total + step - 1) / step, segmenter.count)

        var covered = 0
        // As after a seek into the middle: on from there, then what was left behind.
        for (index in listOf(3, 4, 5, 0, 1, 2)) {
            val piece = segmenter.piece(index)
            assertEquals(index * step, piece.start)
            assertArrayEquals(
                song.left.copyOfRange(piece.start, piece.start + piece.voice.size),
                piece.voice.left,
                1e-6f,
            )
            covered += piece.mix.size
        }
        assertEquals(total, covered)
    }

    @Test
    fun `spleeter in segments stays close to the whole`() = assertClose(Model.SPLEETER)

    @Test
    fun `mdx in segments stays close to the whole`() = assertClose(Model.MDX_9482)

    private fun assertClose(model: Model) {
        val input = File(directory, "reference_input.f32")
        assumeTrue("no reference files", input.exists())
        val floats = ByteBuffer.wrap(input.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        val half = floats.remaining() / 2
        val mix = Stereo(FloatArray(half).also { floats.get(it) }, FloatArray(half).also { floats.get(it) })

        model.open(directory, threads = 4).use { separator ->
            val whole = separator.vocals(mix)
            val pieces = mutableListOf<Float>()
            separator.separateInSegments(
                segmentSize = model.segmentSize,
                total = mix.size,
                read = { from, length ->
                    Stereo(mix.left.copyOfRange(from, from + length), mix.right.copyOfRange(from, from + length))
                },
            ) { _, voice -> pieces += voice.left.asList() }

            var signal = 0.0
            var difference = 0.0
            for (i in whole.left.indices) {
                signal += whole.left[i] * whole.left[i].toDouble()
                difference += (whole.left[i] - pieces[i]) * (whole.left[i] - pieces[i]).toDouble()
            }
            val ratio = 10 * log10(signal / difference)
            println("${model.key}: segments against whole $ratio dB")
            // The models answer differently, by about this much, when the same audio merely starts
            // a few seconds later. Gaps or shifts would show far below it.
            assertTrue("only $ratio dB", ratio > 15)
        }
    }
}
