package bitchord.desktop

import com.music.bitchord.playback.smart.BeatGrid
import com.music.bitchord.playback.smart.OnsetEnvelope
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BeatGridTest {
    private val rate = 44100

    /** A kick drum every [bpm]-derived beat: a decaying 60 Hz thump, silence between. */
    private fun clicks(bpm: Double, seconds: Double, offsetSec: Double = 0.0): ShortArray {
        val n = (seconds * rate).toInt()
        val out = ShortArray(n * 2)
        val period = 60.0 / bpm
        var beat = offsetSec
        while (beat < seconds) {
            val start = (beat * rate).toInt()
            val len = (0.08 * rate).toInt()
            for (i in 0 until len) {
                val idx = start + i
                if (idx >= n) break
                val env = exp(-i / (0.02 * rate))
                val v = (sin(2 * PI * 60.0 * i / rate) * 20000 * env).toInt().toShort()
                out[idx * 2] = v
                out[idx * 2 + 1] = v
            }
            beat += period
        }
        return out
    }

    private fun envelope(bpm: Double, seconds: Double, offsetSec: Double = 0.0): OnsetEnvelope {
        val env = OnsetEnvelope(rate)
        val pcm = clicks(bpm, seconds, offsetSec)
        var i = 0
        val chunk = 4096
        while (i < pcm.size) {
            val take = minOf(chunk, pcm.size - i)
            env.push(pcm.copyOfRange(i, i + take), take)
            i += take
        }
        return env
    }

    @Test
    fun findsTheTempoOfAPulse() {
        for (bpm in listOf(90.0, 120.0, 128.0, 140.0)) {
            val env = envelope(bpm, 20.0)
            val grid = BeatGrid.estimate(env.series(), env.framesPerSecond)
            assertNotNull(grid, "no grid at $bpm BPM")
            val expected = 60000.0 / bpm
            assertTrue(
                abs(grid.periodMs - expected) < expected * 0.06,
                "at $bpm BPM expected a ${expected}ms beat, got ${grid.periodMs}ms",
            )
        }
    }

    @Test
    fun silenceHasNoGrid() {
        val env = OnsetEnvelope(rate)
        env.push(ShortArray(rate * 10), rate * 10)
        assertNull(BeatGrid.estimate(env.series(), env.framesPerSecond))
    }

    @Test
    fun fadeStartsOnABeatNearTheRequestedLength() {
        val env = envelope(120.0, 30.0)          // a beat every 500 ms
        val grid = BeatGrid.estimate(env.series(), env.framesPerSecond)!!
        val duration = 30_000.0
        val start = BeatGrid.fadeStart(duration, grid, 8_000.0)
        val len = duration - start
        assertTrue(len in 3_500.0..13_000.0, "fade length $len outside the musical window")
        // The fade has to land on a beat of the grid the estimator actually produced, which is a
        // measured period and not exactly 500 ms.
        val k = Math.round((start - grid.phaseMs) / grid.periodMs)
        val offBeat = abs(start - (grid.phaseMs + k * grid.periodMs))
        assertTrue(offBeat < 30.0, "fade starts $offBeat ms off the nearest beat")
        assertTrue(abs(len - 8_000.0) < 4_000.0, "fade length $len is not near the requested 8 s")
    }

    @Test
    fun noGridFallsBackToTheRequestedLength() {
        val start = BeatGrid.fadeStart(200_000.0, null, 6_000.0)
        assertEquals(194_000.0, start, 1.0)
    }

    @Test
    fun fadeReachesSilenceAtTheEnd() {
        // The curve is anchored to the track end: gain 1 at the start, 0 at the end.
        assertEquals(1.0, BeatGrid.gains(0.0).first, 1e-9)
        assertEquals(0.0, BeatGrid.gains(1.0).first, 1e-9)
        assertEquals(1.0, BeatGrid.gains(1.0).second, 1e-9)
        var prev = 1.0
        var p = 0.0
        while (p <= 1.0) {
            val (old, new) = BeatGrid.gains(p)
            assertTrue(old <= prev + 1e-9, "old gain is not falling at p=$p")
            prev = old
            // Equal power: the two gains together keep the level steady.
            assertTrue(abs(old * old + new * new - 1.0) < 1e-9, "not equal power at p=$p")
            p += 0.05
        }
    }
}
