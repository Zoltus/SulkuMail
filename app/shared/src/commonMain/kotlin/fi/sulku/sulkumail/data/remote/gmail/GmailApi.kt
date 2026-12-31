package fi.sulku.sulkumail.data.remote.gmail

import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailContent
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.OutgoingMail
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.model.quoteTerm
import fi.sulku.sulkumail.data.model.splitAddresses
import fi.sulku.sulkumail.data.remote.FolderContents
import fi.sulku.sulkumail.data.remote.InlineImage
import fi.sulku.sulkumail.data.remote.MailApi
import fi.sulku.sulkumail.data.remote.MailApiException
import fi.sulku.sulkumail.data.remote.MailChanges
import fi.sulku.sulkumail.data.remote.SearchPage
import fi.sulku.sulkumail.data.remote.allowSlowDownload
import fi.sulku.sulkumail.data.remote.canShowInline
import fi.sulku.sulkumail.data.remote.decodeHtmlEntities
import fi.sulku.sulkumail.data.remote.decodeText
import fi.sulku.sulkumail.data.remote.failedGmailSenderCheck
import fi.sulku.sulkumail.data.remote.fetch
import fi.sulku.sulkumail.data.remote.htmlToText
import fi.sulku.sulkumail.data.remote.inlineImageIds
import fi.sulku.sulkumail.data.remote.mapNotNullParallel
import fi.sulku.sulkumail.data.remote.nullOn
import fi.sulku.sulkumail.data.remote.retryWhenBusy
import fi.sulku.sulkumail.data.remote.toMailApiException
import fi.sulku.sulkumail.data.remote.valuesOf
import fi.sulku.sulkumail.data.remote.withInlineImages
import io.ktor.client.HttpClient
import io.ktor.client.plugins.ResponseException
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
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
        started: suspend (cursor: String) -> Unit,
        save: suspend (List<Mail>) -> Unit,
    ): FolderContents {
        // Read first, so changes made during the download are included in the next fetchChanges.
        val profile: GmailProfile = http.fetch("$BASE/profile") { bearerAuth(accessToken) }
        started(profile.historyId)
        val serverIds = listIds(accessToken, folder, since)
        (serverIds - cachedIds).chunked(PARALLEL).forEach { ids ->
            save(getHeaders(accessToken, ids).map { it.toMail(userId, folder) })
        }
        return FolderContents(serverIds, profile.historyId)
    }

    /**
     * Gmail's history covers the whole mailbox and only tells which mails changed, so each one's
     * current labels are read to see which folders it's in.
     */
    override suspend fun fetchChanges(
        accessToken: String,
        userId: UserId,
        folder: Folder,
        cursor: String,
    ): MailChanges? {
        val changedIds = linkedSetOf<MailId>()
        var pageToken: String? = null
        var historyId: String
        do {
            // Not found: history is kept for about a week.
            val page: GmailHistoryPage = nullOn(HttpStatusCode.NotFound) {
                http.fetch("$BASE/history") {
                    bearerAuth(accessToken)
                    parameter("startHistoryId", cursor)
                    parameter("maxResults", 500)
                    pageToken?.let { parameter("pageToken", it) }
                }
            } ?: return null
            page.history.flatMap { it.changes }.mapTo(changedIds) { MailId(it.message.id) }
            historyId = page.historyId
            pageToken = page.nextPageToken
        } while (pageToken != null)

        val mails = getHeaders(accessToken, changedIds)
            .flatMap { mail -> Folder.real.filter { mail.isIn(it) }.map { mail.toMail(userId, it) } }
        return MailChanges(changedIds, mails, cursor = historyId)
    }

    /** IDs of [folder]'s mail received since [since], newest first. */
    private suspend fun listIds(accessToken: String, folder: Folder, since: Instant?): Set<MailId> {
        val ids = linkedSetOf<MailId>()
        var pageToken: String? = null
        do {
            val page: GmailMessageList = http.fetch("$BASE/messages") {
                bearerAuth(accessToken)
                inFolder(folder)
                since?.let { parameter("q", "after:${it.epochSeconds}") }
                parameter("maxResults", 500)
                pageToken?.let { parameter("pageToken", it) }
            }
            page.messages.mapTo(ids) { MailId(it.id) }
            pageToken = page.nextPageToken
        } while (pageToken != null)
        return ids
    }

    private fun HttpRequestBuilder.inFolder(folder: Folder) {
        parameter("labelIds", folder.gmailLabel)
        // Otherwise Gmail leaves spam and trash out of every listing.
        if (folder == Folder.SPAM || folder == Folder.TRASH) parameter("includeSpamTrash", true)
    }

    override suspend fun search(
        accessToken: String,
        userId: UserId,
        folder: Folder,
        terms: List<String>,
        page: String?,
        cachedIds: Set<MailId>,
    ): SearchPage {
        val found: GmailMessageList = http.fetch("$BASE/messages") {
            bearerAuth(accessToken)
            inFolder(folder)
            parameter("q", terms.joinToString(" ") { quoteTerm(it, "\"") })
            parameter("maxResults", SEARCH_PAGE)
            page?.let { parameter("pageToken", it) }
        }
        val ids = found.messages.map { MailId(it.id) }.toSet()
        val mails = getHeaders(accessToken, ids - cachedIds).map { it.toMail(userId, folder.found) }
        return SearchPage(ids, mails, found.nextPageToken)
    }

    private suspend fun getHeaders(accessToken: String, ids: Collection<MailId>): List<GmailMessage> =
        ids.mapNotNullParallel(PARALLEL) { getHeaders(accessToken, it) }

    /** Labels, snippet and the headers the list shows; null if the message was deleted meanwhile. */
    private suspend fun getHeaders(accessToken: String, id: MailId): GmailMessage? = nullOn(HttpStatusCode.NotFound) {
        http.fetch("$BASE/messages/${id.value}") {
            bearerAuth(accessToken)
            parameter("format", "metadata")
            HEADERS.forEach { parameter("metadataHeaders", it) }
        }
    }

    /** The whole MIME tree in one request, then the images its HTML shows. Other files stay on the server. */
    override suspend fun fetchContent(accessToken: String, id: MailId): MailContent {
        val message: GmailMessage = http.fetch("$BASE/messages/${id.value}") {
            bearerAuth(accessToken)
            parameter("format", "full")
            parameter("fields", "id,payload") // not the labels and headers again
        }
        val payload = message.payload ?: return MailContent("")
        val content = payload.toContent()
        val images = payload.inlineImages(content.html).entries.mapNotNullParallel(PARALLEL) { (contentId, image) ->
            nullOn(HttpStatusCode.NotFound) { InlineImage(contentId, image, fetchAttachment(accessToken, id, image.id)) }
        }
        return content.withInlineImages(images)
    }

    override suspend fun fetchAttachment(accessToken: String, id: MailId, attachmentId: String): ByteArray {
        val file: GmailBody = http.fetch("$BASE/messages/${id.value}/attachments/$attachmentId") {
            bearerAuth(accessToken)
            allowSlowDownload()
        }
        return base64Url.decode(file.data.orEmpty())
    }

    override suspend fun setRead(accessToken: String, ids: List<MailId>, isRead: Boolean) =
        setLabel(accessToken, ids, UNREAD, !isRead)

    override suspend fun setStarred(accessToken: String, ids: List<MailId>, isStarred: Boolean) =
        setLabel(accessToken, ids, STARRED, isStarred)

    /** Drafts are changed one by one, because Gmail doesn't promise to change their labels. */
    override fun groupsOf(mails: List<Mail>): List<List<MailId>> {
        val (drafts, others) = mails.partition { it.folder == Folder.DRAFTS || Folder.DRAFTS.gmailLabel in it.labels }
        return others.map { it.id }.chunked(BATCH) + drafts.map { listOf(it.id) }
    }

    /** Trash is a label too, so a group moves there with a label change. */
    override suspend fun moveToTrash(accessToken: String, ids: List<MailId>) =
        change(accessToken, ids, GmailLabelChange(ids, addLabelIds = listOf(Folder.TRASH.gmailLabel))) { id ->
            http.post("$BASE/messages/${id.value}/trash") { bearerAuth(accessToken) }
        }

    /**
     * Sends [all] as one request, which Gmail does as a whole or not at all. If it refuses that, which can be because of
     * a single mail that's gone, the mails are changed with [one] each. So is a mail on its own.
     */
    private suspend fun change(
        accessToken: String,
        ids: List<MailId>,
        all: GmailLabelChange,
        one: suspend (MailId) -> HttpResponse,
    ): Map<MailId, MailApiException> {
        if (ids.size == 1) return listOfNotNull(refusal(ids.single(), one)).toMap()
        val changed = nullOn(HttpStatusCode.BadRequest, HttpStatusCode.NotFound) {
            retryWhenBusy {
                http.post("$BASE/messages/batchModify") {
                    bearerAuth(accessToken)
                    contentType(ContentType.Application.Json)
                    setBody(all)
                }
            }
        }
        if (changed != null) return emptyMap()
        return ids.mapNotNullParallel(PARALLEL) { id -> refusal(id) { retryWhenBusy { one(it) } } }.toMap()
    }

    /** Why Gmail refused to [change] the mail, or null if it didn't. */
    private suspend fun refusal(id: MailId, change: suspend (MailId) -> HttpResponse): Pair<MailId, MailApiException>? = try {
        val _ = change(id)
        null
    } catch (e: ResponseException) {
        id to e.toMailApiException()
    }

    private suspend fun setLabel(accessToken: String, ids: List<MailId>, label: String, present: Boolean): Map<MailId, MailApiException> {
        fun change(ids: List<MailId> = emptyList()) =
            if (present) GmailLabelChange(ids, addLabelIds = listOf(label)) else GmailLabelChange(ids, removeLabelIds = listOf(label))
        return change(accessToken, ids, change(ids)) { id ->
            http.post("$BASE/messages/${id.value}/modify") {
                bearerAuth(accessToken)
                contentType(ContentType.Application.Json)
                setBody(change())
            }
        }
    }

    /** The same mail Gmail lists for [folder]: e.g. a trashed mail keeps its SENT label but isn't in sent mail. */
    private fun GmailMessage.isIn(folder: Folder): Boolean {
        val hidden = setOf(Folder.SPAM.gmailLabel, Folder.TRASH.gmailLabel) - folder.gmailLabel
        return folder.gmailLabel in labelIds && labelIds.none { it in hidden }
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
            isRead = UNREAD !in labelIds,
            isStarred = STARRED in labelIds,
            preview = snippet?.decodeHtmlEntities().orEmpty(),
            folder = folder,
        )
    }

    override suspend fun send(accessToken: String, user: User, mail: OutgoingMail) = http.sendWithGmail(accessToken, user, mail)

    private companion object {
        const val BASE = "https://gmail.googleapis.com/gmail/v1/users/me"
        const val UNREAD = "UNREAD"
        const val STARRED = "STARRED"
        val HEADERS = listOf("From", "To", "Cc", "Subject")

        /** Concurrent message requests; Gmail rejects too many at once per user. */
        const val PARALLEL = 10
        const val SEARCH_PAGE = 50

        /** The most mails in one label change. */
        const val BATCH = 1000
    }
}

