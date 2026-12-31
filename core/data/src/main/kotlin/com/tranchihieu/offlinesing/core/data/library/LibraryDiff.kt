package com.tranchihieu.offlinesing.core.data.library

import com.tranchihieu.offlinesing.core.data.model.Song

data class LibraryDiff(val upserts: List<Song>, val removedIds: List<Long>) {
    val isEmpty: Boolean get() = upserts.isEmpty() && removedIds.isEmpty()
}

fun diffLibrary(stored: List<Song>, found: List<Song>): LibraryDiff {
    val storedById = stored.associateBy { it.id }
    val foundIds = found.mapTo(HashSet(found.size)) { it.id }
    return LibraryDiff(
        upserts = found.filter { storedById[it.id] != it },
        removedIds = stored.mapNotNull { song -> song.id.takeUnless { it in foundIds } },
    )
}
