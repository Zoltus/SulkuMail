package fi.sulku.sulkumail.data.remote.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// JSON shapes of the OpenAI chat completions API, only the fields the app uses.

@Serializable
internal data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    /** "none" skips a reasoning model's thinking step; left out (null) when the server rejects it. */
    @SerialName("reasoning_effort") val reasoningEffort: String? = null,
)

@Serializable
internal class ChatMessage(val role: String, val content: String? = null)

@Serializable
internal class ChatResponse(val choices: List<ChatChoice> = emptyList())

@Serializable
internal class ChatChoice(val message: ChatMessage? = null)

/** Error body, e.g. `{"error": {"message": "model 'x' not found"}}`. */
@Serializable
internal class ChatError(val error: ChatErrorDetail? = null)

@Serializable
internal class ChatErrorDetail(val message: String? = null)
