package fi.sulku.hytale.sulkumail.data.model

import kotlinx.serialization.Serializable

/** A downloaded message body: plain [text] (search, previews), [html] when the mail has it, and [attachments]. */
data class MailContent(
    val text: String,
    val html: String? = null,
    val attachments: List<Attachment> = emptyList(),
)

/** An attachment's details; the file itself is downloaded when it's saved. */
@Serializable
data class Attachment(val id: String, val name: String, val mimeType: String, val size: Long)
