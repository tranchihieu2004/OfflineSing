package com.tranchihieu.offlinesing.feature.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot

/** Degrees per second: one turn in 15 s. A real record's 33 1/3 turns a minute make a picture hard to watch. */
internal const val PLAYING_SPEED = 24f
private const val SPIN_UP = PLAYING_SPEED / 0.6f
private const val SPIN_DOWN = PLAYING_SPEED / 1.2f

private const val LIFT_PER_SECOND = 4f
private const val ARM_PER_SECOND = 1.5f

/** A target further from the needle than this share of the record is a jump, not playback. */
private const val JUMP = 0.02f

/*
 * Sizes as shares of the side of the square the turntable is drawn in.
 * The needle starts near the rim and ends just outside the label.
 */
internal const val RECORD_X = 0.46f
internal const val RECORD_Y = 0.53f
internal const val RECORD_RADIUS = 0.44f
internal const val LABEL_RADIUS = RECORD_RADIUS * 0.36f
internal const val PIVOT_X = 0.90f
internal const val PIVOT_Y = 0.12f
internal const val ARM_LENGTH = 0.62f
internal const val FIRST_GROOVE = RECORD_RADIUS * 0.95f
internal const val LAST_GROOVE = RECORD_RADIUS * 0.45f

/** Direction of the tone arm, in degrees clockwise from the right, with the needle at [progress]. */
internal fun armDegrees(progress: Float): Float {
    val radius = FIRST_GROOVE + (LAST_GROOVE - FIRST_GROOVE) * progress.coerceIn(0f, 1f)
    val dx = RECORD_X - PIVOT_X
    val dy = RECORD_Y - PIVOT_Y
    val distance = hypot(dx, dy)
    // Law of cosines on the triangle of pivot, needle and centre of the record.
    val opening = acos(
        (distance * distance + ARM_LENGTH * ARM_LENGTH - radius * radius) / (2 * distance * ARM_LENGTH),
    )
    return Math.toDegrees((atan2(dy, dx) - opening).toDouble()).toFloat()
}

/**
 * How the record and the arm move. The record has inertia. The arm only crosses the record
 * while raised, and the needle is only down while the record is meant to play and nobody is
 * choosing another position.
 *
 * @param progress share of the song already played, from 0 to 1
 */
internal class TurntableMotion(playing: Boolean, progress: Float) {
    var recordDegrees by mutableFloatStateOf(0f)
        private set
    var needle by mutableFloatStateOf(progress)
        private set

    /** 0 with the needle in the groove, 1 fully raised. */
    var lift by mutableFloatStateOf(if (playing) 0f else 1f)
        private set

    private var speed = if (playing) PLAYING_SPEED else 0f

    /** Nothing will change until playback starts or the position moves. */
    fun isSettled(playing: Boolean, progress: Float): Boolean =
        !playing && speed == 0f && needle == progress && lift == 1f

    /** @param seeking the position is being dragged, however slowly, and may still change */
    fun step(seconds: Float, playing: Boolean, progress: Float, seeking: Boolean = false) {
        val acceleration = if (playing) SPIN_UP else SPIN_DOWN
        speed = approach(speed, if (playing) PLAYING_SPEED else 0f, acceleration * seconds)
        recordDegrees = (recordDegrees + speed * seconds) % 360f

        // A drag moves too little per frame to look like a jump, so it has to be told apart.
        val moving = seeking || abs(progress - needle) > JUMP
        lift = approach(lift, if (moving || !playing) 1f else 0f, LIFT_PER_SECOND * seconds)
        if (!moving || lift == 1f) needle = approach(needle, progress, ARM_PER_SECOND * seconds)
    }

    private fun approach(value: Float, target: Float, step: Float): Float =
        if (value < target) minOf(value + step, target) else maxOf(value - step, target)
}
