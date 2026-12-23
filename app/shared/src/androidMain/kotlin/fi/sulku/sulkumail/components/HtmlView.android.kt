package fi.sulku.sulkumail.components

import android.content.Context
import android.graphics.Color
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewOutcomeReceiver
import androidx.webkit.WebViewStartUpConfig
import androidx.webkit.WebViewStartUpResult
import androidx.webkit.WebViewStartupException
import fi.sulku.sulkumail.data.model.RemoteContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

@Composable
internal actual fun PageView(page: String, remoteContent: RemoteContent, onLink: (url: String) -> Unit, modifier: Modifier) {
    val currentOnLink by rememberUpdatedState(onLink)
    val context = LocalContext.current
    /** Null while the browser engine loads. */
    var canShow by remember { mutableStateOf(true.takeIf { isEngineLoaded }) }
    LaunchedEffect(Unit) {
        if (canShow == null) {
            isEngineLoaded = loadEngine(context)
            canShow = isEngineLoaded
        }
    }
    if (canShow != true) {
        if (canShow == false) Text("This mail can't be shown.", modifier.padding(25.dp)) else Spacer(modifier)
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
                        canShow = false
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

private var isEngineLoaded = false

/**
 * Loads Android's browser engine, mostly in the background. Making the first web view would do it too, but freezes
 * the app meanwhile. Not done before a mail is opened, because the engine takes about 25 MB of memory. False if it
 * failed: then a web view would crash the app.
 */
private suspend fun loadEngine(context: Context): Boolean = suspendCancellableCoroutine { continuation ->
    val config = WebViewStartUpConfig.Builder(Dispatchers.Default.asExecutor()).build()
    WebViewCompat.startUpWebView(context.applicationContext, config, object : WebViewOutcomeReceiver<WebViewStartUpResult, WebViewStartupException> {
        override fun onResult(result: WebViewStartUpResult) = continuation.resume(true)
        override fun onError(error: WebViewStartupException) = continuation.resume(false)
    })
}
