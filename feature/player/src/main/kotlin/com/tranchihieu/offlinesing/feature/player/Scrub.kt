package com.tranchihieu.offlinesing.feature.player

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
