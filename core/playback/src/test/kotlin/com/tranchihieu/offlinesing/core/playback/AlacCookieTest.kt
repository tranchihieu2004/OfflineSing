package com.tranchihieu.offlinesing.core.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class AlacCookieTest {

    // 4096 frames, 16 bit stereo at 48 kHz, as stored in an M4A file.
    private val stored = bytes(
        0x00, 0x00, 0x10, 0x00, 0x00, 0x10, 0x28, 0x0A, 0x0E, 0x02, 0x00, 0xFF,
        0x00, 0x00, 0x40, 0x04, 0x00, 0x0E, 0xEC, 0x3A, 0x00, 0x00, 0xBB, 0x80,
    )

    @Test
    fun multiByteFieldsAreReversedAndSingleBytesKept() {
        val expected = bytes(
            0x00, 0x10, 0x00, 0x00, 0x00, 0x10, 0x28, 0x0A, 0x0E, 0x02, 0xFF, 0x00,
            0x04, 0x40, 0x00, 0x00, 0x3A, 0xEC, 0x0E, 0x00, 0x80, 0xBB, 0x00, 0x00,
        )

        assertArrayEquals(expected, littleEndianAlacCookie(stored, 48_000))
    }

    @Test
    fun aConvertedCookieIsNotConvertedBack() {
        val converted = littleEndianAlacCookie(stored, 48_000)

        assertArrayEquals(converted, littleEndianAlacCookie(converted, 48_000))
    }

    @Test
    fun otherSizesAreLeftAlone() {
        val longer = stored + bytes(0x00)

        assertArrayEquals(longer, littleEndianAlacCookie(longer, 48_000))
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
}
