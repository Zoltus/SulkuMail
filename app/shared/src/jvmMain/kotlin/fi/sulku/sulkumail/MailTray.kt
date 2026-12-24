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
import fi.sulku.sulkumail.data.model.BackgroundSettings
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.repositories.BackgroundSettingsRepository
import fi.sulku.sulkumail.data.repositories.BackgroundSync
import fi.sulku.sulkumail.data.repositories.MailRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.mp.KoinPlatform
import java.awt.Frame
import java.awt.KeyboardFocusManager
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** What's chosen in Settings. Everything is off until it's loaded, and where there's no tray. */
@Composable
fun rememberBackgroundSettings(): BackgroundSettings {
    val off = BackgroundSettings(notify = false)
    return if (isTraySupported) koinInject<BackgroundSettingsRepository>().settings.collectAsState(off).value else off
}

/** The tray icon also shows the notifications. */
private val BackgroundSettings.hasTrayIcon get() = notify || keepRunning

/** Whether the app can start without a window: only if there's a tray icon to open it from. */
suspend fun canStartInTray(): Boolean =
    isTraySupported && KoinPlatform.getKoin().get<BackgroundSettingsRepository>().settings.first().hasTrayIcon

/** The tray icon and the notifications, as chosen in [settings]. */
@Composable
fun ApplicationScope.MailTray(settings: BackgroundSettings, onOpen: () -> Unit, onQuit: () -> Unit) {
    if (!settings.hasTrayIcon) return
    val state = rememberTrayState()
    Tray(AppIcon, state, tooltip = "SulkuMail", onAction = onOpen) {
        Item("Open SulkuMail", onClick = onOpen)
        Item("Quit", onClick = onQuit)
    }
    if (settings.notify) {
        val backgroundSync = koinInject<BackgroundSync>()
        val mails = koinInject<MailRepository>()
        LaunchedEffect(settings.notifyMinutes) {
            state.notifyAbout(backgroundSync.newMail, settings.notifyMinutes.minutes) {
                mails.observeMail(it.userId, it.id, it.folder).first()?.isRead == false
            }
        }
    }
}

/**
 * Tells about [newMail] that comes while the app isn't in front, at most once in [every]. Mail that has
 * to wait is told about together, except what the user has read or deleted meanwhile.
 */
internal suspend fun TrayState.notifyAbout(newMail: Flow<List<Mail>>, every: Duration, isUnread: suspend (Mail) -> Boolean) = coroutineScope {
    val waiting = mutableListOf<Mail>()
    val arrived = Channel<Unit>(Channel.CONFLATED)
    launch {
        newMail.collect {
            if (!isInFront()) {
                waiting += it
                arrived.send(Unit)
            }
        }
    }
    for (signal in arrived) {
        val mails = waiting.toList()
        waiting.clear()
        val unread = mails.filter { isUnread(it) }
        if (unread.isEmpty() || isInFront()) continue
        sendNotification(newMailText(unread).let { Notification(it.title, it.message) })
        delay(maxOf(every, 1.seconds)) // The tray loses one that's sent right after another.
    }
}

/** Whether the user is in one of the app's windows. A minimized one can still be the active one. */
private fun isInFront(): Boolean {
    val window = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow ?: return false
    return window !is Frame || window.extendedState and Frame.ICONIFIED == 0
}

/** For the tray and the window: an envelope on a colored square, which shows on both light and dark taskbars. */
object AppIcon : Painter() {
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
