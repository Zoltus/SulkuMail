package fi.sulku.hytale.sulkumail.data.model

import fi.sulku.hytale.sulkumail.auth.MailProvider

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
}

/** The folder's name as [provider]'s own wording. Outlook uses "Deleted Items" and Google "trash */
fun Folder.label(provider: MailProvider): String = when {
    this == Folder.TRASH && provider == MailProvider.OUTLOOK -> "Deleted Items"
    else -> label
}
