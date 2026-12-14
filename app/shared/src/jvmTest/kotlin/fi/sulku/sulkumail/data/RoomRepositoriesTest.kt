package fi.sulku.sulkumail.data

import androidx.room.Room
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.local.SulkuMailDatabase
import fi.sulku.sulkumail.data.local.createDatabase
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.SyncWindow
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.repositories.RoomMailRepository
import fi.sulku.sulkumail.data.repositories.RoomUserRepository
import fi.sulku.sulkumail.data.repositories.MailRepository
import fi.sulku.sulkumail.data.repositories.UserRepository
import fi.sulku.sulkumail.di.SulkuMailApp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.koin.dsl.module
import org.koin.plugin.module.dsl.koinApplication
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoomRepositoriesTest {
    private lateinit var database: SulkuMailDatabase
    private lateinit var users: RoomUserRepository
    private lateinit var mails: RoomMailRepository

    private val alice = User(UserId("GOOGLE:alice"), MailProvider.GOOGLE, "alice@example.com", "Alice")
    private val bob = User(UserId("GOOGLE:bob"), MailProvider.GOOGLE, "bob@example.com", "Bob")

    @BeforeTest
    fun setUp() {
        database = createDatabase(Room.inMemoryDatabaseBuilder<SulkuMailDatabase>())
        users = RoomUserRepository(database.userDao())
        mails = RoomMailRepository(database.mailDao())
    }

    @AfterTest
    fun tearDown() {
        if (::database.isInitialized) database.close()
    }

    @Test
    fun koinRepositoriesUseTheSameDatabase() = runBlocking {
        val application = koinApplication<SulkuMailApp> {
            modules(module { single { database } })
        }
        try {
            val userRepository = application.koin.get<UserRepository>()
            val mailRepository = application.koin.get<MailRepository>()
            userRepository.createUser(alice)
            mailRepository.saveMails(alice.id, listOf(message(alice.id)))
            assertEquals(alice, users.getUser(alice.id).unstamped())
            assertEquals(message(alice.id), mails.getMail(alice.id, MailId("message-1")))
        } finally {
            application.close()
        }
    }

    @Test
    fun signingInAgainUpdatesProfileAndPreservesMailAndSettings() = runBlocking {
        users.createUser(alice)
        val addedAt = users.getUser(alice.id)!!.addedAtEpochMillis
        assertTrue(addedAt > 0)
        users.setSyncWindow(alice.id, SyncWindow.YEAR)
        val mail = message(alice.id)
        mails.saveMails(alice.id, listOf(mail))

        users.createUser(alice.copy(name = "Updated Alice"))

        val updated = users.getUser(alice.id)!!
        assertEquals("Updated Alice", updated.name)
        assertEquals(SyncWindow.YEAR, updated.syncWindow)
        assertEquals(addedAt, updated.addedAtEpochMillis)
        assertEquals(1, users.observeUsers().first().size)
        assertEquals(mail, mails.getMail(alice.id, mail.id))
    }

    /** [RoomUserRepository.createUser] stamps when the account was added; compare without it. */
    private fun User?.unstamped() = this?.copy(addedAtEpochMillis = 0)

    @Test
    fun mailOperationsAreIsolatedByAccountEvenWhenMessageIdsMatch() = runBlocking {
        users.createUser(alice)
        users.createUser(bob)
        mails.saveMails(alice.id, listOf(message(alice.id)))
        mails.saveMails(bob.id, listOf(message(bob.id)))

        mails.setRead(alice.id, MailId("message-1"), true)
        mails.setStarred(alice.id, MailId("message-1"), true)
        assertTrue(mails.getMail(alice.id, MailId("message-1"))!!.isRead)
        assertTrue(mails.getMail(alice.id, MailId("message-1"))!!.isStarred)
        assertFalse(mails.getMail(bob.id, MailId("message-1"))!!.isRead)
        assertFalse(mails.getMail(bob.id, MailId("message-1"))!!.isStarred)

        mails.removeMail(alice.id, MailId("message-1"))
        assertNull(mails.getMail(alice.id, MailId("message-1")))
        assertEquals(message(bob.id), mails.getMail(bob.id, MailId("message-1")))
        mails.saveMails(alice.id, listOf(message(alice.id)))
        mails.clearMail(alice.id)
        assertTrue(mails.observeMails(alice.id).first().isEmpty())
        assertEquals(1, mails.observeMails(bob.id).first().size)
    }

    @Test
    fun removingAnAccountCascadesOnlyToItsOwnMail() = runBlocking {
        users.createUser(alice)
        users.createUser(bob)
        mails.saveMails(alice.id, listOf(message(alice.id)))
        mails.saveMails(bob.id, listOf(message(bob.id)))

        users.removeUser(alice.id)

        assertNull(users.getUser(alice.id))
        assertTrue(mails.observeMails(alice.id).first().isEmpty())
        assertEquals(bob, users.getUser(bob.id).unstamped())
        assertEquals(1, mails.observeMails(bob.id).first().size)
    }

    @Test
    fun mailRoundTripsListsAndUpdatesWithoutDuplicatesInNewestFirstOrder() = runBlocking {
        users.createUser(alice)
        val older = message(alice.id).copy(
            recipients = listOf("\"Doe, Jane\" <jane@example.com>", "other@example.com"),
            cc = listOf("copy@example.com"),
            bcc = listOf("hidden@example.com"),
            labels = listOf("INBOX", "Label with \"quotes\" and , commas"),
        )
        val newer = message(alice.id).copy(id = MailId("message-2"), receivedAtEpochMillis = 200)
        mails.saveMails(alice.id, listOf(newer, older))
        assertEquals(listOf(newer, older), mails.observeMails(alice.id).first())

        val updated = older.copy(subject = "Updated", labels = emptyList())
        mails.saveMails(alice.id, listOf(updated))
        assertEquals(listOf(newer, updated), mails.observeMails(alice.id).first())
    }

    @Test
    fun observersReceiveDatabaseChanges() = runBlocking {
        withTimeout(5_000) {
            val accounts = async(start = CoroutineStart.UNDISPATCHED) {
                users.observeUsers().first { it.isNotEmpty() }
            }
            users.createUser(alice)
            assertEquals(listOf(alice), accounts.await().map { it.unstamped() })

            val messages = async(start = CoroutineStart.UNDISPATCHED) {
                mails.observeMails(alice.id).first { it.any(Mail::isRead) }
            }
            mails.saveMails(alice.id, listOf(message(alice.id)))
            mails.setRead(alice.id, MailId("message-1"), true)
            assertTrue(messages.await().single().isRead)
        }
    }

    @Test
    fun rejectsOrphanMailAndMixedAccountBatches() = runBlocking {
        assertFails { mails.saveMails(alice.id, listOf(message(alice.id))) }
        assertTrue(mails.observeMails(alice.id).first().isEmpty())

        users.createUser(alice)
        users.createUser(bob)
        assertFailsWith<IllegalArgumentException> {
            mails.saveMails(alice.id, listOf(message(alice.id), message(bob.id)))
        }
        assertTrue(mails.observeMails(alice.id).first().isEmpty())
        assertTrue(mails.observeMails(bob.id).first().isEmpty())
    }

    @Test
    fun dataSurvivesClosingAndReopeningDatabase() = runBlocking {
        val directory = Files.createTempDirectory("sulkumail-test-")
        val path = directory.resolve("mail.db")
        try {
            val first = createDatabase(Room.databaseBuilder<SulkuMailDatabase>(name = path.toString()))
            try {
                RoomUserRepository(first.userDao()).createUser(alice)
                RoomMailRepository(first.mailDao()).saveMails(alice.id, listOf(message(alice.id)))
            } finally {
                first.close()
            }

            val reopened = createDatabase(Room.databaseBuilder<SulkuMailDatabase>(name = path.toString()))
            try {
                assertEquals(alice, RoomUserRepository(reopened.userDao()).getUser(alice.id).unstamped())
                assertEquals(message(alice.id), RoomMailRepository(reopened.mailDao()).getMail(alice.id, MailId("message-1")))
            } finally {
                reopened.close()
            }
        } finally {
            Files.list(directory).use { files -> files.forEach { Files.deleteIfExists(it) } }
            Files.deleteIfExists(directory)
        }
    }

    private fun message(userId: UserId) = Mail(
        userId = userId,
        id = MailId("message-1"),
        sender = "sender@example.com",
        recipients = listOf("recipient@example.com"),
        subject = "Hello",
        body = "Message body",
        receivedAtEpochMillis = 100,
    )
}
