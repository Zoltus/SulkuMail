package fi.sulku.sulkumail.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import fi.sulku.sulkumail.data.model.SyncWindow
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query("SELECT * FROM users ORDER BY email COLLATE NOCASE, id")
    fun observeUsers(): Flow<List<User>>

    @Query("SELECT * FROM users WHERE id = :id")
    suspend fun getUser(id: UserId): User?

    // Upsert preserves existing mail rows when an account signs in again.
    @Upsert
    suspend fun upsert(user: User)

    @Query("UPDATE users SET syncWindow = :window WHERE id = :id")
    suspend fun setSyncWindow(id: UserId, window: SyncWindow)

    @Query("DELETE FROM users WHERE id = :id")
    suspend fun delete(id: UserId)
}
