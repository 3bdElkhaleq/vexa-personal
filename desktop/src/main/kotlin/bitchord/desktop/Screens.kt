package bitchord.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.Image
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.HomeFeed
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import java.util.Calendar

private fun greeting(): String {
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        h < 5 -> "Good night"
        h < 12 -> "Good morning"
        h < 18 -> "Good afternoon"
        else -> "Good evening"
    }
}

// ---------------------------------------------------------------- shared bits

@Composable
fun SearchBox(app: App, initial: String = "", big: Boolean, selectedFilter: SearchFilter, onFilter: (SearchFilter) -> Unit) {
    var text by remember(initial) { mutableStateOf(initial) }
    val go = { app.search(text, selectedFilter) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(C.ov(0x24))
            .border(BorderStroke(1.dp, C.border), RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(if (big) 28.dp else 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Ic.Search, C.muted, 18.dp)
            Box(Modifier.weight(1f)) {
                if (text.isEmpty()) Label("Search a song, an artist, an album or a mood", 15.sp, C.faint)
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = TextStyle(color = C.text, fontSize = 15.sp),
                    cursorBrush = SolidColor(C.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { go() }),
                    modifier = Modifier.fillMaxWidth().onKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.Enter) { go(); true } else false
                    },
                )
            }
            PrimaryButton("Search", Ic.Search, onClick = { go() })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(SearchFilter.ALL, SearchFilter.SONGS, SearchFilter.ALBUMS, SearchFilter.ARTISTS, SearchFilter.PLAYLISTS, SearchFilter.VIDEOS)
                .forEach { f -> Chip(f.label, f == selectedFilter) { onFilter(f) } }
        }
    }
}

@Composable
fun SongRow(song: Song, app: App, number: Int? = null, onPlay: () -> Unit) {
    val player = app.player
    val isCurrent = player.current?.videoId == song.videoId
    Clickable(Modifier.fillMaxWidth(), onClick = onPlay) { hov ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(if (isCurrent) C.accentSoft else if (hov) C.ov(0x12) else Color.Transparent)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (number != null) Label("$number", 12.sp, C.faint, modifier = Modifier.width(22.dp))
            Art(song.thumbnailUrl, Modifier.size(44.dp), RoundedCornerShape(8.dp), 120)
            Column(Modifier.weight(1f)) {
                Label(song.title, 14.sp, if (isCurrent) C.accent else C.text, FontWeight.Medium)
                Label(song.artist + (song.albumName?.let { " · $it" } ?: ""), 12.sp, C.muted)
            }
            if (hov) {
                IconButton(Ic.Plus, { app.player.addToQueue(song) }, C.muted, 16.dp, 30.dp)
            }
            val fav = app.store.isFavorite(song.videoId)
            if (hov || fav) IconButton(if (fav) Ic.HeartOn else Ic.Heart, { app.store.toggleFavorite(song) }, C.muted, 16.dp, 30.dp)
            Label(song.durationText ?: "", 12.sp, C.muted, modifier = Modifier.width(40.dp))
        }
    }
}

@Composable
fun PosterCard(item: ShelfItem, app: App, modifier: Modifier = Modifier, tall: Boolean = true) {
    Clickable(modifier, onClick = { app.open(item) }) { hov ->
        Box(
            Modifier.fillMaxWidth().aspectRatio(if (tall) 0.78f else 1f).clip(RoundedCornerShape(16.dp))
                .border(BorderStroke(1.dp, if (hov) Color(0x44FFFFFF) else C.border), RoundedCornerShape(16.dp)),
        ) {
            Art(item.thumbnailUrl, Modifier.fillMaxSize(), RoundedCornerShape(0.dp), 544)
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0x00000000), Color(0xE6000000))),
                ),
            )
            Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                Label(item.title, 14.sp, Color.White, FontWeight.SemiBold)
                Label(item.subtitle, 11.sp, Color(0xFFD8C4B2))
            }
            if (hov) {
                Box(
                    Modifier.align(Alignment.Center).size(44.dp).clip(CircleShape).background(Color(0xE6FFFFFF)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Ic.Play, Color(0xFF1C1E3A), 20.dp) }
            }
        }
    }
}