private val Folder.gmailLabel: String
    get() = when (this) {
        Folder.INBOX -> "INBOX"
        Folder.SENT -> "SENT"
        Folder.DRAFTS -> "DRAFT"
        Folder.SPAM -> "SPAM"
        Folder.TRASH -> "TRASH"
        Folder.FOUND, Folder.FOUND_SPAM, Folder.FOUND_TRASH -> error("Not a Gmail folder")
    }

/** The first text and HTML bodies (multipart/alternative puts both side by side) and the parts that are files. */
internal fun GmailPart.toContent(): MailContent {
    val parts = flatten()
    fun body(mimeType: String) = parts.firstNotNullOfOrNull { part ->
        part.takeIf { it.mimeType.equals(mimeType, ignoreCase = true) && it.filename.isNullOrEmpty() }?.decodedData()
    }
    val html = body("text/html")
    val attachments = parts.mapNotNull { it.toAttachment() }.filter { it.name.isNotEmpty() }
    return MailContent(
        text = body("text/plain") ?: html?.let(::htmlToText).orEmpty(),
        html = html,
        attachments = attachments,
        senderCheckFailed = failedGmailSenderCheck(headers.valuesOf("Authentication-Results")),
    )
}

/** The attached images that [html] shows, by their Content-ID. */
internal fun GmailPart.inlineImages(html: String?): Map<String, Attachment> {
    val shownIds = inlineImageIds(html)
    return flatten().mapNotNull { part ->
        val contentId = part.header("Content-ID")?.trim()?.removeSurrounding("<", ">")?.takeIf { it in shownIds }
        val image = part.toAttachment()?.takeIf { it.canShowInline }
        if (contentId != null && image != null) contentId to image else null
    }.toMap()
}

/** Null for text and for parts that only hold other parts. */
private fun GmailPart.toAttachment(): Attachment? = body?.attachmentId?.let {
    Attachment(it, filename.orEmpty(), mimeType ?: "application/octet-stream", body.size)
}

private fun GmailPart.flatten(): List<GmailPart> = listOf(this) + parts.flatMap { it.flatten() }

private fun GmailPart.header(name: String) = headers.valuesOf(name).firstOrNull()

/** The part's text in its own charset; Gmail has already undone the transfer encoding. */
private fun GmailPart.decodedData(): String? {
    val data = body?.data ?: return null
    val charset = header("Content-Type")?.let { charsetParam.find(it)?.groupValues?.get(1) }
    return decodeText(base64Url.decode(data), charset)
}

private val charsetParam = Regex("""(?i)charset\s*=\s*"?([^";\s]+)""")
private val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL)
