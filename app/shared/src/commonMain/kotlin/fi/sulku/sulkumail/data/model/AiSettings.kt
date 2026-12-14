package fi.sulku.sulkumail.data.model

import kotlinx.serialization.Serializable

/**
 * The user's own AI server, spoken to with the OpenAI chat completions API: Ollama and LM Studio
 * on the user's machine, or hosted services like OpenAI, OpenRouter and Groq. Nothing goes
 * through a SulkuMail server.
 */
@Serializable
data class AiSettings(
    /** Up to the API version, e.g. `http://localhost:11434/v1`; `/chat/completions` is added. */
    val baseUrl: String = "http://localhost:11434/v1",
    val model: String = "qwen3.5:4b",
    /** Empty for local servers, which don't need one. */
    val apiKey: String = "",
)
