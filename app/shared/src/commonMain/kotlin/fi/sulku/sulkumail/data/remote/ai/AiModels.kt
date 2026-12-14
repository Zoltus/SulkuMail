package fi.sulku.sulkumail.data.remote.ai

import kotlinx.serialization.Serializable

// JSON shapes of the OpenAI chat completions API, only the fields the app uses.

@Serializable
internal class ChatRequest(val model: String, val messages: List<ChatMessage>)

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
