package fi.sulku.sulkumail.screens.mails

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import compose.icons.feathericons.RefreshCw
import fi.sulku.sulkumail.MailsViewModel
import fi.sulku.sulkumail.SyncState
import fi.sulku.sulkumail.components.StarButton
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.User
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

@Composable
fun MailsScreen(
    user: User?,
    route: Route.MailsRoute,
    onOpen: (Mail) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MailsViewModel = koinViewModel { parametersOf(route) },
) {
    val mails by viewModel.mails.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    val changeError by viewModel.changeError.collectAsStateWithLifecycle()
    val syncing = syncState == SyncState.Syncing

    Column(modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(start = 25.dp, top = 25.dp, end = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    user?.let { route.folder.label(it.provider) } ?: route.folder.label,
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    user?.email ?: "Account removed",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = viewModel::refresh, enabled = user != null && !syncing) {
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
                "No mail here yet.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(25.dp),
            )
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(mails, key = { it.id.value }) { mail ->
                MailRow(mail, onClick = { onOpen(mail) }, onStar = { viewModel.setStarred(mail, it) })
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun MailRow(mail: Mail, onClick: () -> Unit, onStar: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 25.dp, top = 10.dp, end = 12.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MailSummaryLines(mail, Modifier.weight(1f))
        StarButton(mail.isStarred, onStar)
    }
}

/** Sender and time, subject, and preview; bold while unread. */
@Composable
private fun MailSummaryLines(mail: Mail, modifier: Modifier) {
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
