package com.tranchihieu.offlinesing.core.playback

import android.content.Context
import android.net.Uri
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "SavedKaraokeStore"
private const val WAV_HEADER_BYTES = 44
private const val BUFFER_FRAMES = 4096

/** A separated karaoke instrumental (0% mic) saved persistently on the device. */
data class SavedKaraoke(
    val songId: Long,
    val version: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val uriString: String,
    val modelKey: String,
    val sampleRate: Int,
    val fileName: String,
    val sizeBytes: Long,
    val savedAtMs: Long,
)

/**
 * Persists separated 0%-mic instrumental WAV files in [Context.getFilesDir] so subsequent plays
 * skip separation and allow live mic blending against the original song.
 */
@Singleton
class SavedKaraokeStore @Inject constructor(
    @param:ApplicationContext context: Context,
) {
    private val dir = File(context.filesDir, "karaoke_saved").apply { mkdirs() }
    private val indexFile = File(dir, "index.json")
    private val lock = Any()

    private val mutableItems = MutableStateFlow<List<SavedKaraoke>>(emptyList())
    val items: StateFlow<List<SavedKaraoke>> = mutableItems.asStateFlow()

    init {
        mutableItems.value = loadIndex()
    }

    fun fileFor(item: SavedKaraoke): File = File(dir, item.fileName)

    fun find(songId: Long, version: Long, modelKey: String): SavedKaraoke? =
        mutableItems.value.firstOrNull {
            it.songId == songId && it.version == version && it.modelKey == modelKey && fileFor(it).exists()
        }

    /** Writes a 16-bit stereo PCM WAV of `mix - voice` (0% mic) and updates the persistent index. */
    suspend fun saveFromMixAndVoice(
        songId: Long,
        version: Long,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        uri: Uri,
        modelKey: String,
        rate: Int,
        frames: Int,
        mix: ByteBuffer,
        voice: ByteBuffer,
    ): SavedKaraoke = withContext(Dispatchers.IO) {
        val fileName = "$songId-$version-$modelKey.wav"
        val target = File(dir, fileName)
        val tmp = File(dir, "$fileName.tmp")
        val pcmBytes = frames.toLong() * FRAME_BYTES

        BufferedOutputStream(FileOutputStream(tmp), 64 * 1024).use { out ->
            out.write(wavHeader(rate, channels = 2, pcmBytes = pcmBytes))
            val chunk = ByteArray(BUFFER_FRAMES * FRAME_BYTES)
            var frame = 0
            while (frame < frames) {
                val count = minOf(BUFFER_FRAMES, frames - frame)
                var pos = 0
                for (i in 0 until count) {
                    val byteOff = (frame + i) * FRAME_BYTES
                    val l = clipped((mix.getShort(byteOff).toInt() - voice.getShort(byteOff).toInt()).toFloat()).toInt()
                    val r = clipped((mix.getShort(byteOff + 2).toInt() - voice.getShort(byteOff + 2).toInt()).toFloat()).toInt()
                    chunk[pos++] = (l and 0xFF).toByte()
                    chunk[pos++] = ((l ushr 8) and 0xFF).toByte()
                    chunk[pos++] = (r and 0xFF).toByte()
                    chunk[pos++] = ((r ushr 8) and 0xFF).toByte()
                }
                out.write(chunk, 0, pos)
                frame += count
            }
        }

        synchronized(lock) {
            // Replace any earlier saved version/model for this song.
            val previous = mutableItems.value.filter { it.songId == songId }
            previous.forEach { old ->
                val oldFile = fileFor(old)
                if (oldFile.name != fileName) oldFile.delete()
            }
            if (target.exists()) target.delete()
            check(tmp.renameTo(target)) { "Could not save karaoke file $target" }

            val entry = SavedKaraoke(
                songId = songId,
                version = version,
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                uriString = uri.toString(),
                modelKey = modelKey,
                sampleRate = rate,
                fileName = fileName,
                sizeBytes = target.length(),
                savedAtMs = System.currentTimeMillis(),
            )
            val updated = (listOf(entry) + mutableItems.value.filter { it.songId != songId })
            persistIndex(updated)
            mutableItems.value = updated
            entry
        }
    }

    fun delete(songId: Long) {
        synchronized(lock) {
            val removed = mutableItems.value.filter { it.songId == songId }
            removed.forEach { fileFor(it).delete() }
            val updated = mutableItems.value.filter { it.songId != songId }
            persistIndex(updated)
            mutableItems.value = updated
        }
    }

    private fun loadIndex(): List<SavedKaraoke> {
        if (!indexFile.exists()) return emptyList()
        return try {
            val array = JSONArray(indexFile.readText())
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    val item = SavedKaraoke(
                        songId = o.getLong("songId"),
                        version = o.getLong("version"),
                        title = o.getString("title"),
                        artist = o.optString("artist", ""),
                        album = o.optString("album", ""),
                        durationMs = o.optLong("durationMs", 0L),
                        uriString = o.getString("uriString"),
                        modelKey = o.getString("modelKey"),
                        sampleRate = o.getInt("sampleRate"),
                        fileName = o.getString("fileName"),
                        sizeBytes = o.optLong("sizeBytes", 0L),
                        savedAtMs = o.optLong("savedAtMs", 0L),
                    )
                    if (fileFor(item).exists()) add(item)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read saved karaoke index", e)
            emptyList()
        }
    }

    private fun persistIndex(items: List<SavedKaraoke>) {
        val array = JSONArray()
        for (item in items) {
            array.put(
                JSONObject().apply {
                    put("songId", item.songId)
                    put("version", item.version)
                    put("title", item.title)
                    put("artist", item.artist)
                    put("album", item.album)
                    put("durationMs", item.durationMs)
                    put("uriString", item.uriString)
                    put("modelKey", item.modelKey)
                    put("sampleRate", item.sampleRate)
                    put("fileName", item.fileName)
                    put("sizeBytes", item.sizeBytes)
                    put("savedAtMs", item.savedAtMs)
                },
            )
        }
        val tmp = File(dir, "index.json.tmp")
        tmp.writeText(array.toString())
        if (indexFile.exists()) indexFile.delete()
        tmp.renameTo(indexFile)
    }

    companion object {
        const val HEADER_BYTES = WAV_HEADER_BYTES.toLong()
    }
}

