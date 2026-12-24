package fi.sulku.sulkumail.data.local

import androidx.room.RoomRawQuery
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.UserId

/**
 * Finds the cached mail that has every one of [terms], also in the middle of a word, and the mail in [found], which
 * the server says matches. Reads through all of it (under 1 s for 50,000 mails): a search index only finds beginnings of words.
 */
internal fun searchQuery(users: Collection<UserId>, terms: List<String>, found: Map<UserId, Set<MailId>>, limit: Int): RoomRawQuery {
    val values = mutableListOf<String>()
    fun value(text: String): String {
        values += text
        return "?${values.size}"
    }
    // The body is last, so it's read only when nothing else matches.
    val matches = terms.joinToString(" AND ") { term ->
        val patterns = spellings(term).map { value("%${it.replace(likeSymbols, "\\\\$0")}%") }
        listOf("subject", "sender", "preview", "recipients", "cc", "body")
            .flatMap { column -> patterns.map { "$column LIKE $it ESCAPE '\\'" } }.joinToString(" OR ", "(", ")")
    }
    val cached = "userId IN (${users.joinToString { value(it.value) }}) AND folder IN ('INBOX', 'SENT', 'DRAFTS') AND $matches"
    val fromServer = found.filterKeys { it in users }.map { (user, ids) ->
        "userId = ${value(user.value)} AND id IN (${ids.joinToString { value(it.value) }})"
    }
    val where = (listOf(cached) + fromServer).joinToString(" OR ") { "($it)" }
    // SQLite would use the list's index, which is for reading a part: for all of the mail it takes three times longer.
    return RoomRawQuery("$SELECT_FOR_LIST NOT INDEXED WHERE $where ORDER BY receivedAtEpochMillis DESC, id LIMIT $limit") { statement ->
        values.forEachIndexed { index, text -> statement.bindText(index + 1, text) }
    }
}

/** SQLite treats only the letters a to z the same in both cases, so a term with others, like ä, is searched in each case. */
private fun spellings(term: String): Set<String> = if (term.all { it.code < 128 }) setOf(term) else {
    val small = term.lowercase()
    setOf(small, term.uppercase(), small.replaceFirstChar { it.uppercase() })
}

private val likeSymbols = Regex("""[%_\\]""")
