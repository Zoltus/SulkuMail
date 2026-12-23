package fi.sulku.sulkumail

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import fi.sulku.sulkumail.components.HtmlView
import fi.sulku.sulkumail.components.prepareHtmlView
import fi.sulku.sulkumail.data.model.RemoteContent
import fi.sulku.sulkumail.di.initDesktopKoin
import kotlinx.coroutines.delay
import java.io.File
import kotlin.time.Duration.Companion.seconds

/** Whether the build is running the app to make its AOT cache, see `aot` in build.gradle.kts. */
internal val isAotTraining: Boolean get() = System.getProperty("compose.aot.training-run") == "true"

/**
 * Opens the app and an HTML mail, then closes. Java saves the classes used here in the AOT cache, so
 * the real app starts faster. It has its own empty data folder, away from the developer's accounts and mail.
 */
internal fun runAotTraining() {
    val directory = File(System.getProperty("java.io.tmpdir"), "sulkumail-aot-training").apply { mkdirs() }
    System.setProperty("user.home", directory.path)
    initDesktopKoin()
    application {
        var showMail by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { prepareHtmlView() }
        LaunchedEffect(Unit) {
            delay(5.seconds)
            showMail = true
            delay(15.seconds) // The first web view can take seconds to start on a busy computer.
            exitApplication()
        }
        Window(onCloseRequest = ::exitApplication, title = "SulkuMail AOT training") {
            if (showMail) HtmlView("<h1>Mail</h1><a href='https://example.com'>Link</a>", RemoteContent.None, onLink = {})
            else App()
        }
    }
}
