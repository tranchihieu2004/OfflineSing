package com.tranchihieu.offlinesing.core.data.lyrics

import java.text.Normalizer

/** One line of lyrics, at [timeMs] into the song. */
data class LyricLine(val timeMs: Long, val text: String)

// A time stamp at the start of a line: [mm:ss], [mm:ss.xx] or [mm:ss.xxx].
private val STAMP_AT_START = Regex("""^\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
private val OFFSET_TAG = Regex("""^\[offset:\s*([+-]?\d+)]""", RegexOption.IGNORE_CASE)

/**
 * The timed lines of an LRC text, sorted by time. A line may carry several stamps and then repeats for
 * each. Tags such as `[ar:...]` are skipped, and `[offset:...]` moves every line (positive is earlier, as
 * the format says). Empty when the text has no time stamp; plain lyrics are read by the caller.
 */
fun parseLrc(text: String): List<LyricLine> {
    val offset = text.lineSequence().firstNotNullOfOrNull { line ->
        OFFSET_TAG.find(line.trim())?.groupValues?.get(1)?.toLongOrNull()
    } ?: 0L
    val lines = ArrayList<LyricLine>()
    for (raw in text.lineSequence()) {
        var rest = raw.trim()
        val stamps = ArrayList<Long>()
        while (true) {
            val match = STAMP_AT_START.find(rest) ?: break
            stamps += stampMs(match.groupValues)
            rest = rest.substring(match.value.length)
        }
        val words = rest.trim()
        for (stamp in stamps) {
            lines += LyricLine((stamp - offset).coerceAtLeast(0), words)
        }
    }
    return lines.sortedBy { it.timeMs }
}

private fun stampMs(groups: List<String>): Long {
    val minutes = groups[1].toLong()
    val seconds = groups[2].toLong()
    // Hundredths or thousandths of a second, as many digits as the stamp has.
    val fraction = groups[3].ifEmpty { "0" }.padEnd(3, '0').take(3).toLong()
    return minutes * 60_000 + seconds * 1_000 + fraction
}

/** The lines of plain lyrics, without empty ones. */
fun plainLines(text: String): List<String> = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()

/**
 * The name a song's lyrics are kept under: its artist and title in plain letters, with a short hash so
 * that two songs with the same letters do not share lyrics.
 */
fun lyricsKey(artist: String, title: String): String {
    val letters = "$artist - $title"
        .replace('đ', 'd')
        .replace('Đ', 'D')
        .let { Normalizer.normalize(it, Normalizer.Form.NFD) }
        .replace(Regex("\\p{M}+"), "")
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')
        .take(80)
    val hash = "$artist\u0000$title".hashCode().toUInt().toString(16)
    return "${letters.ifEmpty { "song" }}-$hash"
}
