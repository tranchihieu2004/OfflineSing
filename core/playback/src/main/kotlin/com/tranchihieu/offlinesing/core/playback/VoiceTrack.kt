package com.tranchihieu.offlinesing.core.playback

import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicIntegerArray

internal const val MODEL_RATE = 44_100

// A song counts as playing for this long after the player last said where it is.
private const val HEARD_NANOS = 500_000_000L

/** Bytes in a frame of 16 bit stereo, which is how a song and its voice are kept. */
internal const val FRAME_BYTES = 4

/**
 * A song's own samples and its voice, frame for frame at the song's rate. The voice is filled in a
 * piece at a time while the song may already be playing.
 *
 * @param step frames of a piece at [MODEL_RATE], the rate the models work at
 */
internal class VoiceTrack(
    val songId: Long,
    val model: String,
    val rate: Int,
    val frames: Int,
    internal val mix: ByteBuffer,
    internal val voice: ByteBuffer,
    private val step: Int,
    complete: Boolean = false,
    val isInstrumental: Boolean = false,
) {
    private val pieces = piece(frames - 1) + 1
    private val done = AtomicIntegerArray(IntArray(pieces) { if (complete) 1 else 0 })

    @Volatile
    private var wanted = 0

    @Volatile
    private var heardFrame = 0

    // 0 until the song has been heard.
    @Volatile
    private var heardAt = 0L

    val complete: Boolean get() = (0 until pieces).all { done[it] != 0 }

    /** How much of the song is made, in percent. */
    val progress: Int get() = (0 until pieces).count { done[it] != 0 } * 100 / pieces

    fun piece(frame: Int): Int = (frame.toLong() * MODEL_RATE / rate / step).toInt()

    /** The first frame of [piece]; for the piece past the last, the end of the song. */
    fun firstFrame(piece: Int): Int =
        minOf(frames.toLong(), (piece.toLong() * step * rate + MODEL_RATE - 1) / MODEL_RATE).toInt()

    fun mix(frame: Int, channel: Int): Int = mix.getShort(frame * FRAME_BYTES + channel * 2).toInt()

    fun voice(frame: Int, channel: Int): Int = voice.getShort(frame * FRAME_BYTES + channel * 2).toInt()

    fun ready(frame: Int): Boolean = done[piece(frame)] != 0

    /** Has the piece holding [frame] made next. */
    fun want(frame: Int) {
        wanted = piece(frame.coerceIn(0, frames - 1))
    }

    /** How many frames from [frame] on have their voice. */
    fun readyFrom(frame: Int): Int {
        var piece = piece(frame.coerceIn(0, frames - 1))
        while (piece < pieces && done[piece] != 0) piece++
        return (firstFrame(piece) - frame).coerceAtLeast(0)
    }

    /** Has the piece holding [frame] made next, wherever the song was just heard. */
    fun seek(frame: Int) {
        want(frame)
        heardAt = 0
    }

    /** Says that [frame] is playing now, with the microphone on. */
    fun heard(frame: Int, now: Long = System.nanoTime()) {
        want(frame)
        heardFrame = frame
        heardAt = now
    }

    fun playing(now: Long = System.nanoTime()): Boolean = heardAt != 0L && now - heardAt < HEARD_NANOS

    /**
     * The piece to make now: the first one missing from the wanted place on, then any before it.
     * While the song plays, that place is [lead] frames past what is heard: a piece the song will
     * have passed by the time it is made is of no use, and making it puts the next one behind too.
     */
    fun next(lead: Int = 0, now: Long = System.nanoTime()): Int? {
        val from = if (playing(now)) piece((heardFrame + lead).coerceIn(0, frames - 1)) else wanted
        return (from until pieces).firstOrNull { done[it] == 0 } ?: (0 until from).firstOrNull { done[it] == 0 }
    }

    /** @param samples both channels of each frame of [piece] */
    fun write(piece: Int, samples: ShortArray) {
        var at = firstFrame(piece) * FRAME_BYTES
        for (sample in samples) {
            voice.putShort(at, sample)
            at += 2
        }
        // The flag is set after the samples, so whoever reads it sees them.
        done.set(piece, 1)
    }
}
