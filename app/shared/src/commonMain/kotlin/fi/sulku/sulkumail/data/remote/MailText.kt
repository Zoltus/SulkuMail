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

/**
 * Decodes a mail part's bytes. Besides UTF-8 (the default), older mail still comes in
 * Latin-1 or Windows-1252, the only other charsets common enough to handle.
 */
internal fun decodeText(bytes: ByteArray, charset: String?): String = when (charset?.lowercase()) {
    "iso-8859-1", "latin1", "us-ascii", "ascii" ->
        CharArray(bytes.size) { (bytes[it].toInt() and 0xFF).toChar() }.concatToString()
    "windows-1252", "cp1252" -> CharArray(bytes.size) {
        val b = bytes[it].toInt() and 0xFF
        if (b in 0x80..0x9F) cp1252High[b - 0x80] else b.toChar()
    }.concatToString()
    else -> bytes.decodeToString()
}

/** Windows-1252 0x80..0x9F, where it differs from Latin-1 (smart quotes, dashes, euro). */
private const val cp1252High = "€\u0081‚ƒ„…†‡ˆ‰Š‹Œ\u008DŽ\u008F\u0090‘’“”•–—˜™š›œ\u009DžŸ"
