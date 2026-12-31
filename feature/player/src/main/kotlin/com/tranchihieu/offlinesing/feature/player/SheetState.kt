package com.tranchihieu.offlinesing.feature.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Screen heights per second above which the direction of a swipe decides. */
private const val FLING = 0.5f

/** Share of the screen a slow drag must cover to open or close the player. */
private const val DRAG_SHARE = 0.2f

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

    /** 0 when the player fills the screen, 1 when it is entirely below it. */
    var hidden by mutableFloatStateOf(if (initiallyOpen) 0f else 1f)
        private set

    /** Height of the screen in pixels. */
    var height = 1

    private var animation: Job? = null

    fun dragBy(pixels: Float) {
        animation?.cancel()
        hidden = (hidden + pixels / height).coerceIn(0f, 1f)
    }

    fun release(pixelsPerSecond: Float) {
        val velocity = pixelsPerSecond / height
        settle(opensAfterDrag(isOpen, hidden, velocity), velocity)
    }

    fun open() = settle(true)

    fun close() = settle(false)

    private fun settle(open: Boolean, velocity: Float = 0f) {
        isOpen = open
        animation?.cancel()
        animation = scope.launch {
            // Softer than the default, so that a flick carries through like something with weight.
            val glide = spring<Float>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
            animate(hidden, if (open) 0f else 1f, initialVelocity = velocity, animationSpec = glide) { value, _ ->
                hidden = value.coerceIn(0f, 1f)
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
