package com.tranchihieu.offlinesing.core.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcTest {
    @Test
    fun readsHundredthsAndThousandths() {
        val lines = parseLrc("[00:12.34]Hai\n[01:02.345]Ba")
        assertEquals(listOf(12_340L, 62_345L), lines.map { it.timeMs })
        assertEquals(listOf("Hai", "Ba"), lines.map { it.text })
    }

    @Test
    fun aLineWithSeveralStampsRepeatsForEach() {
        val lines = parseLrc("[00:30.00][01:45.50]Điệp khúc")
        assertEquals(listOf(30_000L, 105_500L), lines.map { it.timeMs })
        assertTrue(lines.all { it.text == "Điệp khúc" })
    }

    @Test
    fun metadataTagsAreSkippedAndLinesSorted() {
        val text = "[ar:Ca sĩ]\n[ti:Tên bài]\n[00:20.00]Sau\n[00:05.00]Trước"
        val lines = parseLrc(text)
        assertEquals(listOf("Trước", "Sau"), lines.map { it.text })
    }

    @Test
    fun offsetMovesEveryLineEarlier() {
        val lines = parseLrc("[offset:+500]\n[00:10.00]Một\n[00:00.20]Hai")
        assertEquals(listOf(0L, 9_500L), lines.map { it.timeMs })
    }

    @Test
    fun textWithoutStampsGivesNoTimedLines() {
        assertTrue(parseLrc("Chỉ là lời\nkhông có mốc").isEmpty())
        assertEquals(listOf("Chỉ là lời", "không có mốc"), plainLines("Chỉ là lời\n\n  không có mốc  \n"))
    }

    @Test
    fun keyIgnoresAccentsAndDiffersBetweenSongs() {
        val key = lyricsKey("Hà Anh Tuấn", "Tháng Tư Là Lời Nói Dối Của Em")
        assertTrue(key.startsWith("ha-anh-tuan-thang-tu-la-loi-noi-doi-cua-em-"))
        assertEquals(key, lyricsKey("Hà Anh Tuấn", "Tháng Tư Là Lời Nói Dối Của Em"))
        assertNotEquals(lyricsKey("A", "Đêm"), lyricsKey("B", "Đêm"))
    }
}
