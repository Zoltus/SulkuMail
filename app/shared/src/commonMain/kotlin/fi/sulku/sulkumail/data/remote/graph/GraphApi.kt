package fi.sulku.sulkumail.data.remote.graph

import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailContent
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.model.quoteTerm
import fi.sulku.sulkumail.data.remote.FolderContents
import fi.sulku.sulkumail.data.remote.InlineImage
import fi.sulku.sulkumail.data.remote.MailApi
import fi.sulku.sulkumail.data.remote.MailChanges
import fi.sulku.sulkumail.data.remote.SearchPage
import fi.sulku.sulkumail.data.remote.allowSlowDownload
import fi.sulku.sulkumail.data.remote.canShowInline
import fi.sulku.sulkumail.data.remote.failedOutlookSenderCheck
import fi.sulku.sulkumail.data.remote.fetch
import fi.sulku.sulkumail.data.remote.htmlToText
import fi.sulku.sulkumail.data.remote.inlineImageIds
import fi.sulku.sulkumail.data.remote.mapNotNullParallel
import fi.sulku.sulkumail.data.remote.nullOn
import fi.sulku.sulkumail.data.remote.receivedSince
import fi.sulku.sulkumail.data.remote.retryWhenBusy
import fi.sulku.sulkumail.data.remote.valuesOf
import fi.sulku.sulkumail.data.remote.withInlineImages
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.accept
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.contentType
import org.koin.core.annotation.Single
import kotlin.io.encoding.Base64
import kotlin.time.Instant

/** Microsoft Graph v1.0 mail. Needs `Mail.ReadWrite`. */
@Single
class GraphApi(private val http: HttpClient) : MailApi {
    /** The IDs of each account's spam and trash folders. */
    private val hiddenFolders = mutableMapOf<UserId, List<String>>()

    /**
     * Pages through the folder; headers and preview come with the list, so nothing is skipped. The
     * cursor comes only at the end, so a download that's cut short starts over.
     */
    override suspend fun fetchFolder(
        accessToken: String,
        userId: UserId,
        folder: Folder,
        since: Instant?,
        cachedIds: Set<MailId>,
        started: suspend (cursor: String) -> Unit,
        save: suspend (List<Mail>) -> Unit,
    ): FolderContents {
        val serverIds = linkedSetOf<MailId>()
        suspend fun download(filterSince: Instant?) = followDelta(accessToken, deltaUrl(folder, filterSince)) { page ->
            val mails = page.filter { it.isComplete }.map { it.toMail(userId, folder) }.receivedSince(since)
            mails.mapTo(serverIds) { it.id }
            // Deleted or moved while the folder is being read; the next fetchChanges won't repeat it.
            page.filter { it.removed != null }.forEach { serverIds -= MailId(it.id) }
            save(mails)
        }
        var cursor = download(since)
        // Graph's date filter stops at 5,000 mails. Then the whole folder is read and filtered here.
        if (since != null && serverIds.size >= FILTER_LIMIT) cursor = download(null)
        return FolderContents(serverIds, cursor)
    }

    override suspend fun fetchChanges(
        accessToken: String,
        userId: UserId,
        folder: Folder,
        cursor: String,
    ): MailChanges? {
        val changed = linkedMapOf<MailId, GraphMessage>()
        // Graph documents only "40X" for a forgotten delta link; 401, 403 and 429 mean other things.
        val newCursor = nullOn(HttpStatusCode.BadRequest, HttpStatusCode.NotFound, HttpStatusCode.Gone) {
            followDelta(accessToken, cursor) { page -> page.associateByTo(changed) { MailId(it.id) } }
        } ?: return null
        val mails = changed.values.filter { it.removed == null }
            // A read/unread change comes with nothing else, so the rest is read separately.
            .mapNotNullParallel(PARALLEL) { if (it.isComplete) it else getMessage(accessToken, it.id) }
            .map { it.toMail(userId, folder) }
        return MailChanges(changed.keys, mails, newCursor)
    }

