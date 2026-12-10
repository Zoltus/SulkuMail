package fi.sulku.hytale.sulkumail.data.repositories

import fi.sulku.hytale.sulkumail.data.local.UserDao
import fi.sulku.hytale.sulkumail.data.model.User
import kotlinx.coroutines.flow.Flow
import org.koin.core.annotation.Single

/** Local account profiles. OAuth credentials belong in platform secure storage. */
interface UserRepository {
    fun observeUsers(): Flow<List<User>>
    suspend fun getUser(id: String): User?
    /** Creates or updates the profile without deleting its cached mail. */
    suspend fun createUser(user: User)
    /** Removes the local account and all of its cached mail. */
    suspend fun removeUser(id: String)
}

@Single // todo
class RoomUserRepository(private val userDao: UserDao) : UserRepository {
    override fun observeUsers(): Flow<List<User>> = userDao.observeUsers()
    override suspend fun getUser(id: String): User? = userDao.getUser(id)
    override suspend fun createUser(user: User) {
        require(user.id.isNotBlank()) { "User ID must not be blank" }
        require(user.provider.isNotBlank()) { "Mail provider must not be blank" }
        require(user.email.isNotBlank()) { "Email must not be blank" }
        userDao.upsert(user)
    }
    override suspend fun removeUser(id: String) = userDao.delete(id)
}
