package bitchord.desktop

import kotlin.math.abs
import kotlin.math.ceil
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
class OnsetEnvelope(val sampleRate: Int = 44100, private val frame: Int = 1024) {
    private val flux = ArrayList<Float>(4096)
    private var acc = 0.0
    private var accN = 0
    private var lastLog = 0.0
    private var primed = false

    /** Onset strength per frame; a beat lands as a spike here. */
    val framesPerSecond: Double get() = sampleRate.toDouble() / frame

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
                    val d = (logE - lastLog).toFloat()
                    if (d > 0f) flux.add(d)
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
     * Autocorrelates the onset envelope over the 60-200 BPM lags and takes the strongest peak,
     * then finds the phase whose beat positions carry the most onset energy. Null when the audio
     * has no clear pulse (spoken word, ambient, a track that is one long pad).
     */
    fun estimate(onsets: FloatArray, fps: Double): Grid? {
        if (fps <= 0 || onsets.size < fps * 6) return null
        val mean = onsets.sumOf { it.toDouble() } / onsets.size
        val x = FloatArray(onsets.size) { (onsets[it] - mean).toFloat() }
        var energy = 0.0
        for (v in x) energy += v.toDouble() * v
        if (energy <= 0.0) return null

        val minLag = max(2, (60.0 / MAX_BPM * fps).toInt())
        val maxLag = (60.0 / MIN_BPM * fps).toInt()
        if (maxLag >= x.size / 2) return null

        val scores = DoubleArray(maxLag + 2)
        var best = minLag
        var bestScore = Double.NEGATIVE_INFINITY
        for (lag in minLag..maxLag) {
            var s = 0.0
            for (i in 0 until x.size - lag) s += x[i].toDouble() * x[i + lag]
            s /= (x.size - lag)
            // A lag at half the real tempo correlates nearly as well; weight the musical band.
            val bpm = 60.0 * fps / lag
            val w = when {
                bpm in 90.0..170.0 -> 1.0
                bpm in 70.0..90.0 || bpm in 170.0..MAX_BPM -> 0.85
                else -> 0.7
            }
            scores[lag] = s * w
            if (scores[lag] > bestScore) { bestScore = scores[lag]; best = lag }
        }

        val baseline = energy / x.size
        if (baseline <= 0.0) return null
        val confidence = bestScore / baseline
        if (confidence < 0.08) return null

        var period = best.toDouble()
        if (best > minLag && best < maxLag) {
            val a = scores[best - 1]
            val b = scores[best]
            val c = scores[best + 1]
            val den = a - 2 * b + c
            if (den != 0.0) period += 0.5 * (a - c) / den
        }
        val periodMs = period * 1000.0 / fps
        if (periodMs < 250.0 || periodMs > 1100.0) return null

        var bestPhase = 0.0
        var bestPhaseScore = Double.NEGATIVE_INFINITY
        val steps = 48
        for (s in 0 until steps) {
            val phi = period * s / steps
            var sum = 0.0
            var t = phi
            while (t < x.size) {
                val i = t.toInt()
                val frac = t - i
                val v = if (i + 1 < x.size) x[i] * (1 - frac) + x[i + 1] * frac else x[i].toDouble()
                sum += v
                t += period
            }
            if (sum > bestPhaseScore) { bestPhaseScore = sum; bestPhase = phi }
        }
        return Grid(periodMs, bestPhase * 1000.0 / fps, 60000.0 / periodMs, confidence)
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
