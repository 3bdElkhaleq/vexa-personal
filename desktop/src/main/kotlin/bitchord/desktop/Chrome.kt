package bitchord.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar

// -------------------------------------------------------------------- sidebar

@Composable
fun Sidebar(app: App, modifier: Modifier) {
    val data = app.store.data
    val route = app.route
    Panel(modifier) {
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Image(painterResource("icon.png"), null, Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)))
                Column {
                    Label("Vexa", 14.sp, C.text, FontWeight.SemiBold)
                    Label("for Windows", 11.sp, C.muted)
                }
            }
            Spacer(Modifier.height(8.dp))
            Clickable(Modifier.fillMaxWidth(), onClick = { app.home() }) { hov ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (hov) Color(0x14FFFFFF) else Color(0x0DFFFFFF))
                        .border(BorderStroke(1.dp, C.border), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Ic.Search, C.muted, 14.dp)
                    Label("Search", 12.sp, C.muted, modifier = Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(4.dp))
            PrimaryButton("New radio", Ic.Radio, modifier = Modifier.fillMaxWidth(), onClick = {
                (app.player.current ?: data.history.firstOrNull()?.song?.toSong())?.let { app.player.playRadio(it) }
                    ?: app.home()
            })
            Spacer(Modifier.height(10.dp))
            Label("BROWSE", 10.sp, C.faint, FontWeight.SemiBold, Modifier.padding(start = 8.dp, top = 6.dp, bottom = 2.dp))
            NavItem(Ic.Home, "Home", route is Route.Home || route is Route.Search || route is Route.Detail) { app.home() }
            NavItem(Ic.Queue, "Queue", route is Route.Queue) { app.go(Route.Queue) }
            NavItem(Ic.Lyrics, "Lyrics", route is Route.Lyrics) { app.go(Route.Lyrics) }
            NavItem(Ic.Note, "Settings", route is Route.Settings) { app.go(Route.Settings) }
            Label("LIBRARY", 10.sp, C.faint, FontWeight.SemiBold, Modifier.padding(start = 8.dp, top = 12.dp, bottom = 2.dp))
            NavItem(Ic.Library, "Your library", route is Route.Library) { app.go(Route.Library) }
            NavItem(Ic.Heart, "Favorites  ${data.favorites.size}", false) { app.go(Route.Library) }
            Label("RECENT", 10.sp, C.faint, FontWeight.SemiBold, Modifier.padding(start = 8.dp, top = 12.dp, bottom = 2.dp))
            Column(Modifier.weight(1f).fillMaxWidth().clipToBounds(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            data.history.map { it.song }.distinctBy { it.videoId }.take(4).forEach { rec ->
                Clickable(Modifier.fillMaxWidth(), onClick = { app.player.playRadio(rec.toSong()) }) { hov ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (hov) Color(0x12FFFFFF) else Color.Transparent).padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Art(rec.thumb, Modifier.size(30.dp), RoundedCornerShape(7.dp), 120)
                        Column(Modifier.weight(1f)) {
                            Label(rec.title, 12.sp, C.text)
                            Label(rec.artist, 10.sp, C.muted)
                        }
                    }
                }
            }
            }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x1AE89F6E))
                    .border(BorderStroke(1.dp, Color(0x33E89F6E)), RoundedCornerShape(12.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("AutoPlay", 12.sp, C.text, FontWeight.SemiBold, Modifier.weight(1f))
                    Toggle(app.player.autoplay) { app.player.changeAutoplay(it) }
                }
                Label("Keeps similar music playing when the queue ends.", 11.sp, C.muted, maxLines = 2)
            }
            if (app.signInStatus.isNotEmpty()) Label(app.signInStatus, 11.sp, C.accent, maxLines = 5)
            val acc = app.account
            Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val name = if (app.signedIn) (acc?.name ?: "Signed in") else data.userName
                Box(Modifier.size(30.dp).clip(CircleShape).background(C.accent), contentAlignment = Alignment.Center) {
                    Label(name.take(1).uppercase(), 13.sp, Color.White, FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    Label(name, 12.sp, C.text, FontWeight.Medium, maxLines = 1)
                    Label(if (app.signedIn) (acc?.email ?: "YouTube Music") else "Guest session", 10.sp, C.muted, maxLines = 1)
                }
            }
            if (app.signedIn) PrimaryButton("Sign out", Ic.Back, onClick = { app.signOut() })
            else PrimaryButton("Sign in with Google", Ic.Heart, onClick = { app.signIn() })
        }
    }
}

