package fi.sulku.sulkumail.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Shows an HTML mail in the platform's browser engine: Android WebView, iOS WKWebView, or
 * JavaFX's WebView (WebKit) on desktop. Scripts never run. Content from the internet (images,
 * styles, fonts) loads only with [allowRemoteContent], since loading it tells the sender when
 * and where the mail was opened. Clicked links go to [onLink] instead of opening in the view.
 */
@Composable
expect fun HtmlView(
    html: String,
    allowRemoteContent: Boolean,
    onLink: (url: String) -> Unit,
    modifier: Modifier = Modifier,
)

/**
 * The mail wrapped in a page that protects the reader. The APIs return the sender's HTML as is,
 * so the policy is what stops scripts, forms, and tracking images (which tell the sender when the
 * mail was opened) until [allowRemoteContent]. It's the one safety switch all three engines share.
 */
internal fun mailHtmlDocument(html: String, allowRemoteContent: Boolean): String {
    val remote = if (allowRemoteContent) "https: http:" else ""
    return """
        <!DOCTYPE html>
        <html><head>
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; form-action 'none'; img-src data: $remote; style-src 'unsafe-inline' $remote; font-src data: $remote">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <style>body { margin: 12px; font-family: sans-serif; overflow-wrap: break-word } img { max-width: 100%; height: auto }</style>
        </head>
    """.trimIndent() + "<body>$html</body></html>"
}

/** Whether [html] loads images, styles or fonts from the internet, so "Load images" is worth offering. */
fun hasRemoteContent(html: String): Boolean = remoteContent.containsMatchIn(html)

private val remoteContent = Regex(
    """(?i)\b(?:src|srcset|background|poster)\s*=\s*["']?\s*(?:https?:)?//""" +
        """|url\(\s*["']?\s*(?:https?:)?//""" +
        """|<link\b[^>]*\bhref\s*=\s*["']?\s*(?:https?:)?//""",
)

/** Links that may leave the app: web pages and mail addresses, not `javascript:`, `file:` and the like. */
fun isExternalLink(url: String): Boolean =
    url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true) ||
        url.startsWith("mailto:", ignoreCase = true)
