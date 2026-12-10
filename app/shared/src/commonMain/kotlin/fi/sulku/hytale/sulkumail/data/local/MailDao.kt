package fi.sulku.hytale.sulkumail.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import fi.sulku.hytale.sulkumail.data.model.Mail
import kotlinx.coroutines.flow.Flow

@Dao
interface MailDao {
    @Query("SELECT * FROM mails WHERE userId = :userId ORDER BY receivedAtEpochMillis DESC, id")
    fun observeMails(userId: String): Flow<List<Mail>>

    @Query("SELECT * FROM mails WHERE userId = :userId AND id = :id")
    suspend fun getMail(userId: String, id: String): Mail?

    @Upsert
    suspend fun upsert(mails: List<Mail>)

    @Query("UPDATE mails SET isRead = :isRead WHERE userId = :userId AND id = :id")
    suspend fun setRead(userId: String, id: String, isRead: Boolean)

    @Query("UPDATE mails SET isStarred = :isStarred WHERE userId = :userId AND id = :id")
    suspend fun setStarred(userId: String, id: String, isStarred: Boolean)

    @Query("DELETE FROM mails WHERE userId = :userId AND id = :id")
    suspend fun delete(userId: String, id: String)

    @Query("DELETE FROM mails WHERE userId = :userId")
    suspend fun deleteForUser(userId: String)
}
