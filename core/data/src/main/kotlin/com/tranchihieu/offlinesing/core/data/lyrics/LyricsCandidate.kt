package com.tranchihieu.offlinesing.core.data.lyrics

import kotlin.math.abs

/** A set of lyrics found online: its song, how long that song is, and the lyrics as offered. */
data class LyricsCandidate(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String?,
    val durationSec: Double,
    val synced: String?,
    val plain: String?,
) {
    /** Whether the lyrics have time stamps, which is what the player follows. */
    val hasSynced: Boolean get() = !synced.isNullOrBlank()
}

/**
 * The matches that have lyrics, synced ones first, and then those whose song is closest in length to
 * [durationSec] (any length when it is unknown).
 */
fun rankCandidates(found: List<LyricsCandidate>, durationSec: Double?): List<LyricsCandidate> =
    found
        .distinctBy { it.id }
        .filter { it.hasSynced || !it.plain.isNullOrBlank() }
        .sortedWith(
            compareBy(
                { !it.hasSynced },
                { if (durationSec == null || durationSec <= 0) 0.0 else abs(it.durationSec - durationSec) },
            ),
        )
