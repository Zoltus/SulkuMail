package fi.sulku.sulkumail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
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
import fi.sulku.sulkumail.data.repositories.MailSyncRepository
import fi.sulku.sulkumail.navigation.OpenRequest
import fi.sulku.sulkumail.navigation.OpenRequests
import fi.sulku.sulkumail.navigation.openRequestOf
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
import java.awt.SystemTray
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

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

/** Waits for a mail that's being sent. False if sending it failed, so the user should see it before the app closes. */
suspend fun waitForSending(): Boolean = KoinPlatform.getKoin().get<MailSyncRepository>().sending?.await() ?: true

/** The tray icon and the notifications, as chosen in [settings]. */
@Composable
fun ApplicationScope.MailTray(settings: BackgroundSettings, onOpen: () -> Unit, onQuit: () -> Unit) {
    if (!settings.hasTrayIcon) return
    val state = rememberTrayState()
    val clicks = remember { TrayClicks() }
    val openRequests = koinInject<OpenRequests>()
    Tray(AppIcon, state, tooltip = "SulkuMail", onAction = {
        clicks.clickedNotification()?.let(openRequests::open)
        onOpen()
    }) {
        Item("Open SulkuMail", onClick = onOpen)
        Item("Quit", onClick = onQuit)
    }
    DisposableEffect(clicks) { // After Tray, which has added its icon by now.
        SystemTray.getSystemTray().trayIcons.forEach { it.addMouseListener(clicks) }
        onDispose {} // The icon goes away at the same time.
    }
    if (settings.notify) {
        val backgroundSync = koinInject<BackgroundSync>()
        val mails = koinInject<MailRepository>()
        LaunchedEffect(settings.notifyMinutes) {
            state.notifyAbout(backgroundSync.newMail, settings.notifyMinutes.minutes, onTold = clicks::told) {
                mails.observeMail(it.userId, it.id, it.folder).first()?.isRead == false
            }
        }
    }
}

/**
 * What a click on the tray means. Java tells about a click on a notification and a double-click on the icon in the same way,
 * but only the icon also gets mouse presses. A notification can't be told from an older one: it's taken to be the last.
 */
internal class TrayClicks : MouseAdapter() {
    private var pressed: TimeMark? = null
    private var lastTold: OpenRequest? = null

    override fun mousePressed(event: MouseEvent) {
        pressed = TimeSource.Monotonic.markNow()
    }

    fun told(mails: List<Mail>) {
        lastTold = openRequestOf(mails)
    }

    /** What the clicked notification was about, once. Null if it was the icon. */
    fun clickedNotification(): OpenRequest? {
        val onIcon = pressed?.let { it.elapsedNow() < 1.seconds } ?: false
        return if (onIcon) null else lastTold.also { lastTold = null }
    }
}

/**
 * Tells about [newMail] that comes while the app isn't in front, at most once in [every]. Mail that has
 * to wait is told about together, except what the user has read or deleted meanwhile.
 */
internal suspend fun TrayState.notifyAbout(
    newMail: Flow<List<Mail>>,
    every: Duration,
    onTold: (List<Mail>) -> Unit = {},
    isUnread: suspend (Mail) -> Boolean,
) = coroutineScope {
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
        onTold(unread)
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
