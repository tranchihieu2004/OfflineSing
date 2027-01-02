package com.tranchihieu.offlinesing.core.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// How often the song is checked against what is ready of its voice.
private const val GATE_MS = 100L

/**
 * Has the voice made for the song in the player, and then for the one after it. It only watches
 * the player, which goes on playing the songs' own files, and holds it back while a slow model gets
 * ahead. It runs on the player's thread.
 */
@OptIn(UnstableApi::class)
internal class KaraokeDirector(private val player: Player, private val karaoke: Karaoke) {
    private data class Song(val id: Long, val version: Long, val uri: Uri)

    private data class Around(val current: Song?, val next: Song?)

    private data class Plan(val active: Boolean, val model: String, val retry: Int)

    private val around = MutableStateFlow(Around(null, null))

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            around.value = read()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            val song = newPosition.mediaItem?.songId ?: return
            karaoke.want(song, newPosition.positionMs)
        }
    }

    // Whether the song is paused for its voice to get ahead of it.
    private var held = false

    /** Pauses a song that would run past what is ready of its voice, and goes on when it will not. */
    private fun gate() {
        val item = player.currentMediaItem
        val supply = item?.let {
            val duration = player.duration.takeIf { ms -> ms != C.TIME_UNSET } ?: it.mediaMetadata.durationMs ?: 0
            karaoke.supply(it.songId, player.currentPosition, duration)
        }
        if (held) {
            when {
                // Let go from outside: the song stays as it is.
                karaoke.holding.value == null -> held = false

                // Play was pressed, here or on a headset: decided again below.
                player.playWhenReady -> letGo(resume = false)

                supply == null || supply.ready >= supply.resume -> letGo(resume = true)

                else -> karaoke.hold(supply.secondsToGo)
            }
        }
        // Playing on with less voice than is needed would put the original out for a while, and back again
        // when the next piece comes. So the song waits until the voice is there.
        if (!held && supply != null && player.playWhenReady && supply.ready < supply.needed) {
            held = true
            player.pause()
            karaoke.hold(supply.secondsToGo)
        }
    }

    private fun letGo(resume: Boolean) {
        held = false
        karaoke.hold(null)
        if (resume) player.play()
    }

    /** Works until cancelled. */
    suspend fun run() {
        player.addListener(listener)
        around.value = read()
        try {
            val plan = karaoke.settings
                .map { Plan(it.enabled || (it.prepareAhead && !it.switchedOff), it.model.key, it.retry) }
                .distinctUntilChanged()
            coroutineScope {
                launch {
                    while (true) {
                        delay(GATE_MS)
                        gate()
                    }
                }
                // Work is planned again when songs chosen from the library start or stop, so the song played
                // ahead goes on once they are done.
                combine(around, plan, karaoke.chosenRunning) { around, plan, _ -> Pair(around, plan) }
                    .collectLatest { (around, plan) -> work(around, plan) }
            }
        } finally {
            if (held) letGo(resume = false)
            player.removeListener(listener)
        }
    }

    private suspend fun work(around: Around, plan: Plan) {
        val current = around.current
        if (current == null) {
            karaoke.keep(emptySet())
            return
        }
        val next = around.next?.takeIf { it.id != current.id }
        // What has been made stays at hand while nothing more is wanted: switching on again is instant.
        karaoke.keep(setOfNotNull(current.id, next?.id))
        if (!plan.active) return
        // The model chosen in settings takes over from the next song on, not in the middle of one.
        val model = karaoke.settings.value.model
        karaoke.prepare(current.id, current.version, current.uri, karaoke.modelOf(current.id) ?: model, player.currentPosition)
        if (next != null) karaoke.prepare(next.id, next.version, next.uri, model, fromMs = 0, background = true)
    }

    private fun read(): Around {
        val next = player.nextMediaItemIndex
        return Around(
            current = player.currentMediaItem?.let { song(it.songId, it.artVersion, it.fileUri) },
            next = if (next == C.INDEX_UNSET) {
                null
            } else {
                player.getMediaItemAt(next).let { song(it.songId, it.artVersion, it.fileUri) }
            },
        )
    }

    private fun song(id: Long, version: Long, uri: Uri?) = uri?.let { Song(id, version, it) }
}
