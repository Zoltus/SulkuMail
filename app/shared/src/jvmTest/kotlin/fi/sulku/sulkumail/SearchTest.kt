package fi.sulku.sulkumail

import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.auth.AccessTokens
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.FakeMailServer
import fi.sulku.sulkumail.data.FakeRequest
import fi.sulku.sulkumail.data.local.inMemoryDatabase
import fi.sulku.sulkumail.data.model.CustomFolder
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.FolderSource
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailContent
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.model.searchTermsOf
import fi.sulku.sulkumail.data.remote.gmail.GmailApi
import fi.sulku.sulkumail.data.remote.graph.GraphApi
import fi.sulku.sulkumail.data.repositories.CustomFolderRepository
import fi.sulku.sulkumail.data.repositories.MailSyncRepository
import fi.sulku.sulkumail.data.repositories.RoomMailRepository
import fi.sulku.sulkumail.data.repositories.RoomUserRepository
import fi.sulku.sulkumail.navigation.Route
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Searching the cached mail and the mail services. */
class SearchTest {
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
    private val directory = Files.createTempDirectory("search").toFile()
    private val customFolders = CustomFolderRepository(KSafe(fileName = "searchtest", baseDir = directory))
    private val alice = User(UserId("GOOGLE:alice"), MailProvider.GOOGLE, "alice@example.com", "Alice")
    private val bob = User(UserId("OUTLOOK:bob"), MailProvider.OUTLOOK, "bob@example.com", "Bob")

    @BeforeTest
    fun setUp() = runBlocking {
        users.createUser(alice)
        users.createUser(bob)
        customFolders.save(CustomFolder("inboxes", "Inboxes", everyAccount = setOf(Folder.INBOX)))
        customFolders.save(CustomFolder("sent too", "Sent too", everyAccount = setOf(Folder.INBOX, Folder.SENT)))
    }

    @AfterTest
    fun tearDown() {
        server.close()
        database.close()
        directory.deleteRecursively()
    }

    private suspend fun save(id: String, subject: String = "", user: User = alice, folder: Folder = Folder.INBOX, sender: String = "") =
        mails.saveMails(user.id, listOf(Mail(user.id, MailId(id), sender, emptyList(), subject, receivedAtEpochMillis = 1, folder = folder)))

    private val inboxes = listOf(alice, bob).map { FolderSource(it.id, Folder.INBOX) }

    private suspend fun cached(text: String, found: Map<FolderSource, Set<MailId>> = emptyMap()) =
        mails.search(inboxes, searchTermsOf(text), found, 100).first().map { it.id.value }.toSet()

    private fun viewModel(route: Route.MailList) = SearchViewModel(route, mails, users, customFolders, sync)

    @Test
    fun textIsSplitIntoWordsAndPhrases() {
        assertEquals(listOf("anna", "blue car", "x-1"), searchTermsOf(""" anna  "blue car" - x-1 anna "" """))
        assertEquals(listOf("not", "closed"), searchTermsOf("\"not closed"))
        assertEquals(emptyList(), searchTermsOf("  % "))
    }

    @Test
    fun cachedMailIsFoundByPartsOfWordsInAnyField() = runBlocking {
        save("bill", "Uusi SÄHKÖLASKU", sender = "Energia <info@energia.fi>")
        save("text", "Hello")
        mails.saveContent(alice.id, MailId("text"), MailContent("Älä unohda laskua, 100% varma"))
        save("spam", "lasku", folder = Folder.SPAM)
        save("other", "Hyvin", user = bob)

        assertEquals(setOf("bill", "text"), cached("lasku"))
        assertEquals(setOf("bill"), cached("sähkö"))
        assertEquals(setOf("bill"), cached("lasku energia.fi"))
        assertEquals(setOf("text"), cached("älä"))
        assertEquals(setOf("text"), cached("\"unohda laskua\""))
        assertEquals(emptySet(), cached("\"laskua unohda\""))
        // Not wildcards or SQL.
        assertEquals(setOf("text"), cached("0%"))
        assertEquals(emptySet(), cached("h_llo"))
        assertEquals(emptySet(), cached("') OR 1=1 --"))
        assertEquals(setOf("bill", "other"), cached("sähkö", mapOf(inboxes[1] to setOf(MailId("other")))))
    }

