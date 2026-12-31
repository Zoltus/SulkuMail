package fi.sulku.sulkumail.data.remote

import fi.sulku.sulkumail.data.model.MAX_FILES_SIZE
import fi.sulku.sulkumail.data.model.OutgoingFile
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.mimeType
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.size
import io.github.vinceglb.filekit.source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.io.Buffer
import kotlinx.io.EOFException
import kotlinx.io.buffered
import kotlinx.io.readByteArray

/** Looks up what's needed to attach [file]. Throws [MailApiException] when it can't be read, e.g. a folder. */
internal suspend fun outgoingFile(file: PlatformFile): OutgoingFile = withContext(Dispatchers.IO) {
    val name = file.name.withoutControls().ifEmpty { "attachment" }
    reading(name) {
        // Attached mails and other parts with parts of their own can't be sent as base64, so they go as plain files.
        val mimeType = runCatching { file.mimeType() }.getOrNull()?.let { "${it.primaryType}/${it.subtype}" }
            ?.takeIf { fileType.matches(it) } ?: "application/octet-stream"
        OutgoingFile(file, name, mimeType, size = file.size().takeIf { it >= 0 } ?: file.countBytes())
    }
}

private val fileType = Regex("""(?!message/|multipart/)[A-Za-z0-9.+_-]+/[A-Za-z0-9.+_-]+""", RegexOption.IGNORE_CASE)

/** Some Android apps don't tell the size of their files. Stops once it's more than can be sent. */
private fun PlatformFile.countBytes(): Long = source().use { source ->
    val buffer = Buffer()
    var size = 0L
    while (size <= MAX_FILES_SIZE) {
        val read = source.readAtMostTo(buffer, 64 * 1024)
        if (read < 0) break
        size += read
        buffer.clear()
    }
    size
}

/**
 * Hands the file to [use] in pieces of [pieceSize] bytes, only the last one smaller, so a big file is never in memory
 * whole. Throws [MailApiException] when it can't be read or isn't as long anymore as when it was chosen.
 */
internal suspend fun OutgoingFile.readPieces(pieceSize: Int, use: suspend (ByteArray) -> Unit) = withContext(Dispatchers.IO) {
    reading(name) { file.source().buffered() }.use { source ->
        var left = size
        while (left > 0) {
            val piece = reading(name) { source.readByteArray(minOf(left, pieceSize.toLong()).toInt()) }
            left -= piece.size
            use(piece)
        }
        if (!reading(name) { source.exhausted() }) throw hasChanged(name)
    }
}

/** For a file that's small enough to be in memory. */
internal suspend fun OutgoingFile.readWhole(): ByteArray {
    var bytes = ByteArray(0)
    readPieces(maxOf(size.toInt(), 1)) { bytes = it }
    return bytes
}

private fun <T> reading(name: String, read: () -> T): T = try {
    read()
} catch (_: EOFException) {
    throw hasChanged(name)
} catch (e: Exception) {
    throw MailApiException("\"$name\" can't be read. It may be a folder, or have been moved or deleted.", e)
}

private fun hasChanged(name: String) =
    MailApiException("\"$name\" has changed since you attached it, so nothing was sent. Remove it and attach it again.")
