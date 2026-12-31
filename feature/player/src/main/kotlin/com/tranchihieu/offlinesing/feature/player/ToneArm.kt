package com.tranchihieu.offlinesing.feature.player

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/*
 * The arm is drawn as seen by a camera tilted slightly over the turntable. It hinges at the pivot:
 * the higher a point is, the further up the screen and the larger it appears, and the further its
 * shadow falls from it. Distances are shares of the side of the turntable.
 */

/** Height of the needle above the record when the arm is fully raised. */
private const val TIP_HEIGHT = 0.11f

private const val SCREEN_RISE = 0.75f
private const val SHADOW_X = -0.70f
private const val SHADOW_Y = 0.45f
private const val PERSPECTIVE = 3.5f

private const val NECK = ARM_LENGTH - 0.085f
private const val WEIGHT_END = -0.095f
private const val WEIGHT_START = -0.040f

/** Where one point of the arm and its shadow appear, and how much perspective enlarges it. */
internal data class ArmPoint(val x: Float, val y: Float, val shadowX: Float, val shadowY: Float, val scale: Float)

/**
 * @param distance along the arm from the pivot, negative towards the counterweight
 * @param degrees direction of the arm, clockwise from the right
 * @param lift 0 with the needle in the groove, 1 fully raised
 */
internal fun armPoint(distance: Float, degrees: Float, lift: Float): ArmPoint {
    val radians = Math.toRadians(degrees.toDouble())
    val x = PIVOT_X + distance * cos(radians).toFloat()
    val y = PIVOT_Y + distance * sin(radians).toFloat()
    val height = TIP_HEIGHT * lift * distance / ARM_LENGTH
    return ArmPoint(
        x = x,
        y = y - height * SCREEN_RISE,
        shadowX = x + height * SHADOW_X,
        shadowY = y + height * SHADOW_Y,
        scale = 1f + height * PERSPECTIVE,
    )
}

private val METAL = Color(0xFFC3C7CF)
private val SHINE = Color(0xFFF4F6FA)
private val DARK_METAL = Color(0xFF6E727A)
private val HEADSHELL = Color(0xFF2F3238)

internal fun DrawScope.drawToneArm(degrees: Float, lift: Float) {
    val side = size.width
    fun point(distance: Float) = armPoint(distance, degrees, lift)
    val pivot = point(0f)
    val neck = point(NECK)
    val tip = point(ARM_LENGTH)
    val center = Offset(side * pivot.x, side * pivot.y)

    drawCircle(
        brush = Brush.radialGradient(listOf(METAL, DARK_METAL), center, side * 0.09f),
        radius = side * 0.075f,
        center = center,
    )

    val shadow = Color.Black.copy(alpha = 0.40f - 0.12f * lift)
    val contact = Offset(side * 0.005f, side * 0.007f)
    fun shadowOf(point: ArmPoint) = Offset(side * point.shadowX, side * point.shadowY) + contact
    drawTube(shadow, shadowOf(point(0f)), shadowOf(neck), side * 0.020f, side * 0.020f)
    drawTube(shadow, shadowOf(neck), shadowOf(tip), side * 0.046f, side * 0.046f)

    fun on(point: ArmPoint) = Offset(side * point.x, side * point.y)
    fun part(color: Color, from: ArmPoint, to: ArmPoint, width: Float) =
        drawTube(color, on(from), on(to), side * width * from.scale, side * width * to.scale)

    part(METAL, point(WEIGHT_END), neck, 0.022f)
    part(SHINE, point(WEIGHT_START), neck, 0.006f)
    part(DARK_METAL, point(WEIGHT_END), point(WEIGHT_START), 0.058f)
    part(HEADSHELL, neck, tip, 0.048f)
    part(METAL, neck, point(NECK + 0.018f), 0.050f)
    part(DARK_METAL, point(NECK + 0.030f), point(ARM_LENGTH - 0.008f), 0.012f)

    drawCircle(
        brush = Brush.radialGradient(listOf(SHINE, DARK_METAL), center - Offset(side * 0.01f, side * 0.01f), side * 0.055f),
        radius = side * 0.036f,
        center = center,
    )
    drawCircle(DARK_METAL, side * 0.012f, center)
}

/** A straight part of the arm, which may be wider at one end than at the other. */
private fun DrawScope.drawTube(color: Color, from: Offset, to: Offset, fromWidth: Float, toWidth: Float) {
    val length = hypot(to.x - from.x, to.y - from.y)
    if (length == 0f) return
    val across = Offset(-(to.y - from.y) / length, (to.x - from.x) / length)
    val path = Path().apply {
        val corners = listOf(
            from + across * (fromWidth / 2),
            to + across * (toWidth / 2),
            to - across * (toWidth / 2),
            from - across * (fromWidth / 2),
        )
        moveTo(corners.first().x, corners.first().y)
        corners.drop(1).forEach { lineTo(it.x, it.y) }
        close()
    }
    drawPath(path, color)
}
