package com.tranchihieu.offlinesing.core.playback

import android.app.PendingIntent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.tranchihieu.offlinesing.core.data.LibraryRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val POSITION_SAVE_INTERVAL_MS = 5_000L

@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject
    lateinit var repository: LibraryRepository

    @Inject
    internal lateinit var store: PlaybackStore

    private val scope = MainScope()
    private var session: MediaSession? = null

    /** Until the saved queue is back, an empty player must not overwrite it. */
    private var restored = false
    private var failuresInARow = 0

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this, AudioRenderersFactory(this))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus= */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.addListener(PlayerEvents(player))

        val builder = MediaSession.Builder(this, player).setCallback(SessionCallback())
        openAppIntent()?.let(builder::setSessionActivity)
        session = builder.build()

        scope.launch {
            restore(player)
            dropDeletedSongs(player)
        }
        scope.launch {
            while (isActive) {
                delay(POSITION_SAVE_INTERVAL_MS)
                if (player.isPlaying) save(player)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        scope.cancel()
        session?.run {
            save(player)
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private fun openAppIntent(): PendingIntent? {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return null
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private suspend fun restore(player: Player) {
        val snapshot = store.load()
        player.repeatMode = snapshot.repeatMode
        val queue = savedQueue(snapshot)
        // The user may have started something else while the queue was loading.
        if (queue != null && player.mediaItemCount == 0) {
            player.setMediaItems(queue.mediaItems, queue.startIndex, queue.startPositionMs)
        }
        restored = true
    }

    /** A song whose file is deleted leaves the queue. If it was playing, the next one takes over. */
    private suspend fun dropDeletedSongs(player: Player) {
        repository.allSongs
            .map { songs -> songs.mapTo(HashSet()) { it.id } }
            .distinctUntilChanged()
            .collect { library ->
                val queued = List(player.mediaItemCount) { player.getMediaItemAt(it).songId }
                positionsToDrop(queued, library).forEach(player::removeMediaItem)
            }
    }

    private suspend fun savedQueue(snapshot: PlaybackSnapshot): MediaItemsWithStartPosition? {
        if (snapshot.queue.isEmpty()) return null
        val songs = repository.allSongs.first().associateBy { it.id }
        val kept = snapshot.keepOnly(songs.keys)
        if (kept.queue.isEmpty()) return null
        val items = kept.queue.map { songs.getValue(it.songId).toMediaItem(it.uid) }
        return MediaItemsWithStartPosition(items, kept.index, kept.positionMs)
    }

    private fun save(player: Player) {
        if (!restored && player.mediaItemCount == 0) return
        store.save(
            PlaybackSnapshot(
                queue = List(player.mediaItemCount) { index ->
                    val item = player.getMediaItemAt(index)
                    QueueRef(item.uid, item.songId)
                },
                index = player.currentMediaItemIndex,
                positionMs = player.currentPosition,
                repeatMode = player.repeatMode,
            ),
        )
    }

    private inner class PlayerEvents(private val player: Player) : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val worthSaving = events.containsAny(
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_PLAY_WHEN_READY_CHANGED,
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_REPEAT_MODE_CHANGED,
            )
            if (worthSaving) save(player)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) failuresInARow = 0
        }

        /** A file that was deleted or cannot be decoded is skipped instead of stopping playback. */
        override fun onPlayerError(error: PlaybackException) {
            failuresInARow++
            if (failuresInARow < player.mediaItemCount && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
            }
        }
    }

    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ConnectionResult {
            // Other apps may only control playback if the system trusts them to.
            if (controller.packageName != packageName && !controller.isTrusted) {
                return ConnectionResult.reject()
            }
            return ConnectionResult.AcceptedResultBuilder(session).build()
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaItemsWithStartPosition> {
            val result = SettableFuture.create<MediaItemsWithStartPosition>()
            scope.launch {
                val queue = savedQueue(store.load())
                if (queue != null) {
                    result.set(queue)
                } else {
                    result.setException(UnsupportedOperationException("No saved queue"))
                }
            }
            return result
        }
    }
}
