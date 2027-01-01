package com.tranchihieu.offlinesing.core.playback

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val RATE = 44_100

private fun buffer(bytes: Int): ByteBuffer = ByteBuffer.allocate(bytes).order(ByteOrder.nativeOrder())

private fun noise(seed: Int, frames: Int): ByteBuffer {
    val random = Random(seed)
    val data = buffer(frames * FRAME_BYTES)
    repeat(frames * 2) { data.putShort(it * 2, random.nextInt(-8_000, 8_000).toShort()) }
    return data
}

private fun track(id: Long, mix: ByteBuffer, step: Int = 10_000) = VoiceTrack(
    id, "test", RATE, mix.capacity() / FRAME_BYTES, mix, buffer(mix.capacity()), step,
)

/** What the player would hand over: [frames] of the song from [from]. */
private fun heard(song: ByteBuffer, from: Int, frames: Int = 1_024): Pcm {
    val data = buffer(frames * FRAME_BYTES)
    for (i in 0 until frames * FRAME_BYTES) data.put(i, song.get(from * FRAME_BYTES + i))
    return Pcm(data, 0, 2, frames)
}

class VoiceSyncTest {
    private val song = noise(1, RATE * 3)
    private val other = noise(2, RATE * 3)

    @Test
    fun `audio is found to the frame near where it was expected`() {
        val sync = VoiceSync()
        val track = track(1, song)
        assertTrue(sync.find(heard(song, 50_123), listOf(track to 50_000), reach = RATE))
        assertEquals(50_123, sync.position)
        sync.advance(1_024)
        assertTrue(sync.holds(heard(song, 50_123 + 1_024)))
        // One frame out is not the same audio.
        assertFalse(sync.holds(heard(song, 50_123 + 1_025)))
    }

    @Test
    fun `the right one of two songs is picked`() {
        val sync = VoiceSync()
        val first = track(1, song)
        val second = track(2, other)
        assertTrue(sync.find(heard(other, 300), listOf(first to 0, second to 0), reach = 2_000))
        assertEquals(second, sync.track)
        assertEquals(300, sync.position)
    }

    @Test
    fun `silence and audio from elsewhere are not matched`() {
        val sync = VoiceSync()
        val track = track(1, song)
        assertFalse(sync.find(heard(buffer(song.capacity()), 0), listOf(track to 0), reach = RATE))
        assertFalse(sync.find(heard(other, 0), listOf(track to 0), reach = RATE))
    }

    @Test
    fun `pieces are made from the wanted place on, then the ones before it`() {
        val track = track(1, noise(3, 45_000))
        track.want(25_000)
        val order = mutableListOf<Int>()
        while (true) {
            val piece = track.next() ?: break
            order += piece
            track.write(piece, ShortArray((track.firstFrame(piece + 1) - track.firstFrame(piece)) * 2))
        }
        assertEquals(listOf(2, 3, 4, 0, 1), order)
        assertTrue(track.complete)
    }

    @Test
    fun `while the song plays, what it will have passed is left for later`() {
        // 10 pieces of 10 000 frames.
        val track = track(1, noise(4, 100_000))
        track.heard(20_500, now = 1_000)
        assertEquals(4, track.next(lead = 25_000, now = 2_000))
        // No longer heard: paused, so there is time for the piece under the needle.
        assertEquals(2, track.next(lead = 25_000, now = 2_000_000_000))
    }

    @Test
    fun `a model slower than the song still gets ahead of it`() {
        val track = track(1, noise(5, 400_000))
        // A piece of 10 000 frames takes as long as the song takes to play 10 400.
        val cost = 10_400
        var position = 0
        var made = 0
        var ready = 0
        while (position < 300_000) {
            track.heard(position, now = 1_000)
            val piece = track.next(lead = cost, now = 2_000) ?: break
            position += cost
            track.write(piece, ShortArray((track.firstFrame(piece + 1) - track.firstFrame(piece)) * 2))
            made++
            // Heard at least in part, if the song has not run past it.
            if (track.firstFrame(piece + 1) > position) ready++
        }
        assertEquals(made, ready)
    }

    @Test
    fun `at another rate every frame belongs to one piece`() {
        val mix = buffer(48_000 * FRAME_BYTES)
        val track = VoiceTrack(1, "test", 48_000, 48_000, mix, buffer(mix.capacity()), step = 10_000)
        for (frame in 0 until track.frames) {
            val piece = track.piece(frame)
            assertTrue(frame >= track.firstFrame(piece) && frame < track.firstFrame(piece + 1))
        }
    }
}
