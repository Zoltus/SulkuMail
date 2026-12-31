package fi.sulku.sulkumail.data

import fi.sulku.sulkumail.auth.AccessTokens
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.local.inMemoryDatabase
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailContent
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.SyncPoint
import fi.sulku.sulkumail.data.model.SyncWindow
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.model.displayNameOf
import fi.sulku.sulkumail.data.model.emailOf
import fi.sulku.sulkumail.data.remote.MailApiException
import fi.sulku.sulkumail.data.remote.gmail.GmailApi
import fi.sulku.sulkumail.data.remote.graph.GraphApi
import fi.sulku.sulkumail.data.repositories.BackgroundSync
import fi.sulku.sulkumail.data.repositories.MailSyncRepository
import fi.sulku.sulkumail.data.repositories.RoomMailRepository
import fi.sulku.sulkumail.data.repositories.RoomUserRepository
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.io.encoding.Base64
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Syncing and changing mail, from the HTTP requests to the local cache. */
class MailSyncTest {
    private val server = FakeMailServer()
    private val tokens = object : AccessTokens {
        override suspend fun get(user: User, toSend: Boolean) = "token"
        override suspend fun forget(user: User) = Unit
        override suspend fun forgetAll() = Unit
    }
    private val database = inMemoryDatabase()
    private val users = RoomUserRepository(database.userDao())
    private val mails = RoomMailRepository(database.mailDao())
    private val sync = MailSyncRepository(mails, GmailApi(server.http), GraphApi(server.http), tokens)

    private val gmailId = UserId("GOOGLE:alice")
    private val outlookId = UserId("OUTLOOK:bob")

    @BeforeTest
    fun setUp() = runBlocking {
        users.createUser(User(gmailId, MailProvider.GOOGLE, "alice@example.com", "Alice"))
        users.createUser(User(outlookId, MailProvider.OUTLOOK, "bob@example.com", "Bob"))
    }

    @AfterTest
    fun tearDown() {
        server.close()
        database.close()
    }

    // Syncing Gmail. [labels] is the mailbox: each mail's current labels.

    private val labels = sortedMapOf<String, Set<String>>()
    private var history = """{"historyId":"200"}"""
    private var historyStatus = 200

    private fun gmailMailbox(request: FakeRequest): Pair<Int, String> {
        val path = request.path.substringAfter("/users/me/")
        return when {
            path == "profile" -> 200 to """{"historyId":"100"}"""
            path == "history" -> historyStatus to history
            path == "messages" -> {
                val label = Regex("labelIds=(\\w+)").find(request.query)!!.groupValues[1]
                200 to """{"messages":[${labels.filterValues { label in it }.keys.joinToString { """{"id":"$it"}""" }}]}"""
            }
            else -> {
                val id = path.substringAfter("messages/")
                val mailLabels = labels[id] ?: return 404 to "{}"
                200 to """{"id":"$id","internalDate":"${System.currentTimeMillis()}","labelIds":[${mailLabels.joinToString { "\"$it\"" }}]}"""
            }
        }
    }

    private suspend fun sync(id: UserId, folder: Folder = Folder.INBOX) = sync.sync(assertNotNull(users.getUser(id)), folder)

    private suspend fun cached(id: UserId, folder: Folder = Folder.INBOX) = mails.observeMails(id, folder).first().associateBy { it.id.value }

    /** The mails whose headers were downloaded since the last call. */
    private fun downloaded() = server.requests.map { it.path }.filter { "/messages/" in it }.map { it.substringAfterLast("/") }.sorted()
        .also { server.requests.clear() }

    @Test
    fun requestsReuseTheConnection() = runBlocking {
        repeat(5) { server.http.get("http://localhost/").bodyAsText() }
        assertEquals(5, server.requests.size)
        assertEquals(1, server.connections.size)
    }

