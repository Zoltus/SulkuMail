package fi.sulku.sulkumail.screens.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.icons.FeatherIcons
import compose.icons.feathericons.AlertCircle
import compose.icons.feathericons.Bell
import compose.icons.feathericons.ChevronDown
import compose.icons.feathericons.Clock
import fi.sulku.sulkumail.DesktopSettings
import fi.sulku.sulkumail.backgroundDescription
import fi.sulku.sulkumail.data.model.BackgroundSettings
import fi.sulku.sulkumail.data.repositories.BackgroundSettingsRepository
import fi.sulku.sulkumail.notifyChoices
import fi.sulku.sulkumail.rememberNotificationPermission
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** Notifications, and running without a window. */
@Composable
internal fun BackgroundSection() {
    val repo = koinInject<BackgroundSettingsRepository>()
    val settings = repo.settings.collectAsStateWithLifecycle(null).value ?: return
    val scope = rememberCoroutineScope()
    fun update(change: (BackgroundSettings) -> BackgroundSettings) { scope.launch { repo.update(change) } }

    var isForbidden by remember { mutableStateOf(false) }
    val askPermission = rememberNotificationPermission { allowed ->
        isForbidden = !allowed
        update { it.copy(notify = allowed) }
    }
    // Silent while they're allowed. If that was taken away in the phone's settings, the switch shouldn't stay on.
    LaunchedEffect(Unit) { if (settings.notify) askPermission() }

    SettingsSection(title = "Notifications and background", description = backgroundDescription) {
        if (notifyChoices.isNotEmpty()) {
            SwitchRow(FeatherIcons.Bell, "Notify about new mail", settings.notify) { on ->
                if (on) askPermission() else update { it.copy(notify = false) }
            }
            if (isForbidden) {
                Column(Modifier.padding(16.dp)) {
                    Message(FeatherIcons.AlertCircle, "Allow notifications for SulkuMail in the phone's settings first.", MaterialTheme.colorScheme.error)
                }
            }
            if (settings.notify) {
                RowDivider()
                SettingsRow(FeatherIcons.Clock, "How often") {
                    IntervalMenu(settings.notifyMinutes) { minutes -> update { it.copy(notifyMinutes = minutes) } }
                }
            }
        }
        DesktopSettings(settings, ::update)
    }
}

@Composable
private fun IntervalMenu(minutes: Int, onChoose: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(intervalText(minutes))
            Icon(FeatherIcons.ChevronDown, contentDescription = null, Modifier.size(16.dp))
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            notifyChoices.forEach { choice ->
                DropdownMenuItem(text = { Text(intervalText(choice)) }, onClick = { open = false; onChoose(choice) })
            }
        }
    }
}

private fun intervalText(minutes: Int) = when {
    minutes == 0 -> "Always"
    minutes == 60 -> "Every hour"
    minutes % 60 == 0 -> "Every ${minutes / 60} hours"
    else -> "Every $minutes minutes"
}

@Composable
internal fun SwitchRow(icon: ImageVector, text: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    SettingsRow(icon, text, onClick = { onChange(!checked) }) { Switch(checked, onChange) }
