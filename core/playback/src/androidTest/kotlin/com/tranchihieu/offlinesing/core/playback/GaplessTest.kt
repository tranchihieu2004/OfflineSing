package com.tranchihieu.offlinesing.core.playback

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val TAG = "GaplessTest"

/** The tone only comes this close to zero for an instant, unless silence was inserted. */
private const val QUIET_LEVEL = 200
private const val LONGEST_QUIET_FRAMES = 8

/** Plays one tone that was cut into two files, and looks at what reaches the audio output. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class GaplessTest {

    @Test
    fun mp3() = assertGapless("mp3", "mp3", 44_100)

    @Test
    fun m4a() = assertGapless("m4a", "m4a", 44_100)

    @Test
    fun flac() = assertGapless("flac", "flac", 44_100)

    @Test
    fun wav() = assertGapless("wav", "wav", 44_100)

    @Test
    fun opus() = assertGapless("opus", "ogg", 48_000)

    private fun assertGapless(name: String, extension: String, rate: Int) {
        val captured = play(name, extension, files = 2)
        assertEquals("sample rate", rate, captured.sampleRate)
        assertEquals("channels", 1, captured.channelCount)

        val samples = captured.samples()
        // Each file holds one second. The very ends are left out, where a codec may fade in.
        val middle = samples.copyOfRange(rate / 2, minOf(samples.size, rate * 3 / 2))
        val quiet = longestQuietRun(middle)
        // The last file of a queue keeps its padding, so its length alone is taken as the base.
        val added = samples.size - play(name, extension, files = 1).samples().size
        Log.i(TAG, "$name: first file adds $added frames of $rate, longest quiet run $quiet")

        assertEquals("frames the first file adds", rate, added)
        assertTrue("$quiet quiet frames at the join", quiet <= LONGEST_QUIET_FRAMES)
    }

    private fun play(name: String, extension: String, files: Int): Capture {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val capture = Capture()
        val finished = CountDownLatch(1)
        var failure: PlaybackException? = null
        lateinit var player: ExoPlayer

        instrumentation.runOnMainSync {
            val factory = object : AudioRenderersFactory(instrumentation.context) {
                override fun buildAudioSink(
                    context: Context,
                    enableFloatOutput: Boolean,
                    enableAudioOutputPlaybackParams: Boolean,
                ): AudioSink = DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf<AudioProcessor>(TeeAudioProcessor(capture)))
                    .build()
            }
            player = ExoPlayer.Builder(instrumentation.context, factory).build()
            player.volume = 0f
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) finished.countDown()
                }

                override fun onPlayerError(error: PlaybackException) {
                    failure = error
                    finished.countDown()
                }
            })
            player.setMediaItems(
                (1..files).map { MediaItem.fromUri("asset:///gapless/${name}_$it.$extension") },
            )
            player.prepare()
            player.play()
        }
        val ended = finished.await(30, TimeUnit.SECONDS)
        instrumentation.runOnMainSync { player.release() }

        failure?.let { throw it }
        assertTrue("playback did not end", ended)
        return capture
    }

    private fun longestQuietRun(samples: ShortArray): Int {
        var longest = 0
        var run = 0
        for (sample in samples) {
            run = if (abs(sample.toInt()) < QUIET_LEVEL) run + 1 else 0
            longest = maxOf(longest, run)
        }
        return longest
    }

    private class Capture : TeeAudioProcessor.AudioBufferSink {
        var sampleRate = 0
            private set
        var channelCount = 0
            private set
        private val bytes = ByteArrayOutputStream()

        @Synchronized
        override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
            sampleRate = sampleRateHz
            this.channelCount = channelCount
        }

        @Synchronized
        override fun handleBuffer(buffer: ByteBuffer) {
            val chunk = ByteArray(buffer.remaining())
            buffer.duplicate().get(chunk)
            bytes.write(chunk)
        }

        @Synchronized
        fun samples(): ShortArray {
            val data = ByteBuffer.wrap(bytes.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer()
            return ShortArray(data.remaining()).also { data.get(it) }
        }
    }
}
