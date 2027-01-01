package com.tranchihieu.offlinesing.core.playback

/**
 * Counts who is using a shared resource. A new activity can start before the one it replaces has
 * stopped, so the resource is closed only when the last holder lets go.
 */
internal class Holders(private val open: () -> Unit, private val close: () -> Unit) {
    private var count = 0

    fun acquire() {
        count++
        open()
    }

    fun release() {
        if (count == 0) return
        count--
        if (count == 0) close()
    }
}
