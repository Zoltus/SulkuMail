package fi.sulku.sulkumail.data.repositories

import fi.sulku.sulkumail.data.local.MailDao
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailContent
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

    /** The cached mail, or null once it's removed. */
    fun observeMail(userId: UserId, id: MailId): Flow<Mail?>

    /** Stores a downloaded body; the mail opens offline after this. */
    suspend fun saveContent(userId: UserId, id: MailId, content: MailContent)

    suspend fun saveSummary(userId: UserId, id: MailId, summary: String)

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

    override fun observeMail(userId: UserId, id: MailId): Flow<Mail?> = mailDao.observeMail(userId, id)

    override suspend fun saveContent(userId: UserId, id: MailId, content: MailContent) =
        mailDao.setContent(userId, id, content.text, content.html, content.attachments)

    override suspend fun saveMails(userId: UserId, mails: List<Mail>) {
        require(userId.value.isNotBlank()) { "User ID must not be blank" }
        require(mails.all { it.userId == userId && it.id.value.isNotBlank() }) {
            "Every message must have an ID and belong to the specified account"
        }
        if (mails.isNotEmpty()) mailDao.upsert(mails)
    }
    override suspend fun saveSummary(userId: UserId, id: MailId, summary: String) =
        mailDao.setSummary(userId, id, summary)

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
