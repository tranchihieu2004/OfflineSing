package com.tranchihieu.offlinesing.feature.player

/**
 * A screen's one hold on a shared connection. It is taken while the screen shows, and kept while
 * the screen is only being recreated, as on rotation, so that nothing is lost in between.
 */
internal class ScreenHold(private val acquire: () -> Unit, private val release: () -> Unit) {
    private var held = false

    fun shown() {
        if (held) return
        held = true
        acquire()
    }

    fun hidden(recreating: Boolean) {
        if (!recreating) drop()
    }

    fun drop() {
        if (!held) return
        held = false
        release()
    }
}
