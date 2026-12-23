package fi.sulku.sulkumail.data.local

import androidx.sqlite.SQLiteConnection
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteNotADatabaseException
import net.zetetic.database.sqlcipher.driver.SQLCipherDriver
import java.io.File

/** SQLCipher's own library for Android. */
internal class AndroidEncryptedDriver(loadKey: suspend () -> ByteArray) : EncryptedDriver(loadKey) {
    init {
        System.loadLibrary("sqlcipher")
    }

    /** Like [SQLCipherDriver]: it manages its connections itself, and Room must not. */
    override val hasConnectionPool: Boolean get() = true

    override fun connect(fileName: String, key: ByteArray): SQLiteConnection =
        SQLCipherDriver(rawKey(key).encodeToByteArray(), null, null, true).open(fileName)

    override fun canRead(file: File, key: ByteArray): Boolean = try {
        // In the mode Room uses, or each start would switch the file to another mode and back.
        open(file, rawKey(key), SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING).close()
        true
    } catch (_: SQLiteNotADatabaseException) {
        false
    }

    private fun open(file: File, password: String, flags: Int = 0): SQLiteDatabase =
        SQLiteDatabase.openDatabase(file.path, password, null, SQLiteDatabase.OPEN_READWRITE or flags, null, null)

    /** Tells SQLCipher to use the key as it is, not as a password to make a key from, which is slow. */
    private fun rawKey(key: ByteArray) = "x'${key.toHexString()}'"
}
