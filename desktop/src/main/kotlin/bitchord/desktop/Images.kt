package bitchord.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.Image as SkiaImage

object ImageCache {
    private val client = OkHttpClient()
    private val mem = object : LinkedHashMap<String, ImageBitmap>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 300
    }

    fun peek(url: String?): ImageBitmap? = if (url == null) null else synchronized(mem) { mem[url] }

    suspend fun load(url: String): ImageBitmap? = withContext(Dispatchers.IO) {
        peek(url)?.let { return@withContext it }
        runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                val bytes = r.body.bytes()
                SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
            }
        }.getOrNull()?.also { img -> synchronized(mem) { mem[url] = img } }
    }
}

/** Asks YouTube's image hosts for a bigger rendition of a thumbnail. */
fun String?.sized(px: Int): String? {
    if (this == null) return null
    return replace(Regex("=w\\d+-h\\d+[^&\\s]*"), "=w$px-h$px-l90-rj")
        .replace(Regex("=s\\d+(-[^&\\s]*)?$"), "=s$px")
}

@Composable
fun rememberRemoteImage(url: String?): ImageBitmap? {
    var img by remember(url) { mutableStateOf(ImageCache.peek(url)) }
    LaunchedEffect(url) {
        if (url != null && img == null) img = ImageCache.load(url)
    }
    return img
}

@Composable
fun Art(url: String?, modifier: Modifier, shape: Shape, px: Int = 400) {
    val img = rememberRemoteImage(url.sized(px))
    Box(modifier.clip(shape).background(Color(0xFF23253F))) {
        if (img != null) {
            Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}
