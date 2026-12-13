package fi.sulku.hytale.sulkumail.di

import android.content.Context
import androidx.room.Room
import fi.sulku.hytale.sulkumail.auth.AndroidGoogleAuthProvider
import fi.sulku.hytale.sulkumail.auth.AndroidGoogleBrowserAuthProvider
import fi.sulku.hytale.sulkumail.auth.AndroidOutlookAuthProvider
import fi.sulku.hytale.sulkumail.auth.AuthProviders
import fi.sulku.hytale.sulkumail.data.local.SulkuMailDatabase
import fi.sulku.hytale.sulkumail.data.local.createDatabase
import org.koin.core.module.Module
import org.koin.dsl.module

internal actual fun databaseModule(): Module = module {
    single {
        val context = get<Context>()
        createDatabase(Room.databaseBuilder<SulkuMailDatabase>(
            context = context,
            name = context.getDatabasePath("sulkumail.db").absolutePath,
        ))
    }
}

fun initKoin(context: Context) {
    initKoin {
        modules(module {
            single<Context> { context.applicationContext }
            single {
                AuthProviders(listOf(
                    AndroidGoogleAuthProvider(get()),
                    AndroidGoogleBrowserAuthProvider(get()),
                    AndroidOutlookAuthProvider(get()),
                ))
            }
        })
    }
}
