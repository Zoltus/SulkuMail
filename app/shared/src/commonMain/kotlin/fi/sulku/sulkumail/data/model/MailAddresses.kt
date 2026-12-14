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

/** Email part of `Name <email>`, or the address itself when it's bare. */
fun emailOf(address: String): String =
    address.substringAfterLast('<', address).substringBefore('>').trim()

/** What to show for an address: the display name of `"Name" <email>`, else the email. */
fun displayNameOf(address: String): String =
    address.substringBefore('<', "").trim().trim('"').ifBlank { emailOf(address) }
