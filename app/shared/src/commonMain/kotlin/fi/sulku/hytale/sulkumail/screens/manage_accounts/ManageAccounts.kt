package fi.sulku.hytale.sulkumail.screens.manage_accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.icons.FeatherIcons
import compose.icons.feathericons.Mail
import compose.icons.feathericons.UserPlus
import fi.sulku.hytale.sulkumail.AccountsViewModel
import fi.sulku.hytale.sulkumail.AuthUiState
import fi.sulku.hytale.sulkumail.AuthViewModel
import fi.sulku.hytale.sulkumail.auth.MailProvider
import fi.sulku.hytale.sulkumail.components.DeleteButton
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

@Preview
@Composable
fun ManageAccounts(
    modifier: Modifier = Modifier,
    viewModel: AccountsViewModel = koinViewModel(),
    authViewModel: AuthViewModel = koinViewModel(),
) {
    val authState by authViewModel.uiState.collectAsState()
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
            providers = authViewModel.providers,
            onDismiss = { showDialog = false },
            onSelect = { provider ->
                showDialog = false
                authViewModel.addAccount(provider)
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
    providers: List<MailProvider>,
    onDismiss: () -> Unit,
    onSelect: (MailProvider) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Email Provider") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (providers.isEmpty()) Text("Adding accounts isn't supported on this platform yet.")
                providers.forEach { provider ->
                    MailRowCard(
                        text = provider.label,
                        secondatyText = when (provider) {
                            MailProvider.GOOGLE -> "Google Account"
                            MailProvider.OUTLOOK -> "Outlook, Hotmail, Live, MSN"
                        },
                        icon = FeatherIcons.Mail,
                        iconDesc = "Account Icon",
                        onClick = { onSelect(provider) }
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
    onClick: () -> Unit = { },
    onDelete: (() -> Unit)? = null // Adds delete button if not null
) {
    val interactionSource = remember { MutableInteractionSource() }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .hoverable(interactionSource)
            .clickable { onClick() }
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
            if (onDelete != null) {
                DeleteButton(
                    iconDesc = "Delete Account",
                    interactionSource = interactionSource,
                    onDelete = onDelete
                )
            }

        }
    }
}

@Preview
@Composable
fun UsersList(viewModel: AccountsViewModel = koinViewModel()) {
    val scope = rememberCoroutineScope()
    val accounts by viewModel.users.collectAsState()

    Spacer(Modifier.height(16.dp))
    Text(
        fontSize = 20.sp,
        text = "Your accounts"
    )
    Spacer(Modifier.height(8.dp))

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(accounts, key = { it.id }) { user ->
            MailRowCard(
                text = user.name,
                secondatyText = user.email,
                icon = FeatherIcons.Mail,
                iconDesc = "Account Icon",
                onClick = { viewModel.selectUser(user) },
                onDelete = {
                    scope.launch {
                        viewModel.removeUser(user)
                    }
                }
            )
        }
    }
}
