package fi.sulku.sulkumail.data

import androidx.room.Room
import com.sun.net.httpserver.HttpServer
import fi.sulku.sulkumail.auth.AccessTokens
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.local.SulkuMailDatabase
import fi.sulku.sulkumail.data.local.createDatabase
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.remote.MailApiException
import fi.sulku.sulkumail.data.remote.gmail.GmailApi
import fi.sulku.sulkumail.data.remote.graph.GraphApi
import fi.sulku.sulkumail.data.repositories.MailSyncRepository
import fi.sulku.sulkumail.data.repositories.RoomMailRepository
import fi.sulku.sulkumail.data.repositories.RoomUserRepository
import fi.sulku.sulkumail.di.AppModule
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.URLProtocol
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Read, star and delete with the app's own HTTP client, against a local stand-in for the providers. */
class MailChangesTest {
    private val requests = mutableListOf<String>()
    private var status = 200

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val body = exchange.requestBody.readBytes().decodeToString()
            val length = exchange.requestHeaders.getFirst("Content-Length")
            requests += "${exchange.requestMethod} ${exchange.requestURI} $body".trim() + " ($length)"
            exchange.sendResponseHeaders(status, -1)
            exchange.close()
        }
    }
    private val http = AppModule().httpClient().config {
        install(createClientPlugin("LocalServer") {
            onRequest { request, _ ->
                request.url.protocol = URLProtocol.HTTP
                request.url.host = "127.0.0.1"
                request.url.port = server.address.port
            }
        })
    }
    private val tokens = object : AccessTokens {
        override suspend fun get(user: User) = "token"
        override suspend fun forget(user: User) = Unit
    }
    private val database = createDatabase(Room.inMemoryDatabaseBuilder<SulkuMailDatabase>())
    private val mails = RoomMailRepository(database.mailDao())
    private val sync = MailSyncRepository(mails, GmailApi(http), GraphApi(http), tokens)

    private val gmail = User(UserId("GOOGLE:alice"), MailProvider.GOOGLE, "alice@example.com", "Alice")
    private val outlook = User(UserId("OUTLOOK:bob"), MailProvider.OUTLOOK, "bob@example.com", "Bob")
    private val id = MailId("m1")

    @BeforeTest
    fun setUp() = runBlocking {
        server.start()
        listOf(gmail, outlook).forEach { user ->
            RoomUserRepository(database.userDao()).createUser(user)
            mails.saveMails(user.id, listOf(Mail(userId = user.id, id = id, sender = "", recipients = emptyList(), subject = "", receivedAtEpochMillis = 0)))
        }
    }

    @AfterTest
    fun tearDown() {
        server.stop(0)
        http.close()
        database.close()
    }

    @Test
    fun gmailChangesLabelsAndTrashes() = runBlocking {
        sync.setRead(gmail, id, true)
        sync.setStarred(gmail, id, true)
        assertEquals(listOf(true, true), mails.getMail(gmail.id, id)?.let { listOf(it.isRead, it.isStarred) })
        sync.moveToTrash(gmail, id)
        assertNull(mails.getMail(gmail.id, id))

        val message = "POST /gmail/v1/users/me/messages/m1"
        assertEquals(
            listOf(
                """$message/modify {"removeLabelIds":["UNREAD"]} (29)""",
                """$message/modify {"addLabelIds":["STARRED"]} (27)""",
                "$message/trash (0)", // Google refuses a POST without a length.
            ),
            requests,
        )
    }

    @Test
    fun graphPatchesOnlyWhatChangedAndMovesToDeletedItems() = runBlocking {
        sync.setRead(outlook, id, true)
        sync.setStarred(outlook, id, true)
        sync.moveToTrash(outlook, id)
        assertNull(mails.getMail(outlook.id, id))

        assertEquals(
            listOf(
                """PATCH /v1.0/me/messages/m1 {"isRead":true}""",
                """PATCH /v1.0/me/messages/m1 {"flag":{"flagStatus":"flagged"}}""",
                """POST /v1.0/me/messages/m1/move {"destinationId":"deleteditems"}""",
            ),
            requests.map { it.substringBeforeLast(" (") },
        )
    }

    @Test
    fun refusedChangesAreUndone() = runBlocking {
        status = 403
        assertFailsWith<MailApiException> { sync.setRead(gmail, id, true) }
        assertFailsWith<MailApiException> { sync.setStarred(outlook, id, true) }
        assertFailsWith<MailApiException> { sync.moveToTrash(gmail, id) }

        assertEquals(false, assertNotNull(mails.getMail(gmail.id, id)).isRead)
        assertEquals(false, assertNotNull(mails.getMail(outlook.id, id)).isStarred)
    }
}
