package fi.sulku.sulkumail

import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.auth.AccessTokens
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.local.inMemoryDatabase
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailFilter
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.remote.gmail.GmailApi
import fi.sulku.sulkumail.data.remote.graph.GraphApi
import fi.sulku.sulkumail.data.repositories.CustomFolderRepository
import fi.sulku.sulkumail.data.repositories.MailSyncRepository
import fi.sulku.sulkumail.data.repositories.RoomMailRepository
import fi.sulku.sulkumail.data.repositories.RoomUserRepository
import fi.sulku.sulkumail.navigation.Route
import io.ktor.client.HttpClient
import kotlin.test.assertFalse
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MailsViewModelTest {
    private object Offline : AccessTokens {
        override suspend fun get(user: User, toSend: Boolean): String = error("Offline")
        override suspend fun forget(user: User) = Unit
        override suspend fun forgetAll() = Unit
    }

    private val directory = createTempDirectory("sulkumail-test-").toFile()
    private val http = HttpClient()
    private val database = inMemoryDatabase()
    private val users = RoomUserRepository(database.userDao())
    private val mails = RoomMailRepository(database.mailDao())
    private val alice = User(UserId("GOOGLE:alice"), MailProvider.GOOGLE, "alice@example.com", "Alice")

    @AfterTest
    fun tearDown() {
        database.close()
        http.close()
        directory.deleteRecursively()
    }

    private fun viewModel() = MailsViewModel(
        Route.MailsRoute(alice.id, Folder.INBOX), mails, users,
        CustomFolderRepository(KSafe(fileName = "mailsviewmodeltest", baseDir = directory)),
        MailSyncRepository(mails, GmailApi(http), GraphApi(http), Offline),
    )

    @Test
    fun aFailedMoveToTrashIsTold() = runBlocking {
        withTimeout(20_000) {
            users.createUser(alice)
            mails.saveMails(alice.id, listOf(Mail(alice.id, MailId("m"), "", emptyList(), "", receivedAtEpochMillis = 0)))
            val viewModel = viewModel()
            val mail = viewModel.mails.first { it.mails.isNotEmpty() }.mails.single()

            assertFalse(viewModel.moveToTrash(listOf(mail)).await())
            assertEquals("Offline", viewModel.changeError.value)
            assertEquals(listOf(mail), viewModel.mails.value.mails)
        }
    }

    @Test
    fun theFiltersFindMailFurtherDownTheList() = runBlocking {
        withTimeout(20_000) {
            users.createUser(alice)
            // Every fourth is unread, so 250 of them, and every tenth starred. Every twentieth is both.
            mails.saveMails(alice.id, List(1000) {
                Mail(alice.id, MailId("m$it"), "", emptyList(), "", receivedAtEpochMillis = it.toLong(), isRead = it % 4 != 0, isStarred = it % 10 == 0)
            })
            val viewModel = viewModel()
            assertEquals(200, viewModel.mails.first { it.mails.isNotEmpty() }.mails.size)

            viewModel.setFilter(MailFilter(unreadOnly = true))
            val unread = viewModel.mails.first { it.filter.unreadOnly }.mails
            assertEquals(200, unread.size)
            assertTrue(unread.none { it.isRead })
            viewModel.loadMore()
            assertEquals(250, viewModel.mails.first { it.mails.size > 200 }.mails.size)

            mails.setRead(alice.id, listOf(unread.first().id), true)
            assertEquals(249, viewModel.mails.first { it.mails.size < 250 }.mails.size)

            viewModel.setFilter(MailFilter(starredOnly = true))
            val starred = viewModel.mails.first { it.filter == MailFilter(starredOnly = true) }.mails
            assertEquals(100, starred.size)
            assertTrue(starred.all { it.isStarred })
            mails.setStarred(alice.id, listOf(starred.first().id), false)
            assertEquals(99, viewModel.mails.first { it.mails.size < 100 }.mails.size)

            val both = MailFilter(unreadOnly = true, starredOnly = true)
            viewModel.setFilter(both)
            assertEquals(50, viewModel.mails.first { it.filter == both }.mails.size)

            viewModel.setFilter(MailFilter())
            assertEquals(200, viewModel.mails.first { it.filter == MailFilter() }.mails.size)
        }
    }
}
