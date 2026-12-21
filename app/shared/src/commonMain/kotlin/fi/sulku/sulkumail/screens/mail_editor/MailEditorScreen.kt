package fi.sulku.sulkumail.screens.mail_editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// TODO: writing and sending mail. Outlook needs the Mail.Send scope for it again.
@Composable
fun MailEditorScreen(modifier: Modifier = Modifier) {
    Column(modifier.padding(25.dp)) {
        Text("New mail", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Writing mail isn't supported yet.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}
