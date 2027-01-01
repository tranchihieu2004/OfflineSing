package com.tranchihieu.offlinesing.core.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Any change to how much is taken out is spread over this long, so that it does not click.
private const val RAMP_SECONDS = 0.02f

// Buffers tried one after another before searching is slowed down.
private const val EAGER_SEARCHES = 16

/** What the player's audio thread needs to turn the singer down: how far, and with what. */
@Singleton
class Voices @Inject constructor() {
    /** How loud the singer is, where 1 leaves a song as it is. */
    @Volatile
    var level: Float = 1f

    @Volatile
    internal var tracks: List<VoiceTrack> = emptyList()
        private set

    private val mutableRemoving = MutableStateFlow(false)

    /** Whether a voice is being taken out of what is playing. */
    val removing: StateFlow<Boolean> = mutableRemoving.asStateFlow()

    @Synchronized
    internal fun add(track: VoiceTrack) {
        tracks = tracks.filter { it.songId != track.songId } + track
    }

    @Synchronized
    internal fun keepOnly(songIds: Set<Long>) {
        tracks = tracks.filter { it.songId in songIds }
    }

    internal fun removing(on: Boolean) {
        mutableRemoving.value = on
    }
}

/**
 * Takes the voice of the playing song out of it just before it is heard: `song - removed * voice`.
 * The player plays the song's own file; where no voice is ready yet, that is what comes out.
 */
@OptIn(UnstableApi::class)
internal class VocalMixProcessor(private val voices: Voices) : BaseAudioProcessor() {
    private val sync = VoiceSync()

    // Where Media3 says the next audio lies, which is near but not to the sample.
    private var hintFrame = 0
    private var hintSong = 0L

    private var removed = 0f
    private var fresh = true
    private var framesUntilSearch = 0
    private var failedSearches = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount <= 2) {
            inputAudioFormat
        } else {
            AudioProcessor.AudioFormat.NOT_SET
        }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        sync.drop()
        fresh = true
        framesUntilSearch = 0
        failedSearches = 0
        hintFrame = (streamMetadata.positionOffsetUs * inputAudioFormat.sampleRate / C.MICROS_PER_SECOND).toInt()
        hintSong = songOf(streamMetadata)
    }

    private fun songOf(metadata: AudioProcessor.StreamMetadata): Long {
        val uid = metadata.periodUid ?: return 0
        val timeline = metadata.timeline
        if (timeline.isEmpty || timeline.getIndexOfPeriod(uid) == C.INDEX_UNSET) return 0
        val window = timeline.getPeriodByUid(uid, Timeline.Period()).windowIndex
        return timeline.getWindow(window, Timeline.Window()).mediaItem.mediaId.toLongOrNull() ?: 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val channels = inputAudioFormat.channelCount
        val frames = size / (channels * 2)
        val output = replaceOutputBuffer(size)
        val target = 1f - voices.level.coerceIn(0f, 1f)

        if (target == 0f && removed == 0f) {
            output.put(inputBuffer)
            voices.removing(false)
        } else {
            mix(Pcm(inputBuffer, inputBuffer.position(), channels, frames), output, target)
            inputBuffer.position(inputBuffer.limit())
        }
        sync.advance(frames)
        hintFrame += frames
        output.flip()
    }

    private fun mix(input: Pcm, output: ByteBuffer, target: Float) {
        val quiet = sync.isQuiet(input)
        val aligned = align(input)
        val track = sync.track
        val rate = inputAudioFormat.sampleRate
        val slew = 1f / (rate * RAMP_SECONDS)
        // Out of step, the voice on hand is not the one in the audio and none of it may be used.
        if (!aligned) removed = 0f
        var ready = false
        for (frame in 0 until input.frames) {
            val at = sync.position + frame
            val usable = aligned && track != null && at >= 0 && at < track.frames && track.ready(at)
            if (usable) ready = true
            val goal = if (usable) target else 0f
            removed = when {
                // After a seek the song resumes with the voice already down.
                fresh && usable -> goal
                goal > removed -> minOf(goal, removed + slew)
                else -> maxOf(goal, removed - slew)
            }
            if (usable) fresh = false
            for (channel in 0 until input.channels) {
                var sample = input.sample(frame, channel).toFloat()
                if (usable) {
                    val t = track
                    val second = if (input.channels == 1) {
                        (t.voice(at, 0) + t.voice(at, 1)) / 2f
                    } else {
                        t.voice(at, channel).toFloat()
                    }
                    sample = if (t.isInstrumental) {
                        // Blend between original mix and saved 0%-mic instrumental.
                        (1f - removed) * sample + removed * second
                    } else {
                        sample - removed * second
                    }
                }
                output.putShort(clipped(sample))
            }
        }
        if (aligned && target > 0f) track?.heard(sync.position)
        // Silence says nothing either way.
        if (!quiet || ready) voices.removing(ready && target > 0f)
    }

    /** True when the track and frame of [input] are known. */
    private fun align(input: Pcm): Boolean {
        val tracks = voices.tracks
        val current = sync.track
        if (current != null && current in tracks && (sync.isQuiet(input) || sync.holds(input))) return true
        if (framesUntilSearch > 0) {
            framesUntilSearch -= input.frames
            sync.drop()
            return false
        }
        val rate = inputAudioFormat.sampleRate
        val usable = tracks.filter { it.rate == rate }.sortedByDescending { it.songId == hintSong }
        val candidates = usable.flatMap { track ->
            buildList {
                add(track to hintFrame)
                // One song running into the next without a break, the count goes on past its end.
                current?.let { add(track to sync.position - it.frames) }
                add(track to 0)
            }
        }
        sync.drop()
        if (usable.isEmpty() || sync.isQuiet(input)) return false
        val found = sync.find(input, candidates, reach = rate)
        // A search that fails is a long one; one that keeps failing is not repeated on every buffer.
        if (found) {
            failedSearches = 0
        } else if (++failedSearches >= EAGER_SEARCHES) {
            framesUntilSearch = rate / 4
        }
        return found
    }
}

internal fun clipped(value: Float): Short = value.toInt().coerceIn(-32_768, 32_767).toShort()