@Composable
fun MiniRow(item: ShelfItem, app: App, modifier: Modifier = Modifier) {
    Clickable(modifier, onClick = { app.open(item) }) { hov ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(if (hov) C.ov(0x38) else C.ov(0x24))
                .border(BorderStroke(1.dp, C.border), RoundedCornerShape(14.dp))
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Art(item.thumbnailUrl, Modifier.size(42.dp), RoundedCornerShape(8.dp), 120)
            Column(Modifier.weight(1f)) {
                Label(item.title, 13.sp, C.text, FontWeight.Medium)
                Label(item.subtitle, 11.sp, C.muted)
            }
            Icon(Ic.Arrow, C.muted, 14.dp)
        }
    }
}

@Composable
fun BrowseCard(item: BrowseItem, app: App, modifier: Modifier = Modifier) {
    Clickable(modifier, onClick = { app.open(item) }) { hov ->
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(if (hov) C.ov(0x38) else C.ov(0x24))
                .border(BorderStroke(1.dp, C.border), RoundedCornerShape(14.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Art(
                item.thumbnailUrl, Modifier.fillMaxWidth().aspectRatio(1f),
                if (item.type == BrowseType.ARTIST) CircleShape else RoundedCornerShape(10.dp), 400,
            )
            Label(item.title, 13.sp, C.text, FontWeight.Medium)
            Label(item.subtitle, 11.sp, C.muted)
        }
    }
}

@Composable
fun Loading(text: String = "Loading") {
    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { Label(text, 13.sp, C.muted) }
}

@Composable
fun ErrorBox(message: String, retry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Label("Something went wrong", 15.sp, C.text, FontWeight.SemiBold)
        Label(message, 12.sp, C.muted, maxLines = 3)
        PrimaryButton("Try again", onClick = retry, dark = true)
    }
}

@Composable
fun PageHeader(app: App, crumb: String) {
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (app.stack.size > 1) IconButton(Ic.Back, { app.back() }, C.text, 18.dp, 32.dp)
        Label("Vexa", 12.sp, C.muted)
        Label("/", 12.sp, C.faint)
        Label(crumb, 12.sp, C.text)
    }
}

// ----------------------------------------------------------------------- Home

@Composable
fun HomeScreen(app: App) {
    var attempt by remember { mutableStateOf(0) }
    val feed by produceState<Result<HomeFeed>?>(null, attempt) { value = null; value = YtMusicRepository.home() }
    var tab by remember { mutableStateOf(0) }
    var filter by remember { mutableStateOf(SearchFilter.ALL) }
    val data = app.store.data
    val home = remember(data.history, data.favorites, data.session, app.ytLibrary) {
        buildHome(data, app.ytLibrary?.likedSongs.orEmpty())
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 28.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item { PageHeader(app, "Home") }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(Color(0x33000000))
                        .border(BorderStroke(1.dp, C.border), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(C.accent))
                        Label("${greeting()}, ${data.userName}", 12.sp, C.text)
                    }
                }
                androidx.compose.material3.Text(
                    "What will you\nlisten to today?", color = C.text, fontSize = 44.sp, lineHeight = 50.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                SearchBox(app, big = true, selectedFilter = filter, onFilter = { filter = it })
            }
        }
        item { QuickCards(app, feed?.getOrNull()?.shelves.orEmpty()) }

        if (home.empty) {
            item {
                HomeNote(
                    "No listening history on this PC yet, so there is nothing to build shelves from. Play a few songs and they fill in.",
                    if (app.signedIn) null else "Sign in",
                    if (app.signedIn) null else ({ app.signIn() }),
                )
            }
        }
        home.cont?.let { c -> item { ContinueCard(c, app) } }
        if (home.recent.isNotEmpty()) {
            item { HomeShelf("Recently played", home.recent, app) { app.player.playContext(home.recent, 0, "Recently played") } }
        }
        if (home.most.isNotEmpty()) {
            item { HomeShelf("Most played", home.most, app, home.counts) { app.player.playContext(home.most, 0, "Most played") } }
        }
        if (home.mixes.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionTitle("Your mixes")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(home.mixes) { m -> MixCard(m, app) }
                    }
                }
            }
        }
        if (home.liked.isNotEmpty()) {
            item { HomeShelf("Liked songs", home.liked, app) { app.player.playContext(home.liked, 0, "Liked songs") } }
        }
        if (home.plays in 1..9) {
            item { HomeNote("Only ${home.plays} plays recorded so far, so these shelves are short. They grow as you listen.") }
        }

        when {
            feed == null -> item { Loading("Loading your music") }
            feed!!.isFailure -> item { ErrorBox(feed!!.exceptionOrNull()?.message ?: "No connection") { attempt++ } }
            else -> {
                val shelves = feed!!.getOrThrow().shelves.filter { it.items.isNotEmpty() }
                val main = shelves.take(5)
                if (main.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Label("From YouTube Music", 17.sp, C.text, FontWeight.SemiBold)
                                main.forEachIndexed { i, s -> Chip(s.title, i == tab) { tab = i } }
                            }
                            val row = main[tab.coerceIn(0, main.lastIndex)].items.take(12)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(row) { PosterCard(it, app, Modifier.width(200.dp)) }
                            }
                        }
                    }
                }
                shelves.drop(5).take(1).forEach { shelf -> item { MiniGrid(app, shelf) } }
                items(shelves.drop(6)) { shelf -> ShelfRow(app, shelf) }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

