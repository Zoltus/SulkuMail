package fi.sulku.sulkumail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.TrayState
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberTrayState
import fi.sulku.sulkumail.data.DesktopSettings
import fi.sulku.sulkumail.data.DesktopSettingsRepository
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.displayNameOf
import fi.sulku.sulkumail.data.repositories.BackgroundSync
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.yield
import org.koin.compose.koinInject
import org.koin.mp.KoinPlatform
import java.awt.Frame
import java.awt.KeyboardFocusManager

/** What's chosen in Settings. Everything is off until it's loaded, and where there's no tray. */
@Composable
fun rememberDesktopSettings(): DesktopSettings {
    val off = DesktopSettings(notify = false, keepRunning = false)
    return if (isTraySupported) koinInject<DesktopSettingsRepository>().settings.collectAsState(off).value else off
}

/** Whether the app can start without a window: only if there's a tray icon to open it from. */
suspend fun canStartInTray(): Boolean =
    isTraySupported && KoinPlatform.getKoin().get<DesktopSettingsRepository>().settings.first().hasTrayIcon

/** The tray icon and the notifications, as chosen in [settings]. */
@Composable
fun ApplicationScope.MailTray(settings: DesktopSettings, onOpen: () -> Unit, onQuit: () -> Unit) {
    if (!settings.hasTrayIcon) return
    val state = rememberTrayState()
    Tray(TrayIcon, state, tooltip = "SulkuMail", onAction = onOpen) {
        Item("Open SulkuMail", onClick = onOpen)
        Item("Quit", onClick = onQuit)
    }
    if (settings.notify) {
        val backgroundSync = koinInject<BackgroundSync>()
        LaunchedEffect(backgroundSync) { state.notifyAbout(backgroundSync.newMail) }
    }
}

/** Shows a notification for each of [newMail], unless the app is in front. */
internal suspend fun TrayState.notifyAbout(newMail: Flow<List<Mail>>) = newMail.collect { mails ->
    if (!isInFront()) sendNotification(notificationOf(mails))
    yield() // Lets the tray take it: one sent before that is lost, as when two accounts get mail at once.
}

/** Whether the user is in one of the app's windows. A minimized one can still be the active one. */
private fun isInFront(): Boolean {
    val window = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow ?: return false
    return window !is Frame || window.extendedState and Frame.ICONIFIED == 0
}

/** The sender and subject of one mail, or how many there are and from whom. */
internal fun notificationOf(mails: List<Mail>): Notification {
    val senders = mails.map { displayNameOf(it.sender) }.distinct().joinToString()
    return mails.singleOrNull()?.let { Notification(senders, it.subject.ifBlank { "(no subject)" }) }
        ?: Notification("${mails.size} new mails", senders)
}

/** An envelope on a colored square, which shows on both light and dark taskbars. */
private object TrayIcon : Painter() {
    override val intrinsicSize = Size(32f, 32f)

    override fun DrawScope.onDraw() {
        fun at(x: Float, y: Float) = Offset(size.width * x, size.height * y)
        val blue = Color(0xFF5865F2)
        drawRoundRect(blue, cornerRadius = CornerRadius(size.width * 0.2f))
        drawRect(Color.White, at(0.16f, 0.26f), Size(size.width * 0.68f, size.height * 0.48f))
        drawLine(blue, at(0.16f, 0.28f), at(0.5f, 0.56f), strokeWidth = size.width * 0.08f)
        drawLine(blue, at(0.84f, 0.28f), at(0.5f, 0.56f), strokeWidth = size.width * 0.08f)
    }
}
