package com.tranchihieu.offlinesing.core.data.settings

import kotlinx.coroutines.flow.Flow

/**
 * @property model the key of the model that separates
 * @property prepareAhead whether songs are separated before the microphone is asked for
 * @property waitForVoice whether a song waits for a model that cannot keep up with it
 */
data class KaraokePreferences(
    val model: String = DEFAULT_MODEL,
    val prepareAhead: Boolean = true,
    val waitForVoice: Boolean = true,
) {
    companion object {
        const val DEFAULT_MODEL = "mdx_9482"

        /** Lowest voice level the microphone slider allows (0% = full vocal removal). */
        const val MIN_VOICE = 0f
    }
}

interface KaraokeStore {
    val karaoke: Flow<KaraokePreferences>

    suspend fun setKaraokeModel(model: String)

    suspend fun setPrepareAhead(on: Boolean)

    suspend fun setWaitForVoice(on: Boolean)
}
