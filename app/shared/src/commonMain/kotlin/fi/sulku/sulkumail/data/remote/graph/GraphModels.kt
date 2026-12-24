package fi.sulku.sulkumail.data.remote.graph

import fi.sulku.sulkumail.data.remote.MailHeader
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
    val parentFolderId: String? = null,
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
internal class GraphFolder(val id: String)

@Serializable
internal class GraphIdChange(val inputIds: List<String>, val sourceIdType: String, val targetIdType: String)

@Serializable
internal class GraphIds(val value: List<GraphChangedId> = emptyList())

@Serializable
internal class GraphChangedId(val sourceId: String, val targetId: String? = null)

@Serializable
internal class GraphMove(val destinationId: String)
