package com.tranchihieu.offlinesing.core.data.settings

import kotlinx.coroutines.flow.Flow

enum class ThemeMode {
    SYSTEM, LIGHT, DARK, GRAY, GLASS;

    companion object {
        /** The mode saved as [name], or [SYSTEM] when nothing usable was saved. */
        fun of(name: String?): ThemeMode = entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

interface AppearanceStore {
    val themeMode: Flow<ThemeMode>

    suspend fun setThemeMode(mode: ThemeMode)
}
