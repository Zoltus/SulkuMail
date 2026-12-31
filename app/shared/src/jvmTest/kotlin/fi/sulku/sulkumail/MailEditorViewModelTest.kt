package fi.sulku.sulkumail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import fi.sulku.sulkumail.auth.AccessTokens
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.FakeMailServer
import fi.sulku.sulkumail.data.FakeRequest
import fi.sulku.sulkumail.data.local.inMemoryDatabase
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.SyncPoint
import fi.sulku.sulkumail.data.model.SyncWindow
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.remote.gmail.GmailApi
import fi.sulku.sulkumail.data.remote.graph.GraphApi
import fi.sulku.sulkumail.data.repositories.MailSyncRepository
import fi.sulku.sulkumail.data.repositories.RoomMailRepository
import fi.sulku.sulkumail.data.repositories.RoomUserRepository
import fi.sulku.sulkumail.data.remote.isNoConnection
import io.github.vinceglb.filekit.PlatformFile
import io.ktor.client.network.sockets.ConnectTimeoutException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.RandomAccessFile
import java.net.ConnectException
import java.net.URLDecoder
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import kotlin.io.encoding.Base64
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/** Writing and sending mail, down to the requests. */
class MailEditorViewModelTest {
    private val server = FakeMailServer()
    private val tokens = object : AccessTokens {
        override suspend fun get(user: User, toSend: Boolean) = if (toSend) "sending" else "reading"
        override suspend fun forget(user: User) = Unit
        override suspend fun forgetAll() = Unit
    }
    private val database = inMemoryDatabase()
    private val users = RoomUserRepository(database.userDao())
    private val mails = RoomMailRepository(database.mailDao())
    private val sync = MailSyncRepository(mails, GmailApi(server.http), GraphApi(server.http), tokens)
    private val alice = User(UserId("GOOGLE:alice"), MailProvider.GOOGLE, "alice@example.com", "Alice")
    private val bob = User(UserId("OUTLOOK:bob"), MailProvider.OUTLOOK, "bob@example.com", "Bob")
    private val savedState = SavedStateHandle()
    private val viewModel = MailEditorViewModel(sync, savedState)
    private val directory = createTempDirectory("sulkumail-test-").toFile()

    @BeforeTest
    fun setUp() = runBlocking {
        users.createUser(alice)
        users.createUser(bob)
    }

    @AfterTest
    fun tearDown() {
        server.close()
        database.close()
        directory.deleteRecursively()
    }

    private fun test(block: suspend () -> Unit) = runBlocking { withTimeout(20_000) { block() } }

    private fun write(to: String = "carol@example.com", subject: String = "Lunch?", body: String = "Pizza") =
        viewModel.edit { it.copy(to = to, subject = subject, body = body) }

    private suspend fun errorOf(from: User): String {
        viewModel.send(from)
        return (viewModel.sendState.first { it is SyncState.Error } as SyncState.Error).message
    }

    private fun sends() = server.requests.filter { it.path.lowercase().contains("send") }

