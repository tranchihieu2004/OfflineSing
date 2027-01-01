package com.tranchihieu.offlinesing

import android.app.Application
import android.system.Os
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.tranchihieu.offlinesing.core.ui.artworkImageLoader
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class OfflineSingApplication : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        // Read by ONNX Runtime when it starts: no usage data and no identifier of the device.
        Os.setenv("ORT_DISABLE_TELEMETRY", "1", true)
        super.onCreate()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = artworkImageLoader(context)
}
