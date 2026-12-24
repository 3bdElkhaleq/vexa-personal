package com.music.bitchord.playback

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.roundToInt

/**
 * Sleep timer. Holds a deadline; [PlaybackService] watches it and pauses
 * playback once it passes.
 *
 * A deadline rather than a countdown: nothing has to tick for the timer to
 * stay accurate, so it survives the player UI being dismissed, and any
 * observer can work out how long is left for itself. elapsedRealtime, not
 * wall clock, so changing the system time can't cut a timer short.
 */
object SleepTimer {

    /** Deadline on [SystemClock.elapsedRealtime], or null when no timer is set. */
    val deadline = MutableStateFlow<Long?>(null)

    /** The preset that was chosen, so the picker can tick it. Null when off. */
    val minutes = MutableStateFlow<Int?>(null)

    /**
     * Pause when the current track ends instead of after a fixed wait.
     *
     * Deliberately not expressed as a deadline of "duration minus position":
     * seeking, crossfade and a queue that reorders itself would all leave that
     * number wrong, whereas the track ending is an event the player reports.
     */
    val afterTrack = MutableStateFlow(false)

    /**
     * Songs still to play before pausing, when "after N songs" is armed.
     *
     * Counted down by [PlaybackService] as tracks end, for the same reason
     * [afterTrack] is an event and not a deadline: a queue that reorders or
     * repeats itself still ends its tracks exactly once.
     */
    val tracksLeft = MutableStateFlow<Int?>(null)

    /**
     * Pause when the listener's own queue runs out, rather than handing over to
     * AutoPlay's radio tail or to the top of a repeat-all loop.
     *
     * Like [afterTrack] this is an event and not a deadline: the queue reaching
     * its last own track is something the player reports, and a queue that is
     * reordered or extended while the timer waits still reaches that end once.
     */
    val afterPlaylist = MutableStateFlow(false)

    /** Durations offered in the picker. */
    val PRESETS = listOf(15, 30, 45, 60)

    /** The custom picker moves in steps this size, from one step up to [MAX_MINUTES]. */
    const val STEP_MINUTES = 5

    /** Longest custom duration: twelve hours. */
    const val MAX_MINUTES = 720

    /** The custom duration a slider at [fraction] (0..1) of its travel stands for. */
    fun minutesAt(fraction: Float): Int {
        val raw = STEP_MINUTES + fraction.coerceIn(0f, 1f) * (MAX_MINUTES - STEP_MINUTES)
        return (raw / STEP_MINUTES).roundToInt() * STEP_MINUTES
    }

    /** Where [minutes] sits along the custom slider, the inverse of [minutesAt]. */
    fun fractionOf(minutes: Int): Float =
        (minutes - STEP_MINUTES).toFloat() / (MAX_MINUTES - STEP_MINUTES)

    /** Whether any kind of timer is currently armed. */
    val isRunning: Boolean get() =
        deadline.value != null || afterTrack.value || tracksLeft.value != null || afterPlaylist.value

    fun start(minutes: Int) {
        afterTrack.value = false
        tracksLeft.value = null
        afterPlaylist.value = false
        this.minutes.value = minutes
        deadline.value = SystemClock.elapsedRealtime() + minutes * 60_000L
    }

    /** Pause once the track playing right now finishes. */
    fun startAfterTrack() {
        minutes.value = null
        deadline.value = null
        tracksLeft.value = null
        afterPlaylist.value = false
        afterTrack.value = true
    }

    /** Pause once [count] more tracks have played. */
    fun startAfterTracks(count: Int) {
        minutes.value = null
        deadline.value = null
        afterTrack.value = false
        afterPlaylist.value = false
        tracksLeft.value = count.coerceAtLeast(1)
    }

    /** Pause once the playlist queued right now has played through. */
    fun startAfterPlaylist() {
        minutes.value = null
        deadline.value = null
        afterTrack.value = false
        tracksLeft.value = null
        afterPlaylist.value = true
    }

    fun cancel() {
        minutes.value = null
        deadline.value = null
        afterTrack.value = false
        tracksLeft.value = null
        afterPlaylist.value = false
    }

    /**
     * Whether the listener's own tracks in a queue end at [index]: everything
     * queued after it came from AutoPlay's radio, so the playlist itself is
     * over once that item finishes.
     *
     * @param fromAutoplay one flag per queued item, in queue order.
     */
    fun endsOwnQueue(fromAutoplay: List<Boolean>, index: Int): Boolean {
        if (index < 0) return false
        return fromAutoplay.drop(index + 1).none { !it }
    }

    /** How long is left, or null when no timer is running. */
    fun remainingMs(): Long? =
        deadline.value?.let { (it - SystemClock.elapsedRealtime()).coerceAtLeast(0L) }

    /** Duration of the volume fade-out before playback stops (30 seconds). */
    const val FADE_OUT_DURATION_MS = 30_000L

    /**
     * Volume multiplier (0.0f..1.0f) for [remainingMs] milliseconds before deadline.
     * When fade is active and under [fadeDurationMs], volume decreases linearly to 0.
     */
    fun calculateFadeVolume(
        remainingMs: Long,
        fadeDurationMs: Long = FADE_OUT_DURATION_MS,
        fadeOutEnabled: Boolean = true,
    ): Float {
        if (!fadeOutEnabled || remainingMs >= fadeDurationMs) return 1f
        if (remainingMs <= 0L || fadeDurationMs <= 0L) return 0f
        return (remainingMs.toFloat() / fadeDurationMs.toFloat()).coerceIn(0f, 1f)
    }
}
