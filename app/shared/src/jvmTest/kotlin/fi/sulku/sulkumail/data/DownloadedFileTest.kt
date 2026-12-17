package fi.sulku.sulkumail.data

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.write
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.attribute.UserDefinedFileAttributeView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DownloadedFileTest {
    @Test
    fun windowsKnowsTheFileCameFromTheInternet() = runBlocking {
        if (!System.getProperty("os.name").startsWith("Windows")) return@runBlocking
        val file = File.createTempFile("attachment", ".exe")
        try {
            PlatformFile(file).write("content".encodeToByteArray())
            val marks = Files.getFileAttributeView(file.toPath(), UserDefinedFileAttributeView::class.java)
            assertEquals(emptyList(), marks.list())

            PlatformFile(file).markAsDownloaded()

            val mark = ByteBuffer.allocate(marks.size("Zone.Identifier"))
            marks.read("Zone.Identifier", mark)
            assertTrue("ZoneId=3" in mark.array().decodeToString())
            assertEquals("content", file.readText())
        } finally {
            file.delete()
        }
    }
}
