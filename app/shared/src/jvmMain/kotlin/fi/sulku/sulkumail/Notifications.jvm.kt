package fi.sulku.sulkumail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.isTraySupported
import compose.icons.FeatherIcons
import compose.icons.feathericons.Minimize2
import compose.icons.feathericons.Power
import fi.sulku.sulkumail.data.Autostart
import fi.sulku.sulkumail.data.model.BackgroundSettings
import fi.sulku.sulkumail.screens.settings.RowDivider
import fi.sulku.sulkumail.screens.settings.SwitchRow

internal actual val notifyByDefault = true

/** The tray icon shows them, and some Linux desktops have no tray. */
internal actual val notifyChoices = if (isTraySupported) listOf(0, 5, 15, 30, 60) else emptyList()

internal actual val backgroundDescription =
    "In the tray, SulkuMail keeps fetching mail without a window. It also keeps using memory."

@Composable
internal actual fun rememberNotificationPermission(onAnswer: (allowed: Boolean) -> Unit): () -> Unit = { onAnswer(true) }

@Composable
internal actual fun DesktopSettings(settings: BackgroundSettings, update: ((BackgroundSettings) -> BackgroundSettings) -> Unit) {
    if (isTraySupported) {
        RowDivider()
        SwitchRow(FeatherIcons.Minimize2, "Keep running in the tray when closed", settings.keepRunning) { on -> update { it.copy(keepRunning = on) } }
    }
    val autostart = remember { Autostart.ofThisApp() } ?: return
    var isOn by remember { mutableStateOf(autostart.isOn) }
    if (isTraySupported) RowDivider()
    SwitchRow(FeatherIcons.Power, "Start with the computer", isOn) { on ->
        runCatching { autostart.isOn = on } // A company's rules can forbid it; then the switch stays as it was.
        isOn = autostart.isOn
    }
}
