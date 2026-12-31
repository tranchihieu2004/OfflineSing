package com.tranchihieu.offlinesing.feature.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.positionChange

/**
 * Where a held drag across the bar has moved to. A drag as long as the bar covers the whole song,
 * counted from where the song was when the finger settled.
 *
 * @param draggedPx distance moved since the hold began, positive to the right
 */
internal fun scrubTarget(fromMs: Long, draggedPx: Float, widthPx: Int, durationMs: Long): Long {
    if (widthPx <= 0) return fromMs
    val moved = (draggedPx.toDouble() / widthPx * durationMs).toLong()
    return (fromMs + moved).coerceIn(0, durationMs.coerceAtLeast(0))
}

/**
 * A finger that rests and then slides sideways. One that moves off before the hold takes effect is
 * doing something else, such as pulling the bar or swiping the player open, and is left alone.
 *
 * @param onSlide the distance moved since the previous call, and the width of the element
 */
internal suspend fun PointerInputScope.detectHoldAndSlide(
    onHold: () -> Unit,
    onSlide: (Float, Int) -> Unit,
    onRelease: () -> Unit,
    onCancel: () -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var pulling = false
        var lifted = false
        fun PointerInputChange.follow() {
            pulling = pulling || (position - down.position).getDistance() > viewConfiguration.touchSlop
            lifted = !pressed
            // A finger that travelled was not tapping, so its lift must not open anything.
            if (pulling && changedToUp()) consume()
        }
        val settled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            do {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                val taken = change.isConsumed
                change.follow()
            } while (!lifted && !pulling && !taken)
            true
        }
        // Only a finger still resting when the time is up counts as a hold.
        if (settled != null) {
            while (pulling && !lifted) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                change.follow()
            }
            return@awaitEachGesture
        }

        onHold()
        val finished = drag(down.id) { change ->
            onSlide(change.positionChange().x, size.width)
            change.consume()
        }
        if (finished) {
            // Taking the lift keeps it from counting as a tap as well.
            currentEvent.changes.forEach { if (it.changedToUp()) it.consume() }
            onRelease()
        } else {
            onCancel()
        }
    }
}
