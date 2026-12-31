package fi.sulku.sulkumail.data.model

import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * How much mail from before an account was added is downloaded. Counted back from when the
 * account was added, so mail that arrives later is always kept and nothing drops out as time passes.
 */
enum class SyncWindow(val label: String, private val days: Int?) {
    WEEK("1 week", 7),
    MONTH("1 month", 30),
    THREE_MONTHS("3 months", 90),
    YEAR("1 year", 365),
    ALL("All mail", null);

    /** The oldest mail to download for an account added at [addedAt]; null downloads everything. */
    fun since(addedAt: Instant): Instant? = days?.let { addedAt - it.days }
}

/** How much of [folder] to download. All sent mail and drafts: with a short window those folders are often empty. */
fun User.syncWindowFor(folder: Folder): SyncWindow = when (folder) {
    Folder.SENT, Folder.DRAFTS -> SyncWindow.ALL
    Folder.INBOX, Folder.SPAM, Folder.TRASH, Folder.FOUND, Folder.FOUND_SPAM, Folder.FOUND_TRASH -> syncWindow
}
