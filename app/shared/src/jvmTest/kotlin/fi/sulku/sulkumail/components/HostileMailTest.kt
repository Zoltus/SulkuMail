package fi.sulku.sulkumail.components

import com.sun.net.httpserver.HttpServer
import fi.sulku.sulkumail.data.model.RemoteContent
import javafx.application.Platform
import java.awt.GraphicsEnvironment
import java.net.InetSocketAddress
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Shows hostile mails in the real desktop web view. Skipped where there's no screen. */
class HostileMailTest {
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val opened: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            requests += exchange.requestURI.path
            exchange.sendResponseHeaders(200, -1)
            exchange.close()
        }
        start()
    }
    private val url = "http://127.0.0.1:${server.address.port}"

    @AfterTest
    fun tearDown() = server.stop(0)

    /** Opens the mail, clicks the element with the ID `click` if there is one, and returns the text left showing. */
    private fun open(html: String, remoteContent: RemoteContent = RemoteContent.None): String {
        requests.clear()
        opened.clear()
        val panel = MailWebPanel()
        panel.show(mailHtmlDocument(html, remoteContent)) { opened += it }
        Thread.sleep(500)
        script(panel, "document.getElementById('click')?.dispatchEvent(new MouseEvent('click', {bubbles: true, cancelable: true}))")
        Thread.sleep(500)
        return script(panel, "document.body.innerText").toString().trim()
    }

    private fun script(panel: MailWebPanel, code: String): Any? {
        val result = CompletableFuture<Any?>()
        Platform.runLater { result.complete(runCatching { panel.engine.executeScript(code) }.getOrElse { it }) }
        return result.get(20, TimeUnit.SECONDS)
    }

    @Test
    fun openingAMailContactsNoServer() {
        if (GraphicsEnvironment.isHeadless()) return
        open(
            """
            <img src="$url/img"><img srcset="$url/srcset 1x"><input type="image" src="$url/input">
            <div style="background: url($url/css)">a</div><style>@import "$url/import";</style>
            <link rel="stylesheet" href="$url/link"><link rel="prefetch" href="$url/prefetch">
            <base href="$url/"><img src="base"><iframe src="$url/iframe"></iframe>
            <iframe srcdoc="<meta http-equiv='refresh' content='0;url=$url/srcdoc'>"></iframe>
            <iframe srcdoc="&lt;meta http-equiv='refresh' content='0;url=$url/hidden'>&lt;link rel='preconnect' href='$url'>"></iframe>
            <object data="$url/object"></object><embed src="$url/embed"><video src="$url/video" poster="$url/poster"></video>
            <svg><image href="$url/svg"/></svg><script>new Image().src = "$url/script"</script>
            <img src="x" onerror="new Image().src = '$url/onerror'">
            """
        )
        assertEquals(emptyList(), requests)
        assertEquals(emptyList(), opened)
    }

    @Test
    fun onlyAllowedSitesAreContacted() {
        if (GraphicsEnvironment.isHeadless()) return
        val otherUrl = url.replace("127.0.0.1", "localhost") // the same server under another name
        open("<img src='$url/allowed'><img src='$otherUrl/blocked'>", RemoteContent.Sites(setOf(linkHost(url) + ":${server.address.port}")))
        assertEquals(listOf("/allowed"), requests.distinct())
    }

    @Test
    fun aMailCantOpenPagesByItself() {
        if (GraphicsEnvironment.isHeadless()) return
        for (remote in listOf(RemoteContent.None, RemoteContent.All)) {
            for (tag in listOf("<meta http-equiv=refresh content='0;url=$url/x'>", "<META/http-equiv=refresh content='0;url=$url/x'>")) {
                assertEquals("Hi", open("Hi $tag", remote))
                assertEquals(emptyList(), requests)
                assertEquals(emptyList(), opened)
            }
        }
    }

    @Test
    fun clickedLinksAreHandedOutAndTheMailStays() {
        if (GraphicsEnvironment.isHeadless()) return
        assertEquals("Link", open("<a href='$url/page'><b id='click'>Link</b></a>"))
        assertEquals(listOf("$url/page"), opened)
        assertEquals(emptyList(), requests) // only the browser visits it

        open("<map name='m'><area id='click' href='$url/area' coords='0,0,9,9'></map><img usemap='#m'>")
        assertEquals(listOf("$url/area"), opened)
    }

    /** What's shown to the reader depends on this: a browser reads `\` as `/` and ignores line breaks. */
    @Test
    fun disguisedLinksAreHandedOutAsTheBrowserReadsThem() {
        if (GraphicsEnvironment.isHeadless()) return
        for (link in listOf("https://evil.com\\@bank.com", "https://ev&#10;il.com/", "https:evil.com", "https://bank.com@evil.com", " HTTPS://EVIL.com")) {
            open("<a id='click' href='$link'>https://bank.com</a>")
            assertEquals("evil.com", linkHost(opened.single()), "$link was handed out as ${opened.single()}")
        }
    }

    /** What "Open image in new window" in the right-click menu does. */
    @Test
    fun newWindowsArentOpened() {
        if (GraphicsEnvironment.isHeadless()) return
        val panel = MailWebPanel()
        panel.show(mailHtmlDocument("Hi", RemoteContent.None)) {}
        Thread.sleep(500)
        script(panel, "window.open('$url/image')")
        Thread.sleep(500)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun formsArentSent() {
        if (GraphicsEnvironment.isHeadless()) return
        open("<form action='$url/form'><input name='password'><button id='click'>Sign in</button></form>")
        assertEquals(emptyList(), requests)
    }
}
