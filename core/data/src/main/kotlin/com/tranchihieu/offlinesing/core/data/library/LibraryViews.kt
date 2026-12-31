package com.tranchihieu.offlinesing.core.data.library

import com.tranchihieu.offlinesing.core.data.model.Song
import com.tranchihieu.offlinesing.core.data.settings.LibrarySettings
import java.text.Collator
import java.util.Locale

private const val MILLIS_PER_SECOND = 1000L

/** A set of songs shown together: an album, artist, genre or folder. */
data class SongGroup(
    val key: String,
    val name: String,
    val subtitle: String,
    val songs: List<Song>,
)

/** Orders text the way a Vietnamese reader expects, ignoring letter case. */
private fun nameComparator(): Comparator<String> {
    val collator = Collator.getInstance(Locale.forLanguageTag("vi")).apply {
        strength = Collator.SECONDARY
    }
    return Comparator { a, b -> collator.compare(a, b) }
}

fun List<Song>.sortedByTitle(): List<Song> {
    val names = nameComparator()
    return sortedWith(compareBy<Song, String>(names) { it.title }.thenBy { it.id })
}

/** Applies the user's filters. Excluding a folder also excludes everything below it. */
fun List<Song>.visibleWith(settings: LibrarySettings): List<Song> {
    val minDurationMs = settings.minDurationSec * MILLIS_PER_SECOND
    return filter { song ->
        song.durationMs >= minDurationMs &&
            settings.excludedFolders.none { isSameOrBelow(song.folderKey, it) }
    }
}

private fun isSameOrBelow(folderKey: String, parentKey: String): Boolean =
    folderKey == parentKey ||
        folderKey.startsWith(if (parentKey.endsWith(':')) parentKey else "$parentKey/")

fun albumsOf(songs: List<Song>): List<SongGroup> = songs.groupSorted(
    key = { it.albumId.toString() },
    name = { it.first().album },
    subtitle = { album ->
        album.firstNotNullOfOrNull { it.albumArtist.ifEmpty { null } }
            ?: album.map { it.artist }.distinct().singleOrNull().orEmpty()
    },
    order = compareBy<Song> { it.discNumber }.thenBy { it.trackNumber }.thenBy { it.title },
)

fun artistsOf(songs: List<Song>): List<SongGroup> = songs.groupSorted(
    key = { it.artistId.toString() },
    name = { it.first().artist },
)

fun genresOf(songs: List<Song>): List<SongGroup> = songs.groupSorted(
    key = { it.genre },
    name = { it.first().genre },
)

fun foldersOf(songs: List<Song>): List<SongGroup> = songs.groupSorted(
    key = { it.folderKey },
    name = { it.first().folder.substringAfterLast('/') },
    subtitle = { it.first().folder },
)

/** Groups keep the incoming song order unless [order] is given. */
private fun List<Song>.groupSorted(
    key: (Song) -> String,
    name: (List<Song>) -> String,
    subtitle: (List<Song>) -> String = { "" },
    order: Comparator<Song>? = null,
): List<SongGroup> {
    val names = nameComparator()
    return groupBy(key)
        .map { (groupKey, members) ->
            SongGroup(
                key = groupKey,
                name = name(members),
                subtitle = subtitle(members),
                songs = if (order == null) members else members.sortedWith(order),
            )
        }
        .sortedWith(compareBy<SongGroup, String>(names) { it.name }.thenBy { it.key })
}
