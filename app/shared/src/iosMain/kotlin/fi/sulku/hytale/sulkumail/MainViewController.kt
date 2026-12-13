package fi.sulku.sulkumail

import androidx.compose.ui.window.ComposeUIViewController
import fi.sulku.sulkumail.auth.AuthProviders
import fi.sulku.sulkumail.di.initKoin
import org.koin.dsl.module

fun MainViewController() = ComposeUIViewController(
    configure = {
        initKoin {
            // TODO(ios auth): providers backed by the Swift GoogleSignIn/MSAL bridge.
            modules(module { single { AuthProviders(emptyList()) } })
        }
    }
) { App() }
