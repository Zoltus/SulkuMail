package fi.sulku.hytale.sulkumail.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import fi.sulku.hytale.sulkumail.data.model.User
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query("SELECT * FROM users ORDER BY email COLLATE NOCASE, id")
    fun observeUsers(): Flow<List<User>>

    @Query("SELECT * FROM users WHERE id = :id")
    suspend fun getUser(id: String): User?

    // Upsert preserves existing mail rows when an account signs in again.
    @Upsert
    suspend fun upsert(user: User)

    @Query("DELETE FROM users WHERE id = :id")
    suspend fun delete(id: String)
}
