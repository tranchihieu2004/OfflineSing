package com.tranchihieu.offlinesing.core.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

private val MIN_DURATION = intPreferencesKey("library_min_duration_sec")
private val EXCLUDED_FOLDERS = stringSetPreferencesKey("library_excluded_folders")
private val THEME_MODE = stringPreferencesKey("theme_mode")
private val KARAOKE_MODEL = stringPreferencesKey("karaoke_model")
private val KARAOKE_AHEAD = booleanPreferencesKey("karaoke_prepare_ahead")
private val KARAOKE_WAIT = booleanPreferencesKey("karaoke_wait")
private val KARAOKE_PROCESSOR = stringPreferencesKey("karaoke_processor")

class DataStoreSettingsStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : LibrarySettingsStore, AppearanceStore, KaraokeStore {

    override val karaoke: Flow<KaraokePreferences> = context.dataStore.data.map { preferences ->
        KaraokePreferences(
            model = preferences[KARAOKE_MODEL] ?: KaraokePreferences.DEFAULT_MODEL,
            prepareAhead = preferences[KARAOKE_AHEAD] ?: true,
            waitForVoice = preferences[KARAOKE_WAIT] ?: true,
            processor = preferences[KARAOKE_PROCESSOR] ?: KaraokePreferences.DEFAULT_PROCESSOR,
        )
    }.distinctUntilChanged()

    override suspend fun setKaraokeModel(model: String) {
        context.dataStore.edit { it[KARAOKE_MODEL] = model }
    }

    override suspend fun setPrepareAhead(on: Boolean) {
        context.dataStore.edit { it[KARAOKE_AHEAD] = on }
    }

    override suspend fun setWaitForVoice(on: Boolean) {
        context.dataStore.edit { it[KARAOKE_WAIT] = on }
    }

    override suspend fun setProcessor(name: String) {
        context.dataStore.edit { it[KARAOKE_PROCESSOR] = name }
    }

    override val themeMode: Flow<ThemeMode> =
        context.dataStore.data.map { ThemeMode.of(it[THEME_MODE]) }.distinctUntilChanged()

    override suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[THEME_MODE] = mode.name }
    }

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
