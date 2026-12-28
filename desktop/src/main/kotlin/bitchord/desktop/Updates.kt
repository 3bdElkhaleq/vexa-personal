package bitchord.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.awt.Desktop
import java.net.URI

/** The version this build is. The one number Windows and Android share. */
object AppVersion {
    const val VERSION = "2.1.0"
}

/** A newer release than the one running: what it is, and where to read it. */
data class UpdateInfo(
    val version: String,
    val url: String,
    val notes: String?,
) {
    /** The first line of the release notes, which is the one-line "what changed". */
    val headline: String
        get() = notes.orEmpty()
            .lineSequence()
            .map { it.trim().trimStart('*', '-', '#', ' ') }
            .firstOrNull { it.isNotBlank() && !it.startsWith("**Vexa") }
            .orEmpty()
}

/**
 * Asks Vexa's own releases for the newest Windows build and compares it with
 * [AppVersion.VERSION]. Nothing is downloaded and nothing is installed: the
 * answer is a link the user taps.
 *
 * The list endpoint rather than "latest", because one version is published
 * twice — the phone's release and this one — so the newest release overall is
 * whichever went up last, and half the time that is the phone's.
 */
object Updates {
    private const val RELEASES_URL =
        "https://api.github.com/repos/3bdElkhaleq/vexa-personal/releases?per_page=20"
    private const val WINDOWS_TAG_SUFFIX = "-windows"

    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient()

    fun check(): UpdateInfo? = runCatching {
        val request = Request.Builder()
            .url(RELEASES_URL)
            .header("Accept", "application/vnd.github+json")
            .build()
        val body = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null else response.body?.string()
        } ?: return null
        val releases = json.parseToJsonElement(body) as? JsonArray ?: return null
        val release = releases.mapNotNull { it as? JsonObject }.firstOrNull { candidate ->
            candidate["tag_name"]?.jsonPrimitive?.contentOrNull
                ?.endsWith(WINDOWS_TAG_SUFFIX, ignoreCase = true) == true
        } ?: return null
        val tag = release["tag_name"]?.jsonPrimitive?.contentOrNull ?: return null
        val version = tag.removePrefix("v").removeSuffix(WINDOWS_TAG_SUFFIX)
        if (!isNewer(version, AppVersion.VERSION)) return null
        UpdateInfo(
            version = version,
            url = release["html_url"]?.jsonPrimitive?.contentOrNull ?: return null,
            notes = release["body"]?.jsonPrimitive?.contentOrNull,
        )
    }.getOrNull()

    /** Whether [candidate] is a later version than [running], on dotted numbers. */
    fun isNewer(candidate: String, running: String): Boolean {
        val a = candidate.split('.').mapNotNull { it.toIntOrNull() }
        val b = running.split('.').mapNotNull { it.toIntOrNull() }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Opens the release page in the user's browser; the download is theirs to start. */
    fun open(url: String) {
        runCatching { Desktop.getDesktop().browse(URI(url)) }
    }
}
