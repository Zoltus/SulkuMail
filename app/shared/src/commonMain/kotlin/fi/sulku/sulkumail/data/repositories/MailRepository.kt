package fi.sulku.sulkumail.data.repositories

import fi.sulku.sulkumail.data.local.MailDao
import fi.sulku.sulkumail.data.local.searchQuery
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.FolderSource
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailContent
import fi.sulku.sulkumail.data.model.MailFilter
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.MailKey
import fi.sulku.sulkumail.data.model.SyncPoint
import fi.sulku.sulkumail.data.model.UnreadCount
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.model.mergeMailLists
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.Single

/** Local mail cache. These operations do not send mail or update a remote provider. */
interface MailRepository {

    fun observeMails(userId: UserId): Flow<List<Mail>>

    /** [folder]'s [limit] newest cached mails for a list. Bodies are left out; [observeMail] has them. */
    fun observeMails(userId: UserId, folder: Folder, limit: Int = Int.MAX_VALUE, filter: MailFilter = MailFilter()): Flow<List<Mail>>

    /** The cached mail in [folders] with every one of [terms], and the mail in [found]. */
    fun search(folders: List<FolderSource>, terms: List<String>, found: Map<FolderSource, Set<MailId>>, limit: Int): Flow<List<Mail>>

    /** Forgets the mail earlier searches found on the server. */
    suspend fun clearFound()

    /** The cached unread mail of every account. */
    fun observeUnreadCounts(): Flow<List<UnreadCount>>

    /** Those of [mails] that are cached as unread in their account's inbox. */
    suspend fun unreadInInbox(mails: Collection<MailKey>): Set<MailKey>

    /** Emits at the start and after every change to the cached mail. */
    fun observeChanges(): Flow<Unit>

    suspend fun cachedIds(userId: UserId, folder: Folder): Set<MailId>

    suspend fun getMail(userId: UserId, id: MailId): Mail?

    /**
     * The cached mail as it is in [folder], or null once it's removed from there. A mail moved to spam
     * can still be cached in the inbox too, and must not be treated as inbox mail when opened from spam.
     */
    fun observeMail(userId: UserId, id: MailId, folder: Folder): Flow<Mail?>

    /** Stores a downloaded body; the mail opens offline after this. */
    suspend fun saveContent(userId: UserId, id: MailId, content: MailContent)

    suspend fun saveSummary(userId: UserId, id: MailId, summary: String)

    /** Atomically inserts or updates a batch for an existing account, keeping bodies already downloaded. */
    suspend fun saveMails(userId: UserId, mails: List<Mail>)

    suspend fun setRead(userId: UserId, ids: Collection<MailId>, isRead: Boolean)

    suspend fun setStarred(userId: UserId, ids: Collection<MailId>, isStarred: Boolean)

    /** Removes the mails from every folder. */
    suspend fun removeMails(userId: UserId, ids: Collection<MailId>)

    suspend fun removeMails(userId: UserId, folder: Folder, ids: Collection<MailId>)

    /** Null until [folder] has been downloaded, at least partly: see [SyncPoint.isComplete]. */
    suspend fun getSyncPoint(userId: UserId, folder: Folder): SyncPoint?

    suspend fun saveSyncPoint(point: SyncPoint)
}

@Single // todo
class RoomMailRepository(private val mailDao: MailDao) : MailRepository {

    override fun observeMails(userId: UserId): Flow<List<Mail>> = mailDao.observeMails(userId)

    override fun observeMails(userId: UserId, folder: Folder, limit: Int, filter: MailFilter): Flow<List<Mail>> =
        mailDao.observeFolder(userId, folder, limit, filter.unreadOnly, filter.starredOnly)

    override fun search(folders: List<FolderSource>, terms: List<String>, found: Map<FolderSource, Set<MailId>>, limit: Int): Flow<List<Mail>> =
        mailDao.observeSearch(searchQuery(folders, terms, found, limit)).map { mergeMailLists(listOf(it)) }

    override suspend fun clearFound() = mailDao.deleteFolders(Folder.entries - Folder.real)

    override fun observeUnreadCounts(): Flow<List<UnreadCount>> = mailDao.observeUnreadCounts()

    override suspend fun unreadInInbox(mails: Collection<MailKey>): Set<MailKey> =
        mailDao.getUnreadInInbox(mails.map { it.userId }.distinct(), mails.map { it.id }).toSet()

    override fun observeChanges(): Flow<Unit> = mailDao.observeChanges().map {}

    override suspend fun cachedIds(userId: UserId, folder: Folder): Set<MailId> = mailDao.getIds(userId, folder).toSet()

    override suspend fun getMail(userId: UserId, id: MailId): Mail? = mailDao.getMail(userId, id)

    override fun observeMail(userId: UserId, id: MailId, folder: Folder): Flow<Mail?> = mailDao.observeMail(userId, id, folder)

    override suspend fun saveContent(userId: UserId, id: MailId, content: MailContent) =
        mailDao.setContent(userId, id, content.text, content.html, content.attachments, content.senderCheckFailed)

    override suspend fun saveMails(userId: UserId, mails: List<Mail>) {
        require(userId.value.isNotBlank()) { "User ID must not be blank" }
        require(mails.all { it.userId == userId && it.id.value.isNotBlank() }) {
            "Every message must have an ID and belong to the specified account"
        }
        if (mails.isNotEmpty()) mailDao.upsertKeepingContent(mails)
    }
    override suspend fun saveSummary(userId: UserId, id: MailId, summary: String) =
        mailDao.setSummary(userId, id, summary)

    override suspend fun setRead(userId: UserId, ids: Collection<MailId>, isRead: Boolean) =
        ids.chunked(MAX_IDS_PER_QUERY).forEach { mailDao.setRead(userId, it, isRead) }

    override suspend fun setStarred(userId: UserId, ids: Collection<MailId>, isStarred: Boolean) =
        ids.chunked(MAX_IDS_PER_QUERY).forEach { mailDao.setStarred(userId, it, isStarred) }

    override suspend fun removeMails(userId: UserId, ids: Collection<MailId>) {
        ids.chunked(MAX_IDS_PER_QUERY).forEach { mailDao.deleteAll(userId, it) }
    }

    override suspend fun removeMails(userId: UserId, folder: Folder, ids: Collection<MailId>) {
        ids.chunked(MAX_IDS_PER_QUERY).forEach { mailDao.deleteAll(userId, folder, it) }
    }

    override suspend fun getSyncPoint(userId: UserId, folder: Folder): SyncPoint? = mailDao.getSyncPoint(userId, folder)

    override suspend fun saveSyncPoint(point: SyncPoint) = mailDao.upsertSyncPoint(point)

    private companion object {
        /** SQLite takes at most 32,766 values in one query. */
        const val MAX_IDS_PER_QUERY = 10_000
    }
}
