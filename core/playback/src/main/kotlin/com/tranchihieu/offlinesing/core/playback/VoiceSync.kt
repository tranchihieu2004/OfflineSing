package com.tranchihieu.offlinesing.core.playback

import java.nio.ByteBuffer
import kotlin.math.abs

private const val PROBES = 64
private const val ANCHOR_FRAMES = 64

// Quieter than this on average, a stretch says too little about where it is from.
private const val QUIET = 32

// How far two decodings of the same sample may differ, besides a share of its size.
private const val ROUNDING = 4

// A sixty-fourth of the size where the decodings agree. A decoder that has just been sought, or
// that fills in noise of its own, gets a quarter.
private const val EXACT = 6
private const val ROUGH = 2

// How far from the expected frame a rough match is looked for: a seek lands within this.
private const val ROUGH_REACH = 8_192

/** 16 bit audio on its way out: [frames] frames of [channels] channels from byte [start]. */
internal class Pcm(private val data: ByteBuffer, private val start: Int, val channels: Int, val frames: Int) {
    fun sample(frame: Int, channel: Int): Int = data.getShort(start + (frame * channels + channel) * 2).toInt()
}

/**
 * Finds which frame of which track the audio on its way out is, by comparing samples. A voice can
 * only be subtracted where this is known to the sample.
 */
internal class VoiceSync {
    var track: VoiceTrack? = null
        private set

    /** The frame of [track] that the next audio starts at. */
    var position = 0
        private set

    fun drop() {
        track = null
    }

    fun advance(frames: Int) {
        position += frames
    }

    fun isQuiet(pcm: Pcm): Boolean = anchor(pcm) < 0

    /** Whether [pcm] still is what is expected at [position]. */
    fun holds(pcm: Pcm): Boolean = track?.let { difference(pcm, it, position, ROUGH) <= 0 } == true

    /**
     * Looks for [pcm] in each candidate, a track and the frame it should start at, as far as
     * [reach] frames to either side.
     */
    fun find(pcm: Pcm, candidates: List<Pair<VoiceTrack, Int>>, reach: Int): Boolean {
        val anchor = anchor(pcm)
        if (anchor < 0) return false
        for ((candidate, expected) in candidates) {
            var distance = 0
            while (distance <= reach) {
                for (shift in if (distance == 0) intArrayOf(0) else intArrayOf(distance, -distance)) {
                    val start = expected + shift
                    if (anchored(pcm, candidate, start, anchor) && difference(pcm, candidate, start, EXACT) <= 0) {
                        track = candidate
                        position = start
                        return true
                    }
                }
                distance++
            }
        }
        return findRough(pcm, candidates, reach)
    }

    /**
     * Where nothing matches to the sample, the frame that differs least, if it differs little. The
     * least is taken, not the first that will do: one frame off also differs only a little.
     */
    private fun findRough(pcm: Pcm, candidates: List<Pair<VoiceTrack, Int>>, reach: Int): Boolean {
        val span = minOf(reach, ROUGH_REACH)
        var best = 1
        for ((candidate, expected) in candidates.distinct()) {
            // Only where the audio lies wholly inside the song: a few samples match by chance.
            val first = maxOf(0, expected - span)
            val last = minOf(candidate.frames - pcm.frames, expected + span)
            for (start in first..last) {
                val difference = difference(pcm, candidate, start, ROUGH, limit = best)
                if (difference < best) {
                    best = difference
                    track = candidate
                    position = start
                }
            }
        }
        return best <= 0
    }

    /** The loudest short stretch of [pcm], or -1 when all of it is too quiet. */
    private fun anchor(pcm: Pcm): Int {
        var best = -1
        var loudest = QUIET * ANCHOR_FRAMES
        var at = 0
        while (at + ANCHOR_FRAMES <= pcm.frames) {
            var sum = 0
            for (i in at until at + ANCHOR_FRAMES) sum += abs(pcm.sample(i, 0))
            if (sum > loudest) {
                loudest = sum
                best = at
            }
            at += ANCHOR_FRAMES
        }
        return best
    }

    /** A quick look that gives up at the first sign of a mismatch. */
    private fun anchored(pcm: Pcm, candidate: VoiceTrack, start: Int, anchor: Int): Boolean {
        if (start + anchor < 0 || start + anchor + ANCHOR_FRAMES > candidate.frames) return false
        var spare = ROUNDING * ANCHOR_FRAMES
        for (i in anchor until anchor + ANCHOR_FRAMES) {
            val sample = pcm.sample(i, 0)
            spare += (abs(sample) shr 6) - abs(sample - candidate.mix(start + i, 0))
            if (spare < 0) return false
        }
        return true
    }

    /**
     * How far the difference between [pcm] and the track from [start] goes past what is allowed,
     * so that 0 or less is a match. Gives up, returning [limit], once it is sure to reach it.
     */
    private fun difference(pcm: Pcm, candidate: VoiceTrack, start: Int, share: Int, limit: Int = Int.MAX_VALUE): Int {
        val stride = maxOf(1, pcm.frames / PROBES)
        var allowed = 0
        var compared = 0
        for (at in 0 until pcm.frames step stride) {
            if (start + at >= 0 && start + at < candidate.frames) {
                allowed += ROUNDING + (abs(pcm.sample(at, 0)) shr share)
                compared++
            }
        }
        if (compared == 0) return Int.MAX_VALUE
        // What is allowed depends on the audio alone, so the sum of differences only grows
        // towards the limit, and most wrong places are left after a few samples.
        val most = if (limit == Int.MAX_VALUE) limit else allowed + limit
        var over = 0
        var at = 0
        while (at < pcm.frames && over < most) {
            if (start + at >= 0 && start + at < candidate.frames) {
                over += abs(pcm.sample(at, 0) - candidate.mix(start + at, 0))
            }
            at += stride
        }
        val beyond = over - allowed
        return if (beyond >= limit) limit else beyond
    }
}
