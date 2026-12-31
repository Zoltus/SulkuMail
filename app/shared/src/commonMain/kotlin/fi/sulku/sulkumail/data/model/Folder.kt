package fi.sulku.sulkumail.data.model

import fi.sulku.sulkumail.auth.MailProvider

/**
 * The folders shown for every account. Each is synced on its own when it's opened; providers
 * map them to their own names (Gmail labels, Graph well-known folders).
 */

enum class Folder(val label: String) {
    INBOX("Inbox"),
    SENT("Sent"),
    DRAFTS("Drafts"),
    SPAM("Spam"),
    TRASH("Trash"),

    /** Mail that a search found on the server and that isn't in the cached folder. Not listed anywhere else. */
    FOUND("Found"),

    /** The same for a search in spam, so that the mail is still treated as spam. */
    FOUND_SPAM("Found spam"),

    /** The same for a search in the trash, as this mail can't be moved there again. */
    FOUND_TRASH("Found trash");

    /** Where a search in this folder keeps the mail it finds on the server. */
    val found get() = when (this) {
        SPAM -> FOUND_SPAM
        TRASH -> FOUND_TRASH
        else -> FOUND
    }

    companion object {
        /** The folders that mail accounts have. */
        val real = entries - setOf(FOUND, FOUND_SPAM, FOUND_TRASH)
    }
}

/** The folder's name as [provider]'s own wording. Outlook uses "Deleted Items" and Google "trash */
fun Folder.label(provider: MailProvider): String = when {
    this == Folder.TRASH && provider == MailProvider.OUTLOOK -> "Deleted Items"
    else -> label
}
