package fi.sulku.sulkumail.data.local

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/**
 * Keeps the database file encrypted with SQLCipher, so a copy of it can't be read without the key.
 * [loadKey] runs when the database is first opened, which Room does off the main thread.
 */
internal abstract class EncryptedDriver(private val loadKey: suspend () -> ByteArray) : SQLiteDriver {
    private val lock = Mutex()
    private var key: ByteArray? = null

    override fun open(fileName: String): SQLiteConnection = runBlocking {
        lock.withLock {
            val key = key ?: loadKey().also {
                // Without its key, nothing in the file can be saved. Accounts are added again, and mail downloaded again.
                val size = SystemFileSystem.metadataOrNull(Path(fileName))?.size ?: 0
                if (size > 0 && !canRead(fileName, it)) deleteDatabase(fileName)
                key = it
            }
            connect(fileName, key)
        }
    }

    protected abstract fun connect(fileName: String, key: ByteArray): SQLiteConnection

    /** False if [key] isn't the file's key, or the file is damaged. Throws on other problems, like a locked file. */
    protected abstract fun canRead(fileName: String, key: ByteArray): Boolean

    private fun deleteDatabase(fileName: String) = listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
        val part = Path(fileName + suffix)
        try {
            SystemFileSystem.delete(part, mustExist = false)
        } catch (e: IOException) {
            throw IllegalStateException("Could not delete $part. Is another SulkuMail open?", e)
        }
    }
}

/** Tells SQLCipher to use the key as it is, not as a password to make a key from, which is slow. */
internal fun rawKey(key: ByteArray) = "x'${key.toHexString()}'"
