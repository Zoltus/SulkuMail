package fi.sulku.sulkumail.data.repositories

import fi.sulku.sulkumail.auth.AccessTokens
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.remote.MailApi
import fi.sulku.sulkumail.data.remote.MailApiException
import fi.sulku.sulkumail.data.remote.gmail.GmailApi
import fi.sulku.sulkumail.data.remote.graph.GraphApi
import fi.sulku.sulkumail.data.remote.toMailApiException
import io.ktor.client.plugins.ResponseException
import org.koin.core.annotation.Provided
import org.koin.core.annotation.Single
import kotlin.time.Instant

/**
 * Talks to the account's mail provider and keeps the local cache ([MailRepository]) in step.
 * The UI observes [MailRepository]; this class only performs remote actions. Failed requests
 * throw [MailApiException] with a readable message.
 */
@Single
class MailSyncRepository(
    private val mails: MailRepository,
    private val gmail: GmailApi,
    private val graph: GraphApi,
    @Provided private val accessTokens: AccessTokens,
) {
    /**
     * Downloads [folder]'s mail within the account's [User.syncWindow] that isn't cached yet, and
     * removes cached mail that's no longer there (deleted, moved, or outside a shorter window).
     */
    suspend fun sync(user: User, folder: Folder) = remote(user) { api, accessToken ->
        val since = user.syncWindow.since(Instant.fromEpochMilliseconds(user.addedAtEpochMillis))
        val cachedIds = mails.cachedIds(user.id, folder)
        val serverIds = api.fetchFolder(accessToken, user.id, folder, since, cachedIds) {
            mails.saveMails(user.id, it)
        }
        mails.removeMails(user.id, cachedIds - serverIds)
    }

    /** Downloads the mail's body and attachment details into the cache. */
    suspend fun downloadContent(user: User, id: MailId) = remote(user) { api, accessToken ->
        mails.saveContent(user.id, id, api.fetchContent(accessToken, id))
    }

    /** Runs [call] with the account's API and a fresh access token; HTTP errors become [MailApiException]. */
    private suspend fun <T> remote(user: User, call: suspend (api: MailApi, accessToken: String) -> T): T {
        val api = when (user.provider) {
            MailProvider.GOOGLE -> gmail
            MailProvider.OUTLOOK -> graph
        }
        return try {
            call(api, accessTokens.get(user))
        } catch (e: ResponseException) {
            throw e.toMailApiException()
        }
    }
}
