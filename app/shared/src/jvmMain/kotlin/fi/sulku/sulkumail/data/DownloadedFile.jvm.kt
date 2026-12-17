package fi.sulku.sulkumail.data

import io.github.vinceglb.filekit.PlatformFile
import java.nio.file.Files
import java.nio.file.attribute.UserDefinedFileAttributeView
import kotlin.time.Clock

/**
 * Windows then shows SmartScreen for programs and opens Office files in Protected View; macOS runs
 * Gatekeeper. Linux has no such mark. Drives that can't store it (FAT) are skipped.
 */
actual fun PlatformFile.markAsDownloaded() {
    val os = System.getProperty("os.name").lowercase()
    val (name, value) = when {
        os.startsWith("windows") -> "Zone.Identifier" to "[ZoneTransfer]\r\nZoneId=3\r\n"
        os.startsWith("mac") -> "com.apple.quarantine" to "0081;${Clock.System.now().epochSeconds.toString(16)};SulkuMail;"
        else -> return
    }
    runCatching {
        Files.getFileAttributeView(file.toPath(), UserDefinedFileAttributeView::class.java)
            ?.write(name, Charsets.UTF_8.encode(value))
    }
}
