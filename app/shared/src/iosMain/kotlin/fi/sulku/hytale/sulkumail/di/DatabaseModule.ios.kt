package fi.sulku.hytale.sulkumail.di

import androidx.room.Room
import fi.sulku.hytale.sulkumail.data.local.SulkuMailDatabase
import fi.sulku.hytale.sulkumail.data.local.createDatabase
import kotlinx.cinterop.ExperimentalForeignApi
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

@OptIn(ExperimentalForeignApi::class)
internal actual fun databaseModule(): Module = module {
    single {
        val directory = NSFileManager.defaultManager.URLForDirectory(
            directory = NSDocumentDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null,
        )
        val path = requireNotNull(directory?.path) { "Could not locate the documents directory" }
        createDatabase(Room.databaseBuilder<SulkuMailDatabase>(name = "$path/sulkumail.db"))
    }
}
