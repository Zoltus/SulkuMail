package fi.sulku.sulkumail.di

import androidx.room.Room
import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.data.local.SulkuMailDatabase
import fi.sulku.sulkumail.data.local.createDatabase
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
    modules(module { single { KSafe(fileName = "settings") } })
}