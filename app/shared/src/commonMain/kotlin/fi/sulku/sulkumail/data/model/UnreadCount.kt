package fi.sulku.sulkumail.data.model

/** How many unread mails of [userId] are in exactly these [folders] (comma-separated): a mail can be in two. */
data class UnreadCount(val userId: UserId, val folders: String, val count: Int)

/** The unread mails in [sources] together. One that is in two of them counts once, as in [mergeMailLists]. */
fun List<UnreadCount>.countIn(sources: Collection<FolderSource>): Int = filter { unread ->
    unread.folders.split(",").any { FolderSource(unread.userId, Folder.valueOf(it)) in sources }
}.sumOf { it.count }
