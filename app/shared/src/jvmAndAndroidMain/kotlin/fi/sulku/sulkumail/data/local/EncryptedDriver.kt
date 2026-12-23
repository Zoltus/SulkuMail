package fi.sulku.sulkumail.data.local

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * Keeps the database file encrypted with SQLCipher, so a copy of it can't be read without the key.
 * [loadKey] runs when the database is first opened, which Room does off the main thread.
 */
internal abstract class EncryptedDriver(private val loadKey: suspend () -> ByteArray) : SQLiteDriver {
    private var key: ByteArray? = null

    @Synchronized
    override fun open(fileName: String): SQLiteConnection {
        val key = key ?: runBlocking { loadKey() }.also {
            // Without its key, nothing in the file can be saved. Accounts are added again, and mail downloaded again.
            val file = File(fileName)
            if (file.length() > 0 && !canRead(file, it)) deleteDatabase(file)
            key = it
        }
        return connect(fileName, key)
    }

    protected abstract fun connect(fileName: String, key: ByteArray): SQLiteConnection

    /** False if [key] isn't the file's key, or the file is damaged. Throws on other problems, like a locked file. */
    protected abstract fun canRead(file: File, key: ByteArray): Boolean

    private fun deleteDatabase(file: File) = listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
        val part = File(file.path + suffix)
        check(part.delete() || !part.exists()) { "Could not delete $part. Is another SulkuMail open?" }
    }
}
