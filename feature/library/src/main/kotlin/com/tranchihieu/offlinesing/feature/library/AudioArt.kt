package com.tranchihieu.offlinesing.feature.library

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import com.tranchihieu.offlinesing.core.data.model.Song
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val ARTWORK_PX = 384

/** Cover art embedded in, or stored next to, an audio file. */
data class AudioArt(val uri: Uri, val version: Long)

val Song.artwork: AudioArt
    get() = AudioArt(
        uri = ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volume), id),
        version = dateModifiedSec,
    )

private class AudioArtFetcher(private val art: AudioArt, private val context: Context) : Fetcher {
    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
        val bitmap = try {
            context.contentResolver.loadThumbnail(art.uri, Size(ARTWORK_PX, ARTWORK_PX), null)
        } catch (_: IOException) {
            // Most files without cover art end up here; the placeholder is shown instead.
            return@withContext null
        }
        ImageFetchResult(image = bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }
}

fun artworkImageLoader(context: Context): ImageLoader = ImageLoader.Builder(context)
    .components {
        add(Keyer<AudioArt> { art, _: Options -> "${art.uri}@${art.version}" })
        add(Fetcher.Factory<AudioArt> { art, options, _ -> AudioArtFetcher(art, options.context) })
    }
    .build()
