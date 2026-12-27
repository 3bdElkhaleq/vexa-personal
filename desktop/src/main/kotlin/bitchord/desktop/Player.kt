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
import com.music.bitchord.playback.smart.BeatGrid
import com.music.bitchord.playback.smart.OnsetEnvelope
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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine

/**
 * Queue plus audio engine. Streams are resolved by the shared StreamResolver and decoded with ffmpeg.
 *
 * Transitions are driven off the decoded timeline, never off the sound card's clock: the line only
 * knows how much audio has been written, which lags the decoder by its own buffer and does not move
 * at all while a track is paused, so scheduling a fade from it put the fade in the wrong place.
 */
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
    /** What the last transition did, for the settings screen. */
    var transitionNote by mutableStateOf(""); private set
    @Volatile private var fadeGain = 1f
    @Volatile private var livePositionMs = 0L
    private var sleepJob: Job? = null

    val current: Song? get() = queue.getOrNull(index)

    @Volatile private var gen = 0
    @Volatile private var paused = false
    @Volatile private var seekReq = -1L
    @Volatile private var vol = volume
    private var fillingFor: String? = null
    private var failures = 0
    private var lastSessionSave = 0L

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

    /** Remembers where the queue was, so Home can offer to pick it up again. */
    fun saveSession() {
        if (queue.isEmpty() || index !in queue.indices) return
        val snap = SessionRec(
            songs = queue.take(300).map { it.toRec() },
            index = index,
            positionMs = livePositionMs,
            name = sourceName,
            at = System.currentTimeMillis(),
        )
        store.edit { it.copy(session = snap) }
        lastSessionSave = System.currentTimeMillis()
    }

    // ---- engine ---------------------------------------------------------------

    private fun startAt(i: Int) {
        if (i !in queue.indices) { stopAll(); return }
        index = i
        val song = queue[i]
        error = null
        positionMs = 0
        livePositionMs = 0
        durationMs = parseDuration(song.durationText)
        loading = true
        playing = true
        paused = false
        seekReq = -1
        val g = ++gen
        store.recordPlay(song)
        saveSession()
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

    private fun newFilter(speed: Float): FFmpegFrameFilter = FFmpegFrameFilter("atempo=$speed", 2).apply {
        sampleRate = 44100
        sampleFormat = avutil.AV_SAMPLE_FMT_S16
        start()
    }

    /** Next block of interleaved stereo samples, or null at the end of the stream. */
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
        var flt: FFmpegFrameFilter? = null
        var nflt: FFmpegFrameFilter? = null
        val pre = AtomicReference<FFmpegFrameGrabber?>(null)
        var preIdx = -1
        var preStarted = false
        var preAttempts = 0
        var pend = ShortArray(0)
        var pendPos = 0
        var bytes = ByteArray(16384)
        val eq = Equalizer()
        val onset = OnsetEnvelope()
        // The track's own timeline, in milliseconds of source audio.
        var decMs = 0.0
        var curDur = 0.0
        var fadeStart = -1.0
        var fadeLen = 0.0
        var blending = false
        var nextMs = 0.0
        var finished = false
        var carryFrom = 1f
        var carryLeft = 0
        var silentRun = 0
        var lastPos = -1000.0
        var spd = 1f

        fun blockMs(frames: Int) = frames * 1000.0 * spd / 44100.0

        fun handOver(p: Double) {
            val nextG = pre.getAndSet(null) ?: return
            runCatching { grabber?.stop(); grabber?.release() }
            grabber = nextG
            index = preIdx.coerceAtLeast(0)
            val s = queue.getOrNull(index)
            if (s != null) {
                store.recordPlay(s)
                durationMs = if (nextG.lengthInTime > 0) nextG.lengthInTime / 1000 else parseDuration(s.durationText)
            }
            curDur = durationMs.toDouble()
            // A click guard when the old track's audio ran out before the curve did.
            if (p < 0.98) { carryFrom = sin(p * Math.PI / 2).toFloat(); carryLeft = 6615 }
            decMs = nextMs
            positionMs = decMs.toLong()
            livePositionMs = positionMs
            blending = false
            fadeStart = -1.0
            fadeLen = 0.0
            nextMs = 0.0
            preStarted = false
            preIdx = -1
            preAttempts = 0
            pend = ShortArray(0)
            pendPos = 0
            onset.reset()
            runCatching { flt?.close() }
            flt = nflt
            nflt = null
            maybeFillAutoplay()
            saveSession()
        }

        try {
            grabber = openGrabber(song)
            if (g != gen) return
            if (grabber.lengthInTime > 0) durationMs = grabber.lengthInTime / 1000
            curDur = durationMs.toDouble()
            spd = store.data.speed
            var ln = openLine()
            line = ln
            ln.start()
            loading = false
            failures = 0

            while (g == gen) {
                if (seekReq >= 0) {
                    val t = seekReq
                    seekReq = -1
                    ln.stop(); ln.flush(); ln.close()
                    runCatching { grabber!!.setAudioTimestamp(t * 1000) }
                    decMs = t.toDouble()
                    positionMs = t
                    livePositionMs = t
                    blending = false
                    fadeStart = -1.0
                    fadeLen = 0.0
                    nextMs = 0.0
                    pend = ShortArray(0); pendPos = 0
                    onset.reset()
                    ln = openLine()
                    line = ln
                    runCatching { flt?.close() }
                    flt = if (spd != 1f) newFilter(spd) else null
                    runCatching { nflt?.close() }
                    nflt = null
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
                    spd = d.speed
                    runCatching { flt?.close() }
                    flt = if (spd != 1f) newFilter(spd) else null
                }

                // Plan the transition while there is still time to fetch the next stream.
                if (fadeStart < 0 && curDur > 25_000 && decMs >= curDur - 45_000) {
                    val target = when {
                        d.autoMix -> 8_000.0
                        d.crossfadeSec > 0 -> d.crossfadeSec * 1000.0
                        else -> 0.0
                    }
                    if (target > 0) {
                        val grid = BeatGrid.estimate(onset.series(), onset.framesPerSecond)
                        fadeStart = BeatGrid.fadeStart(curDur, grid, target)
                        fadeLen = (curDur - fadeStart).coerceAtLeast(600.0)
                        transitionNote = if (grid != null) {
                            "Fade ${(fadeLen / 1000).toInt()} s from a beat (${grid.bpm.toInt()} BPM)"
                        } else {
                            "Fade ${(fadeLen / 1000).toInt()} s (no clear beat found)"
                        }
                    } else {
                        fadeStart = -2.0 // transitions are off for this track
                    }
                }

                if (fadeStart > 0 && !preStarted && decMs >= fadeStart - 20_000) {
                    val ni = nextIndexOrNull()
                    if (ni == null) {
                        preStarted = true
                    } else if (preAttempts < 2) {
                        preAttempts++
                        preStarted = true
                        preIdx = ni
                        val ns = queue[ni]
                        Thread({
                            runCatching { pre.set(openGrabber(ns)) }
                                .onFailure { preStarted = false }
                        }, "bitchord-prefetch").apply { isDaemon = true; start() }
                    } else preStarted = true
                }

                val nextG = pre.get()
                if (!blending && fadeStart > 0 && decMs >= fadeStart && nextG != null) blending = true

                var block: ShortArray?
                if (pendPos < pend.size) {
                    block = pend.copyOfRange(pendPos, pend.size)
                    pend = ShortArray(0); pendPos = 0
                } else {
                    block = grabShorts(grabber!!, flt)
                }

                if (block == null) {
                    if (nextG != null && preIdx >= 0 && fadeStart > 0) {
                        val p = if (fadeLen > 0) ((decMs - fadeStart) / fadeLen).coerceIn(0.0, 1.0) else 1.0
                        handOver(p)
                        continue
                    }
                    finished = true
                    break
                }

                val frames = block.size / 2
                val ms = blockMs(frames)
                val p = if (fadeLen > 0) ((decMs - fadeStart) / fadeLen).coerceIn(0.0, 1.0) else 0.0
                val inWindow = fadeStart > 0 && decMs >= fadeStart

                onset.push(block, block.size)

                if (blending && nextG != null) {
                    // Equal-power blend: the outgoing track falls to silence exactly as the incoming
                    // one reaches full level, and the incoming one carries the line from there.
                    if (nflt == null && spd != 1f) nflt = newFilter(spd)
                    val nb = ShortArray(block.size)
                    var filled = 0
                    while (filled < block.size) {
                        val more = grabShorts(nextG, nflt) ?: break
                        val take = minOf(more.size, block.size - filled)
                        System.arraycopy(more, 0, nb, filled, take)
                        filled += take
                        if (take < more.size) { pend = more; pendPos = take; break }
                    }
                    val (go, gn) = BeatGrid.gains(p)
                    for (k in 0 until block.size) {
                        val v = if (k < filled) block[k] * go + nb[k] * gn else block[k] * go
                        block[k] = v.toInt().coerceIn(-32768, 32767).toShort()
                    }
                    nextMs += blockMs(filled / 2)
                } else if (inWindow) {
                    // No next stream yet (end of the queue, or it is still resolving): fade this one
                    // out to silence so the song never stops on a cut.
                    val go = cos(p * Math.PI / 2)
                    for (k in 0 until block.size) {
                        block[k] = (block[k] * go).toInt().coerceIn(-32768, 32767).toShort()
                    }
                } else if (d.skipSilence) {
                    if (peak(block, block.size) < 300) {
                        silentRun += frames
                        if (silentRun > 44100 * 2 / 3) { decMs += ms; continue }
                    } else silentRun = 0
                }

                eq.configure(d.eqEnabled, d.eqBands)
                eq.process(block, block.size)

                if (bytes.size < block.size * 2) bytes = ByteArray(block.size * 2)
                val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                val v0 = vol * fadeGain
                for (k in 0 until block.size) {
                    var v = block[k] * v0
                    if (carryLeft > 0) {
                        val t = 1f - carryLeft / 6615f
                        v *= carryFrom + (1f - carryFrom) * t
                        carryLeft--
                    }
                    bb.putShort(v.toInt().coerceIn(-32768, 32767).toShort())
                }
                ln.write(bytes, 0, block.size * 2)

                decMs += ms
                if (abs(decMs - lastPos) >= 250) {
                    lastPos = decMs
                    positionMs = decMs.toLong()
                    livePositionMs = positionMs
                    if (System.currentTimeMillis() - lastSessionSave > 15_000) saveSession()
                }

                // The curve is done: hand the line to the next track on the same line object, so
                // nothing is re-opened and nothing gaps.
                val pAfter = if (fadeLen > 0) ((decMs - fadeStart) / fadeLen).coerceIn(0.0, 1.0) else 0.0
                if (blending && nextG != null && pAfter >= 1.0) {
                    handOver(1.0)
                }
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