    private fun gmail(vararg ids: String, next: String? = null): (FakeRequest) -> Pair<Int, String> = { request ->
        if (request.path.endsWith("/messages")) {
            200 to """{"messages":[${ids.joinToString { """{"id":"$it"}""" }}]${next?.let { ""","nextPageToken":"$it"""" }.orEmpty()}}"""
        } else {
            val id = request.path.substringAfterLast("/")
            200 to """{"id":"$id","internalDate":"5","labelIds":["INBOX"],"payload":{"headers":[{"name":"Subject","value":"Subject $id"}]}}"""
        }
    }

    @Test
    fun onlyMissingGmailMailIsDownloaded() = runBlocking {
        save("cached", "No match here")
        server.respond = gmail("cached", "old", next = "2")
        val page = sync.search(alice, Folder.INBOX, searchTermsOf("Big OR \"from:me -x\""), null)

        assertEquals(setOf("cached", "old"), page.ids.map { it.value }.toSet())
        assertEquals("2", page.next)
        assertTrue("q=big or \"from:me -x\"" in server.requests.first().query)
        assertEquals(listOf("old"), server.requests.drop(1).map { it.path.substringAfterLast("/") })
        assertEquals(setOf("cached", "old"), cached("big", mapOf(inboxes[0] to page.ids)))
        // The mail from the server isn't in any list.
        assertEquals(listOf("cached"), mails.observeMails(alice.id, Folder.INBOX).first().map { it.id.value })

        server.requests.clear()
        sync.search(alice, Folder.INBOX, listOf("big"), null)
        assertEquals(1, server.requests.size)
        mails.clearFound()
        assertEquals(setOf("cached"), cached("big", mapOf(inboxes[0] to page.ids)))
    }

    private fun outlook(request: FakeRequest): Pair<Int, String> = when (request.path.substringAfter("/me/")) {
        "mailFolders/inbox/messages" -> 200 to """{"value":[${listOf("a", "c").joinToString {
            """{"id":"$it","subject":"S","receivedDateTime":"2026-01-01T00:00:00Z"}"""
        }}]}"""
        "translateExchangeIds" -> 200 to """{"value":[{"sourceId":"a","targetId":"lasting-a"},{"sourceId":"c","targetId":"lasting-c"}]}"""
        else -> 404 to ""
    }

    @Test
    fun outlookFindsMailByItsLastingId() = runBlocking {
        save("lasting-a", user = bob)
        server.respond = ::outlook
        val page = sync.search(bob, Folder.INBOX, searchTermsOf("Big \"blue\\ car\""), null)

        assertEquals(setOf("lasting-a", "lasting-c"), page.ids.map { it.value }.toSet())
        assertEquals(listOf("lasting-c"), page.mails.map { it.id.value })
        assertTrue("\$search=\"big AND \\\"blue  car\\\"\"" in server.requests.first { it.path.endsWith("/messages") }.query)
        assertTrue("\"inputIds\":[\"a\",\"c\"]" in server.requests.last().body)
    }

    @Test
    fun theServersAddToTheCachedMail() = runBlocking {
        withTimeout(20_000) {
            save("cached", "The big one")
            val gmailMail = gmail("old")
            var outlookWorks = false
            server.respond = { if ("gmail" in it.path) gmailMail(it) else if (outlookWorks) outlook(it) else 400 to "{}" }
            val viewModel = viewModel(Route.CustomFolderRoute("inboxes"))
            viewModel.setText("big")
            assertEquals(listOf("cached"), viewModel.found.first { it.mails.isNotEmpty() }.mails.map { it.id.value })
            assertTrue(viewModel.server.value.isRunning)
            assertEquals(0, server.requests.size) // not yet: the user may still be typing

            // One account failing doesn't hide the other's mail.
            assertEquals(listOf(bob.id), viewModel.server.first { it.errors.isNotEmpty() && !it.isRunning }.errors.keys.map { it.id })
            assertEquals(setOf("cached", "old"), viewModel.found.first { it.mails.size == 2 }.mails.map { it.id.value }.toSet())

            outlookWorks = true
            viewModel.submit()
            assertEquals(4, viewModel.found.first { it.mails.size > 2 }.mails.size)
            assertEquals(emptyMap(), viewModel.server.first { !it.isRunning }.errors)

            viewModel.setText("")
            assertEquals(emptyList(), viewModel.found.first { it.terms.isEmpty() }.mails)
            assertFalse(viewModel.server.first { it.terms.isEmpty() }.isRunning)
        }
    }

