package fi.sulku.sulkumail.data.model

import kotlinx.serialization.Serializable

/**
 * Senders (email addresses) and sites whose content from the internet always loads. Loading it
 * tells the sender when and where a mail was opened, so nothing is allowed at first.
 */
@Serializable
data class RemoteContentRules(val senders: Set<String> = emptySet(), val sites: Set<String> = emptySet()) {

    /** What [mail] may load from the [mailSites] it uses. Spam gets nothing: its sender is often faked. */
    fun allowedFor(mail: Mail, mailSites: Set<String>): RemoteContent = when {
        mail.folder == Folder.SPAM -> RemoteContent.None
        senderKey(mail) in senders -> RemoteContent.All
        else -> (mailSites intersect sites).let { if (it.isEmpty()) RemoteContent.None else RemoteContent.Sites(it) }
    }

    fun allowSender(mail: Mail) = copy(senders = senders + senderKey(mail))

    private fun senderKey(mail: Mail) = emailOf(mail.sender).lowercase()
}

/** The content from the internet a shown mail may load. */
sealed interface RemoteContent {
    data object None : RemoteContent
    data class Sites(val hosts: Set<String>) : RemoteContent
    data object All : RemoteContent
}
