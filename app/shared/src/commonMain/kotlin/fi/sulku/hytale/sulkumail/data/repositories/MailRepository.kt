package fi.sulku.hytale.sulkumail.data.repositories

import fi.sulku.hytale.sulkumail.data.local.MailDao
import fi.sulku.hytale.sulkumail.data.model.Mail
import kotlinx.coroutines.flow.Flow
import org.koin.core.annotation.Single

/** Local mail cache. These operations do not send mail or update a remote provider. */
interface MailRepository {
    fun observeMails(userId: String): Flow<List<Mail>>
    suspend fun getMail(userId: String, id: String): Mail?
    /** Atomically inserts or updates a batch for an existing account. */
    suspend fun saveMails(userId: String, mails: List<Mail>)
    suspend fun setRead(userId: String, id: String, isRead: Boolean)
    suspend fun setStarred(userId: String, id: String, isStarred: Boolean)
    suspend fun removeMail(userId: String, id: String)
    suspend fun clearMail(userId: String)
}

@Single // todo
class RoomMailRepository(private val mailDao: MailDao) : MailRepository {
    override fun observeMails(userId: String): Flow<List<Mail>> = mailDao.observeMails(userId)
    override suspend fun getMail(userId: String, id: String): Mail? = mailDao.getMail(userId, id)
    override suspend fun saveMails(userId: String, mails: List<Mail>) {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        require(mails.all { it.userId == userId && it.id.isNotBlank() }) {
            "Every message must have an ID and belong to the specified account"
        }
        mailDao.upsert(mails)
    }
    override suspend fun setRead(userId: String, id: String, isRead: Boolean) =
        mailDao.setRead(userId, id, isRead)
    override suspend fun setStarred(userId: String, id: String, isStarred: Boolean) =
        mailDao.setStarred(userId, id, isStarred)
    override suspend fun removeMail(userId: String, id: String) = mailDao.delete(userId, id)
    override suspend fun clearMail(userId: String) = mailDao.deleteForUser(userId)
}
