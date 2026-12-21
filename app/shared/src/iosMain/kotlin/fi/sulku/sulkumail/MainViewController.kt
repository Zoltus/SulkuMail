package fi.sulku.sulkumail

import androidx.compose.ui.window.ComposeUIViewController
import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.auth.AccessTokens
import fi.sulku.sulkumail.auth.AuthProviders
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.di.initKoin
import org.koin.dsl.module

fun MainViewController() = ComposeUIViewController(
    configure = {
        initKoin {
            // TODO(ios auth): providers backed by the Swift GoogleSignIn/MSAL bridge.
            modules(module {
                single { AuthProviders(emptyList()) }
                single { KSafe(fileName = "settings") }
                single<AccessTokens> {
                    object : AccessTokens {
                        override suspend fun get(user: User): String = error("Signing in isn't supported on iOS yet")
                        override suspend fun forget(user: User) {}
                        override suspend fun forgetAll() {}
                    }
                }
            })
        }
    }
) { App() }
