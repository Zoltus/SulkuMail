package fi.sulku.sulkumail.data.local

import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteException
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EncryptedDriverTest {
    private val directory = createTempDirectory("sulkumail-test-").toFile()
    private val file = File(directory, "mail.db")
    private val alice = User(UserId("GOOGLE:alice"), MailProvider.GOOGLE, "alice@example.com", "Alice")

    @AfterTest
    fun tearDown() {
        directory.deleteRecursively()
    }

    /** Saves an account with a mail. [whileOpen] runs before the database is closed. */
    private fun fill(driver: SQLiteDriver, whileOpen: () -> Unit = {}) = runBlocking {
        val database = fileDatabase(file.path, driver)
        database.userDao().upsert(alice)
        database.mailDao().upsert(listOf(Mail(alice.id, MailId("1"), "Bob", emptyList(), "Secret subject", receivedAtEpochMillis = 1)))
        whileOpen()
        database.close()
    }

    private fun subjects(key: ByteArray = testKey): List<String> = runBlocking {
        val database = fileDatabase(file.path, DesktopEncryptedDriver { key })
        val subjects = database.mailDao().getIds(alice.id, Folder.INBOX).map { database.mailDao().getMail(alice.id, it)!!.subject }
        database.close()
        subjects
    }

    private fun isReadable() = directory.listFiles()!!.any { part ->
        val text = part.readBytes().toString(Charsets.ISO_8859_1)
        listOf("SQLite format 3", "Secret subject", "alice@example.com").any { it in text }
    }

    @Test
    fun nothingReadableIsWrittenToDisk() {
        fill(DesktopEncryptedDriver { testKey }, whileOpen = { assertFalse(isReadable()) })
        assertFalse(isReadable())
        assertEquals(listOf("Secret subject"), subjects())
    }

    @Test
    fun anUnencryptedDatabaseIsEncryptedAndKept() {
        fill(BundledSQLiteDriver())
        assertTrue(isReadable())
        File("${file.path}.encrypted").writeText("cut short") // An earlier try that failed.

        assertEquals(listOf("Secret subject"), subjects())
        assertFalse(isReadable())
        assertFalse(File("${file.path}.encrypted").exists())
    }

    @Test
    fun anEncryptedCopyIsUsedIfTheAppClosedBeforeRenamingIt() {
        fill(BundledSQLiteDriver(), whileOpen = { File("${file.path}-wal").copyTo(File(directory, "old-wal")) })
        assertTrue(file.delete())
        fill(DesktopEncryptedDriver { testKey })
        assertTrue(file.renameTo(File("${file.path}.encrypted")))
        assertTrue(File(directory, "old-wal").renameTo(File("${file.path}-wal")))
        assertEquals(listOf("Secret subject"), subjects())
    }

    @Test
    fun aLostKeyStartsOver() {
        fill(DesktopEncryptedDriver { testKey })
        val newKey = ByteArray(32) { 7 }
        assertEquals(emptyList(), subjects(newKey))
        fill(DesktopEncryptedDriver { newKey })
        assertEquals(listOf("Secret subject"), subjects(newKey))
    }

    @Test
    fun errorsDoNotRevealTheKey() {
        fill(BundledSQLiteDriver())
        val error = assertFails { DesktopEncryptedDriver { testKey }.encrypt(file, File(directory, "missing/mail.db"), testKey) }
        val hexKey = testKey.toHexString()
        assertFalse(listOf(hexKey, hexKey.encodeToByteArray().toHexString()).any { it in error.stackTraceToString() })
    }

    /** E.g. the system's secret store is locked: that may pass, so nothing is thrown away. */
    @Test
    fun nothingIsDeletedWhenTheKeyCannotBeRead() {
        fill(DesktopEncryptedDriver { testKey })
        val before = file.readBytes()
        assertFails { DesktopEncryptedDriver { error("Locked") }.open(file.path) }
        assertContentEquals(before, file.readBytes())
        assertEquals(listOf("Secret subject"), subjects())
    }

    @Test
    fun theConnectionKnowsWhetherATransactionIsOpen() {
        val connection = DesktopEncryptedDriver { testKey }.open(file.path)
        connection.execSQL("CREATE TABLE numbers (number INTEGER PRIMARY KEY)")
        for (end in listOf("END TRANSACTION", "COMMIT", "ROLLBACK TRANSACTION")) {
            assertFalse(connection.inTransaction())
            connection.execSQL("BEGIN IMMEDIATE TRANSACTION")
            assertTrue(connection.inTransaction())
            connection.execSQL("SAVEPOINT 'a'")
            connection.execSQL("ROLLBACK TRANSACTION TO SAVEPOINT 'a'")
            assertTrue(connection.inTransaction())
            connection.execSQL(end)
        }
        assertFalse(connection.inTransaction())

        // Some errors make SQLite end the transaction by itself.
        connection.execSQL("BEGIN")
        connection.execSQL("INSERT INTO numbers VALUES (1)")
        assertFailsWith<SQLiteException> { connection.execSQL("INSERT OR ROLLBACK INTO numbers VALUES (1)") }
        assertFailsWith<SQLiteException> { connection.execSQL("ROLLBACK") }
        assertFalse(connection.inTransaction())
        connection.close()
    }
}
