package fi.sulku.sulkumail.screens.mail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.icons.FeatherIcons
import compose.icons.feathericons.ArrowLeft
import compose.icons.feathericons.Paperclip
import fi.sulku.sulkumail.MailViewModel
import fi.sulku.sulkumail.SyncState
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.displayNameOf
import fi.sulku.sulkumail.data.model.emailOf
import fi.sulku.sulkumail.navigation.Route
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.time.Instant

@Composable
fun MailScreen(
    route: Route.MailRoute,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MailViewModel = koinViewModel { parametersOf(route) },
) {
    val mail by viewModel.mail.collectAsStateWithLifecycle()
    val downloadState by viewModel.downloadState.collectAsStateWithLifecycle()

    Column(modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 16.dp, end = 25.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(FeatherIcons.ArrowLeft, contentDescription = "Back") }
            Text(
                mail?.subject?.ifBlank { "(no subject)" }.orEmpty(),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
        }
        // Same height either way, so the content doesn't jump when the download ends.
        if (downloadState == SyncState.Syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
        else Spacer(Modifier.height(4.dp))

        mail?.let { MailContent(it, downloadState, onRetry = viewModel::downloadContent) }
    }
}

@Composable
private fun MailContent(mail: Mail, downloadState: SyncState, onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 25.dp, vertical = 12.dp)) {
        SelectionContainer {
            Column {
                Text(displayNameOf(mail.sender), style = MaterialTheme.typography.titleMedium)
                Text(emailOf(mail.sender), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                AddressLine("To", mail.recipients)
                AddressLine("Cc", mail.cc)
                Text(
                    formatDateTime(mail.receivedAtEpochMillis),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        (downloadState as? SyncState.Error)?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(it.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                TextButton(onClick = onRetry) { Text("Retry") }
            }
        }
        // The preview stands in, dimmed, until the body is downloaded.
        SelectionContainer {
            Text(
                mail.body ?: mail.preview,
                color = if (mail.body == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
        }
        if (mail.attachments.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            mail.attachments.forEach { AttachmentRow(it) }
        }
    }
}

@Composable
private fun AddressLine(label: String, addresses: List<String>) {
    if (addresses.isEmpty()) return
    Text(
        "$label: " + addresses.joinToString { displayNameOf(it) },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun AttachmentRow(attachment: Attachment) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(FeatherIcons.Paperclip, contentDescription = null, modifier = Modifier.size(16.dp))
        Text(attachment.name, modifier = Modifier.weight(1f, fill = false).padding(start = 8.dp))
        Text(
            formatSize(attachment.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

private fun formatDateTime(epochMillis: Long): String {
    val time = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(TimeZone.currentSystemDefault())
    return "${time.day}.${time.month.number}.${time.year} ${time.hour}:${time.minute.toString().padStart(2, '0')}"
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> "${bytes / (1024 * 1024)}.${bytes % (1024 * 1024) * 10 / (1024 * 1024)} MB"
}
