package com.music.bitchord.playback.smart

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Tempo and beat positions read from the audio itself.
 *
 * Auto Mix needs to know where the beats are in the last few seconds of a song, so the crossfade
 * can start on a beat instead of wherever the 8-second mark happens to fall. The previous build
 * asked a 23 MB neural model for that, which meant a download on first use, a native DLL, and an
 * ONNX runtime in the installer: three things that can fail before a single note is mixed. None of
 * them are needed. A track that has a beat has a periodic onset pattern, and an autocorrelation of
 * the onset strength finds it in milliseconds, offline, on the audio we are already decoding.
 *
 * Everything here is pure and cheap enough to run on the audio thread once per track.
 */
class OnsetEnvelope(val sampleRate: Int = 44100, private val frame: Int = 1024, private val channels: Int = 2) {
    private val flux = ArrayList<Float>(4096)
    private var acc = 0.0
    private var accN = 0
    private var lastLog = 0.0
    private var primed = false

    /**
     * Onset strength per frame; a beat lands as a spike here. [frame] counts samples as they arrive,
     * and the player hands over interleaved stereo, so a frame is half as long as a mono one would
     * be: without the channel factor every tempo came out an octave low.
     */
    val framesPerSecond: Double get() = sampleRate.toDouble() * channels / frame

    fun reset() {
        flux.clear(); acc = 0.0; accN = 0; primed = false
    }

    /** Feed interleaved stereo 16-bit samples. */
    fun push(block: ShortArray, n: Int) {
        var i = 0
        while (i < n) {
            val take = min(frame - accN, n - i)
            var sum = 0.0
            for (k in 0 until take) { val v = block[i + k].toDouble(); sum += v * v }
            acc += sum
            accN += take
            i += take
            if (accN == frame) {
                val logE = ln(acc / frame + 1.0)
                if (primed) {
                    // One entry per frame, zeros included: the series has to stay on a frame grid or
                    // every lag measured on it means nothing.
                    val d = (logE - lastLog).toFloat()
                    flux.add(if (d > 0f) d else 0f)
                }
                primed = true
                lastLog = logE
                acc = 0.0; accN = 0
            }
        }
    }

    fun series(): FloatArray = flux.toFloatArray()
}

object BeatGrid {
    /** [periodMs] is one beat; beat k of the track sits at [phaseMs] + k * period. */
    data class Grid(val periodMs: Double, val phaseMs: Double, val bpm: Double, val confidence: Double)

    private const val MIN_BPM = 60.0
    private const val MAX_BPM = 200.0

    /**
     * Fits a pulse grid to the onset envelope: for every candidate period the onsets are folded
     * onto a grid and the phase whose grid points sit closest to them is scored, with a soft
     * tolerance of about one frame so a beat that straddles two frames still counts. The winner is
     * then chosen with a mild preference for the 90-170 BPM band, because a pulse train fits its own
     * double just as well and something has to break that tie. Null when nothing fits.
     */
    fun estimate(onsets: FloatArray, fps: Double): Grid? {
        if (fps <= 0 || onsets.size < fps * 6) return null
        val nz = ArrayList<Int>(onsets.size)
        val weight = ArrayList<Float>(onsets.size)
        var total = 0.0
        for (i in onsets.indices) {
            val v = onsets[i]
            if (v > 0f) { nz.add(i); weight.add(v); total += v }
        }
        if (nz.size < 8 || total <= 0.0) return null

        val minP = 60.0 / MAX_BPM * fps
        val maxP = 60.0 / MIN_BPM * fps
        val sigma = 1.2
        var bestP = minP
        var bestPhi = 0.0
        var bestScore = -1.0
        var bestConc = 0.0
        var p = minP
        while (p <= maxP) {
            var conc = -1.0
            var phi = 0.0
            for (q in 0 until 24) {
                val ph = p * q / 24.0
                var s = 0.0
                for (j in nz.indices) {
                    val i = nz[j]
                    val k = Math.round((i - ph) / p).toDouble()
                    val d = i - (ph + k * p)
                    if (abs(d) < 2.5) s += weight[j] * exp(-d * d / (2 * sigma * sigma))
                }
                if (s > conc) { conc = s; phi = ph }
            }
            conc /= total
            val bpm = 60.0 * fps / p
            val z = ln(bpm / 120.0) / 0.45
            val score = conc * exp(-0.5 * z * z)
            if (score > bestScore) { bestScore = score; bestP = p; bestPhi = phi; bestConc = conc }
            p += 0.25
        }
        val periodMs = bestP * 1000.0 / fps
        if (periodMs < 250.0 || periodMs > 1100.0 || bestConc < 0.25) return null
        return Grid(periodMs, bestPhi * 1000.0 / fps, 60000.0 / periodMs, bestConc)
    }

    /**
     * Where the crossfade starts: the beat closest to [targetLenMs] before the end, so the fade
     * begins on a beat and the curve can still be anchored to the end of the track.
     */
    fun fadeStart(
        durationMs: Double,
        grid: Grid?,
        targetLenMs: Double,
        minLenMs: Double = 3_500.0,
        maxLenMs: Double = 13_000.0,
    ): Double {
        if (durationMs <= 0) return 0.0
        val target = (durationMs - targetLenMs).coerceIn(0.0, durationMs)
        if (grid == null || grid.periodMs < 100.0) return target
        val latest = durationMs - minLenMs
        val earliest = durationMs - maxLenMs
        if (latest <= earliest || latest <= 0) return target

        var b = grid.phaseMs
        if (b < earliest) b += ceil((earliest - b) / grid.periodMs) * grid.periodMs
        var bestBeat = -1.0
        var bestDist = Double.MAX_VALUE
        var guard = 0
        while (b <= latest && guard++ < 512) {
            val dist = abs(b - target)
            if (dist < bestDist) { bestDist = dist; bestBeat = b }
            b += grid.periodMs
        }
        return if (bestBeat >= 0.0) bestBeat else target
    }

    /** Equal-power crossfade gains for progress [p] in 0..1. */
    fun gains(p: Double): Pair<Double, Double> {
        val t = p.coerceIn(0.0, 1.0)
        return kotlin.math.cos(t * Math.PI / 2) to kotlin.math.sin(t * Math.PI / 2)
    }
}