@Composable
private fun NavItem(ic: Ic, text: String, selected: Boolean, onClick: () -> Unit) {
    Clickable(Modifier.fillMaxWidth(), onClick) { hov ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(if (selected) Color(0x24FFFFFF) else if (hov) Color(0x12FFFFFF) else Color.Transparent)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(ic, if (selected) C.text else C.muted, 16.dp)
            Label(text, 13.sp, if (selected) C.text else C.muted, if (selected) FontWeight.Medium else FontWeight.Normal)
        }
    }
}

// ---------------------------------------------------------------- right column

@Composable
fun RightColumn(app: App, modifier: Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NowPlayingPanel(app)
        UpNextPanel(app)
        LyricsPeek(app)
        WeekPanel(app)
        TopArtistsPanel(app)
    }
}

@Composable
private fun NowPlayingPanel(app: App) {
    val p = app.player
    val song = p.current
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("Now playing", 12.sp, C.muted, modifier = Modifier.weight(1f))
                Label(p.sourceName ?: "", 11.sp, C.accent)
            }
            Box(Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF23253F))) {
                if (song != null) Art(song.thumbnailUrl, Modifier.fillMaxSize(), RoundedCornerShape(0.dp), 544)
                else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(Ic.Note, C.faint, 40.dp) }
                if (p.loading) {
                    Box(Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(50)).background(Color(0xAA000000)).padding(horizontal = 9.dp, vertical = 3.dp)) {
                        Label("Loading", 11.sp, Color.White)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Label(song?.title ?: "Pick something to play", 15.sp, C.text, FontWeight.SemiBold)
                Label(song?.artist ?: "Search or open the home feed", 12.sp, C.muted)
            }
            val frac = if (p.durationMs > 0) p.positionMs.toFloat() / p.durationMs else 0f
            ProgressBar(frac, onSeek = { f -> if (p.durationMs > 0) p.seekTo((f * p.durationMs).toLong()) })
            Row {
                Label(formatTime(p.positionMs), 11.sp, C.muted, modifier = Modifier.weight(1f))
                Label(formatTime(p.durationMs), 11.sp, C.muted)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                val fav = song != null && app.store.isFavorite(song.videoId)
                IconButton(if (fav) Ic.HeartOn else Ic.Heart, { song?.let { app.store.toggleFavorite(it) } }, C.muted, 18.dp)
                IconButton(Ic.Prev, { p.previous() }, C.text, 20.dp, 40.dp)
                Clickable(onClick = { p.togglePlay() }) { hov ->
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(if (hov) Color.White else Color(0xFFE89F6E)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(if (p.playing) Ic.Pause else Ic.Play, Color(0xFF1C1E3A), 22.dp) }
                }
                IconButton(Ic.Next, { p.next() }, C.text, 20.dp, 40.dp)
                IconButton(Ic.Lyrics, { app.go(Route.Lyrics) }, C.muted, 18.dp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(Ic.Shuffle, { p.toggleShuffle() }, if (p.shuffle) C.accent else C.muted, 16.dp)
                Label(when (p.repeat) { 1 -> "Repeat: all"; 2 -> "Repeat: one"; else -> "Repeat: off" }, 11.sp, if (p.repeat != 0) C.accent else C.muted,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { p.cycleRepeat() }.padding(horizontal = 8.dp, vertical = 6.dp))
                Label(if (p.sleepRemainingMs > 0) "Sleep ${formatTime(p.sleepRemainingMs)}" else "Sleep: off", 11.sp, if (p.sleepRemainingMs > 0) C.accent else C.muted,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { app.go(Route.Settings) }.padding(horizontal = 8.dp, vertical = 6.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Ic.Volume, C.muted, 16.dp)
                ProgressBar(p.volume, onSeek = { p.changeVolume(it) }, modifier = Modifier.weight(1f), height = 3.dp)
            }
            p.error?.let { Label("Playback problem: $it", 11.sp, Color(0xFFE5675A), maxLines = 3) }
        }
    }
}

