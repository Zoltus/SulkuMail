package fi.sulku.sulkumail.screens.mails

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.icons.FeatherIcons
import compose.icons.feathericons.Edit2
import compose.icons.feathericons.RefreshCw
import fi.sulku.sulkumail.MailsViewModel
import fi.sulku.sulkumail.ShownFolder
import fi.sulku.sulkumail.SyncState
import fi.sulku.sulkumail.components.StarButton
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.displayNameOf
import fi.sulku.sulkumail.data.model.label
import fi.sulku.sulkumail.navigation.Route
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.time.Clock
import kotlin.time.Instant

/** One account's folder, or a custom folder with several; [onEdit] edits the custom folder. */
@Composable
fun MailsScreen(
    route: Route.MailList,
    onOpen: (Mail) -> Unit,
    onEdit: (Route.CustomFolderRoute) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MailsViewModel = koinViewModel { parametersOf(route) },
) {
    val mails by viewModel.mails.collectAsStateWithLifecycle()
    val shown by viewModel.shown.collectAsStateWithLifecycle()
    val customFolder by viewModel.customFolder.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    val changeError by viewModel.changeError.collectAsStateWithLifecycle()
    val syncing = syncState == SyncState.Syncing
    // Rows name their account when there's more than one.
    val accounts = shown.map { it.user }.distinct()
    val accountOf = if (accounts.size > 1) accounts.associate { it.id to it.email } else emptyMap()

    Column(modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(start = 25.dp, top = 25.dp, end = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                val (title, subtitle) = when (route) {
                    is Route.MailsRoute -> {
                        val user = shown.firstOrNull()?.user
                        (user?.let { route.folder.label(it.provider) } ?: route.folder.label) to (user?.email ?: "Account removed")
                    }
                    is Route.CustomFolderRoute -> customFolder?.name.orEmpty() to describe(shown)
                }
                Text(title, style = MaterialTheme.typography.headlineMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (route is Route.CustomFolderRoute) {
                IconButton(onClick = { onEdit(route) }) {
                    Icon(FeatherIcons.Edit2, contentDescription = "Edit folder")
                }
            }
            IconButton(onClick = viewModel::refresh, enabled = shown.isNotEmpty() && !syncing) {
                Icon(FeatherIcons.RefreshCw, contentDescription = "Refresh")
            }
        }
        // Same height either way, so the list doesn't jump when a fetch starts or ends.
        if (syncing) LinearProgressIndicator(Modifier.fillMaxWidth()) else Spacer(Modifier.height(4.dp))

        listOfNotNull((syncState as? SyncState.Error)?.message, changeError).forEach {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 25.dp, vertical = 8.dp))
        }
        if (mails.isEmpty() && !syncing) {
            Text(
                if (route is Route.CustomFolderRoute && shown.isEmpty()) "No folders chosen. Edit this folder to choose some."
                else "No mail here yet.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(25.dp),
            )
        }
        LazyColumn(Modifier.fillMaxSize()) {
            // Mail IDs are only unique within an account.
            items(mails, key = { "${it.userId.value}/${it.id.value}" }) { mail ->
                MailRow(mail, accountOf[mail.userId], onClick = { onOpen(mail) }, onStar = { viewModel.setStarred(mail, it) })
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun MailRow(mail: Mail, account: String?, onClick: () -> Unit, onStar: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 25.dp, top = 10.dp, end = 12.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MailSummaryLines(mail, account, Modifier.weight(1f))
        StarButton(mail.isStarred, onStar)
    }
}

/** Sender, [account] (if given) and time, subject, and preview; bold while unread. */
@Composable
private fun MailSummaryLines(mail: Mail, account: String?, modifier: Modifier) {
    val weight = if (mail.isRead) FontWeight.Normal else FontWeight.Bold
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                displayNameOf(mail.sender),
                fontWeight = weight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (account != null) {
                Text(
                    account,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp).widthIn(max = 180.dp),
                )
            }
            Text(
                formatReceivedTime(mail.receivedAtEpochMillis),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Text(mail.subject.ifBlank { "(no subject)" }, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            mail.preview,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** E.g. "Inbox from 10 accounts" or "3 folders from 2 accounts". */
private fun describe(shown: List<ShownFolder>): String {
    val accounts = shown.map { it.user.id }.distinct().size
    val folders = shown.map { it.folder }.distinct()
    val what = if (folders.size == 1) folders.single().label else "${shown.size} folders"
    return when (accounts) {
        0 -> "No folders chosen"
        1 -> "$what from 1 account"
        else -> "$what from $accounts accounts"
    }
}

private fun formatReceivedTime(epochMillis: Long): String {
    val zone = TimeZone.currentSystemDefault()
    val received = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(zone)
    val today = Clock.System.now().toLocalDateTime(zone).date
    val date = received.date
    return when {
        date == today -> "${received.hour}:${received.minute.toString().padStart(2, '0')}"
        date.year == today.year -> "${date.day}.${date.month.number}."
        else -> "${date.day}.${date.month.number}.${date.year}"
    }
}
