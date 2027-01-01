package com.tranchihieu.offlinesing.core.data

import android.content.Context
import androidx.room.Room
import com.tranchihieu.offlinesing.core.data.db.SongDao
import com.tranchihieu.offlinesing.core.data.db.SongDatabase
import com.tranchihieu.offlinesing.core.data.settings.AppearanceStore
import com.tranchihieu.offlinesing.core.data.settings.DataStoreSettingsStore
import com.tranchihieu.offlinesing.core.data.settings.KaraokeStore
import com.tranchihieu.offlinesing.core.data.settings.LibrarySettingsStore
import com.tranchihieu.offlinesing.core.data.source.MediaSource
import com.tranchihieu.offlinesing.core.data.source.MediaStoreSource
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal abstract class DataBindings {
    @Binds
    abstract fun mediaSource(impl: MediaStoreSource): MediaSource

    @Binds
    @Singleton
    abstract fun settingsStore(impl: DataStoreSettingsStore): LibrarySettingsStore

    @Binds
    abstract fun appearanceStore(impl: DataStoreSettingsStore): AppearanceStore

    @Binds
    abstract fun karaokeStore(impl: DataStoreSettingsStore): KaraokeStore
}

@Module
@InstallIn(SingletonComponent::class)
internal object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): SongDatabase =
        Room.databaseBuilder(context, SongDatabase::class.java, "library.db").build()

    @Provides
    fun songDao(database: SongDatabase): SongDao = database.songDao()
}
