package fi.sulku.sulkumail.auth

import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.data.FakeMailServer
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import kotlinx.coroutines.runBlocking
import java.net.URLDecoder
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OAuthAccessTokensTest {
    private val directory = createTempDirectory("sulkumail-test-").toFile()
    private val server = FakeMailServer()
    private val tokens = object : OAuthAccessTokens(server.http, KSafe(fileName = "oauthaccesstokenstest", baseDir = directory)) {
        override fun endpoint(provider: MailProvider) = TokenEndpoint(provider.tokenUrl, "client", scopes = provider.signInScopes)
    }
    private val bob = User(UserId("OUTLOOK:bob"), MailProvider.OUTLOOK, "bob@example.com", "Bob")

    @AfterTest
    fun tearDown() {
        server.close()
        directory.deleteRecursively()
    }

    @Test
    fun anAccountThatHasNotAllowedSendingCanStillBeRead() = runBlocking {
        server.respond = {
            if ("Mail.Send" in URLDecoder.decode(it.body, "UTF-8")) 400 to """{"error":"invalid_grant"}"""
            else 200 to """{"access_token":"read"}"""
        }
        tokens.save(bob, "refresh")
        assertEquals("read", tokens.get(bob, toSend = false))
        val error = assertFailsWith<IllegalStateException> { tokens.get(bob, toSend = true) }
        assertEquals("Add bob@example.com again in Manage accounts to allow sending mail", error.message)
        assertEquals("read", tokens.get(bob, toSend = false))

        // Added again: the tokens for reading and sending are kept apart.
        server.respond = { 200 to """{"access_token":"${if ("Mail.Send" in URLDecoder.decode(it.body, "UTF-8")) "send" else "read"}"}""" }
        tokens.save(bob, "refresh")
        server.requests.clear()
        repeat(2) { assertEquals(listOf("send", "read"), listOf(tokens.get(bob, toSend = true), tokens.get(bob, toSend = false))) }
        assertEquals(2, server.requests.size)
    }
}
