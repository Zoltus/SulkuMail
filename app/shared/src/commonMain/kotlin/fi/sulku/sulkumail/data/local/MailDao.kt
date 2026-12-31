package fi.sulku.sulkumail.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.RoomRawQuery
import androidx.room.Transaction
import androidx.room.Upsert
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.MailKey
import fi.sulku.sulkumail.data.model.SyncPoint
import fi.sulku.sulkumail.data.model.UnreadCount
import fi.sulku.sulkumail.data.model.UserId
import kotlinx.coroutines.flow.Flow

/** For lists, so without the bodies and summaries: with images inside they can be megabytes each. */
internal const val SELECT_FOR_LIST =
    "SELECT userId, id, sender, recipients, subject, NULL AS body, receivedAtEpochMillis, cc, bcc, labels, threadId, " +
        "isRead, isStarred, preview, folder, NULL AS bodyHtml, attachments, NULL AS summary, senderCheckFailed FROM mails "

@Dao
interface MailDao {
    @Query("SELECT * FROM mails WHERE userId = :userId ORDER BY receivedAtEpochMillis DESC, id")
    fun observeMails(userId: UserId): Flow<List<Mail>>

    /** See [searchQuery]. */
    @RawQuery(observedEntities = [Mail::class])
    fun observeSearch(query: RoomRawQuery): Flow<List<Mail>>

    @Query(
        SELECT_FOR_LIST +
            "WHERE userId = :userId AND folder = :folder AND (NOT :unreadOnly OR isRead = 0) AND (NOT :starredOnly OR isStarred) " +
            "ORDER BY receivedAtEpochMillis DESC, id LIMIT :limit"
    )
    fun observeFolder(userId: UserId, folder: Folder, limit: Int, unreadOnly: Boolean, starredOnly: Boolean): Flow<List<Mail>>

    @Query(
        "SELECT userId, folders, COUNT(*) AS count FROM " +
            "(SELECT userId, id, GROUP_CONCAT(folder) AS folders FROM mails WHERE isRead = 0 GROUP BY userId, id) " +
            "GROUP BY userId, folders"
    )
    fun observeUnreadCounts(): Flow<List<UnreadCount>>

    /** Those of [ids] that are unread in the inbox. Also finds another account's mail with the same ID, if it's one of [userIds]. */
    @Query("SELECT userId, id FROM mails WHERE isRead = 0 AND userId IN (:userIds) AND id IN (:ids) AND folder = 'INBOX'")
    suspend fun getUnreadInInbox(userIds: Collection<UserId>, ids: Collection<MailId>): List<MailKey>

    /** Room asks again after every change to the mails, and this asks as little as possible. */
    @Query("SELECT 0 FROM mails LIMIT 1")
    fun observeChanges(): Flow<Int?>

    @Query("DELETE FROM mails WHERE folder IN (:folders)")
    suspend fun deleteFolders(folders: Collection<Folder>)

    @Query("SELECT id FROM mails WHERE userId = :userId AND folder = :folder")
    suspend fun getIds(userId: UserId, folder: Folder): List<MailId>

    // A mail in two folders has two rows; prefers one with the body.
    @Query("SELECT * FROM mails WHERE userId = :userId AND id = :id ORDER BY body IS NULL LIMIT 1")
    suspend fun getMail(userId: UserId, id: MailId): Mail?

    @Query("SELECT * FROM mails WHERE userId = :userId AND id = :id AND folder = :folder")
    fun observeMail(userId: UserId, id: MailId, folder: Folder): Flow<Mail?>

    @Upsert
    suspend fun upsert(mails: List<Mail>)

    /**
     * Fetched mail has only headers; what was already downloaded or made for it is kept. Except for
     * drafts: Outlook keeps a draft's ID when it's edited, so the old content may be out of date.
     */
    @Transaction
    suspend fun upsertKeepingContent(mails: List<Mail>) = upsert(
        mails.map { mail ->
            val cached = if (mail.body == null && mail.folder != Folder.DRAFTS) getMail(mail.userId, mail.id) else null
            if (cached == null) mail else mail.copy(
                body = cached.body,
                bodyHtml = cached.bodyHtml,
                attachments = cached.attachments,
                summary = cached.summary,
                senderCheckFailed = cached.senderCheckFailed,
            )
        }
    )

    @Query(
        "UPDATE mails SET body = :body, bodyHtml = :bodyHtml, attachments = :attachments, senderCheckFailed = :senderCheckFailed " +
            "WHERE userId = :userId AND id = :id"
    )
    suspend fun setContent(
        userId: UserId,
        id: MailId,
        body: String,
        bodyHtml: String?,
        attachments: List<Attachment>,
        senderCheckFailed: Boolean,
    )

    @Query("UPDATE mails SET summary = :summary WHERE userId = :userId AND id = :id")
    suspend fun setSummary(userId: UserId, id: MailId, summary: String)

    @Query("UPDATE mails SET isRead = :isRead WHERE userId = :userId AND id IN (:ids)")
    suspend fun setRead(userId: UserId, ids: List<MailId>, isRead: Boolean)

    @Query("UPDATE mails SET isStarred = :isStarred WHERE userId = :userId AND id IN (:ids)")
    suspend fun setStarred(userId: UserId, ids: List<MailId>, isStarred: Boolean)

    @Query("DELETE FROM mails WHERE userId = :userId AND id IN (:ids)")
    suspend fun deleteAll(userId: UserId, ids: List<MailId>)

    @Query("DELETE FROM mails WHERE userId = :userId AND folder = :folder AND id IN (:ids)")
    suspend fun deleteAll(userId: UserId, folder: Folder, ids: List<MailId>)

    @Query("SELECT * FROM sync_points WHERE userId = :userId AND folder = :folder")
    suspend fun getSyncPoint(userId: UserId, folder: Folder): SyncPoint?

    @Upsert
    suspend fun upsertSyncPoint(point: SyncPoint)
}
