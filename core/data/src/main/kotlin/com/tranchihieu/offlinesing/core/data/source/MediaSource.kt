package com.tranchihieu.offlinesing.core.data.source

import com.tranchihieu.offlinesing.core.data.model.Song
import kotlinx.coroutines.flow.Flow

interface MediaSource {
    /**
     * Returns every music file on the device, or null when the library cannot be read
     * (no permission, provider failure). Null must not be treated as an empty library.
     */
    suspend fun readSongs(): List<Song>?

    /** Emits whenever the device's audio collection changes. */
    fun changes(): Flow<Unit>
}