    private fun deltaUrl(folder: Folder, since: Instant?) =
        URLBuilder("$BASE/mailFolders/${folder.graphName}/messages/delta").apply {
            parameters.append("\$select", SELECT)
            // Whole seconds: Graph's date literal doesn't take Kotlin's nanosecond precision.
            since?.let { parameters.append("\$filter", "receivedDateTime ge ${Instant.fromEpochSeconds(it.epochSeconds)}") }
            parameters.append("\$orderby", "receivedDateTime desc")
        }.buildString()

    /** Reads every page from [url] on. Returns the link that continues from here with later changes. */
    private suspend fun followDelta(accessToken: String, url: String, onPage: suspend (List<GraphMessage>) -> Unit): String {
        var next = url
        while (true) {
            val page: GraphMessagePage = http.fetch(next) {
                bearerAuth(accessToken)
                header("Prefer", "$IMMUTABLE_IDS, odata.maxpagesize=$PAGE_SIZE")
            }
            onPage(page.value)
            next = page.nextLink ?: return page.deltaLink ?: error("Outlook sent an incomplete answer. Try again.")
        }
    }

    /** Outlook leaves out spam and trash by itself, but doesn't promise it. Shown as other mail, spam would be trusted more. */
    override suspend fun search(
        accessToken: String,
        userId: UserId,
        terms: List<String>,
        page: String?,
        missing: suspend (Set<MailId>) -> Set<MailId>,
    ): SearchPage {
        val hidden = hiddenFolders.getOrPut(userId) {
            listOf(Folder.SPAM, Folder.TRASH).map { folder ->
                http.fetch<GraphFolder>("$BASE/mailFolders/${folder.graphName}") {
                    bearerAuth(accessToken)
                    parameter("\$select", "id")
                }.id
            }
        }
        val answer: GraphMessagePage = http.fetch(page ?: "$BASE/messages") {
            bearerAuth(accessToken)
            if (page == null) {
                // All of it in quotes: without them, Outlook answers several words with just the newest mail.
                parameter("\$search", terms.joinToString(" AND ", "\"", "\"") { quoteTerm(it, "\\\"") })
                parameter("\$select", "$SELECT,parentFolderId")
                parameter("\$top", SEARCH_PAGE)
            }
        }
        val found = answer.value.filter { it.parentFolderId !in hidden }
        val lastingIds = lastingIds(accessToken, found.map { it.id })
        val mails = found.map { it.toMail(userId, Folder.FOUND).copy(id = MailId(lastingIds[it.id] ?: it.id)) }
        val ids = mails.map { it.id }.toSet()
        val missingIds = missing(ids)
        return SearchPage(ids, mails.filter { it.id in missingIds }, answer.nextLink)
    }

    /** A search ignores [IMMUTABLE_IDS], so its IDs are changed to the ones the cached mail has. */
    private suspend fun lastingIds(accessToken: String, ids: List<String>): Map<String, String?> {
        if (ids.isEmpty()) return emptyMap()
        val answer: GraphIds = retryWhenBusy {
            http.post("$BASE/translateExchangeIds") {
                bearerAuth(accessToken)
                contentType(ContentType.Application.Json)
                setBody(GraphIdChange(ids, sourceIdType = "restId", targetIdType = "restImmutableEntryId"))
            }
        }.body()
        return answer.value.associate { it.sourceId to it.targetId }
    }

    /** Null if the message was deleted meanwhile. */
    private suspend fun getMessage(accessToken: String, id: String): GraphMessage? = nullOn(HttpStatusCode.NotFound) {
        http.fetch("$BASE/messages/$id") {
            authorize(accessToken)
            parameter("\$select", SELECT)
        }
    }

