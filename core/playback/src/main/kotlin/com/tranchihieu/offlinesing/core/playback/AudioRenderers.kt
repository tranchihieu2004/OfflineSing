package com.tranchihieu.offlinesing.core.playback

import android.content.Context
import android.media.MediaCrypto
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector

private const val QUALCOMM_ALAC_PREFIX = "c2.qti.alac"

/** The default renderers, with audio that also plays ALAC on Qualcomm devices. */
@OptIn(UnstableApi::class)
internal open class AudioRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        out.add(
            AlacAwareRenderer(
                context,
                codecAdapterFactory,
                mediaCodecSelector,
                enableDecoderFallback,
                eventHandler,
                eventListener,
                audioSink,
            ),
        )
    }
}

@OptIn(UnstableApi::class)
private class AlacAwareRenderer(
    context: Context,
    codecAdapterFactory: MediaCodecAdapter.Factory,
    mediaCodecSelector: MediaCodecSelector,
    enableDecoderFallback: Boolean,
    eventHandler: Handler,
    eventListener: AudioRendererEventListener,
    audioSink: AudioSink,
) : MediaCodecAudioRenderer(
    context,
    codecAdapterFactory,
    mediaCodecSelector,
    enableDecoderFallback,
    eventHandler,
    eventListener,
    audioSink,
) {
    override fun getMediaCodecConfiguration(
        codecInfo: MediaCodecInfo,
        format: Format,
        crypto: MediaCrypto?,
        codecOperatingRate: Float,
    ): MediaCodecAdapter.Configuration =
        super.getMediaCodecConfiguration(codecInfo, format.adaptedTo(codecInfo), crypto, codecOperatingRate)

    private fun Format.adaptedTo(codecInfo: MediaCodecInfo): Format {
        val cookie = initializationData.firstOrNull()
        val affected = sampleMimeType == MimeTypes.AUDIO_ALAC &&
            codecInfo.name.startsWith(QUALCOMM_ALAC_PREFIX)
        if (!affected || cookie == null) return this
        return buildUpon()
            .setInitializationData(listOf(littleEndianAlacCookie(cookie, sampleRate)))
            .build()
    }
}
