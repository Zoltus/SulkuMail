package fi.sulku.sulkumail.data.remote.ai

import fi.sulku.sulkumail.data.model.AiSettings
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.timeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException
import org.koin.core.annotation.Single

/** Talks to the user's AI server with the OpenAI chat completions API (Ollama, LM Studio, OpenAI ...). */
@Single
class AiClient(private val http: HttpClient) {

    /** The model's answer to [prompt], following the [system] instructions. Throws [AiException]. */
    suspend fun complete(settings: AiSettings, system: String, prompt: String): String {
        val url = settings.baseUrl.trim().trimEnd('/') + "/chat/completions"
        val response: ChatResponse = try {
            http.post(url) {
                if (settings.apiKey.isNotBlank()) bearerAuth(settings.apiKey.trim())
                contentType(ContentType.Application.Json)
                setBody(ChatRequest(settings.model.trim(), listOf(ChatMessage("system", system), ChatMessage("user", prompt))))
                // Local models on a laptop can take a while.
                timeout { requestTimeoutMillis = 180_000 }
            }.body()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ResponseException) {
            // The server's own explanation, e.g. Ollama's "model 'llama3.2' not found".
            val reason = runCatching { e.response.body<ChatError>().error?.message }.getOrNull()
            val status = e.response.status.value
            throw AiException(
                when {
                    status == 401 || status == 403 -> "The AI server rejected the API key."
                    status == 404 && reason != null -> "$reason. Check the model name (ollama list shows them)."
                    status == 404 -> "Nothing found at ${settings.baseUrl}. Check the address; for Ollama it ends in /v1."
                    status == 429 -> "Too many requests to the AI server. Try again in a moment."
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
}

/** An AI request failed. [message] is meant for the user. */
class AiException(message: String, cause: Throwable? = null) : Exception(message, cause)
