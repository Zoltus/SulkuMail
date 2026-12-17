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
 * Email part of `Name <email>`, or the address itself when it's bare. Quoted names and (comments)
 * are skipped, because a sender can put someone else's address in them: `<me@evil.com> (<you@bank.com>)`.
 */
fun emailOf(address: String): String =
    withoutQuotesAndComments(address).substringAfterLast('<').substringBefore('>').trim().ifEmpty { address.trim() }

/** What to show for an address: the display name of `"Name" <email>`, else the email. */
fun displayNameOf(address: String): String {
    val name = address.substringBefore('<', "").trim().trim('"')
    // A name with an address in it may be posing as someone else, so the real one is shown.
    return if (name.isBlank() || '@' in name) emailOf(address) else name
}

private fun withoutQuotesAndComments(address: String): String = buildString {
    var inQuotes = false
    var commentDepth = 0
    var escaped = false
    for (c in address) {
        when {
            escaped -> escaped = false
            c == '\\' && (inQuotes || commentDepth > 0) -> escaped = true
            c == '"' && commentDepth == 0 -> inQuotes = !inQuotes
            inQuotes -> {}
            c == '(' -> commentDepth++
            c == ')' && commentDepth > 0 -> commentDepth--
            commentDepth == 0 -> append(c)
        }
    }
}
