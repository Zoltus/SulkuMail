package fi.sulku.sulkumail.di

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.data.local.DatabaseKey
import fi.sulku.sulkumail.data.local.SulkuMailDatabase
import fi.sulku.sulkumail.data.local.createDatabase
import kotlinx.cinterop.ExperimentalForeignApi
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

@OptIn(ExperimentalForeignApi::class)
internal actual fun databaseModule(): Module = module {
    single { DatabaseKey(KSafe(fileName = "database")) }
    single {
        val directory = NSFileManager.defaultManager.URLForDirectory(
            directory = NSDocumentDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null,
        )
        val path = requireNotNull(directory?.path) { "Could not locate the documents directory" }
        // TODO(ios auth): encrypt it like on Android and desktop before accounts can be added.
        createDatabase(Room.databaseBuilder<SulkuMailDatabase>(name = "$path/sulkumail.db"), BundledSQLiteDriver())
    }
}
