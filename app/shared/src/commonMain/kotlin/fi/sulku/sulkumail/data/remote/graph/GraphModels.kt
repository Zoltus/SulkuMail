package fi.sulku.sulkumail.data.remote.graph

import fi.sulku.sulkumail.data.remote.MailHeader
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// JSON shapes of the Microsoft Graph mail responses, only the fields the app reads.

/** The last page has the [deltaLink] instead of a [nextLink]. */
@Serializable
internal class GraphMessagePage(
    val value: List<GraphMessage> = emptyList(),
    @SerialName("@odata.nextLink") val nextLink: String? = null,
    @SerialName("@odata.deltaLink") val deltaLink: String? = null,
)

@Serializable
internal class GraphMessage(
    val id: String,
    val subject: String? = null,
    val from: GraphRecipient? = null,
    val toRecipients: List<GraphRecipient> = emptyList(),
    val ccRecipients: List<GraphRecipient> = emptyList(),
    /** ISO-8601, e.g. `2026-12-10T08:30:00Z`. */
    val receivedDateTime: String? = null,
    val isRead: Boolean = false,
    val flag: GraphFlag? = null,
    val conversationId: String? = null,
    val bodyPreview: String? = null,
    val categories: List<String> = emptyList(),
    /** Set when the message was deleted or moved out of the folder. */
    @SerialName("@removed") val removed: GraphRemoved? = null,
) {
    /** False for removed messages and for read/unread changes, which don't have the other fields. */
    val isComplete get() = receivedDateTime != null
}

@Serializable
internal class GraphRemoved(val reason: String? = null)

@Serializable
internal class GraphRecipient(val emailAddress: GraphEmailAddress)

@Serializable
internal class GraphEmailAddress(val address: String? = null, val name: String? = null)

@Serializable
internal class GraphFlag(val flagStatus: String? = null)

@Serializable
internal class GraphMessageContent(
    val body: GraphBody? = null,
    val attachments: List<GraphAttachment> = emptyList(),
    val internetMessageHeaders: List<MailHeader> = emptyList(),
)

/** [contentType] is `html` or `text`. */
@Serializable
internal class GraphBody(val contentType: String? = null, val content: String? = null)

@Serializable
internal class GraphAttachment(
    val id: String,
    /** A file, an attached mail or event (item), or a link to a cloud file (reference). */
    @SerialName("@odata.type") val type: String? = null,
    val name: String? = null,
    val contentType: String? = null,
    val size: Long = 0,
    val isInline: Boolean = false,
    /** These two come only when a single file is read. */
    val contentId: String? = null,
    val contentBytes: String? = null,
)

/** Only the given fields change; the others are left out of the request. */
@Serializable
internal class GraphMessageUpdate(val isRead: Boolean? = null, val flag: GraphFlag? = null)

@Serializable
internal class GraphIdChange(val inputIds: List<String>, val sourceIdType: String, val targetIdType: String)

@Serializable
internal class GraphIds(val value: List<GraphChangedId> = emptyList())

@Serializable
internal class GraphChangedId(val sourceId: String, val targetId: String? = null)

@Serializable
internal class GraphMove(val destinationId: String)

@Serializable
internal class GraphSendMail(val message: GraphNewMessage)

/** Without default values, which would be left out of the request. */
@Serializable
internal class GraphNewMessage(
    val subject: String,
    val body: GraphBody,
    val toRecipients: List<GraphRecipient>,
    val ccRecipients: List<GraphRecipient>,
    val bccRecipients: List<GraphRecipient>,
    val attachments: List<GraphNewAttachment>,
)

@Serializable
internal class GraphNewAttachment(
    @SerialName("@odata.type") val type: String,
    val name: String,
    val contentType: String,
    val contentBytes: String,
)

@Serializable
internal class GraphDraft(val id: String)

@Serializable
internal class GraphNewUpload(@SerialName("AttachmentItem") val item: GraphUploadItem)

@Serializable
internal class GraphUploadItem(val attachmentType: String, val name: String, val size: Long, val contentType: String)

@Serializable
internal class GraphUploadSession(val uploadUrl: String)

/** Requests sent as one. */
@Serializable
internal class GraphBatch(val requests: List<GraphBatchRequest>)

@Serializable
internal class GraphBatchRequest(
    val id: String,
    val method: String,
    val url: String,
    val headers: Map<String, String>,
    val body: JsonElement,
)

@Serializable
internal class GraphBatchAnswer(val responses: List<GraphBatchResponse> = emptyList())

/** The answer to the request with the same [id]. */
@Serializable
internal class GraphBatchResponse(val id: String, val status: Int, val headers: Map<String, String> = emptyMap()) {
    /** How many seconds to wait before trying again. */
    val retryAfter: Long
        get() = headers.entries.find { it.key.equals("Retry-After", ignoreCase = true) }?.value?.toLongOrNull() ?: 0
}
