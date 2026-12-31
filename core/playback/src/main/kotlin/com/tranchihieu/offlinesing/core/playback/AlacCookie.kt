package com.tranchihieu.offlinesing.core.playback

private const val COOKIE_SIZE = 24
private const val SAMPLE_RATE_OFFSET = 20

/** Offset and size of every field of the ALAC decoder configuration wider than one byte. */
private val MULTI_BYTE_FIELDS = listOf(0 to 4, 10 to 2, 12 to 4, 16 to 4, SAMPLE_RATE_OFFSET to 4)

/**
 * The configuration as Qualcomm's ALAC decoders expect it. Files store these fields big-endian,
 * which those decoders reject with an unknown error, so they are turned little-endian.
 * Anything that does not look like a big-endian configuration for [sampleRate] is left alone.
 */
internal fun littleEndianAlacCookie(cookie: ByteArray, sampleRate: Int): ByteArray {
    if (cookie.size != COOKIE_SIZE || bigEndianInt(cookie, SAMPLE_RATE_OFFSET) != sampleRate) {
        return cookie
    }
    val result = cookie.copyOf()
    for ((offset, size) in MULTI_BYTE_FIELDS) {
        result.reverse(offset, offset + size)
    }
    return result
}

private fun bigEndianInt(bytes: ByteArray, offset: Int): Int =
    (offset until offset + 4).fold(0) { value, index -> (value shl 8) or (bytes[index].toInt() and 0xFF) }
