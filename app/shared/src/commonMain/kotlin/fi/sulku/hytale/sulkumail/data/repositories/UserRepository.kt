package fi.sulku.hytale.sulkumail.data.repositories

import fi.sulku.hytale.sulkumail.data.local.UserDao
import fi.sulku.hytale.sulkumail.data.model.User
import fi.sulku.hytale.sulkumail.data.model.UserId
import kotlinx.coroutines.flow.Flow
import org.koin.core.annotation.Single

/** Local account profiles. OAuth credentials belong in platform secure storage. */
interface UserRepository {
    fun observeUsers(): Flow<List<User>>
    suspend fun getUser(id: UserId): User?
    /** Creates or updates the profile without deleting its cached mail. */
    suspend fun createUser(user: User)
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
        userDao.upsert(user)
    }
    override suspend fun removeUser(id: UserId) = userDao.delete(id)
}
