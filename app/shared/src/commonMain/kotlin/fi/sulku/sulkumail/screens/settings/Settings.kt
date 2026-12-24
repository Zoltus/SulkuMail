package fi.sulku.sulkumail.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.icons.FeatherIcons
import compose.icons.feathericons.AlertCircle
import compose.icons.feathericons.AlertTriangle
import compose.icons.feathericons.CheckCircle
import compose.icons.feathericons.ChevronRight
import compose.icons.feathericons.Cpu
import compose.icons.feathericons.Globe
import compose.icons.feathericons.Layers
import compose.icons.feathericons.Link
import compose.icons.feathericons.Plus
import compose.icons.feathericons.Shield
import compose.icons.feathericons.User
import compose.icons.feathericons.X
import fi.sulku.sulkumail.AiSettingsViewModel
import fi.sulku.sulkumail.AiTest
import fi.sulku.sulkumail.RemoteContentViewModel
import fi.sulku.sulkumail.data.model.AiSettings
import fi.sulku.sulkumail.data.model.CustomFolder
import fi.sulku.sulkumail.data.model.DEFAULT_SUMMARY_INSTRUCTIONS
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
        Column(Modifier.widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(32.dp)) {
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
            CustomFoldersSection(customFolders, onNewFolder, onEditFolder)
            AiSettingsSection()
            RemoteContentSection()
            BackgroundSection()
        }
    }
}

/** The combined folders, to edit or add to. They are opened from the side drawer. */
@Composable
private fun CustomFoldersSection(folders: List<CustomFolder>, onNew: () -> Unit, onEdit: (CustomFolder) -> Unit) {
    SettingsSection(
        title = "Combined folders",
        description = "Show mail from several folders in one list, e.g. every account's inbox. They appear in the side menu.",
    ) {
        folders.forEach { folder ->
            SettingsRow(FeatherIcons.Layers, folder.name, onClick = { onEdit(folder) }, onClickLabel = "Edit") {
                RowIcon(FeatherIcons.ChevronRight, Modifier.padding(end = 8.dp))
            }
            RowDivider()
        }
        val accent = MaterialTheme.colorScheme.primary
        SettingsRow(FeatherIcons.Plus, "New combined folder", color = accent, iconColor = accent, onClick = onNew)
    }
}

