package fi.sulku.sulkumail.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.icons.FeatherIcons
import compose.icons.feathericons.Edit2
import compose.icons.feathericons.X
import fi.sulku.sulkumail.AiSettingsViewModel
import fi.sulku.sulkumail.AiTest
import fi.sulku.sulkumail.RemoteContentViewModel
import fi.sulku.sulkumail.data.model.AiSettings
import fi.sulku.sulkumail.data.model.CustomFolder
import fi.sulku.sulkumail.data.model.DEFAULT_SUMMARY_INSTRUCTIONS
import fi.sulku.sulkumail.data.model.RemoteContentRules
import fi.sulku.sulkumail.data.model.isUnencryptedServer
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun SettingsScreen(
    customFolders: List<CustomFolder>,
    onNewFolder: () -> Unit,
    onEditFolder: (CustomFolder) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(25.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)
        CustomFoldersSection(customFolders, onNewFolder, onEditFolder, Modifier.padding(top = 24.dp))
        AiSettingsSection(Modifier.padding(top = 24.dp))
        RemoteContentSection(Modifier.padding(top = 24.dp))
    }
}

/** The combined folders, to edit or add to. They are opened from the side drawer. */
@Composable
private fun CustomFoldersSection(
    folders: List<CustomFolder>,
    onNew: () -> Unit,
    onEdit: (CustomFolder) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.widthIn(max = 600.dp)) {
        Text("Combined folders", style = MaterialTheme.typography.titleLarge)
        Text(
            "Show mail from several folders in one list, e.g. every account's inbox. They appear in the side menu.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        folders.forEach { folder ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(folder.name, Modifier.weight(1f))
                IconButton(onClick = { onEdit(folder) }) {
                    Icon(FeatherIcons.Edit2, contentDescription = "Edit ${folder.name}")
                }
            }
        }
        OutlinedButton(onClick = onNew, Modifier.padding(top = 8.dp)) { Text("Combine folders") }
    }
}

/** The senders and sites allowed from the mail view, to take back. */
@Composable
private fun RemoteContentSection(modifier: Modifier = Modifier, viewModel: RemoteContentViewModel = koinViewModel()) {
    val rules = viewModel.rules.collectAsStateWithLifecycle().value ?: return
    Column(modifier.widthIn(max = 600.dp)) {
        Text("Remote content", style = MaterialTheme.typography.titleLarge)
        Text(
            if (rules == RemoteContentRules()) "Blocked in every mail. Senders and sites you allow are listed here."
            else "Blocked, except from these senders and sites:",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        rules.senders.sorted().forEach { sender ->
            AllowedRow(sender, onRemove = { viewModel.update { it.copy(senders = it.senders - sender) } })
        }
        rules.sites.sorted().forEach { site ->
            AllowedRow(site, onRemove = { viewModel.update { it.copy(sites = it.sites - site) } })
        }
    }
}

@Composable
private fun AllowedRow(name: String, onRemove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f))
        IconButton(onClick = onRemove) { Icon(FeatherIcons.X, contentDescription = "Block again") }
    }
}

@Composable
private fun AiSettingsSection(modifier: Modifier = Modifier, viewModel: AiSettingsViewModel = koinViewModel()) {
    val saved = viewModel.settings.collectAsStateWithLifecycle().value ?: return
    val test by viewModel.test.collectAsStateWithLifecycle()
    // Edited here and only stored on Save; keyed by the stored value so it shows once loaded.
    var baseUrl by rememberSaveable(saved) { mutableStateOf(saved.baseUrl) }
    var model by rememberSaveable(saved) { mutableStateOf(saved.model) }
    // Not saveable: that would copy the key unencrypted into Android's saved screen state.
    val apiKey = remember(saved) { TextFieldState(saved.apiKey) }
    var instructions by rememberSaveable(saved) { mutableStateOf(saved.summaryInstructions) }
    val edited = AiSettings(baseUrl, model, apiKey.text.toString(), instructions)

    Column(modifier.widthIn(max = 600.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("AI", style = MaterialTheme.typography.titleLarge)
        Text(
            "Use your own AI server with an OpenAI-compatible API, like Ollama on your computer. " +
                "Mail is sent only to this server.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            baseUrl, { baseUrl = it }, Modifier.fillMaxWidth(),
            label = { Text("Server address") },
            supportingText = { Text("Ollama: http://localhost:11434/v1") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        if (isUnencryptedServer(baseUrl)) {
            Text(
                "This connection isn't encrypted: others on the network can read your mail and API key. " +
                    "Use an https address, or only a network you trust.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("Model") }, singleLine = true)
        OutlinedSecureTextField(apiKey, Modifier.fillMaxWidth(), label = { Text("API key (optional)") })
        OutlinedTextField(
            instructions, { instructions = it }, Modifier.fillMaxWidth(),
            label = { Text("How to summarize") },
            supportingText = { Text("Instructions to the AI, e.g. length, language or what to point out.") },
            minLines = 3,
        )
        if (instructions != DEFAULT_SUMMARY_INSTRUCTIONS) {
            TextButton(onClick = { instructions = DEFAULT_SUMMARY_INSTRUCTIONS }) { Text("Use the default") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { viewModel.save(edited) }, enabled = edited != saved) { Text("Save") }
            OutlinedButton(onClick = { viewModel.test(edited) }, enabled = test != AiTest.Running) { Text("Test") }
        }
        when (val result = test) {
            AiTest.Idle -> {}
            AiTest.Running -> Text("Asking the AI server...", color = MaterialTheme.colorScheme.onSurfaceVariant)
            is AiTest.Done -> Text(
                if (result.ok) "Works: ${result.message}" else result.message,
                color = if (result.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        }
    }
}
