package fi.sulku.sulkumail.data.local

import androidx.sqlite.SQLiteConnection
import org.sqlite.SQLiteErrorCode
import org.sqlite.SQLiteException
import org.sqlite.mc.SQLiteMCSqlCipherConfig
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException

/** sqlite-jdbc-crypt, set to SQLCipher's file format. */
internal class DesktopEncryptedDriver(loadKey: suspend () -> ByteArray) : EncryptedDriver(loadKey) {

    override fun connect(fileName: String, key: ByteArray): SQLiteConnection = JdbcConnection(
        // Used in tests. It's never written to a file, and can't have a key.
        if (fileName == ":memory:") DriverManager.getConnection("jdbc:sqlite::memory:") else open(fileName, key)
    )

    override fun encrypt(from: File, to: File, key: ByteArray) {
        val hexKey = "x'${key.toHexString()}'".encodeToByteArray().toHexString()
        try {
            DriverManager.getConnection("jdbc:sqlite:${from.path}").use { database ->
                database.prepareStatement("VACUUM INTO ?").use {
                    it.setString(1, "${to.toURI()}?cipher=sqlcipher&legacy=4&hexkey=$hexKey")
                    it.execute()
                }
            }
        } catch (e: SQLException) {
            // Without the original error: its message has the address above, and so the key.
            error("The encrypted mail database could not be written (SQLite error ${e.errorCode})")
        }
    }

    override fun canRead(file: File, key: ByteArray): Boolean = try {
        open(file.path, key).use { database ->
            database.createStatement().use { it.executeQuery("SELECT count(*) FROM sqlite_schema").next() }
        }
    } catch (e: SQLiteException) {
        if (e.resultCode == SQLiteErrorCode.SQLITE_NOTADB) false else throw e
    }

    private fun open(path: String, key: ByteArray): Connection =
        SQLiteMCSqlCipherConfig.getV4Defaults().withRawUnsaltedKey(key).build().createConnection("jdbc:sqlite:$path")
}
