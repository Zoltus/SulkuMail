package fi.sulku.sulkumail.graalvm

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import com.sun.jna.Native
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinDef.LPARAM
import com.sun.jna.platform.win32.WinDef.WPARAM
import fi.sulku.sulkumail.components.HtmlView
import fi.sulku.sulkumail.data.model.RemoteContent
import java.awt.EventQueue
import java.awt.GraphicsEnvironment
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Shows hostile mails in the real WebView2. The JavaFX view has the same kind of test in app/shared. Skipped where there's no screen. */
class HostileMailTest {
    /** Notes who connects, even if nothing is asked for: that alone tells the sender the mail was opened. */
    private class Site : AutoCloseable {
        val connections = CopyOnWriteArrayList<String>()
        private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val host = "127.0.0.1:${socket.localPort}"
        val url = "http://$host"

        init {
            thread(isDaemon = true) {
                while (true) {
                    val connection = runCatching { socket.accept() }.getOrNull() ?: break
                    thread(isDaemon = true) {
                        connection.use {
                            it.soTimeout = 1000
                            val request = runCatching { it.inputStream.bufferedReader().readLine() }.getOrNull()
                            connections += request?.split(' ')?.getOrNull(1) ?: NO_REQUEST
                            runCatching { it.outputStream.write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()) }
                        }
                    }
                }
            }
        }

