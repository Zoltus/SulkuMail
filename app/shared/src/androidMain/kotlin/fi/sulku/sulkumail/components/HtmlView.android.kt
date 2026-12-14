package fi.sulku.sulkumail.components

import android.graphics.Color
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

@Composable
actual fun HtmlView(html: String, allowRemoteContent: Boolean, onLink: (url: String) -> Unit, modifier: Modifier) {
    val page = remember(html, allowRemoteContent) { mailHtmlDocument(html, allowRemoteContent) }
    val currentOnLink by rememberUpdatedState(onLink)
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
                        currentOnLink(request.url.toString())
                        return true
                    }
                }
            }
        },
        update = { view ->
            // Besides the page's policy: no network at all until remote content is allowed.
            view.settings.blockNetworkLoads = !allowRemoteContent
            if (view.tag != page) {
                view.tag = page
                view.loadDataWithBaseURL(null, page, "text/html", "utf-8", null)
            }
        },
    )
}
