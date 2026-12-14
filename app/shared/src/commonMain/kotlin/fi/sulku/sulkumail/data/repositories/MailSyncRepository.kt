package fi.sulku.sulkumail.data.repositories

import fi.sulku.sulkumail.auth.AccessTokens
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.remote.MailApi
import fi.sulku.sulkumail.data.remote.MailApiException
import fi.sulku.sulkumail.data.remote.gmail.GmailApi
import fi.sulku.sulkumail.data.remote.graph.GraphApi
import fi.sulku.sulkumail.data.remote.toMailApiException
import io.ktor.client.plugins.ResponseException
import org.koin.core.annotation.Provided
import org.koin.core.annotation.Single
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/** How far back mail is fetched. TODO: per-account setting. */
const val SYNC_DAYS = 10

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
     * Downloads [folder]'s mail from the last [SYNC_DAYS] days that isn't cached yet, and removes
     * cached mail that's no longer there (deleted, moved, or older than that).
     */
    suspend fun sync(user: User, folder: Folder) = remote(user) { api, accessToken ->
        val since = Clock.System.now() - SYNC_DAYS.days
        val cachedIds = mails.cachedIds(user.id, folder)
        val serverIds = api.fetchFolder(accessToken, user.id, folder, since, cachedIds) {
            mails.saveMails(user.id, it)
        }
        mails.removeMails(user.id, cachedIds - serverIds)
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
