package fi.sulku.hytale.sulkumail.screens.mails

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fi.sulku.hytale.sulkumail.data.model.Folder
import fi.sulku.hytale.sulkumail.data.model.User
import fi.sulku.hytale.sulkumail.data.model.label

@Composable
fun MailsScreen(user: User?, folder: Folder, modifier: Modifier = Modifier) {
    Column(modifier.padding(25.dp)) {
        Text(user?.let { folder.label(it.provider) } ?: folder.label, style = MaterialTheme.typography.headlineMedium)
        Text(
            user?.email ?: "Account removed",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Text("Mail isn't fetched yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
