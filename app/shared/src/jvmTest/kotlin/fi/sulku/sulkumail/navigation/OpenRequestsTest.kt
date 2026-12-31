package fi.sulku.sulkumail.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.local.inMemoryDatabase
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.repositories.RoomMailRepository
import fi.sulku.sulkumail.data.repositories.RoomUserRepository
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class OpenRequestsTest {
    private val database = inMemoryDatabase()
    private val users = RoomUserRepository(database.userDao())
    private val mails = RoomMailRepository(database.mailDao())
    private val requests = OpenRequests(users, mails)
    private val opened = Channel<List<Route>>(Channel.UNLIMITED)

    private val alice = UserId("GOOGLE:alice")
    private val bob = UserId("OUTLOOK:bob")
    private val aliceInbox = Route.MailsRoute(alice, Folder.INBOX)
    private val bobInbox = Route.MailsRoute(bob, Folder.INBOX)
    private val bobMail = Route.MailRoute(bob, MailId("m"), Folder.INBOX)

    private fun mail(userId: UserId, id: String, receivedAt: Long = 0) = Mail(userId, MailId(id), "", emptyList(), "", receivedAt)

    @BeforeTest
    fun setUp() = runBlocking {
        users.createUser(User(alice, MailProvider.GOOGLE, "alice@example.com", "Alice"))
        users.createUser(User(bob, MailProvider.OUTLOOK, "bob@example.com", "Bob"))
        mails.saveMails(bob, listOf(mail(bob, "m")))
    }

    @AfterTest
    fun tearDown() = database.close()

    @Test
    fun aRequestWaitsForTheScreensAndIsHandledOnce() = runBlocking {
        requests.open(OpenRequest(bob, MailId("m")))
        val first = launch { requests.handle { opened.trySend(it) } }
        assertEquals(listOf(bobInbox, bobMail), withTimeout(5.seconds) { opened.receive() })
        first.cancelAndJoin()

        val second = launch { requests.handle { opened.trySend(it) } }
        assertNull(withTimeoutOrNull(300.milliseconds) { opened.receive() })
        requests.open(OpenRequest(bob, MailId("m")))
        assertEquals(listOf(bobInbox, bobMail), withTimeout(5.seconds) { opened.receive() })
        second.cancelAndJoin()
    }

    @Test
    fun whatIsGoneOpensAnInbox() = runBlocking {
        val job = launch { requests.handle { opened.trySend(it) } }
        suspend fun openedBy(userId: UserId, id: String?): List<Route> {
            requests.open(OpenRequest(userId, id?.let(::MailId)))
            return withTimeout(5.seconds) { opened.receive() }
        }
        assertEquals(listOf(bobInbox), openedBy(bob, null))
        assertEquals(listOf(bobInbox), openedBy(bob, "deleted"))
        assertEquals(listOf(aliceInbox), openedBy(alice, "m"))
        users.removeUser(bob)
        assertEquals(listOf(aliceInbox), openedBy(bob, "m"))
        users.removeUser(alice)
        assertEquals(emptyList(), openedBy(bob, "m"))
        job.cancelAndJoin()
    }

    @Test
    fun severalMailsOpenTheInboxOfTheNewest() {
        assertEquals(OpenRequest(bob, MailId("m")), openRequestOf(listOf(mail(bob, "m"))))
        assertEquals(OpenRequest(bob, null), openRequestOf(listOf(mail(alice, "a", 1), mail(bob, "m", 2))))
    }

    @Test
    fun goingBackFromTheMailLeadsToItsInbox() {
        val backStack = NavBackStack<NavKey>(Route.Settings, bobInbox, Route.MailRoute(alice, MailId("a"), Folder.INBOX), Route.MailEditor)
        repeat(2) { backStack.open(listOf(bobInbox, bobMail)) }
        assertEquals(listOf(Route.Settings, Route.MailEditor, bobInbox, bobMail), backStack.toList())

        backStack.open(listOf(bobInbox))
        assertEquals(listOf(Route.Settings, Route.MailEditor, bobInbox), backStack.toList())
        backStack.open(emptyList())
        assertEquals(bobInbox, backStack.last())
    }
}
