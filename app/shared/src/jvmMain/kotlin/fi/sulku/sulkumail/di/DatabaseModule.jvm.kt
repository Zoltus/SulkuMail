package fi.sulku.sulkumail.di

import androidx.room.Room
import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.data.local.DatabaseKey
import fi.sulku.sulkumail.data.local.DesktopEncryptedDriver
import fi.sulku.sulkumail.data.local.SulkuMailDatabase
import fi.sulku.sulkumail.data.local.createDatabase
import org.koin.core.module.Module
import org.koin.dsl.module
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions

internal actual fun databaseModule(): Module = module {
    single { DatabaseKey(KSafe(fileName = "database")) }
    single {
        val directory = File(System.getProperty("user.home"), ".sulkumail")
        check(directory.isDirectory || directory.mkdirs()) {
            "Could not create database directory: $directory"
        }
        // Keeps other users of a Linux or macOS computer out. Windows has no such view, and its user folders are private.
        Files.getFileAttributeView(directory.toPath(), PosixFileAttributeView::class.java)
            ?.setPermissions(PosixFilePermissions.fromString("rwx------"))
        createDatabase(
            Room.databaseBuilder<SulkuMailDatabase>(name = File(directory, "sulkumail.db").absolutePath),
            DesktopEncryptedDriver(get<DatabaseKey>()::getOrCreate),
        )
    }
}

fun initDesktopKoin() = initKoin {
    modules(module { single { KSafe(fileName = "settings") } })
}