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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.bytedeco.ffmpeg.global.avutil
import org.bytedeco.javacv.FFmpegFrameFilter
import org.bytedeco.javacv.FFmpegFrameGrabber
import org.bytedeco.javacv.FrameGrabber
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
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
    var shuffle by mutableStateOf(store.data.shuffle); private set
    var repeat by mutableIntStateOf(store.data.repeat); private set
    var sleepRemainingMs by mutableLongStateOf(0L); private set
    @Volatile private var fadeGain = 1f
    private var sleepJob: Job? = null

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
        val all = songs.map { it.copy(queueTier = QueueTier.CONTEXT) }
        val first = all.getOrNull(start) ?: all.first()
        queue = if (shuffle) listOf(first) + all.filter { it !== first }.shuffled() else all
        failures = 0
        startAt(if (shuffle) 0 else start)
    }

    /** Playing a single song starts its YouTube Music radio, like the phone app does. */
    fun playRadio(song: Song, name: String? = null) {
        sourceName = name ?: "Radio"
        queue = listOf(song)
        failures = 0
        startAt(0)
        if (Local.isLocal(song.videoId)) return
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
        if (index + 1 < queue.size) startAt(index + 1)
        else if (repeat == 1 && queue.isNotEmpty()) startAt(0)
        else stopAll()
    }

    /** The track ran to its end on its own: repeat-one replays it, otherwise move on. */
    private fun onTrackEnd() {
        if (repeat == 2) startAt(index) else next()
    }

    private fun nextIndexOrNull(): Int? =
        if (index + 1 < queue.size) index + 1 else if (repeat == 1 && queue.size > 1) 0 else null

    fun toggleShuffle() {
        shuffle = !shuffle
        store.edit { it.copy(shuffle = shuffle) }
        if (shuffle && index in queue.indices) {
            val head = queue.take(index + 1)
            queue = head + queue.drop(index + 1).shuffled()
        }
    }

    fun cycleRepeat() {
        repeat = (repeat + 1) % 3
        store.edit { it.copy(repeat = repeat) }
    }

    /** Stops playback after [minutes] (null cancels). The last 20 s fade out when fade-out is on. */
    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        fadeGain = 1f
        sleepRemainingMs = 0
        if (minutes == null) return
        val end = System.currentTimeMillis() + minutes * 60_000L
        sleepJob = scope.launch {
            while (true) {
                val left = end - System.currentTimeMillis()
                sleepRemainingMs = left.coerceAtLeast(0)
                if (left <= 0) break
                if (store.data.sleepFade && left < 20_000) fadeGain = (left / 20_000f).coerceIn(0f, 1f)
                delay(if (left < 20_000) 250 else 1000)
            }
            if (playing) togglePlay()
            fadeGain = 1f
            sleepRemainingMs = 0
        }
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
        if (Local.isLocal(cur.videoId)) return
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

    private fun openGrabber(song: Song, analysisRate: Float = 0f): FFmpegFrameGrabber {
        val local = Local.isLocal(song.videoId)
        val url = if (local) Local.path(song.videoId) else runBlocking { StreamResolver.resolve(song.videoId) }
        val headers = if (local) emptyMap() else StreamResolver.mediaHeadersFor(url)
        return FFmpegFrameGrabber(url).apply {
            headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.let { setOption("user_agent", it.value) }
            val extra = headers.filterKeys { !it.equals("User-Agent", true) }
                .entries.joinToString("") { "${it.key}: ${it.value}\r\n" }
            if (extra.isNotEmpty()) setOption("headers", extra)
            if (!local) {
                setOption("reconnect", "1")
                setOption("reconnect_streamed", "1")
                setOption("reconnect_delay_max", "5")
            }
            if (analysisRate > 0f) {
                audioChannels = 1
                sampleRate = analysisRate.toInt()
                sampleFormat = avutil.AV_SAMPLE_FMT_FLT
                sampleMode = FrameGrabber.SampleMode.FLOAT
            } else {
                audioChannels = 2
                sampleRate = 44100
                sampleFormat = avutil.AV_SAMPLE_FMT_S16
                sampleMode = FrameGrabber.SampleMode.SHORT
            }
            start()
        }
    }

    /** Next block of interleaved stereo samples, or null at the end of the stream. */
    private fun newFilter(speed: Float): FFmpegFrameFilter = FFmpegFrameFilter("atempo=$speed", 2).apply {
        sampleRate = 44100
        sampleFormat = avutil.AV_SAMPLE_FMT_S16
        start()
    }

    private fun grabShorts(gr: FFmpegFrameGrabber, flt: FFmpegFrameFilter? = null): ShortArray? {
        while (true) {
            val frame = gr.grabSamples() ?: return null
            val out = if (flt != null) { flt.push(frame); flt.pullSamples() ?: continue } else frame
            val sb = out.samples?.getOrNull(0) as? ShortBuffer ?: continue
            val arr = ShortArray(sb.remaining())
            sb.get(arr)
            if (arr.isNotEmpty()) return arr
        }
    }

    private fun runTrack(g: Int, song: Song) {
        var grabber: FFmpegFrameGrabber? = null
        var line: SourceDataLine? = null
        val pre = AtomicReference<FFmpegFrameGrabber?>(null)
        var preIdx = -1
        var preStarted = false
        var flt: FFmpegFrameFilter? = null
        var nflt: FFmpegFrameFilter? = null
        val plan = java.util.concurrent.atomic.AtomicLong(-1)
        fun startPlan(s: Song, durMs: Long) {
            plan.set(-1)
            if (!store.data.autoMix || durMs < 45_000 || !AutoMix.ready()) return
            Thread({ runCatching { AutoMix.plan(s, durMs) { r -> openGrabber(s, r) } }.getOrNull()?.let { plan.set(it) } }, "bitchord-automix").apply { isDaemon = true; start() }
        }
        try {
            grabber = openGrabber(song)
            if (g != gen) return
            if (grabber.lengthInTime > 0) durationMs = grabber.lengthInTime / 1000
            startPlan(song, durationMs)
            var ln = openLine()
            line = ln
            ln.start()
            loading = false
            failures = 0
            var base = 0L
            var lastPos = -1000L
            var bytes = ByteArray(16384)
            val eq = Equalizer()
            var silentRun = 0
            // Samples already pulled from the next track for the fade, kept for when it takes over.
            var pend = ShortArray(0)
            var pendPos = 0
            var pulledNext = 0L
            var finished = false
            var spd = 1f
            fun posMs() = base + (ln.microsecondPosition / 1000 * spd).toLong()
            while (g == gen) {
                if (seekReq >= 0) {
                    val t = seekReq
                    seekReq = -1
                    ln.stop(); ln.flush(); ln.close()
                    runCatching { grabber!!.setAudioTimestamp(t * 1000) }
                    base = t
                    ln = openLine()
                    line = ln
                    runCatching { flt?.close() }
                    flt = if (spd != 1f) newFilter(spd) else null
                    if (!paused) ln.start()
                }
                if (paused) {
                    if (ln.isRunning) ln.stop()
                    Thread.sleep(40)
                    continue
                } else if (!ln.isRunning) {
                    ln.start()
                }
                val d = store.data
                if (d.speed != spd) {
                    val at = posMs()
                    spd = d.speed
                    runCatching { flt?.close() }
                    flt = if (spd != 1f) newFilter(spd) else null
                    base = at - (ln.microsecondPosition / 1000 * spd).toLong()
                }
                var buf: ShortArray?
                if (pendPos < pend.size) {
                    buf = pend.copyOfRange(pendPos, pend.size); pend = ShortArray(0); pendPos = 0
                } else buf = grabShorts(grabber!!, flt)
                val posNow = posMs()
                val remaining = if (durationMs > 0) durationMs - posNow else Long.MAX_VALUE
                val planned = plan.get()
                val cfMs = if (d.autoMix) {
                    if (planned > 0 && durationMs > planned) durationMs - planned else max(d.crossfadeSec, 6) * 1000L
                } else d.crossfadeSec * 1000L

                // Warm up the next track a little before the fade, off the audio thread.
                if (cfMs > 0 && !preStarted && repeat != 2 && remaining <= cfMs + 15_000) {
                    preStarted = true
                    val ni = nextIndexOrNull()
                    if (ni != null) {
                        preIdx = ni
                        val ns = queue[ni]
                        Thread({ runCatching { pre.set(openGrabber(ns)) } }, "bitchord-prefetch").apply { isDaemon = true; start() }
                    }
                }
                val nextG = pre.get()
                val fading = cfMs > 0 && nextG != null && buf != null && remaining <= cfMs
                if (buf == null || (fading && remaining <= 0)) {
                    if (nextG != null && preIdx >= 0 && cfMs > 0) {
                        // Hand the line over to the next track without a gap.
                        runCatching { grabber!!.stop(); grabber.release() }
                        grabber = nextG
                        pre.set(null)
                        index = preIdx
                        val s = queue[index]
                        store.recordPlay(s)
                        durationMs = if (nextG.lengthInTime > 0) nextG.lengthInTime / 1000 else parseDuration(s.durationText)
                        val consumedMs = (pulledNext / 2 * 1000 / 44100 * spd).toLong()
                        base = consumedMs - (ln.microsecondPosition / 1000 * spd).toLong()
                        runCatching { flt?.close() }
                        flt = nflt; nflt = null
                        positionMs = consumedMs
                        pulledNext = 0; preStarted = false; preIdx = -1; fillingFor = null
                        startPlan(s, durationMs)
                        maybeFillAutoplay()
                        if (buf == null) continue
                    } else if (buf == null) { finished = true; break }
                }
                val block = buf ?: continue
                var n = block.size
                if (fading && nextG != null) {
                    // Equal-power fade: pull the same number of samples from the next track.
                    if (nflt == null && spd != 1f) nflt = newFilter(spd)
                    var nextBuf = ShortArray(n)
                    var filled = 0
                    while (filled < n) {
                        val more = grabShorts(nextG, nflt) ?: break
                        val take = minOf(more.size, n - filled)
                        System.arraycopy(more, 0, nextBuf, filled, take)
                        filled += take
                        if (take < more.size) { pend = more; pendPos = take; break }
                    }
                    pulledNext += filled
                    val blockMs = n / 2 * 1000.0 / 44100 * spd
                    val p0 = 1.0 - remaining.toDouble() / cfMs
                    val p1 = (1.0 - (remaining - blockMs) / cfMs)
                    for (k in 0 until n) {
                        val pr = (p0 + (p1 - p0) * k / n).coerceIn(0.0, 1.0)
                        val ga = kotlin.math.cos(pr * Math.PI / 2)
                        val gb = kotlin.math.sin(pr * Math.PI / 2)
                        block[k] = (block[k] * ga + nextBuf[k] * gb).toInt().coerceIn(-32768, 32767).toShort()
                    }
                } else if (d.skipSilence && !fading) {
                    // Drop stretches of near-silence longer than about a third of a second.
                    if (peak(block, n) < 300) {
                        silentRun += n
                        if (silentRun > 44100 * 2 / 3) { base += (n / 2 * 1000L / 44100 * spd).toLong(); continue }
                    } else silentRun = 0
                }
                eq.configure(d.eqEnabled, d.eqBands)
                eq.process(block, n)
                if (bytes.size < n * 2) bytes = ByteArray(n * 2)
                val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                val v = vol * fadeGain
                for (k in 0 until n) bb.putShort((block[k] * v).toInt().toShort())
                ln.write(bytes, 0, n * 2)
                val pos = posMs()
                if (kotlin.math.abs(pos - lastPos) >= 250) { positionMs = pos; lastPos = pos }
            }
            if (finished && g == gen) {
                ln.drain()
                if (g == gen) { positionMs = durationMs; onTrackEnd() }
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
            runCatching { flt?.close(); nflt?.close() }
            runCatching { pre.getAndSet(null)?.let { it.stop(); it.release() } }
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
