package fi.sulku.sulkumail

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.lifecycle.Lifecycle
import fi.sulku.sulkumail.components.prepareHtmlView
import fi.sulku.sulkumail.data.AUTOSTART_ARGUMENT
import fi.sulku.sulkumail.di.initDesktopKoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

fun main(args: Array<String>) {
    System.setProperty("compose.scrolling.smooth.enabled", "false")
    // Lets menus and dialogs show on top of the mail view instead of behind it.
    System.setProperty("compose.interop.blending", "true")
    if (isAotTraining) return runAotTraining()
    // Asks to show the window: from the tray, or because the app was started again.
    val openRequests = Channel<Unit>(Channel.CONFLATED)
    if (!isFirstInstance(onOpenAgain = { openRequests.trySend(Unit) })) return
    initDesktopKoin()
    val startInTray = AUTOSTART_ARGUMENT in args && runBlocking { canStartInTray() }
    val windowMemory = WindowMemory()
    application {
        val windowState = remember { windowMemory.load() }
        val settings = rememberBackgroundSettings()
        var isOpen by remember { mutableStateOf(!startInTray) }
        LaunchedEffect(Unit) {
            snapshotFlow { isOpen }.first { it } // It uses memory that the tray alone doesn't need.
            prepareHtmlView()
        }
        // Also saved while running, so it's kept if the app is killed. The delay skips the steps of a drag.
        LaunchedEffect(windowState) {
            snapshotFlow {
                listOf(windowState.position, windowState.size, windowState.placement, windowState.isMinimized)
            }.collectLatest {
                delay(500)
                windowMemory.save(windowState)
            }
        }
        val scope = rememberCoroutineScope()
        fun quit() {
            windowMemory.save(windowState)
            isOpen = false
            scope.launch { if (waitForSending()) exitApplication() else isOpen = true }
        }
        MailTray(settings, onOpen = { openRequests.trySend(Unit) }, onQuit = ::quit)
        Window(
            onCloseRequest = { if (settings.keepRunning) isOpen = false else quit() },
            state = windowState,
            visible = isOpen,
            title = "SulkuMail",
            icon = AppIcon,
        ) {
            LaunchedEffect(Unit) {
                for (request in openRequests) {
                    isOpen = true
                    windowState.isMinimized = false
                    window.isVisible = true // Right away, so it can come to the front.
                    window.toFront()
                }
            }
            App(fetchWhile = Lifecycle.State.CREATED) // Also while minimized or in the tray.
        }
    }
}
