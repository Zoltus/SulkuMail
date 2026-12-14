package fi.sulku.sulkumail.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.UserId
import kotlinx.coroutines.flow.Flow

@Dao
interface MailDao {
    @Query("SELECT * FROM mails WHERE userId = :userId ORDER BY receivedAtEpochMillis DESC, id")
    fun observeMails(userId: UserId): Flow<List<Mail>>

    @Query("SELECT * FROM mails WHERE userId = :userId AND folder = :folder ORDER BY receivedAtEpochMillis DESC, id")
    fun observeFolder(userId: UserId, folder: Folder): Flow<List<Mail>>

    @Query("SELECT id FROM mails WHERE userId = :userId AND folder = :folder")
    suspend fun getIds(userId: UserId, folder: Folder): List<MailId>

    @Query("SELECT * FROM mails WHERE userId = :userId AND id = :id")
    suspend fun getMail(userId: UserId, id: MailId): Mail?

    @Query("SELECT * FROM mails WHERE userId = :userId AND id = :id")
    fun observeMail(userId: UserId, id: MailId): Flow<Mail?>

    @Upsert
    suspend fun upsert(mails: List<Mail>)

    @Query("UPDATE mails SET body = :body, bodyHtml = :bodyHtml, attachments = :attachments WHERE userId = :userId AND id = :id")
    suspend fun setContent(userId: UserId, id: MailId, body: String, bodyHtml: String?, attachments: List<Attachment>)

    @Query("UPDATE mails SET summary = :summary WHERE userId = :userId AND id = :id")
    suspend fun setSummary(userId: UserId, id: MailId, summary: String)

    @Query("UPDATE mails SET isRead = :isRead WHERE userId = :userId AND id = :id")
    suspend fun setRead(userId: UserId, id: MailId, isRead: Boolean)

    @Query("UPDATE mails SET isStarred = :isStarred WHERE userId = :userId AND id = :id")
    suspend fun setStarred(userId: UserId, id: MailId, isStarred: Boolean)

    @Query("DELETE FROM mails WHERE userId = :userId AND id = :id")
    suspend fun delete(userId: UserId, id: MailId)

    @Query("DELETE FROM mails WHERE userId = :userId AND id IN (:ids)")
    suspend fun deleteAll(userId: UserId, ids: List<MailId>)

    @Query("DELETE FROM mails WHERE userId = :userId")
    suspend fun deleteForUser(userId: UserId)
}
