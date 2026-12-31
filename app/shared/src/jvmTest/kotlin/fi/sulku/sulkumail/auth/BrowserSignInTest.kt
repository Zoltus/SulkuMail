package fi.sulku.sulkumail.auth

import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.data.FakeMailServer
import io.ktor.http.Parameters
import io.ktor.http.Url
import io.ktor.http.parametersOf
import io.ktor.http.parseQueryString
import kotlinx.coroutines.runBlocking
import java.security.MessageDigest
import kotlin.io.encoding.Base64
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrowserSignInTest {
    private val directory = createTempDirectory("sulkumail-test-").toFile()
    private val server = FakeMailServer()
    private val client = OAuthClient(MailProvider.OUTLOOK, "client")
    private val signIn = BrowserSignIn(client, "msauth.app://auth")
    private val asked = Url(signIn.url).parameters
    private val base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    @AfterTest
    fun tearDown() {
        server.close()
        directory.deleteRecursively()
    }

    /** The provider's answer to [signIn]. */
    private fun answer(vararg values: Pair<String, String>): Parameters =
        parametersOf(*(values.toList() + ("state" to asked["state"]!!)).map { (key, value) -> key to listOf(value) }.toTypedArray())

    @Test
    fun theCodeIsExchangedByWhoeverAskedForIt() = runBlocking {
        assertTrue(signIn.url.startsWith("https://login.microsoftonline.com/common/oauth2/v2.0/authorize?"))
        assertEquals("msauth.app://auth", asked["redirect_uri"])
        val scopes = asked["scope"]!!.split(" ")
        assertTrue(scopes.containsAll(MailProvider.OUTLOOK.signInScopes + "offline_access"))

        server.respond = { 200 to """{"access_token":"access","refresh_token":"refresh"}""" }
        assertEquals("refresh", signIn.finish(server.http, answer("code" to "4/0A+b"))?.refreshToken)

        val sent = parseQueryString(server.requests.single().body)
        assertEquals("4/0A+b", sent["code"])
        assertEquals("msauth.app://auth", sent["redirect_uri"])
        assertNull(sent["client_secret"])
        val challenge = base64.encode(MessageDigest.getInstance("SHA-256").digest(sent["code_verifier"]!!.toByteArray()))
        assertEquals(challenge, asked["code_challenge"])
        assertEquals("S256", asked["code_challenge_method"])
    }

    @Test
    fun onlyAnAnswerToThisSignInIsAccepted() = runBlocking<Unit> {
        val others = parametersOf("code" to listOf("stolen"), "state" to listOf(Url(BrowserSignIn(client, "msauth.app://auth").url).parameters["state"]!!))
        assertFailsWith<IllegalStateException> { signIn.finish(server.http, others) }
        assertFailsWith<IllegalStateException> { signIn.finish(server.http, parametersOf("code", "stolen")) }
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun decliningIsNotAnError() = runBlocking {
        assertNull(signIn.finish(server.http, answer("error" to "access_denied", "error_description" to "Declined")))
        val error = assertFailsWith<IllegalStateException> {
            signIn.finish(server.http, answer("error" to "server_error", "error_description" to "Try later"))
        }
        assertEquals("Try later", error.message)
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun aNewAccountKeepsItsRefreshToken() = runBlocking {
        val tokens = object : OAuthAccessTokens(server.http, KSafe(fileName = "browsersignintest", baseDir = directory)) {
            override fun endpoint(provider: MailProvider) = client.endpoint
        }
        val claims = base64.encode("""{"sub":"1","oid":"bob","email":"bob@example.com","name":"Bob"}""".toByteArray())
        val user = BrowserAuthProvider(MailProvider.OUTLOOK, tokens) {
            TokenResponse("access", refreshToken = "refresh", idToken = "header.$claims.signature")
        }.signIn()!!
        assertEquals("bob@example.com", user.email)

        server.respond = { 200 to """{"access_token":"new"}""" }
        assertEquals("new", tokens.getOrNull(user))
        assertEquals("refresh", parseQueryString(server.requests.single().body)["refresh_token"])

        assertNull(BrowserAuthProvider(MailProvider.OUTLOOK, tokens) { null }.signIn())
    }
}
