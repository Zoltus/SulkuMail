package fi.sulku.sulkumail.data.remote

import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailContent
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.UserId
import io.ktor.client.plugins.ResponseException
import kotlin.time.Instant

/** A provider's mail API: [gmail.GmailApi] or [graph.GraphApi]. */
interface MailApi {
    /**
     * Downloads [folder]'s mail received since [since] (null: all of it) that isn't in [cachedIds],
     * headers and preview only, handing it to [save] in batches as it arrives so a long first
     * fetch fills the list gradually. Returns the IDs of all mail in that range on the server.
     */
    suspend fun fetchFolder(
        accessToken: String,
        userId: UserId,
        folder: Folder,
        since: Instant?,
        cachedIds: Set<MailId>,
        save: suspend (List<Mail>) -> Unit,
    ): Set<MailId>

    /** The mail's body (text, and HTML when it has one) and its attachments' details. */
    suspend fun fetchContent(accessToken: String, id: MailId): MailContent

    suspend fun setRead(accessToken: String, id: MailId, isRead: Boolean)

    suspend fun setStarred(accessToken: String, id: MailId, isStarred: Boolean)

    /** Moves the mail to the provider's trash; it isn't deleted permanently. */
    suspend fun moveToTrash(accessToken: String, id: MailId)
}

/** A mail request failed. [message] is meant for the user. */
class MailApiException(message: String, cause: Throwable? = null) : Exception(message, cause)

internal fun ResponseException.toMailApiException() = MailApiException(
    message = when (val status = response.status.value) {
        401 -> "Your session has expired. Remove the account and add it again."
        403 -> "Mail access was not granted. Add the account again and allow access to your mail."
        404 -> "This mail is no longer on the server."
        429 -> "Too many requests. Try again in a moment."
        in 500..599 -> "The mail service is having problems ($status). Try again later."
        else -> "Mail request failed ($status)"
    },
    cause = this,
)
