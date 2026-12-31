package fi.sulku.sulkumail.di

import androidx.room.Room
import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.data.dataDirectory
import fi.sulku.sulkumail.data.local.DatabaseKey
import fi.sulku.sulkumail.data.local.IosEncryptedDriver
import fi.sulku.sulkumail.data.local.SulkuMailDatabase
import fi.sulku.sulkumail.data.local.createDatabase
import org.koin.core.module.Module
import org.koin.dsl.module

internal actual fun databaseModule(): Module = module {
    single { DatabaseKey(KSafe(fileName = "database", directory = dataDirectory)) }
    single {
        createDatabase(
            Room.databaseBuilder<SulkuMailDatabase>(name = "$dataDirectory/sulkumail.db"),
            IosEncryptedDriver(get<DatabaseKey>()::getOrCreate),
        )
    }
}
