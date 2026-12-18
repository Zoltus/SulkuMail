package fi.sulku.sulkumail.data.model

import kotlinx.serialization.Serializable

/** One account's folder, e.g. the inbox of alice@example.com. */
@Serializable
data class FolderSource(val userId: UserId, val folder: Folder)

/**
 * A folder of the user's own that shows the mail of several account folders as one list, e.g.
 * every account's inbox. The [everyAccount] folders also include accounts added later; [sources]
 * are single accounts' folders.
 */
@Serializable
data class CustomFolder(
    val id: String,
    val name: String,
    val everyAccount: Set<Folder> = emptySet(),
    val sources: Set<FolderSource> = emptySet(),
) {
    fun includes(userId: UserId, folder: Folder) = folder in everyAccount || FolderSource(userId, folder) in sources

    /** The folders shown, in [users]' order. Folders of removed accounts are left out. */
    fun sourcesIn(users: List<User>): List<FolderSource> = users.flatMap { user ->
        Folder.entries.filter { includes(user.id, it) }.map { FolderSource(user.id, it) }
    }
}

/**
 * Several folders' mail as one list, newest first. A mail in two of the folders (one sent to
 * yourself is in the inbox and sent mail) is listed once.
 */
fun mergeMailLists(lists: List<List<Mail>>): List<Mail> = lists.flatten()
    .distinctBy { it.userId to it.id }
    .sortedWith(compareByDescending<Mail> { it.receivedAtEpochMillis }.thenBy { it.userId.value }.thenBy { it.id.value })
