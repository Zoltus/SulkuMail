package fi.sulku.sulkumail.data.remote.graph

import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailContent
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.remote.MailApi
import fi.sulku.sulkumail.data.remote.htmlToText
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.URLBuilder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.koin.core.annotation.Single
import kotlin.time.Instant

/** Microsoft Graph v1.0 mail. Needs `Mail.ReadWrite`. */
@Single
class GraphApi(private val http: HttpClient) : MailApi {

    /** Pages through the folder (headers and preview come with the list), saving uncached mail per page. */
    override suspend fun fetchFolder(
        accessToken: String,
        userId: UserId,
        folder: Folder,
        since: Instant?,
        cachedIds: Set<MailId>,
        save: suspend (List<Mail>) -> Unit,
    ): Set<MailId> {
        val serverIds = linkedSetOf<MailId>()
        var next: String? = URLBuilder("$BASE/mailFolders/${folder.graphName}/messages").apply {
            parameters.append("\$select", SELECT)
            // Whole seconds: Graph's date literal doesn't take Kotlin's nanosecond precision.
            since?.let { parameters.append("\$filter", "receivedDateTime ge ${Instant.fromEpochSeconds(it.epochSeconds)}") }
            parameters.append("\$orderby", "receivedDateTime desc")
            parameters.append("\$top", PAGE_SIZE.toString())
        }.buildString()
        while (next != null) {
            val page: GraphMessagePage = http.get(next) {
                bearerAuth(accessToken)
                header("Prefer", IMMUTABLE_IDS)
            }.body()
            val mails = page.value.map { it.toMail(userId, folder) }
            mails.mapTo(serverIds) { it.id }
            save(mails.filter { it.id !in cachedIds })
            next = page.nextLink
        }
        return serverIds
    }

    /** Graph sends one body, HTML for nearly all mail, with the attachments' details expanded. */
    override suspend fun fetchContent(accessToken: String, id: MailId): MailContent {
        val message: GraphMessageContent = http.get("$BASE/messages/${id.value}") {
            bearerAuth(accessToken)
            header("Prefer", IMMUTABLE_IDS)
            parameter("\$select", "body")
            parameter("\$expand", "attachments(\$select=id,name,contentType,size,isInline)")
        }.body()
        val body = message.body
        val html = body?.content?.takeIf { body.contentType.equals("html", ignoreCase = true) }
        return MailContent(
            text = html?.let(::htmlToText) ?: body?.content.orEmpty(),
            html = html,
            // Inline ones are images shown inside the HTML.
            attachments = message.attachments.filterNot { it.isInline }.map {
                Attachment(it.id, it.name.orEmpty(), it.contentType ?: "application/octet-stream", it.size)
            },
        )
    }

    private fun GraphMessage.toMail(userId: UserId, folder: Folder) = Mail(
        userId = userId,
        id = MailId(id),
        sender = from?.display().orEmpty(),
        recipients = toRecipients.map { it.display() },
        cc = ccRecipients.map { it.display() },
        subject = subject.orEmpty(),
        receivedAtEpochMillis = receivedDateTime?.let { Instant.parse(it).toEpochMilliseconds() } ?: 0,
        labels = categories,
        threadId = conversationId,
        isRead = isRead,
        isStarred = flag?.flagStatus == "flagged",
        preview = bodyPreview.orEmpty(),
        folder = folder,
    )

    /** `Name <address>` like a mail header, or the bare address when there's no separate name. */
    private fun GraphRecipient.display(): String {
        val address = emailAddress.address.orEmpty()
        val name = emailAddress.name
        return if (name.isNullOrBlank() || name == address) address else "$name <$address>"
    }

    private companion object {
        const val BASE = "https://graph.microsoft.com/v1.0/me"
        const val PAGE_SIZE = 100
        /** IDs that stay the same when a message is moved to another folder. */
        const val IMMUTABLE_IDS = "IdType=\"ImmutableId\""
        const val SELECT = "id,subject,from,toRecipients,ccRecipients,receivedDateTime,isRead,flag," +
            "conversationId,bodyPreview,categories"
    }
}

/** Graph's well-known folder names. */
private val Folder.graphName: String
    get() = when (this) {
        Folder.INBOX -> "inbox"
        Folder.SENT -> "sentitems"
        Folder.DRAFTS -> "drafts"
        Folder.SPAM -> "junkemail"
        Folder.TRASH -> "deleteditems"
    }

@Serializable
private class GraphMessagePage(
    val value: List<GraphMessage> = emptyList(),
    @SerialName("@odata.nextLink") val nextLink: String? = null,
)

@Serializable
private class GraphMessage(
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
)

@Serializable
private class GraphRecipient(val emailAddress: GraphEmailAddress)

@Serializable
private class GraphEmailAddress(val address: String? = null, val name: String? = null)

@Serializable
private class GraphFlag(val flagStatus: String? = null)

@Serializable
private class GraphMessageContent(
    val body: GraphBody? = null,
    val attachments: List<GraphAttachment> = emptyList(),
)

/** [contentType] is `html` or `text`. */
@Serializable
private class GraphBody(val contentType: String? = null, val content: String? = null)

@Serializable
private class GraphAttachment(
    val id: String,
    val name: String? = null,
    val contentType: String? = null,
    val size: Long = 0,
    val isInline: Boolean = false,
)
