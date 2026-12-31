package fi.sulku.sulkumail.data.remote.gmail

import fi.sulku.sulkumail.data.model.MailAddress
import fi.sulku.sulkumail.data.model.OutgoingFile
import fi.sulku.sulkumail.data.model.OutgoingMail
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.remote.MailApiException
import fi.sulku.sulkumail.data.remote.readPieces
import fi.sulku.sulkumail.data.remote.withoutControls
import io.ktor.http.ContentType
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import kotlin.concurrent.Volatile
import kotlin.io.encoding.Base64
import kotlin.uuid.Uuid

/** [mail] without its files, in the format mail travels in (RFC 5322). Gmail adds the date and the message ID. */
internal fun mimeMessage(user: User, mail: OutgoingMail): String = mimeHeaders(user, mail) + mimeText(mail.body)

/** [mail] and its files (RFC 2046). They're read while it's uploaded, so they're never in memory whole. */
internal class MimeUpload(user: User, mail: OutgoingMail) : OutgoingContent.WriteChannelContent() {
    private val boundary = "=_${Uuid.random()}"
    private val start = buildString {
        append(mimeHeaders(user, mail))
        header("Content-Type", "multipart/mixed; boundary=\"$boundary\"")
        append("\r\n--$boundary\r\n")
        append(mimeText(mail.body))
    }.encodeToByteArray()
    private val files = mail.files.map { it to "--$boundary\r\n${fileHeaders(it)}".encodeToByteArray() }
    private val end = "--$boundary--\r\n".encodeToByteArray()

    override val contentType = ContentType("message", "rfc822")
    override val contentLength: Long =
        start.size + files.sumOf { (file, headers) -> headers.size + encodedSize(file.size) } + end.size

    /** Why the upload was cut short, if a file couldn't be read. The request itself fails with some other error then. */
    @Volatile
    var fileError: MailApiException? = null
        private set

    override suspend fun writeTo(channel: ByteWriteChannel) {
        channel.writeFully(start)
        for ((file, headers) in files) {
            channel.writeFully(headers)
            try {
                file.readPieces(LINES * BYTES_PER_LINE) {
                    channel.writeFully(Base64.Mime.encodeToByteArray(it))
                    channel.writeFully(lineEnd)
                }
            } catch (e: MailApiException) {
                fileError = e
                throw e
            }
        }
        channel.writeFully(end)
    }

    private companion object {
        /** Makes the 76 characters of an encoded line. */
        const val BYTES_PER_LINE = 57
        const val LINES = 1024
        val lineEnd = "\r\n".encodeToByteArray()

        fun encodedSize(size: Long) = (size + 2) / 3 * 4 + (size + BYTES_PER_LINE - 1) / BYTES_PER_LINE * lineEnd.size
    }
}

private fun fileHeaders(file: OutgoingFile) = buildString {
    header("Content-Type", file.mimeType)
    header("Content-Disposition", "attachment;\r\n ${fileNameParameter(file.name)}")
    header("Content-Transfer-Encoding", "base64")
    append("\r\n")
}

/** Other than plain ASCII goes percent-encoded, and a long name in numbered pieces (RFC 2231). */
private fun fileNameParameter(name: String): String {
    val line = name.withoutControls()
    if (isPlain(line) && line.length <= 60 && line.none { it in "\"\\" }) return "filename=\"$line\""
    val pieces = utf8Pieces(line, 20).map { piece ->
        piece.joinToString("") { byte ->
            val char = byte.toInt().toChar()
            if (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char in "._-") char.toString()
            else "%" + byte.toHexString(HexFormat.UpperCase)
        }
    }
    if (pieces.size == 1) return "filename*=UTF-8''${pieces.single()}"
    return pieces.withIndex().joinToString(";\r\n ") { (i, piece) -> "filename*$i*=${if (i == 0) "UTF-8''" else ""}$piece" }
}

private fun mimeHeaders(user: User, mail: OutgoingMail) = buildString {
    header("From", encodeAddress(MailAddress(user.email, user.name)))
    for ((name, addresses) in listOf("To" to mail.to, "Cc" to mail.cc, "Bcc" to mail.bcc)) {
        // Each on its own line: a line can't be longer than 998 characters.
        if (addresses.isNotEmpty()) header(name, addresses.joinToString(",\r\n ") { encodeAddress(it) })
    }
    header("Subject", encodeText(mail.subject))
    header("MIME-Version", "1.0")
}

private fun mimeText(text: String) = buildString {
    header("Content-Type", "text/plain; charset=UTF-8")
    header("Content-Transfer-Encoding", "base64")
    append("\r\n")
    append(Base64.Mime.encode(text.replace(lineBreak, "\r\n").encodeToByteArray()))
    append("\r\n")
}

private fun StringBuilder.header(name: String, value: String) {
    append(name).append(": ").append(value).append("\r\n")
}

private fun encodeAddress(address: MailAddress): String {
    val name = address.name.withoutControls()
    return when {
        name.isEmpty() || name == address.email -> address.email
        isPlain(name) -> "\"${name.replace("\\", "\\\\").replace("\"", "\\\"")}\"\r\n <${address.email}>"
        else -> "${encodeText(name)}\r\n <${address.email}>"
    }
}

/** Header text. Other than plain ASCII goes in base64 pieces of whole characters, one per line (RFC 2047). */
internal fun encodeText(text: String): String {
    val line = text.withoutControls()
    if (isPlain(line)) return line
    return utf8Pieces(line, MAX_ENCODED_BYTES).joinToString("\r\n ") { "=?UTF-8?B?${Base64.encode(it)}?=" }
}

/** Splits [text] in pieces of at most [size] bytes, between characters. */
private fun utf8Pieces(text: String, size: Int): List<ByteArray> {
    val bytes = text.encodeToByteArray()
    var start = 0
    return buildList {
        while (start < bytes.size) {
            var end = minOf(start + size, bytes.size)
            while (end < bytes.size && bytes[end].toInt() and 0xC0 == 0x80) end-- // in the middle of a character
            add(bytes.copyOfRange(start, end))
            start = end
        }
    }
}

/** `=?` would be read as the start of an encoded piece. */
private fun isPlain(text: String) = text.length <= MAX_PLAIN && text.all { it in ' '..'~' } && "=?" !in text

/** Lines with an encoded piece can have 76 characters, the header's name included. */
private const val MAX_ENCODED_BYTES = 39
private const val MAX_PLAIN = 450 // Even with every character escaped, it's within a line's 998.

private val lineBreak = Regex("\r\n|\r|\n")
