package com.tranchihieu.offlinesing.core.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Version 2 adds the favourites and play counts. The SQL matches what Room generates for the entities
 * (see schemas/2.json), because Room checks the table layout when the database opens.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `favorites` (`songId` INTEGER NOT NULL, PRIMARY KEY(`songId`))")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `play_stats` (`songId` INTEGER NOT NULL, `plays` INTEGER NOT NULL, " +
                "`lastPlayedMs` INTEGER NOT NULL, PRIMARY KEY(`songId`))",
        )
    }
}

/** Version 3 adds playlists. The SQL matches schemas/3.json. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, `createdMs` INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `playlist_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`playlistId` INTEGER NOT NULL, `songId` INTEGER NOT NULL, `position` INTEGER NOT NULL)",
        )
    }
}
