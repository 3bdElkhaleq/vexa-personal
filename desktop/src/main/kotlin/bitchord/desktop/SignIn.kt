package bitchord.desktop

import me.friwi.jcefmaven.CefAppBuilder
import me.friwi.jcefmaven.IProgressHandler
import org.cef.CefApp
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.callback.CefCookieVisitor
import org.cef.handler.CefLoadHandlerAdapter
import org.cef.misc.BoolRef
import org.cef.network.CefCookie
import org.cef.network.CefCookieManager
import java.awt.Dimension
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.File
import javax.swing.JFrame
import javax.swing.SwingUtilities
import kotlin.concurrent.thread

/**
 * Google sign-in in an embedded Chromium window, the way the phone does it in a WebView:
 * the real accounts.google.com page loads, and once the browser lands on music.youtube.com with a
 * signed-in session, the YouTube Music cookies are read and the window closes. The password is only
 * ever typed into Google's own page.
 */
fun hasApiSid(h: String): Boolean = h.split(';').any {
    it.substringBefore('=').trim() in setOf("SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID") && it.substringAfter('=', "").trim().isNotEmpty()
}

object SignIn {
    private const val LOGIN_URL =
        "https://accounts.google.com/ServiceLogin?ltmpl=music&service=youtube&prompt=select_account" +
            "&continue=https%3A%2F%2Fmusic.youtube.com%2F"
    private const val MUSIC = "https://music.youtube.com"

    @Volatile private var cefApp: CefApp? = null
    @Volatile private var open = false

    fun start(dir: File, onStatus: (String) -> Unit, onCookie: (String?) -> Unit) {
        if (open) return
        open = true
        thread(name = "bitchord-signin", isDaemon = true) {
            try {
                if (cefApp == null) {
                    onStatus("One-time download of the sign-in browser (about 140 MB). Please wait, this only happens once.")
                    val b = CefAppBuilder()
                    b.setInstallDir(File(dir, "jcef"))
                    b.cefSettings.cache_path = File(dir, "jcef-cache").absolutePath
                    b.cefSettings.windowless_rendering_enabled = false
                    b.setProgressHandler(IProgressHandler { state, percent ->
                        val what = when (state.name) { "LOCATING" -> "Checking"; "DOWNLOADING" -> "Downloading"; "EXTRACTING" -> "Unpacking"; "INSTALL" -> "Installing"; "INITIALIZING" -> "Starting"; else -> "Preparing" }
                        onStatus("One-time sign-in browser setup (about 140 MB). $what${if (percent >= 0) " " + percent.toInt() + "%" else "..."}")
                    })
                    cefApp = b.build()
                }
                onStatus("")
                SwingUtilities.invokeLater { openWindow(onCookie, onStatus) }
            } catch (t: Throwable) {
                open = false
                onStatus("Could not start the sign-in browser: ${t.message ?: t.javaClass.simpleName}")
                onCookie(null)
            }
        }
    }

    private fun openWindow(onCookie: (String?) -> Unit, onStatus: (String) -> Unit) {
        val app = cefApp ?: return
        // Start from a clean jar so the Google account picker shows.
        runCatching { CefCookieManager.getGlobalManager().deleteCookies("", "") }
        val client = app.createClient()
        val frame = JFrame("Sign in to YouTube Music")
        var done = false
        lateinit var browser: CefBrowser

        fun finish(cookie: String?) {
            if (done) return
            done = true
            open = false
            SwingUtilities.invokeLater {
                runCatching { frame.dispose() }
                runCatching { browser.close(true) }
                runCatching { client.dispose() }
            }
            onCookie(cookie)
        }

        client.addLoadHandler(object : CefLoadHandlerAdapter() {
            override fun onLoadEnd(b: CefBrowser?, f: CefFrame?, httpStatusCode: Int) {
                if (done || f == null || !f.isMain) return
                val url = b?.url ?: return
                if (!url.startsWith(MUSIC)) return
                val jar = ArrayList<String>()
                CefCookieManager.getGlobalManager().visitUrlCookies(MUSIC, true, object : CefCookieVisitor {
                    override fun visit(cookie: CefCookie, count: Int, total: Int, delete: BoolRef): Boolean {
                        jar.add("${cookie.name}=${cookie.value}")
                        if (count == total - 1) {
                            val header = jar.joinToString("; ")
                            if (hasApiSid(header)) finish(header)
                        }
                        return true
                    }
                })
            }
        })
        browser = client.createBrowser(LOGIN_URL, false, false)
        frame.defaultCloseOperation = JFrame.DO_NOTHING_ON_CLOSE
        frame.addWindowListener(object : WindowAdapter() {
            override fun windowClosing(e: WindowEvent?) {
                finish(null)
            }
        })
        frame.contentPane.add(browser.uiComponent)
        frame.size = Dimension(540, 760)
        frame.setLocationRelativeTo(null)
        frame.isVisible = true
        onStatus("Sign in in the window that opened")
    }
}
