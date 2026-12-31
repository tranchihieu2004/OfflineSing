package com.tranchihieu.offlinesing.core.playback

import android.os.SystemClock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** When playback should stop by itself. */
sealed interface SleepSetting {
    data object Off : SleepSetting

    /** @property atMs a moment on the clock that runs while the device sleeps */
    data class At(val atMs: Long) : SleepSetting

    data object EndOfSong : SleepSetting
}

private const val MINUTE_MS = 60_000L

// The wait is taken in small steps, since a delay stands still while the device sleeps.
private const val STEP_MS = 1_000L

/** The choice made on screen, which the playback service carries out. */
@Singleton
class SleepTimer internal constructor(private val now: () -> Long) {

    @Inject
    constructor() : this(SystemClock::elapsedRealtime)

    private val mutableSetting = MutableStateFlow<SleepSetting>(SleepSetting.Off)
    val setting: StateFlow<SleepSetting> = mutableSetting.asStateFlow()

    fun after(minutes: Int) {
        mutableSetting.value = SleepSetting.At(now() + minutes * MINUTE_MS)
    }

    fun atEndOfSong() {
        mutableSetting.value = SleepSetting.EndOfSong
    }

    fun cancel() {
        mutableSetting.value = SleepSetting.Off
    }

    /** Time left until the set moment, or 0 when none is set. */
    fun remainingMs(): Long {
        val set = setting.value as? SleepSetting.At ?: return 0
        return (set.atMs - now()).coerceAtLeast(0)
    }

    /** Suspends until the clock reaches [atMs]. */
    internal suspend fun awaitMoment(atMs: Long) {
        while (now() < atMs) delay(minOf(atMs - now(), STEP_MS))
    }
}
