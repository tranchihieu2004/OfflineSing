package com.tranchihieu.offlinesing.core.data

import com.tranchihieu.offlinesing.core.data.model.Song

fun song(
    id: Long,
    title: String = "Song $id",
    artist: String = "Artist",
    artistId: Long = 1,
    album: String = "Album",
    albumId: Long = 1,
    albumArtist: String = "",
    durationMs: Long = 200_000,
    discNumber: Int = 0,
    trackNumber: Int = 0,
    folder: String = "Music",
    volume: String = "external_primary",
    dateModifiedSec: Long = 100,
    dateAddedSec: Long = 1,
) = Song(
    id = id,
    title = title,
    artist = artist,
    artistId = artistId,
    album = album,
    albumId = albumId,
    albumArtist = albumArtist,
    genre = "",
    durationMs = durationMs,
    discNumber = discNumber,
    trackNumber = trackNumber,
    year = 0,
    volume = volume,
    folder = folder,
    displayName = "$title.mp3",
    sizeBytes = 1,
    dateAddedSec = dateAddedSec,
    dateModifiedSec = dateModifiedSec,
)
