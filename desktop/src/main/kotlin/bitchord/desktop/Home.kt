package bitchord.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.Song
import kotlin.random.Random

/**
 * The home screen's own shelves, built from what this machine actually knows: the play history the
 * player records, the songs he liked, and the queue the last session left behind. YouTube's feed is
 * a bonus on top of these, not the floor: signed out, or with a short feed, it used to leave the
 * page with two or three cards and nothing else.
 */
data class HomeMix(val title: String, val subtitle: String, val songs: List<Song>, val tint: Long)

data class HomeContinue(
    val title: String,
    val subtitle: String,
    val songs: List<Song>,
    val index: Int,
    val positionMs: Long,
)

data class HomeData(
    val cont: HomeContinue?,
    val recent: List<Song>,
    val most: List<Song>,
    val counts: Map<String, Int>,
    val mixes: List<HomeMix>,
    val liked: List<Song>,
    val plays: Int,
    val distinct: Int,
) {
    val empty: Boolean get() = recent.isEmpty() && mixes.isEmpty() && liked.isEmpty()
}

fun buildHome(d: StoreData, ytLiked: List<Song>): HomeData {
    val plays = d.history
    val seen = LinkedHashMap<String, Song>()
    plays.forEach { seen.putIfAbsent(it.song.videoId, it.song.toSong()) }
    val counts = plays.groupingBy { it.song.videoId }.eachCount()
    val pool = seen.values.toList()
    val recent = pool.take(24)
    val most = pool.filter { (counts[it.videoId] ?: 0) >= 2 }
        .sortedByDescending { counts[it.videoId] ?: 0 }
        .take(18)
    val liked = (d.favorites.map { it.toSong() } + ytLiked).distinctBy { it.videoId }.take(24)

    val mixes = ArrayList<HomeMix>()
    val tints = listOf(0xFF6D4BFF, 0xFFD9523F, 0xFF2C7A6B, 0xFFB98A22)
    val artists = plays.groupBy { it.song.artist.trim() }
        .mapValues { it.value.size }
        .filterKeys { it.isNotBlank() }
        .toList()
        .sortedByDescending { it.second }
    for ((artist, n) in artists.take(3)) {
        if (n < 2 || mixes.size >= 3) continue
        val seed = artist.hashCode().toLong()
        val own = pool.filter { it.artist.trim() == artist }.take(8)
        val fill = pool.filter { it.artist.trim() != artist }
            .shuffled(Random(seed))
            .take((12 - own.size).coerceAtLeast(0))
        val songs = (own + fill).shuffled(Random(seed + 1)).take(25)
        if (songs.size >= 4) {
            mixes.add(HomeMix("Mix ${mixes.size + 1}", artist, songs, tints[mixes.size % tints.size]))
        }
    }
    if (liked.size >= 4) {
        mixes.add(HomeMix("Liked mix", "${liked.size} songs you liked", liked.shuffled(Random(11L)).take(40), tints[2]))
    }
    val repeat = pool.filter { (counts[it.videoId] ?: 0) >= 3 }
    if (repeat.size >= 4) {
        mixes.add(HomeMix("On repeat", "${repeat.size} songs you keep playing", repeat, tints[3]))
    }

    val cont = d.session?.takeIf { it.songs.size > 1 && it.index in it.songs.indices }?.let { s ->
        val songs = s.songs.map { it.toSong() }
        val cur = songs[s.index]
        val where = s.name?.takeIf { it.isNotBlank() } ?: cur.artist
        HomeContinue(
            title = cur.title,
            subtitle = "$where · ${formatTime(s.positionMs)} into ${songs.size} songs",
            songs = songs,
            index = s.index,
            positionMs = s.positionMs,
        )
    }
    return HomeData(cont, recent, most, counts, mixes, liked, plays.size, seen.size)
}

