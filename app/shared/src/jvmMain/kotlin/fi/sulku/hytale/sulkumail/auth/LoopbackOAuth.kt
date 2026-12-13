package fi.sulku.hytale.sulkumail.auth

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.submitForm
import io.ktor.http.Parameters
import io.ktor.http.URLBuilder
import io.ktor.http.parameters
import io.ktor.http.parseQueryString
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.awt.Desktop
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.io.encoding.Base64
import kotlin.time.Duration.Companion.minutes

/** An OAuth 2.0 public client (authorization code flow with PKCE). */
internal class OAuthClient(
    val authorizeUrl: String,
    val tokenUrl: String,
    val clientId: String,
    /** Google desktop clients need it; it isn't confidential for installed apps. */
    val clientSecret: String? = null,
    val scopes: List<String>,
    /** Loopback host registered with the provider: `127.0.0.1` for Google, `localhost` for Microsoft. */
    val redirectHost: String,
    val extraParams: Map<String, String> = emptyMap(),
)

@Serializable
internal class TokenResponse(
    @SerialName("id_token") val idToken: String,
    @SerialName("refresh_token") val refreshToken: String? = null,
)

/**
 * Desktop sign-in (RFC 8252): opens the system browser, receives the redirect on a one-shot local
 * server and exchanges the code for tokens. Returns null if the user declines.
 */
internal suspend fun HttpClient.browserSignIn(client: OAuthClient): TokenResponse? =
    withContext(Dispatchers.IO) { loopbackSignIn(client) }

private suspend fun HttpClient.loopbackSignIn(client: OAuthClient): TokenResponse? {
    // PKCE: only this process knows the verifier, so an intercepted code is useless to anyone else.
    val verifier = randomUrlSafe(64)
    val challenge = base64Url.encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
    val state = randomUrlSafe(24)

    val redirect = CompletableDeferred<Parameters>()
    val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    server.createContext("/") { exchange ->
        val query = parseQueryString(exchange.requestURI.rawQuery.orEmpty())
        val page = "<h3 style=\"font-family:sans-serif\">You can close this tab and return to SulkuMail.</h3>".toByteArray()
        exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
        exchange.sendResponseHeaders(200, page.size.toLong())
        exchange.responseBody.use { it.write(page) }
        // Only the provider's redirect carries our state; ignore anything else (favicon, other programs).
        if (query["state"] == state) redirect.complete(query)
    }
    server.start()
    try {
        val redirectUri = "http://${client.redirectHost}:${server.address.port}"
        val url = URLBuilder(client.authorizeUrl).apply {
            parameters.append("client_id", client.clientId)
            parameters.append("redirect_uri", redirectUri)
            parameters.append("response_type", "code")
            parameters.append("scope", client.scopes.joinToString(" "))
            parameters.append("state", state)
            parameters.append("code_challenge", challenge)
            parameters.append("code_challenge_method", "S256")
            client.extraParams.forEach { (key, value) -> parameters.append(key, value) }
        }.buildString()
        Desktop.getDesktop().browse(URI(url))

        // Not withTimeout: its exception is a CancellationException, which would hide the error.
        val query = withTimeoutOrNull(5.minutes) { redirect.await() } ?: error("Sign-in timed out. Try again.")
        query["error"]?.let { error ->
            if (error == "access_denied") return null
            error(query["error_description"] ?: error)
        }
        // A failed request throws (expectSuccess), with the provider's error text in the message.
        return submitForm(client.tokenUrl, parameters {
            append("client_id", client.clientId)
            client.clientSecret?.let { append("client_secret", it) }
            append("grant_type", "authorization_code")
            append("code", query["code"] ?: error("Sign-in response had no code"))
            append("redirect_uri", redirectUri)
            append("code_verifier", verifier)
        }).body()
    } finally {
        server.stop(0)
    }
}

private val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

private fun randomUrlSafe(byteCount: Int): String =
    base64Url.encode(ByteArray(byteCount).also(SecureRandom()::nextBytes))
