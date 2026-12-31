package fi.sulku.sulkumail.data.remote.gmail

import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.remote.MailHeader
import kotlinx.serialization.Serializable

// JSON shapes of the Gmail API responses, only the fields the app reads.

@Serializable
internal class GmailMessageList(val messages: List<GmailMessageRef> = emptyList(), val nextPageToken: String? = null)

@Serializable
internal class GmailMessageRef(val id: String)

/** [historyId] marks the mailbox's current state. */
@Serializable
internal class GmailProfile(val historyId: String)

@Serializable
internal class GmailHistoryPage(
    val history: List<GmailHistory> = emptyList(),
    val historyId: String,
    val nextPageToken: String? = null,
)

@Serializable
internal class GmailHistory(
    val messagesAdded: List<GmailHistoryChange> = emptyList(),
    val messagesDeleted: List<GmailHistoryChange> = emptyList(),
    val labelsAdded: List<GmailHistoryChange> = emptyList(),
    val labelsRemoved: List<GmailHistoryChange> = emptyList(),
) {
    val changes get() = messagesAdded + messagesDeleted + labelsAdded + labelsRemoved
}

@Serializable
internal class GmailHistoryChange(val message: GmailMessageRef)

@Serializable
internal class GmailMessage(
    val id: String,
    val threadId: String? = null,
    val labelIds: List<String> = emptyList(),
    val snippet: String? = null,
    /** Epoch millis as a string. */
    val internalDate: String? = null,
    val payload: GmailPart? = null,
)

/** A MIME part; the message itself is the root, multipart ones have [parts]. */
@Serializable
internal class GmailPart(
    val mimeType: String? = null,
    val filename: String? = null,
    val headers: List<MailHeader> = emptyList(),
    val body: GmailBody? = null,
    val parts: List<GmailPart> = emptyList(),
)

/** Small bodies come as base64url [data]; files have an [attachmentId] to download separately. */
@Serializable
internal class GmailBody(val data: String? = null, val attachmentId: String? = null, val size: Long = 0)

/** Gmail keeps read and starred as labels. [ids] is for changing many mails at once. */
@Serializable
internal class GmailLabelChange(
    val ids: List<MailId> = emptyList(),
    val addLabelIds: List<String> = emptyList(),
    val removeLabelIds: List<String> = emptyList(),
)

/** A whole mail to send, as base64url. */
@Serializable
internal class GmailRawMessage(val raw: String)