@Composable
private fun UpNextPanel(app: App) {
    val p = app.player
    val upcoming = p.queue.drop(p.index + 1).take(4)
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("Up next", 12.sp, C.muted, modifier = Modifier.weight(1f))
                Clickable(onClick = { app.go(Route.Queue) }) { Label("Open queue", 11.sp, C.accent) }
            }
            if (upcoming.isEmpty()) Label("Nothing queued yet", 12.sp, C.faint)
            upcoming.forEachIndexed { k, s ->
                Clickable(Modifier.fillMaxWidth(), onClick = { p.playIndex(p.index + 1 + k) }) { hov ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (hov) Color(0x12FFFFFF) else Color.Transparent).padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Art(s.thumbnailUrl, Modifier.size(36.dp), RoundedCornerShape(7.dp), 120)
                        Column(Modifier.weight(1f)) {
                            Label(s.title, 12.sp, C.text, FontWeight.Medium)
                            Label(s.artist, 10.sp, C.muted)
                        }
                        Label(s.durationText ?: "", 10.sp, C.muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsPeek(app: App) {
    val lines = app.lyrics
    val pos = app.player.positionMs
    val active = lines?.indexOfLast { it.timeMs <= pos + 150 } ?: -1
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("Lyrics", 12.sp, C.muted, modifier = Modifier.weight(1f))
                Clickable(onClick = { app.go(Route.Lyrics) }) { Label("Full screen", 11.sp, C.accent) }
            }
            when {
                lines == null -> Label(if (app.lyricsLoading) "Looking for lyrics" else "No lyrics yet", 12.sp, C.faint)
                lines.isEmpty() -> Label("No lyrics for this song", 12.sp, C.faint)
                else -> {
                    Label(lines.getOrNull(active)?.text?.ifBlank { "..." } ?: "...", 15.sp, C.text, FontWeight.SemiBold, maxLines = 2)
                    Label(lines.getOrNull(active + 1)?.text ?: "", 12.sp, C.muted, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun WeekPanel(app: App) {
    val history = app.store.data.history
    val cal = Calendar.getInstance()
    val dayMs = 24L * 3600 * 1000
    cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
    val today = cal.timeInMillis
    val counts = (6 downTo 0).map { d ->
        val start = today - d * dayMs
        history.count { it.ts >= start && it.ts < start + dayMs }
    }
    val total = counts.sum()
    val max = (counts.maxOrNull() ?: 0).coerceAtLeast(1)
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Label("Listening this week", 12.sp, C.muted)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Label("$total", 30.sp, C.text, FontWeight.SemiBold)
                Label("plays", 11.sp, C.muted, modifier = Modifier.padding(bottom = 6.dp))
            }
            Canvas(Modifier.fillMaxWidth().height(60.dp)) {
                val n = counts.size
                val gap = 6.dp.toPx()
                val bw = (size.width - gap * (n - 1)) / n
                counts.forEachIndexed { i, c ->
                    val h = (size.height * (c.toFloat() / max)).coerceAtLeast(4.dp.toPx())
                    drawRoundRect(
                        if (i == n - 1) C.accent else Color(0x33FFFFFF),
                        Offset(i * (bw + gap), size.height - h), Size(bw, h), CornerRadius(3.dp.toPx()),
                    )
                }
            }
        }
    }
}

@Composable
private fun TopArtistsPanel(app: App) {
    val history = app.store.data.history
    val top = history.groupBy { it.song.artist }.entries.sortedByDescending { it.value.size }.take(5)
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Your top artists", 12.sp, C.muted)
            if (top.isEmpty()) Label("Play a few songs and they show up here", 12.sp, C.faint)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                top.forEach { (name, recs) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(48.dp)) {
                        Art(recs.first().song.thumb, Modifier.size(42.dp), CircleShape, 120)
                        Label(name, 10.sp, C.muted)
                    }
                }
            }
        }
    }
}
