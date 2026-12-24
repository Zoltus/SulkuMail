package fi.sulku.sulkumail.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import fi.sulku.sulkumail.data.model.RemoteContent
import kotlinx.coroutines.delay
import java.awt.Canvas
import java.awt.Component
import java.awt.EventQueue
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.io.File
import org.jetbrains.skia.Image as SkiaImage

/**
 * Windows' own browser engine, through `webview2.cpp`. Used by the GraalVM build, where JavaFX doesn't work.
 * The functions are called on the UI thread.
 */
internal object WebView2 {
    /** Only the GraalVM build sets this: the path of `webview2.dll`. */
    private val library: String? = System.getProperty("sulkumail.webview2")
    val isUsed: Boolean get() = library != null

    private val panels = mutableMapOf<Long, WebView2Panel>()

    init {
        library?.let {
            System.load(it)
            start(File(System.getProperty("user.home"), ".sulkumail/webview").path)
        }
    }

    fun register(panel: WebView2Panel): Long = create().also { panels[it] = panel }

    @JvmStatic private external fun start(folder: String)
    @JvmStatic private external fun create(): Long
    @JvmStatic external fun show(view: Long, html: ByteArray, online: Boolean)
    @JvmStatic external fun moveTo(view: Long, component: Component?)
    @JvmStatic external fun resize(view: Long)
    @JvmStatic external fun capture(view: Long)

    // Called by webview2.cpp, on its own thread.

    @Suppress("unused")
    @JvmStatic
    private fun onLink(view: Long, url: String) = EventQueue.invokeLater { panels[view]?.onLink?.invoke(url) }

    @Suppress("unused", "UNUSED_PARAMETER")
    @JvmStatic
    private fun onFailed(view: Long, reason: String) = EventQueue.invokeLater { panels[view]?.onFailed?.invoke() }

    @Suppress("unused")
    @JvmStatic
    private fun onPicture(view: Long, png: ByteArray) = EventQueue.invokeLater { panels[view]?.onPicture?.invoke(png) }
}

/** The place for a web view in the window. The view itself is kept when this closes, for the next mail. */
internal class WebView2Panel : Canvas() {
    private val view = WebView2.register(this)
    private var page: Pair<String, Boolean>? = null
    var onLink: ((String) -> Unit)? = null
    var onFailed: (() -> Unit)? = null
    var onPicture: ((png: ByteArray) -> Unit)? = null

    init {
        addComponentListener(object : ComponentAdapter() {
            override fun componentResized(e: ComponentEvent) = WebView2.resize(view)
        })
    }

    fun show(html: String, online: Boolean) {
        if (page == html to online) return
        page = html to online
        WebView2.show(view, html.encodeToByteArray(), online)
    }

    fun capture(onPicture: (png: ByteArray) -> Unit) {
        this.onPicture = onPicture
        WebView2.capture(view)
    }

    /** Empties the view, so the next mail doesn't start with this one showing. */
    fun clear() {
        onLink = null
        onFailed = null
        onPicture = null
        show("", online = false)
    }

    override fun addNotify() {
        super.addNotify()
        WebView2.moveTo(view, this)
    }

    override fun removeNotify() {
        WebView2.moveTo(view, null)
        super.removeNotify()
    }

    companion object {
        private var idle: WebView2Panel? = null

        fun take(): WebView2Panel = (idle ?: WebView2Panel()).also { idle = null }

        fun giveBack(panel: WebView2Panel) {
            panel.clear()
            if (idle == null) idle = panel
        }
    }
}

private val noPicture = ColorPainter(Color.Transparent)

@Composable
internal fun WebView2Page(page: String, remoteContent: RemoteContent, onLink: (url: String) -> Unit, modifier: Modifier) {
    val currentOnLink by rememberUpdatedState(onLink)
    var failed by remember { mutableStateOf(false) }
    if (failed) {
        Text("This mail can't be shown.", modifier.padding(25.dp))
        return
    }
    val panel = remember { WebView2Panel.take() }
    DisposableEffect(panel) {
        panel.onLink = { currentOnLink(it) }
        panel.onFailed = { failed = true }
        onDispose { WebView2Panel.giveBack(panel) }
    }
    val covered = webViewCovers > 0
    var picture by remember(covered) { mutableStateOf<Painter?>(null) }
    if (covered) LaunchedEffect(Unit) {
        panel.capture { png ->
            picture = runCatching { BitmapPainter(SkiaImage.makeFromEncoded(png).toComposeImageBitmap()) }.getOrDefault(noPicture)
        }
        delay(500)
        if (picture == null) picture = noPicture // Or the menu would stay behind the mail.
    }
    picture?.let { return Image(it, contentDescription = null, modifier, contentScale = ContentScale.FillBounds) }
    SwingPanel(
        modifier = modifier,
        factory = { panel },
        update = { it.show(page, online = remoteContent != RemoteContent.None) },
    )
}
