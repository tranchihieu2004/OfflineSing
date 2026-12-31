package com.tranchihieu.offlinesing.core.playback

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SleepTimerTest {

    private var clock = 5_000L
    private val timer = SleepTimer { clock }

    @Test
    fun aTimerIsOffUntilSet() {
        assertEquals(SleepSetting.Off, timer.setting.value)
    }

    @Test
    fun minutesBecomeAMomentOnTheClock() {
        timer.after(minutes = 15)

        assertEquals(SleepSetting.At(5_000L + 15 * 60_000L), timer.setting.value)
        assertEquals(15 * 60_000L, timer.remainingMs())
    }

    @Test
    fun theTimeLeftNeverGoesBelowNothing() {
        timer.after(minutes = 1)
        clock += 70_000L

        assertEquals(0L, timer.remainingMs())
    }

    @Test
    fun theLastChoiceWins() {
        timer.after(minutes = 30)
        timer.atEndOfSong()
        assertEquals(SleepSetting.EndOfSong, timer.setting.value)

        timer.cancel()
        assertEquals(SleepSetting.Off, timer.setting.value)
        assertEquals(0L, timer.remainingMs())
    }

    @Test
    fun waitingEndsOnlyWhenTheClockGetsThere() = runTest {
        var done = false
        launch {
            timer.awaitMoment(clock + 10_000L)
            done = true
        }
        // The dispatcher's time passes but the clock stands still.
        advanceTimeBy(60_000L)
        runCurrent()
        assertFalse(done)

        clock += 10_000L
        advanceTimeBy(1_100L)
        assertTrue(done)
    }

    @Test
    fun timeSpentAsleepCounts() = runTest {
        var done = false
        launch {
            timer.awaitMoment(clock + 30 * 60_000L)
            done = true
        }
        runCurrent()

        // The device slept through it: the clock jumped, the dispatcher has hardly moved.
        clock += 40 * 60_000L
        advanceTimeBy(1_100L)
        assertTrue(done)
    }
}
