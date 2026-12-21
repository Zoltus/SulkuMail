package fi.sulku.sulkumail

import androidx.room.Room
import fi.sulku.sulkumail.auth.AccessTokens
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.local.SulkuMailDatabase
import fi.sulku.sulkumail.data.local.createDatabase
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.repositories.RoomUserRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AccountsViewModelTest {
    private val database = createDatabase(Room.inMemoryDatabaseBuilder<SulkuMailDatabase>())
    private val users = RoomUserRepository(database.userDao())
    private val alice = User(UserId("GOOGLE:alice"), MailProvider.GOOGLE, "alice@example.com", "Alice")

    private class FakeTokens : AccessTokens {
        var failure: Exception? = null
        val forgotAll = CompletableDeferred<Unit>()
        override suspend fun get(user: User) = "token"
        override suspend fun forget(user: User) { failure?.let { throw it } }
        override suspend fun forgetAll() { forgotAll.complete(Unit) }
    }

    private val tokens = FakeTokens()

    @AfterTest
    fun tearDown() = database.close()

    @Test
    fun anAccountStaysUntilItsTokensAreForgotten() = runBlocking {
        withTimeout(10_000) {
            users.createUser(alice)
            val viewModel = AccountsViewModel(users, tokens)

            tokens.failure = IllegalStateException("No secure storage")
            viewModel.removeUser(alice)
            assertEquals("No secure storage", viewModel.removeError.first { it != null })
            assertEquals(1, users.observeUsers().first().size)

            tokens.failure = null
            viewModel.removeUser(alice)
            users.observeUsers().first { it.isEmpty() }
            assertEquals(false, tokens.forgotAll.isCompleted) // Only when the app starts without accounts.
        }
    }

    @Test
    fun startingWithoutAccountsForgetsLeftoverTokens() = runBlocking {
        withTimeout(10_000) {
            AccountsViewModel(users, tokens)
            tokens.forgotAll.await()
        }
    }
}
