package com.tranchihieu.offlinesing.core.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

private val MIN_DURATION = intPreferencesKey("library_min_duration_sec")
private val EXCLUDED_FOLDERS = stringSetPreferencesKey("library_excluded_folders")

class DataStoreSettingsStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : LibrarySettingsStore {

    override val settings: Flow<LibrarySettings> = context.dataStore.data.map { preferences ->
        LibrarySettings(
            minDurationSec = preferences[MIN_DURATION] ?: LibrarySettings.DEFAULT_MIN_DURATION_SEC,
            excludedFolders = preferences[EXCLUDED_FOLDERS].orEmpty(),
        )
    }

    override suspend fun setMinDuration(seconds: Int) {
        context.dataStore.edit { it[MIN_DURATION] = seconds }
    }

    override suspend fun setFolderExcluded(folderKey: String, excluded: Boolean) {
        context.dataStore.edit { preferences ->
            val current = preferences[EXCLUDED_FOLDERS].orEmpty()
            preferences[EXCLUDED_FOLDERS] = if (excluded) current + folderKey else current - folderKey
        }
    }
}