private class Quick(val ic: Ic, val title: String, val sub: String, val act: () -> Unit)

@Composable
private fun QuickCards(app: App, shelves: List<HomeShelf>) {
    val history = app.store.data.history
    val favs = app.store.data.favorites
    val cards = listOf(
        Quick(Ic.Play, "Continue", history.firstOrNull()?.song?.title ?: "Nothing played yet") {
            history.firstOrNull()?.song?.toSong()?.let { app.player.playRadio(it) }
            Unit
        },
        Quick(Ic.Heart, "Favorites", "${favs.size} saved songs") {
            if (favs.isNotEmpty()) app.player.playContext(favs.map { it.toSong() }, 0, "Favorites") else app.go(Route.Library)
        },
        Quick(Ic.Radio, "Radio", "From the current song") {
            (app.player.current ?: history.firstOrNull()?.song?.toSong())?.let { app.player.playRadio(it) }
            Unit
        },
        Quick(Ic.Shuffle, "Surprise me", "Random pick for you") {
            val pool = shelves.flatMap { it.items }
            if (pool.isNotEmpty()) app.open(pool.random())
        },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        cards.forEach { q ->
            Clickable(Modifier.weight(1f), onClick = q.act) { hov ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (hov) C.ov(0x38) else C.ov(0x24))
                        .border(BorderStroke(1.dp, C.border), RoundedCornerShape(14.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(C.ov(0x1F)), contentAlignment = Alignment.Center) { Icon(q.ic, C.text, 16.dp) }
                    Column(Modifier.weight(1f)) {
                        Label(q.title, 13.sp, C.text, FontWeight.SemiBold)
                        Label(q.sub, 11.sp, C.muted)
                    }
                    Icon(Ic.Arrow, C.muted, 14.dp)
                }
            }
        }
    }
}

@Composable
private fun MiniGrid(app: App, shelf: HomeShelf) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(shelf.title)
        val items = shelf.items.take(8)
        items.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { MiniRow(it, app, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ShelfRow(app: App, shelf: HomeShelf) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(shelf.title)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(shelf.items.take(20)) { PosterCard(it, app, Modifier.width(160.dp), tall = false) }
        }
    }
}

// --------------------------------------------------------------------- Search

