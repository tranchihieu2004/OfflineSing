package com.tranchihieu.offlinesing.core.data.source

import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.MediaStore.Audio.Media
import com.tranchihieu.offlinesing.core.data.model.Song
import com.tranchihieu.offlinesing.core.data.hasAudioPermission
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

class MediaStoreSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : MediaSource {

    private val collection: Uri = Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

    override suspend fun readSongs(): List<Song>? = withContext(Dispatchers.IO) {
        if (!context.hasAudioPermission()) return@withContext null
        context.contentResolver
            .query(collection, projection(), "${Media.IS_MUSIC} != 0", null, null)
            ?.use { cursor -> readAll(cursor) }
    }

    override fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(collection, true, observer)
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }

    private fun projection(): Array<String> = buildList {
        add(Media._ID)
        add(Media.TITLE)
        add(Media.ARTIST)
        add(Media.ARTIST_ID)
        add(Media.ALBUM)
        add(Media.ALBUM_ID)
        add(Media.DURATION)
        add(Media.TRACK)
        add(Media.YEAR)
        add(Media.VOLUME_NAME)
        add(Media.RELATIVE_PATH)
        add(Media.DISPLAY_NAME)
        add(Media.SIZE)
        add(Media.DATE_ADDED)
        add(Media.DATE_MODIFIED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            add(Media.ALBUM_ARTIST)
            add(Media.GENRE)
        }
    }.toTypedArray()

    private fun readAll(cursor: Cursor): List<Song> {
        fun index(column: String) = cursor.getColumnIndexOrThrow(column)
        val id = index(Media._ID)
        val title = index(Media.TITLE)
        val artist = index(Media.ARTIST)
        val artistId = index(Media.ARTIST_ID)
        val album = index(Media.ALBUM)
        val albumId = index(Media.ALBUM_ID)
        val duration = index(Media.DURATION)
        val track = index(Media.TRACK)
        val year = index(Media.YEAR)
        val volume = index(Media.VOLUME_NAME)
        val path = index(Media.RELATIVE_PATH)
        val displayName = index(Media.DISPLAY_NAME)
        val size = index(Media.SIZE)
        val added = index(Media.DATE_ADDED)
        val modified = index(Media.DATE_MODIFIED)
        // Both columns only exist from API 30.
        val albumArtist = cursor.getColumnIndex("album_artist")
        val genre = cursor.getColumnIndex("genre")

        return buildList(cursor.count) {
            while (cursor.moveToNext()) {
                val rawTrack = cursor.getInt(track)
                val name = cursor.getString(displayName).orEmpty()
                add(
                    Song(
                        id = cursor.getLong(id),
                        title = cleanTag(cursor.getString(title)).ifEmpty { name },
                        artist = cleanTag(cursor.getString(artist)),
                        artistId = cursor.getLong(artistId),
                        album = cleanTag(cursor.getString(album)),
                        albumId = cursor.getLong(albumId),
                        albumArtist = if (albumArtist >= 0) cleanTag(cursor.getString(albumArtist)) else "",
                        genre = if (genre >= 0) cleanTag(cursor.getString(genre)) else "",
                        durationMs = cursor.getLong(duration),
                        discNumber = discOf(rawTrack),
                        trackNumber = trackOf(rawTrack),
                        year = cursor.getInt(year),
                        volume = cursor.getString(volume).orEmpty(),
                        folder = cleanFolder(cursor.getString(path)),
                        displayName = name,
                        sizeBytes = cursor.getLong(size),
                        dateAddedSec = cursor.getLong(added),
                        dateModifiedSec = cursor.getLong(modified),
                    ),
                )
            }
        }
    }
}
