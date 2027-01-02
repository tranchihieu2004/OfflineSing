package com.tranchihieu.offlinesing.core.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.tranchihieu.offlinesing.core.data.contentUri
import com.tranchihieu.offlinesing.core.data.db.SongDao
import com.tranchihieu.offlinesing.core.data.model.KaraokeJob
import com.tranchihieu.offlinesing.core.data.model.Song
import com.tranchihieu.offlinesing.core.data.settings.KaraokePreferences
import com.tranchihieu.offlinesing.core.data.settings.KaraokeStore
import com.tranchihieu.offlinesing.separation.Model
import com.tranchihieu.offlinesing.separation.npuSupported
import com.tranchihieu.offlinesing.separation.Resampler
import com.tranchihieu.offlinesing.separation.Segmenter
import com.tranchihieu.offlinesing.separation.Stereo
import com.tranchihieu.offlinesing.separation.segmentStep
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * @property enabled whether the microphone is on
 * @property voice how loud the singer is while it is
 * @property retry counts up when a failed separation is to be tried again
 * @property switchedOff the listener turned the microphone off, and nothing is separated until it is
 * on again
 * @property waitForVoice a song waits for a model that cannot keep up with it, rather than changing
 * to a lighter one
 */
data class KaraokeSettings(
    val enabled: Boolean = false,
    val voice: Float = 1f,
    val model: Model = Model.MDX_9482,
    val prepareAhead: Boolean = true,
    val retry: Int = 0,
    val switchedOff: Boolean = false,
    val waitForVoice: Boolean = true,
    val processor: Processor = Processor.AUTO,
)

/** The processor the setting asks for. AUTO uses the graphics processor with the screen off. */
enum class Processor { AUTO, CPU, GPU, NPU }

/** The processor a model is running on now. */
internal enum class Route { CPU, GPU, NPU }

private const val TAG = "Karaoke"
private const val THREADS = 4

// Seconds for a second of song that a model takes on the graphics processor, until one is measured.
private const val GPU_SPEED = 0.4

// Seconds it takes to open a model on the graphics processor.
private const val GPU_OPEN_S = 1.0
// Until a piece has been made on the NPU, it is assumed to take this share of the song's time.
private const val NPU_SPEED = 0.25
// How long the screen must stay as it is before the model changes processor.
private const val SCREEN_SETTLE_MS = 2_000L
private const val CACHE_LIMIT_BYTES = 500L * 1024 * 1024
private const val TRACKS_KEPT = 4

// A model is too slow when a piece takes it this much of the time the piece plays for, this many
// pieces in a row. Added to the time of the last piece is what the next may take longer.
private const val SLOW_SHARE = 0.9
private const val SLOW_PIECES = 2
private const val LEAD_SPARE_MS = 300L

// The singer fades down this slowly after the microphone is tapped, once there is a voice to turn
// down or after waiting this long for one. The fade starts just short of 1, so that the player
// looks for the voice before there is anything to hear.
private const val FADE_MS = 2_500L
private const val FADE_STEPS = 150
private const val FADE_WAIT_MS = 20_000L
private const val FADE_POLL_MS = 100L
private const val FADE_FROM = 0.999f

// A slider left this far up has switched the microphone off.
private const val OFF_FROM = 0.97f

// A model that takes more than this many seconds for a second of song is waited for, since it
// would otherwise leave stretches with the voice still in.
private const val HEAVY = 0.6

/** What a model is taken to need until it has been timed on this phone. */
private fun assumedSpeed(model: Model): Double = when (model) {
    Model.SPLEETER -> 0.1
    Model.MDX_9482 -> 0.4
    Model.MDX_VOC_FT -> 0.9
    Model.ROFORMER -> 3.0
}

/** How a run of pieces ended: the voice is done, the model is to be opened again, or songs chosen go first. */
private enum class Fill { Done, Again, Yield }

/** The order in which a song's finished voices are looked for: the model asked for, then the heaviest first. */
internal fun voiceOrder(requested: Model): List<Model> =
    listOf(requested) + Model.entries.filter { it != requested }.sortedByDescending { it.ordinal }

/**
 * Takes the voice out of songs: what the listener asked for, and the making of each song's voice,
 * which [Voices] hands to the player.
 */
