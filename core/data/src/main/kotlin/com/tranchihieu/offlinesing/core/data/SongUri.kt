package com.tranchihieu.offlinesing.core.data

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import com.tranchihieu.offlinesing.core.data.model.Song

/** Where the audio file of this song can be read. */
val Song.contentUri: Uri
    get() = ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volume), id)
