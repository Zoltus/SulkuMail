package fi.sulku.sulkumail.data

import com.sun.net.httpserver.HttpServer
import fi.sulku.sulkumail.di.AppModule
import io.ktor.client.HttpClient
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.URLProtocol
import java.net.InetSocketAddress
import java.net.URLDecoder

class FakeRequest(
    val method: String,
    val path: String,
    val query: String,
    val body: String,
    val contentLength: String?,
    val authorization: String?,
    val contentRange: String?,
)

/** A local stand-in for Gmail and Graph. [http] is the app's own client with every request sent here. */
class FakeMailServer : AutoCloseable {
    val requests: MutableList<FakeRequest> = java.util.Collections.synchronizedList(mutableListOf())

    /** The app's side of every connection it made. */
    val connections: MutableSet<InetSocketAddress> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** The status and JSON to answer a request with. The status [BREAK] closes the connection without an answer. */
    var respond: (FakeRequest) -> Pair<Int, String> = { 200 to "" }

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val request = FakeRequest(
                method = exchange.requestMethod,
                path = exchange.requestURI.path,
                query = URLDecoder.decode(exchange.requestURI.rawQuery.orEmpty(), "UTF-8"),
                body = exchange.requestBody.readBytes().decodeToString(),
                contentLength = exchange.requestHeaders.getFirst("Content-Length"),
                authorization = exchange.requestHeaders.getFirst("Authorization"),
                contentRange = exchange.requestHeaders.getFirst("Content-Range"),
            )
            requests += request
            connections += exchange.remoteAddress
            val (status, json) = respond(request)
            if (status == BREAK) return@createContext exchange.close()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(status, if (json.isEmpty()) -1 else json.encodeToByteArray().size.toLong())
            if (json.isNotEmpty()) exchange.responseBody.write(json.encodeToByteArray())
            exchange.close()
        }
        start()
    }

    val http: HttpClient = AppModule().httpClient().config {
        install(createClientPlugin("LocalServer") {
            onRequest { request, _ ->
                request.url.protocol = URLProtocol.HTTP
                request.url.host = "127.0.0.1"
                request.url.port = server.address.port
            }
        })
    }

    /** From now on nothing answers, like without a connection. */
    fun stop() = server.stop(0)

    override fun close() {
        http.close()
        stop()
    }

    companion object {
        const val BREAK = -1
    }
}
