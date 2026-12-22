package fi.sulku.sulkumail.data.model

/** What a mail list is narrowed down to; with both on, only mail that is unread and starred. */
data class MailFilter(val unreadOnly: Boolean = false, val starredOnly: Boolean = false)
