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
import fi.sulku.sulkumail.data.model.UserId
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
    /**
     * One per account folder, so two screens showing the same folder (a combined one) don't download it at once.
     * One per account for changes, so quick clicks reach the server in the order they were made.
     */
    private val locks = mutableMapOf<Any, Mutex>()
    private val locksLock = Mutex()

    /** [key] is a [FolderSource] or an account's ID. */
    private suspend fun lockOf(key: Any) = locksLock.withLock { locks.getOrPut(key) { Mutex() } }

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
        lockOf(FolderSource(user.id, folder)).withLock { syncNow(user, folder, downloaded) }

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

    // These change any number of the account's mails, with as few requests as possible. If some fail, the others are still changed.

    suspend fun setRead(user: User, changed: List<Mail>, isRead: Boolean) =
        change(user, changed.filter { it.isRead != isRead }, isRead, mails::setRead) { api, accessToken, ids -> api.setRead(accessToken, ids, isRead) }

    suspend fun setStarred(user: User, changed: List<Mail>, isStarred: Boolean) =
        change(user, changed.filter { it.isStarred != isStarred }, isStarred, mails::setStarred) { api, accessToken, ids ->
            api.setStarred(accessToken, ids, isStarred)
        }

    /** Leaves the cache only once the server has moved it, so a failed delete loses nothing. */
    suspend fun moveToTrash(user: User, moved: List<Mail>) = withContext(NonCancellable) {
        val failed = sendInGroups(user, moved) { api, accessToken, ids -> api.moveToTrash(accessToken, ids) }
        mails.removeMails(user.id, moved.map { it.id } - failed.keys)
        failed.throwFor(moved.size)
    }

    /** Sends a change of [changed] in groups, one at a time. Returns why it failed for each mail it failed for. */
    private suspend fun sendInGroups(
        user: User,
        changed: List<Mail>,
        send: suspend (api: MailApi, accessToken: String, ids: List<MailId>) -> Map<MailId, Exception>,
    ): Map<MailId, Exception> = lockOf(user.id).withLock {
        val groups = apiOf(user).groupsOf(changed)
        val failed = mutableMapOf<MailId, Exception>()
        for ((index, ids) in groups.withIndex()) {
            try {
                failed += remote(user) { api, accessToken -> send(api, accessToken, ids) }
            } catch (e: Exception) {
                // Offline or signed out, for example. The rest would only fail the same way.
                groups.drop(index).flatten().associateWithTo(failed) { e }
                break
            }
        }
        failed
    }

    /** Throws if any of the [total] changed mails failed. */
    private fun Map<MailId, Exception>.throwFor(total: Int) {
        val error = values.firstOrNull() ?: return
        throw if (size == total) error else MailApiException("Failed for $size of $total mails. ${error.message}", error)
    }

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
     * Shows the new [value] right away and takes it back for the mails that the server refuses. Finishes even
     * if the screen is closed meanwhile, so the cache and the server don't end up different.
     */
    private suspend fun change(
        user: User,
        changed: List<Mail>,
        value: Boolean,
        saveLocally: suspend (UserId, Collection<MailId>, Boolean) -> Unit,
        send: suspend (api: MailApi, accessToken: String, ids: List<MailId>) -> Map<MailId, Exception>,
    ) = withContext(NonCancellable) {
        val all = changed.map { it.id }
        saveLocally(user.id, all, value)
        val failed = sendInGroups(user, changed, send)
        saveLocally(user.id, all - failed.keys, value) // again, in case a sync saved the server's older state meanwhile
        saveLocally(user.id, failed.keys, !value)
        failed.throwFor(all.size)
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
