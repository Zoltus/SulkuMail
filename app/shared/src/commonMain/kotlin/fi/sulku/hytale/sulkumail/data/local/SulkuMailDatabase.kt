package fi.sulku.hytale.sulkumail.data.local

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import fi.sulku.hytale.sulkumail.data.model.Mail
import fi.sulku.hytale.sulkumail.data.model.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.serialization.json.Json

@Database(entities = [User::class, Mail::class], version = 1, exportSchema = true)
@TypeConverters(StringListConverters::class)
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

class StringListConverters {
    @TypeConverter
    fun encode(value: List<String>): String = Json.encodeToString(value)

    @TypeConverter
    fun decode(value: String): List<String> = Json.decodeFromString(value)
}

fun createDatabase(builder: RoomDatabase.Builder<SulkuMailDatabase>): SulkuMailDatabase = builder
    .setDriver(BundledSQLiteDriver())
    .setQueryCoroutineContext(Dispatchers.IO)
    .build()
