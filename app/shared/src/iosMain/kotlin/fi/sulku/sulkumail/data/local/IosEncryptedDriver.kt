package fi.sulku.sulkumail.data.local

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteException
import androidx.sqlite.driver.NativeSQLiteDriver
import androidx.sqlite.execSQL

/** SQLCipher's own library for iOS. The Xcode project links it into the app, where [NativeSQLiteDriver] finds it. */
internal class IosEncryptedDriver(loadKey: suspend () -> ByteArray) : EncryptedDriver(loadKey) {
    private val driver = NativeSQLiteDriver()

    override fun connect(fileName: String, key: ByteArray): SQLiteConnection {
        val database = driver.open(fileName)
        try {
            // Any other SQLite ignores the key without an error and writes files that anyone can read.
            check(database.prepare("PRAGMA cipher_version").use { it.step() }) {
                "This build of SulkuMail can't encrypt your mail, so it won't save any. SQLCipher is missing from it."
            }
            database.execSQL("PRAGMA key = \"${rawKey(key)}\"")
            return database
        } catch (e: Throwable) {
            database.close()
            throw e
        }
    }

    override fun canRead(fileName: String, key: ByteArray): Boolean = connect(fileName, key).use { database ->
        try {
            database.execSQL("SELECT count(*) FROM sqlite_schema")
            true
        } catch (e: SQLiteException) {
            // The driver tells SQLite's error code only in the message.
            if (e.message?.startsWith("Error code: $SQLITE_NOTADB,") == true) false else throw e
        }
    }

    private companion object {
        const val SQLITE_NOTADB = 26
    }
}
