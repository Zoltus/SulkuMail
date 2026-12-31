package fi.sulku.sulkumail.screens.mails

import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import compose.icons.FeatherIcons
import compose.icons.feathericons.Mail
import compose.icons.feathericons.Star
import compose.icons.feathericons.Trash2
import fi.sulku.sulkumail.data.model.Mail

/** The right-click menu for the [chosen] mails. Offers only what would change some of them. */
@Composable
internal fun MailMenu(
    chosen: List<Mail>,
    actions: MailActions,
    onTrash: (List<Mail>) -> Unit,
    close: () -> Unit,
) {
    @Composable
    fun Item(text: String, icon: ImageVector, action: () -> Unit) = DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { Icon(icon, contentDescription = null, Modifier.size(18.dp)) },
        onClick = { close(); action() },
    )
    if (chosen.any { !it.isStarred }) Item("Star", FeatherIcons.Star) { actions.star(chosen, true) }
    if (chosen.any { it.isStarred }) Item("Remove star", FeatherIcons.Star) { actions.star(chosen, false) }
    if (chosen.any { !it.isRead }) Item("Mark as read", FeatherIcons.Mail) { actions.read(chosen, true) }
    if (chosen.any { it.isRead }) Item("Mark as unread", FeatherIcons.Mail) { actions.read(chosen, false) }
    if (chosen.any { !it.isInTrash }) Item("Move to trash", FeatherIcons.Trash2) { onTrash(chosen) }
}
