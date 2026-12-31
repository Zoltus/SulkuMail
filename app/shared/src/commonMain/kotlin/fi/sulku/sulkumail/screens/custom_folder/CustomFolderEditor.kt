package fi.sulku.sulkumail.screens.custom_folder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fi.sulku.sulkumail.CustomFolderEditorViewModel
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.label
import fi.sulku.sulkumail.navigation.Route
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Names a combined folder and chooses the account folders it shows. */
@Composable
fun CustomFolderEditorScreen(
    route: Route.CustomFolderEditor,
    onSaved: (id: String) -> Unit,
    onDeleted: (id: String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CustomFolderEditorViewModel = koinViewModel { parametersOf(route) },
) {
    val users by viewModel.users.collectAsStateWithLifecycle()
    val draft = viewModel.draft ?: return

    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(25.dp).wrapContentWidth(Alignment.Start).widthIn(max = 600.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(if (viewModel.isNew) "New combined folder" else "Edit combined folder", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Shows mail from the folders you choose in one list, e.g. every account's inbox.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            draft.name, viewModel::setName, Modifier.fillMaxWidth(),
            label = { Text("Name") },
            placeholder = { Text("e.g. All inboxes") },
            singleLine = true,
        )

        Text("Every account", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
        Text(
            "Also includes accounts you add later.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FolderChips(
            isSelected = { it in draft.everyAccount },
            label = { it.label },
            onToggle = viewModel::toggleEveryAccount,
        )

        users.forEach { user ->
            Column(Modifier.padding(top = 16.dp)) {
                Text(user.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    user.email,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FolderChips(
                isSelected = { draft.includes(user.id, it) },
                label = { it.label(user.provider) },
                // Already in through "Every account".
                isEnabled = { it !in draft.everyAccount },
                onToggle = { viewModel.toggle(user.id, it) },
            )
        }

        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { viewModel.save(onSaved) }, enabled = draft.name.isNotBlank()) { Text("Save") }
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
            if (!viewModel.isNew) {
                TextButton(onClick = { viewModel.delete(onDeleted) }) {
                    Text("Delete folder", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (!viewModel.isNew) {
            Text(
                "Deleting it keeps the mail in its accounts.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FolderChips(
    isSelected: (Folder) -> Boolean,
    label: (Folder) -> String,
    onToggle: (Folder) -> Unit,
    isEnabled: (Folder) -> Boolean = { true },
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Folder.real.forEach { folder ->
            FilterChip(
                selected = isSelected(folder),
                onClick = { onToggle(folder) },
                label = { Text(label(folder)) },
                enabled = isEnabled(folder),
            )
        }
    }
}
