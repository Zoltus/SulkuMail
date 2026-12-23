package fi.sulku.sulkumail.data.local

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.execSQL
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.SyncPoint
import fi.sulku.sulkumail.data.model.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.serialization.json.Json

@Database(entities = [User::class, Mail::class, SyncPoint::class], version = 9, exportSchema = false)
@TypeConverters(Converters::class)
@ConstructedBy(SulkuMailDatabaseConstructor::class)
abstract class SulkuMailDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun mailDao(): MailDao
}

// Room generates the actual constructor for each target through KSP.
@Suppress("KotlinNoActualForExpect")
expect object SulkuMailDatabaseConstructor : RoomDatabaseConstructor<SulkuMailDatabase> {
    override fun initialize(): SulkuMailDatabase
}

class Converters {
    @TypeConverter
    fun encodeStrings(value: List<String>): String = Json.encodeToString(value)

    @TypeConverter
    fun decodeStrings(value: String): List<String> = Json.decodeFromString(value)

    @TypeConverter
    fun encodeAttachments(value: List<Attachment>): String = Json.encodeToString(value)

    @TypeConverter
    fun decodeAttachments(value: String): List<Attachment> = Json.decodeFromString(value)
}

fun createDatabase(builder: RoomDatabase.Builder<SulkuMailDatabase>, driver: SQLiteDriver): SulkuMailDatabase = builder
    .setDriver(driver)
    .setQueryCoroutineContext(Dispatchers.IO)
    .addMigrations(addSyncPointIsComplete, addUnreadIndex, addSenderCheck, moveLongTextsLast)
    // While the app is in development, a version without a migration starts empty, accounts included.
    .fallbackToDestructiveMigration(dropAllTables = true)
    .build()

private val addSyncPointIsComplete = object : Migration(5, 6) {
    override fun migrate(connection: SQLiteConnection) =
        connection.execSQL("ALTER TABLE sync_points ADD COLUMN isComplete INTEGER NOT NULL DEFAULT 1")
}

private val addUnreadIndex = object : Migration(6, 7) {
    override fun migrate(connection: SQLiteConnection) =
        connection.execSQL("CREATE INDEX index_mails_isRead_userId_id_folder ON mails (isRead, userId, id, folder)")
}

private val addSenderCheck = object : Migration(7, 8) {
    override fun migrate(connection: SQLiteConnection) =
        connection.execSQL("ALTER TABLE mails ADD COLUMN senderCheckFailed INTEGER NOT NULL DEFAULT 0")
}

/** Makes the table again, as SQLite can't move a column. See [Mail] for why. */
private val moveLongTextsLast = object : Migration(8, 9) {
    override fun migrate(connection: SQLiteConnection) {
        val columns = "userId, id, sender, recipients, subject, receivedAtEpochMillis, cc, bcc, labels, threadId, isRead, " +
            "isStarred, preview, folder, attachments, senderCheckFailed, summary, body, bodyHtml"
        connection.execSQL(
            "CREATE TABLE new_mails (userId TEXT NOT NULL, id TEXT NOT NULL, sender TEXT NOT NULL, recipients TEXT NOT NULL, " +
                "subject TEXT NOT NULL, receivedAtEpochMillis INTEGER NOT NULL, cc TEXT NOT NULL, bcc TEXT NOT NULL, " +
                "labels TEXT NOT NULL, threadId TEXT, isRead INTEGER NOT NULL, isStarred INTEGER NOT NULL, " +
                "preview TEXT NOT NULL DEFAULT '', folder TEXT NOT NULL DEFAULT 'INBOX', attachments TEXT NOT NULL DEFAULT '[]', " +
                "senderCheckFailed INTEGER NOT NULL DEFAULT 0, summary TEXT, body TEXT, bodyHtml TEXT, " +
                "PRIMARY KEY(userId, id, folder), FOREIGN KEY(userId) REFERENCES users(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        connection.execSQL("INSERT INTO new_mails ($columns) SELECT $columns FROM mails")
        connection.execSQL("DROP TABLE mails")
        connection.execSQL("ALTER TABLE new_mails RENAME TO mails")
        connection.execSQL("CREATE INDEX index_mails_userId_folder_receivedAtEpochMillis ON mails (userId, folder, receivedAtEpochMillis)")
        connection.execSQL("CREATE INDEX index_mails_isRead_userId_id_folder ON mails (isRead, userId, id, folder)")
    }
}
