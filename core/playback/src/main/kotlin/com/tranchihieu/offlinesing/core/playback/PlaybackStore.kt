package com.tranchihieu.offlinesing.core.playback

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.playbackDataStore by preferencesDataStore(name = "playback")

private val QUEUE = stringPreferencesKey("queue")
private val INDEX = intPreferencesKey("index")
private val POSITION = longPreferencesKey("position_ms")
private val REPEAT = intPreferencesKey("repeat_mode")
private val SHUFFLE = booleanPreferencesKey("shuffle")
private val ORIGINAL_ORDER = stringPreferencesKey("original_order")

@Singleton
internal class PlaybackStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Outlives the service and keeps only the newest state, so writes never arrive out of order.
    private val pending = Channel<PlaybackSnapshot>(Channel.CONFLATED)

    init {
        scope.launch {
            for (snapshot in pending) write(snapshot)
        }
    }

    val shuffle: Flow<Boolean> = context.playbackDataStore.data.map { it[SHUFFLE] ?: false }

    suspend fun originalOrder(): List<Long> = context.playbackDataStore.data.first()[ORIGINAL_ORDER]
        .orEmpty()
        .split(',')
        .mapNotNull { it.toLongOrNull() }

    suspend fun setShuffle(enabled: Boolean, originalOrder: List<Long>) {
        context.playbackDataStore.edit {
            it[SHUFFLE] = enabled
            it[ORIGINAL_ORDER] = originalOrder.joinToString(",")
        }
    }

    fun save(snapshot: PlaybackSnapshot) {
        pending.trySend(snapshot)
    }

    suspend fun load(): PlaybackSnapshot {
        val preferences = context.playbackDataStore.data.first()
        return PlaybackSnapshot(
            queue = decodeQueue(preferences[QUEUE].orEmpty()),
            index = preferences[INDEX] ?: 0,
            positionMs = preferences[POSITION] ?: 0,
            repeatMode = preferences[REPEAT] ?: 0,
        )
    }

    private suspend fun write(snapshot: PlaybackSnapshot) {
        context.playbackDataStore.edit {
            it[QUEUE] = encodeQueue(snapshot.queue)
            it[INDEX] = snapshot.index
            it[POSITION] = snapshot.positionMs
            it[REPEAT] = snapshot.repeatMode
        }
    }
}
