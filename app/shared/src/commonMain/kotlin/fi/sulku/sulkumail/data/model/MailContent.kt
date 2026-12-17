package fi.sulku.sulkumail.data.model

import kotlinx.serialization.Serializable

/** A downloaded message body: plain [text] (search, previews), [html] when the mail has it, and [attachments]. */
data class MailContent(
    val text: String,
    val html: String? = null,
    val attachments: List<Attachment> = emptyList(),
)

/** An attachment's details; the file itself is downloaded when it's saved. */
@Serializable
data class Attachment(val id: String, val name: String, val mimeType: String, val size: Long) {
    /**
     * [name] as a safe file name. The sender chooses it, so it could hold a path or invisible
     * characters that make `report[U+202E]fdp.exe` look like a PDF, or enough spaces to push the
     * `.exe` out of sight.
     */
    val fileName: String
        get() = name.replace(unsafeInFileNames, "_").replace(spaces, " ").trim(' ', '.').ifEmpty { "attachment" }
}

private val spaces = Regex("""[ \u00A0\u2000-\u200A\u3000]+""")
private val unsafeInFileNames = Regex("""[\\/:*?"<>|\u0000-\u001F\u007F\u200B-\u200F\u202A-\u202E\u2066-\u2069]""")
