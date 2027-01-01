package com.tranchihieu.offlinesing.core.playback

// Voice kept in hand beyond what the sums ask for.
private const val SPARE_S = 0.5

// A model does not take the same time for every piece.
private const val MARGIN = 1.1

/** With less than this much voice ready ahead, a song that has to wait for its model is held. */
internal const val STARVED_S = 0.4

/**
 * How many seconds of voice have to be ready before a song with [left] seconds to go can start and
 * not run out. The model takes [speed] seconds for a second of song, in pieces of [piece] seconds:
 * the next piece has to be done before the ready voice is used up, and a model slower than the song
 * needs a head start of everything it will fall behind by. Pieces are made whole, the last one too.
 */
internal fun voiceNeeded(left: Double, speed: Double, piece: Double): Double {
    val slow = speed * MARGIN
    // The last piece to be made is done after left + piece seconds of work at the latest.
    val head = if (slow > 1) (left + piece) * (1 - 1 / slow) + piece / slow else slow * piece
    return minOf(left, head + SPARE_S)
}

/**
 * Seconds until [short] seconds more of voice are made. A piece already [spent] seconds under way
 * counts for what it has left, if it is the first of those wanted; any other has to be finished
 * before they are begun.
 *
 * @param spent null when the model is idle
 */
internal fun secondsToMake(short: Double, speed: Double, piece: Double, spent: Double?, wanted: Boolean): Double {
    val cost = speed * piece
    val pieces = kotlin.math.ceil(short / piece).coerceAtLeast(1.0)
    return when {
        spent == null -> pieces * cost
        wanted -> pieces * cost - minOf(spent, cost)
        else -> pieces * cost + maxOf(cost - spent, 0.0)
    }
}

/** What is ready of the voice of the song about to be heard, and what ought to be. */
internal data class Supply(val ready: Double, val needed: Double, val secondsToGo: Int)
