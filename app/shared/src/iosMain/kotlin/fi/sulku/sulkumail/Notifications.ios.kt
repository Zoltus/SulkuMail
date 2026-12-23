package fi.sulku.sulkumail

import androidx.compose.runtime.Composable
import fi.sulku.sulkumail.data.model.BackgroundSettings
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

internal actual val notifyByDefault = false

/** The least time iOS waits; it decides itself when the app may fetch. */
internal actual val notifyChoices = listOf(15, 30, 60, 180)

internal actual val backgroundDescription =
    "SulkuMail looks for new mail even when it's closed. The iPhone decides when, so it can take hours."

@Composable
internal actual fun rememberNotificationPermission(onAnswer: (allowed: Boolean) -> Unit): () -> Unit = {
    UNUserNotificationCenter.currentNotificationCenter()
        .requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { allowed, _ ->
            dispatch_async(dispatch_get_main_queue()) { onAnswer(allowed) }
        }
}

@Composable
internal actual fun DesktopSettings(settings: BackgroundSettings, update: ((BackgroundSettings) -> BackgroundSettings) -> Unit) = Unit
