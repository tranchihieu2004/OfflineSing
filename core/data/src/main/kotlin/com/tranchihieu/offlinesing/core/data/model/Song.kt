package com.tranchihieu.offlinesing.core.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One audio file as indexed by MediaStore. Text fields are empty when the file has no value.
 *
 * @param folder path relative to the storage volume root, without a trailing slash
 */
@Entity(tableName = "songs")
data class Song(
    @PrimaryKey val id: Long,
    val title: String,
    val artist: String,
    val artistId: Long,
    val album: String,
    val albumId: Long,
    val albumArtist: String,
    val genre: String,
    val durationMs: Long,
    val discNumber: Int,
    val trackNumber: Int,
    val year: Int,
    val volume: String,
    val folder: String,
    val displayName: String,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
) {
    /** Identifies a folder across storage volumes. */
    val folderKey: String get() = "$volume:$folder"
}
