package fi.sulku.sulkumail.data.model

/** Splits an address header (`To`, `Cc`) at commas, or other [separators], that aren't inside quotes or `<...>`. */
fun splitAddresses(header: String?, separators: String = ","): List<String> {
    if (header.isNullOrBlank()) return emptyList()
    val result = mutableListOf<String>()
    val current = StringBuilder()
    var inQuotes = false
    var inAngle = false
    for (c in header) {
        when (c) {
            '"' -> { inQuotes = !inQuotes; current.append(c) }
            '<' if !inQuotes -> { inAngle = true; current.append(c) }
            '>' if !inQuotes -> { inAngle = false; current.append(c) }
            in separators if !inQuotes && !inAngle -> { result += current.toString().trim(); current.clear() }
            else -> current.append(c)
        }
    }
    result += current.toString().trim()
    return result.filter { it.isNotEmpty() }
}

/**
 * Email part of `Name <email>`, or the address itself when it's bare. The sender chooses the name and the
 * (comments) after the address, and can put someone else's address, or a lone quote or bracket, in either.
 * So it's read from the end: only whole comments can follow the real address.
 */
fun emailOf(address: String): String {
    val bare = withoutCommentsAtEnd(address)
    return (if (bare.endsWith('>')) bare.dropLast(1).substringAfterLast('<').trim() else bare).ifEmpty { address.trim() }
}

/** An address to send to. */
data class MailAddress(val email: String, val name: String = "") {
    init {
        // Also keeps line breaks out, which could add headers of their own to a mail.
        require(emailPattern.matches(email)) { "Not a mail address: $email" }
    }
}

/** Plain ASCII, as other characters need mail servers that are still rare. */
private val emailPattern = Regex("""[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)+""")

/** What was typed as recipients: the [addresses], and the parts that aren't one. */
class Recipients(val addresses: List<MailAddress>, val invalid: List<String>)

/** Reads `Name <email>` and bare addresses, separated by commas, semicolons or line breaks. */
fun parseRecipients(text: String): Recipients {
    val parsed = splitAddresses(text, separators = ",;\n").map { it to mailAddressOf(it) }
    return Recipients(
        addresses = parsed.mapNotNull { it.second }.distinctBy { it.email.lowercase() },
        invalid = parsed.filter { it.second == null }.map { it.first },
    )
}

private fun mailAddressOf(text: String): MailAddress? {
    if (text.length > MAX_LENGTH) return null // Something else was pasted.
    val email = emailOf(text)
    if (!emailPattern.matches(email)) return null
    val name = withoutCommentsAtEnd(text).substringBeforeLast('<', "").trim()
    val quoted = quotedName.matchEntire(name)
    // A forgotten comma or quote can put another address in the name; that one mustn't be left out silently.
    if (quoted == null && name != email && name.any { it in "@<>\"" }) return null
    return MailAddress(email, quoted?.groupValues?.get(1)?.replace(escaped, "$1") ?: name)
}

private const val MAX_LENGTH = 1000
private val quotedName = Regex("""(?s)"([^"\\]*(?:\\.[^"\\]*)*)"""")
private val escaped = Regex("""(?s)\\(.)""")

/** What to show for an address: the display name of `"Name" <email>`, else the email. */
fun displayNameOf(address: String): String {
    val name = address.substringBefore('<', "").trim().trim('"')
    // A name with an address in it may be posing as someone else, so the real one is shown.
    return (if (name.isBlank() || name.any { it in AT_SIGNS }) emailOf(address) else name).withoutDirectionMarks()
}

/** `@` and the characters that look like it. */
private const val AT_SIGNS = "@\uFF20\uFE6B"

/**
 * Without the invisible characters that turn the text after them around. In a sender's name they'd
 * make the address next to it, `moc.knab@evil.com`, look like `moc.live@bank.com`.
 */
fun String.withoutDirectionMarks(): String = replace(directionMarks, "")

private val directionMarks = Regex("""[\u061C\u200E\u200F\u202A-\u202E\u2066-\u2069]""")

/** Read backwards. A bracket at the end that nothing opened isn't a comment, so then it's all kept. */
private fun withoutCommentsAtEnd(address: String): String {
    var depth = 0
    for (i in address.indices.reversed()) {
        val c = address[i]
        when {
            c == ')' && !address.isEscaped(i) -> depth++
            depth == 0 && !c.isWhitespace() -> return address.substring(0, i + 1).trim()
            c == '(' && !address.isEscaped(i) -> depth--
        }
    }
    return address.trim()
}

/** Whether an odd number of backslashes comes before [index]. */
private fun String.isEscaped(index: Int): Boolean {
    var start = index
    while (start > 0 && this[start - 1] == '\\') start--
    return (index - start) % 2 == 1
}
