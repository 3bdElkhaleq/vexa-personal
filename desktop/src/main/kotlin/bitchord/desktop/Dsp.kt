package bitchord.desktop

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

val EQ_FREQS = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)

val EQ_PRESETS: Map<String, List<Float>> = linkedMapOf(
    "Flat" to listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
    "Bass boost" to listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
    "Treble boost" to listOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f),
    "Vocal" to listOf(-2f, -2f, -1f, 1f, 3f, 4f, 3f, 1f, 0f, -1f),
    "Rock" to listOf(4f, 3f, 1f, -1f, -2f, 0f, 2f, 3f, 4f, 4f),
    "Pop" to listOf(-1f, 1f, 3f, 4f, 3f, 0f, -1f, -1f, 1f, 2f),
    "Electronic" to listOf(5f, 4f, 1f, 0f, -2f, 2f, 1f, 2f, 4f, 5f),
    "Acoustic" to listOf(3f, 3f, 2f, 1f, 2f, 2f, 3f, 3f, 2f, 1f),
)

/** Ten peaking filters (RBJ biquads) on interleaved stereo 16-bit samples. */
class Equalizer {
    private class Band {
        var b0 = 1.0; var b1 = 0.0; var b2 = 0.0; var a1 = 0.0; var a2 = 0.0
        val x1 = DoubleArray(2); val x2 = DoubleArray(2); val y1 = DoubleArray(2); val y2 = DoubleArray(2)
    }

    private val bands = Array(10) { Band() }
    private var applied: List<Float>? = null
    private var active = false

    fun configure(enabled: Boolean, gains: List<Float>, sampleRate: Float = 44100f) {
        if (!enabled || gains.all { abs(it) < 0.05f }) { active = false; applied = null; return }
        if (gains == applied) { active = true; return }
        for (i in 0 until 10) {
            val g = gains.getOrElse(i) { 0f }.toDouble()
            val b = bands[i]
            val a = 10.0.pow(g / 40.0)
            val w0 = 2 * PI * EQ_FREQS[i] / sampleRate
            val alpha = sin(w0) / (2 * 1.4)
            val a0 = 1 + alpha / a
            b.b0 = (1 + alpha * a) / a0
            b.b1 = (-2 * cos(w0)) / a0
            b.b2 = (1 - alpha * a) / a0
            b.a1 = (-2 * cos(w0)) / a0
            b.a2 = (1 - alpha / a) / a0
        }
        applied = gains.toList()
        active = true
    }

    fun process(buf: ShortArray, n: Int) {
        if (!active) return
        // Headroom: a boosted band must not clip, so pull the whole signal down by the largest boost.
        val boost = (applied ?: return).maxOrNull()?.coerceAtLeast(0f) ?: 0f
        val pre = 10.0.pow(-boost / 20.0)
        var i = 0
        while (i < n) {
            val ch = i and 1
            var x = buf[i] * pre
            for (b in bands) {
                val y = b.b0 * x + b.b1 * b.x1[ch] + b.b2 * b.x2[ch] - b.a1 * b.y1[ch] - b.a2 * b.y2[ch]
                b.x2[ch] = b.x1[ch]; b.x1[ch] = x
                b.y2[ch] = b.y1[ch]; b.y1[ch] = y
                x = y
            }
            buf[i] = x.toInt().coerceIn(-32768, 32767).toShort()
            i++
        }
    }
}

fun peak(buf: ShortArray, n: Int): Int {
    var p = 0
    for (i in 0 until n) { val v = abs(buf[i].toInt()); if (v > p) p = v }
    return p
}
