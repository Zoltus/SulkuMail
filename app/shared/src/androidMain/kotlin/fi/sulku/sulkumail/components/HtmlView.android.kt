package fi.sulku.sulkumail.components

import android.graphics.Color
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import fi.sulku.sulkumail.data.model.RemoteContent

@Composable
actual fun HtmlView(html: String, remoteContent: RemoteContent, onLink: (url: String) -> Unit, modifier: Modifier) {
    val page = remember(html, remoteContent) { mailHtmlDocument(html, remoteContent) }
    val currentOnLink by rememberUpdatedState(onLink)
    var crashed by remember { mutableStateOf(false) }
    if (crashed) {
        Text("This mail can't be shown.", modifier.padding(25.dp))
        return
    }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                settings.apply {
                    javaScriptEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    // Wide newsletters start zoomed out to fit, and can be zoomed in.
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    builtInZoomControls = true
                    displayZoomControls = false
                }
                setBackgroundColor(Color.WHITE)
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        // Only a tap opens a link; a mail can't send the reader to a page by itself.
                        if (request.hasGesture()) currentOnLink(request.url.toString())
                        return true
                    }

                    /** A mail too heavy for the web view; Android would close the whole app. */
                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        crashed = true
                        return true
                    }
                }
            }
        },
        update = { view ->
            // Besides the page's policy: no network at all until remote content is allowed.
            view.settings.blockNetworkLoads = remoteContent == RemoteContent.None
            if (view.tag != page) {
                view.tag = page
                view.loadDataWithBaseURL(null, page, "text/html", "utf-8", null)
            }
        },
        onRelease = WebView::destroy,
    )
}