@Composable
fun SearchScreen(app: App, route: Route.Search) {
    var attempt by remember { mutableStateOf(0) }
    var filter by remember(route) { mutableStateOf(route.filter) }
    var rows by remember(route, filter, attempt) { mutableStateOf<List<SearchResult>?>(null) }
    var token by remember(route, filter, attempt) { mutableStateOf<String?>(null) }
    var failure by remember(route, filter, attempt) { mutableStateOf<String?>(null) }
    var moreBusy by remember { mutableStateOf(false) }

    LaunchedEffect(route, filter, attempt) {
        rows = null; failure = null
        YtMusicRepository.searchPage(route.query, filter).fold(
            onSuccess = { rows = it.rows; token = it.continuation },
            onFailure = { failure = it.message ?: "Search failed" },
        )
    }
    val songs = rows.orEmpty().mapNotNull { r ->
        when (r) { is SearchResult.TopTrack -> r.song; is SearchResult.Track -> r.song; else -> null }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 28.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { PageHeader(app, "Search") }
        item { SearchBox(app, route.query, big = false, selectedFilter = filter, onFilter = { filter = it }) }
        when {
            failure != null -> item { ErrorBox(failure!!) { attempt++ } }
            rows == null -> item { Loading("Searching") }
            rows!!.isEmpty() -> item { Loading("No results") }
            else -> {
                val browse = rows!!.filterIsInstance<SearchResult.Browse>().map { it.item }
                if (browse.isNotEmpty()) {
                    item { SectionTitle(if (filter == SearchFilter.ALL) "Albums, artists and playlists" else filter.label) }
                    items(browse.chunked(5)) { chunk ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            chunk.forEach { BrowseCard(it, app, Modifier.weight(1f)) }
                            repeat(5 - chunk.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                if (songs.isNotEmpty()) {
                    item { SectionTitle("Songs") }
                    itemsIndexed(songs) { i, s -> SongRow(s, app, null) { app.player.playRadio(s, "Search") } }
                }
                if (token != null) item {
                    PrimaryButton(if (moreBusy) "Loading" else "Load more", onClick = {
                        val t = token ?: return@PrimaryButton
                        if (moreBusy) return@PrimaryButton
                        moreBusy = true
                        app.scope.launchIo {
                            YtMusicRepository.searchContinuation(t, filter).onSuccess { p ->
                                rows = rows.orEmpty() + p.rows; token = p.continuation
                            }
                            moreBusy = false
                        }
                    }, dark = true)
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

// --------------------------------------------------------------------- Detail

@Composable
fun DetailScreen(app: App, route: Route.Detail) {
    var attempt by remember { mutableStateOf(0) }
    val isArtist = App.isArtistId(route.browseId)
    var songs by remember(route, attempt) { mutableStateOf<List<Song>?>(null) }
    var sections by remember(route, attempt) { mutableStateOf<List<HomeShelf>>(emptyList()) }
    var title by remember(route) { mutableStateOf(route.title) }
    var subtitle by remember(route) { mutableStateOf(route.subtitle) }
    var thumb by remember(route) { mutableStateOf(route.thumb) }
    var about by remember(route) { mutableStateOf<String?>(null) }
    var failure by remember(route, attempt) { mutableStateOf<String?>(null) }
    var token by remember(route, attempt) { mutableStateOf<String?>(null) }

    LaunchedEffect(route, attempt) {
        songs = null; failure = null
        if (isArtist) {
            YtMusicRepository.artistPage(route.browseId).fold(
                onSuccess = { p ->
                    songs = p.songs; sections = p.sections
                    p.name?.let { title = it }
                    p.thumbnailUrl?.let { thumb = it }
                    subtitle = listOfNotNull(p.monthlyListenerCount, p.subscriberCountText).joinToString(" · ")
                    about = p.description
                },
                onFailure = { failure = it.message ?: "Could not load this page" },
            )
        } else {
            YtMusicRepository.browseSongs(route.browseId).fold(
                onSuccess = { p ->
                    songs = p.songs; token = p.continuation
                    p.header?.let { h ->
                        if (title.isBlank()) title = h.title
                        if (subtitle.isBlank()) subtitle = h.subtitle
                        if (thumb == null) thumb = h.thumbnailUrl
                    }
                    about = p.description
                },
                onFailure = { failure = it.message ?: "Could not load this page" },
            )
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 28.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { PageHeader(app, if (isArtist) "Artist" else "Album or playlist") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.Bottom) {
                Art(thumb, Modifier.size(190.dp), if (isArtist) CircleShape else RoundedCornerShape(18.dp), 544)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                    Label(title, 32.sp, C.text, FontWeight.SemiBold, maxLines = 2)
                    if (subtitle.isNotBlank()) Label(subtitle, 13.sp, C.muted, maxLines = 2)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton("Play", Ic.Play, onClick = { songs?.let { app.player.playContext(it, 0, title) } })
                        PrimaryButton("Shuffle", Ic.Shuffle, onClick = { songs?.let { app.player.playContext(it.shuffled(), 0, title) } }, dark = true)
                    }
                }
            }
        }
        about?.takeIf { it.isNotBlank() }?.let { item { Label(it, 12.sp, C.muted, maxLines = 4) } }
        when {
            failure != null -> item { ErrorBox(failure!!) { attempt++ } }
            songs == null -> item { Loading() }
            else -> {
                val list = songs!!
                itemsIndexed(list) { i, s -> SongRow(s, app, i + 1) { app.player.playContext(list, i, title) } }
                if (token != null) item {
                    PrimaryButton("Load more", onClick = {
                        val t = token ?: return@PrimaryButton
                        app.scope.launchIo {
                            YtMusicRepository.moreSongs(t).onSuccess { p -> songs = songs.orEmpty() + p.songs; token = p.continuation }
                        }
                    }, dark = true)
                }
            }
        }
        items(sections.filter { it.items.isNotEmpty() }) { shelf -> ShelfRow(app, shelf) }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

// -------------------------------------------------------------------- Library

@Composable
fun LibraryScreen(app: App) {
    var tab by remember { mutableStateOf(0) }
    // Search and sort belong to this visit, like the tab above them: they are
    // how this list is being read right now, not a setting for the account.
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(0) }
    val favs = app.store.data.favorites.map { it.toSong() }
    val recent = app.store.data.history.map { it.song.toSong() }.distinctBy { it.videoId }
    val liked = app.ytLibrary?.likedSongs.orEmpty()
    val local = app.localSongs
    val base = when (tab) { 0 -> favs; 1 -> recent; 3 -> local; else -> liked }
    val list = remember(base, query, sort) {
        val needle = query.trim()
        val found = if (needle.isEmpty()) base else base.filter {
            it.title.contains(needle, ignoreCase = true) || it.artist.contains(needle, ignoreCase = true)
        }
        when (sort) {
            1 -> found.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            2 -> found.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title })
            else -> found
        }
    }
    val label = when (tab) { 0 -> "Favorites"; 1 -> "Recently played"; 3 -> "On this PC"; else -> "Liked on YouTube Music" }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 28.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageHeader(app, "Library") }
        item { Label("Your library", 32.sp, C.text, FontWeight.SemiBold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip("Favorites (${favs.size})", tab == 0) { tab = 0 }
                Chip("Recently played", tab == 1) { tab = 1 }
                Chip("On this PC (${local.size})", tab == 3) { tab = 3 }
                if (app.signedIn) Chip("YouTube Music likes (${liked.size})", tab == 2) { tab = 2 }
                Spacer(Modifier.weight(1f))
                PrimaryButton("Play all", Ic.Play, onClick = { if (list.isNotEmpty()) app.player.playContext(list, 0, label) })
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                LibraryFilterField(query, Modifier.weight(1f)) { query = it }
                Chip("A-Z", sort == 1) { sort = if (sort == 1) 0 else 1 }
                Chip("Z-A", sort == 2) { sort = if (sort == 2) 0 else 2 }
                Label(if (list.size == 1) "1 song" else "${list.size} songs", 12.sp, C.muted)
            }
        }
        if (tab == 3) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PrimaryButton("Add files or folders", Ic.Plus, onClick = { app.addLocal() })
                    Chip(if (app.localScanning) "Scanning..." else "Rescan", false) { app.scanLocal() }
                }
            }
            items(app.store.data.localSources) { src ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Label(src, 12.sp, C.muted, modifier = Modifier.weight(1f))
                    Chip("Remove", false) { app.removeLocal(src) }
                }
            }
        }
        if (list.isEmpty()) item { Loading(if (tab == 3) (if (app.store.data.localSources.isEmpty()) "Add a folder or files with the button above" else if (app.localScanning) "Scanning your music" else "No audio files found") else if (tab == 0) "Tap the heart on a song to save it here" else "Songs you play show up here") }
        itemsIndexed(list) { i, s -> SongRow(s, app, i + 1) { app.player.playContext(list, i, label) } }
    }
}

