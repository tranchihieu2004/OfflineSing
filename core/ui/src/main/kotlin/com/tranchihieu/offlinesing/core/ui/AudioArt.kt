package com.tranchihieu.offlinesing.core.ui

import android.content.Context
import android.net.Uri
import android.util.Size
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import com.tranchihieu.offlinesing.core.data.contentUri
import com.tranchihieu.offlinesing.core.data.model.Song
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val ARTWORK_PX = 384

/** Cover art embedded in, or stored next to, an audio file, at most [sizePx] pixels on a side. */
data class AudioArt(val uri: Uri, val version: Long, val sizePx: Int = ARTWORK_PX)

val Song.artwork: AudioArt
    get() = AudioArt(uri = contentUri, version = dateModifiedSec)

private class AudioArtFetcher(private val art: AudioArt, private val context: Context) : Fetcher {
    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
        val bitmap = try {
            context.contentResolver.loadThumbnail(art.uri, Size(art.sizePx, art.sizePx), null)
        } catch (_: IOException) {
            // Most files without cover art end up here; the placeholder is shown instead.
            return@withContext null
        }
        ImageFetchResult(image = bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }
}

fun artworkImageLoader(context: Context): ImageLoader = ImageLoader.Builder(context)
    .components {
        add(Keyer<AudioArt> { art, _: Options -> "${art.uri}@${art.version}@${art.sizePx}" })
        add(Fetcher.Factory<AudioArt> { art, options, _ -> AudioArtFetcher(art, options.context) })
    }
    .build()
