package com.tranchihieu.offlinesing.separation

// Half a second of neighbouring audio on each side, so that a segment does not start cold.
private const val CONTEXT = 22_050

// Where two segments meet, one fades into the other.
private const val FADE = 2_048

/** How many frames of a piece each segment of [segmentSize] settles. */
fun segmentStep(segmentSize: Int): Int {
    val step = segmentSize - 2 * CONTEXT
    require(step > FADE)
    return step
}

/**
 * One settled stretch: the mix from [start] and the voice in it.
 *
 * @property around the voice of the whole segment, the settled stretch and what is on either side
 * @property aroundStart the frame [around] starts at
 */
class Piece(
    val start: Int,
    val mix: Stereo,
    val voice: Stereo,
    val around: Stereo,
    val aroundStart: Int,
)

/**
 * Separates any part of a long piece, so that the part being listened to can come first.
 *
 * @param total length of the piece in frames
 * @param read returns the mix from `from`, `length` frames long
 */
class Segmenter(
    private val separator: VocalSeparator,
    segmentSize: Int,
    private val total: Int,
    private val read: (from: Int, length: Int) -> Stereo,
) {
    private val step = segmentStep(segmentSize)

    /** The number of pieces; piece `i` starts at frame `i * step`. */
    val count = (total + step - 1) / step

    private var tail: Stereo? = null
    private var tailIndex = -1

    fun piece(index: Int): Piece {
        val start = index * step
        val from = maxOf(0, start - CONTEXT)
        val to = minOf(total, start + step + CONTEXT)
        val mix = read(from, to - from)
        // A copy, because the fade below must not reach into anything the separator still holds.
        val voice = separator.vocals(mix).let { Stereo(it.left.copyOf(), it.right.copyOf()) }

        val offset = start - from
        val length = minOf(step, total - start)
        // Only the piece made just before this one has something to fade from.
        tail?.takeIf { tailIndex == index }?.let { voice.fadeInFrom(it, offset) }
        val settled = voice.slice(offset, length)

        // What this segment already heard of the next one's beginning.
        val ahead = minOf(FADE, total - start - length)
        tail = if (ahead > 0) voice.slice(offset + length, ahead) else null
        tailIndex = index + 1
        return Piece(start, mix.slice(offset, length), settled, voice, from)
    }
}

/**
 * Separates a long piece from its beginning to its end, a segment at a time, so that memory does
 * not grow with its length.
 *
 * @param write receives consecutive pieces that together cover the whole: the mix and its voice
 */
fun VocalSeparator.separateInSegments(
    segmentSize: Int,
    total: Int,
    read: (from: Int, length: Int) -> Stereo,
    write: (mix: Stereo, voice: Stereo) -> Unit,
) {
    val segmenter = Segmenter(this, segmentSize, total, read)
    for (index in 0 until segmenter.count) {
        val piece = segmenter.piece(index)
        write(piece.mix, piece.voice)
    }
}

private fun Stereo.slice(from: Int, length: Int) =
    Stereo(left.copyOfRange(from, from + length), right.copyOfRange(from, from + length))

private fun Stereo.fadeInFrom(before: Stereo, at: Int) {
    val length = minOf(before.size, size - at)
    for (i in 0 until length) {
        val weight = (i + 1f) / (length + 1)
        left[at + i] = before.left[i] * (1 - weight) + left[at + i] * weight
        right[at + i] = before.right[i] * (1 - weight) + right[at + i] * weight
    }
}
