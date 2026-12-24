package fi.sulku.sulkumail.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import fi.sulku.sulkumail.data.model.RemoteContent
import javafx.application.Platform
import javafx.embed.swing.JFXPanel
import javafx.scene.Scene
import javafx.scene.input.ScrollEvent
import javafx.scene.web.WebEngine
import javafx.scene.web.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.w3c.dom.Document
import org.w3c.dom.Node
import org.w3c.dom.events.EventListener
import org.w3c.dom.events.EventTarget
import org.w3c.dom.html.HTMLAnchorElement
import org.w3c.dom.html.HTMLAreaElement
import kotlin.time.Duration.Companion.seconds

/** JavaFX's WebView (WebKit) inside a Swing panel, since Compose for desktop has no web view. */
@Composable
internal actual fun PageView(page: String, remoteContent: RemoteContent, onLink: (url: String) -> Unit, modifier: Modifier) {
    if (WebView2.isUsed) return WebView2Page(page, remoteContent, onLink, modifier)
    val currentOnLink by rememberUpdatedState(onLink)
    val panel = remember { MailWebPanels.take() }
    DisposableEffect(panel) { onDispose { MailWebPanels.giveBack(panel) } }
    SwingPanel(
        modifier = modifier,
        factory = { panel },
        update = { it.show(page) { url -> currentOnLink(url) } },
    )
}

/**
 * Makes the first mail open faster: JavaFX and its fonts take over a second to start, so that's done
 * in the background once the app has opened. Call it on the UI thread.
 */
suspend fun prepareHtmlView() {
    if (WebView2.isUsed) return // Quick to start, and takes memory while open.
    delay(2.seconds)
    withContext(Dispatchers.IO) {
        try {
            Platform.startup {}
        } catch (_: IllegalStateException) {
            // A mail was opened already, which started it.
        }
    }
    MailWebPanels.prepare()
}

/**
 * Keeps one emptied web view for the next mail. WebKit doesn't give back all the memory of a closed
 * view, so making a new one for each mail would use more and more. Used on the UI thread only.
 */
internal object MailWebPanels {
    private var idle: MailWebPanel? = null

    fun take(): MailWebPanel = (idle ?: MailWebPanel()).also { idle = null }

    fun prepare() {
        if (idle != null) return
        // An empty-looking page with a space, because fonts are loaded only for text.
        idle = MailWebPanel().apply { show(mailHtmlDocument("&nbsp;", RemoteContent.None)) {} }
    }

    fun giveBack(panel: MailWebPanel) {
        panel.clear()
        if (idle == null) idle = panel
    }
}

/**
 * Everything touching the WebView runs on the JavaFX thread, whose queue keeps the order:
 * creating it always comes before the first [show].
 */
internal class MailWebPanel : JFXPanel() {
    internal lateinit var view: WebView
        private set
    internal val engine: WebEngine get() = view.engine
    private var page: String? = null // null while no mail is shown
    private var onLink: (String) -> Unit = {}

    init {
        // Otherwise JavaFX shuts down when the last mail view closes and can't be started again.
        Platform.setImplicitExit(false)
        Platform.runLater {
            view = WebView()
            engine.isJavaScriptEnabled = false
            // "Open image in new window" in the right-click menu would load it even when it's blocked.
            engine.setCreatePopupHandler { null }
            engine.documentProperty().addListener { _, _, document ->
                if (document != null && page != null) {
                    takeLinkClicks(document, onLink)
                    view.isVisible = true
                }
            }
            // Nothing else should leave the mail. If something still does, the view is emptied, and
            // the page is never opened in the browser: that must take a click.
            engine.locationProperty().addListener { _, _, url ->
                if (!url.isNullOrEmpty() && url != "about:blank") Platform.runLater { engine.loadContent("") }
            }
            scrollInstantly(view)
            scene = Scene(view)
        }
    }

    /**
     * Hands clicked links out before WebKit follows them. Right-clicking one would offer to open it here.
     * The listener must not use this panel: WebKit holds on to it, so a closed panel would never be freed.
     */
    private fun takeLinkClicks(document: Document, onLink: (String) -> Unit) {
        val listener = EventListener { event ->
            val link = generateSequence(event.target as? Node) { it.parentNode }
                .firstOrNull { it.nodeName.lowercase() in linkTags } ?: return@EventListener
            event.preventDefault()
            if (event.type != "click") return@EventListener
            when (link) {
                is HTMLAnchorElement -> onLink(link.href)
                is HTMLAreaElement -> onLink(link.href) // a part of an image
            }
        }
        for (type in listOf("click", "auxclick", "contextmenu")) {
            (document as EventTarget).addEventListener(type, listener, true)
        }
    }

    /**
     * WebKit animates each wheel step, and JFXPanel's steps are small, so scrolling feels slow and
     * late. The wheel is handled here instead: the page jumps [SCROLL_SPEED] times the step right
     * away. This is the app's own script; the mail's scripts stay off.
     */
    private fun scrollInstantly(view: WebView) {
        view.addEventFilter(ScrollEvent.SCROLL) { event ->
            if (event.isControlDown) return@addEventFilter // Ctrl + wheel: leave zooming alone
            event.consume()
            engine.executeScript("window.scrollBy(${-event.deltaX * SCROLL_SPEED}, ${-event.deltaY * SCROLL_SPEED})")
        }
    }

    private companion object {
        const val SCROLL_SPEED = 3.0
        val linkTags = setOf("a", "area")
    }

    /** Shows a mail. Links clicked in it go to [onLink]. */
    fun show(newPage: String, onLink: (String) -> Unit) = Platform.runLater {
        if (newPage != page) {
            page = newPage
            this.onLink = onLink
            engine.loadContent(newPage)
        }
    }

    /** Empties the view, so it can be freed or show another mail. */
    fun clear() = Platform.runLater {
        page = null
        onLink = {}
        view.isVisible = false // Emptying takes a moment, and the next mail must not start with this one showing.
        engine.loadContent("")
    }
}
