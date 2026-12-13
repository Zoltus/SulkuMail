package fi.sulku.hytale.sulkumail.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import fi.sulku.hytale.sulkumail.data.model.Mail
import fi.sulku.hytale.sulkumail.data.model.MailId
import fi.sulku.hytale.sulkumail.data.model.UserId
import kotlinx.coroutines.flow.Flow

@Dao
interface MailDao {
    @Query("SELECT * FROM mails WHERE userId = :userId ORDER BY receivedAtEpochMillis DESC, id")
    fun observeMails(userId: UserId): Flow<List<Mail>>

    @Query("SELECT * FROM mails WHERE userId = :userId AND id = :id")
    suspend fun getMail(userId: UserId, id: MailId): Mail?

    @Upsert
    suspend fun upsert(mails: List<Mail>)

    @Query("UPDATE mails SET isRead = :isRead WHERE userId = :userId AND id = :id")
    suspend fun setRead(userId: UserId, id: MailId, isRead: Boolean)

    @Query("UPDATE mails SET isStarred = :isStarred WHERE userId = :userId AND id = :id")
    suspend fun setStarred(userId: UserId, id: MailId, isStarred: Boolean)

    @Query("DELETE FROM mails WHERE userId = :userId AND id = :id")
    suspend fun delete(userId: UserId, id: MailId)

    @Query("DELETE FROM mails WHERE userId = :userId")
    suspend fun deleteForUser(userId: UserId)
}
