package fi.sulku.sulkumail.components

import fi.sulku.sulkumail.data.remote.decodeHtmlEntities
import fi.sulku.sulkumail.data.remote.htmlToText

/**
 * Why the clicked link may not be what it looks like, or null. [html] is the mail, and [url] is the
 * address the way the web view gives it.
 */
internal fun linkWarning(html: String, url: String): String? {
    val host = linkHost(url).lowercase()
    val links = links.findAll(html).map { link ->
        link.groupValues.drop(1).joinToString("").decodeHtmlEntities().filterNot { it <= ' ' } to link.range.last + 1
    }.toList()
    // The web view cleans addresses up, so if none is the same, any link to that site will do.
    val clicked = links.filter { it.first.trimEnd('/').equals(url.trimEnd('/'), ignoreCase = true) }
        .ifEmpty { links.filter { host in it.first.lowercase() } }
    val shown = clicked.firstNotNullOfOrNull { [_, start] ->
        val text = html.substring(start, minOf(start + MAX_LINK_TEXT, html.length))
        shownSite(htmlToText(text.split(linkEnd, limit = 2).first()))?.takeIf { siteOf(it) != siteOf(host) }
    }
    return when {
        shown != null -> "The link's text says $shown, but it opens $host."
        host.any { it.code > 127 } || host.split('.').any { it.startsWith("xn--") } ->
            "This address has special letters, which can make it look like another site."
        else -> null
    }
}

/** The site in a link's [text] when all of it is an address, like `bank.com` or `https://bank.com/login`. */
private fun shownSite(text: String): String? {
    val [start, host, ending] = address.matchEntire(text.replace(invisible, "").trim())?.destructured ?: return null
    // Without https:// or www. it may also be a file, like `report.pdf`.
    return host.lowercase().takeIf { start.isNotEmpty() || ending.length == 2 || ending.lowercase() in commonEndings }
}

/** `bank.com` for `www.bank.com`, and `bank.co.uk` for `www.bank.co.uk`. A guess: the full list of such endings is long. */
private fun siteOf(host: String): String {
    val parts = host.split('.')
    val hasLongEnding = parts.size > 2 && parts.last().length == 2 && parts[parts.size - 2].length <= 3
    return parts.takeLast(if (hasLongEnding) 3 else 2).joinToString(".")
}

/** [url] without what only tells the site which mail or ad the reader came from. */
internal fun withoutTracking(url: String): String {
    val end = url.indexOf('#').let { if (it < 0) url.length else it }
    val start = url.indexOf('?')
    if (start !in 0..<end) return url
    val kept = url.substring(start + 1, end).split('&').filterNot { tracking.matches(it.substringBefore('=')) }
    return url.substring(0, start) + (if (kept.isEmpty()) "" else kept.joinToString("&", "?")) + url.substring(end)
}

/** More than any real link has, so a mail of links that never end doesn't keep this busy. */
private const val MAX_LINK_TEXT = 5_000

/** The first `href` counts, as in browsers. */
private val links = Regex("""(?i)<a(?=[\s/])[^<>]*?[\s"'/]href\s*+=\s*+(?:"([^"]*)"|'([^']*)'|([^\s"'<>]++))[^<>]*>""")
/** Another link ends one too. */
private val linkEnd = Regex("""(?i)</?a(?=[\s/>])""")
private val address = Regex("""(?i)(https?://|www\.)?((?:[a-z0-9-]+\.)+([a-z]{2,}))(?:[/:?#]\S*)?""")
private val commonEndings = setOf("com", "org", "net", "edu", "gov", "info", "biz", "app", "dev", "online", "shop")
private val invisible = Regex("""[\u00AD\u061C\u200B-\u200F\u202A-\u202E\u2060-\u2069\uFEFF]""")
private val tracking = Regex("""(?i)utm_\w+|fbclid|gclid|dclid|gbraid|wbraid|msclkid|yclid|twclid|ttclid|igshid|mc_eid""")
