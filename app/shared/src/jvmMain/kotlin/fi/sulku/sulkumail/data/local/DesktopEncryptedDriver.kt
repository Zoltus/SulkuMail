package fi.sulku.sulkumail.data.local

import androidx.sqlite.SQLiteConnection
import org.sqlite.SQLiteErrorCode
import org.sqlite.SQLiteException
import org.sqlite.mc.SQLiteMCSqlCipherConfig
import java.io.File
import java.sql.Connection
import java.sql.DriverManager

/** sqlite-jdbc-crypt, set to SQLCipher's file format. */
internal class DesktopEncryptedDriver(loadKey: suspend () -> ByteArray) : EncryptedDriver(loadKey) {

    override fun connect(fileName: String, key: ByteArray): SQLiteConnection = JdbcConnection(
        // Used in tests. It's never written to a file, and can't have a key.
        if (fileName == ":memory:") DriverManager.getConnection("jdbc:sqlite::memory:") else open(fileName, key)
    )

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
