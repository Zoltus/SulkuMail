package fi.sulku.hytale.sulkumail.screens.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fi.sulku.hytale.sulkumail.AccountsViewModel
import org.koin.compose.viewmodel.koinViewModel

@Preview
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: AccountsViewModel = koinViewModel()
) {
    val selectedUser by viewModel.selectedUser.collectAsStateWithLifecycle()
    Text("Settings: ${selectedUser?.name ?: "No user selected"}", modifier = modifier)
}