@Composable
fun HomeShelf(title: String, songs: List<Song>, app: App, counts: Map<String, Int>? = null, onPlayAll: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(title, "Play all", onPlayAll)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(songs, key = { it.videoId + title }) { s ->
                SongCard(s, app, counts?.get(s.videoId), onPlay = { app.player.playContext(songs, songs.indexOf(s), title) })
            }
        }
    }
}

@Composable
fun SongCard(song: Song, app: App, plays: Int? = null, onPlay: () -> Unit) {
    val isCurrent = app.player.current?.videoId == song.videoId
    Clickable(Modifier.width(158.dp), onClick = onPlay) { hov ->
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                    .border(BorderStroke(1.dp, if (hov) Color(0x55FFFFFF) else C.border), RoundedCornerShape(14.dp)),
            ) {
                Art(song.thumbnailUrl, Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(14.dp), 320)
                if (hov) {
                    Box(
                        Modifier.align(Alignment.Center).size(42.dp).clip(CircleShape).background(Color(0xE6FFFFFF)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Ic.Play, Color(0xFF1C1E3A), 18.dp) }
                }
                if (plays != null && plays > 1) {
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(7.dp).clip(RoundedCornerShape(50))
                            .background(Color(0xAA000000)).padding(horizontal = 7.dp, vertical = 2.dp),
                    ) { Label("$plays plays", 10.sp, Color(0xFFEDE6F5)) }
                }
            }
            Label(song.title, 13.sp, if (isCurrent) C.accent else C.text, FontWeight.Medium)
            Label(song.artist, 11.sp, C.muted)
        }
    }
}

@Composable
fun MixCard(mix: HomeMix, app: App) {
    Clickable(Modifier.width(196.dp), onClick = { app.player.playContext(mix.songs, 0, mix.title + " · " + mix.subtitle) }) { hov ->
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(mix.tint), Color(mix.tint).copy(alpha = 0.55f), Color(0xFF1A1B33)),
                        ),
                    )
                    .border(BorderStroke(1.dp, if (hov) Color(0x55FFFFFF) else C.border), RoundedCornerShape(16.dp))
                    .padding(14.dp),
            ) {
                Column(Modifier.align(Alignment.BottomStart), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Label(mix.title, 22.sp, Color.White, FontWeight.SemiBold)
                    Label(mix.subtitle, 11.sp, Color(0xFFE6DCEF), maxLines = 2)
                    Label("${mix.songs.size} songs", 10.sp, Color(0xCCFFFFFF))
                }
                if (hov) {
                    Box(
                        Modifier.align(Alignment.TopEnd).size(38.dp).clip(CircleShape).background(Color(0xE6FFFFFF)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Ic.Play, Color(0xFF1C1E3A), 16.dp) }
                }
            }
        }
    }
}

@Composable
fun ContinueCard(c: HomeContinue, app: App) {
    Panel(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Art(c.songs.getOrNull(c.index)?.thumbnailUrl, Modifier.size(62.dp), RoundedCornerShape(12.dp), 200)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Label("Continue listening", 11.sp, C.accent, FontWeight.SemiBold)
                Label(c.title, 15.sp, C.text, FontWeight.SemiBold)
                Label(c.subtitle, 11.sp, C.muted)
                val d = Player.parseDuration(c.songs[c.index].durationText)
                ProgressBar(
                    if (d > 0) (c.positionMs.toFloat() / d).coerceIn(0f, 1f) else 0f,
                    onSeek = null,
                    height = 4.dp,
                )
            }
            PrimaryButton("Resume", Ic.Play, onClick = {
                app.player.playContext(c.songs, c.index, "Continue listening")
                app.player.seekTo(c.positionMs)
            })
        }
    }
}

@Composable
fun HomeNote(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Panel(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(C.ov(0x1F)), contentAlignment = Alignment.Center) {
                Icon(Ic.Note, C.text, 15.dp)
            }
            Label(text, 12.sp, C.muted, modifier = Modifier.weight(1f), maxLines = 3)
            if (action != null && onAction != null) PrimaryButton(action, onClick = onAction, dark = true)
        }
    }
}