    @Test
    fun onlyTheListsFoldersAreSearched() = runBlocking {
        withTimeout(20_000) {
            save("inbox", "big")
            save("sent", "big", folder = Folder.SENT)
            save("bob's", "big", user = bob)
            server.respond = gmail()
            suspend fun found(route: Route.MailList): Set<String> {
                val viewModel = viewModel(route)
                viewModel.setText("big")
                return viewModel.found.first { it.mails.isNotEmpty() }.mails.map { it.id.value }.toSet()
            }
            assertEquals(setOf("inbox", "bob's"), found(Route.CustomFolderRoute("inboxes")))
            assertEquals(setOf("inbox", "sent", "bob's"), found(Route.CustomFolderRoute("sent too")))

            server.requests.clear()
            val viewModel = viewModel(Route.MailsRoute(alice.id, Folder.SENT))
            viewModel.setText("big")
            viewModel.submit()
            assertEquals(listOf("sent"), viewModel.found.first { it.mails.isNotEmpty() }.mails.map { it.id.value })
            viewModel.server.first { it.terms.isNotEmpty() && !it.isRunning }
            assertTrue(server.requests.any { "labelIds=SENT" in it.query })
        }
    }

    /** Also when it was in the inbox at the last sync. */
    @Test
    fun mailFoundInSpamIsTreatedAsSpam() = runBlocking {
        save("old", "big")
        server.respond = gmail("old")
        val page = sync.search(alice, Folder.SPAM, listOf("big"), null)
        assertTrue("labelIds=SPAM&includeSpamTrash=true" in server.requests.first().query)

        val spam = FolderSource(alice.id, Folder.SPAM)
        val found = mails.search(listOf(spam), listOf("big"), mapOf(spam to page.ids), 100).first().single()
        assertEquals(Folder.FOUND_SPAM, found.folder)
        assertTrue(found.mayBeFake)
    }

    /** Otherwise it could be moved there again, which would only lose it from the list. */
    @Test
    fun mailFoundInTheTrashIsKnownToBeThere() = runBlocking {
        server.respond = gmail("old")
        val page = sync.search(alice, Folder.TRASH, listOf("big"), null)
        val trash = FolderSource(alice.id, Folder.TRASH)
        assertTrue(mails.search(listOf(trash), listOf("big"), mapOf(trash to page.ids), 100).first().single().isInTrash)
    }

    /** Mail sent to yourself is in the inbox and sent mail. */
    @Test
    fun mailInTwoFoldersDoesntEndTheListEarly() = runBlocking {
        withTimeout(20_000) {
            for (folder in listOf(Folder.INBOX, Folder.SENT)) mails.saveMails(alice.id, List(300) {
                Mail(alice.id, MailId("m$it"), "", emptyList(), "big", receivedAtEpochMillis = it.toLong(), folder = folder)
            })
            val viewModel = viewModel(Route.CustomFolderRoute("sent too"))
            viewModel.setText("big")
            assertEquals(100, viewModel.found.first { it.mails.isNotEmpty() }.mails.size)
            viewModel.loadMore()
            assertEquals(200, viewModel.found.first { it.mails.size > 100 }.mails.size)
            viewModel.loadMore()
            assertEquals(300, viewModel.found.first { it.mails.size > 200 }.mails.size)
        }
    }

    @Test
    fun hugeTextIsCutShort() = runBlocking {
        assertEquals(emptySet(), cached("x".repeat(100_000)))
    }

    @Test
    fun theNextPageComesWhenAskedFor() = runBlocking {
        withTimeout(20_000) {
            server.respond = {
                (if ("pageToken=2" in it.query) gmail("second") else gmail("first", next = "2"))(it)
            }
            val viewModel = viewModel(Route.MailsRoute(alice.id, Folder.INBOX))
            viewModel.setText("subject")
            viewModel.submit()
            viewModel.server.first { it.ids.isNotEmpty() && !it.isRunning }
            assertEquals(1, viewModel.found.first { it.mails.isNotEmpty() }.mails.size)

            viewModel.loadMore()
            assertEquals(2, viewModel.found.first { it.mails.size > 1 }.mails.size)
            viewModel.server.first { !it.isRunning }
            assertEquals(2, server.requests.count { it.path.endsWith("/messages") })
        }
    }
}
