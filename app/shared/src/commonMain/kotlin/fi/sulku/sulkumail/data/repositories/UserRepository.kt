package fi.sulku.sulkumail.data.repositories

import fi.sulku.sulkumail.data.local.UserDao
import fi.sulku.sulkumail.data.model.SyncWindow
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import kotlinx.coroutines.flow.Flow
import org.koin.core.annotation.Single
import kotlin.time.Clock

/** Local account profiles. OAuth credentials belong in platform secure storage. */
interface UserRepository {
    fun observeUsers(): Flow<List<User>>
    suspend fun getUser(id: UserId): User?

    /** Creates or updates the profile without deleting its cached mail. */
    suspend fun createUser(user: User)

    suspend fun setSyncWindow(id: UserId, window: SyncWindow)
    /** Removes the local account and all of its cached mail. */
    suspend fun removeUser(id: UserId)
}

@Single // todo
class RoomUserRepository(private val userDao: UserDao) : UserRepository {
    override fun observeUsers(): Flow<List<User>> = userDao.observeUsers()
    override suspend fun getUser(id: UserId): User? = userDao.getUser(id)
    override suspend fun createUser(user: User) {
        require(user.id.value.isNotBlank()) { "User ID must not be blank" }
        require(user.email.isNotBlank()) { "Email must not be blank" }
        val existing = userDao.getUser(user.id)
        userDao.upsert(
            if (existing != null) user.copy(syncWindow = existing.syncWindow, addedAtEpochMillis = existing.addedAtEpochMillis)
            else user.copy(addedAtEpochMillis = Clock.System.now().toEpochMilliseconds())
        )
    }
    override suspend fun setSyncWindow(id: UserId, window: SyncWindow) = userDao.setSyncWindow(id, window)
    override suspend fun removeUser(id: UserId) = userDao.delete(id)
}