    @Test
    fun gmailDownloadsOnlyChangesAfterTheFirstSync() = runBlocking {
        server.respond = ::gmailMailbox
        labels += mapOf("a" to setOf("INBOX", "UNREAD"), "b" to setOf("INBOX"), "c" to setOf("INBOX"), "d" to setOf("INBOX"))
        sync(gmailId)
        assertEquals(listOf("a", "b", "c", "d"), downloaded())
        mails.saveContent(gmailId, MailId("a"), MailContent("body of a"))

        // Read elsewhere, archived, deleted, trashed, new in the inbox, and new in another folder.
        labels += mapOf("a" to setOf("INBOX", "STARRED"), "b" to setOf(), "d" to setOf("TRASH"), "e" to setOf("INBOX"), "f" to setOf("SENT"))
        labels -= "c"
        history = """{"historyId":"200","history":[
            {"id":"1","labelsRemoved":[{"message":{"id":"a"}},{"message":{"id":"b"}}],"labelsAdded":[{"message":{"id":"a"}},{"message":{"id":"d"}}]},
            {"id":"2","messagesDeleted":[{"message":{"id":"c"}}],"messagesAdded":[{"message":{"id":"e"}},{"message":{"id":"f"}}]}]}"""
        sync(gmailId)

        assertTrue("startHistoryId=100" in server.requests.first().query)
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), downloaded())
        val inbox = cached(gmailId)
        assertEquals(setOf("a", "e"), inbox.keys)
        assertNull(inbox.getValue("a").body) // The list leaves bodies out.
        assertEquals(listOf(true, true, "body of a"), mails.getMail(gmailId, MailId("a"))?.let { listOf(it.isRead, it.isStarred, it.body) })

        history = """{"historyId":"200"}"""
        sync(gmailId)
        assertEquals("startHistoryId=200&maxResults=500", server.requests.single().query)
    }

    @Test
    fun aFirstSyncCutShortContinuesAndCatchesUp() = runBlocking {
        val ids = (1..11).map { "m%02d".format(it) } // One more than is downloaded at once.
        labels += ids.associateWith { setOf("INBOX", "UNREAD") }
        server.respond = { if (it.path.endsWith("/m11")) 500 to "{}" else gmailMailbox(it) }
        assertFailsWith<MailApiException> { sync(gmailId) }
        assertEquals(10, cached(gmailId).size)
        downloaded()

        labels += "m01" to setOf("INBOX") // Read elsewhere before trying again.
        history = """{"historyId":"200","history":[{"id":"1","labelsRemoved":[{"message":{"id":"m01"}}]}]}"""
        server.respond = ::gmailMailbox
        sync(gmailId)
        assertEquals(listOf("m01", "m11"), downloaded())
        assertEquals(ids.associateWith { it == "m01" }, cached(gmailId).mapValues { it.value.isRead }.toSortedMap())

        sync(gmailId)
        assertFalse(server.requests.any { it.path.endsWith("/messages") }) // Complete now: only changes are asked for.
    }

    @Test
    fun forgottenGmailHistoryDownloadsTheFolderAgain() = runBlocking {
        server.respond = ::gmailMailbox
        labels += mapOf("a" to setOf("INBOX", "UNREAD"), "b" to setOf("INBOX"))
        sync(gmailId)
        downloaded()

        labels += mapOf("a" to setOf("INBOX"))
        labels -= "b"
        historyStatus = 404
        sync(gmailId)

        assertEquals(listOf("a"), downloaded())
        assertEquals(mapOf("a" to true), cached(gmailId).mapValues { it.value.isRead })
    }

    @Test
    fun changedHistorySettingDownloadsOnlyWhatIsMissing() = runBlocking {
        server.respond = ::gmailMailbox
        labels += mapOf("a" to setOf("INBOX"))
        sync(gmailId)
        downloaded()

        labels += mapOf("older" to setOf("INBOX")) // Listed only with the longer window.
        users.setSyncWindow(gmailId, SyncWindow.ALL)
        sync(gmailId)
        assertEquals(listOf("older"), downloaded())
        assertEquals(setOf("a", "older"), cached(gmailId).keys)

        sync(gmailId)
        assertEquals(listOf("/gmail/v1/users/me/history"), server.requests.map { it.path })
    }

    @Test
    fun mailSentToYourselfStaysInBothFolders() = runBlocking {
        server.respond = ::gmailMailbox
        labels += mapOf("self" to setOf("INBOX", "SENT"))
        sync(gmailId, Folder.INBOX)
        sync(gmailId, Folder.SENT)
        assertEquals(setOf("self"), cached(gmailId, Folder.INBOX).keys)
        assertEquals(setOf("self"), cached(gmailId, Folder.SENT).keys)

        // Archiving takes it out of the inbox only.
        labels += mapOf("self" to setOf("SENT"))
        history = """{"historyId":"200","history":[{"id":"1","labelsRemoved":[{"message":{"id":"self"}}]}]}"""
        sync(gmailId, Folder.INBOX)
        assertTrue(cached(gmailId, Folder.INBOX).isEmpty())
        assertEquals(setOf("self"), cached(gmailId, Folder.SENT).keys)
    }

    @Test
    fun waitsAndTriesAgainWhenGmailIsBusy() = runBlocking {
        val busy = 403 to """{"error":{"code":403,"errors":[{"reason":"userRateLimitExceeded"}]}}"""
        labels += mapOf("a" to setOf("INBOX"))
        server.respond = { request -> if (server.requests.count { it.path == request.path } == 1) busy else gmailMailbox(request) }
        sync(gmailId)
        assertEquals(setOf("a"), cached(gmailId).keys)

        // Changes aren't repeated, and the message doesn't blame the account.
        server.respond = { busy }
        server.requests.clear()
        val error = assertFailsWith<MailApiException> { sync.setRead(assertNotNull(users.getUser(gmailId)), listOf(mails.getMail(gmailId, MailId("a"))!!), false) }
        assertEquals("Too many requests. Try again in a moment.", error.message)
        assertEquals(1, server.requests.size)
    }

    // Syncing Outlook

    private fun graphMail(id: String, isRead: Boolean = false, received: String = "2099-01-01T00:00:00Z") =
        """{"id":"$id","subject":"$id","receivedDateTime":"$received","isRead":$isRead}"""

    private fun delta(token: Int, vararg messages: String) =
        200 to """{"value":[${messages.joinToString()}],"@odata.deltaLink":"https://graph.microsoft.com/v1.0/me/delta?token=$token"}"""

    @Test
    fun graphFollowsPagesAndThenOnlyTheDeltaLink() = runBlocking {
        server.respond = {
            when {
                "token=next" in it.query -> delta(1, graphMail("c"))
                it.path.endsWith("/inbox/messages/delta") ->
                    200 to """{"value":[${graphMail("a")},${graphMail("b")}],"@odata.nextLink":"https://graph.microsoft.com/v1.0/me/delta?token=next"}"""
                // Read elsewhere (only the changed field is sent), deleted, new, and read but older than the window.
                "token=1" in it.query ->
                    delta(2, """{"id":"a","isRead":true}""", """{"id":"b","@removed":{"reason":"deleted"}}""", graphMail("d"), """{"id":"old","isRead":true}""")
                it.path.endsWith("/messages/a") -> 200 to graphMail("a", isRead = true)
                it.path.endsWith("/messages/old") -> 200 to graphMail("old", isRead = true, received = "2001-01-01T00:00:00Z")
                else -> delta(3)
            }
        }
        sync(outlookId)
        assertEquals(setOf("a", "b", "c"), cached(outlookId).keys)
        assertTrue("\$filter=receivedDateTime ge " in server.requests.first().query)

        sync(outlookId)
        assertEquals(mapOf("a" to true, "c" to false, "d" to false), cached(outlookId).mapValues { it.value.isRead }.toSortedMap())

        server.requests.clear()
        sync(outlookId)
        assertEquals("token=2", server.requests.single().query)
    }

    /** Outlook sends the name apart from the address, and the sender chooses it. */
    @Test
    fun anOutlookNameCantPassForTheAddress() = runBlocking {
        val names = listOf("Bank", """info@bank.com \"""", "info@bank.com> (", "info@bank.com")
        server.respond = {
            delta(1, *names.mapIndexed { i, name ->
                graphMail("$i").dropLast(1) + ""","from":{"emailAddress":{"name":"$name","address":"evil@x.com"}}}"""
            }.toTypedArray())
        }
        sync(outlookId)
        val senders = cached(outlookId).values.sortedBy { it.id.value }.map { it.sender }
        assertEquals(names.map { "evil@x.com" }, senders.map(::emailOf))
        assertEquals(listOf("Bank", "evil@x.com", "evil@x.com", "evil@x.com"), senders.map(::displayNameOf))
    }

    @Test
    fun mailDeletedDuringTheFirstGraphFetchIsRemoved() = runBlocking {
        server.respond = {
            if ("token=next" in it.query) delta(1, """{"id":"a","@removed":{"reason":"deleted"}}""")
            else 200 to """{"value":[${graphMail("a")},${graphMail("b")}],"@odata.nextLink":"https://graph.microsoft.com/v1.0/me/delta?token=next"}"""
        }
        sync(outlookId)
        assertEquals(setOf("b"), cached(outlookId).keys)
    }

    @Test
    fun forgottenDeltaLinkDownloadsTheFolderAgain() = runBlocking {
        server.respond = { delta(1, graphMail("a"), graphMail("b")) }
        sync(outlookId)

        server.respond = {
            if ("token=1" in it.query) 410 to """{"error":{"code":"syncStateNotFound"}}""" else delta(2, graphMail("a", isRead = true))
        }
        sync(outlookId)
        assertEquals(mapOf("a" to true), cached(outlookId).mapValues { it.value.isRead })
    }

    @Test
    fun aDraftEditedElsewhereLosesItsOldBody() = runBlocking {
        server.respond = { delta(1, graphMail("draft")) }
        sync(outlookId, Folder.DRAFTS)
        mails.saveContent(outlookId, MailId("draft"), MailContent("old text"))

        sync(outlookId, Folder.DRAFTS)
        assertNull(assertNotNull(mails.getMail(outlookId, MailId("draft"))).body)
    }

    @Test
    fun graphReadsTheWholeFolderWhenItsDateFilterIsCutShort() = runBlocking {
        server.respond = {
            if ("\$filter" in it.query) delta(1, *Array(5000) { i -> graphMail("m$i") })
            else delta(2, *Array(5001) { i -> graphMail("m$i") }, graphMail("old", received = "2001-01-01T00:00:00Z"))
        }
        sync(outlookId)
        val inbox = cached(outlookId)
        assertEquals(5001, inbox.size)
        assertFalse("old" in inbox)
    }

    @Test
    fun allSentMailAndDraftsAreDownloadedWhateverTheHistorySetting() = runBlocking {
        server.respond = { delta(1, graphMail("old", received = "2001-01-01T00:00:00Z")) }
        Folder.real.forEach { sync(outlookId, it) }
        assertEquals(listOf(Folder.SENT, Folder.DRAFTS), Folder.real.filter { "old" in cached(outlookId, it) })

        // Also when only the last month's was downloaded before.
        server.respond = ::gmailMailbox
        labels += mapOf("sent" to setOf("SENT"), "draft" to setOf("DRAFT"))
        for ((folder, id) in listOf(Folder.SENT to "sent", Folder.DRAFTS to "draft")) {
            mails.saveSyncPoint(SyncPoint(gmailId, folder, SyncWindow.MONTH, cursor = "100"))
            server.requests.clear()
            sync(gmailId, folder)
            assertEquals(setOf(id), cached(gmailId, folder).keys)
            assertFalse(server.requests.any { "after:" in it.query })

            server.requests.clear()
            sync(gmailId, folder)
            assertEquals(listOf("/gmail/v1/users/me/history"), server.requests.map { it.path }) // Only once.
        }
    }

    // In the background

    @Test
    fun theInboxAndOpenedFoldersAreFetchedInTheBackground() = runBlocking {
        val background = BackgroundSync(users, mails, sync)
        labels += mapOf("a" to setOf("INBOX"), "s" to setOf("SENT"), "t" to setOf("TRASH"))
        // Outlook fails, which must not stop Gmail.
        server.respond = { if ("/users/me/" in it.path) gmailMailbox(it) else 500 to "{}" }
        sync(gmailId, Folder.SENT)

        val job = launch(Dispatchers.Default) { background.run(interval = 100.milliseconds) }
        withTimeout(10_000) { mails.observeMails(gmailId, Folder.INBOX).first { "a" in it.map { mail -> mail.id.value } } }
        // Arrives later, with nothing opened or refreshed.
        labels += mapOf("new" to setOf("INBOX"), "sent" to setOf("SENT"))
        history = """{"historyId":"300","history":[{"id":"1","messagesAdded":[{"message":{"id":"new"}},{"message":{"id":"sent"}}]}]}"""
        withTimeout(10_000) {
            mails.observeMails(gmailId, Folder.INBOX).first { it.size == 2 }
            mails.observeMails(gmailId, Folder.SENT).first { it.size == 2 }
        }
        job.cancelAndJoin()

        // A new account's mail doesn't wait for the next round.
        val next = launch(Dispatchers.Default) { background.run(interval = 1.hours) }
        val carol = User(UserId("GOOGLE:carol"), MailProvider.GOOGLE, "carol@example.com", "Carol")
        delay(500.milliseconds)
        users.createUser(carol)
        withTimeout(10_000) { mails.observeMails(carol.id, Folder.INBOX).first { it.isNotEmpty() } }
        next.cancelAndJoin()
        assertEquals(emptySet(), cached(gmailId, Folder.TRASH).keys) // Never opened.
    }

    /** Gmail's changes cover the whole mailbox, so one answer is enough for all of the account's folders. */
    @Test
    fun gmailChangesAreDownloadedOncePerRound() = runBlocking {
        server.respond = { if ("/users/me/" in it.path) gmailMailbox(it) else 500 to "{}" }
        val opened = listOf(Folder.INBOX, Folder.SENT, Folder.SPAM)
        labels += mapOf("moved" to setOf("INBOX"))
        opened.forEach { sync(gmailId, it) }
        server.requests.clear()

        labels += mapOf("moved" to setOf("SPAM"), "new" to setOf("INBOX", "UNREAD"), "sent" to setOf("SENT"))
        history = """{"historyId":"300","history":[{"id":"1","labelsAdded":[{"message":{"id":"moved"}}],"messagesAdded":[{"message":{"id":"new"}},{"message":{"id":"sent"}}]}]}"""
        val job = launch(Dispatchers.Default) { BackgroundSync(users, mails, sync).run(interval = 1.hours) }
        withTimeout(10_000) { while (opened.any { mails.getSyncPoint(gmailId, it)?.cursor != "300" }) delay(10.milliseconds) }
        job.cancelAndJoin()

        assertEquals(listOf(setOf("new"), setOf("sent"), setOf("moved")), opened.map { cached(gmailId, it).keys })
        assertEquals(1, server.requests.count { it.path.endsWith("/history") })
        assertEquals(listOf("moved", "new", "sent"), downloaded() - "delta") // Outlook's request
    }

    @Test
    fun onlyNewUnreadInboxMailIsAnnounced() = runBlocking {
        val background = BackgroundSync(users, mails, sync)
        val announced = Channel<List<String>>(Channel.UNLIMITED)
        val collecting = launch(start = CoroutineStart.UNDISPATCHED) { background.newMail.collect { new -> announced.send(new.map { it.id.value }) } }
        labels += mapOf("old" to setOf("INBOX", "UNREAD"))
        server.respond = { if ("/users/me/" in it.path) gmailMailbox(it) else 500 to "{}" }
        sync(gmailId) // The first download isn't news.
        sync(gmailId, Folder.SENT)

        labels += mapOf("old" to setOf("INBOX", "UNREAD", "STARRED"), "new" to setOf("INBOX", "UNREAD"), "read" to setOf("INBOX"), "sent" to setOf("SENT", "UNREAD"))
        history = """{"historyId":"300","history":[{"id":"1","messagesAdded":[${listOf("old", "new", "read", "sent").joinToString { """{"message":{"id":"$it"}}""" }}]}]}"""
        val job = launch(Dispatchers.Default) { background.run(interval = 100.milliseconds) }
        assertEquals(listOf("new"), withTimeout(10_000) { announced.receive() })
        delay(500.milliseconds)
        assertTrue(announced.tryReceive().isFailure) // Once, though later rounds see it again.
        job.cancelAndJoin()
        collecting.cancelAndJoin()

        // A phone wakes the closed app to look once.
        labels += mapOf("later" to setOf("INBOX", "UNREAD"))
        history = """{"historyId":"400","history":[{"id":"2","messagesAdded":[{"message":{"id":"later"}}]}]}"""
        val told = mutableListOf<String>()
        repeat(2) { background.fetchInboxes { new -> told += new.map { it.id.value } } }
        assertEquals(listOf("later"), told)
    }

    // Attachments

    @Test
    fun attachmentsAreDownloaded() = runBlocking {
        val file = Attachment("att", "a.bin", "application/octet-stream", 3)
        server.respond = { 200 to """{"size":3,"data":"-_8B"}""" } // base64url, as Gmail sends it
        val gmail = sync.downloadAttachment(assertNotNull(users.getUser(gmailId)), id, file)
        assertEquals(listOf<Byte>(-5, -1, 1), gmail.toList())

        server.respond = { 200 to "raw file" }
        val outlook = sync.downloadAttachment(assertNotNull(users.getUser(outlookId)), id, file)
        assertEquals("raw file", outlook.decodeToString())

        assertEquals(
            listOf("/gmail/v1/users/me/messages/m1/attachments/att", "/v1.0/me/messages/m1/attachments/att/\$value"),
            server.requests.map { it.path },
        )
    }

    @Test
    fun imagesInsideTheMailAreDownloadedWithIt() = runBlocking {
        fun base64(text: String) = Base64.UrlSafe.encode(text.encodeToByteArray())
        val shown = """<img src="data:image/png;base64,AQI=">"""

        cacheMail(gmailId)
        server.respond = {
            if ("/attachments/" in it.path) 200 to """{"size":2,"data":"AQI="}"""
            else 200 to """{"id":"m1","payload":{"mimeType":"multipart/related","parts":[
                {"mimeType":"text/html","body":{"data":"${base64("""<img src="cid:pic">""")}"}},
                {"mimeType":"image/png","filename":"pic.png","headers":[{"name":"Content-ID","value":"<pic>"}],"body":{"attachmentId":"att"}}]}}"""
        }
        sync.downloadContent(assertNotNull(users.getUser(gmailId)), id)
        assertEquals(shown to 0, mails.getMail(gmailId, id)?.let { it.bodyHtml to it.attachments.size })

        // Marked inline but not shown anywhere: stays an attachment, so it can be saved.
        cacheMail(outlookId)
        server.respond = {
            when (it.path.substringAfterLast("/")) {
                "pic" -> 200 to """{"id":"pic","contentId":"pic","contentBytes":"AQI="}"""
                "other" -> 200 to """{"id":"other","contentId":"other","contentBytes":"AQI="}"""
                else -> 200 to """{"body":{"contentType":"html","content":"<img src=\"cid:pic\">"},"attachments":[
                    {"id":"pic","name":"pic.png","contentType":"image/png","isInline":true},
                    {"id":"other","name":"other.png","contentType":"image/png","isInline":true}]}"""
            }
        }
        sync.downloadContent(assertNotNull(users.getUser(outlookId)), id)
        assertEquals(shown to listOf("other.png"), mails.getMail(outlookId, id)?.let { m -> m.bodyHtml to m.attachments.map { it.name } })
    }

    @Test
    fun aFailedSenderCheckIsSavedAndKept() = runBlocking {
        suspend fun failed(userId: UserId) = assertNotNull(mails.getMail(userId, id)).senderCheckFailed

        cacheMail(gmailId)
        server.respond = {
            200 to """{"id":"m1","payload":{"mimeType":"text/plain","body":{"data":"SGk"},"headers":[
                {"name":"Authentication-Results","value":"mx.google.com; dmarc=fail (p=NONE) header.from=bank.com"}]}}"""
        }
        sync.downloadContent(assertNotNull(users.getUser(gmailId)), id)
        assertTrue(failed(gmailId))
        cacheMail(gmailId) // A later sync brings the headers again, without the verdict.
        assertTrue(failed(gmailId))

        cacheMail(outlookId)
        server.requests.clear()
        server.respond = {
            200 to """{"body":{"contentType":"text","content":"Hi"},"internetMessageHeaders":[
                {"name":"Authentication-Results","value":"spf=fail; dmarc=fail action=none header.from=bank.com;compauth=fail reason=001"}]}"""
        }
        sync.downloadContent(assertNotNull(users.getUser(outlookId)), id)
        assertTrue(failed(outlookId))
        assertTrue("internetMessageHeaders" in server.requests.single().query)
    }

    // Read, star and delete

    private val id = MailId("m1")

    private suspend fun cacheMail(userId: UserId): User {
        mails.saveMails(userId, listOf(Mail(userId = userId, id = id, sender = "", recipients = emptyList(), subject = "", receivedAtEpochMillis = 0)))
        return assertNotNull(users.getUser(userId))
    }

    @Test
    fun gmailChangesLabelsAndTrashes() = runBlocking {
        val user = cacheMail(gmailId)
        sync.setRead(user, listOf(mails.getMail(user.id, id)!!), true)
        sync.setStarred(user, listOf(mails.getMail(user.id, id)!!), true)
        assertEquals(listOf(true, true), mails.getMail(gmailId, id)?.let { listOf(it.isRead, it.isStarred) })
        sync.moveToTrash(user, listOf(mails.getMail(user.id, id)!!))
        assertNull(mails.getMail(gmailId, id))

        val message = "POST /gmail/v1/users/me/messages/m1"
        assertEquals(
            listOf(
                """$message/modify {"removeLabelIds":["UNREAD"]}""",
                """$message/modify {"addLabelIds":["STARRED"]}""",
                "$message/trash ",
            ),
            server.requests.map { "${it.method} ${it.path} ${it.body}" },
        )
        assertEquals("0", server.requests.last().contentLength) // Google refuses a POST without a length.
    }

    @Test
    fun graphPatchesOnlyWhatChangedAndMovesToDeletedItems() = runBlocking {
        val user = cacheMail(outlookId)
        sync.setRead(user, listOf(mails.getMail(user.id, id)!!), true)
        sync.setStarred(user, listOf(mails.getMail(user.id, id)!!), true)
        sync.moveToTrash(user, listOf(mails.getMail(user.id, id)!!))
        assertNull(mails.getMail(outlookId, id))

        assertEquals(
            listOf(
                """PATCH /v1.0/me/messages/m1 {"isRead":true}""",
                """PATCH /v1.0/me/messages/m1 {"flag":{"flagStatus":"flagged"}}""",
                """POST /v1.0/me/messages/m1/move {"destinationId":"deleteditems"}""",
            ),
            server.requests.map { "${it.method} ${it.path} ${it.body}" },
        )
    }

    @Test
    fun refusedChangesAreUndone() = runBlocking {
        val user = cacheMail(gmailId)
        server.respond = { 403 to "" }
        assertFailsWith<MailApiException> { sync.setRead(user, listOf(mails.getMail(user.id, id)!!), true) }
        assertFailsWith<MailApiException> { sync.setStarred(user, listOf(mails.getMail(user.id, id)!!), true) }
        assertFailsWith<MailApiException> { sync.moveToTrash(user, listOf(mails.getMail(user.id, id)!!)) }

        val mail = assertNotNull(mails.getMail(gmailId, id))
        assertEquals(listOf(false, false), listOf(mail.isRead, mail.isStarred))
    }

    // Many mails at once

    private suspend fun cacheMails(userId: UserId, count: Int, folder: Folder = Folder.INBOX): List<Mail> {
        mails.saveMails(userId, List(count) { Mail(userId, MailId("m$it"), "", emptyList(), "", receivedAtEpochMillis = 0, folder = folder) })
        return mails.observeMails(userId, folder).first()
    }

    /** Answers each request in a batch with the status from [status], and backwards, as Graph doesn't keep the order. */
    private fun graphBatch(headers: String = "{}", status: (url: String) -> Int): (FakeRequest) -> Pair<Int, String> = { request ->
        val answers = Json.parseToJsonElement(request.body).jsonObject.getValue("requests").jsonArray.map { it.jsonObject }.map {
            val url = it.getValue("url").jsonPrimitive.content
            """{"id":${it.getValue("id")},"status":${status(url)},"headers":$headers,"body":{}}"""
        }
        200 to """{"responses":[${answers.reversed().joinToString()}]}"""
    }

    @Test
    fun gmailTrashesManyMailsWithOneRequest() = runBlocking {
        val user = assertNotNull(users.getUser(gmailId))
        sync.moveToTrash(user, cacheMails(gmailId, 3))
        assertTrue(cached(gmailId).isEmpty())
        val request = server.requests.single()
        assertEquals("/gmail/v1/users/me/messages/batchModify", request.path)
        assertEquals("""{"ids":["m0","m1","m2"],"addLabelIds":["TRASH"]}""", request.body)

        server.requests.clear()
        sync.moveToTrash(user, cacheMails(gmailId, 1001))
        assertEquals(listOf("batchModify", "trash"), server.requests.map { it.path.substringAfterLast("/") })

        // Drafts can't be labelled.
        server.requests.clear()
        sync.moveToTrash(user, cacheMails(gmailId, 2, Folder.DRAFTS))
        assertEquals(listOf("m0/trash", "m1/trash"), server.requests.map { it.path.substringAfter("messages/") })
    }

    @Test
    fun oneBadMailDoesntStopTheOthersInGmail() = runBlocking {
        val user = assertNotNull(users.getUser(gmailId))
        val chosen = cacheMails(gmailId, 3)
        server.respond = { (if ("batchModify" in it.path || "/m1/" in it.path) 404 else 200) to "{}" }
        val error = assertFailsWith<MailApiException> { sync.moveToTrash(user, chosen) }
        assertEquals("Failed for 1 of 3 mails. This mail is no longer on the server.", error.message)
        assertEquals(setOf("m1"), cached(gmailId).keys)
    }

    @Test
    fun graphTrashesManyMailsInBatchesOfTwenty() = runBlocking {
        val user = assertNotNull(users.getUser(outlookId))
        val chosen = cacheMails(outlookId, 45)
        server.respond = graphBatch { if (it.endsWith("/m7/move")) 404 else 201 }
        val error = assertFailsWith<MailApiException> { sync.moveToTrash(user, chosen) }
        assertEquals("Failed for 1 of 45 mails. This mail is no longer on the server.", error.message)
        assertEquals(setOf("m7"), cached(outlookId).keys)

        assertEquals(List(3) { "/v1.0/\$batch" }, server.requests.map { it.path })
        assertEquals(listOf(20, 20, 5), server.requests.map { "destinationId".toRegex().findAll(it.body).count() })
        assertTrue(
            """{"id":"0","method":"POST","url":"/me/messages/m0/move","headers":{"Content-Type":"application/json",""" +
                """"Prefer":"IdType=\"ImmutableId\""},"body":{"destinationId":"deleteditems"}}""" in server.requests.first().body,
        )
    }

    @Test
    fun graphSendsAgainOnlyWhatItWasTooBusyFor() = runBlocking {
        val user = assertNotNull(users.getUser(outlookId))
        val chosen = cacheMails(outlookId, 3)
        server.respond = graphBatch("""{"Retry-After":"1"}""") { if ("/m1/" in it && server.requests.size == 1) 429 else 201 }
        sync.moveToTrash(user, chosen)
        assertTrue(cached(outlookId).isEmpty())
        assertEquals(2, server.requests.size)
        assertFalse("/m0/" in server.requests.last().body)
    }

    @Test
    fun whatWasMovedBeforeTheConnectionFailedStaysMoved() = runBlocking {
        val user = assertNotNull(users.getUser(outlookId))
        val chosen = cacheMails(outlookId, 60)
        val answer = graphBatch { 201 }
        server.respond = { if (server.requests.size == 1) answer(it) else 500 to "" }
        val error = assertFailsWith<MailApiException> { sync.moveToTrash(user, chosen) }
        assertEquals("Failed for 40 of 60 mails. The mail service is having problems (500). Try again later.", error.message)
        assertEquals(40, cached(outlookId).size)
        assertEquals(2, server.requests.size)
    }

    @Test
    fun onlyTheRefusedMailsAreTakenBack() = runBlocking {
        val user = assertNotNull(users.getUser(outlookId))
        cacheMails(outlookId, 4)
        mails.setStarred(outlookId, listOf(MailId("m3")), true) // Already is, so it's neither sent nor taken back.
        server.respond = graphBatch { if (it.endsWith("/m1")) 403 else 200 }
        val error = assertFailsWith<MailApiException> { sync.setStarred(user, cached(outlookId).values.toList(), true) }
        assertEquals("Failed for 1 of 3 mails. Mail access was not granted. Add the account again and allow access to your mail.", error.message)
        assertEquals(setOf("m0", "m2", "m3"), cached(outlookId).filterValues { it.isStarred }.keys)
        assertTrue(""""method":"PATCH","url":"/me/messages/m0",""" in server.requests.single().body)
        assertTrue(""""body":{"flag":{"flagStatus":"flagged"}}""" in server.requests.single().body)
    }

    @Test
    fun gmailMarksManyMailsWithOneRequest() = runBlocking {
        val user = assertNotNull(users.getUser(gmailId))
        val chosen = cacheMails(gmailId, 2)
        sync.setRead(user, chosen, true)
        assertEquals("""{"ids":["m0","m1"],"removeLabelIds":["UNREAD"]}""", server.requests.single().body)
        assertTrue(cached(gmailId).values.all { it.isRead })

        server.requests.clear()
        server.respond = { (if ("batchModify" in it.path || "/m1/" in it.path) 400 else 200) to "{}" }
        assertFailsWith<MailApiException> { sync.setStarred(user, chosen, true) }
        assertEquals(setOf("m0"), cached(gmailId).filterValues { it.isStarred }.keys)
        assertEquals(listOf("batchModify", "modify", "modify"), server.requests.map { it.path.substringAfterLast("/") })

        server.respond = { 500 to "" }
        assertFailsWith<MailApiException> { sync.setRead(user, cached(gmailId).values.toList(), false) }
        assertTrue(cached(gmailId).values.all { it.isRead })
    }
}
