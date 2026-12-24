package fi.sulku.sulkumail.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import fi.sulku.sulkumail.data.model.RemoteContent
import io.ktor.http.Url
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shows an HTML mail in the platform's browser engine: Android WebView, iOS WKWebView, or
 * JavaFX's WebView (WebKit) on desktop (WebView2 in the GraalVM build). Scripts never run. Content from the internet (images,
 * styles, fonts) loads only as [remoteContent] allows, since loading it tells the sender when
 * and where the mail was opened. Clicked links go to [onLink] instead of opening in the view.
 */
@Composable
fun HtmlView(html: String, remoteContent: RemoteContent, onLink: (url: String) -> Unit, modifier: Modifier = Modifier) {
    // In the background: with pictures inside, a mail is megabytes of text, and going through it freezes the app.
    val page by produceState<String?>(null, html, remoteContent) {
        value = withContext(Dispatchers.Default) { mailHtmlDocument(html, remoteContent) }
    }
    page?.let { PageView(it, remoteContent, onLink, modifier) } ?: Spacer(modifier)
}

/** Shows a [page] made by [mailHtmlDocument]. */
@Composable
internal expect fun PageView(page: String, remoteContent: RemoteContent, onLink: (url: String) -> Unit, modifier: Modifier)

/**
 * The mail wrapped in a page that protects the reader. The APIs return the sender's HTML as is,
 * so the policy is what stops scripts, forms, and tracking images (which tell the sender when the
 * mail was opened) until [remoteContent] allows them. It's the one safety switch all engines share.
 */
internal fun mailHtmlDocument(html: String, remoteContent: RemoteContent): String {
    val remote = when (remoteContent) {
        RemoteContent.None -> ""
        is RemoteContent.Sites -> remoteContent.hosts.filter(siteName::matches).joinToString(" ") { "https://$it http://$it" }
        RemoteContent.All -> "https: http:"
    }
    val safeHtml = html.replace(if (remoteContent == RemoteContent.All) pageTags else pageAndLinkTags, "<x-")
        // Turns off the mail's dark colors: on a dark system it would use its white text on this white page.
        .replace("color-scheme", "x-color-scheme", ignoreCase = true)
    // The viewport has no initial-scale: that would keep phones from zooming wide newsletters out to fit.
    return """
        <!DOCTYPE html>
        <html><head>
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; form-action 'none'; img-src data: $remote; style-src 'unsafe-inline' $remote; font-src data: $remote">
        <meta name="viewport" content="width=device-width">
        <style>body { margin: 12px; font-family: sans-serif; overflow-wrap: break-word } img { max-width: 100%; height: auto } pre { white-space: pre-wrap }</style>
        </head>
    """.trimIndent() + "<body>$safeHtml</body></html>"
}

/**
 * Tags the policy doesn't cover. `<meta>` can open another page as soon as the mail is shown, and
 * `<base>` changes where links go. `<link>` can make the engine look up a server's address, which
 * tells the sender the mail was opened. `<iframe>` can hold all of these where they aren't seen here:
 * `srcdoc="&lt;meta ...`. They're renamed to a tag that does nothing; removing them
 * could join the text around them into a new one.
 */
private val pageTags = Regex("""(?i)<(?=(?:meta|base|iframe)[\s/>])""")
private val pageAndLinkTags = Regex("""(?i)<(?=(?:meta|base|iframe|link)[\s/>])""")

/** For plain text too long for a normal text field; the web view shows any length. */
fun plainTextToHtml(text: String): String =
    "<pre style=\"white-space: pre-wrap; font-family: inherit\">" +
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") + "</pre>"

/** Whether [html] loads images, styles or fonts from the internet. */
fun hasRemoteContent(html: String): Boolean = remoteLinks.containsMatchIn(html)

/**
 * The sites [html] loads content from, for allowing them one by one. Leaves out `<link>` styles,
 * which load only when everything is allowed, and names that aren't plain host names.
 */
fun remoteSites(html: String): Set<String> = remoteLinks.findAll(html)
    .map { (it.groupValues[1] + it.groupValues[2]).substringAfterLast('@').lowercase() }
    .filter(siteName::matches)
    .toSet()

/** The sender writes these and they end up in the page's policy, so nothing else may get through. */
private val siteName = Regex("""[a-z0-9.-]+(?::[0-9]{1,5})?""")

// The `++`, `*+` and `?+` never give back what they matched. Without them, a mail with a long run of
// spaces would keep this busy for minutes.
private val remoteLinks = Regex(
    """(?i)\b(?:src|srcset|background|poster)\s*+=\s*+["']?+\s*+(?:https?:)?//([^/?#"'\s<>)\\]*+)""" +
        """|(?:url\(|@import\s)\s*+["']?+\s*+(?:https?:)?//([^/?#"'\s<>)\\]*+)""" +
        """|<link\b[^<>]*\bhref\s*+=\s*+["']?+\s*+(?:https?:)?//""",
)

/**
 * The site a link goes to: `evil.com` for `https://bank.com@evil.com/bank.com`. Expects [url] the way
 * the web view gives it, already cleaned up like a browser does.
 */
fun linkHost(url: String): String = runCatching { Url(url).host }.getOrDefault("").ifEmpty { url }

/** Links that may leave the app: web pages and mail addresses, not `javascript:`, `file:` and the like. */
fun isExternalLink(url: String): Boolean =
    url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true) ||
        url.startsWith("mailto:", ignoreCase = true)

/**
 * [url] with the characters browsers accept but Java's stricter `URI` doesn't percent-encoded, e.g.
 * the `|` in `?a=b|c`. Without this, such links don't open on desktop.
 */
fun strictUrl(url: String): String {
    val host = siteAddress.find(url)?.value.orEmpty() // Left as is: an IPv6 address is in [brackets].
    // Only the first # is allowed: it starts the fragment.
    return host + url.removePrefix(host).split('#', limit = 2).joinToString("#") { part ->
        notInUris.replace(part) { it.value.encodeURLParameter() }
    }
}

private val siteAddress = Regex("""^https?://[^/?#]*""", RegexOption.IGNORE_CASE)

/** Includes a `%` that isn't part of an encoded character. */
private val notInUris = Regex("""[\u0000-\u0020"<>\\^`{|}\[\]#\u007F]|%(?![0-9a-fA-F]{2})""")
