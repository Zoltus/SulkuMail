package fi.sulku.hytale.sulkumail.data.model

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
