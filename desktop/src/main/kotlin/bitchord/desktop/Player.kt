package bitchord.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.innertube.StreamResolver
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.bytedeco.ffmpeg.global.avutil
import org.bytedeco.javacv.FFmpegFrameGrabber
import org.bytedeco.javacv.FrameGrabber
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine

/** Queue plus audio engine. Streams are resolved by the shared StreamResolver and decoded with ffmpeg. */
class Player(private val scope: CoroutineScope, private val store: Store) {
    var queue by mutableStateOf<List<Song>>(emptyList()); private set
    var index by mutableIntStateOf(-1); private set
    var playing by mutableStateOf(false); private set
    var loading by mutableStateOf(false); private set
    var positionMs by mutableLongStateOf(0L); private set
    var durationMs by mutableLongStateOf(0L); private set
    var error by mutableStateOf<String?>(null); private set
    var volume by mutableFloatStateOf(store.data.volume); private set
    var autoplay by mutableStateOf(store.data.autoplay); private set
    var sourceName by mutableStateOf<String?>(null); private set

    val current: Song? get() = queue.getOrNull(index)

    @Volatile private var gen = 0
    @Volatile private var paused = false
    @Volatile private var seekReq = -1L
    @Volatile private var vol = volume
    private var fillingFor: String? = null
    private var failures = 0

    // ---- queue operations -------------------------------------------------

    /** Plays a list as its own context (album, playlist, favorites). */
    fun playContext(songs: List<Song>, start: Int = 0, name: String? = null) {
        if (songs.isEmpty()) return
        sourceName = name
        queue = songs.map { it.copy(queueTier = QueueTier.CONTEXT) }
        failures = 0
        startAt(start)
    }

    /** Playing a single song starts its YouTube Music radio, like the phone app does. */
    fun playRadio(song: Song, name: String? = null) {
        sourceName = name ?: "Radio"
        queue = listOf(song)
        failures = 0
        startAt(0)
        scope.launch(Dispatchers.IO) {
            YtMusicRepository.radio(song.videoId).onSuccess { list ->
                if (current?.videoId != song.videoId) return@onSuccess
                val rest = list.filter { it.videoId != song.videoId }.map { it.copy(queueTier = QueueTier.AUTOPLAY) }
                queue = listOf(queue.first()) + rest
            }
        }
    }

    fun playNext(song: Song) {
        val at = (index + 1).coerceIn(0, queue.size)
        queue = queue.toMutableList().apply { add(at, song.copy(queueTier = QueueTier.USER_QUEUE)) }
        if (index < 0) startAt(0)
    }

    fun addToQueue(song: Song) {
        val s = song.copy(queueTier = QueueTier.USER_QUEUE)
        queue = queue + s
        if (index < 0) startAt(queue.size - 1)
    }

    fun playIndex(i: Int) { failures = 0; startAt(i) }

    fun removeAt(i: Int) {
        if (i !in queue.indices || i == index) return
        queue = queue.toMutableList().apply { removeAt(i) }
        if (i < index) index -= 1
    }

    // ---- transport ----------------------------------------------------------

    fun togglePlay() {
        if (current == null) return
        if (!playing && positionMs >= durationMs && durationMs > 0) { startAt(index); return }
        paused = !paused
        playing = !paused
    }

    fun next() {
        if (index + 1 < queue.size) startAt(index + 1) else stopAll()
    }

    fun previous() {
        if (positionMs > 3000 || index <= 0) seekTo(0) else startAt(index - 1)
    }

    fun seekTo(ms: Long) {
        val t = ms.coerceIn(0, if (durationMs > 0) durationMs else Long.MAX_VALUE)
        positionMs = t
        seekReq = t
    }

    fun changeVolume(v: Float) {
        volume = v.coerceIn(0f, 1f)
        vol = volume
        store.setVolume(volume)
    }

    fun changeAutoplay(on: Boolean) {
        autoplay = on
        store.setAutoplay(on)
        if (on) maybeFillAutoplay()
    }

    private fun stopAll() {
        gen++
        playing = false
        loading = false
    }

    // ---- engine ---------------------------------------------------------------

    private fun startAt(i: Int) {
        if (i !in queue.indices) { stopAll(); return }
        index = i
        val song = queue[i]
        error = null
        positionMs = 0
        durationMs = parseDuration(song.durationText)
        loading = true
        playing = true
        paused = false
        seekReq = -1
        val g = ++gen
        store.recordPlay(song)
        Thread({ runTrack(g, song) }, "bitchord-audio").apply { isDaemon = true; start() }
        maybeFillAutoplay()
    }

