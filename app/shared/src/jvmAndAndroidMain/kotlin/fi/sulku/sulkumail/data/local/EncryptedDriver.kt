package fi.sulku.sulkumail.data.local

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.RandomAccessFile

/**
 * Keeps the database file encrypted with SQLCipher, so a copy of it can't be read without the key.
 * [loadKey] runs when the database is first opened, which Room does off the main thread.
 */
internal abstract class EncryptedDriver(private val loadKey: suspend () -> ByteArray) : SQLiteDriver {
    private var key: ByteArray? = null

    @Synchronized
    override fun open(fileName: String): SQLiteConnection {
        val key = key ?: runBlocking { loadKey() }.also {
            prepare(File(fileName), it)
            key = it
        }
        return connect(fileName, key)
    }

    protected abstract fun connect(fileName: String, key: ByteArray): SQLiteConnection

    /** Writes an encrypted copy of the unencrypted database [from] to [to], which doesn't exist yet. */
    abstract fun encrypt(from: File, to: File, key: ByteArray)

    /** False if [key] isn't the file's key, or the file is damaged. Throws on other problems, like a locked file. */
    protected abstract fun canRead(file: File, key: ByteArray): Boolean

    private fun prepare(file: File, key: ByteArray) {
        // Databases weren't encrypted at first. The old file goes only once its encrypted copy is ready.
        val encrypted = File("${file.path}.encrypted")
        if (isUnencrypted(file)) {
            deleteDatabase(encrypted) // left from a try that was cut short
            encrypt(file, encrypted, key)
            check(!isUnencrypted(encrypted) && canRead(encrypted, key)) { "Encrypting the mail database failed" }
            RandomAccessFile(encrypted, "rw").use { it.fd.sync() } // really on the disk, in case the power goes out
            deleteDatabase(file)
        }
        // Not only right after the above: the app may have been closed in between.
        if (!file.exists() && encrypted.exists()) {
            deleteDatabase(file) // a leftover -wal would be mixed into the new file
            check(encrypted.renameTo(file)) { "Could not rename $encrypted" }
        }

        // Without its key, nothing in the file can be saved. Accounts are added again, and mail downloaded again.
        if (file.length() > 0 && !canRead(file, key)) deleteDatabase(file)
    }

    private fun isUnencrypted(file: File): Boolean {
        if (!file.exists()) return false
        val start = file.inputStream().use { input -> ByteArray(HEADER.size).also { input.read(it) } }
        return start.contentEquals(HEADER)
    }

    private fun deleteDatabase(file: File) = listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
        val part = File(file.path + suffix)
        check(part.delete() || !part.exists()) { "Could not delete $part. Is another SulkuMail open?" }
    }

    private companion object {
        /** What every unencrypted SQLite file starts with. */
        val HEADER = "SQLite format 3\u0000".encodeToByteArray()
    }
}
