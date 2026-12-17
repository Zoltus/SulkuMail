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
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.URLBuilder
import io.ktor.http.contentType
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

    override suspend fun setRead(accessToken: String, id: MailId, isRead: Boolean) =
        update(accessToken, id, GraphMessageUpdate(isRead = isRead))

    override suspend fun setStarred(accessToken: String, id: MailId, isStarred: Boolean) =
        update(accessToken, id, GraphMessageUpdate(flag = GraphFlag(if (isStarred) FLAGGED else "notFlagged")))

    override suspend fun moveToTrash(accessToken: String, id: MailId) {
        http.post("$BASE/messages/${id.value}/move") {
            bearerAuth(accessToken)
            header("Prefer", IMMUTABLE_IDS)
            contentType(ContentType.Application.Json)
            setBody(GraphMove(destinationId = Folder.TRASH.graphName))
        }
    }

    private suspend fun update(accessToken: String, id: MailId, update: GraphMessageUpdate) {
        http.patch("$BASE/messages/${id.value}") {
            bearerAuth(accessToken)
            header("Prefer", IMMUTABLE_IDS)
            contentType(ContentType.Application.Json)
            setBody(update)
        }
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
        isStarred = flag?.flagStatus == FLAGGED,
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
        const val FLAGGED = "flagged"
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
