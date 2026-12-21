package fi.sulku.sulkumail.data.remote

/**
 * Readable text from an HTML mail body, for mails without a plain-text version. Whitespace in
 * the source is collapsed like a browser does; block elements and `<br>` become line breaks.
 *
 * Anyone can send mail, so each step takes time in proportion to the length, whatever the content:
 * a tag pattern stops at the next `<`, or a mail of only `<<<<` would freeze the app.
 */
internal fun htmlToText(html: String): String = removeHiddenElements(html)
    .replace(whitespace, " ")
    .replace(lineBreaks, "\n")
    .replace(listItems, "\n• ")
    .replace(tags, "")
    .decodeHtmlEntities()
    .lines()
    .joinToString("\n") { it.trim() }
    .replace(blankLines, "\n\n")
    .trim()

/** Drops comments and elements whose content isn't shown. One that's never closed is left in. */
private fun removeHiddenElements(html: String): String = buildString {
    val neverClosed = mutableSetOf<String>()
    var position = 0
    for (start in hiddenStart.findAll(html)) {
        if (start.range.first < position) continue // inside the one just dropped
        val closing = if (start.value == "<!--") "-->" else "</" + start.value.drop(1).lowercase()
        if (closing in neverClosed) continue
        val end = html.indexOf(closing, start.range.last + 1, ignoreCase = true)
        if (end < 0) {
            neverClosed += closing // so the rest isn't searched again for every one that follows
            continue
        }
        appendRange(html, position, start.range.first)
        position = html.indexOf('>', end).let { if (it < 0) html.length else it + 1 }
    }
    appendRange(html, position, html.length)
}

private val hiddenStart = Regex("""(?i)<(?:!--|(?:head|style|script|title)\b)""")
private val whitespace = Regex("""\s+""")
private val lineBreaks = Regex("""(?i)<br\s*/?>|</(p|div|tr|h[1-6]|table|blockquote|ul|ol)\s*>""")
private val listItems = Regex("""(?i)<li\b[^<>]*>""")
private val tags = Regex("""<[^<>]*>""")
private val blankLines = Regex("""\n{3,}""")

/**
 * `&amp;`, `&#39;`, `&#x2019;`, `&rsquo;` ... in one pass, so decoded text isn't decoded again
 * (`&amp;lt;` becomes `&lt;`, not `<`). Unknown names and invalid numbers are left as they are.
 */
internal fun String.decodeHtmlEntities(): String = entity.replace(this) { match ->
    val name = match.groupValues[1]
    val code = when {
        name.startsWith("#x", ignoreCase = true) -> name.drop(2).toIntOrNull(16)
        name.startsWith('#') -> name.drop(1).toIntOrNull()
        else -> return@replace namedEntities[name] ?: match.value
    }
    if (code == null || code !in 1..0x10FFFF || code in 0xD800..0xDFFF) match.value else codePointToString(code)
}

private fun codePointToString(code: Int): String =
    if (code < 0x10000) code.toChar().toString()
    else charArrayOf(
        (0xD800 + ((code - 0x10000) shr 10)).toChar(),
        (0xDC00 + ((code - 0x10000) and 0x3FF)).toChar(),
    ).concatToString()

private val entity = Regex("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]+);")
private val namedEntities = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
    "ndash" to "–", "mdash" to "—", "hellip" to "…", "euro" to "€", "copy" to "©", "reg" to "®",
    "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”", "zwnj" to "", "shy" to "",
)

/** Decodes a mail part's bytes. UTF-8 is the default, also for charsets the system doesn't know. */
internal fun decodeText(bytes: ByteArray, charset: String?): String = when (val name = charset?.lowercase()) {
    null, "utf-8", "utf8" -> bytes.decodeToString()
    // Mail that says ASCII but isn't is usually Latin-1.
    "us-ascii", "ascii" -> decodeCharset(bytes, "iso-8859-1")
    else -> decodeCharset(bytes, name)
} ?: bytes.decodeToString()

/** Decodes with the system's own charsets, e.g. `iso-8859-15`; null when it doesn't know [charset]. */
internal expect fun decodeCharset(bytes: ByteArray, charset: String): String?
