package fi.sulku.hytale.sulkumail

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import fi.sulku.hytale.sulkumail.di.initDesktopKoin

fun main() {
    initDesktopKoin()
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "SulkuMail2026",
        ) {
            App()
        }
    }
}