@Singleton
class Karaoke @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val store: KaraokeStore,
    private val voices: Voices,
    private val savedStore: SavedKaraokeStore?,
    private val songDao: SongDao?,
) {
    internal constructor(
        context: Context,
        store: KaraokeStore,
        voices: Voices,
    ) : this(context, store, voices, null, null)

    private val scope = MainScope()
    private val mutableSettings = MutableStateFlow(KaraokeSettings())
    val settings: StateFlow<KaraokeSettings> = mutableSettings.asStateFlow()

    val saved: StateFlow<List<SavedKaraoke>> = savedStore?.items ?: MutableStateFlow<List<SavedKaraoke>>(emptyList()).asStateFlow()

    private val mutableReseparating = MutableStateFlow<Long?>(null)
    val reseparating: StateFlow<Long?> = mutableReseparating.asStateFlow()
    private var reseparateJob: Job? = null

    private val mutableJobs = MutableStateFlow<List<KaraokeJob>>(emptyList())

    /** The songs chosen from the library to be separated and listed, in order; paused ones included. */
    val jobs: StateFlow<List<KaraokeJob>> = mutableJobs.asStateFlow()

    /** Whether a song chosen from the library is being separated, or waits for its turn. */
    private fun jobsRunning(): Boolean = mutableJobs.value.any { !it.paused }

    /** Changes when songs chosen from the library start or stop, so that the player plans its work again. */
    val chosenRunning: Flow<Boolean> = mutableJobs.map { list -> list.any { !it.paused } }.distinctUntilChanged()

    /** The running separation of each song chosen, to stop or delete it. */
    private val addJobs = HashMap<Long, Job>()

    /** Why a running separation was cancelled, read when it ends. */
    private val endings = HashMap<Long, Ending>()

    private enum class Ending { PAUSE, DELETE }

    /** Whether a voice is being taken out of what is playing. */
    val removing: StateFlow<Boolean> = voices.removing

    private val mutableFailed = MutableStateFlow<Long?>(null)

    /** The song that could not be separated, if the last one tried could not. */
    val failed: StateFlow<Long?> = mutableFailed.asStateFlow()

    private var fade: Job? = null
    private val mutableFading = MutableStateFlow(false)

    /** Whether the singer is on the way down after the microphone was tapped. */
    val fading: StateFlow<Boolean> = mutableFading.asStateFlow()

    private val mutableSlowed = MutableStateFlow(false)

    /** Set when a model could not keep up with the song and a lighter one took over. */
    val slowed: StateFlow<Boolean> = mutableSlowed.asStateFlow()

    // By model and by whether it ran on the graphics processor.
    private val speeds = ConcurrentHashMap<Pair<Model, Route>, Double>()

    /** Tests about a model too slow for the phone keep it off the graphics processor. */
    internal var useGpu = true

    /** The processor the model last opened runs on. */
    @Volatile
    internal var route = Route.CPU
        private set

    /** Whether the model last opened runs on the graphics processor. */
    internal val onGpu: Boolean get() = route == Route.GPU

    // Set when the graphics processor could not do the work; the processor does it from then on.
    @Volatile
    private var gpuFailed = false

    @Volatile
    private var npuFailed = false

    /** Tests can turn the NPU off. */
    internal var useNpu = true

    private val assets by lazy { context.assets.list("models").orEmpty().toSet() }

    private fun gpuAvailable(model: Model) = useGpu && !gpuFailed && model.gpuFile in assets

    private val npuDevice by lazy { npuSupported(context) }

    private fun npuAvailable(model: Model) =
        useNpu && !npuFailed && model.npuFile in assets && npuDevice

    /** The processor the model should run on now, as the setting and the screen say. */
    private fun routeWanted(model: Model): Route {
        val choice = mutableSettings.value.processor
        if (choice == Processor.NPU && npuAvailable(model)) return Route.NPU
        return when (choice) {
            Processor.CPU -> Route.CPU
            Processor.GPU -> if (gpuAvailable(model)) Route.GPU else Route.CPU
            Processor.AUTO, Processor.NPU -> if (gpuWanted(model)) Route.GPU else Route.CPU
        }
    }

    private val power by lazy { context.getSystemService(PowerManager::class.java) }

    /** Tests say for themselves whether the screen is off. */
    internal var screenOff: () -> Boolean = { !power.isInteractive }

    // The graphics processor also draws the screen, which stutters badly while a model runs on it. So it is
    // used only with the screen off.
    // A screen that is switched on and off in a few seconds must not reopen the model each time. The model
    // moves to the graphics processor only once the screen has stayed off for a while, and back to the
    // processor only once it has stayed on for a while; until then it stays where it is.
    private val screenLock = Any()
    private var screenOffSeen: Boolean? = null
    private var screenChangedAt = 0L

    private fun gpuWanted(model: Model): Boolean {
        if (!gpuAvailable(model)) return false
        val off = screenOff()
        val now = SystemClock.elapsedRealtime()
        synchronized(screenLock) {
            if (off != screenOffSeen) {
                // The first reading counts as settled, so that a model starts where the screen already is.
                screenChangedAt = if (screenOffSeen == null) now - SCREEN_SETTLE_MS else now
                screenOffSeen = off
                Log.i(TAG, "Screen is ${if (off) "off" else "on"}; ${model.key} on ${if (onGpu) "the graphics processor" else "the processor"}")
            }
            val settled = now - screenChangedAt >= SCREEN_SETTLE_MS
            val wanted = if (onGpu) off || !settled else off && settled
            if (wanted != onGpu && screenOffSeen != null) {
                Log.i(TAG, "Wants ${if (wanted) "the graphics processor" else "the processor"} for ${model.key} (screen off=$off, settled=$settled)")
            }
            return wanted
        }
    }

    /** The piece the model is making, and since when. */
    private class Busy(val track: VoiceTrack, val piece: Int, val since: Long, val gpu: Boolean)

    @Volatile
    private var busy: Busy? = null

    private val mutableHolding = MutableStateFlow<Int?>(null)

    /** Seconds until a song held back for its voice goes on; null while none is held. */
    val holding: StateFlow<Int?> = mutableHolding.asStateFlow()

    // Headphones pulled out while a song is held must not be followed by the speaker starting.
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            cancelHold()
        }
    }

    // Models that have not kept up on this phone, until another one is chosen.
    @Volatile
    private var tooSlow = emptySet<Model>()

    // The latest tracks, so that going back and forth does not start them over.
    private val made = LinkedHashMap<String, VoiceTrack>()

    // One model in memory, and one writer to a file, at a time.
    private val producing = Mutex()

    private val directory by lazy {
        File(context.cacheDir, "karaoke").apply {
            mkdirs()
            // Unfinished files and those of an earlier layout cannot be taken up again.
            listFiles().orEmpty()
                .filterNot { it.name.endsWith(".mix") || it.name.endsWith(".voice") }
                .forEach { it.delete() }
        }
    }

    init {
        scope.launch {
            store.karaoke.collect { saved ->
                val chosen = Model.entries.firstOrNull { model -> model.key == saved.model } ?: Model.MDX_9482
                if (chosen != mutableSettings.value.model || saved.waitForVoice) tooSlow = emptySet()
                change {
                    it.copy(
                        model = chosen,
                        prepareAhead = saved.prepareAhead,
                        waitForVoice = saved.waitForVoice,
                        processor = Processor.entries.firstOrNull { it.name == saved.processor } ?: Processor.AUTO,
                    )
                }
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        stopFade()
        val again = enabled && mutableFailed.value != null
        if (again) mutableFailed.value = null
        change {
            it.copy(enabled = enabled, switchedOff = !enabled, retry = if (again) it.retry + 1 else it.retry)
        }
    }

    /**
     * Switches the microphone on and lets the singer fade down to the lowest. With the song
     * [playing], the fade starts once there is a voice to turn down.
     */
    fun turnOn(playing: Boolean) {
        setVoice(FADE_FROM)
        setEnabled(true)
        mutableFading.value = true
        fade = scope.launch {
            if (playing) {
                // Time during which the song is held does not count: it is the voice being waited for.
                var waited = 0L
                while (!removing.value && failed.value == null && (holding.value != null || waited < FADE_WAIT_MS)) {
                    delay(FADE_POLL_MS)
                    if (holding.value == null) waited += FADE_POLL_MS
                }
            }
            for (step in 1..FADE_STEPS) {
                delay(FADE_MS / FADE_STEPS)
                val time = step.toFloat() / FADE_STEPS
                // Sets off and arrives gently.
                val gone = time * time * (3 - 2 * time)
                val voice = FADE_FROM + (KaraokePreferences.MIN_VOICE - FADE_FROM) * gone
                change { it.copy(voice = voice) }
            }
            mutableFading.value = false
        }
    }

    fun setVoice(voice: Float) {
        stopFade()
        change { it.copy(voice = voice.coerceIn(KaraokePreferences.MIN_VOICE, 1f)) }
    }

    /** For when the finger leaves the slider: all the way up switches the microphone off. */
    fun released() {
        val settings = mutableSettings.value
        if (settings.enabled && settings.voice >= OFF_FROM) setEnabled(false)
    }

    private fun stopFade() {
        fade?.cancel()
        mutableFading.value = false
    }

    private fun change(edit: (KaraokeSettings) -> KaraokeSettings) {
        mutableSettings.update(edit)
        val settings = mutableSettings.value
        voices.level = if (settings.enabled) settings.voice else 1f
    }

    /** What the voice of a song about to be heard at [positionMs] is short of, if it is to be waited for. */
    internal fun supply(songId: Long, positionMs: Long, durationMs: Long): Supply? {
        val settings = mutableSettings.value
        val wanted = settings.enabled && settings.waitForVoice && settings.voice < 1f
        if (!wanted || durationMs <= 0 || mutableFailed.value == songId) return null
        val track = voices.tracks.firstOrNull { it.songId == songId }
        val model = modelOf(songId) ?: settings.model
        val route = routeWanted(model)
        val accelerated = route != Route.CPU
        val onProcessor = speeds[model to Route.CPU] ?: assumedSpeed(model)
        val onAccelerator = speeds[model to route] ?: if (route == Route.NPU) NPU_SPEED else GPU_SPEED
        // What it runs at once the song goes on, which is what the song has to be able to keep. Even a
        // model faster than the song has to make its first piece before anything is heard with the
        // voice down, so every model waits for its head start.
        val speed = if (accelerated) onAccelerator else onProcessor
        var left = (durationMs - positionMs) / 1000.0
        var ready = 0.0
        var readyFrames = 0
        if (track != null) {
            val frame = (positionMs * track.rate / 1000).toInt()
            // The file may be a little shorter than its tags say.
            left = minOf(left, (track.frames - frame).toDouble() / track.rate)
            readyFrames = track.readyFrom(frame)
            ready = readyFrames.toDouble() / track.rate
        }
        if (left < STARVED_S) return null
        val piece = segmentStep(model.segmentSize).toDouble() / MODEL_RATE
        val needed = voiceNeeded(left, speed, piece)
        // The countdown ends where the director lets the song go on, so both count to the same voice.
        val resume = voiceToResume(needed, left)
        val making = busy
        val spent = making?.let { (SystemClock.elapsedRealtime() - it.since) / 1000.0 }
        // Whether the piece under way is the first that is missing from here on.
        val awaited = making != null && track != null && making.track === track && making.piece == track.piece(
            ((positionMs * track.rate / 1000).toInt() + readyFrames).coerceAtMost(track.frames - 1),
        )
        val short = (resume - ready).coerceAtLeast(0.0)
        // While the song is held, the graphics processor makes what is missing, once the piece the
        // processor is at is done.
        val seconds = if (accelerated && making?.gpu != true) {
            val rest = if (spent == null) 0.0 else (onProcessor * piece - spent).coerceAtLeast(0.0)
            rest + GPU_OPEN_S + secondsToMake(short, onAccelerator, piece, null, false)
        } else {
            secondsToMake(short, if (accelerated) onAccelerator else speed, piece, spent, awaited)
        }
        return Supply(ready, needed, resume, ceil(seconds).toInt().coerceAtLeast(1))
    }

    internal fun hold(seconds: Int?) {
        val was = mutableHolding.value != null
        mutableHolding.value = seconds
        if (!was && seconds != null) {
            ContextCompat.registerReceiver(
                context,
                noisy,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        } else if (was && seconds == null) {
            context.unregisterReceiver(noisy)
        }
    }

    /** Lets go of a held song, which then stays paused. False when none was held. */
    fun cancelHold(): Boolean {
        if (mutableHolding.value == null) return false
        hold(null)
        return true
    }

    fun slowedNoticed() {
        mutableSlowed.value = false
    }

    /** Drops the tracks of all songs but these. */
    internal fun keep(songIds: Set<Long>) = voices.keepOnly(songIds)

    /** Has the part of the song at [positionMs] made next. */
    internal fun want(songId: Long, positionMs: Long) {
        val track = voices.tracks.firstOrNull { it.songId == songId } ?: return
        track.seek((positionMs * track.rate / 1000).toInt())
    }

    internal fun modelOf(songId: Long): Model? {
        val key = voices.tracks.firstOrNull { it.songId == songId }?.model ?: return null
        return Model.entries.firstOrNull { it.key == key }
    }

    /**
     * Makes the whole voice of a song, starting at [fromMs], and hands it to the player as soon as
     * there is something to hand over.
     *
     * @param version changes when the file does, so that an old result is not reused
     */
    internal suspend fun prepare(
        songId: Long,
        version: Long,
        uri: Uri,
        model: Model,
        fromMs: Long,
        forceSeparate: Boolean = false,
        background: Boolean = false,
    ) {
        // A song played ahead waits while songs chosen from the library are separated.
        if (background && jobsRunning()) return
        producing.withLock {
            withContext(Dispatchers.Default) {
                try {
                    var use = model
                    do {
                        // A voice already finished is used whatever it took to make.
                        while (!forceSeparate && use in tooSlow && !voiceFile(songId, version, use.key).exists()) {
                            use = lighter(use) ?: break
                        }
                        val name = "$songId-$version-${use.key}"
                        if (forceSeparate) {
                            made.remove(name)
                            voiceFile(songId, version, use.key).delete()
                            File(voiceFile(songId, version, use.key).path + ".part").delete()
                        }
                        val track = made[name] ?: run {
                            Log.i(TAG, "Opening ${use.key} for song $songId (not yet made in this session)")
                            open(songId, version, uri, use, allowSaved = !forceSeparate)
                        }
                        // A voice that another model finished is used as it is, so the model is that one.
                        use = Model.entries.first { it.key == track.model }
                        val used = "$songId-$version-${use.key}"
                        made.remove(name)
                        made.remove(used)
                        made[used] = track
                        while (made.size > TRACKS_KEPT) made.remove(made.keys.first())
                        track.want((fromMs * track.rate / 1000).toInt())
                        voices.add(track)
                        val outcome = if (track.complete) Fill.Done else try {
                            fill(track, version, use, uri, background)
                        } catch (failure: Exception) {
                            if (failure is CancellationException || route == Route.CPU) throw failure
                            // It may give up part way; the processor goes on from where it got to.
                            Log.w(TAG, "The ${route.name} gave up on ${use.key}", failure)
                            if (route == Route.NPU) npuFailed = true else gpuFailed = true
                            busy = null
                            Fill.Again
                        }
                        // The voice stays as it is; the song is picked up again once the songs chosen are done.
                        if (outcome == Fill.Yield) return@withContext
                        val kept = outcome == Fill.Done
                        // A voice made before, and not listed yet, is listed now because it was asked for.
                        if (kept && isAdding(songId) && savedStore?.find(songId, version, use.key) == null) {
                            saveToList(track, version, use, uri)
                        }
                    } while (!kept)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    // Running out of memory in the model is an Error, and must not end the app.
                    Log.e(TAG, "Could not separate song $songId with ${model.key}", failure)
                    mutableFailed.value = songId
                }
            }
        }
    }

    /** Re-separates a saved song using [modelKey] and updates its saved 0%-mic WAV. */
    fun reseparate(saved: SavedKaraoke, modelKey: String) {
        val model = Model.entries.firstOrNull { it.key == modelKey } ?: return
        reseparateJob?.cancel()
        reseparateJob = scope.launch {
            mutableReseparating.value = saved.songId
            try {
                prepare(saved.songId, saved.version, Uri.parse(saved.uriString), model, 0L, forceSeparate = true)
            } finally {
                if (mutableReseparating.value == saved.songId) {
                    mutableReseparating.value = null
                }
            }
        }
    }

    /**
     * Separates a song chosen from the library with the model in settings, and lists it in the karaoke
     * tab once it is done. A song that is listed already, or is being separated, is left alone.
     */
    fun addToList(song: Song) {
        if (savedStore == null || saved.value.any { it.songId == song.id }) return
        if (isAdding(song.id)) return
        start(song)
    }

    /** Stops a song being separated for the list. What it made is kept, and it goes on when resumed. */
    fun pauseAdd(songId: Long) {
        val job = addJobs[songId] ?: return
        endings[songId] = Ending.PAUSE
        job.cancel()
    }

    /** Stops a song being separated for the list and deletes what was made of it. */
    fun deleteAdd(songId: Long) {
        val job = addJobs[songId]
        if (job == null) {
            mutableJobs.update { list -> list.filterNot { it.song.id == songId } }
            forgetVoices(songId)
            return
        }
        endings[songId] = Ending.DELETE
        job.cancel()
    }

    /** Puts a paused song back in line, and goes on from what it made before. */
    fun resumeAdd(songId: Long) {
        val paused = mutableJobs.value.firstOrNull { it.song.id == songId && it.paused } ?: return
        start(paused.song)
    }

    private fun start(song: Song) {
        mutableJobs.update { list -> list.filterNot { it.song.id == song.id } + KaraokeJob(song, null, paused = false) }
        addJobs[song.id] = scope.launch {
            try {
                prepare(song.id, song.dateModifiedSec, song.contentUri, mutableSettings.value.model, fromMs = 0L)
            } finally {
                addJobs.remove(song.id)
                endAdd(song)
            }
        }
    }

    /** Takes a song off the list of jobs when it ends, paused or deleted, or when it is listed. */
    private fun endAdd(song: Song) {
        when (endings.remove(song.id)) {
            Ending.PAUSE -> mutableJobs.update { list ->
                list.map { if (it.song.id == song.id) it.copy(paused = true) else it }
            }
            Ending.DELETE -> {
                mutableJobs.update { list -> list.filterNot { it.song.id == song.id } }
                forgetVoices(song.id)
            }
            null -> mutableJobs.update { list -> list.filterNot { it.song.id == song.id } }
        }
        busy?.takeIf { it.track.songId == song.id }?.let { busy = null }
    }

    /** Whether a song chosen is being separated now, and so will be listed when done. */
    private fun isAdding(songId: Long): Boolean = mutableJobs.value.any { it.song.id == songId && !it.paused }

    /** Shows how far a song chosen has got. */
    private fun reportProgress(track: VoiceTrack) {
        val percent = track.progress
        mutableJobs.update { list ->
            list.map { if (it.song.id == track.songId && !it.paused) it.copy(percent = percent) else it }
        }
    }

    fun deleteSaved(songId: Long) {
        savedStore?.delete(songId)
        forgetVoices(songId)
    }

    /** Forgets what is kept in memory of a song's voice, and deletes the files made of it so far. */
    private fun forgetVoices(songId: Long) {
        made.keys.filter { it.startsWith("$songId-") }.forEach { made.remove(it) }
        voices.keepOnly(voices.tracks.map { it.songId }.filter { it != songId }.toSet())
        directory.listFiles().orEmpty()
            .filter { it.name.startsWith("$songId-") && (it.name.endsWith(".voice") || it.name.endsWith(".voice.part")) }
            .forEach { it.delete() }
    }

    fun savedFile(item: SavedKaraoke): File? = savedStore?.fileFor(item)?.takeIf { it.exists() }

    /** The models are listed from the lightest to the heaviest. */
    private fun lighter(model: Model): Model? = Model.entries.getOrNull(model.ordinal - 1)

    private fun voiceFile(songId: Long, version: Long, model: String) = File(directory, "$songId-$version-$model.voice")

    /**
     * The model whose voice of the song is finished, so that it is used rather than a new one made: the
     * one asked for if it is finished, else the heaviest that is. Null when none is.
     */
    private fun finishedModel(songId: Long, version: Long, requested: Model, bytes: Long): Model? =
        voiceOrder(requested).firstOrNull { finished(songId, version, it, bytes) }

    /** Whether the voice of [model] is complete for a song of [bytes] in its mix, saved or not. */
    private fun finished(songId: Long, version: Long, model: Model, bytes: Long): Boolean {
        val entry = savedStore?.find(songId, version, model.key)
        val saved = entry?.let { savedStore?.fileFor(it) }
        if (saved != null && saved.length() == SavedKaraokeStore.HEADER_BYTES + bytes) return true
        return voiceFile(songId, version, model.key).length() == bytes
    }

    /** The song's samples, decoded now or kept from before, with its voice if that was finished. */
    private suspend fun open(
        songId: Long,
        version: Long,
        uri: Uri,
        requested: Model,
        allowSaved: Boolean = true,
    ): VoiceTrack {
        val prefix = "$songId-$version."
        var mix = directory.listFiles().orEmpty().firstOrNull { it.name.startsWith(prefix) && it.name.endsWith(".mix") }
        if (mix == null) {
            val job = coroutineContext
            val partial = File(directory, "$prefix.part")
            val started = SystemClock.elapsedRealtime()
            val decoded = decodeToStereo(context, uri, partial) { job.ensureActive() }
            check(decoded.frames > 0) { "Nothing to hear in $uri" }
            Log.i(TAG, "Decoded ${decoded.frames} frames in ${SystemClock.elapsedRealtime() - started} ms")
            mix = File(directory, "$prefix${decoded.rate}.mix")
            check(partial.renameTo(mix)) { "Could not name $mix" }
        }
        // The rate is the part of the name before the ending.
        val rate = mix.name.removePrefix(prefix).removeSuffix(".mix").toInt()
        val bytes = mix.length()
        mix.setLastModified(System.currentTimeMillis())
        trim(keep = prefix.dropLast(1))
        val model = if (allowSaved) finishedModel(songId, version, requested, bytes) ?: requested else requested

        val savedEntry = if (allowSaved) savedStore?.find(songId, version, model.key) else null
        val savedWav = savedEntry?.let { savedStore?.fileFor(it) }
            ?.takeIf { it.length() == SavedKaraokeStore.HEADER_BYTES + bytes }
        if (savedWav != null) {
            return VoiceTrack(
                songId = songId,
                model = model.key,
                rate = rate,
                frames = (bytes / FRAME_BYTES).toInt(),
                mix = map(mix, bytes, writable = false),
                voice = map(savedWav, bytes, writable = false, offset = SavedKaraokeStore.HEADER_BYTES),
                step = segmentStep(model.segmentSize),
                complete = true,
                isInstrumental = true,
            )
        }

        val finished = voiceFile(songId, version, model.key)
        val complete = finished.length() == bytes
        val voice = if (complete) finished else File(finished.path + ".part")
        voice.setLastModified(System.currentTimeMillis())
        return VoiceTrack(
            songId = songId,
            model = model.key,
            rate = rate,
            frames = (bytes / FRAME_BYTES).toInt(),
            mix = map(mix, bytes, writable = false),
            voice = map(voice, bytes, writable = !complete),
            step = segmentStep(model.segmentSize),
            complete = complete,
        )
    }

    private fun map(file: File, bytes: Long, writable: Boolean, offset: Long = 0L): ByteBuffer =
        RandomAccessFile(file, if (writable) "rw" else "r").use {
            if (writable) it.setLength(offset + bytes)
            val mode = if (writable) FileChannel.MapMode.READ_WRITE else FileChannel.MapMode.READ_ONLY
            it.channel.map(mode, offset, bytes).order(ByteOrder.nativeOrder())
        }

    /**
     * @return [Fill.Again] when the model is to be opened again: on the other processor, or because it was
     * too slow for the song playing and is to be replaced; [Fill.Yield] when a song chosen from the library
     * is to be separated first
     */
    private suspend fun fill(track: VoiceTrack, version: Long, model: Model, uri: Uri, background: Boolean): Fill {
        // The models work at their own rate; the voice goes back to the song's, on time to the sample.
        val toModel = Resampler(track.rate, MODEL_RATE)
        val toSong = Resampler(MODEL_RATE, track.rate)
        val total = ((track.frames.toLong() * MODEL_RATE + track.rate - 1) / track.rate).toInt()
        var started = SystemClock.elapsedRealtime()
        route = Route.CPU
        val wanted = routeWanted(model)
        model.open(
            unpack(model),
            THREADS,
            lowMemory = true,
            gpu = wanted == Route.GPU,
            npu = wanted == Route.NPU,
            context = context,
        ).use { separator ->
            route = when {
                separator.onNpu -> Route.NPU
                separator.onGpu -> Route.GPU
                else -> Route.CPU
            }
            if (wanted == Route.NPU && route != Route.NPU) npuFailed = true
            if (wanted == Route.GPU && route != Route.GPU) gpuFailed = true
            val where = when (route) {
                Route.NPU -> "the NPU"
                Route.GPU -> "the graphics processor"
                Route.CPU -> "the processor"
            }
            Log.i(TAG, "Opened ${model.key} on $where in ${SystemClock.elapsedRealtime() - started} ms")
            val segmenter = Segmenter(separator, model.segmentSize, total) { from, length ->
                val needed = toModel.inputFrames(from.toLong(), length)
                val first = needed.first.coerceAtLeast(0).toInt()
                val end = (needed.last + 1).coerceAtMost(track.frames.toLong()).toInt()
                val left = FloatArray(end - first) { track.mix(first + it, 0) / 32_768f }
                val right = FloatArray(end - first) { track.mix(first + it, 1) / 32_768f }
                Stereo(
                    toModel.resample(left, first.toLong(), from.toLong(), length),
                    toModel.resample(right, first.toLong(), from.toLong(), length),
                )
            }
            var lead = 0
            var slow = 0
            val pieceMs = segmentStep(model.segmentSize) * 1000L / MODEL_RATE
            while (true) {
                coroutineContext.ensureActive()
                // The song played ahead gives the model back between pieces when a song chosen must go first.
                if (background && jobsRunning()) return Fill.Yield
                // The screen or a hold may have changed which processor should be at work.
                if (routeWanted(model) != route) {
                    Log.i(TAG, "Reopening ${model.key}: the processor changes before the next piece")
                    return Fill.Again
                }
                val index = track.next(lead) ?: break
                started = SystemClock.elapsedRealtime()
                busy = Busy(track, index, started, route != Route.CPU)
                val piece = segmenter.piece(index)
                val first = track.firstFrame(index)
                val count = track.firstFrame(index + 1) - first
                val left = toSong.resample(piece.around.left, piece.aroundStart.toLong(), first.toLong(), count)
                val right = toSong.resample(piece.around.right, piece.aroundStart.toLong(), first.toLong(), count)
                val samples = ShortArray(count * 2)
                for (i in 0 until count) {
                    samples[2 * i] = clipped(left[i] * 32_768f)
                    samples[2 * i + 1] = clipped(right[i] * 32_768f)
                }
                track.write(index, samples)
                reportProgress(track)
                busy = null
                val took = SystemClock.elapsedRealtime() - started
                Log.d(TAG, "Piece $index of ${model.key} in $took ms")
                val sample = took.toDouble() / pieceMs
                val speed = speeds[model to route]?.let { it * 0.6 + sample * 0.4 } ?: sample
                speeds[model to route] = speed
                val patient = mutableSettings.value.waitForVoice
                // A song that waits for its voice skips nothing: what is skipped would be waited for later.
                lead = if (patient && speed > HEAVY) 0 else ((took + LEAD_SPARE_MS) * track.rate / 1000).toInt()
                // Only a song being listened to needs the model to keep up.
                slow = if (!patient && track.playing() && took > pieceMs * SLOW_SHARE) slow + 1 else 0
                if (slow >= SLOW_PIECES && lighter(model) != null) {
                    Log.w(TAG, "${model.key} does not keep up, changing to a lighter model")
                    tooSlow = tooSlow + model
                    mutableSlowed.value = true
                    return Fill.Again
                }
            }
        }
        val finished = voiceFile(track.songId, version, model.key)
        check(File(finished.path + ".part").renameTo(finished)) { "Could not name $finished" }
        // A song made on purpose is listed with the model that made it. One played with the microphone on is
        // listed only when it is not listed yet, so a listed song keeps the model it was listed with.
        val asked = mutableReseparating.value == track.songId || isAdding(track.songId)
        val listed = savedStore?.items?.value.orEmpty().any { it.songId == track.songId }
        if (savedStore != null && (asked || (mutableSettings.value.enabled && !listed))) {
            saveToList(track, version, model, uri)
        }
        return Fill.Done
    }

    /** Lists a song whose voice is made as its 0%-mic instrumental, in the karaoke tab. */
    private suspend fun saveToList(track: VoiceTrack, version: Long, model: Model, uri: Uri) {
        val store = savedStore ?: return
        val song = songDao?.getById(track.songId)
        val title = song?.title?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "Karaoke"
        val artist = song?.artist.orEmpty()
        val album = song?.album.orEmpty()
        val durationMs = song?.durationMs ?: (track.frames * 1000L / track.rate)
        store.saveFromMixAndVoice(
            songId = track.songId,
            version = version,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            uri = uri,
            modelKey = model.key,
            rate = track.rate,
            frames = track.frames,
            mix = track.mix,
            voice = track.voice,
        )
    }

    /** The runtime reads models from files, and assets are not files. */
    private fun unpack(model: Model): File {
        val directory = File(context.noBackupFilesDir, "models").apply { mkdirs() }
        val names = (
            model.files +
                listOfNotNull(model.gpuFile?.takeIf { gpuAvailable(model) }) +
                listOfNotNull(model.npuFile?.takeIf { npuAvailable(model) })
            ).distinct()
        for (name in names) {
            val file = File(directory, name)
            // Also right for a compressed asset, which has no file descriptor to ask.
            val size = context.assets.open("models/$name").use { it.available().toLong() }
            if (file.length() == size) continue
            context.assets.open("models/$name").use { input -> file.outputStream().use(input::copyTo) }
        }
        return directory
    }

    private fun trim(keep: String) {
        var used = 0L
        directory.listFiles().orEmpty().sortedByDescending { it.lastModified() }.forEach { file ->
            used += file.length()
            val current = file.name.startsWith("$keep.") || file.name.startsWith("$keep-")
            if (used > CACHE_LIMIT_BYTES && !current) file.delete()
        }
    }
}
