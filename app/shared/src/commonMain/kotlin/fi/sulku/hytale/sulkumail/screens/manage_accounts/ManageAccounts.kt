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
import fi.sulku.hytale.sulkumail.components.DeleteButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Preview
@Composable
fun ManageAccounts(
    modifier: Modifier = Modifier
) {
    //  val authVm = koinViewModel<AuthViewModel>() //todo authviewmodel
    var showDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.padding(25.dp)
    ) {
        Text(
            fontSize = 30.sp,
            text = "Manage accounts"
        )
        Spacer(Modifier.height(50.dp))
        Button(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp),
            onClick = { showDialog = true }
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = FeatherIcons.UserPlus,
                    contentDescription = "Add Account",
                    modifier = Modifier.size(50.dp)
                        .padding(bottom = 8.dp),
                )
                Text("Add Account")
            }
        }
        UsersList()
    }

    if (showDialog) {
        EmailProviderDialog(
            onDismiss = { showDialog = false },
        )
    }
}


@Composable
fun EmailProviderDialog(
    onDismiss: () -> Unit
) {

    // todo redo this?
    fun startAuth(startAuth: () -> Unit) {
        onDismiss()
        // todo move to other place? and have suspend?
        CoroutineScope(Dispatchers.IO).launch {
            try {
              //  authVm.startGoogleAuth()
                startAuth()
            } catch (e: Exception) { // todo  AuthException
                //todo popup dialog
                println("Auth exception " + e.message)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Email Provider") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MailRowCard(
                    text = "Gmail",
                    secondatyText = "Google Account",
                    icon = FeatherIcons.Mail,
                    iconDesc = "Account Icon",
                    onClick = {
                        startAuth {
                        /*authVm.startGoogleAuth()*/
                        }
                    }
                )

                MailRowCard(
                    text = "Outlook",
                    secondatyText = "Outkook, Hotmail, Live, MSN",
                    icon = FeatherIcons.Mail,
                    iconDesc = "Account Icon",
                    onClick = {
                        startAuth {
                        /*authVm.startOutlookAuth()*/
                        }
                    }
                )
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


// Todo temp
@Serializable
data class Account(val accountInfo: AccountInfo)

@Serializable
data class AccountInfo(
    var displayName: String? = null,
    val name: String,
    val email: String,
    val photoUrl: String? = null
)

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
fun UsersList() {
    val scope = rememberCoroutineScope()
    //val userVm = koinInject<AccountsViewModel>()
    //  val users by userVm.users.collectAsState(initial = emptyList())
    //Todo temp
    val accounts = listOf(
        Account(AccountInfo(name = "John Doe", email = "test@gmail.com")),
        Account(AccountInfo(name = "Jane Smith", email = "jane.smith@example.com")),
    )

    Spacer(Modifier.height(16.dp))
    Text(
        fontSize = 20.sp,
        text = "Your accounts"
    )
    Spacer(Modifier.height(8.dp))

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(accounts) { user ->
            MailRowCard(
                text = user.accountInfo.name,
                secondatyText = user.accountInfo.email,
                icon = FeatherIcons.Mail,
                iconDesc = "Account Icon",
                onClick = { },
                onDelete = {
                    scope.launch {
                        //  userVm.removeUser(user) TODO removeUser
                    }
                }
            )
        }
    }
}