package fi.sulku.sulkumail.data.remote.gmail

import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailContent
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.model.splitAddresses
import fi.sulku.sulkumail.data.remote.MailApi
import fi.sulku.sulkumail.data.remote.decodeHtmlEntities
import fi.sulku.sulkumail.data.remote.decodeText
import fi.sulku.sulkumail.data.remote.htmlToText
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import org.koin.core.annotation.Single
import kotlin.io.encoding.Base64
import kotlin.time.Instant

/** Gmail REST API v1. Needs the `gmail.modify` scope. */
@Single
class GmailApi(private val http: HttpClient) : MailApi {

    /** Lists the IDs (500 per request), then downloads headers of the new ones, [PARALLEL] at a time. */
    override suspend fun fetchFolder(
        accessToken: String,
        userId: UserId,
        folder: Folder,
        since: Instant?,
        cachedIds: Set<MailId>,
        save: suspend (List<Mail>) -> Unit,
    ): Set<MailId> {
        val serverIds = listIds(accessToken, folder, since)
        (serverIds - cachedIds).chunked(PARALLEL).forEach { chunk ->
            val mails = coroutineScope {
                chunk.map { id -> async { getHeaders(accessToken, id)?.toMail(userId, folder) } }.awaitAll()
            }
            save(mails.filterNotNull())
        }
        return serverIds
    }

    /** IDs of [folder]'s mail received since [since], newest first. */
    private suspend fun listIds(accessToken: String, folder: Folder, since: Instant?): Set<MailId> {
        val ids = linkedSetOf<MailId>()
        var pageToken: String? = null
        do {
            val page: GmailMessageList = http.get("$BASE/messages") {
                bearerAuth(accessToken)
                parameter("labelIds", folder.gmailLabel)
                // Otherwise Gmail leaves spam and trash out of every listing.
                if (folder == Folder.SPAM || folder == Folder.TRASH) parameter("includeSpamTrash", true)
                since?.let { parameter("q", "after:${it.epochSeconds}") }
                parameter("maxResults", 500)
                pageToken?.let { parameter("pageToken", it) }
            }.body()
            page.messages.mapTo(ids) { MailId(it.id) }
            pageToken = page.nextPageToken
        } while (pageToken != null)
        return ids
    }

    /** Labels, snippet and the headers the list shows; null if the message was deleted meanwhile. */
    private suspend fun getHeaders(accessToken: String, id: MailId): GmailMessage? = try {
        http.get("$BASE/messages/${id.value}") {
            bearerAuth(accessToken)
            parameter("format", "metadata")
            HEADERS.forEach { parameter("metadataHeaders", it) }
        }.body()
    } catch (e: ClientRequestException) {
        if (e.response.status == HttpStatusCode.NotFound) null else throw e
    }

    /** The whole MIME tree in one request; attachment data stays on the server. */
    override suspend fun fetchContent(accessToken: String, id: MailId): MailContent {
        val message: GmailMessage = http.get("$BASE/messages/${id.value}") {
            bearerAuth(accessToken)
            parameter("format", "full")
            parameter("fields", "id,payload") // not the labels and headers again
        }.body()
        return message.payload?.toContent() ?: MailContent("")
    }

    private fun GmailMessage.toMail(userId: UserId, folder: Folder): Mail {
        val headers = payload?.headers.orEmpty().associate { it.name.lowercase() to it.value }
        return Mail(
            userId = userId,
            id = MailId(id),
            sender = headers["from"].orEmpty(),
            recipients = splitAddresses(headers["to"]),
            cc = splitAddresses(headers["cc"]),
            subject = headers["subject"].orEmpty(),
            receivedAtEpochMillis = internalDate?.toLongOrNull() ?: 0,
            labels = labelIds,
            threadId = threadId,
            isRead = "UNREAD" !in labelIds,
            isStarred = "STARRED" in labelIds,
            preview = snippet?.decodeHtmlEntities().orEmpty(),
            folder = folder,
        )
    }

    private companion object {
        const val BASE = "https://gmail.googleapis.com/gmail/v1/users/me"
        val HEADERS = listOf("From", "To", "Cc", "Subject")

        /** Concurrent message requests; Gmail rejects too many at once per user. */
        const val PARALLEL = 10
    }
}

private val Folder.gmailLabel: String
    get() = when (this) {
        Folder.INBOX -> "INBOX"
        Folder.SENT -> "SENT"
        Folder.DRAFTS -> "DRAFT"
        Folder.SPAM -> "SPAM"
        Folder.TRASH -> "TRASH"
    }

/**
 * The first text and HTML bodies (multipart/alternative puts both side by side) and the parts
 * that are files. Images shown inside the HTML (`cid:` with a Content-ID) aren't listed as files.
 */
internal fun GmailPart.toContent(): MailContent {
    val parts = flatten()
    fun body(mimeType: String) = parts.firstNotNullOfOrNull { part ->
        part.takeIf { it.mimeType.equals(mimeType, ignoreCase = true) && it.filename.isNullOrEmpty() }?.decodedData()
    }
    val html = body("text/html")
    val attachments = parts.mapNotNull { part ->
        val attachmentId = part.body?.attachmentId ?: return@mapNotNull null
        val inline = part.header("Content-ID") != null &&
            part.header("Content-Disposition")?.startsWith("attachment", ignoreCase = true) != true
        if (part.filename.isNullOrEmpty() || inline) return@mapNotNull null
        Attachment(attachmentId, part.filename, part.mimeType ?: "application/octet-stream", part.body.size)
    }
    return MailContent(text = body("text/plain") ?: html?.let(::htmlToText).orEmpty(), html = html, attachments = attachments)
}

private fun GmailPart.flatten(): List<GmailPart> = listOf(this) + parts.flatMap { it.flatten() }

private fun GmailPart.header(name: String) = headers.firstOrNull { it.name.equals(name, ignoreCase = true) }?.value

/** The part's text in its own charset; Gmail has already undone the transfer encoding. */
private fun GmailPart.decodedData(): String? {
    val data = body?.data ?: return null
    val charset = header("Content-Type")?.let { charsetParam.find(it)?.groupValues?.get(1) }
    return decodeText(base64Url.decode(data), charset)
}

private val charsetParam = Regex("""(?i)charset\s*=\s*"?([^";\s]+)""")
private val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL)

@Serializable
private class GmailMessageList(val messages: List<GmailMessageRef> = emptyList(), val nextPageToken: String? = null)

@Serializable
private class GmailMessageRef(val id: String)

@Serializable
private class GmailMessage(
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
    val headers: List<GmailHeader> = emptyList(),
    val body: GmailBody? = null,
    val parts: List<GmailPart> = emptyList(),
)

/** Small bodies come as base64url [data]; files have an [attachmentId] to download separately. */
@Serializable
internal class GmailBody(val data: String? = null, val attachmentId: String? = null, val size: Long = 0)

@Serializable
internal class GmailHeader(val name: String, val value: String)
