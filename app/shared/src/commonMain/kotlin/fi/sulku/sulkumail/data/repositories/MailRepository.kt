package fi.sulku.sulkumail.data.repositories

import fi.sulku.sulkumail.data.local.MailDao
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.UserId
import kotlinx.coroutines.flow.Flow
import org.koin.core.annotation.Single

/** Local mail cache. These operations do not send mail or update a remote provider. */
interface MailRepository {

    fun observeMails(userId: UserId): Flow<List<Mail>>

    /** [folder]'s cached mail, newest first. */
    fun observeMails(userId: UserId, folder: Folder): Flow<List<Mail>>

    suspend fun cachedIds(userId: UserId, folder: Folder): Set<MailId>

    suspend fun getMail(userId: UserId, id: MailId): Mail?

    /** Atomically inserts or updates a batch for an existing account. */
    suspend fun saveMails(userId: UserId, mails: List<Mail>)

    suspend fun setRead(userId: UserId, id: MailId, isRead: Boolean)

    suspend fun setStarred(userId: UserId, id: MailId, isStarred: Boolean)

    suspend fun removeMail(userId: UserId, id: MailId)

    suspend fun removeMails(userId: UserId, ids: Collection<MailId>)

    suspend fun clearMail(userId: UserId)
}

@Single // todo
class RoomMailRepository(private val mailDao: MailDao) : MailRepository {

    override fun observeMails(userId: UserId): Flow<List<Mail>> = mailDao.observeMails(userId)

    override fun observeMails(userId: UserId, folder: Folder): Flow<List<Mail>> = mailDao.observeFolder(userId, folder)

    override suspend fun cachedIds(userId: UserId, folder: Folder): Set<MailId> = mailDao.getIds(userId, folder).toSet()

    override suspend fun getMail(userId: UserId, id: MailId): Mail? = mailDao.getMail(userId, id)

    override suspend fun saveMails(userId: UserId, mails: List<Mail>) {
        require(userId.value.isNotBlank()) { "User ID must not be blank" }
        require(mails.all { it.userId == userId && it.id.value.isNotBlank() }) {
            "Every message must have an ID and belong to the specified account"
        }
        if (mails.isNotEmpty()) mailDao.upsert(mails)
    }
    override suspend fun setRead(userId: UserId, id: MailId, isRead: Boolean) =
        mailDao.setRead(userId, id, isRead)

    override suspend fun setStarred(userId: UserId, id: MailId, isStarred: Boolean) =
        mailDao.setStarred(userId, id, isStarred)

    override suspend fun removeMail(userId: UserId, id: MailId) = mailDao.delete(userId, id)

    override suspend fun removeMails(userId: UserId, ids: Collection<MailId>) {
        if (ids.isNotEmpty()) mailDao.deleteAll(userId, ids.toList())
    }

    override suspend fun clearMail(userId: UserId) = mailDao.deleteForUser(userId)
}
