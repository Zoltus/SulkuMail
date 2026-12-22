package fi.sulku.sulkumail.screens.manage_accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.icons.FeatherIcons
import compose.icons.feathericons.Mail
import compose.icons.feathericons.Settings
import compose.icons.feathericons.UserPlus
import fi.sulku.sulkumail.AccountsViewModel
import fi.sulku.sulkumail.AuthUiState
import fi.sulku.sulkumail.AuthViewModel
import fi.sulku.sulkumail.auth.AuthProvider
import fi.sulku.sulkumail.components.DeleteButton
import fi.sulku.sulkumail.data.model.SyncWindow
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import org.koin.compose.viewmodel.koinViewModel

@Preview
@Composable
fun ManageAccounts(
    modifier: Modifier = Modifier,
    viewModel: AccountsViewModel = koinViewModel(),
    authViewModel: AuthViewModel = koinViewModel(),
) {
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    var showDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.padding(25.dp)
    ) {
        Text(
            fontSize = 30.sp,
            text = "Manage accounts"
        )
        Spacer(Modifier.height(50.dp))
        val signingIn = authState as? AuthUiState.SigningIn
        Button(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp),
            enabled = signingIn == null,
            onClick = { showDialog = true }
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (signingIn != null) {
                    CircularProgressIndicator(modifier = Modifier.size(50.dp).padding(bottom = 8.dp))
                    Text("Signing in to ${signingIn.provider.label}…")
                } else {
                    Icon(
                        imageVector = FeatherIcons.UserPlus,
                        contentDescription = "Add Account",
                        modifier = Modifier.size(50.dp)
                            .padding(bottom = 8.dp),
                    )
                    Text("Add Account")
                }
            }
        }
        if (signingIn != null) {
            TextButton(
                modifier = Modifier.align(Alignment.CenterHorizontally),
                onClick = authViewModel::cancelSignIn,
            ) { Text("Cancel sign-in") }
        }
        UsersList(viewModel)
    }

    if (showDialog) {
        EmailProviderDialog(
            options = authViewModel.options,
            onDismiss = { showDialog = false },
            onSelect = { option ->
                showDialog = false
                authViewModel.addAccount(option)
            },
        )
    }

    (authState as? AuthUiState.Error)?.let { error ->
        AlertDialog(
            onDismissRequest = authViewModel::dismissError,
            title = { Text("Sign-in failed") },
            text = { Text(error.message) },
            confirmButton = { TextButton(onClick = authViewModel::dismissError) { Text("OK") } },
        )
    }
}


@Composable
fun EmailProviderDialog(
    options: List<AuthProvider>,
    onDismiss: () -> Unit,
    onSelect: (AuthProvider) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Email Provider") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (options.isEmpty()) Text("Adding accounts isn't supported on this platform yet.")
                options.forEach { option ->
                    MailRowCard(
                        text = option.provider.label,
                        secondatyText = option.description,
                        icon = FeatherIcons.Mail,
                        iconDesc = "Account Icon",
                        onClick = { onSelect(option) }
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}


// Todo 2 separate for mailprovider and user?
@Preview
@Composable
fun MailRowCard(
    text: String = "Gmail",
    secondatyText: String = "Google Account",
    icon: ImageVector = FeatherIcons.Mail,
    iconDesc: String = "Account Icon",
    onClick: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null, // Adds a settings button if not null
    onDelete: (() -> Unit)? = null // Adds delete button if not null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(icon, iconDesc)
            Column(
                modifier = Modifier.weight(1f).padding(start = 8.dp)
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = secondatyText,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (onSettings != null) {
                IconButton(onClick = onSettings) {
                    Icon(FeatherIcons.Settings, "Account settings", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (onDelete != null) {
                DeleteButton(
                    iconDesc = "Delete Account",
                    onDelete = onDelete
                )
            }

        }
    }
}

@Preview
@Composable
fun UsersList(viewModel: AccountsViewModel = koinViewModel()) {
    val accounts by viewModel.users.collectAsStateWithLifecycle()
    // Looked up by ID, so the dialog shows the saved value after a change.
    var settingsFor by remember { mutableStateOf<UserId?>(null) }
    var removing by remember { mutableStateOf<UserId?>(null) }

    Spacer(Modifier.height(16.dp))
    Text(
        fontSize = 20.sp,
        text = "Your accounts"
    )
    Spacer(Modifier.height(8.dp))

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // The raw String: on Android a list key must be a type a Bundle can store.
        items(accounts, key = { it.id.value }) { user ->
            MailRowCard(
                text = user.name,
                secondatyText = user.email,
                icon = FeatherIcons.Mail,
                iconDesc = "Account Icon",
                onSettings = { settingsFor = user.id },
                onDelete = { removing = user.id }
            )
        }
    }

    val removeError by viewModel.removeError.collectAsStateWithLifecycle()
    removeError?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissRemoveError,
            title = { Text("Couldn't remove the account") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = viewModel::dismissRemoveError) { Text("OK") } },
        )
    }

    accounts.find { it.id == settingsFor }?.let { user ->
        SyncWindowDialog(
            current = user.syncWindow,
            onSelect = { viewModel.setSyncWindow(user, it) },
            onDismiss = { settingsFor = null },
        )
    }

    accounts.find { it.id == removing }?.let { user ->
        RemoveAccountDialog(user, onRemove = { viewModel.removeUser(user) }, onDismiss = { removing = null })
    }
}

@Composable
private fun RemoveAccountDialog(user: User, onRemove: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove account?") },
        text = { Text("${user.email} and its downloaded mail are removed from this device. The mail stays in ${user.provider.label}.") },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onRemove() }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Picks how much older mail the account downloads; see [SyncWindow]. */
@Composable
private fun SyncWindowDialog(current: SyncWindow, onSelect: (SyncWindow) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mail history") },
        text = {
            Column {
                Text(
                    "How much mail from before you added this account to download. " +
                        "Mail that arrives after that is always kept, and sent mail and drafts are always downloaded in full.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                SyncWindow.entries.forEach { window ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = window == current, role = Role.RadioButton) { onSelect(window) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = window == current, onClick = null)
                        Text(window.label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
