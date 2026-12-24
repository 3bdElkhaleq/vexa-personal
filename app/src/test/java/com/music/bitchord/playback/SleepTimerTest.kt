package com.music.bitchord.playback

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.lang.reflect.Proxy

class SleepTimerTest {

    @Test
    fun customSliderSpansOneStepToTwelveHours() {
        assertEquals(SleepTimer.STEP_MINUTES, SleepTimer.minutesAt(0f))
        assertEquals(SleepTimer.MAX_MINUTES, SleepTimer.minutesAt(1f))
        // Dragged past either end, it stays inside the range.
        assertEquals(SleepTimer.STEP_MINUTES, SleepTimer.minutesAt(-0.5f))
        assertEquals(SleepTimer.MAX_MINUTES, SleepTimer.minutesAt(1.5f))
    }

    @Test
    fun customSliderLandsOnWholeSteps() {
        for (i in 0..100) {
            assertEquals(0, SleepTimer.minutesAt(i / 100f) % SleepTimer.STEP_MINUTES)
        }
    }

    @Test
    fun fractionOfIsTheInverseOfMinutesAt() {
        for (minutes in SleepTimer.STEP_MINUTES..SleepTimer.MAX_MINUTES step SleepTimer.STEP_MINUTES) {
            assertEquals(minutes, SleepTimer.minutesAt(SleepTimer.fractionOf(minutes)))
        }
    }

    @Test
    fun calculateFadeVolumeKeepsFullVolumeWhenDisabledOrOutsideWindow() {
        assertEquals(1.0f, SleepTimer.calculateFadeVolume(45_000L, fadeOutEnabled = true), 0.001f)
        assertEquals(1.0f, SleepTimer.calculateFadeVolume(30_000L, fadeOutEnabled = true), 0.001f)
        assertEquals(1.0f, SleepTimer.calculateFadeVolume(15_000L, fadeOutEnabled = false), 0.001f)
    }

    @Test
    fun calculateFadeVolumeFadesLinearlyDuringLastThirtySeconds() {
        assertEquals(0.5f, SleepTimer.calculateFadeVolume(15_000L, fadeOutEnabled = true), 0.001f)
        assertEquals(0.25f, SleepTimer.calculateFadeVolume(7_500L, fadeOutEnabled = true), 0.001f)
        assertEquals(0.0f, SleepTimer.calculateFadeVolume(0L, fadeOutEnabled = true), 0.001f)
        assertEquals(0.0f, SleepTimer.calculateFadeVolume(-100L, fadeOutEnabled = true), 0.001f)
    }

    @Test
    fun `the playlist ends at its last own track, whatever radio follows`() {
        // Two queued tracks, then two AutoPlay suggestions.
        val queue = listOf(false, false, true, true)
        assertEquals(false, SleepTimer.endsOwnQueue(queue, 0))
        assertEquals(true, SleepTimer.endsOwnQueue(queue, 1))
        // An AutoPlay track is not the playlist, so it ends nothing either.
        assertEquals(true, SleepTimer.endsOwnQueue(queue, 2))
    }

    @Test
    fun `a queue with no radio ends on its last track`() {
        val queue = listOf(false, false, false)
        assertEquals(false, SleepTimer.endsOwnQueue(queue, 0))
        assertEquals(false, SleepTimer.endsOwnQueue(queue, 1))
        assertEquals(true, SleepTimer.endsOwnQueue(queue, 2))
    }

    @Test
    fun `no index ends the playlist`() {
        assertEquals(false, SleepTimer.endsOwnQueue(emptyList(), -1))
        assertEquals(false, SleepTimer.endsOwnQueue(listOf(false), -1))
    }

    @Test
    fun `only one kind of sleep timer is armed at a time`() {
        SleepTimer.startAfterPlaylist()
        assertEquals(true, SleepTimer.afterPlaylist.value)
        assertEquals(false, SleepTimer.afterTrack.value)
        assertEquals(null, SleepTimer.tracksLeft.value)
        assertEquals(true, SleepTimer.isRunning)
        SleepTimer.startAfterTracks(3)
        assertEquals(false, SleepTimer.afterPlaylist.value)
        SleepTimer.startAfterTrack()
        assertEquals(null, SleepTimer.tracksLeft.value)
        SleepTimer.cancel()
        assertEquals(false, SleepTimer.isRunning)
    }

    private fun fakePlayer(): Player = Proxy.newProxyInstance(
        Player::class.java.classLoader,
        arrayOf(Player::class.java),
    ) { _, _, _ -> null } as Player

    @Test
    fun `sleep pause uses the session wrapper when one exists`() {
        val session = fakePlayer()
        val local = fakePlayer()
        assertSame(session, sleepPauseTarget(session, local))
    }

    @Test
    fun `sleep pause falls back to the local player without a session`() {
        val local = fakePlayer()
        assertSame(local, sleepPauseTarget(null, local))
    }

    @Test
    fun `sleep pause tolerates a torn-down service`() {
        assertEquals(null, sleepPauseTarget(null, null))
    }
}
