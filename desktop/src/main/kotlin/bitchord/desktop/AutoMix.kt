package bitchord.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.music.bitchord.playback.smart.BeatTracker
import com.music.bitchord.playback.smart.MelSpectrogram
import com.music.bitchord.playback.smart.NativeAnalysisLibrary
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Beat-aware transitions. The phone's Beat This! model finds the bars at the end of the song;
 * the crossfade then starts on a downbeat so the next track enters on the bar, not mid-phrase.
 * The model is downloaded once, the first time Auto Mix is turned on.
 */
object AutoMix {
    private const val MODEL_URL = "https://github.com/3bdElkhaleq/Vexa/releases/download/models-v1/beat_this_final0_q8.onnx"
    private const val MODEL_BYTES = 23_138_816L

    var status by mutableStateOf("")
    lateinit var dir: File

    @Volatile private var tracker: BeatTracker? = null
    @Volatile private var preparing = false

    private fun modelFile() = File(dir, "models/beat_this_final0_q8.onnx")
    fun ready(): Boolean = ::dir.isInitialized && modelFile().let { it.exists() && it.length() == MODEL_BYTES }

    /** Downloads the model if needed and loads the native analysis library. */
    fun prepare(onDone: (Boolean) -> Unit = {}) {
        if (preparing) return
        preparing = true
        Thread({
            val ok = runCatching {
                if (!ready()) download()
                installNative()
                status = ""
                true
            }.getOrElse {
                status = "Auto Mix setup failed: ${it.message ?: it.javaClass.simpleName}"
                false
            }
            preparing = false
            onDone(ok)
        }, "automix-prepare").apply { isDaemon = true; start() }
    }

    private fun download() {
        val out = modelFile().also { it.parentFile.mkdirs() }
        val part = File(out.path + ".part")
        var url = URL(MODEL_URL)
        var conn = url.openConnection() as HttpURLConnection
        var hops = 0
        while (conn.responseCode in 300..399 && hops++ < 5) {
            url = URL(conn.getHeaderField("Location")); conn.disconnect(); conn = url.openConnection() as HttpURLConnection
        }
        val total = conn.contentLengthLong.takeIf { it > 0 } ?: MODEL_BYTES
        var done = 0L
        conn.inputStream.use { input ->
            part.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                var last = -1
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    o.write(buf, 0, n); done += n
                    val pct = (done * 100 / total).toInt()
                    if (pct != last) { last = pct; status = "Auto Mix: one-time download of the beat model (about 23 MB) $pct%" }
                }
            }
        }
        check(part.length() == MODEL_BYTES) { "download incomplete" }
        out.delete(); part.renameTo(out)
    }

    @Volatile private var nativeInstalled = false
    private fun installNative() {
        if (nativeInstalled) return
        val target = File(dir, "native/bitchord_analysis.dll").also { it.parentFile.mkdirs() }
        val res = AutoMix::class.java.getResourceAsStream("/native/bitchord_analysis.dll")
            ?: error("analysis library missing from this build")
        res.use { i -> target.outputStream().use { i.copyTo(it) } }
        NativeAnalysisLibrary.install { System.load(target.absolutePath) }
        nativeInstalled = true
    }

    /**
     * Where the closing crossfade should start, in ms from the start of the song, or null when the
     * tail has no reliable bar grid. Decodes the last ~30 s as mono at the model's rate.
     */
    fun plan(song: com.music.bitchord.data.model.Song, durationMs: Long, open: (Float) -> org.bytedeco.javacv.FFmpegFrameGrabber): Long? {
        if (!ready() || !nativeInstalled || !MelSpectrogram.available) return null
        val rate = MelSpectrogram.sampleRate
        val durSec = durationMs / 1000.0
        val startSec = max(0.0, durSec - BeatTracker.WINDOW_SECONDS)
        val gr = open(rate.toFloat())
        try {
            gr.setAudioTimestamp((startSec * 1_000_000).toLong())
            val want = (BeatTracker.WINDOW_SECONDS * rate).toInt()
            val pcm = FloatArray(want)
            var n = 0
            while (n < want) {
                val f = gr.grabSamples() ?: break
                val fb = f.samples?.getOrNull(0) as? FloatBuffer ?: continue
                val take = min(fb.remaining(), want - n)
                fb.get(pcm, n, take); n += take
            }
            if (n < rate * 8) return null
            val t = tracker ?: BeatTracker({ modelFile().absolutePath }, { 2 }).also { tracker = it }
            val grid = t.track(pcm.copyOf(n), startSec) ?: return null
            if (grid.downbeats.isEmpty() || grid.bpm !in 60.0..200.0) return null
            val len = (grid.beatInterval * 8).coerceIn(4.0, 10.0)
            val target = durSec - len
            val pick = grid.downbeats.filter { durSec - it in 3.0..12.0 }.minByOrNull { abs(it - target) } ?: return null
            return (pick * 1000).toLong()
        } finally {
            runCatching { gr.stop(); gr.release() }
        }
    }
}