/**
 * The filter box over the library's list. Live rather than submit-on-enter: the
 * list it narrows is already in memory, so there is nothing for a submit to
 * wait for. Drawn like the search page's own box, at the size of a row.
 */
@Composable
private fun LibraryFilterField(query: String, modifier: Modifier = Modifier, onQueryChange: (String) -> Unit) {
    Row(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(C.ov(0x1E))
            .border(BorderStroke(1.dp, C.border), RoundedCornerShape(11.dp))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Ic.Search, C.muted, 15.dp)
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Label("Search this list", 13.sp, C.faint)
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = C.text, fontSize = 13.sp),
                cursorBrush = SolidColor(C.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// ---------------------------------------------------------------------- Queue

@Composable
fun QueueScreen(app: App) {
    val p = app.player
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 28.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { PageHeader(app, "Queue") }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("Up next", 32.sp, C.text, FontWeight.SemiBold, Modifier.weight(1f))
                Label("AutoPlay", 12.sp, C.muted)
                Spacer(Modifier.width(8.dp))
                Toggle(p.autoplay) { p.changeAutoplay(it) }
            }
        }
        if (p.queue.isEmpty()) item { Loading("The queue is empty") }
        itemsIndexed(p.queue) { i, s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SongRow(s, app, null) { p.playIndex(i) } }
                if (i != p.index) IconButton(Ic.Back, { p.removeAt(i) }, C.faint, 14.dp, 28.dp)
            }
        }
    }
}

