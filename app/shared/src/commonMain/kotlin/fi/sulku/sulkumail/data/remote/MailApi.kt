package fi.sulku.sulkumail.data.remote

import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailContent
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.OutgoingMail
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** A provider's mail API: [gmail.GmailApi] or [graph.GraphApi]. */
interface MailApi {
    /**
     * Downloads [folder]'s mail received since [since] (null: all of it), headers and preview only,
     * handing it to [save] in batches as it arrives so a long first fetch fills the list gradually.
     * Mail in [cachedIds] is skipped where that saves requests.
     *
     * [started] gets a cursor from before the download, if the provider has one. With it, a download
     * that's cut short can continue later, after [fetchChanges] has updated the mail already saved.
     */
    suspend fun fetchFolder(
        accessToken: String,
        userId: UserId,
        folder: Folder,
        since: Instant?,
        cachedIds: Set<MailId>,
        started: suspend (cursor: String) -> Unit,
        save: suspend (List<Mail>) -> Unit,
    ): FolderContents

    /**
     * What changed in [folder] after [cursor], from an earlier [fetchFolder] or [fetchChanges]. Gmail
     * tells it for all folders at once. Null when the provider no longer remembers that far back;
     * [fetchFolder] is needed again.
     */
    suspend fun fetchChanges(
        accessToken: String,
        userId: UserId,
        folder: Folder,
        cursor: String,
    ): MailChanges?

    /**
     * Searches [folder] for mail with every one of [terms], newest first. [page] is an earlier answer's
     * [SearchPage.next]. Only the mail that isn't in [cachedIds] is returned whole.
     */
    suspend fun search(
        accessToken: String,
        userId: UserId,
        folder: Folder,
        terms: List<String>,
        page: String?,
        cachedIds: Set<MailId>,
    ): SearchPage

    /** The mail's body (text, and HTML when it has one) and its attachments' details. */
    suspend fun fetchContent(accessToken: String, id: MailId): MailContent

    /** The file itself, for an attachment listed by [fetchContent]. */
    suspend fun fetchAttachment(accessToken: String, id: MailId, attachmentId: String): ByteArray

    /** Splits one account's [mails] into groups that can be changed together. */
    fun groupsOf(mails: List<Mail>): List<List<MailId>>

    /**
     * Changes one mail, or a group from [groupsOf]. Returns why it failed for each mail that was refused. Throws if the
     * request itself fails.
     */
    suspend fun setRead(accessToken: String, ids: List<MailId>, isRead: Boolean): Map<MailId, MailApiException>

    /** Like [setRead]. */
    suspend fun setStarred(accessToken: String, ids: List<MailId>, isStarred: Boolean): Map<MailId, MailApiException>

    /** Like [setRead]. Moves the mails to the provider's trash; they aren't deleted permanently. */
    suspend fun moveToTrash(accessToken: String, ids: List<MailId>): Map<MailId, MailApiException>

    /** Sends [mail] from [user]'s account, which also keeps it in sent mail. Never tries twice: see [sendOnce]. */
    suspend fun send(accessToken: String, user: User, mail: OutgoingMail)
}

/** A mail header, as both services send it. */
@Serializable
internal class MailHeader(val name: String, val value: String)

/** Every value of the header [name], topmost first. */
internal fun List<MailHeader>.valuesOf(name: String): List<String> = filter { it.name.equals(name, ignoreCase = true) }.map { it.value }

/** The IDs of all the folder's mail in the requested range, and where [MailApi.fetchChanges] continues. */
class FolderContents(val ids: Set<MailId>, val cursor: String)

/** The [ids] of mail that matches a search, the [mails] among them that weren't cached, and where more is found, if there is. */
class SearchPage(val ids: Set<MailId>, val mails: List<Mail>, val next: String?)

/** Everything that changed. [mails] has each changed mail once for every folder it's in now, so none for a deleted one. */
class MailChanges(val changedIds: Set<MailId>, val mails: List<Mail>, val cursor: String)

internal fun List<Mail>.receivedSince(since: Instant?): List<Mail> =
    if (since == null) this else filter { it.receivedAtEpochMillis >= since.toEpochMilliseconds() }

/** Runs [transform] for [limit] items at a time, keeping their order and leaving out nulls. */
internal suspend fun <T, R : Any> Iterable<T>.mapNotNullParallel(limit: Int, transform: suspend (T) -> R?): List<R> =
    chunked(limit).flatMap { chunk -> coroutineScope { chunk.map { async { transform(it) } }.awaitAll() } }.filterNotNull()

/** A big file may take minutes; the usual limit can be 15 seconds. Desktop ignores the limit for a pause in the data. */
internal fun HttpRequestBuilder.allowSlowDownload() = timeout {
    requestTimeoutMillis = 10 * 60_000
    socketTimeoutMillis = 60_000
}

/** Null instead of an exception when the server answers [request] with one of [statuses]. */
internal suspend fun <T> nullOn(vararg statuses: HttpStatusCode, request: suspend () -> T): T? = try {
    request()
} catch (e: ResponseException) {
    if (e.response.status in statuses) null else throw e
}

/** Reads from a mail service. When it's busy, tries again after a pause. */
internal suspend inline fun <reified T> HttpClient.fetch(url: String, noinline request: HttpRequestBuilder.() -> Unit): T =
    retryWhenBusy { get(url, request) }.body()

internal suspend fun retryWhenBusy(request: suspend () -> HttpResponse): HttpResponse {
    repeat(MAX_RETRIES) { retry ->
        try {
            return request()
        } catch (e: ResponseException) {
            if (!e.isRateLimit() && e.response.status != HttpStatusCode.ServiceUnavailable) throw e
            pauseBeforeRetry(retry, e.response.headers[HttpHeaders.RetryAfter]?.toLongOrNull())
        }
    }
    return request()
}

/** Waits longer for each [retry], and at least the seconds that the server [asked] for. */
internal suspend fun pauseBeforeRetry(retry: Int, asked: Long?) {
    // The random part keeps requests that failed together from all coming back at once.
    delay(maxOf(asked ?: 0, 1L shl retry).seconds.coerceAtMost(30.seconds) + Random.nextInt(500).milliseconds)
}

internal const val MAX_RETRIES = 3

/** Gmail answers either 429 or a 403 whose reason is `rateLimitExceeded` or `userRateLimitExceeded`. */
internal suspend fun ResponseException.isRateLimit(): Boolean = when (response.status) {
    HttpStatusCode.TooManyRequests -> true
    HttpStatusCode.Forbidden -> response.bodyAsText().contains("rateLimitExceeded", ignoreCase = true)
    else -> false
}

/** A mail request failed. [message] is meant for the user. [mayBeSent]: the mail to send may be on its way anyway. */
class MailApiException(message: String, cause: Throwable? = null, val mayBeSent: Boolean = false) : Exception(message, cause)

internal suspend fun ResponseException.toMailApiException() =
    MailApiException(statusText(if (isRateLimit()) 429 else response.status.value), cause = this)

internal fun statusText(status: Int): String = when (status) {
    401 -> "Your session has expired. Remove the account and add it again."
    403 -> "Mail access was not granted. Add the account again and allow access to your mail."
    404 -> "This mail is no longer on the server."
    429 -> "Too many requests. Try again in a moment."
    in 500..599 -> "The mail service is having problems ($status). Try again later."
    else -> "Mail request failed ($status)"
}
