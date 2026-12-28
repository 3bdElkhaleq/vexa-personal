package bitchord.desktop

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.music.bitchord.data.DebugLog
import com.music.bitchord.data.innertube.Innertube
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.awt.Robot
import java.io.File
import javax.imageio.ImageIO

fun main() {
    Innertube.appLanguage = { "en" }
    DebugLog.sink = DebugLog.Sink { level, tag, message, error ->
        if (level == 'E' || level == 'W') System.err.println("[$level/$tag] $message ${error ?: ""}")
    }
    application {
        val state = rememberWindowState(size = if (System.getenv("BITCHORD_SCREENSHOT_DIR") != null) DpSize(1340.dp, 780.dp) else DpSize(1440.dp, 900.dp))
        Window(
            onCloseRequest = ::exitApplication,
            title = "Vexa",
            state = state,
            icon = painterResource("icon.png"),
        ) {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = C.accent, background = C.bg, surface = C.panel, onSurface = C.text, onBackground = C.text,
                ),
            ) {
                val scope = rememberCoroutineScope()
                val app = remember { App(scope) }
                Root(app)

                // Used by CI to take screenshots of the running app.
                val shotDir = System.getenv("BITCHORD_SCREENSHOT_DIR")
                if (shotDir != null) {
                    LaunchedEffect(Unit) {
                        File(shotDir).mkdirs()
                        fun shot(name: String) {
                            runCatching {
                                val cp = window.contentPane
                                val img = Robot().createScreenCapture(java.awt.Rectangle(cp.locationOnScreen, cp.size))
                                ImageIO.write(img, "png", File(shotDir, "$name.png"))
                            }
                        }
                        delay(30_000); shot("1-home")
                        app.search("daft punk"); delay(12_000); shot("2-search")
                        app.back()
                        app.go(Route.Detail("MPREb_4pL8gzRtw1p", "", null)); delay(12_000); shot("3-detail")
                        app.go(Route.Library); delay(2_000); shot("4-library")
                        app.home()
                        app.player.playRadio(com.music.bitchord.data.model.Song(videoId = "FGBhQbmPwH8", title = "One More Time", artist = "Daft Punk", thumbnailUrl = "https://i.ytimg.com/vi/FGBhQbmPwH8/hqdefault.jpg"))
                        delay(15_000); shot("6-now-playing")
                        app.go(Route.Queue); delay(2_000); shot("5-queue")
                        app.go(Route.Settings); delay(2_000); shot("7-settings")
                        Theme.mode = 1; delay(2_000); shot("8-light-settings")
                        app.go(Route.Library); delay(2_000); shot("9-light-library")
                        app.go(Route.Queue); delay(2_000); shot("10-light-queue")
                        run {
                            val log = StringBuilder()
                            runCatching {
                                val dir = File(shotDir, "music").also { it.mkdirs() }
                                val wav = File(dir, "Test Tone.wav")
                                val sr = 44100; val n = sr * 30
                                val buf = java.nio.ByteBuffer.allocate(44 + n * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                                buf.put("RIFF".toByteArray()).putInt(36 + n * 4).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(sr).putInt(sr * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(n * 4)
                                for (i in 0 until n) { val v = (Math.sin(2 * Math.PI * 440 * i / sr) * 8000).toInt().toShort(); buf.putShort(v); buf.putShort(v) }
                                wav.writeBytes(buf.array())
                                app.store.edit { it.copy(localSources = listOf(dir.absolutePath)) }
                                log.append("sources=${app.store.data.localSources} exists=${wav.exists()} size=${wav.length()} files=${Local.files(app.store.data.localSources)} scanning=${app.localScanning}\n")
                                log.append("direct: ${runCatching { Local.song(wav) }.map { it.title + "/" + it.durationText }.getOrElse { "ERR " + it }}\n")
                                app.scanLocal(); delay(15_000)
                                log.append("songs found: ${app.localSongs.map { it.title + " / " + it.artist + " / " + it.durationText }}\n")
                                app.localSongs.firstOrNull()?.let { app.player.playContext(app.localSongs, 0, "On this PC") }
                                delay(8_000)
                                log.append("playing=${app.player.playing} position=${app.player.positionMs} error=${app.player.error}\n")
                                app.go(Route.Queue); delay(1_500); shot("11-local-queue")
                            }.onFailure { log.append("FAILED: $it\n") }
                            File(shotDir, "local-test.txt").writeText(log.toString())
                        }
                        kotlin.system.exitProcess(0)
                    }
                }
            }
        }
    }
}

@Composable
private fun Root(app: App) {
    LaunchedEffect(Unit) {
        snapshotFlow { app.player.current?.videoId }.collect { app.loadLyrics(app.player.current) }
    }
    // Once per launch: is there a newer Vexa? Off the UI thread, and a failure
    // to reach GitHub is simply no banner.
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    val scope = rememberCoroutineScope()
    // The same check, on demand: Settings' version line is the manual tap.
    val checkUpdate: () -> Unit = {
        scope.launch { update = withContext(Dispatchers.IO) { Updates.check() } }
    }
    LaunchedEffect(Unit) { checkUpdate() }
    Box(Modifier.fillMaxSize().background(C.bg)) {
        LaunchedEffect(Unit) { while (true) { Theme.systemLight = withContext(Dispatchers.IO) { Theme.readSystem() }; delay(20_000) } }
        // Colored light blobs behind the frosted panels give the glass something to refract.
        Box(Modifier.offset(700.dp, (-160).dp).size(620.dp).blur(140.dp, BlurredEdgeTreatment.Unbounded).background(Color(0xCCE89F6E), CircleShape))
        Box(Modifier.offset((-120).dp, 380.dp).size(560.dp).blur(140.dp, BlurredEdgeTreatment.Unbounded).background(Color(0xAA6D324F), CircleShape))
        Box(Modifier.offset(1000.dp, 460.dp).size(520.dp).blur(140.dp, BlurredEdgeTreatment.Unbounded).background(Color(0x99B85C4A), CircleShape))
        Box(Modifier.offset(380.dp, 560.dp).size(420.dp).blur(130.dp, BlurredEdgeTreatment.Unbounded).background(Color(0x8840263A), CircleShape))
        Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
            Sidebar(app, Modifier.width(236.dp).fillMaxHeight())
            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp))) {
                Crossfade(app.route) { r ->
                    when (r) {
                        is Route.Home -> HomeScreen(app)
                        is Route.Search -> SearchScreen(app, r)
                        is Route.Detail -> DetailScreen(app, r)
                        is Route.Library -> LibraryScreen(app)
                        is Route.Lyrics -> LyricsScreen(app)
                        is Route.Queue -> QueueScreen(app)
                        is Route.Settings -> SettingsScreen(app, checkUpdate)
                    }
                }
            }
            RightColumn(app, Modifier.width(318.dp).fillMaxHeight())
        }
        update?.let { info ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                UpdateBanner(info) { update = null }
            }
        }
    }
}
