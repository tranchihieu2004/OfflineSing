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
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.tranchihieu.offlinesing.core.data.LibraryRepository
import com.tranchihieu.offlinesing.core.data.UserSongsRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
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
    lateinit var userSongs: UserSongsRepository

    @Inject
    internal lateinit var store: PlaybackStore

    @Inject
    lateinit var sleepTimer: SleepTimer

    @Inject
    lateinit var voices: Voices

    @Inject
    lateinit var karaoke: Karaoke

    private val scope = MainScope()
    private var session: MediaSession? = null

    /** Until the saved queue is back, an empty player must not overwrite it. */
    private var restored = false
    private lateinit var restoring: Job
    private var failuresInARow = 0

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this, AudioRenderersFactory(this, voices))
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

        restoring = scope.launch { restore(player) }
        scope.launch { KaraokeDirector(player, karaoke).run() }
        scope.launch {
            restoring.join()
            dropDeletedSongs(player)
        }
        scope.launch {
            while (isActive) {
                delay(POSITION_SAVE_INTERVAL_MS)
                if (player.isPlaying) save(player)
            }
        }
        scope.launch {
            sleepTimer.setting.collectLatest { setting ->
                player.pauseAtEndOfMediaItems = setting == SleepSetting.EndOfSong
                if (setting is SleepSetting.At) {
                    sleepTimer.awaitMoment(setting.atMs)
                    // A song held for its voice must not start again after this.
                    karaoke.cancelHold()
                    player.pause()
                    sleepTimer.cancel()
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        scope.cancel()
        // The timer outlives the service, and would otherwise still show on the next start.
        sleepTimer.cancel()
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
        /** The queue item whose play was last counted. */
        private var countedUid: Long? = null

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

        /**
         * Counts a play when a queue item starts sounding. Counting on the item change missed plays
         * started with setMediaItems followed by play(), so the check is made here instead. Pausing
         * and resuming the same item does not count again. A restored queue is paused, so opening the
         * app does not count as a play.
         */
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) failuresInARow = 0
            if (!isPlaying) return
            val item = player.currentMediaItem ?: return
            if (item.uid == countedUid || item.songId == 0L) return
            countedUid = item.uid
            val songId = item.songId
            scope.launch { userSongs.recordPlay(songId) }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) sleepTimer.cancel()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // The last song of the queue ends without the pause that other songs get.
            if (playbackState == Player.STATE_ENDED && sleepTimer.setting.value == SleepSetting.EndOfSong) {
                sleepTimer.cancel()
            }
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
        /**
         * Controllers are let in once the saved queue is back. One that connected earlier would
         * report an empty queue, and the app would close its player on a mere screen rotation.
         */
        override fun onConnectAsync(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<ConnectionResult> {
            // Other apps may only control playback if the system trusts them to.
            if (controller.packageName != packageName && !controller.isTrusted) {
                return Futures.immediateFuture(ConnectionResult.reject())
            }
            val result = SettableFuture.create<ConnectionResult>()
            restoring.invokeOnCompletion {
                result.set(ConnectionResult.AcceptedResultBuilder(session).build())
            }
            return result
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
