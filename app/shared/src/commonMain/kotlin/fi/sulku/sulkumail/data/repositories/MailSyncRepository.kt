package fi.sulku.sulkumail.data.repositories

import fi.sulku.sulkumail.auth.AccessTokens
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.FolderSource
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.OutgoingMail
import fi.sulku.sulkumail.data.model.SyncPoint
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.syncWindowFor
import fi.sulku.sulkumail.data.remote.MailApi
import fi.sulku.sulkumail.data.remote.MailApiException
import fi.sulku.sulkumail.data.remote.MailChanges
import fi.sulku.sulkumail.data.remote.SearchPage
import fi.sulku.sulkumail.data.remote.gmail.GmailApi
import fi.sulku.sulkumail.data.remote.graph.GraphApi
import fi.sulku.sulkumail.data.remote.receivedSince
import fi.sulku.sulkumail.data.remote.toMailApiException
import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import org.koin.core.annotation.Provided
import org.koin.core.annotation.Single
import kotlin.concurrent.Volatile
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
    /** Sends one change at a time, so quick clicks reach the server in the order they were made. */
    private val changes = Mutex()

    /** One per account folder, so two screens showing the same folder (a combined one) don't download it at once. */
    private val folderLocks = mutableMapOf<FolderSource, Mutex>()
    private val folderLocksLock = Mutex()

    /**
     * Brings [folder]'s cached mail up to date with the server, as far back as
     * [syncWindowFor] says. After the first time, only what changed is downloaded. A sync of the same
     * folder already running is waited for first.
     *
     * To sync several of the account's folders in a row, give each call the same [downloaded]. It keeps the
     * changes by the cursor they were asked with: Gmail's folders share them, so they're downloaded only once.
     *
     * Returns the unread mail that arrived since the last sync; none after a first or full download.
     */
    suspend fun sync(user: User, folder: Folder, downloaded: MutableMap<String, MailChanges> = mutableMapOf()): List<Mail> =
        folderLock(user, folder).withLock { syncNow(user, folder, downloaded) }

    private suspend fun folderLock(user: User, folder: Folder) =
        folderLocksLock.withLock { folderLocks.getOrPut(FolderSource(user.id, folder)) { Mutex() } }

    private suspend fun syncNow(user: User, folder: Folder, downloaded: MutableMap<String, MailChanges>) = remote(user) { api, accessToken ->
        val window = user.syncWindowFor(folder)
        val since = window.since(Instant.fromEpochMilliseconds(user.addedAtEpochMillis))
        val last = mails.getSyncPoint(user.id, folder)
        val changes = last?.let { downloaded[it.cursor] ?: api.fetchChanges(accessToken, user.id, folder, it.cursor) }
        if (changes != null) {
            downloaded[last.cursor] = changes
            val changed = changes.mails.filter { it.folder == folder }.receivedSince(since)
            val cachedIds = if (changed.isEmpty()) emptySet() else mails.cachedIds(user.id, folder)
            mails.saveMails(user.id, changed)
            mails.removeMails(user.id, folder, changes.changedIds - changed.map { it.id }.toSet())
            mails.saveSyncPoint(last.copy(cursor = changes.cursor))
            if (last.window == window && last.isComplete) return@remote changed.filter { !it.isRead && it.id !in cachedIds }
        }

        // The first fetch, one that was cut short, a changed window, or a cursor the provider has
        // forgotten. Without changes, cached mail may be out of date, so it's downloaded again too.
        val forgotten = last != null && changes == null
        val upToDateIds = if (changes == null) emptySet() else mails.cachedIds(user.id, folder)
        downloaded.clear() // This can take minutes, so the next folder asks for the changes again.
        val contents = api.fetchFolder(
            accessToken, user.id, folder, since, upToDateIds,
            started = { if (!forgotten) mails.saveSyncPoint(SyncPoint(user.id, folder, window, it, isComplete = false)) },
            save = { mails.saveMails(user.id, it) },
        )
        mails.removeMails(user.id, folder, mails.cachedIds(user.id, folder) - contents.ids)
        mails.saveSyncPoint(SyncPoint(user.id, folder, window, contents.cursor))
        emptyList()
    }

    /**
     * Asks the server for mail in [folder] with every one of [terms], as it also finds what isn't cached: old mail, and
     * the text of mail that hasn't been opened. Mail missing from the cache is saved in the folder's [Folder.found].
     */
    suspend fun search(user: User, folder: Folder, terms: List<String>, page: String?): SearchPage = remote(user) { api, accessToken ->
        val cachedIds = mails.cachedIds(user.id, folder) + mails.cachedIds(user.id, folder.found)
        api.search(accessToken, user.id, folder, terms, page, cachedIds).also { mails.saveMails(user.id, it.mails) }
    }

    /** Downloads the mail's body and attachment details into the cache. */
    suspend fun downloadContent(user: User, id: MailId) = remote(user) { api, accessToken ->
        mails.saveContent(user.id, id, api.fetchContent(accessToken, id))
    }

    suspend fun downloadAttachment(user: User, id: MailId, attachment: Attachment): ByteArray =
        remote(user) { api, accessToken -> api.fetchAttachment(accessToken, id, attachment.id) }

    suspend fun setRead(user: User, id: MailId, isRead: Boolean) =
        change(user, isRead, saveLocally = { mails.setRead(user.id, id, it) }) { api, accessToken ->
            api.setRead(accessToken, id, isRead)
        }

    suspend fun setStarred(user: User, id: MailId, isStarred: Boolean) =
        change(user, isStarred, saveLocally = { mails.setStarred(user.id, id, it) }) { api, accessToken ->
            api.setStarred(accessToken, id, isStarred)
        }

    /** Leaves the cache only once the server has moved it, so a failed delete loses nothing. */
    suspend fun moveToTrash(user: User, id: MailId) = withContext(NonCancellable) {
        remote(user) { api, accessToken -> api.moveToTrash(accessToken, id) }
        mails.removeMail(user.id, id)

    /** Whether the mail that's on its way now gets sent. Null when there's none. */
    @Volatile
    var sending: Deferred<Boolean>? = null
        private set

    /** Sends [mail]. When it fails, the message tells if it may have been sent anyway. */
    suspend fun send(user: User, mail: OutgoingMail) {
        val isSent = CompletableDeferred<Boolean>().also { sending = it }
        try {
            apiOf(user).send(accessTokens.get(user, toSend = true), user, mail)
            isSent.complete(true)
        } catch (e: ResponseException) {
            throw e.toMailApiException()
        } catch (e: IOException) {
            throw MailApiException("Can't reach the mail service, so the mail wasn't sent. Check your internet connection.", e)
        } finally {
            sending = null
            isSent.complete(false) // Does nothing if it was sent.
        }
    }

    /** Fetches sent mail, if it has been opened before: the first time downloads all of it. */
    suspend fun refreshSent(user: User) {
        if (mails.getSyncPoint(user.id, Folder.SENT) != null) sync(user, Folder.SENT)
    }

    /**
     * Shows the new [value] right away and takes it back if the server refuses it. Finishes even
     * if the screen is closed meanwhile, so the cache and the server don't end up different.
     */
    private suspend fun change(
        user: User,
        value: Boolean,
        saveLocally: suspend (Boolean) -> Unit,
        send: suspend (api: MailApi, accessToken: String) -> Unit,
    ) = withContext(NonCancellable) {
        saveLocally(value)
        try {
            changes.withLock { remote(user, send) }
            saveLocally(value) // again, in case a sync saved the server's older state meanwhile
        } catch (e: Exception) {
            saveLocally(!value)
            throw e
        }
    }

    /** Runs [call] with the account's API and a fresh access token; HTTP errors become [MailApiException]. */
    private suspend fun <T> remote(user: User, call: suspend (api: MailApi, accessToken: String) -> T): T = try {
        call(apiOf(user), accessTokens.get(user))
    } catch (e: ResponseException) {
        throw e.toMailApiException()
    }

    private fun apiOf(user: User): MailApi = when (user.provider) {
        MailProvider.GOOGLE -> gmail
        MailProvider.OUTLOOK -> graph
    }
}
