package fi.sulku.sulkumail.data.remote.graph

import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailContent
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.OutgoingMail
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.model.quoteTerm
import fi.sulku.sulkumail.data.remote.FolderContents
import fi.sulku.sulkumail.data.remote.InlineImage
import fi.sulku.sulkumail.data.remote.MAX_RETRIES
import fi.sulku.sulkumail.data.remote.MailApi
import fi.sulku.sulkumail.data.remote.MailApiException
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
import fi.sulku.sulkumail.data.remote.pauseBeforeRetry
import fi.sulku.sulkumail.data.remote.receivedSince
import fi.sulku.sulkumail.data.remote.retryWhenBusy
import fi.sulku.sulkumail.data.remote.statusText
import fi.sulku.sulkumail.data.remote.valuesOf
import fi.sulku.sulkumail.data.remote.withInlineImages
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.accept
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.encodeToJsonElement
import org.koin.core.annotation.Single
import kotlin.io.encoding.Base64
import kotlin.time.Instant

/** Microsoft Graph v1.0 mail. Needs `Mail.ReadWrite`, and `Mail.Send` to send. */
@Single
class GraphApi(private val http: HttpClient) : MailApi {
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

    override suspend fun search(
        accessToken: String,
        userId: UserId,
        folder: Folder,
        terms: List<String>,
        page: String?,
        cachedIds: Set<MailId>,
    ): SearchPage {
        val answer: GraphMessagePage = http.fetch(page ?: "$BASE/mailFolders/${folder.graphName}/messages") {
            bearerAuth(accessToken)
            if (page == null) {
                // All of it in quotes: without them, Outlook answers several words with just the newest mail.
                parameter("\$search", terms.joinToString(" AND ", "\"", "\"") { quoteTerm(it, "\\\"") })
                parameter("\$select", SELECT)
                parameter("\$top", SEARCH_PAGE)
            }
        }
        val lastingIds = lastingIds(accessToken, answer.value.map { it.id })
        val mails = answer.value.map { it.toMail(userId, folder.found).copy(id = MailId(lastingIds[it.id] ?: it.id)) }
        return SearchPage(mails.map { it.id }.toSet(), mails.filter { it.id !in cachedIds }, answer.nextLink)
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

    override suspend fun setRead(accessToken: String, ids: List<MailId>, isRead: Boolean) =
        update(accessToken, ids, GraphMessageUpdate(isRead = isRead))

    override suspend fun setStarred(accessToken: String, ids: List<MailId>, isStarred: Boolean) =
        update(accessToken, ids, GraphMessageUpdate(flag = GraphFlag(if (isStarred) FLAGGED else "notFlagged")))

    override fun groupsOf(mails: List<Mail>): List<List<MailId>> = mails.map { it.id }.chunked(BATCH)

    override suspend fun moveToTrash(accessToken: String, ids: List<MailId>) =
        change(accessToken, ids, HttpMethod.Post, "/move", Json.encodeToJsonElement(GraphMove(destinationId = Folder.TRASH.graphName)))

    /** Sends the same request for each mail, together if there are many. */
    private suspend fun change(
        accessToken: String,
        ids: List<MailId>,
        method: HttpMethod,
        action: String,
        body: JsonElement,
    ): Map<MailId, MailApiException> {
        if (ids.size > 1) return changeTogether(accessToken, ids, method, action, body)
        http.request("$BASE/messages/${ids.single().value}$action") {
            this.method = method
            authorize(accessToken)
            // As text: the GraalVM build doesn't have the serializer that Ktor would look up for a JsonElement.
            setBody(TextContent(body.toString(), ContentType.Application.Json))
        }
        return emptyMap()
    }

    /**
     * Each mail gets its own answer inside the one that comes. Graph itself does at most four at a time, which is what
     * a mailbox allows, so only one of these is sent at once. The mails it was too busy for are sent again after a pause.
     */
    private suspend fun changeTogether(
        accessToken: String,
        ids: List<MailId>,
        method: HttpMethod,
        action: String,
        body: JsonElement,
    ): Map<MailId, MailApiException> {
        val refused = mutableMapOf<MailId, MailApiException>()
        var left = ids
        for (retry in 0..MAX_RETRIES) {
            val requests = left.mapIndexed { index, id ->
                val headers = mapOf("Content-Type" to "application/json", "Prefer" to IMMUTABLE_IDS)
                GraphBatchRequest("$index", method.value, "/me/messages/${id.value}$action", headers, body)
            }
            val answer: GraphBatchAnswer = retryWhenBusy {
                http.post(BATCH_URL) {
                    bearerAuth(accessToken)
                    contentType(ContentType.Application.Json)
                    setBody(GraphBatch(requests))
                }
            }.body()
            val answers = answer.responses.associateBy { it.id } // They come in any order.
            val failed = left.mapIndexed { index, id -> id to (answers["$index"] ?: GraphBatchResponse("$index", status = 500)) }
                .filter { (_, answer) -> answer.status !in 200..299 }
            val busy = failed.filter { (_, answer) -> retry < MAX_RETRIES && (answer.status == 429 || answer.status == 503) }
            (failed - busy.toSet()).associateTo(refused) { (id, answer) -> id to MailApiException(statusText(answer.status)) }
            if (busy.isEmpty()) break
            pauseBeforeRetry(retry, asked = busy.maxOf { (_, answer) -> answer.retryAfter })
            left = busy.map { (id, _) -> id }
        }
        return refused
    }

    private suspend fun update(accessToken: String, ids: List<MailId>, update: GraphMessageUpdate) =
        change(accessToken, ids, HttpMethod.Patch, action = "", Json.encodeToJsonElement(update))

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

    override suspend fun send(accessToken: String, user: User, mail: OutgoingMail) = http.sendWithGraph(accessToken, mail)

    private companion object {
        const val BASE = "https://graph.microsoft.com/v1.0/me"
        const val BATCH_URL = "https://graph.microsoft.com/v1.0/\$batch"

        /** The most requests in one batch. */
        const val BATCH = 20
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
        Folder.FOUND, Folder.FOUND_SPAM, Folder.FOUND_TRASH -> error("Not an Outlook folder")
    }
