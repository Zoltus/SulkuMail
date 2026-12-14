package fi.sulku.sulkumail.data.remote.gmail

import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.model.splitAddresses
import fi.sulku.sulkumail.data.remote.MailApi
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

/** Gmail's snippet escapes HTML characters (`&#39;`, `&amp;`, ...); other text, emoji included, comes as is. */
internal fun String.decodeHtmlEntities(): String = entity.replace(this) { match ->
    val name = match.groupValues[1]
    val code = if (name.startsWith('#')) name.drop(1).toIntOrNull()?.takeIf { it in 1..0xFFFF } else null
    code?.toChar()?.toString() ?: namedEntities[name] ?: match.value
}

private val entity = Regex("&(#[0-9]+|[a-zA-Z]+);")
private val namedEntities = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ")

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
    val payload: GmailPayload? = null,
)

@Serializable
private class GmailPayload(val headers: List<GmailHeader> = emptyList())

@Serializable
private class GmailHeader(val name: String, val value: String)
