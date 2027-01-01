package com.tranchihieu.offlinesing.feature.player

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val FRAME = 1f / 60

class TurntableMotionTest {

    private fun needleRadius(progress: Float): Float {
        val radians = Math.toRadians(armDegrees(progress).toDouble())
        val x = PIVOT_X + ARM_LENGTH * cos(radians).toFloat()
        val y = PIVOT_Y + ARM_LENGTH * sin(radians).toFloat()
        return hypot(x - RECORD_X, y - RECORD_Y)
    }

    private fun TurntableMotion.run(seconds: Float, playing: Boolean, progress: Float) {
        repeat((seconds / FRAME).toInt()) { step(FRAME, playing, progress) }
    }

    @Test
    fun needleTravelsFromTheRimToTheLabel() {
        assertEquals(FIRST_GROOVE, needleRadius(0f), 0.001f)
        assertEquals((FIRST_GROOVE + LAST_GROOVE) / 2, needleRadius(0.5f), 0.001f)
        assertEquals(LAST_GROOVE, needleRadius(1f), 0.001f)
        assertTrue(LAST_GROOVE > LABEL_RADIUS)
    }

    @Test
    fun pausingRaisesTheNeedleAndStopsTheRecord() {
        val motion = TurntableMotion(playing = true, progress = 0.3f)

        motion.run(seconds = 2f, playing = false, progress = 0.3f)

        assertEquals(1f, motion.lift, 0f)
        assertEquals(0.3f, motion.needle, 0f)
        assertTrue(motion.isSettled(playing = false, progress = 0.3f))
    }

    @Test
    fun needleStaysDownDuringNormalPlayback() {
        val motion = TurntableMotion(playing = true, progress = 0.3f)

        motion.run(seconds = 0.2f, playing = true, progress = 0.301f)

        assertEquals(0f, motion.lift, 0f)
        assertEquals(0.301f, motion.needle, 0f)
    }

    @Test
    fun aJumpRaisesTheNeedleBeforeMovingItAndLowersItAfter() {
        val motion = TurntableMotion(playing = true, progress = 0.9f)

        motion.step(FRAME, playing = true, progress = 0f)
        assertTrue(motion.lift > 0f)
        assertEquals(0.9f, motion.needle, 0f)

        motion.run(seconds = 2f, playing = true, progress = 0f)
        assertEquals(0f, motion.needle, 0f)
        assertEquals(0f, motion.lift, 0f)
    }

    /** Drags the position on a little every frame, too little at a time to count as a jump. */
    private fun TurntableMotion.dragSlowly(from: Float, frames: Int): Float {
        var progress = from
        repeat(frames) {
            progress += 0.001f
            step(FRAME, playing = true, progress = progress, seeking = true)
        }
        return progress
    }

    @Test
    fun aSlowDragRaisesTheNeedleAndCarriesItAlong() {
        val motion = TurntableMotion(playing = true, progress = 0.3f)

        val reached = motion.dragSlowly(from = 0.3f, frames = 60)

        assertEquals(1f, motion.lift, 0f)
        assertEquals(reached, motion.needle, 0.0001f)
    }

    @Test
    fun theNeedleDoesNotCrossTheRecordBeforeItIsRaised() {
        val motion = TurntableMotion(playing = true, progress = 0.3f)

        motion.dragSlowly(from = 0.3f, frames = 3)

        assertTrue(motion.lift > 0f && motion.lift < 1f)
        assertEquals(0.3f, motion.needle, 0f)
    }

    @Test
    fun theNeedleStaysRaisedWhileHeldAndComesDownOnRelease() {
        val motion = TurntableMotion(playing = true, progress = 0.3f)

        repeat(60) { motion.step(FRAME, playing = true, progress = 0.3f, seeking = true) }
        assertEquals(1f, motion.lift, 0f)

        motion.run(seconds = 1f, playing = true, progress = 0.3f)
        assertEquals(0f, motion.lift, 0f)
    }

    @Test
    fun recordTurnsOnlyWhilePlayingOrSlowingDown() {
        val motion = TurntableMotion(playing = false, progress = 0f)
        motion.run(seconds = 1f, playing = false, progress = 0f)
        assertEquals(0f, motion.recordDegrees, 0f)

        motion.run(seconds = 1f, playing = true, progress = 0f)
        assertTrue(motion.recordDegrees > 0f)
    }
}
