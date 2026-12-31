package com.tranchihieu.offlinesing.feature.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Screen heights per second above which the direction of a swipe decides. */
private const val FLING = 0.5f

/** Share of the screen a slow drag must cover to open or close the player. */
private const val DRAG_SHARE = 0.2f

private const val OVERSHOOT = 0.03f

/** Just off closed: the player is composed, but cannot be seen yet. */
private const val SLIVER = 0.001f

/**
 * Whether the player ends up open after a drag.
 *
 * @param hidden share of the player below the screen when the finger was lifted
 * @param velocity in screen heights per second, positive downwards
 */
internal fun opensAfterDrag(wasOpen: Boolean, hidden: Float, velocity: Float): Boolean = when {
    velocity < -FLING -> true
    velocity > FLING -> false
    wasOpen -> hidden < DRAG_SHARE
    else -> hidden < 1 - DRAG_SHARE
}

/** Position of the player sheet, which follows the finger and then settles open or closed. */
@Stable
internal class SheetState(initiallyOpen: Boolean, private val scope: CoroutineScope) {
    var isOpen by mutableStateOf(initiallyOpen)
        private set

    /** 0 when the player fills the screen, 1 when it has shrunk back to its anchor. */
    var hidden by mutableFloatStateOf(if (initiallyOpen) 0f else 1f)
        private set

    /** Height of the screen in pixels. */
    var height = 1

    /** Where the bar at the bottom is, which the player shrinks back into. */
    var bar by mutableStateOf(Rect.Zero)

    /** What the player was opened from, when that was not the bar. */
    private var origin by mutableStateOf<Rect?>(null)

    val anchor: Rect get() = origin ?: bar

    /** Whether the player turns into the bar piece by piece, rather than shrinking into a row. */
    val sharing: Boolean get() = origin == null

    /** Where the pieces both players have are: on the bar counted from its corner, on the screen in full. */
    val barParts = mutableStateMapOf<Part, Rect>()
    val playerParts = mutableStateMapOf<Part, Rect>()

    /** What the places of the pieces are counted from. */
    var barContent: LayoutCoordinates? = null
    var playerContent: LayoutCoordinates? = null

    /** Pixels a finger moves to take the player from one end to the other, so that it stays under it. */
    private val travel: Float get() = bar.top.takeIf { it > 0f } ?: height.toFloat()

    private var animation: Job? = null

    fun dragBy(pixels: Float) {
        animation?.cancel()
        origin = null
        hidden = (hidden + pixels / travel).coerceIn(0f, 1f)
    }

    fun release(pixelsPerSecond: Float) {
        val opens = opensAfterDrag(isOpen, hidden, velocity = pixelsPerSecond / height)
        settle(opens, velocity = pixelsPerSecond / travel)
    }

    /** @param from what the player should grow out of, or null for the bar */
    fun open(from: Rect? = null) {
        origin = from
        settle(true)
    }

    fun close() {
        origin = null
        settle(false)
    }

    private fun settle(open: Boolean, velocity: Float = 0f) {
        isOpen = open
        animation?.cancel()
        val compose = open && hidden >= 1f
        if (compose) hidden = 1f - SLIVER
        animation = scope.launch {
            // Composing the player takes a while, which the animation must not count as time on its way.
            if (compose) repeat(2) { withFrameNanos {} }
            // Slow enough to see where the player goes, and soft, so that a flick carries through.
            val glide = spring<Float>(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow)
            animate(hidden, if (open) 0f else 1f, initialVelocity = velocity, animationSpec = glide) { value, _ ->
                // Opening may run a little past the screen and settle back.
                hidden = value.coerceIn(-OVERSHOOT, 1f)
            }
        }
    }
}

@Composable
internal fun rememberSheetState(): SheetState {
    val scope = rememberCoroutineScope()
    val saver = Saver<SheetState, Boolean>(save = { it.isOpen }, restore = { SheetState(it, scope) })
    return rememberSaveable(saver = saver) { SheetState(false, scope) }
}
