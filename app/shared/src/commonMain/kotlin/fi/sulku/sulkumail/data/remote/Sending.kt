package fi.sulku.sulkumail.data.remote

import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.statement.HttpResponse
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Runs the [request] that sends a mail, only once: after a failure nobody knows if the mail was sent, a new
 * try could send it again. The message says so then. Not reaching the service at all is thrown as it is.
 */
internal suspend fun sendOnce(request: suspend () -> HttpResponse) {
    try {
        val _ = request()
    } catch (e: MailApiException) { // An attached file couldn't be read.
        throw e
    } catch (e: ResponseException) {
        throw e.toSendException()
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        throw if (e.isNoConnection()) e else maybeSent(e)
    }
}

private suspend fun ResponseException.toSendException(): MailApiException = when (response.status.value) {
    400 -> MailApiException("The mail service refused this mail. Check the addresses.", this)
    403 if !isRateLimit() -> MailApiException(
        "This account isn't allowed to send mail. Add it again in Manage accounts and allow sending. " +
            "If that doesn't help, sign in to it in a browser: the mail service may ask you to confirm something.",
        this,
    )
    413 -> MailApiException("The mail is too big to send.", this)
    in 500..599 -> maybeSent(this)
    else -> toMailApiException()
}

private fun maybeSent(cause: Exception) = MailApiException(
    "Something went wrong while sending, so the mail may have been sent or not. Check the Sent folder before trying again.",
    cause,
    mayBeSent = true,
)

/**
 * Longer than the usual limit: giving up early would leave it unclear whether the mail was sent. A request
 * with [bytes] of files has time for a connection of only 200 kbit/s.
 */
internal fun HttpRequestBuilder.allowSlowSending(bytes: Long = 0) = timeout {
    requestTimeoutMillis = 60_000 + bytes / 25
    socketTimeoutMillis = 120_000
}

/** Whether a request failed before it got to the server, because there's no connection. */
internal expect fun Throwable.isNoConnection(): Boolean

/** On one line: a line break would end a mail's header, and what follows would become a new one. */
internal fun String.withoutControls(): String = replace(controls, " ").trim()

private val controls = Regex("""[\u0000-\u001F\u007F-\u009F\u2028\u2029]+""")
