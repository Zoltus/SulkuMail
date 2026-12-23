package fi.sulku.sulkumail.data.model

import io.ktor.http.URLProtocol
import io.ktor.http.Url
import kotlinx.serialization.Serializable

/**
 * The user's own AI server, spoken to with the OpenAI chat completions API: Ollama and LM Studio
 * on the user's machine, or hosted services like OpenAI, OpenRouter and Groq. Nothing goes
 * through a SulkuMail server.
 */
@Serializable
data class AiSettings(
    /** While off, nothing about AI shows but the switch in Settings. */
    val isEnabled: Boolean = false,
    /** Up to the API version, e.g. `http://localhost:11434/v1`; `/chat/completions` is added. */
    val baseUrl: String = "http://localhost:11434/v1",
    val model: String = "qwen3.5:4b",
    /** Empty for local servers, which don't need one. */
    val apiKey: String = "",
    /** How mail is summarized; the user can write their own. */
    val summaryInstructions: String = DEFAULT_SUMMARY_INSTRUCTIONS,
)

/** Whether mail and the API key would cross a network readable by others. This computer itself is fine. */
fun isUnencryptedServer(baseUrl: String): Boolean {
    val url = runCatching { Url(baseUrl.trim()) }.getOrNull() ?: return false
    val host = url.host.trim('[', ']')
    val isThisComputer = host == "localhost" || host == "::1" || ipv4Loopback.matches(host)
    return url.protocol == URLProtocol.HTTP && !isThisComputer && baseUrl.trim().startsWith("http:", ignoreCase = true)
}

private val ipv4Loopback = Regex("""127(\.\d{1,3}){3}""")

const val DEFAULT_SUMMARY_INSTRUCTIONS =
    "Summarize the email in 1 to 3 short sentences, in the email's own language. " +
        "Mention anything the reader is asked to do, and any dates or deadlines. Write only the summary."
