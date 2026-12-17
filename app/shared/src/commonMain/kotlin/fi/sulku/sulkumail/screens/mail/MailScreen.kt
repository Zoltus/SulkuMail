package fi.sulku.sulkumail.screens.mail

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.icons.FeatherIcons
import compose.icons.feathericons.ArrowLeft
import compose.icons.feathericons.Paperclip
import compose.icons.feathericons.Trash2
import fi.sulku.sulkumail.MailViewModel
import fi.sulku.sulkumail.SaveState
import fi.sulku.sulkumail.SyncState
import fi.sulku.sulkumail.components.HtmlView
import fi.sulku.sulkumail.components.StarButton
import fi.sulku.sulkumail.components.hasRemoteContent
import fi.sulku.sulkumail.components.isExternalLink
import fi.sulku.sulkumail.components.plainTextToHtml
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.displayNameOf
import fi.sulku.sulkumail.data.model.emailOf
import fi.sulku.sulkumail.navigation.Route
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.compose.rememberFileSaverLauncher
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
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
    val summaryState by viewModel.summaryState.collectAsStateWithLifecycle()
    val changeError by viewModel.changeError.collectAsStateWithLifecycle()
    val deleting by viewModel.deleting.collectAsStateWithLifecycle()
    val attachmentSaves by viewModel.attachmentSaves.collectAsStateWithLifecycle()

    // Closes once the mail is gone: deleted here, or found missing on the server by a refresh.
    LaunchedEffect(viewModel) {
        viewModel.mail.dropWhile { it == null }.first { it == null }
        onBack()
    }

    Column(modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(FeatherIcons.ArrowLeft, contentDescription = "Back") }
            Spacer(Modifier.weight(1f))
            mail?.let {
                TextButton(onClick = { viewModel.setRead(!it.isRead) }) {
                    Text(if (it.isRead) "Mark as unread" else "Mark as read")
                }
                StarButton(it.isStarred, viewModel::setStarred)
                if (it.folder != Folder.TRASH) {
                    IconButton(onClick = viewModel::delete, enabled = !deleting) {
                        Icon(FeatherIcons.Trash2, contentDescription = "Move to trash")
                    }
                }
            }
        }
        Text(
            mail?.subject?.ifBlank { "(no subject)" }.orEmpty(),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(horizontal = 25.dp, vertical = 8.dp),
        )
        // Same height either way, so the content doesn't jump when it ends.
        if (downloadState == SyncState.Syncing || deleting) LinearProgressIndicator(Modifier.fillMaxWidth())
        else Spacer(Modifier.height(4.dp))

        changeError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 25.dp, vertical = 4.dp))
        }
        mail?.let {
            MailContent(it, downloadState, onRetry = viewModel::downloadContent) {
                it.attachments.forEach { attachment ->
                    AttachmentRow(attachment, attachmentSaves[attachment.id], onSave = { file -> viewModel.saveAttachment(attachment, file) })
                }
                Summary(it, summaryState, onSummarize = viewModel::summarize)
            }
        }
    }
}

@Composable
private fun MailContent(mail: Mail, downloadState: SyncState, onRetry: () -> Unit, extras: @Composable () -> Unit) {
    // Asked again for each mail; loading them tells the sender the mail was opened.
    var allowRemoteContent by rememberSaveable(mail.id.value) { mutableStateOf(false) }
    val hasRemoteContent = remember(mail.bodyHtml) { mail.bodyHtml != null && hasRemoteContent(mail.bodyHtml) }
    // Laying out a very long Text freezes the app, so long plain text goes to the web view too.
    val html = remember(mail.body, mail.bodyHtml) {
        mail.bodyHtml ?: mail.body?.takeIf { it.length > MAX_TEXT_LENGTH }?.let(::plainTextToHtml)
    }
    val uriHandler = LocalUriHandler.current
    fun openLink(url: String) = runCatching { uriHandler.openUri(url) }
    var clickedLink by remember(mail.id) { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 25.dp, vertical = 12.dp)) {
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
            extras()
            (downloadState as? SyncState.Error)?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(it.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                    TextButton(onClick = onRetry) { Text("Retry") }
                }
            }
            if (hasRemoteContent && !allowRemoteContent) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Images from the internet are hidden.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { allowRemoteContent = true }) { Text("Load images") }
                }
            }
        }
        HorizontalDivider()

        val bodyModifier = Modifier.weight(1f).fillMaxWidth()
        if (html != null) {
            // The web view scrolls by itself, so it fills the rest of the screen.
            HtmlView(
                html = html,
                allowRemoteContent = allowRemoteContent,
                onLink = { url ->
                    if (url.startsWith("mailto:", ignoreCase = true)) openLink(url)
                    else if (isExternalLink(url)) clickedLink = url
                },
                modifier = bodyModifier,
            )
            clickedLink?.let { url ->
                LinkBar(url, onOpen = { openLink(url); clickedLink = null }, onCancel = { clickedLink = null })
            }
        } else {
            // The preview stands in, dimmed, until the body is downloaded.
            SelectionContainer(bodyModifier.verticalScroll(rememberScrollState()).padding(horizontal = 25.dp, vertical = 12.dp)) {
                Text(
                    mail.body ?: mail.preview,
                    color = if (mail.body == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

private const val MAX_TEXT_LENGTH = 50_000

/** The AI summary, or the button to make one once the body is downloaded. */
@Composable
private fun Summary(mail: Mail, state: SyncState, onSummarize: () -> Unit) {
    if (mail.body == null) return
    Column(Modifier.padding(top = 8.dp)) {
        mail.summary?.let {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                SelectionContainer { Text(it, Modifier.padding(12.dp)) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            when (state) {
                SyncState.Syncing -> Text(
                    "Summarizing...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
                else -> TextButton(onClick = onSummarize) { Text(if (mail.summary == null) "Summarize" else "Summarize again") }
            }
            (state as? SyncState.Error)?.let {
                Text(it.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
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

/** Clicking asks where to save the file; [onSave] gets the chosen place. */
@Composable
private fun AttachmentRow(attachment: Attachment, state: SaveState?, onSave: (PlatformFile) -> Unit) {
    val saver = rememberFileSaverLauncher(FileKitDialogSettings.createDefault()) { file -> file?.let(onSave) }
    Row(
        modifier = Modifier
            .clickable(enabled = state != SaveState.Saving, onClickLabel = "Save") { saver.launch(attachment.fileName, defaultExtension = null) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(FeatherIcons.Paperclip, contentDescription = null, modifier = Modifier.size(16.dp))
        Text(attachment.fileName, modifier = Modifier.weight(1f, fill = false).padding(start = 8.dp))
        Text(
            when (state) {
                null -> formatSize(attachment.size)
                SaveState.Saving -> "Saving..."
                SaveState.Saved -> "Saved"
                is SaveState.Error -> state.message
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (state is SaveState.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
    if (attachment.isRisky) {
        Text(
            "Files of this type can contain viruses. Open it only if you expected it from this sender.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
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