/** The senders and sites allowed from the mail view, to take back, and whether links ask. */
@Composable
private fun RemoteContentSection(viewModel: RemoteContentViewModel = koinViewModel()) {
    val rules = viewModel.rules.collectAsStateWithLifecycle().value ?: return
    SettingsSection(
        title = "Remote content",
        description = "Images and other content from the internet are blocked, except from senders and sites you allow in a mail.",
    ) {
        if (rules.senders.isEmpty() && rules.sites.isEmpty()) {
            SettingsRow(FeatherIcons.Shield, "Nothing is allowed yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val senders = rules.senders.sorted()
        val sites = rules.sites.sorted()
        senders.forEachIndexed { index, sender ->
            if (index > 0) RowDivider()
            AllowedRow(FeatherIcons.User, sender) { viewModel.update { it.copy(senders = it.senders - sender) } }
        }
        sites.forEachIndexed { index, site ->
            if (index > 0 || senders.isNotEmpty()) RowDivider()
            AllowedRow(FeatherIcons.Globe, site) { viewModel.update { it.copy(sites = it.sites - site) } }
        }
    }
    SettingsSection(title = "Links", description = "Links that look suspicious, or are in spam, always ask first.") {
        SwitchRow(FeatherIcons.Link, "Ask before opening links", rules.askAboutLinks) { on -> viewModel.update { it.copy(askAboutLinks = on) } }
    }
}

@Composable
private fun AllowedRow(icon: ImageVector, name: String, onRemove: () -> Unit) {
    SettingsRow(icon, name) {
        IconButton(onClick = onRemove) { RowIcon(FeatherIcons.X, contentDescription = "Block $name again") }
    }
}

@Composable
private fun AiSettingsSection(viewModel: AiSettingsViewModel = koinViewModel()) {
    val saved = viewModel.settings.collectAsStateWithLifecycle().value ?: return
    val test by viewModel.test.collectAsStateWithLifecycle()
    // Edited here and only stored on Save; keyed by the stored value so it shows once loaded.
    var baseUrl by rememberSaveable(saved) { mutableStateOf(saved.baseUrl) }
    var model by rememberSaveable(saved) { mutableStateOf(saved.model) }
    // Not saveable: that would copy the key unencrypted into Android's saved screen state.
    val apiKey = remember(saved) { TextFieldState(saved.apiKey) }
    var instructions by rememberSaveable(saved) { mutableStateOf(saved.summaryInstructions) }
    val edited = saved.copy(baseUrl = baseUrl, model = model, apiKey = apiKey.text.toString(), summaryInstructions = instructions)

    SettingsSection(
        title = "AI",
        description = "Use your own AI server with an OpenAI-compatible API, like Ollama on your computer. " +
            "Mail is sent only to this server.",
    ) {
        SwitchRow(FeatherIcons.Cpu, "Use AI", saved.isEnabled) { on -> viewModel.save(saved.copy(isEnabled = on)) }
        if (!saved.isEnabled) return@SettingsSection
        RowDivider()
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                baseUrl, { baseUrl = it }, Modifier.fillMaxWidth(),
                label = { Text("Server address") },
                supportingText = { Text("Ollama: http://localhost:11434/v1") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            if (isUnencryptedServer(baseUrl)) {
                Message(
                    FeatherIcons.AlertTriangle,
                    "This connection isn't encrypted: others on the network can read your mail and API key. " +
                        "Use an https address, or only a network you trust.",
                    MaterialTheme.colorScheme.error,
                    MaterialTheme.typography.bodySmall,
                )
            }
            OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("Model") }, singleLine = true)
            OutlinedSecureTextField(apiKey, Modifier.fillMaxWidth(), label = { Text("API key (optional)") })
            Column {
                OutlinedTextField(
                    instructions, { instructions = it }, Modifier.fillMaxWidth(),
                    label = { Text("How to summarize") },
                    supportingText = { Text("Instructions to the AI, e.g. length, language or what to point out.") },
                    minLines = 3,
                )
                if (instructions != DEFAULT_SUMMARY_INSTRUCTIONS) {
                    TextButton(onClick = { instructions = DEFAULT_SUMMARY_INSTRUCTIONS }) { Text("Use default instructions") }
                }
            }
        }
        RowDivider()
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (val result = test) {
                AiTest.Idle -> {}
                AiTest.Running -> Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        "Asking the AI server...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                is AiTest.Done ->
                    if (result.ok) Message(FeatherIcons.CheckCircle, "Works: ${result.message}", MaterialTheme.colorScheme.primary)
                    else Message(FeatherIcons.AlertCircle, result.message, MaterialTheme.colorScheme.error)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                OutlinedButton(onClick = { viewModel.test(edited) }, enabled = test != AiTest.Running) { Text("Test") }
                Button(onClick = { viewModel.save(edited) }, enabled = edited != saved) { Text("Save") }
            }
        }
    }
}

/** A titled group of settings, with [content] on a panel of its own. */
@Composable
internal fun SettingsSection(title: String, description: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )
        Surface(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(content = content)
        }
    }
}

/** One line of a [SettingsSection], clickable if there's an [onClick]. */
@Composable
internal fun SettingsRow(
    icon: ImageVector,
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurface,
    iconColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 52.dp)
            .padding(start = 16.dp, end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(icon, tint = iconColor)
        Text(
            text,
            Modifier.weight(1f),
            color = color,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        trailing()
    }
}

@Composable
private fun RowIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) = Icon(icon, contentDescription, modifier.size(20.dp), tint)

/** Fainter than the theme's dividers, which separate whole parts of the app. */
@Composable
internal fun RowDivider() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

@Composable
internal fun Message(
    icon: ImageVector,
    text: String,
    color: Color,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, Modifier.size(18.dp), tint = color)
        Text(text, style = style, color = color)
    }
}
