package com.tranchihieu.offlinesing.core.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.tranchihieu.offlinesing.core.data.contentUri
import com.tranchihieu.offlinesing.core.data.model.Song
import java.util.concurrent.atomic.AtomicLong

private const val EXTRA_UID = "uid"
private const val EXTRA_ART_VERSION = "art_version"
private const val UIDS_PER_MILLI = 1000L

// Seeded with the clock so that new ids never repeat ones restored from an earlier run.
private val nextUid = AtomicLong(System.currentTimeMillis() * UIDS_PER_MILLI)

internal fun newUid(): Long = nextUid.getAndIncrement()

internal fun Song.toMediaItem(uid: Long = newUid()): MediaItem {
    val uri = contentUri
    val extras = Bundle().apply {
        putLong(EXTRA_UID, uid)
        putLong(EXTRA_ART_VERSION, dateModifiedSec)
    }
    return MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        // Unlike the playback URI, this one is also handed back to controllers.
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist.ifEmpty { null })
                .setAlbumTitle(album.ifEmpty { null })
                .setDurationMs(durationMs)
                .setExtras(extras)
                .build(),
        )
        .build()
}

internal val MediaItem.uid: Long get() = mediaMetadata.extras?.getLong(EXTRA_UID) ?: 0

internal val MediaItem.songId: Long get() = mediaId.toLongOrNull() ?: 0

internal val MediaItem.artVersion: Long get() = mediaMetadata.extras?.getLong(EXTRA_ART_VERSION) ?: 0

internal val MediaItem.fileUri: Uri? get() = requestMetadata.mediaUri

/** An item read back from a controller lacks its playback URI; this puts it back. */
internal fun MediaItem.playable(): MediaItem = buildUpon().setUri(fileUri).build()