    /** AutoPlay: when the queue is about to run out, append what YouTube Music would play next. */
    private fun maybeFillAutoplay() {
        if (!autoplay) return
        val cur = current ?: return
        if (index < queue.size - 2) return
        if (fillingFor == cur.videoId) return
        fillingFor = cur.videoId
        scope.launch(Dispatchers.IO) {
            YtMusicRepository.radio(cur.videoId).onSuccess { list ->
                val have = queue.map { it.videoId }.toSet()
                val add = list.filter { it.videoId !in have }
                    .map { it.copy(queueTier = QueueTier.AUTOPLAY) }
                    .take(25)
                if (add.isNotEmpty()) queue = queue + add
            }
        }
    }

    private fun openLine(): SourceDataLine {
        val fmt = AudioFormat(44100f, 16, 2, true, false)
        val line = AudioSystem.getLine(DataLine.Info(SourceDataLine::class.java, fmt)) as SourceDataLine
        line.open(fmt, 44100 * 4 / 2)
        return line
    }

    private fun runTrack(g: Int, song: Song) {
        var grabber: FFmpegFrameGrabber? = null
        var line: SourceDataLine? = null
        try {
            val url = runBlocking { StreamResolver.resolve(song.videoId) }
            if (g != gen) return
            val headers = StreamResolver.mediaHeadersFor(url)
            grabber = FFmpegFrameGrabber(url).apply {
                headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.let { setOption("user_agent", it.value) }
                val extra = headers.filterKeys { !it.equals("User-Agent", true) }
                    .entries.joinToString("") { "${it.key}: ${it.value}\r\n" }
                if (extra.isNotEmpty()) setOption("headers", extra)
                setOption("reconnect", "1")
                setOption("reconnect_streamed", "1")
                setOption("reconnect_delay_max", "5")
                audioChannels = 2
                sampleRate = 44100
                sampleFormat = avutil.AV_SAMPLE_FMT_S16
                sampleMode = FrameGrabber.SampleMode.SHORT
                start()
            }
            if (g != gen) return
            if (grabber.lengthInTime > 0) durationMs = grabber.lengthInTime / 1000
            var ln = openLine()
            line = ln
            ln.start()
            loading = false
            failures = 0
            var base = 0L
            var lastPos = -1000L
            var bytes = ByteArray(8192)
            var finished = false
            while (g == gen) {
                if (seekReq >= 0) {
                    val t = seekReq
                    seekReq = -1
                    ln.stop(); ln.flush(); ln.close()
                    runCatching { grabber.setAudioTimestamp(t * 1000) }
                    base = t
                    ln = openLine()
                    line = ln
                    if (!paused) ln.start()
                }
                if (paused) {
                    if (ln.isRunning) ln.stop()
                    Thread.sleep(40)
                    continue
                } else if (!ln.isRunning) {
                    ln.start()
                }
                val frame = grabber.grabSamples()
                if (frame == null) { finished = true; break }
                val sb = frame.samples?.getOrNull(0) as? ShortBuffer ?: continue
                val n = sb.remaining()
                if (bytes.size < n * 2) bytes = ByteArray(n * 2)
                val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                val v = vol
                for (k in 0 until n) bb.putShort((sb.get() * v).toInt().toShort())
                ln.write(bytes, 0, n * 2)
                val pos = base + ln.microsecondPosition / 1000
                if (kotlin.math.abs(pos - lastPos) >= 250) { positionMs = pos; lastPos = pos }
            }
            if (finished && g == gen) {
                ln.drain()
                if (g == gen) { positionMs = durationMs; next() }
            }
        } catch (t: Throwable) {
            if (g == gen) {
                error = t.message ?: t.javaClass.simpleName
                loading = false
                failures++
                if (failures < 3 && index + 1 < queue.size) {
                    Thread.sleep(600)
                    if (g == gen) next()
                } else {
                    playing = false
                }
            }
        } finally {
            runCatching { line?.stop(); line?.close() }
            runCatching { grabber?.stop(); grabber?.release() }
        }
    }

    companion object {
        fun parseDuration(text: String?): Long {
            if (text.isNullOrBlank()) return 0
            val parts = text.trim().split(":").mapNotNull { it.toLongOrNull() }
            if (parts.isEmpty()) return 0
            return parts.fold(0L) { acc, p -> acc * 60 + p } * 1000
        }
    }
}
