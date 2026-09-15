package fi.sulku.hytale.sulkumail

import androidx.compose.ui.window.ComposeUIViewController
import fi.sulku.hytale.sulkumail.di.initKoin

fun MainViewController() = ComposeUIViewController(
    configure = {
        initKoin()
    }
) { App() }