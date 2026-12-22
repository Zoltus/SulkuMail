package fi.sulku.sulkumail.di

import android.content.Context
import androidx.room.Room
import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.data.local.AndroidEncryptedDriver
import fi.sulku.sulkumail.data.local.DatabaseKey
import fi.sulku.sulkumail.data.local.SulkuMailDatabase
import fi.sulku.sulkumail.data.local.createDatabase
import org.koin.core.module.Module
import org.koin.dsl.module

internal actual fun databaseModule(): Module = module {
    single { DatabaseKey(KSafe(get<Context>(), fileName = "database")) }
    single {
        val context = get<Context>()
        createDatabase(
            Room.databaseBuilder<SulkuMailDatabase>(context, name = context.getDatabasePath("sulkumail.db").absolutePath),
            AndroidEncryptedDriver(get<DatabaseKey>()::getOrCreate),
        )
    }
}

fun initKoin(context: Context) {
    initKoin {
        // Auth classes are @Single; they only need the Context from here.
        modules(module {
            single<Context> { context.applicationContext }
            single { KSafe(context.applicationContext, fileName = "settings") }
        })
    }
}
