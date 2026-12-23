package fi.sulku.sulkumail.data.model

/** Splits an address header (`To`, `Cc`) at commas that aren't inside quotes or `<...>`. */
fun splitAddresses(header: String?): List<String> {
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
            ',' if !inQuotes && !inAngle -> { result += current.toString().trim(); current.clear() }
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

/** All of [address] when a comment at its end has no start. */
private fun withoutCommentsAtEnd(address: String): String {
    var end = address.trimEnd().length
    while (end > 0 && address[end - 1] == ')') {
        var depth = 0
        var i = end
        do {
            if (--i < 0) return address.trim()
            if (address[i] == ')' && !address.isEscaped(i)) depth++
            if (address[i] == '(' && !address.isEscaped(i)) depth--
        } while (depth > 0)
        // An escaped bracket at the very end doesn't close anything.
        if (i == end - 1) return address.trim()
        end = i
        while (end > 0 && address[end - 1].isWhitespace()) end--
    }
    return address.substring(0, end).trim()
}

/** Whether an odd number of backslashes comes before [index]. */
private fun String.isEscaped(index: Int): Boolean {
    var start = index
    while (start > 0 && this[start - 1] == '\\') start--
    return (index - start) % 2 == 1
}