private fun wavHeader(sampleRate: Int, channels: Int, pcmBytes: Long): ByteArray {
    val totalDataLen = pcmBytes + 36
    val byteRate = sampleRate.toLong() * channels * 2
    val blockAlign = channels * 2
    return ByteArray(WAV_HEADER_BYTES).apply {
        // RIFF chunk
        this[0] = 'R'.code.toByte(); this[1] = 'I'.code.toByte(); this[2] = 'F'.code.toByte(); this[3] = 'F'.code.toByte()
        writeIntLe(4, totalDataLen.toInt())
        this[8] = 'W'.code.toByte(); this[9] = 'A'.code.toByte(); this[10] = 'V'.code.toByte(); this[11] = 'E'.code.toByte()
        // fmt subchunk
        this[12] = 'f'.code.toByte(); this[13] = 'm'.code.toByte(); this[14] = 't'.code.toByte(); this[15] = ' '.code.toByte()
        writeIntLe(16, 16) // PCM subchunk size
        writeShortLe(20, 1) // PCM format
        writeShortLe(22, channels)
        writeIntLe(24, sampleRate)
        writeIntLe(28, byteRate.toInt())
        writeShortLe(32, blockAlign)
        writeShortLe(34, 16) // bits per sample
        // data subchunk
        this[36] = 'd'.code.toByte(); this[37] = 'a'.code.toByte(); this[38] = 't'.code.toByte(); this[39] = 'a'.code.toByte()
        writeIntLe(40, pcmBytes.toInt())
    }
}

private fun ByteArray.writeIntLe(offset: Int, value: Int) {
    this[offset] = (value and 0xFF).toByte()
    this[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    this[offset + 2] = ((value ushr 16) and 0xFF).toByte()
    this[offset + 3] = ((value ushr 24) and 0xFF).toByte()
}

private fun ByteArray.writeShortLe(offset: Int, value: Int) {
    this[offset] = (value and 0xFF).toByte()
    this[offset + 1] = ((value ushr 8) and 0xFF).toByte()
}
