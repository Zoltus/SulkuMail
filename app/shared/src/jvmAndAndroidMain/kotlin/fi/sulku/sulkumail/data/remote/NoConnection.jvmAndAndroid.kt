package fi.sulku.sulkumail.data.remote

import io.ktor.client.network.sockets.ConnectTimeoutException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException

// On Android, Ktor also throws ConnectTimeoutException, a ConnectException, when the answer doesn't come in time.
internal actual fun Throwable.isNoConnection(): Boolean =
    this is ConnectException && this !is ConnectTimeoutException || this is UnknownHostException || this is NoRouteToHostException
