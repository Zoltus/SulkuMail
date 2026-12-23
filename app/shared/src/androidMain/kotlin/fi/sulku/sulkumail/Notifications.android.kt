package fi.sulku.sulkumail

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import fi.sulku.sulkumail.data.model.BackgroundSettings

internal actual val notifyByDefault = false

/** Android runs background work every 15 minutes at the most. */
internal actual val notifyChoices = listOf(15, 30, 60, 180)

internal actual val backgroundDescription =
    "SulkuMail looks for new mail even when it's closed. Android may do it later to save battery."

@Composable
internal actual fun rememberNotificationPermission(onAnswer: (allowed: Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(RequestPermission()) { onAnswer(it) }
    return {
        // Older versions allow them unless the user has turned them off.
        if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        else onAnswer(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
}

@Composable
internal actual fun DesktopSettings(settings: BackgroundSettings, update: ((BackgroundSettings) -> BackgroundSettings) -> Unit) = Unit
