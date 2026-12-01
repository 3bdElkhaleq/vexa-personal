package bitchord.desktop

import com.music.bitchord.data.model.Song
import org.bytedeco.javacv.FFmpegFrameGrabber
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/** Songs stored on this PC. A local song's videoId is "local:" plus its full path. */
object Local {
    const val PREFIX = "local:"
    private val exts = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "wma", "mp4", "webm", "mka", "aif", "aiff", "ape")

    fun isLocal(id: String) = id.startsWith(PREFIX)
    fun path(id: String) = id.removePrefix(PREFIX)

    fun files(sources: List<String>): List<File> = sources.asSequence().map { File(it) }.flatMap { f ->
        when {
            f.isDirectory -> f.walkTopDown().onEnter { !it.name.startsWith(".") }.filter { it.isFile && it.extension.lowercase() in exts }
            f.isFile && f.extension.lowercase() in exts -> sequenceOf(f)
            else -> emptySequence()
        }
    }.distinctBy { it.absolutePath }.toList()

    fun song(f: File): Song {
        var title = f.nameWithoutExtension
        var artist = "Unknown artist"
        var album: String? = null
        var dur: String? = null
        runCatching {
            FFmpegFrameGrabber(f).use { g ->
                g.start()
                g.metadata.entries.associate { it.key.lowercase() to it.value }.let { m ->
                    m["title"]?.takeIf { it.isNotBlank() }?.let { title = it }
                    (m["artist"] ?: m["album_artist"])?.takeIf { it.isNotBlank() }?.let { artist = it }
                    m["album"]?.takeIf { it.isNotBlank() }?.let { album = it }
                }
                val s = g.lengthInTime / 1_000_000
                if (s > 0) dur = "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
                g.stop()
            }
        }
        return Song(videoId = PREFIX + f.absolutePath, title = title, artist = artist, thumbnailUrl = null, durationText = dur, albumName = album)
    }

    /** Opens the Windows file picker for audio files and folders. Blocks until closed. */
    fun pick(): List<String> {
        val c = JFileChooser(System.getProperty("user.home") + File.separator + "Music").apply {
            dialogTitle = "Add music to Vexa"
            fileSelectionMode = JFileChooser.FILES_AND_DIRECTORIES
            isMultiSelectionEnabled = true
            fileFilter = FileNameExtensionFilter("Folders and audio files", *exts.toTypedArray())
        }
        return if (c.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) c.selectedFiles.map { it.absolutePath } else emptyList()
    }
}
