package fi.sulku.sulkumail.screens.mail_editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.icons.FeatherIcons
import compose.icons.feathericons.Paperclip
import compose.icons.feathericons.Trash2
import compose.icons.feathericons.X
import fi.sulku.sulkumail.MailEditorViewModel
import fi.sulku.sulkumail.SyncState
import fi.sulku.sulkumail.components.fileDropTarget
import fi.sulku.sulkumail.data.model.OutgoingFile
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.parseRecipients
import fi.sulku.sulkumail.screens.mail.formatSize
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher

/** Writes and sends a new mail. */
@Composable
fun MailEditorScreen(users: List<User>, viewModel: MailEditorViewModel, modifier: Modifier = Modifier) {
    val sendState by viewModel.sendState.collectAsStateWithLifecycle()
    val isSending = sendState == SyncState.Syncing
    val error = (sendState as? SyncState.Error)?.message
    val draft = viewModel.draft
    val sender = draft.sender(users)
    // From now on the mail is from the account that's shown, also if there are others later.
    LaunchedEffect(sender?.id, draft.from) { sender?.let { shown -> viewModel.edit { it.copy(from = shown.id) } } }
    var showCopies by rememberSaveable { mutableStateOf(draft.cc.isNotEmpty() || draft.bcc.isNotEmpty()) }
    var askDiscard by remember { mutableStateOf(false) }

    val filePicker = rememberFilePickerLauncher(
        mode = FileKitMode.Multiple(),
        onError = { viewModel.filePickerFailed() },
    ) { files -> files?.let(viewModel::addFiles) }

    Box(modifier.fillMaxSize().fileDropTarget(viewModel::addFiles)) {
        Column(Modifier.widthIn(max = 900.dp).fillMaxSize()) {
            Row(
                Modifier.padding(start = 25.dp, end = 25.dp, top = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("New mail", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = filePicker::launch, enabled = !isSending && !viewModel.isAddingFiles) {
                    Icon(FeatherIcons.Paperclip, contentDescription = "Attach files")
                }
                IconButton(onClick = { if (draft.isEmpty) viewModel.discard() else askDiscard = true }, enabled = !isSending) {
                    Icon(FeatherIcons.Trash2, contentDescription = "Discard")
                }
                Button(onClick = { sender?.let(viewModel::send) }, enabled = sender != null && !isSending && !viewModel.isAddingFiles) {
                    Text(if (isSending) "Sending..." else "Send")
                }
            }
            // Same height either way, so the fields don't jump.
            if (isSending || viewModel.isAddingFiles) LinearProgressIndicator(Modifier.fillMaxWidth()) else Spacer(Modifier.height(4.dp))

            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 25.dp, end = 25.dp, bottom = 25.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (users.isEmpty()) Text("There's no account to send from. Add one in Manage accounts.", color = MaterialTheme.colorScheme.error)
                else SenderField(users, sender, enabled = !isSending) { user -> viewModel.edit { it.copy(from = user.id) } }

                RecipientsField("To", draft.to, !isSending, checked = error != null, trailing = {
                    if (!showCopies) TextButton(onClick = { showCopies = true }) { Text("Cc, Bcc") }
                }) { value -> viewModel.edit { it.copy(to = value) } }
                if (showCopies) {
                    RecipientsField("Cc", draft.cc, !isSending, checked = error != null) { value -> viewModel.edit { it.copy(cc = value) } }
                    RecipientsField("Bcc", draft.bcc, !isSending, checked = error != null) { value -> viewModel.edit { it.copy(bcc = value) } }
                }
                OutlinedTextField(
                    draft.subject, { value -> viewModel.edit { it.copy(subject = value) } }, Modifier.fillMaxWidth(),
                    enabled = !isSending,
                    label = { Text("Subject") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                viewModel.fileError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (draft.files.isNotEmpty()) Column {
                    draft.files.forEach { file -> FileRow(file, enabled = !isSending, onRemove = { viewModel.removeFile(file) }) }
                }
                OutlinedTextField(
                    draft.body, { value -> viewModel.edit { it.copy(body = value) } }, Modifier.fillMaxWidth(),
                    enabled = !isSending,
                    label = { Text("Message") },
                    minLines = 12,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }
        }
    }

    if (askDiscard) {
        AlertDialog(
            onDismissRequest = { askDiscard = false },
            title = { Text("Discard this mail?") },
            text = { Text("What you wrote is deleted.") },
            confirmButton = {
                TextButton(onClick = { askDiscard = false; viewModel.discard() }) {
                    Text("Discard", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { askDiscard = false }) { Text("Keep writing") } },
        )
    }
}

/** The account to send from, chosen from a menu. [sender] is null when the chosen one was removed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SenderField(users: List<User>, sender: User?, enabled: Boolean, onChoose: (User) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, onExpandedChange = { open = it && enabled }) {
        OutlinedTextField(
            sender?.email ?: "Choose an account", {},
            Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled),
            enabled = enabled,
            readOnly = true,
            label = { Text("From") },
            isError = sender == null,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            singleLine = true,
        )
        ExposedDropdownMenu(open, onDismissRequest = { open = false }) {
            users.forEach { user ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(user.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(user.email, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    onClick = { open = false; onChoose(user) },
                )
            }
        }
    }
}

/** Wrong addresses are pointed out once they're [checked], not while they're typed for the first time. */
@Composable
private fun RecipientsField(
    label: String,
    value: String,
    enabled: Boolean,
    checked: Boolean,
    trailing: @Composable (() -> Unit)? = null,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(label) },
        trailingIcon = trailing,
        isError = checked && remember(value) { parseRecipients(value).invalid.isNotEmpty() },
        maxLines = 5,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email),
    )
}

@Composable
private fun FileRow(file: OutgoingFile, enabled: Boolean, onRemove: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(FeatherIcons.Paperclip, contentDescription = null, modifier = Modifier.size(16.dp))
        Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Text(formatSize(file.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton(onClick = onRemove, enabled = enabled) {
            Icon(FeatherIcons.X, contentDescription = "Remove ${file.name}", modifier = Modifier.size(16.dp))
        }
    }
}
