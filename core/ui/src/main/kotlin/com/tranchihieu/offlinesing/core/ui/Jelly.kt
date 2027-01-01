package com.tranchihieu.offlinesing.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** The furthest a pane can be pulled from its place. */
private val REACH = 8.dp

/** How much a pane sinks under a finger, and how much it stretches when pulled all the way. */
private const val PRESS_SINK = 0.015f
private const val STRETCH = 0.012f

/** How far something follows a finger that pulled [distance]: freely at first, never past [limit]. */
internal fun rubberBand(distance: Float, limit: Float): Float =
    if (limit <= 0f) 0f else limit * distance / (limit + abs(distance))

/** How far a pane is pulled from its place and how deeply it is pressed. */
@Stable
class Jelly {
    internal val x = Animatable(0f)
    internal val y = Animatable(0f)
    internal val press = Animatable(0f)
}

/** The give of a glass pane, or null outside the liquid glass theme. */
@Composable
fun rememberJelly(): Jelly? {
    val glass = LocalGlassBase.current != null
    return remember(glass) { if (glass) Jelly() else null }
}

/**
 * Lets an element sink under a finger, stretch after it and wobble back. It only watches: taps,
 * sliders and swipes work as before, and a movement that one of them takes is not followed.
 */
fun Modifier.jelly(jelly: Jelly?): Modifier = if (jelly == null) {
    this
} else {
    pointerInput(jelly) {
        val reach = REACH.toPx()
        val follow = spring<Float>(stiffness = Spring.StiffnessMedium)
        val wobble = spring<Float>(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow)
        coroutineScope {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                launch { jelly.press.animateTo(1f, follow) }
                var pulled = Offset.Zero
                do {
                    // The last pass, after everything that could claim the movement has seen it.
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    pulled += change.positionChange()
                    val to = Offset(rubberBand(pulled.x, reach), rubberBand(pulled.y, reach))
                    launch { jelly.x.snapTo(to.x) }
                    launch { jelly.y.snapTo(to.y) }
                } while (change.pressed)
                launch { jelly.press.animateTo(0f, wobble) }
                launch { jelly.x.animateTo(0f, wobble) }
                launch { jelly.y.animateTo(0f, wobble) }
            }
        }
    }.offset {
        // Moved by layout rather than by the layer, so that the glass knows where it is now.
        IntOffset(jelly.x.value.roundToInt(), jelly.y.value.roundToInt())
    }.graphicsLayer {
        val reach = REACH.toPx()
        val acrossShare = abs(jelly.x.value) / reach
        val downShare = abs(jelly.y.value) / reach
        val sunk = 1f - PRESS_SINK * jelly.press.value
        // Longer the way it is pulled, thinner the other way.
        scaleX = sunk * (1f + STRETCH * (acrossShare - downShare / 2))
        scaleY = sunk * (1f + STRETCH * (downShare - acrossShare / 2))
    }
}
