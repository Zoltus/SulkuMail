package fi.sulku.sulkumail.data.local

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.serialization.json.Json

@Database(entities = [User::class, Mail::class], version = 4, exportSchema = true)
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

fun createDatabase(builder: RoomDatabase.Builder<SulkuMailDatabase>): SulkuMailDatabase = builder
    .setDriver(BundledSQLiteDriver())
    .setQueryCoroutineContext(Dispatchers.IO)
    .addMigrations(AddSummary)
    // Older versions than these migrations cover are wiped.
    .fallbackToDestructiveMigration(dropAllTables = true)
    .build()

/** 3 to 4: [Mail.summary]. */
private object AddSummary : Migration(3, 4) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE mails ADD COLUMN summary TEXT")
    }
}
