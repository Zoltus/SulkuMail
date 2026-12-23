package fi.sulku.sulkumail

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.lifecycle.Lifecycle
import fi.sulku.sulkumail.components.prepareHtmlView
import fi.sulku.sulkumail.di.initDesktopKoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

fun main() {
    System.setProperty("compose.scrolling.smooth.enabled", "false")
    // Lets menus and dialogs show on top of the mail view instead of behind it.
    System.setProperty("compose.interop.blending", "true")
    if (isAotTraining) return runAotTraining()
    initDesktopKoin()
    val windowMemory = WindowMemory()
    application {
        val windowState = remember { windowMemory.load() }
        LaunchedEffect(Unit) { prepareHtmlView() }
        // Also saved while running, so it's kept if the app is killed. The delay skips the steps of a drag.
        LaunchedEffect(windowState) {
            snapshotFlow {
                listOf(windowState.position, windowState.size, windowState.placement, windowState.isMinimized)
            }.collectLatest {
                delay(500)
                windowMemory.save(windowState)
            }
        }
        Window(
            onCloseRequest = {
                windowMemory.save(windowState)
                exitApplication()
            },
            state = windowState,
            title = "SulkuMail2026",
        ) {
            App(fetchWhile = Lifecycle.State.CREATED) // Also while minimized.
        }
    }
}
