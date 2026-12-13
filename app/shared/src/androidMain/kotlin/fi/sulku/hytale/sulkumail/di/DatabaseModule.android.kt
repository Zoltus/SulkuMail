package fi.sulku.sulkumail.di

import android.content.Context
import androidx.room.Room
import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.auth.AccessTokens
import fi.sulku.sulkumail.auth.AndroidAccessTokens
import fi.sulku.sulkumail.auth.AndroidGoogleAuthProvider
import fi.sulku.sulkumail.auth.AndroidGoogleBrowserAuthProvider
import fi.sulku.sulkumail.auth.AndroidOutlookAuthProvider
import fi.sulku.sulkumail.auth.AuthProviders
import fi.sulku.sulkumail.auth.OAuthAccessTokens
import fi.sulku.sulkumail.data.local.SulkuMailDatabase
import fi.sulku.sulkumail.data.local.createDatabase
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
            single { AndroidGoogleAuthProvider(get()) }
            single { AndroidOutlookAuthProvider(get()) }
            // Only browser Google sign-ins store a refresh token; MSAL and Play services keep their own.
            single { OAuthAccessTokens(get(), KSafe(get(), fileName = "tokens")) { AndroidGoogleBrowserAuthProvider.endpoint } }
            single<AccessTokens> { AndroidAccessTokens(get(), get(), get()) }
            single {
                AuthProviders(listOf(
                    get<AndroidGoogleAuthProvider>(),
                    AndroidGoogleBrowserAuthProvider(get(), get()),
                    get<AndroidOutlookAuthProvider>(),
                ))
            }
        })
    }
}
