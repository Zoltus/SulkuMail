package fi.sulku.sulkumail.auth

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.http.Parameters
import io.ktor.http.parseQueryString
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.awt.Desktop
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import kotlin.time.Duration.Companion.minutes

/** The address registered with the provider for this computer. */
private val MailProvider.redirectHost
    get() = when (this) {
        MailProvider.GOOGLE -> "127.0.0.1"
        MailProvider.OUTLOOK -> "localhost"
    }

/**
 * Desktop sign-in (RFC 8252): opens the system browser, receives the redirect on a one-shot local
 * server and exchanges the code for tokens. Returns null if the user declines.
 */
internal suspend fun HttpClient.loopbackSignIn(client: OAuthClient): TokenResponse? = withContext(Dispatchers.IO) {
    val redirect = CompletableDeferred<Parameters>()
    val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    val signIn = BrowserSignIn(client, redirectUri = "http://${client.provider.redirectHost}:${server.address.port}")
    server.createContext("/") { exchange ->
        val query = parseQueryString(exchange.requestURI.rawQuery.orEmpty())
        val page = "<h3 style=\"font-family:sans-serif\">You can close this tab and return to SulkuMail.</h3>".toByteArray()
        exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
        exchange.sendResponseHeaders(200, page.size.toLong())
        exchange.responseBody.use { it.write(page) }
        // Ignores anything but the provider's redirect (favicon, other programs).
        if (signIn.isAnswer(query)) redirect.complete(query)
    }
    server.start()
    try {
        Desktop.getDesktop().browse(URI(signIn.url))
        // Not withTimeout: its exception is a CancellationException, which would hide the error.
        val answer = withTimeoutOrNull(5.minutes) { redirect.await() } ?: error("Sign-in timed out. Try again.")
        signIn.finish(this@loopbackSignIn, answer)
    } finally {
        server.stop(0)
    }
}