    /** Graph sends one body, HTML for nearly all mail, with the attachments' details expanded. */
    override suspend fun fetchContent(accessToken: String, id: MailId): MailContent {
        val message: GraphMessageContent = http.fetch("$BASE/messages/${id.value}") {
            authorize(accessToken)
            parameter("\$select", "body,internetMessageHeaders")
            parameter("\$expand", "attachments(\$select=id,name,contentType,size,isInline)")
        }
        val body = message.body
        val html = body?.content?.takeIf { body.contentType.equals("html", ignoreCase = true) }
        val content = MailContent(
            text = html?.let(::htmlToText) ?: body?.content.orEmpty(),
            html = html,
            attachments = message.attachments.map { it.toAttachment() },
            senderCheckFailed = failedOutlookSenderCheck(message.internetMessageHeaders.valuesOf("Authentication-Results")),
        )
        if (inlineImageIds(html).isEmpty()) return content
        val images = message.attachments.filter { it.isInline }.map { it.toAttachment() }.filter { it.canShowInline }
            .mapNotNullParallel(PARALLEL) { getInlineImage(accessToken, id, it) }
        return content.withInlineImages(images)
    }

    /** Read one by one, because an attachment's Content-ID isn't available when they're listed. */
    private suspend fun getInlineImage(accessToken: String, id: MailId, image: Attachment): InlineImage? {
        val file: GraphAttachment = nullOn(HttpStatusCode.NotFound) {
            http.fetch("$BASE/messages/${id.value}/attachments/${image.id}") {
                authorize(accessToken)
                allowSlowDownload()
            }
        } ?: return null
        return if (file.contentId == null || file.contentBytes == null) null
        else InlineImage(file.contentId, image, Base64.decode(file.contentBytes))
    }

    private fun GraphAttachment.toAttachment(): Attachment {
        // An attached mail has only its subject as the name, and downloads as a .eml file.
        val fileName = if (type == "#microsoft.graph.itemAttachment") "${name ?: "mail"}.eml" else name.orEmpty()
        return Attachment(id, fileName, contentType ?: "application/octet-stream", size)
    }

    override suspend fun fetchAttachment(accessToken: String, id: MailId, attachmentId: String): ByteArray =
        http.fetch("$BASE/messages/${id.value}/attachments/$attachmentId/\$value") {
            authorize(accessToken)
            accept(ContentType.Any)
            allowSlowDownload()
        }

    override suspend fun setRead(accessToken: String, id: MailId, isRead: Boolean) =
        update(accessToken, id, GraphMessageUpdate(isRead = isRead))

    override suspend fun setStarred(accessToken: String, id: MailId, isStarred: Boolean) =
        update(accessToken, id, GraphMessageUpdate(flag = GraphFlag(if (isStarred) FLAGGED else "notFlagged")))

    override suspend fun moveToTrash(accessToken: String, id: MailId) {
        http.post("$BASE/messages/${id.value}/move") {
            authorize(accessToken)
            contentType(ContentType.Application.Json)
            setBody(GraphMove(destinationId = Folder.TRASH.graphName))
        }
    }

    private suspend fun update(accessToken: String, id: MailId, update: GraphMessageUpdate) {
        http.patch("$BASE/messages/${id.value}") {
            authorize(accessToken)
            contentType(ContentType.Application.Json)
            setBody(update)
        }
    }

    private fun HttpRequestBuilder.authorize(accessToken: String) {
        bearerAuth(accessToken)
        header("Prefer", IMMUTABLE_IDS)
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

    /**
     * `"Name" <address>` like a mail header, or the bare address when there's no separate name. The sender
     * chooses the name, so it's quoted: one like `info@bank.com (` would otherwise pass for the address.
     */
    private fun GraphRecipient.display(): String {
        val address = emailAddress.address.orEmpty()
        val name = emailAddress.name
        return if (name.isNullOrBlank() || name == address) address else "\"${name.filterNot { it == '"' || it == '\\' }}\" <$address>"
    }

    private companion object {
        const val BASE = "https://graph.microsoft.com/v1.0/me"
        const val PAGE_SIZE = 100
        const val SEARCH_PAGE = 50
        const val FILTER_LIMIT = 5000

        /** Concurrent requests; Graph allows four per mailbox. */
        const val PARALLEL = 4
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
        Folder.FOUND -> error("Not an Outlook folder")
    }
