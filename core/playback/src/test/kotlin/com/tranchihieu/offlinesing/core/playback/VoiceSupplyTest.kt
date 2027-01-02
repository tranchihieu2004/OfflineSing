package com.tranchihieu.offlinesing.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val PIECE = 4.8

class VoiceSupplyTest {
    /** Plays a song of [left] seconds from the moment [ready] seconds of it have their voice. */
    private fun runsOut(left: Double, speed: Double, ready: Double): Boolean {
        var made = ready
        var played = 0.0
        while (played < left) {
            if (made >= left) return false
            // One more piece is made while the song plays on.
            played += PIECE * speed
            if (played >= made) return true
            made += PIECE
        }
        return false
    }

    @Test
    fun `a song started with what is asked for never runs out`() {
        for (speed in listOf(0.7, 0.95, 1.0, 1.05, 1.3, 2.0)) {
            for (left in listOf(3.0, 9.7, 30.0, 33.7, 240.0, 1_600.0)) {
                val needed = voiceNeeded(left, speed, PIECE)
                assertTrue("more than the song", needed <= left)
                // Whole pieces are what gets made.
                val ready = minOf(left, kotlin.math.ceil(needed / PIECE) * PIECE)
                assertTrue("speed $speed, $left s left", !runsOut(left, speed, ready))
            }
        }
    }

    @Test
    fun `the wait counts the piece under way`() {
        // Two pieces of 3.6 seconds each.
        assertEquals(7.2, secondsToMake(6.0, 0.75, PIECE, spent = null, wanted = false), 1e-9)
        // One of the two is half made.
        assertEquals(5.4, secondsToMake(6.0, 0.75, PIECE, spent = 1.8, wanted = true), 1e-9)
        // The model is busy with some other place, which it has to finish first.
        assertEquals(9.0, secondsToMake(6.0, 0.75, PIECE, spent = 1.8, wanted = false), 1e-9)
    }

    @Test
    fun `nothing left to make takes no time`() {
        assertEquals(0.0, secondsToMake(0.0, 1.09, PIECE, spent = null, wanted = false), 1e-9)
        assertEquals(0.0, secondsToMake(0.0, 1.09, PIECE, spent = 2.0, wanted = true), 1e-9)
    }

    @Test
    fun `the wait counts down without going up, and reads zero only when the song goes on`() {
        for (speed in listOf(0.5, 0.9, 1.09, 1.3, 2.0)) {
            for (left in listOf(12.0, 30.0, 240.0)) {
                val needed = voiceNeeded(left, speed, PIECE)
                // The director lets a held song go on once this much voice is ready.
                val goOn = minOf(needed + RESUME_AHEAD_S, left)
                val resume = voiceToResume(needed, left)
                assertEquals("speed $speed, $left s", goOn, resume, 1e-9)
                val cost = speed * PIECE
                val shown = mutableListOf<Double>()
                var ready = 0.0
                while (ready < goOn) {
                    // The piece under way, sampled from its start to its end.
                    for (part in 0..3) {
                        shown += secondsToMake(resume - ready, speed, PIECE, spent = cost * part / 4, wanted = true)
                    }
                    ready += PIECE
                }
                shown += secondsToMake(resume - ready, speed, PIECE, spent = null, wanted = false)
                assertTrue("speed $speed, $left s: $shown", shown.zipWithNext().all { (before, after) -> after <= before + 1e-9 })
                assertTrue("reads zero before the song goes on: $shown", shown.dropLast(1).all { it > 0.0 })
                assertEquals(0.0, shown.last(), 1e-9)
            }
        }
    }

    @Test
    fun `a model faster than the song only asks for its next piece`() {
        assertEquals(0.7 * 1.1 * PIECE + 0.5, voiceNeeded(240.0, 0.7, PIECE), 1e-9)
    }

    @Test
    fun `a model a little slower than the song asks for a short head start`() {
        // Behind by about 240 * (1 - 1 / 1.155) seconds, and a piece.
        assertEquals(37.5, voiceNeeded(240.0, 1.05, PIECE), 0.1)
    }
}
