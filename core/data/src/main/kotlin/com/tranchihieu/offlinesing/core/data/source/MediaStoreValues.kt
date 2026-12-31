package com.tranchihieu.offlinesing.core.data.source

private const val DISC_MULTIPLIER = 1000

// Same value as MediaStore.UNKNOWN_STRING, repeated so this file stays testable on the JVM.
private const val UNKNOWN = "<unknown>"

internal fun cleanTag(value: String?): String =
    value?.trim().takeUnless { it == UNKNOWN }.orEmpty()

/** MediaStore packs the disc number into TRACK as disc * 1000 + track. */
internal fun discOf(rawTrack: Int): Int = rawTrack / DISC_MULTIPLIER

internal fun trackOf(rawTrack: Int): Int = rawTrack % DISC_MULTIPLIER

internal fun cleanFolder(relativePath: String?): String = relativePath.orEmpty().trim('/')
