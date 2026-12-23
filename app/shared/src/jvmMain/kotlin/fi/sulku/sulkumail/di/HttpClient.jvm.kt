package fi.sulku.sulkumail.di

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.java.Java
import io.ktor.client.plugins.HttpTimeout
import java.net.http.HttpClient.Version

internal actual fun platformHttpClient(configure: HttpClientConfig<*>.() -> Unit): HttpClient {
    // Connections die silently when the computer sleeps or changes network, and a request on a dead one hangs until
    // its time limit. So unused ones close after 5 seconds, not 30, and it's HTTP/1.1: HTTP/2 stays on a dead one.
    System.setProperty("jdk.httpclient.keepalive.timeout", "5")
    return HttpClient(Java) {
        engine { protocolVersion = Version.HTTP_1_1 }
        configure()
        install(HttpTimeout) { requestTimeoutMillis = 15_000 } // Java has no limit of its own.
    }
}
