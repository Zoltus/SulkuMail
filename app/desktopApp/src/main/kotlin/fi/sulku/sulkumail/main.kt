package fi.sulku.sulkumail

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import fi.sulku.sulkumail.di.initDesktopKoin

fun main() {
    System.setProperty("compose.scrolling.smooth.enabled", "false")
    // Lets menus and dialogs show on top of the mail view instead of behind it.
    System.setProperty("compose.interop.blending", "true")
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
