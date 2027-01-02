package com.tranchihieu.offlinesing.core.playback

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tranchihieu.offlinesing.core.data.settings.KaraokePreferences
import com.tranchihieu.offlinesing.core.data.settings.KaraokeStore
import com.tranchihieu.offlinesing.separation.Model
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.log10
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val TAG = "KaraokeTest"

/** Taking the voice out while the song plays, with the app's own sink, on the device itself. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class KaraokeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.context

    private class Saved : KaraokeStore {
        override val karaoke = MutableStateFlow(KaraokePreferences())
        override suspend fun setKaraokeModel(model: String) = karaoke.update { it.copy(model = model) }
        override suspend fun setPrepareAhead(on: Boolean) = karaoke.update { it.copy(prepareAhead = on) }
        override suspend fun setWaitForVoice(on: Boolean) = karaoke.update { it.copy(waitForVoice = on) }
        override suspend fun setProcessor(name: String) = karaoke.update { it.copy(processor = name) }
    }

    @Test
    fun decodesEveryFormatToStereo() {
        for (name in listOf("mp3_1.mp3", "m4a_1.m4a", "flac_1.flac", "wav_1.wav", "opus_1.ogg")) {
            val out = File(context.cacheDir, "$name.pcm")
            val decoded = decodeToStereo(context, Uri.fromFile(unpack("gapless/$name")), out) {}
            Log.i(TAG, "$name: ${decoded.frames} frames at ${decoded.rate}")
            // One second, give or take what a codec pads.
            assertTrue("$name", decoded.frames in decoded.rate - 1_100..decoded.rate + 3_000)
            assertEquals(decoded.frames * 4L, out.length())
        }
    }

    @Test
    fun handingOverManyMp3FramesAtOnceDecodesTheSame() {
        val source = Uri.fromFile(unpack("gapless/mp3_1.mp3"))
        val results = listOf(1, 32).map { units ->
            val out = File(context.cacheDir, "decoded-$units.pcm")
            decodeToStereo(context, source, out, units) {}
            out.readBytes()
        }
        assertArrayEquals(results[0], results[1])
    }

    // With the song itself given as its voice, taking all of it out must leave nothing.
    @Test
    fun subtractsToTheSampleFromMp3() = assertCancels("sync.mp3")

    @Test
    fun subtractsToTheSampleFromM4a() = assertCancels("sync.m4a")

    @Test
    fun subtractsToTheSampleFromFlac() = assertCancels("sync.flac")

    @Test
    fun subtractsToTheSampleFromOpusAt48k() = assertCancels("sync.ogg")

    @Test
    fun subtractsToTheSampleFromWav() = assertCancels("clip.wav")

    private fun assertCancels(name: String) {
        val file = unpack(name)
        val track = wholeTrack(1, file)
        val voices = Voices().apply {
            add(track)
            level = 0f
        }
        val rate = track.rate

        // From the start, after a seek, and two songs running into one another.
        for ((what, from, items) in listOf(
            Triple("start", 0L, 1),
            Triple("seek", 11_000L, 1),
            Triple("joined", 22_000L, 2),
        )) {
            val out = play(List(items) { item(1, file) }, voices, from)
            // What is left, against the song itself. The first moments may pass before the place
            // is found: a decoder just sought does not yet give the song's samples.
            val settled = rate * 2 / 5 * 2
            var left = 0.0
            var song = 0.0
            var worst = 0
            for (i in settled until out.size) {
                val value = out[i].toInt()
                left += value.toDouble() * value
                val original = track.mix(((from * rate / 1000).toInt() + i / 2) % track.frames, i % 2)
                song += original.toDouble() * original
                if (abs(value) > worst) worst = abs(value)
            }
            val decibels = 10 * log10((left + 1e-9) / song)
            // Stretches where the song comes through as it was: nothing was taken out of them.
            var untouched = 0
            var stretches = 0
            for (block in settled until out.size - 2_048 step 2_048) {
                var remains = 0.0
                var whole = 0.0
                for (i in block until block + 2_048) {
                    val original = track.mix(((from * rate / 1000).toInt() + i / 2) % track.frames, i % 2)
                    remains += out[i].toDouble() * out[i]
                    whole += original.toDouble() * original
                }
                stretches++
                if (whole > 2_048 * 100.0 * 100.0 && remains > whole / 2) untouched++
            }
            Log.i(
                TAG,
                "$name $what: ${out.size / 2} frames at $rate, left over $decibels dB, " +
                    "untouched $untouched of $stretches stretches, worst $worst",
            )
            assertTrue("$name $what: only $decibels dB down", decibels < -20)
            assertTrue("$name $what: $untouched of $stretches untouched", untouched * 100 < stretches)
        }
    }

    @Test
    fun leavesTheSongAloneWithTheMicrophoneOff() {
        val file = unpack("clip.wav")
        val out = play(listOf(item(1, file)), Voices(), 0)
        val decoded = File(context.cacheDir, "plain.pcm")
        decodeToStereo(context, Uri.fromFile(file), decoded) {}
        val data = ByteBuffer.wrap(decoded.readBytes()).order(ByteOrder.nativeOrder()).asShortBuffer()
        assertArrayEquals(ShortArray(data.remaining()).also { data.get(it) }, out)
    }

    @Test
    fun answersAtOnceWithTheSongPreparedAhead() = session("long.mp3") { player, karaoke, underruns ->
        player.seekTo(100_000)
        player.play()
        await { player.isPlaying }
        delay(12_000)

        val pressed = SystemClock.elapsedRealtime()
        karaoke.setEnabled(true)
        await { karaoke.removing.value }
        Log.i(TAG, "prepared ahead: voice down ${SystemClock.elapsedRealtime() - pressed} ms after the press")

        karaoke.setEnabled(false)
        await { !karaoke.removing.value }
        val again = SystemClock.elapsedRealtime()
        karaoke.setEnabled(true)
        await { karaoke.removing.value }
        Log.i(TAG, "pressed again: ${SystemClock.elapsedRealtime() - again} ms, underruns ${underruns.get()}")
    }

    @Test
    fun playsOnThroughASeekAndCatchesUp() = session("long.mp3") { player, karaoke, underruns ->
        karaoke.setEnabled(true)
        player.play()
        await { karaoke.removing.value }

        val sought = SystemClock.elapsedRealtime()
        player.seekTo(200_000)
        await { player.isPlaying && player.currentPosition > 200_000 }
        Log.i(TAG, "seek ahead: playing after ${SystemClock.elapsedRealtime() - sought} ms")
        await(60_000) { karaoke.removing.value }
        Log.i(TAG, "seek ahead: voice down after ${SystemClock.elapsedRealtime() - sought} ms, underruns ${underruns.get()}")
    }

    @Test
    fun carriesOnIntoTheNextSong() = session("clip.wav", songs = 3) { player, karaoke, underruns ->
        karaoke.setEnabled(true)
        player.play()
        await { karaoke.removing.value }
        // Long enough to have the next song made too.
        delay(10_000)
        player.seekTo(player.duration - 2_000)
        await(30_000) { player.currentMediaItemIndex == 1 && player.currentPosition > 500 }
        // The second song waits for its own voice at its start, as every song does, and then has it down.
        await(60_000) { karaoke.removing.value }
        assertTrue("the voice is back in the second song", karaoke.removing.value)
        Log.i(TAG, "next song: still removing, underruns ${underruns.get()}")
    }

    @Test
    fun fadesTheSingerDownAndSwitchesOffAllTheWayUp() = session("long.mp3") { player, karaoke, _ ->
        player.play()
        await { player.isPlaying }
        karaoke.turnOn(playing = true)
        await { karaoke.removing.value }
        assertTrue("the fade waits for a voice", karaoke.settings.value.voice > 0.8f)
        await { !karaoke.fading.value }
        assertEquals(KaraokePreferences.MIN_VOICE, karaoke.settings.value.voice, 0.001f)

        karaoke.setVoice(1f)
        karaoke.released()
        assertFalse(karaoke.settings.value.enabled)
        assertTrue(karaoke.settings.value.switchedOff)
        await { !karaoke.removing.value }
    }

    @Test
    fun waitsForAHeavyModelAndThenPlaysWithTheVoiceDown() =
        // On the processor, where this model is slower than the song.
        session("long.mp3", model = "mdx_voc_ft", gpu = false) { player, karaoke, _ ->
            await { karaoke.settings.value.model.key == "mdx_voc_ft" }
            karaoke.setEnabled(true)
            player.play()
            await { karaoke.holding.value != null }
            assertFalse("paused while it waits", player.playWhenReady)
            val held = SystemClock.elapsedRealtime()
            await(60_000) { karaoke.removing.value }
            assertTrue(player.playWhenReady)
            Log.i(TAG, "heavy model: voice down after ${SystemClock.elapsedRealtime() - held} ms of waiting")

            // Somewhere not made yet: held again, and let go again with the voice already down.
            val sought = SystemClock.elapsedRealtime()
            player.seekTo(150_000)
            await { karaoke.holding.value != null }
            await(60_000) { karaoke.holding.value == null && player.isPlaying }
            Log.i(TAG, "heavy model: seek played after ${SystemClock.elapsedRealtime() - sought} ms")
            delay(8_000)
            assertTrue("the voice stays down", karaoke.removing.value)

            // Pressing play or pause while it is held leaves it paused.
            player.seekTo(60_000)
            await { karaoke.holding.value != null }
            assertTrue(karaoke.cancelHold())
            delay(2_000)
            assertFalse(player.playWhenReady)
        }

    @Test
    fun keepsUpWithAHeavyModelOnTheGraphicsProcessorWithTheScreenOff() =
        session("long.mp3", model = "mdx_voc_ft", screenOff = true) { player, karaoke, underruns ->
            await { karaoke.settings.value.model.key == "mdx_voc_ft" }
            karaoke.setEnabled(true)
            player.play()
            await(60_000) { karaoke.removing.value }
            assumeTrue("the model does not run on this graphics processor", karaoke.onGpu)

            val sought = SystemClock.elapsedRealtime()
            player.seekTo(150_000)
            await { player.isPlaying && player.currentPosition > 150_000 }
            await(20_000) { karaoke.removing.value }
            Log.i(TAG, "on the GPU: voice down ${SystemClock.elapsedRealtime() - sought} ms after a seek")
            delay(10_000)
            assertTrue("the voice stays down", karaoke.removing.value)
            assertNull("nothing is waited for", karaoke.holding.value)
            Log.i(TAG, "on the GPU: underruns ${underruns.get()}")
        }

    @Test
    fun catchesUpOnTheGraphicsProcessorWhileASongIsHeld() =
        session("long.mp3", model = "mdx_voc_ft") { player, karaoke, _ ->
            assumeTrue("no converted model", "mdx_voc_ft.tflite" in context.assets.list("models")!!)
            await { karaoke.settings.value.model.key == "mdx_voc_ft" }
            karaoke.setEnabled(true)
            player.play()
            await { karaoke.holding.value != null }
            val held = SystemClock.elapsedRealtime()
            await(30_000) { karaoke.onGpu }
            await(60_000) { karaoke.holding.value == null && player.isPlaying }
            Log.i(TAG, "held with the screen on: played after ${SystemClock.elapsedRealtime() - held} ms")
            // Nothing is held any more, so the processor takes over and the screen is left alone.
            await(30_000) { !karaoke.onGpu }
            delay(8_000)
            assertTrue("the voice stays down", karaoke.removing.value)
        }

    /** The app's player, director and preparation, on the player's thread. */
    private fun session(
        name: String,
        songs: Int = 1,
        model: String = KaraokePreferences.DEFAULT_MODEL,
        gpu: Boolean = true,
        screenOff: Boolean = false,
        body: suspend (ExoPlayer, Karaoke, AtomicInteger) -> Unit,
    ) = runBlocking {
        val file = unpack(name)
        File(context.cacheDir, "karaoke").deleteRecursively()
        withContext(Dispatchers.Main) {
            val voices = Voices()
            val saved = Saved().apply { setKaraokeModel(model) }
            val karaoke = Karaoke(context, saved, voices)
            karaoke.useGpu = gpu
            karaoke.screenOff = { screenOff }
            karaoke.setVoice(0.1f)
            val player = ExoPlayer.Builder(context, AudioRenderersFactory(context, voices)).build()
            player.volume = 0f
            val underruns = AtomicInteger()
            var failure: PlaybackException? = null
            player.addAnalyticsListener(object : AnalyticsListener {
                override fun onAudioUnderrun(
                    eventTime: AnalyticsListener.EventTime,
                    bufferSize: Int,
                    bufferSizeMs: Long,
                    elapsedSinceLastFeedMs: Long,
                ) {
                    underruns.incrementAndGet()
                }
            })
            player.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    failure = error
                }
            })
            val director = launch { KaraokeDirector(player, karaoke).run() }
            try {
                player.setMediaItems(List(songs) { item(it + 1L, file) })
                player.prepare()
                body(player, karaoke, underruns)
                assertNull(failure)
            } finally {
                director.cancelAndJoin()
                player.release()
            }
        }
    }

    private suspend fun await(limitMs: Long = 30_000, condition: () -> Boolean) =
        withTimeout(limitMs) { while (!condition()) delay(10) }

    private fun item(id: Long, file: File): MediaItem {
        val uri = Uri.fromFile(file)
        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(uri)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
            .build()
    }

    /** A track whose "voice" is the song itself. */
    private fun wholeTrack(songId: Long, file: File): VoiceTrack {
        val out = File(context.cacheDir, "whole.pcm")
        val decoded = decodeToStereo(context, Uri.fromFile(file), out) {}
        val samples = ByteBuffer.wrap(out.readBytes()).order(ByteOrder.nativeOrder())
        return VoiceTrack(
            songId, "test", decoded.rate, decoded.frames, samples, samples,
            step = Model.MDX_9482.segmentSize, complete = true,
        )
    }

    /** Plays [items] to the end through the app's processor and returns what comes out of it. */
    private fun play(items: List<MediaItem>, voices: Voices, fromMs: Long): ShortArray {
        val bytes = ByteArrayOutputStream()
        var failure: PlaybackException? = null
        var ended = false
        lateinit var player: ExoPlayer
        val sink = object : TeeAudioProcessor.AudioBufferSink {
            override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) = Unit

            override fun handleBuffer(buffer: ByteBuffer) {
                val chunk = ByteArray(buffer.remaining())
                buffer.duplicate().get(chunk)
                synchronized(bytes) { bytes.write(chunk) }
            }
        }
        instrumentation.runOnMainSync {
            val factory = object : AudioRenderersFactory(context, voices) {
                override fun buildAudioSink(
                    context: Context,
                    enableFloatOutput: Boolean,
                    enableAudioOutputPlaybackParams: Boolean,
                ): AudioSink = DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf<AudioProcessor>(VocalMixProcessor(voices), TeeAudioProcessor(sink)))
                    .build()
            }
            player = ExoPlayer.Builder(context, factory).build()
            player.volume = 0f
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) ended = true
                }

                override fun onPlayerError(error: PlaybackException) {
                    failure = error
                }
            })
            player.setMediaItems(items, 0, fromMs)
            player.prepare()
            player.play()
        }
        val deadline = SystemClock.elapsedRealtime() + 120_000
        while (!ended && failure == null && SystemClock.elapsedRealtime() < deadline) Thread.sleep(50)
        instrumentation.runOnMainSync { player.release() }

        assertNull(failure)
        assertTrue("playback did not end", ended)
        val data = ByteBuffer.wrap(bytes.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer()
        return ShortArray(data.remaining()).also { data.get(it) }
    }

    private fun unpack(asset: String): File {
        val folder = asset.substringBeforeLast('/', "")
        val name = asset.substringAfterLast('/')
        assumeTrue("no $asset", name in context.assets.list(folder)!!)
        val file = File(context.cacheDir, name)
        context.assets.open(asset).use { input -> file.outputStream().use(input::copyTo) }
        return file
    }
}
