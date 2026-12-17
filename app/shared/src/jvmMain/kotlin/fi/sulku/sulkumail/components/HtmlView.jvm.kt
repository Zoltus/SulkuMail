package fi.sulku.sulkumail.components

import androidx.compose.runtime.Composable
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
import org.w3c.dom.Document
import org.w3c.dom.Node
import org.w3c.dom.events.EventListener
import org.w3c.dom.events.EventTarget
import org.w3c.dom.html.HTMLAnchorElement
import org.w3c.dom.html.HTMLAreaElement

/** JavaFX's WebView (WebKit) inside a Swing panel, since Compose for desktop has no web view. */
@Composable
actual fun HtmlView(html: String, remoteContent: RemoteContent, onLink: (url: String) -> Unit, modifier: Modifier) {
    val page = remember(html, remoteContent) { mailHtmlDocument(html, remoteContent) }
    val currentOnLink by rememberUpdatedState(onLink)
    SwingPanel(
        modifier = modifier,
        factory = { MailWebPanel(onLink = { currentOnLink(it) }) },
        update = { it.show(page) },
    )
}

/**
 * Everything touching the WebView runs on the JavaFX thread, whose queue keeps the order:
 * creating it always comes before the first [show].
 */
internal class MailWebPanel(private val onLink: (String) -> Unit) : JFXPanel() {
    internal lateinit var engine: WebEngine
        private set
    private var page: String? = null

    init {
        // Otherwise JavaFX shuts down when the last mail view closes and can't be started again.
        Platform.setImplicitExit(false)
        Platform.runLater {
            val view = WebView()
            engine = view.engine
            engine.isJavaScriptEnabled = false
            engine.documentProperty().addListener { _, _, document -> document?.let(::takeLinkClicks) }
            // Nothing else should leave the mail. If something still does, the view is emptied, and
            // the page is never opened in the browser: that must take a click.
            engine.locationProperty().addListener { _, _, url ->
                if (!url.isNullOrEmpty() && url != "about:blank") Platform.runLater { engine.loadContent("") }
            }
            scrollInstantly(view)
            scene = Scene(view)
        }
    }

    /** Hands clicked links out before WebKit follows them. Right-clicking one would offer to open it here. */
    private fun takeLinkClicks(document: Document) {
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

    fun show(newPage: String) = Platform.runLater {
        if (newPage != page) {
            page = newPage
            engine.loadContent(newPage)
        }
    }
}
