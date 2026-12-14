package fi.sulku.sulkumail.data.remote.ai

import fi.sulku.sulkumail.data.model.AiSettings
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.timeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException
import org.koin.core.annotation.Single

/** Talks to the user's AI server with the OpenAI chat completions API (Ollama, LM Studio, OpenAI ...). */
@Single
class AiClient(private val http: HttpClient) {

    /** The model's answer to [prompt], following the [system] instructions. Throws [AiException]. */
    suspend fun complete(settings: AiSettings, system: String, prompt: String): String {
        val request = ChatRequest(settings.model.trim(), listOf(ChatMessage("system", system), ChatMessage("user", prompt)))
        val response: ChatResponse = try {
            // Without the thinking step a reasoning model answers in seconds instead of a minute
            // (qwen3.5 on Ollama). Servers that don't support turning it off say 400; ask again.
            try {
                send(settings, request.copy(reasoningEffort = "none"))
            } catch (e: ClientRequestException) {
                if (e.response.status != HttpStatusCode.BadRequest) throw e
                send(settings, request)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ResponseException) {
            // The server's own explanation, e.g. Ollama's "model 'llama3.2' not found".
            val reason = runCatching { e.response.body<ChatError>().error?.message }.getOrNull()
            val status = e.response.status.value
            throw AiException(
                when (status) {
                    401, 403 -> "The AI server rejected the API key."
                    404 if reason != null -> "$reason. Check the model name (ollama list shows them)."
                    404 -> "Nothing found at ${settings.baseUrl}. Check the address; for Ollama it ends in /v1."
                    429 -> "Too many requests to the AI server. Try again in a moment."
                    else -> "The AI server failed ($status)" + (reason?.let { ": $it" } ?: ".")
                },
                e,
            )
        } catch (e: IOException) { // includes timeouts
            throw AiException("Can't reach the AI server at ${settings.baseUrl}. Is it running? (${e.message})", e)
        } catch (e: Exception) {
            throw AiException("The AI server's answer wasn't understood. Is the address right?", e)
        }
        return response.choices.firstOrNull()?.message?.content?.trim()
            ?: throw AiException("The AI server sent an empty answer.")
    }

    private suspend fun send(settings: AiSettings, request: ChatRequest): ChatResponse =
        http.post(settings.baseUrl.trim().trimEnd('/') + "/chat/completions") {
            if (settings.apiKey.isNotBlank()) bearerAuth(settings.apiKey.trim())
            contentType(ContentType.Application.Json)
            setBody(request)
            // Local models on a laptop can take a while.
            timeout { requestTimeoutMillis = 180_000 }
        }.body()
}

/** An AI request failed. [message] is meant for the user. */
class AiException(message: String, cause: Throwable? = null) : Exception(message, cause)