    @Test
    fun gmailGetsTheWholeMail() = test {
        write(to = "carol@example.com, alice@example.com")
        server.respond = { 200 to """{"id":"m1"}""" }
        viewModel.send(alice)
        assertEquals(EditorEvent.CLOSE, viewModel.events.receive())
        assertTrue(viewModel.draft.isEmpty)
        assertEquals(SyncState.Idle, viewModel.sendState.value)

        val request = sends().single()
        assertEquals("POST /gmail/v1/users/me/messages/send Bearer sending", "${request.method} ${request.path} ${request.authorization}")
        val raw = Regex(""""raw":"([^"]*)"""").find(request.body)!!.groupValues[1]
        val message = Base64.UrlSafe.decode(raw).decodeToString()
        assertTrue("\r\nTo: carol@example.com,\r\n alice@example.com\r\nSubject: Lunch?\r\n" in message)
    }

    @Test
    fun outlookGetsEveryFieldEvenAnEmptyOne() = test {
        viewModel.edit { it.copy(cc = "Carol <carol@example.com>", bcc = "bob@example.com") }
        server.respond = { 202 to "" }
        viewModel.send(bob)
        assertEquals(EditorEvent.CLOSE, viewModel.events.receive())
        val request = sends().single()
        assertEquals("POST /v1.0/me/sendMail Bearer sending", "${request.method} ${request.path} ${request.authorization}")
        assertEquals(
            """{"message":{"subject":"","body":{"contentType":"text","content":""},"toRecipients":[],""" +
                """"ccRecipients":[{"emailAddress":{"address":"carol@example.com","name":"Carol"}}],""" +
                """"bccRecipients":[{"emailAddress":{"address":"bob@example.com"}}],"attachments":[]}}""",
            request.body,
        )
    }

    @Test
    fun nothingIsSentBeforeTheAddressesAreRight() = test {
        write(to = "carol@example.com, bob, <carl@>")
        assertEquals("Not a mail address: bob, <carl@>", errorOf(alice))
        write(to = " ")
        assertEquals("Add at least one recipient.", errorOf(alice))
        assertEquals(0, server.requests.size)
        assertEquals("Pizza", viewModel.draft.body)

        viewModel.discard()
        assertTrue(viewModel.draft.isEmpty)
        assertEquals(EditorEvent.CLOSE, viewModel.events.receive())
    }

    @Test
    fun aMailIsNeverSentTwice() = test {
        write()
        val answer = CountDownLatch(1)
        server.respond = { answer.await(); 200 to "{}" }
        val store = ViewModelStore().apply { put("editor", viewModel) }
        viewModel.send(alice)
        viewModel.send(alice) // A second click.
        viewModel.edit { it.copy(body = "Changed") }
        viewModel.discard()
        assertEquals("Pizza", viewModel.draft.body)
        while (sends().isEmpty()) delay(10.milliseconds)
        store.clear() // The app's screen is closed: it's still finished.
        val isSent = sync.sending!! // Desktop waits for this before it quits.
        answer.countDown()
        assertTrue(isSent.await())
        assertEquals(EditorEvent.CLOSE, viewModel.events.receive())
        assertNull(sync.sending)
        assertEquals(1, sends().size)
    }

    /** Ktor's Android engine throws this also when the whole mail was sent but the answer didn't come. */
    @Test
    fun aTimeoutDoesNotMeanThatNothingWasSent() {
        assertFalse(ConnectTimeoutException("Read timed out").isNoConnection())
        assertTrue(ConnectException("Connection refused").isNoConnection())
    }

    @Test
    fun aWrittenMailStaysWithItsAccount() {
        assertEquals(alice, viewModel.draft.sender(listOf(alice, bob)))
        viewModel.edit { it.copy(from = bob.id) }
        assertEquals(alice, viewModel.draft.sender(listOf(alice))) // Nothing is written yet.
        write()
        assertEquals(bob, viewModel.draft.sender(listOf(alice, bob)))
        assertNull(viewModel.draft.sender(listOf(alice)))
    }

    @Test
    fun theTextIsKeptWhenAndroidClosesTheApp() {
        fun reopened() = MailEditorViewModel(sync, SavedStateHandle.createHandle(savedState.savedStateProvider().saveState(), null))
        viewModel.edit { it.copy(from = bob.id) }
        write()
        assertEquals(viewModel.draft, reopened().draft)
        assertNull(reopened().fileError)

        write(body = "x".repeat(1_000_000)) // Android can't keep this much.
        assertTrue(reopened().draft.isEmpty)
    }

    @Test
    fun aFailureKeepsTheTextAndTellsIfTheMailMayHaveBeenSent() = test {
        write()
        val failures = mapOf(
            400 to "refused", 403 to "isn't allowed to send", 413 to "too big", 429 to "Too many requests",
            500 to "Check the Sent folder", 503 to "Check the Sent folder",
            FakeMailServer.BREAK to "Check the Sent folder",
        )
        for (user in listOf(alice, bob)) for ((status, message) in failures) {
            server.requests.clear()
            server.respond = { status to "{}" }
            val error = errorOf(user)
            assertTrue(message in error, "$status: $error")
            assertEquals(1, server.requests.size) // No automatic retry.
            assertEquals("Pizza", viewModel.draft.body)
            assertEquals(EditorEvent.SHOW, viewModel.events.receive())
        }

        server.stop()
        delay(300.milliseconds) // Until the app has noticed that its old connections were closed.
        assertTrue("wasn't sent" in errorOf(alice))
    }

    @Test
    fun sentMailIsFetchedAfterSendingIfItWasOpenedBefore() = test {
        server.respond = { if (it.path.endsWith("/history")) 200 to """{"historyId":"2"}""" else 200 to "{}" }
        write()
        viewModel.send(alice)
        viewModel.events.receive()
        delay(300.milliseconds)
        assertFalse(server.requests.any { it.path.endsWith("/history") })

        mails.saveSyncPoint(SyncPoint(alice.id, Folder.SENT, SyncWindow.ALL, cursor = "1"))
        write()
        viewModel.send(alice)
        while (mails.getSyncPoint(alice.id, Folder.SENT)?.cursor != "2") delay(10.milliseconds)
    }

    // Attachments

    private fun file(name: String, size: Int) = File(directory, name).apply { writeText(contentOf(size)) }

    private fun contentOf(size: Int) = String(CharArray(size) { 'a' + it * 31 % 26 })

    private suspend fun attach(vararg files: File) {
        viewModel.addFiles(files.map(::PlatformFile))
        while (viewModel.isAddingFiles) delay(5.milliseconds)
    }

    @Test
    fun gmailGetsTheFilesInTheMail() = test {
        val names = listOf("plan.txt", "Hyvää päivää 😀 ${"pitkä ".repeat(15)}.pdf", "100% \u2028Bcc; x=y.unknown", "mail.eml", "empty.bin")
        val sizes = listOf(100, 3_000_000, 57, 58, 0)
        write()
        attach(*names.zip(sizes) { name, size -> file(name, size) }.toTypedArray())
        assertNull(viewModel.fileError)
        assertEquals(sizes.map { it.toLong() }, viewModel.draft.files.map { it.size })
        server.respond = { 200 to "{}" }
        viewModel.send(alice)
        assertEquals(EditorEvent.CLOSE, viewModel.events.receive())

        val request = server.requests.single()
        assertEquals("POST /upload/gmail/v1/users/me/messages/send uploadType=media", "${request.method} ${request.path} ${request.query}")
        assertEquals("Bearer sending", request.authorization)
        assertEquals(request.body.length.toString(), request.contentLength)
        assertTrue(request.body.lineSequence().all { it.length <= 100 })
        val boundary = Regex("""boundary="(.*)"""").find(request.body)!!.groupValues[1]
        val parts = request.body.split("--$boundary")
        assertEquals("--\r\n", parts.last())
        assertEquals("Pizza", Base64.Mime.decode(parts[1].substringAfter("\r\n\r\n")).decodeToString())
        parts.subList(2, parts.size - 1).forEachIndexed { i, part ->
            val headers = part.substringBefore("\r\n\r\n")
            assertEquals(3, headers.trim().lines().count { !it.startsWith(" ") })
            assertEquals(names[i].replace("\u2028", " "), fileNameIn(headers))
            assertEquals(contentOf(sizes[i]), Base64.Mime.decode(part.substringAfter("\r\n\r\n")).decodeToString())
        }
        assertTrue("Content-Type: application/octet-stream" in parts[5]) // An attached mail isn't allowed to be base64.
    }

    private fun fileNameIn(headers: String): String {
        Regex("""filename="(.*)"""").find(headers)?.let { return it.groupValues[1] }
        val pieces = Regex("""filename\*(\d+\*)?=([^;\s]*)""").findAll(headers).joinToString("") { it.groupValues[2] }
        return URLDecoder.decode(pieces.removePrefix("UTF-8''"), "UTF-8")
    }

    @Test
    fun filesThatCantBeSentAreRefusedBeforeSending() = test {
        val big = File(directory, "big.bin").also { file -> RandomAccessFile(file, "rw").use { it.setLength(25L * 1024 * 1024) } }
        attach(file("a.txt", 1), big, directory, file("b.txt", 1))
        assertEquals(listOf("a.txt", "b.txt"), viewModel.draft.files.map { it.name })
        assertTrue("\"big.bin\" is too big" in viewModel.fileError!!)
        assertTrue("\"${directory.name}\" can't be read" in viewModel.fileError!!)

        viewModel.removeFile(viewModel.draft.files.first())
        viewModel.removeFile(viewModel.draft.files.first())
        assertNull(viewModel.fileError)
        attach(big)
        assertNull(viewModel.fileError)
        assertFalse(viewModel.draft.isEmpty)
    }

    @Test
    fun aFileThatChangedOrDisappearedStopsTheMail() = test {
        server.respond = { if (it.path.endsWith("/messages")) 201 to """{"id":"d1"}""" else 200 to """{"uploadUrl":"http://localhost/up"}""" }
        for (user in listOf(alice, bob)) for (size in listOf(200_000, 3_500_000)) {
            val file = file("report.txt", size)
            write()
            attach(file)
            file.appendText("x")
            assertTrue("\"report.txt\" has changed" in errorOf(user))
            file.writeText("x")
            assertTrue("\"report.txt\" has changed" in errorOf(user))
            file.delete()
            assertTrue("\"report.txt\" can't be read" in errorOf(user))
            assertEquals("Pizza", viewModel.draft.body)
            viewModel.discard()
        }
        assertFalse(server.requests.any { it.path.lowercase().endsWith("send") || it.path.lowercase().endsWith("sendmail") })
        assertEquals(3, server.requests.count { it.method == "DELETE" }) // Outlook's drafts with the big file.
    }

    @Test
    fun outlookGetsSmallFilesInsideTheMail() = test {
        write()
        attach(file("a.txt", 10), file("b.txt", 2_000_000))
        server.respond = { 202 to "" }
        viewModel.send(bob)
        assertEquals(EditorEvent.CLOSE, viewModel.events.receive())
        val request = server.requests.single()
        assertEquals("/v1.0/me/sendMail", request.path)
        val content = Base64.encode(contentOf(10).encodeToByteArray())
        assertTrue(""""attachments":[{"@odata.type":"#microsoft.graph.fileAttachment","name":"a.txt","contentType":"text/plain","contentBytes":"$content"},""" in request.body)
        assertTrue(request.body.length < 4_000_000)
    }

    /** Answers like Outlook when a mail is sent through a draft; [failing] requests get their own status. */
    private fun outlookDrafts(failing: Map<String, Int> = emptyMap()): (FakeRequest) -> Pair<Int, String> = { request ->
        val status = failing.entries.find { request.path.endsWith(it.key) }?.value
        when {
            status != null -> status to "{}"
            request.path.endsWith("/messages") -> 201 to """{"id":"d1="}"""
            request.path.endsWith("/createUploadSession") -> 201 to """{"uploadUrl":"https://outlook.office.com/Users('b%40x')/up?authtoken=a%2Bb%3D","nextExpectedRanges":["0-"]}"""
            request.path.endsWith("/up") -> 200 to """{"nextExpectedRanges":["1"]}"""
            else -> 202 to ""
        }
    }

    @Test
    fun outlookGetsBigFilesThroughADraft() = test {
        write()
        val size = 9_000_000
        attach(file("small.txt", 10), file("big.txt", size))
        server.respond = outlookDrafts()
        viewModel.send(bob)
        assertEquals(EditorEvent.CLOSE, viewModel.events.receive())

        val draft = "/v1.0/me/messages/d1="
        assertEquals(
            listOf("/v1.0/me/messages", "$draft/attachments", "$draft/attachments/createUploadSession", "/Users('b@x')/up", "/Users('b@x')/up", "/Users('b@x')/up", "$draft/send"),
            server.requests.map { it.path },
        )
        val type = Files.probeContentType(File("big.txt").toPath())
        assertEquals("""{"AttachmentItem":{"attachmentType":"file","name":"big.txt","size":$size,"contentType":"$type"}}""", server.requests[2].body)
        val pieces = server.requests.filter { it.method == "PUT" }
        assertEquals(listOf("bytes 0-3932159/$size", "bytes 3932160-7864319/$size", "bytes 7864320-8999999/$size"), pieces.map { it.contentRange })
        assertTrue(pieces.all { it.authorization == null && it.query == "authtoken=a+b=" })
        assertEquals(contentOf(size), pieces.joinToString("") { it.body })
        assertTrue((server.requests - pieces.toSet()).all { it.authorization == "Bearer sending" })
    }

    @Test
    fun anUnsentDraftIsDeletedUnlessItMayHaveBeenSent() = test {
        write()
        attach(file("big.txt", 4_000_000))
        val failures = listOf(
            Triple("/createUploadSession", 500, true),
            Triple("/up", 413, true),
            Triple("/send", 403, true),
            Triple("/send", 500, false),
            Triple("/send", FakeMailServer.BREAK, false),
        )
        for ((path, status, isDeleted) in failures) {
            server.requests.clear()
            server.respond = outlookDrafts(mapOf(path to status))
            val error = errorOf(bob)
            assertEquals(!isDeleted, "Check the Sent folder" in error, "$path $status: $error")
            assertEquals(if (isDeleted) listOf("/v1.0/me/messages/d1=") else emptyList(), server.requests.filter { it.method == "DELETE" }.map { it.path })
            assertTrue(server.requests.count { it.path.endsWith("/send") } <= 1)
            assertEquals(1, viewModel.draft.files.size)
        }
    }
}
