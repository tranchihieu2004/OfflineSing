package com.tranchihieu.offlinesing.core.data.library

import com.tranchihieu.offlinesing.core.data.model.Song
import java.text.Normalizer
import java.util.Locale

private val COMBINING_MARKS = Regex("\\p{Mn}+")
private val WORD_SEPARATORS = Regex("\\s+")

/**
 * Lower case text with accents and tone marks removed, so that "tinh yeu" finds "Tình yêu".
 * Vietnamese đ and Đ are letters of their own and do not decompose, so they are mapped here.
 */
fun foldForSearch(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .replace('đ', 'd')
        .replace('Đ', 'd')
        .lowercase(Locale.ROOT)

/**
 * Keeps the items where every word of [query] appears in one of the [fields], ignoring accents and
 * case. An empty query keeps everything. Words may match different fields.
 */
fun <T> List<T>.matching(query: String, fields: (T) -> List<String>): List<T> {
    val words = foldForSearch(query.trim()).split(WORD_SEPARATORS).filter { it.isNotEmpty() }
    if (words.isEmpty()) return this
    return filter { item ->
        val haystack = fields(item).joinToString(" ") { foldForSearch(it) }
        words.all { it in haystack }
    }
}

/** Songs whose title, artist or album contains every word of [query]. */
fun List<Song>.matchingSongs(query: String): List<Song> =
    matching(query) { listOf(it.title, it.artist, it.album, it.albumArtist) }

/** How the songs tab orders its songs. */
enum class SongSort { TITLE, ARTIST, ALBUM, DATE_ADDED }

/** Orders songs for the songs tab. Ties fall back to the title, then the id, so the order is stable. */
fun List<Song>.sortedFor(sort: SongSort): List<Song> {
    val names = nameComparator()
    return when (sort) {
        SongSort.TITLE -> sortedByTitle()
        SongSort.ARTIST -> sortedWith(
            compareBy<Song, String>(names) { it.artist }
                .thenBy(names) { it.album }
                .thenBy { it.trackNumber }
                .thenBy(names) { it.title }
                .thenBy { it.id },
        )
        SongSort.ALBUM -> sortedWith(
            compareBy<Song, String>(names) { it.album }
                .thenBy { it.discNumber }
                .thenBy { it.trackNumber }
                .thenBy(names) { it.title }
                .thenBy { it.id },
        )
        // Newest first: the songs the user has just copied to the phone are the ones they look for.
        SongSort.DATE_ADDED -> sortedWith(
            compareByDescending<Song> { it.dateAddedSec }
                .thenBy(names) { it.title }
                .thenBy { it.id },
        )
    }
}
