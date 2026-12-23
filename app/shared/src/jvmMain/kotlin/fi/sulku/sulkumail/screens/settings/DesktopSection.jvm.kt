package fi.sulku.sulkumail.screens.settings

import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.window.isTraySupported
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.icons.FeatherIcons
import compose.icons.feathericons.Bell
import compose.icons.feathericons.Minimize2
import compose.icons.feathericons.Power
import fi.sulku.sulkumail.data.Autostart
import fi.sulku.sulkumail.data.DesktopSettings
import fi.sulku.sulkumail.data.DesktopSettingsRepository
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
internal actual fun DesktopSection() {
    if (!isTraySupported) return // Some Linux desktops; notifications need the tray too.
    val repo = koinInject<DesktopSettingsRepository>()
    val settings = repo.settings.collectAsStateWithLifecycle(null).value ?: return
    val scope = rememberCoroutineScope()
    fun update(change: (DesktopSettings) -> DesktopSettings) { scope.launch { repo.update(change) } }

    SettingsSection(
        title = "Notifications and startup",
        description = "In the tray, SulkuMail keeps fetching mail without a window. It also keeps using memory.",
    ) {
        SwitchRow(FeatherIcons.Bell, "Notify about new mail", settings.notify) { on -> update { it.copy(notify = on) } }
        RowDivider()
        SwitchRow(FeatherIcons.Minimize2, "Keep running in the tray when closed", settings.keepRunning) { on -> update { it.copy(keepRunning = on) } }
        remember { Autostart.ofThisApp() }?.let { autostart ->
            var isOn by remember { mutableStateOf(autostart.isOn) }
            RowDivider()
            SwitchRow(FeatherIcons.Power, "Start with Windows", isOn) { on ->
                runCatching { autostart.isOn = on } // A company's rules can forbid it; then the switch stays as it was.
                isOn = autostart.isOn
            }
        }
    }
}

@Composable
private fun SwitchRow(icon: ImageVector, text: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    SettingsRow(icon, text, onClick = { onChange(!checked) }) { Switch(checked, onChange) }
