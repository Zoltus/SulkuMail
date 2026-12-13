package fi.sulku.hytale.sulkumail.di

import androidx.room.Room
import fi.sulku.hytale.sulkumail.auth.desktopAuthModule
import fi.sulku.hytale.sulkumail.data.local.SulkuMailDatabase
import fi.sulku.hytale.sulkumail.data.local.createDatabase
import org.koin.core.module.Module
import org.koin.dsl.module
import java.io.File

internal actual fun databaseModule(): Module = module {
    single {
        val directory = File(System.getProperty("user.home"), ".sulkumail")
        check(directory.isDirectory || directory.mkdirs()) {
            "Could not create database directory: $directory"
        }
        createDatabase(Room.databaseBuilder<SulkuMailDatabase>(
            name = File(directory, "sulkumail.db").absolutePath,
        ))
    }
}

fun initDesktopKoin() = initKoin {
    modules(desktopAuthModule())
}