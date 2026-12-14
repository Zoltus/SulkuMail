package fi.sulku.sulkumail.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import javafx.application.Platform
import javafx.embed.swing.JFXPanel
import javafx.scene.Scene
import javafx.scene.web.WebEngine
import javafx.scene.web.WebView

/** JavaFX's WebView (WebKit) inside a Swing panel, since Compose for desktop has no web view. */
@Composable
actual fun HtmlView(html: String, allowRemoteContent: Boolean, onLink: (url: String) -> Unit, modifier: Modifier) {
    val page = remember(html, allowRemoteContent) { mailHtmlDocument(html, allowRemoteContent) }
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
private class MailWebPanel(private val onLink: (String) -> Unit) : JFXPanel() {
    private lateinit var engine: WebEngine
    private var page: String? = null

    init {
        // Otherwise JavaFX shuts down when the last mail view closes and can't be started again.
        Platform.setImplicitExit(false)
        Platform.runLater {
            val view = WebView()
            engine = view.engine
            engine.isJavaScriptEnabled = false
            // JavaFX can't cancel a navigation, so a clicked link is handed out and the mail reloaded.
            engine.locationProperty().addListener { _, _, url ->
                if (!url.isNullOrEmpty() && url != "about:blank") {
                    onLink(url)
                    Platform.runLater { page?.let(engine::loadContent) }
                }
            }
            scene = Scene(view)
        }
    }

    fun show(newPage: String) = Platform.runLater {
        if (newPage != page) {
            page = newPage
            engine.loadContent(newPage)
        }
    }
}
