package com.tranchihieu.offlinesing

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.tranchihieu.offlinesing.feature.library.artworkImageLoader
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class OfflineSingApplication : Application(), SingletonImageLoader.Factory {
    override fun newImageLoader(context: PlatformContext): ImageLoader = artworkImageLoader(context)
}