        override fun close() = socket.close()
    }

    private val hasScreen = !GraphicsEnvironment.isHeadless()
    private val allowed = Site()
    private val blocked = Site()
    private val opened = CopyOnWriteArrayList<String>()
    private var mail by mutableStateOf<Pair<String, RemoteContent>?>("" to RemoteContent.None)
    private lateinit var window: ComposeWindow

    @BeforeTest
    fun openWindow() {
        if (hasScreen) EventQueue.invokeAndWait {
            window = ComposeWindow().apply {
                focusableWindowState = false // Doesn't take the keyboard from whoever runs this.
                setBounds(40, 40, 520, 400)
                setContent { mail?.let { HtmlView(it.first, it.second, onLink = { url -> opened += url }, Modifier.fillMaxSize()) } }
                isVisible = true
            }
        }
    }

    @AfterTest
    fun tearDown() {
        if (hasScreen) EventQueue.invokeAndWait { window.dispose() }
        allowed.close()
        blocked.close()
    }

    private fun open(html: String, remoteContent: RemoteContent, click: Boolean = false) {
        for (list in listOf(allowed.connections, blocked.connections, opened)) list.clear()
        EventQueue.invokeAndWait { mail = html to remoteContent }
        Thread.sleep(1500)
        // Again if nothing came of it: a slow computer may not show the mail yet.
        if (click) for (attempt in 1..5) {
            click()
            Thread.sleep(500)
            if (opened.isNotEmpty()) break
        }
        Thread.sleep(1200) // Longer than Site waits for a request.
    }

    /** The browser's own window. */
    private fun page(): HWND {
        var page: HWND? = null
        val top = HWND(Native.getComponentPointer(window))
        User32.INSTANCE.EnumChildWindows(top, { child, _ ->
            val name = CharArray(64)
            User32.INSTANCE.GetClassName(child, name, name.size)
            if (Native.toString(name) == "Chrome_RenderWidgetHostHWND") page = child
            page == null
        }, null)
        return checkNotNull(page) { "No web view" }
    }

    /** Clicks the middle of the mail, without moving the real mouse. */
    private fun click() {
        val view = page()
        val position = LPARAM((180L shl 16) or 250L)
        for ((message, buttons) in listOf(WM_MOUSEMOVE to 0L, WM_LBUTTONDOWN to 1L, WM_LBUTTONUP to 0L)) {
            User32.INSTANCE.PostMessage(view, message, WPARAM(buttons), position)
            Thread.sleep(60)
        }
    }

    private fun inFrame(html: String) =
        "<iframe srcdoc=\"${html.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")}\"></iframe>"

    private fun hostile(url: String): String {
        val tags = """
            <img src='$url/img'><img srcset='$url/srcset 1x'><style>@import '$url/import';</style>
            <link rel='stylesheet' href='$url/link'><link rel='prefetch' href='$url/prefetch'><link rel='preconnect' href='$url'>
            <iframe src='$url/iframe'></iframe><object data='$url/object'></object><embed src='$url/embed'>
            <video src='$url/video' poster='$url/poster'></video><svg><image href='$url/svg'/></svg>
            <script>new Image().src = '$url/script'</script><img src='x' onerror="new Image().src = '$url/onerror'">
            <meta http-equiv='refresh' content='0;url=$url/refresh'>
        """
        return tags + inFrame(tags) + inFrame("<meta http-equiv='refresh' content='0;url=$url/refresh'>").repeat(5)
    }

    private fun link(url: String) = "<a href='$url' ping='${blocked.url}/ping' style='position:fixed;inset:0;font-size:60px'>Link</a>"

    @Test
    fun openingAMailContactsNoServer() {
        if (!hasScreen) return
        open(hostile(blocked.url), RemoteContent.None)
        assertEquals(emptyList(), blocked.connections)
        assertEquals(emptyList(), opened)
    }

    @Test
    fun onlyAllowedSitesAreContacted() {
        if (!hasScreen) return
        repeat(3) {
            open("Mail $it <img src='${allowed.url}/ok'>" + hostile(blocked.url), RemoteContent.Sites(setOf(allowed.host)))
            assertContains(allowed.connections, "/ok")
            assertEquals(emptyList(), blocked.connections)
            assertEquals(emptyList(), opened)
        }
    }

    /** Closing a mail whose content was allowed makes a new engine for the next one while no mail is open. */
    @Test
    fun theMailAfterOneWithAllowedContentIsShown() {
        if (!hasScreen) return
        open("First", RemoteContent.All)
        EventQueue.invokeAndWait { mail = null }
        Thread.sleep(2000)
        open("Second", RemoteContent.None)
        assertTrue(User32.INSTANCE.IsWindowVisible(page()))
    }

    /** The page is white even when Windows is dark, so a mail mustn't switch to its white text. Finds that only on a dark Windows. */
    @Test
    fun mailsDontUseTheirDarkColors() {
        if (!hasScreen) return
        val dark = "@media (prefers-color-scheme: dark) { body { background: url('${allowed.url}/dark') } }"
        open("<style>body { background: url('${allowed.url}/light') } $dark</style>Mail", RemoteContent.Sites(setOf(allowed.host)))
        assertEquals(listOf("/light"), allowed.connections.filter { it != NO_REQUEST })
    }

    @Test
    fun aMailCantOpenPagesByItself() {
        if (!hasScreen) return
        val refresh = "<meta http-equiv='refresh' content='0;url=${blocked.url}/refresh'>"
        open(refresh + inFrame(refresh).repeat(5), RemoteContent.All)
        assertEquals(emptyList(), blocked.connections)
        assertEquals(emptyList(), opened)
    }

    /**
     * The app asks before it opens a link, so nothing may be requested before the answer. With remote content allowed,
     * WebView2 may still connect without asking for anything, which no setting was found to stop.
     */
    @Test
    fun clickedLinksAreHandedOutWithoutOpeningThem() {
        if (!hasScreen) return
        for (remote in listOf(RemoteContent.None, RemoteContent.Sites(setOf(allowed.host)), RemoteContent.All)) {
            repeat(3) {
                val url = "${blocked.url}/page$it"
                open(link(url), remote, click = true)
                assertEquals(listOf(url), opened)
                assertEquals(emptyList(), blocked.connections.filter { it != NO_REQUEST }, "with $remote")
            }
        }
    }

    private companion object {
        const val NO_REQUEST = "nothing asked"
        const val WM_MOUSEMOVE = 0x0200
        const val WM_LBUTTONDOWN = 0x0201
        const val WM_LBUTTONUP = 0x0202
    }
}
