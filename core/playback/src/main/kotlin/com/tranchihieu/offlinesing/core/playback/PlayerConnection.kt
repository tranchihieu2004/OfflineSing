package com.tranchihieu.offlinesing.core.playback

import android.content.ComponentName
import android.content.Context
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.tranchihieu.offlinesing.core.data.model.KaraokeJob
import com.tranchihieu.offlinesing.core.data.model.Song
import com.tranchihieu.offlinesing.core.data.settings.KaraokeStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the screens use to see and steer playback. All calls are made on the main thread. */
@OptIn(UnstableApi::class)
@Singleton
class PlayerConnection @Inject internal constructor(
    @param:ApplicationContext private val context: Context,
    private val store: PlaybackStore,
    private val karaokeStore: KaraokeStore,
    val sleepTimer: SleepTimer,
    val karaoke: Karaoke,
) {
    private val scope = MainScope()
    private val mutableState = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = mutableState.asStateFlow()

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val waiting = mutableListOf<(MediaController) -> Unit>()
    private val holders = Holders(open = ::open, close = ::close)

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish(
                player,
                queueChanged = events.contains(Player.EVENT_TIMELINE_CHANGED),
                jumped = events.contains(Player.EVENT_POSITION_DISCONTINUITY),
            )
        }
    }

    init {
        scope.launch {
            store.shuffle.collect { enabled -> mutableState.update { it.copy(shuffle = enabled) } }
        }
    }

    /** Every call has to be matched by one to [release]. */
    fun connect() = holders.acquire()

    fun release() = holders.release()

    private fun open() {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val connecting = MediaController.Builder(context, token).buildAsync()
        future = connecting
        connecting.addListener(
            {
                if (future !== connecting || connecting.isCancelled) return@addListener
                val connected = runCatching { connecting.get() }.getOrNull() ?: return@addListener
                controller = connected
                connected.addListener(listener)
                publish(connected, queueChanged = true, jumped = true)
                waiting.forEach { it(connected) }
                waiting.clear()
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun close() {
        controller?.removeListener(listener)
        controller = null
        future?.let(MediaController::releaseFuture)
        future = null
        waiting.clear()
        // Nothing reports progress from now on.
        mutableState.update { it.copy(isPlaying = false) }
    }

    fun position(): Long = controller?.currentPosition ?: 0

    /** Replaces the queue with [songs] and starts at [startIndex]. */
    val savedKaraoke: StateFlow<List<SavedKaraoke>> = karaoke.saved
    val reseparatingSongId: StateFlow<Long?> = karaoke.reseparating
    val karaokeJobs: StateFlow<List<KaraokeJob>> = karaoke.jobs

    /** Separates a song chosen in the karaoke tab and lists it there. */
    fun addKaraoke(song: Song) = karaoke.addToList(song)

    fun pauseKaraoke(songId: Long) = karaoke.pauseAdd(songId)

    fun resumeKaraoke(songId: Long) = karaoke.resumeAdd(songId)

    fun cancelKaraoke(songId: Long) = karaoke.deleteAdd(songId)

    fun playSavedKaraoke(saved: SavedKaraoke, librarySongs: List<Song>) {
        val song = librarySongs.firstOrNull { it.id == saved.songId } ?: Song(
            id = saved.songId,
            title = saved.title,
            artist = saved.artist,
            artistId = 0L,
            album = saved.album,
            albumId = 0L,
            albumArtist = "",
            genre = "",
            durationMs = saved.durationMs,
            discNumber = 0,
            trackNumber = 0,
            year = 0,
            volume = "",
            folder = "",
            displayName = saved.title,
            sizeBytes = saved.sizeBytes,
            dateAddedSec = 0L,
            dateModifiedSec = saved.version,
        )
        if (!karaoke.settings.value.enabled) {
            karaoke.turnOn(playing = true)
        }
        // The model is set before the song starts, so that the song is not started with another one.
        scope.launch {
            karaokeStore.setKaraokeModel(saved.modelKey)
            play(listOf(song), 0)
        }
    }

    fun reseparateKaraoke(saved: SavedKaraoke, modelKey: String) = karaoke.reseparate(saved, modelKey)

    fun deleteSavedKaraoke(songId: Long) = karaoke.deleteSaved(songId)

    fun savedKaraokeFile(saved: SavedKaraoke): File? = karaoke.savedFile(saved)

    fun play(songs: List<Song>, startIndex: Int) = withController { player ->
        val items = songs.map { it.toMediaItem() }
        if (state.value.shuffle) {
            player.setMediaItems(shuffledFrom(items, startIndex, Random), 0, 0)
            scope.launch { store.setShuffle(true, items.map { it.uid }) }
        } else {
            player.setMediaItems(items, startIndex, 0)
        }
        player.prepare()
        player.play()
    }

    fun playNext(song: Song) = withController { player ->
        if (player.mediaItemCount == 0) {
            play(listOf(song), 0)
            return@withController
        }
        val item = song.toMediaItem()
        val current = player.currentMediaItem?.uid
        player.addMediaItem(player.currentMediaItemIndex + 1, item)
        if (state.value.shuffle) {
            scope.launch { store.setShuffle(true, insertedAfter(store.originalOrder(), current, item.uid)) }
        }
    }

    fun addToQueue(song: Song) = withController { player ->
        if (player.mediaItemCount == 0) {
            play(listOf(song), 0)
            return@withController
        }
        val item = song.toMediaItem()
        player.addMediaItem(item)
        if (state.value.shuffle) {
            scope.launch { store.setShuffle(true, store.originalOrder() + item.uid) }
        }
    }

    fun togglePlay() {
        // A song held for its voice shows as playing, so the press means pause.
        if (karaoke.cancelHold()) return
        withController { Util.handlePlayPauseButtonAction(it) }
    }

    fun next() = withController { it.seekToNext() }

    /** Restarts the song, or goes to the one before when pressed near the beginning. */
    fun previous() = withController { it.seekToPrevious() }

    fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }

    fun skipTo(index: Int) = withController {
        if (index !in 0 until it.mediaItemCount) return@withController
        it.seekTo(index, 0)
        it.prepare()
        it.play()
    }

    fun remove(index: Int) = withController {
        if (index in 0 until it.mediaItemCount) it.removeMediaItem(index)
    }

    fun move(from: Int, to: Int) = withController {
        if (from in 0 until it.mediaItemCount && to in 0 until it.mediaItemCount) {
            it.moveMediaItem(from, to)
        }
    }

    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun toggleShuffle() = withController { player ->
        val enable = !state.value.shuffle
        // Updated at once, so that a second tap cannot act on the old value.
        mutableState.update { it.copy(shuffle = enable) }
        if (enable) shuffle(player) else scope.launch { unshuffle(player) }
    }

    private fun shuffle(player: MediaController) {
        val items = player.items()
        val rest = shuffledFrom(items, player.currentMediaItemIndex, Random).drop(1)
        if (items.isNotEmpty()) player.rearrange(before = emptyList(), after = rest)
        scope.launch { store.setShuffle(true, items.map { it.uid }) }
    }

    private suspend fun unshuffle(player: MediaController) {
        val original = store.originalOrder()
        store.setShuffle(false, emptyList())
        val items = player.items().associateBy { it.uid }
        val current = player.currentMediaItem?.uid ?: return
        val order = unshuffled(items.keys.toList(), original)
        val at = order.indexOf(current)
        player.rearrange(
            before = order.take(at).map(items::getValue),
            after = order.drop(at + 1).map(items::getValue),
        )
    }

    /** Replaces everything around the current item, which keeps playing without a gap. */
    private fun MediaController.rearrange(before: List<MediaItem>, after: List<MediaItem>) {
        replaceMediaItems(currentMediaItemIndex + 1, mediaItemCount, after.map { it.playable() })
        replaceMediaItems(0, currentMediaItemIndex, before.map { it.playable() })
    }

    private fun MediaController.items(): List<MediaItem> = List(mediaItemCount, ::getMediaItemAt)

    private fun withController(action: (MediaController) -> Unit) {
        val connected = controller
        if (connected != null) action(connected) else waiting.add(action)
    }

    private fun publish(player: Player, queueChanged: Boolean, jumped: Boolean) {
        mutableState.update { previous ->
            previous.copy(
                queue = if (queueChanged) queueOf(player) else previous.queue,
                currentIndex = player.currentMediaItemIndex,
                showPause = !Util.shouldShowPlayButton(player),
                isPlaying = player.isPlaying,
                repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                    else -> RepeatMode.OFF
                },
                seekCount = if (jumped) previous.seekCount + 1 else previous.seekCount,
            )
        }
    }

    private fun queueOf(player: Player): List<QueueItem> = List(player.mediaItemCount) { index ->
        val item = player.getMediaItemAt(index)
        val metadata = item.mediaMetadata
        QueueItem(
            uid = item.uid,
            songId = item.songId,
            title = metadata.title?.toString().orEmpty(),
            artist = metadata.artist?.toString().orEmpty(),
            album = metadata.albumTitle?.toString().orEmpty(),
            durationMs = metadata.durationMs ?: 0,
            fileUri = item.fileUri,
            artVersion = item.artVersion,
        )
    }
}
