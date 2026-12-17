package fi.sulku.sulkumail.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import fi.sulku.sulkumail.data.model.RemoteContent
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectMake
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationTypeLinkActivated
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun HtmlView(html: String, remoteContent: RemoteContent, onLink: (url: String) -> Unit, modifier: Modifier) {
    val page = remember(html, remoteContent) { mailHtmlDocument(html, remoteContent) }
    val currentOnLink by rememberUpdatedState(onLink)
    // WKWebView keeps only a weak reference to its delegate, so it's kept here.
    val delegate = remember { MailNavigationDelegate { currentOnLink(it) } }
    UIKitView(
        factory = {
            val configuration = WKWebViewConfiguration().apply {
                defaultWebpagePreferences.allowsContentJavaScript = false
            }
            WKWebView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0), configuration = configuration).apply {
                navigationDelegate = delegate
            }
        },
        modifier = modifier,
        update = { view ->
            if (delegate.loadedPage != page) {
                delegate.loadedPage = page
                view.loadHTMLString(page, baseURL = null)
            }
        },
    )
}

/** Hands tapped links out, and lets nothing but the mail itself load: it can't send the reader to a page. */
private class MailNavigationDelegate(private val onLink: (String) -> Unit) : NSObject(), WKNavigationDelegateProtocol {
    var loadedPage: String? = null

    override fun webView(
        webView: WKWebView,
        decidePolicyForNavigationAction: WKNavigationAction,
        decisionHandler: (WKNavigationActionPolicy) -> Unit,
    ) {
        val url = decidePolicyForNavigationAction.request.URL?.absoluteString
        val tapped = decidePolicyForNavigationAction.navigationType == WKNavigationTypeLinkActivated
        if (tapped && url != null) onLink(url)
        decisionHandler(
            if (!tapped && url == "about:blank") WKNavigationActionPolicy.WKNavigationActionPolicyAllow
            else WKNavigationActionPolicy.WKNavigationActionPolicyCancel
        )
    }
}
