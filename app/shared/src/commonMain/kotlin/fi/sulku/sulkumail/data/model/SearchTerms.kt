package fi.sulku.sulkumail.data.model

/** What a mail must contain: every word of [text], and "words in quotes" as they are. */
fun searchTermsOf(text: String): List<String> = wordOrPhrase.findAll(text.take(500))
    .map { it.groupValues[1].ifEmpty { it.value }.trim() }
    .filter { term -> term.any { it.isLetterOrDigit() } }
    .distinct().take(20).toList()

private val wordOrPhrase = Regex(""""([^"]+)"|[^\s"]+""")

/** The term for a mail service. In [quote]s if it has symbols; small letters, as words like OR are commands. */
internal fun quoteTerm(term: String, quote: String): String =
    if (term.all { it.isLetterOrDigit() }) term.lowercase() else quote + term.replace('\\', ' ') + quote
