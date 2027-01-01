package com.tranchihieu.offlinesing.core.playback

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val TIMEOUT_US = 10_000L
private const val RAW_BUFFER_BYTES = 256 * 1024

// Handing the codec one MP3 frame at a time spends far longer on the hand-over than on decoding.
private const val MP3_UNITS_PER_BUFFER = 32
private const val BATCH_BYTES = 64 * 1024

internal class Decoded(val rate: Int, val frames: Int)

/**
 * Decodes the audio of [uri] into [out] as 16 bit stereo at its own rate, sample for sample what
 * the player gets from it.
 */
internal fun decodeToStereo(
    context: Context,
    uri: Uri,
    out: File,
    mp3UnitsPerBuffer: Int = MP3_UNITS_PER_BUFFER,
    checkCancelled: () -> Unit,
): Decoded {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(context, uri, null)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
        } ?: error("No audio in $uri")
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        out.outputStream().buffered().use { stream ->
            val writer = StereoWriter(stream)
            // MP3 frames follow one another in a stream, so a decoder can be handed several at once.
            val units = if (format.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_MPEG) {
                mp3UnitsPerBuffer
            } else {
                1
            }
            if (format.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_RAW) {
                copyRaw(extractor, format, writer, checkCancelled)
            } else {
                decode(extractor, format, writer, units, checkCancelled)
            }
            return writer.finish()
        }
    } finally {
        extractor.release()
    }
}

/** Uncompressed files such as WAV need no codec. */
private fun copyRaw(extractor: MediaExtractor, format: MediaFormat, writer: StereoWriter, checkCancelled: () -> Unit) {
    writer.configure(format)
    val buffer = ByteBuffer.allocateDirect(RAW_BUFFER_BYTES).order(ByteOrder.nativeOrder())
    while (true) {
        checkCancelled()
        buffer.clear()
        val size = extractor.readSampleData(buffer, 0)
        if (size < 0) break
        buffer.position(0).limit(size)
        writer.write(buffer)
        extractor.advance()
    }
}

/** Fills [input] with up to [units] access units and returns their size, 0 at the end. */
private fun MediaExtractor.readUnits(input: ByteBuffer, units: Int): Int {
    var filled = 0
    var read = 0
    while (read < units) {
        val next = sampleSize
        // A unit that no longer fits waits for the next buffer.
        if (next < 0 || (read > 0 && filled + next > input.capacity())) break
        input.limit(input.capacity())
        filled += readSampleData(input, filled)
        read++
        advance()
    }
    return filled
}

private fun decode(
    extractor: MediaExtractor,
    format: MediaFormat,
    writer: StereoWriter,
    unitsPerBuffer: Int,
    checkCancelled: () -> Unit,
) {
    val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
    try {
        if (unitsPerBuffer > 1) format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, BATCH_BYTES)
        codec.configure(format, null, null, 0)
        codec.start()
        val info = MediaCodec.BufferInfo()
        var inputEnded = false
        var outputEnded = false
        while (!outputEnded) {
            checkCancelled()
            // Every buffer the codec has free is filled before waiting for what it makes of them.
            while (!inputEnded) {
                val index = codec.dequeueInputBuffer(0)
                if (index < 0) break
                val input = codec.getInputBuffer(index)!!
                val time = extractor.sampleTime
                val size = extractor.readUnits(input, unitsPerBuffer)
                if (size == 0) {
                    codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputEnded = true
                } else {
                    codec.queueInputBuffer(index, 0, size, time, 0)
                }
            }
            var index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
            while (!outputEnded && index != MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    writer.configure(codec.outputFormat)
                } else if (index >= 0) {
                    val buffer = codec.getOutputBuffer(index)!!.order(ByteOrder.nativeOrder())
                    buffer.position(info.offset).limit(info.offset + info.size)
                    writer.write(buffer)
                    codec.releaseOutputBuffer(index, false)
                    outputEnded = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                }
                if (!outputEnded) index = codec.dequeueOutputBuffer(info, 0)
            }
        }
    } finally {
        codec.release()
    }
}

/** Brings PCM of any common layout to stereo 16 bit. */
private class StereoWriter(private val out: OutputStream) {
    private var channels = 2
    private var encoding = AudioFormat.ENCODING_PCM_16BIT
    private var rate = 0
    private var bytesWritten = 0L

    fun configure(format: MediaFormat) {
        if (rate != 0) return
        rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            encoding = format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        }
    }

    fun write(data: ByteBuffer) {
        check(rate != 0)
        // The common case needs no work sample by sample.
        if (channels == 2 && encoding == AudioFormat.ENCODING_PCM_16BIT) {
            append(data)
            return
        }
        val sampleBytes = when (encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_16BIT -> 2
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 4
            else -> error("Unsupported PCM encoding $encoding")
        }
        val frames = data.remaining() / (sampleBytes * channels)
        val stereo = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        val start = data.position()
        for (frame in 0 until frames) {
            val at = start + frame * sampleBytes * channels
            // A single channel is heard on both sides, and channels past the second are left out.
            stereo.putShort(sample(data, at))
            stereo.putShort(sample(data, if (channels > 1) at + sampleBytes else at))
        }
        stereo.flip()
        append(stereo)
    }

    fun finish() = Decoded(rate, (bytesWritten / 4).toInt())

    private fun sample(data: ByteBuffer, at: Int): Short = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> (((data.get(at).toInt() and 0xff) - 128) shl 8).toShort()
        AudioFormat.ENCODING_PCM_16BIT -> data.getShort(at)
        // The two highest bytes of a little-endian sample.
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> data.getShort(at + 1)
        AudioFormat.ENCODING_PCM_32BIT -> (data.getInt(at) shr 16).toShort()
        else -> clipped(data.getFloat(at) * 32_768f)
    }

    private fun append(buffer: ByteBuffer) {
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        out.write(bytes)
        bytesWritten += bytes.size
    }
}
