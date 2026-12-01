package bitchord.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsRepository
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import com.music.bitchord.data.innertube.Innertube
import com.music.bitchord.data.model.Account
import com.music.bitchord.data.model.LibraryPage
import java.io.File

sealed interface Route {
    data object Home : Route
    data class Search(val query: String, val filter: SearchFilter = SearchFilter.ALL) : Route
    data class Detail(val browseId: String, val title: String, val thumb: String?, val subtitle: String = "") : Route
    data object Library : Route
    data object Lyrics : Route
    data object Queue : Route
    data object Settings : Route
}

class App(val scope: CoroutineScope) {
    val store = Store()
    val player = Player(scope, store)
    val stack = mutableStateListOf<Route>(Route.Home)
    val route: Route get() = stack.last()

    // ---- Google account (same YouTube Music session approach as the phone app)
    private val sessionFile = File(store.dir, "session.txt")
    var account by mutableStateOf<Account?>(null)
    var signedIn by mutableStateOf(false)
    var signInStatus by mutableStateOf("")
    var ytLibrary by mutableStateOf<LibraryPage?>(null)
    var localSongs by mutableStateOf<List<Song>>(emptyList())
    var localScanning by mutableStateOf(false)

    private var scanJob: kotlinx.coroutines.Job? = null

    fun scanLocal() {
        scanJob?.cancel()
        localScanning = true
        scanJob = scope.launch(Dispatchers.IO) {
            val acc = ArrayList<Song>()
            try {
                for (f in Local.files(store.data.localSources)) {
                    ensureActive()
                    acc.add(Local.song(f))
                    if (acc.size % 25 == 0) localSongs = acc.sortedBy { it.title.lowercase() }
                }
                localSongs = acc.sortedBy { it.title.lowercase() }
            } finally {
                localScanning = false
            }
        }
    }

    fun addLocal() {
        scope.launch(Dispatchers.IO) {
            val picked = Local.pick()
            if (picked.isNotEmpty()) {
                store.edit { it.copy(localSources = (it.localSources + picked).distinct()) }
                scanLocal()
            }
        }
    }

    fun removeLocal(src: String) {
        store.edit { it.copy(localSources = it.localSources - src) }
        scanLocal()
    }

    init {
        Theme.mode = store.data.themeMode
        AutoMix.dir = store.dir
        scanLocal()
        if (store.data.autoMix) AutoMix.prepare()
        Glass.opacity = store.data.glassOpacity; Glass.border = store.data.glassBorder
        val c = runCatching { sessionFile.readText().trim() }.getOrNull()
        if (!c.isNullOrEmpty() && hasApiSid(c)) { Innertube.cookie = c; signedIn = true; refreshAccount() }
    }

    private fun refreshAccount() {
        scope.launch(Dispatchers.IO) {
            YtMusicRepository.account().onSuccess { account = it }
            YtMusicRepository.library().onSuccess { ytLibrary = it }
        }
    }

    fun signIn() {
        SignIn.start(store.dir, { signInStatus = it }) { cookie ->
            if (cookie != null) {
                runCatching { sessionFile.writeText(cookie) }
                Innertube.cookie = cookie
                signedIn = true
                signInStatus = ""
                refreshAccount()
            }
        }
    }

    fun signOut() {
        runCatching { sessionFile.delete() }
        Innertube.cookie = null
        signedIn = false; account = null; ytLibrary = null
    }

    var lyrics by mutableStateOf<List<LyricLine>?>(null)
    var lyricsLoading by mutableStateOf(false)

    fun go(r: Route) {
        if (stack.lastOrNull() == r) return
        stack.add(r)
    }

    fun home() { stack.clear(); stack.add(Route.Home) }

    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }

    fun search(q: String, filter: SearchFilter = SearchFilter.ALL) {
        if (q.isBlank()) return
        go(Route.Search(q.trim(), filter))
    }

    fun open(item: ShelfItem) {
        val vid = item.videoId
        val bid = item.browseId
        when {
            vid != null && !isBrowseLike(bid) -> player.playRadio(
                Song(videoId = vid, title = item.title, artist = item.subtitle, thumbnailUrl = item.thumbnailUrl, isVideo = item.isVideo),
            )
            bid != null -> go(Route.Detail(bid, item.title, item.thumbnailUrl, item.subtitle))
        }
    }

    private fun isBrowseLike(bid: String?) = bid != null

    fun open(item: BrowseItem) {
        go(Route.Detail(item.browseId, item.title, item.thumbnailUrl, item.subtitle))
    }

    fun openArtist(song: Song) {
        val id = song.artistId ?: return
        go(Route.Detail(id, song.artist, null))
    }

    fun loadLyrics(song: Song?) {
        lyrics = null
        if (song == null) return
        lyricsLoading = true
        scope.launch(Dispatchers.IO) {
            val res = runCatching {
                LyricsRepository.lyrics(
                    videoId = song.videoId,
                    title = song.title,
                    artist = song.artist,
                    durationMs = Player.parseDuration(song.durationText),
                    album = song.albumName,
                )
            }.getOrNull()
            if (player.current?.videoId == song.videoId) {
                lyrics = res?.lines
                lyricsLoading = false
            }
        }
    }

    companion object {
        fun isArtistId(id: String) = id.startsWith("UC")

        suspend fun fetchSongsFor(browseId: String): List<Song> =
            YtMusicRepository.allSongs(browseId).getOrNull().orEmpty()
    }
}

fun browseTypeLabel(t: BrowseType) = when (t) {
    BrowseType.ALBUM -> "Album"
    BrowseType.ARTIST -> "Artist"
    BrowseType.PLAYLIST -> "Playlist"
    BrowseType.OTHER -> ""
}

fun CoroutineScope.launchIo(block: suspend () -> Unit) {
    launch(Dispatchers.IO) { block() }
}
