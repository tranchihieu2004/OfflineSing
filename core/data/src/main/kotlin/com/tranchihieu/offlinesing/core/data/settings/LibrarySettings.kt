package com.tranchihieu.offlinesing.core.data.settings

import kotlinx.coroutines.flow.Flow

data class LibrarySettings(
    val minDurationSec: Int = DEFAULT_MIN_DURATION_SEC,
    val excludedFolders: Set<String> = emptySet(),
) {
    companion object {
        const val DEFAULT_MIN_DURATION_SEC = 30
    }
}

interface LibrarySettingsStore {
    val settings: Flow<LibrarySettings>

    suspend fun setMinDuration(seconds: Int)

    suspend fun setFolderExcluded(folderKey: String, excluded: Boolean)
}
