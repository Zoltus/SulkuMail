package fi.sulku.sulkumail.data.model

import io.github.vinceglb.filekit.PlatformFile

/** A mail to send, as plain text. */
class OutgoingMail(
    val to: List<MailAddress>,
    val cc: List<MailAddress>,
    val bcc: List<MailAddress>,
    val subject: String,
    val body: String,
    val files: List<OutgoingFile> = emptyList(),
)

/** A file to attach, with its [size] when it was chosen. It's read only while it's sent. */
data class OutgoingFile(val file: PlatformFile, val name: String, val mimeType: String, val size: Long)

/** What the files of one mail can take together. Gmail accepts 35 MB, and files grow by a third when they're mailed. */
const val MAX_FILES_SIZE = 25L * 1024 * 1024
