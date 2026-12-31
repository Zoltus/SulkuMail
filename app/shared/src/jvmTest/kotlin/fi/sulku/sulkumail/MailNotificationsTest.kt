package fi.sulku.sulkumail

import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.local.inMemoryDatabase
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.repositories.RoomMailRepository
import fi.sulku.sulkumail.data.repositories.RoomUserRepository
import fi.sulku.sulkumail.navigation.OpenRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

/** The notifications on phones, without the phone. */
class MailNotificationsTest {
    private class FakeDrawer : NotificationDrawer {
        val texts = MutableStateFlow(emptyMap<MailNotification, NewMailText>())
        var sounds = 0

        override suspend fun showing() = texts.value.keys.toList()

        override suspend fun show(new: Map<MailNotification, NewMailText>, withSound: Boolean) {
            texts.value += new
            if (withSound) sounds++
        }

        override suspend fun keepOnly(left: List<MailNotification>) {
            texts.value = texts.value.filterKeys { it in left }
        }
    }

    private val database = inMemoryDatabase()
    private val users = RoomUserRepository(database.userDao())
    private val mails = RoomMailRepository(database.mailDao())
    private val drawer = FakeDrawer()
    private val notifications = MailNotifications(mails, drawer)
    private val alice = UserId("GOOGLE:alice")
    private val bob = UserId("OUTLOOK:bob")

    @BeforeTest
    fun setUp() = runBlocking {
        users.createUser(User(alice, MailProvider.GOOGLE, "alice@example.com", "Alice"))
        users.createUser(User(bob, MailProvider.OUTLOOK, "bob@example.com", "Bob"))
    }

    @AfterTest
    fun tearDown() = database.close()

    /** Later ones in [ids] are newer. */
    private suspend fun arrive(userId: UserId, vararg ids: String) {
        val arrived = ids.mapIndexed { index, id ->
            Mail(userId, MailId(id), "Eve <eve@example.com>", emptyList(), "Subject of $id", receivedAtEpochMillis = index.toLong())
        }
        mails.saveMails(userId, arrived)
        notifications.tellAbout(arrived)
    }

    /** What's shown, oldest first. */
    private fun shown() = drawer.texts.value.map { (about, text) -> "${about.userId.value.substringAfter(":")}: ${text.title}, ${text.message}" }

    @Test
    fun onlyMailThatIsStillUnreadInTheInboxKeepsItsNotification() = runBlocking {
        arrive(alice, "same id", "read", "deleted", "archived", "unread")
        arrive(bob, "same id")
        mails.setRead(alice, listOf(MailId("same id")), true)
        mails.setRead(alice, listOf(MailId("read")), true)
        mails.removeMails(alice, listOf(MailId("deleted")))
        mails.saveMails(alice, listOf(Mail(alice, MailId("archived"), "", emptyList(), "", receivedAtEpochMillis = 0, folder = Folder.TRASH)))
        mails.removeMails(alice, Folder.INBOX, listOf(MailId("archived")))

        notifications.clearOld()
        assertEquals(listOf("alice: Eve, Subject of unread", "bob: Eve, Subject of same id"), shown())
    }

    @Test
    fun manyMailsAtOnceAreToldAboutTogetherExceptTheNewest() = runBlocking {
        val ids = List(30) { "m$it" }
        arrive(alice, *ids.toTypedArray())
        assertEquals(listOf("alice: 26 more mails, Eve") + ids.takeLast(4).map { "alice: Eve, Subject of $it" }, shown())

        ids.drop(1).forEach { mails.setRead(alice, listOf(MailId(it)), true) }
        notifications.clearOld()
        assertEquals(listOf("alice: 26 more mails, Eve"), shown())
        mails.setRead(alice, listOf(MailId("m0")), true)
        notifications.clearOld()
        assertEquals(emptyList(), shown())
    }

    @Test
    fun theOldestGiveRoomToNewOnes() = runBlocking {
        List(25) { "m$it" }.forEach { arrive(alice, it) }
        assertEquals(List(20) { "alice: Eve, Subject of m${it + 5}" }, shown())
    }

    @Test
    fun mailToSeveralAccountsMakesOneSound() = runBlocking {
        arrive(alice, "a")
        arrive(bob, "b")
        assertEquals(1, drawer.sounds)
        assertEquals(2, shown().size)
    }

    @Test
    fun notificationsGoAwayAsTheMailChanges() = runBlocking {
        withTimeout(20.seconds) {
            val job = launch { notifications.keepClear() }
            arrive(alice, "a")
            arrive(bob, "b1", "b2")
            mails.setRead(alice, listOf(MailId("a")), true)
            drawer.texts.first { it.size == 2 }
            users.removeUser(bob)
            drawer.texts.first { it.isEmpty() }
            job.cancel()
        }
    }

    @Test
    fun aClickOpensTheMailOrTheInboxOfSeveral() {
        val user = UserId("u")
        assertEquals(OpenRequest(user, MailId("m")), MailNotification(user, listOf(MailId("m"))).opens)
        assertEquals(OpenRequest(user, null), MailNotification(user, listOf(MailId("m"), MailId("n"))).opens)
    }
}
