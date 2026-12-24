package fi.sulku.sulkumail

import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.local.DatabaseKey
import fi.sulku.sulkumail.data.local.DesktopEncryptedDriver
import fi.sulku.sulkumail.data.local.fileDatabase
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.repositories.RoomMailRepository
import fi.sulku.sulkumail.data.repositories.RoomUserRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class StartViewModelTest {
    private val directory = createTempDirectory("sulkumail-test-").toFile()
    private val alice = User(UserId("GOOGLE:alice"), MailProvider.GOOGLE, "alice@example.com", "Alice")

    @AfterTest
    fun tearDown() {
        directory.deleteRecursively()
    }

    @Test
    fun anUnreadableKeyIsShownUntilItWorksOrTheUserStartsOver() = runBlocking {
        withTimeout(20_000) {
            val key = DatabaseKey(KSafe(fileName = "startviewmodeltest", baseDir = directory))
            val path = File(directory, "mail.db").path
            var failure: String? = null
            fun database() = fileDatabase(path, DesktopEncryptedDriver { failure?.let(::error) ?: key.getOrCreate() })

            val first = database()
            RoomUserRepository(first.userDao()).createUser(alice)
            RoomMailRepository(first.mailDao()).saveMails(alice.id, listOf(Folder.INBOX, Folder.FOUND, Folder.FOUND_SPAM).map {
                Mail(alice.id, MailId("m"), "", emptyList(), "", receivedAtEpochMillis = 0, folder = it)
            })
            first.close()
            assertContentEquals(key.getOrCreate(), key.getOrCreate())

            failure = "No key"
            val second = database()
            val users = RoomUserRepository(second.userDao())
            val mails = RoomMailRepository(second.mailDao())
            val viewModel = StartViewModel(users, mails, key)
            assertEquals(StartState.Failed("No key"), viewModel.state.first { it != StartState.Opening })

            failure = null
            viewModel.open()
            assertEquals(StartState.Open, viewModel.state.first { it != StartState.Opening })
            assertEquals(1, users.observeUsers().first().size)
            assertEquals(listOf(Folder.INBOX), Folder.entries.filter { second.mailDao().observeMail(alice.id, MailId("m"), it).first() != null })
            second.close()

            failure = "No key"
            val third = database()
            val startingOver = StartViewModel(RoomUserRepository(third.userDao()), RoomMailRepository(third.mailDao()), key)
            startingOver.state.first { it is StartState.Failed }
            failure = null
            startingOver.startOver()
            assertEquals(StartState.Open, startingOver.state.first { it != StartState.Opening })
            assertEquals(emptyList(), RoomUserRepository(third.userDao()).observeUsers().first())
            third.close()
        }
    }
}
