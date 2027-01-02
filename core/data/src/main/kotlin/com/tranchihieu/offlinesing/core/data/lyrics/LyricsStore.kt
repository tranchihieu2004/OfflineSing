package com.tranchihieu.offlinesing.core.data.lyrics

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The lyrics kept on the phone: one `.lrc` file per song in the app's files, which is what works offline,
 * and the `.lrc` with the same name beside the audio file when the phone lets the app see it.
 */
@Singleton
class LyricsStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val dir by lazy { File(context.filesDir, "lyrics").apply { mkdirs() } }

    fun fileFor(key: String): File = File(dir, "$key.lrc")

    /** The lyrics of a song: the file kept for it first, else the one beside its audio. Null when there are none. */
    fun read(key: String, audio: Uri?): String? {
        val own = fileFor(key)
        if (own.isFile) own.readText().takeIf { it.isNotBlank() }?.let { return it }
        val beside = audio?.let { sidecar(it) } ?: return null
        return runCatching { beside.takeIf { it.isFile && it.canRead() }?.readText() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    /** Keeps [text] as the lyrics of the song, replacing what was kept before. */
    fun save(key: String, text: String) {
        val target = fileFor(key)
        val tmp = File(dir, "$key.lrc.tmp")
        tmp.writeText(text, Charsets.UTF_8)
        target.delete()
        check(tmp.renameTo(target)) { "Could not keep the lyrics in $target" }
    }

    /**
     * The `.lrc` beside a song on the main storage, found through the media library. Other storage volumes
     * and files the app cannot read give null.
     */
    @Suppress("DEPRECATION")
    private fun sidecar(audio: Uri): File? {
        val projection = arrayOf(
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.VOLUME_NAME,
        )
        return runCatching {
            context.contentResolver.query(audio, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val path = cursor.getString(0).orEmpty()
                val name = cursor.getString(1).orEmpty()
                val volume = cursor.getString(2).orEmpty()
                if (volume != "external_primary" || name.isBlank()) return@use null
                File(Environment.getExternalStorageDirectory(), path + name.substringBeforeLast('.') + ".lrc")
            }
        }.getOrNull()
    }
}
