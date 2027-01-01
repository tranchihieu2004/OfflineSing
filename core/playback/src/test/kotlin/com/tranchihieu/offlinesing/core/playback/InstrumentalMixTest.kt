package com.tranchihieu.offlinesing.core.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test

class InstrumentalMixTest {
    private val rate = 44_100
    private val frames = 2048

    private fun pcmBuffer(left: Short, right: Short): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(frames * FRAME_BYTES).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            buf.putShort(left)
            buf.putShort(right)
        }
        buf.flip()
        return buf
    }

    private fun runProcessor(level: Float): ByteBuffer {
        val mix = pcmBuffer(10_000, -10_000)
        val inst = pcmBuffer(2_000, -2_000)
        val track = VoiceTrack(
            songId = 1L,
            model = "roformer",
            rate = rate,
            frames = frames,
            mix = mix.duplicate().order(ByteOrder.nativeOrder()),
            voice = inst.duplicate().order(ByteOrder.nativeOrder()),
            step = 10_000,
            complete = true,
            isInstrumental = true,
        )
        val voices = Voices().apply {
            this.level = level
            add(track)
        }
        val proc = VocalMixProcessor(voices)
        proc.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        proc.flush(AudioProcessor.StreamMetadata(0L))
        proc.queueInput(mix.duplicate().order(ByteOrder.nativeOrder()))
        return proc.getOutput()
    }

    @Test
    fun `blends between original mix and saved 0-percent instrumental`() {
        val outZero = runProcessor(0f)
        // After the 20ms ramp (~882 frames), output should match instrumental (2000, -2000).
        val lastOffset = (frames - 1) * FRAME_BYTES
        assertTrue(abs(outZero.getShort(lastOffset) - 2_000) <= 2)
        assertTrue(abs(outZero.getShort(lastOffset + 2) - (-2_000)) <= 2)

        val outHalf = runProcessor(0.5f)
        // 50% mic: 0.5 * 10000 + 0.5 * 2000 = 6000.
        assertTrue(abs(outHalf.getShort(lastOffset) - 6_000) <= 2)
        assertTrue(abs(outHalf.getShort(lastOffset + 2) - (-6_000)) <= 2)

        val outFull = runProcessor(1f)
        // 100% mic: original mix (10000, -10000).
        assertTrue(abs(outFull.getShort(lastOffset) - 10_000) <= 2)
        assertTrue(abs(outFull.getShort(lastOffset + 2) - (-10_000)) <= 2)
    }
}