@Composable
fun Toggle(on: Boolean, onChange: (Boolean) -> Unit) {
    Clickable(onClick = { onChange(!on) }) {
        Box(Modifier.width(38.dp).height(22.dp).clip(RoundedCornerShape(50)).background(if (on) C.accent else C.ov(0x33)).padding(3.dp)) {
            Box(Modifier.size(16.dp).align(if (on) Alignment.CenterEnd else Alignment.CenterStart).clip(CircleShape).background(Color.White))
        }
    }
}

// --------------------------------------------------------------------- Lyrics
@Composable
fun LyricsScreen(app: App) {
    val song = app.player.current
    val lines = app.lyrics
    val pos = app.player.positionMs
    val active = lines?.indexOfLast { it.timeMs <= pos + 150 } ?: -1
    val state: LazyListState = rememberLazyListState()
    LaunchedEffect(active) { if (active >= 0) state.animateScrollToItem((active - 2).coerceAtLeast(0)) }
    Box(Modifier.fillMaxSize()) {
        val img = rememberRemoteImage(song?.thumbnailUrl.sized(544))
        if (img != null) Image(img, null, Modifier.fillMaxSize().alpha(0.28f).blur(90.dp), contentScale = ContentScale.Crop)
        Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 20.dp)) {
            PageHeader(app, "Lyrics")
            Label(song?.title ?: "Nothing playing", 28.sp, C.text, FontWeight.SemiBold)
            Label(song?.artist ?: "", 13.sp, C.muted)
            Spacer(Modifier.height(14.dp))
            when {
                lines == null && app.lyricsLoading -> Loading("Looking for lyrics")
                lines.isNullOrEmpty() -> Loading("No lyrics found for this song")
                else -> LazyColumn(Modifier.fillMaxSize(), state = state, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(lines) { i, l ->
                        Clickable(onClick = { app.player.seekTo(l.timeMs) }) {
                            Label(
                                l.text.ifBlank { "..." }, 26.sp,
                                if (i == active) C.text else if (i < active) Color(0xFF7A6C84) else Color(0xFF96879C),
                                FontWeight.SemiBold, maxLines = 3,
                            )
                        }
                    }
                    item { Spacer(Modifier.height(240.dp)) }
                }
            }
        }
    }
}
private const val HERO_ENABLED = false
