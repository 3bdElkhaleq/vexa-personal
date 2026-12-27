package bitchord.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.music.bitchord.data.model.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class SongRec(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumb: String? = null,
    val duration: String? = null,
    val artistId: String? = null,
    val albumId: String? = null,
    val albumName: String? = null,
)

@Serializable
data class PlayRec(val song: SongRec, val ts: Long)

/** The queue as it stood, so Home can offer to carry on where the last session stopped. */
@Serializable
data class SessionRec(
    val songs: List<SongRec> = emptyList(),
    val index: Int = 0,
    val positionMs: Long = 0,
    val name: String? = null,
    val at: Long = 0,
)

@Serializable
data class StoreData(
    val favorites: List<SongRec> = emptyList(),
    val history: List<PlayRec> = emptyList(),
    val autoplay: Boolean = true,
    val volume: Float = 0.8f,
    val userName: String = "Ahmed",
    val shuffle: Boolean = false,
    val repeat: Int = 0, // 0 off, 1 all, 2 one
    val crossfadeSec: Int = 0,
    val skipSilence: Boolean = false,
    val autoMix: Boolean = false,
    val themeMode: Int = 0,
    val speed: Float = 1f,
    val eqEnabled: Boolean = false,
    val eqPreset: String = "Flat",
    val eqBands: List<Float> = List(10) { 0f },
    val sleepFade: Boolean = true,
    val glassOpacity: Int = 45,
    val glassBorder: Boolean = true,
    val localSources: List<String> = emptyList(),
    val session: SessionRec? = null,
)

fun Song.toRec() = SongRec(videoId, title, artist, thumbnailUrl, durationText, artistId, albumId, albumName)

fun SongRec.toSong() = Song(
    videoId = videoId,
    title = title,
    artist = artist,
    thumbnailUrl = thumb,
    durationText = duration,
    artistId = artistId,
    albumId = albumId,
    albumName = albumName,
)

/** Local data (favorites, history, settings), kept in the user's app-data folder. */
class Store {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
    val dir: File = run {
        val base = System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: System.getProperty("user.home")
        File(base, "Vexa").also { it.mkdirs() }
    }
    private val file = File(dir, "data.json")

    var data by mutableStateOf(load())
        private set

    private fun load(): StoreData = runCatching { json.decodeFromString<StoreData>(file.readText()) }
        .getOrElse { StoreData() }

    @Synchronized
    private fun update(block: (StoreData) -> StoreData) {
        data = block(data)
        runCatching { file.writeText(json.encodeToString(StoreData.serializer(), data)) }
    }

    fun isFavorite(videoId: String) = data.favorites.any { it.videoId == videoId }

    fun toggleFavorite(song: Song) = update { d ->
        if (d.favorites.any { it.videoId == song.videoId }) {
            d.copy(favorites = d.favorites.filterNot { it.videoId == song.videoId })
        } else {
            d.copy(favorites = listOf(song.toRec()) + d.favorites)
        }
    }

    fun recordPlay(song: Song) = update { d ->
        d.copy(history = (listOf(PlayRec(song.toRec(), System.currentTimeMillis())) + d.history).take(1000))
    }

    fun setAutoplay(on: Boolean) = update { it.copy(autoplay = on) }
    fun setVolume(v: Float) = update { it.copy(volume = v) }
    fun edit(block: (StoreData) -> StoreData) = update(block)
}
