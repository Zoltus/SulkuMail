package fi.sulku.sulkumail.screens.mail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.icons.FeatherIcons
import compose.icons.feathericons.ArrowLeft
import compose.icons.feathericons.Mail
import compose.icons.feathericons.Paperclip
import compose.icons.feathericons.RefreshCw
import compose.icons.feathericons.Trash2
import compose.icons.feathericons.X
import fi.sulku.sulkumail.MailViewModel
import fi.sulku.sulkumail.RemoteContentViewModel
import fi.sulku.sulkumail.SaveState
import fi.sulku.sulkumail.SyncState
import fi.sulku.sulkumail.components.HtmlView
import fi.sulku.sulkumail.components.StarButton
import fi.sulku.sulkumail.components.dateTimeOf
import fi.sulku.sulkumail.components.hasRemoteContent
import fi.sulku.sulkumail.components.isExternalLink
import fi.sulku.sulkumail.components.linkWarning
import fi.sulku.sulkumail.components.plainTextToHtml
import fi.sulku.sulkumail.components.remoteSites
import fi.sulku.sulkumail.components.strictUrl
import fi.sulku.sulkumail.components.withoutTracking
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.RemoteContent
import fi.sulku.sulkumail.data.model.RemoteContentRules
import fi.sulku.sulkumail.data.model.displayNameOf
import fi.sulku.sulkumail.data.model.emailOf
import fi.sulku.sulkumail.data.model.withoutDirectionMarks
import fi.sulku.sulkumail.navigation.Route
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.compose.rememberFileSaverLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun MailScreen(
    route: Route.MailRoute,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MailViewModel = koinViewModel { parametersOf(route) },
    remoteContentViewModel: RemoteContentViewModel = koinViewModel(),
) {
    val remoteContentRules by remoteContentViewModel.rules.collectAsStateWithLifecycle()
    val mail by viewModel.mail.collectAsStateWithLifecycle()
    val downloadState by viewModel.downloadState.collectAsStateWithLifecycle()
    val isAiEnabled by viewModel.isAiEnabled.collectAsStateWithLifecycle()
    val summaryState by viewModel.summaryState.collectAsStateWithLifecycle()
    val changeError by viewModel.changeError.collectAsStateWithLifecycle()
    val deleting by viewModel.deleting.collectAsStateWithLifecycle()
    val attachmentSaves by viewModel.attachmentSaves.collectAsStateWithLifecycle()

    // Closes once the mail is gone: deleted here, or found missing on the server by a refresh.
    LaunchedEffect(viewModel) {
        viewModel.mail.dropWhile { it == null }.first { it == null }
        onBack()
    }

    // A saved summary starts closed, so the mail itself gets the space.
    var showSummary by rememberSaveable { mutableStateOf(false) }

    BoxWithConstraints(modifier.fillMaxSize()) {
        // Wide windows have room for the subject between the buttons; phones show it below them.
        val subjectInBar = maxWidth >= 600.dp
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.height(44.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(FeatherIcons.ArrowLeft, contentDescription = "Back") }
                if (subjectInBar) Subject(mail, maxLines = 1, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
                mail?.let {
                    if (isAiEnabled && it.body != null) {
                        TextButton(
                            onClick = {
                                showSummary = !showSummary
                                if (it.summary == null) {
                                    showSummary = true
                                    viewModel.summarize()
                                }
                            },
                            enabled = summaryState != SyncState.Syncing,
                        ) {
                            Text(
                                when {
                                    summaryState == SyncState.Syncing -> "Summarizing..."
                                    it.summary == null -> "Summarize"
                                    showSummary -> "Hide summary"
                                    else -> "Show summary"
                                }
                            )
                        }
                    }
                    IconButton(onClick = { viewModel.setRead(!it.isRead) }) {
                        Icon(FeatherIcons.Mail, contentDescription = if (it.isRead) "Mark as unread" else "Mark as read")
                    }
                    StarButton(it.isStarred, viewModel::setStarred)
                    if (it.folder != Folder.TRASH) {
                        IconButton(onClick = viewModel::delete, enabled = !deleting) {
                            Icon(FeatherIcons.Trash2, contentDescription = "Move to trash")
                        }
                    }
                }
            }
            if (!subjectInBar) Subject(mail, maxLines = 2, Modifier.padding(horizontal = 25.dp))
            mail?.let { MailHeader(it, Modifier.padding(horizontal = 25.dp)) }
            // Same height either way, so the content doesn't jump when it ends.
            if (downloadState == SyncState.Syncing || deleting) LinearProgressIndicator(Modifier.fillMaxWidth())
            else Spacer(Modifier.height(4.dp))

            changeError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 25.dp, vertical = 4.dp))
            }
            mail?.let {
                MailContent(
                    mail = it,
                    downloadState = downloadState,
                    onRetry = viewModel::downloadContent,
                    remoteContentRules = remoteContentRules,
                    onChangeRules = remoteContentViewModel::update,
                ) {
                    Column(Modifier.heightIn(max = 140.dp).verticalScroll(rememberScrollState())) {
                        it.attachments.forEach { attachment ->
                            AttachmentRow(attachment, attachmentSaves[attachment.id], onSave = { file -> viewModel.saveAttachment(attachment, file) })
                        }
                    }
                    if (isAiEnabled && showSummary) Summary(it.summary, summaryState, onSummarize = viewModel::summarize, onClose = { showSummary = false })
                }
            }
        }
    }
}

@Composable
private fun Subject(mail: Mail?, maxLines: Int, modifier: Modifier) = Text(
    mail?.subject?.ifBlank { "(no subject)" }.orEmpty(),
    style = MaterialTheme.typography.titleMedium,
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
    modifier = modifier,
)

@Composable
private fun MailContent(
    mail: Mail,
    downloadState: SyncState,
    onRetry: () -> Unit,
    remoteContentRules: RemoteContentRules?,
    onChangeRules: ((RemoteContentRules) -> RemoteContentRules) -> Unit,
    extras: @Composable () -> Unit,
) {
    var showRemoteOnce by rememberSaveable(mail.id.value) { mutableStateOf(false) }
    var remoteBarClosed by rememberSaveable(mail.id.value) { mutableStateOf(false) }
    // Searched in the background, for the same reason as in HtmlView. Null until that's done.
    val remoteSites by produceState<Set<String>?>(null, mail.bodyHtml) {
        value = withContext(Dispatchers.Default) { mail.bodyHtml?.let(::remoteSites).orEmpty() }
    }
    val hasRemoteContent by produceState(false, mail.bodyHtml) {
        value = withContext(Dispatchers.Default) { mail.bodyHtml?.let(::hasRemoteContent) == true }
    }
    val sites = remoteSites.orEmpty()
    val remoteContent = if (showRemoteOnce) RemoteContent.All
    else remoteContentRules?.allowedFor(mail, sites) ?: RemoteContent.None
    // Laying out a very long Text freezes the app, so long plain text goes to the web view too.
    val html = remember(mail.body, mail.bodyHtml) {
        mail.bodyHtml ?: mail.body?.takeIf { it.length > MAX_TEXT_LENGTH }?.let(::plainTextToHtml)
    }
    val uriHandler = LocalUriHandler.current
    fun openLink(url: String) = runCatching { uriHandler.openUri(strictUrl(url)) }
    /** An address and its [linkWarning], while asking whether to open it. */
    var clickedLink by remember(mail.id) { mutableStateOf<Pair<String, String?>?>(null) }
    val scope = rememberCoroutineScope()
    fun askOrOpen(link: String) = scope.launch {
        val warning = withContext(Dispatchers.Default) { linkWarning(html.orEmpty(), link) }
        val url = withoutTracking(link)
        if (warning != null || mail.mayBeFake || remoteContentRules?.askAboutLinks != false) clickedLink = url to warning
        else openLink(url)
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 25.dp, end = 25.dp)) {
            extras()
            (downloadState as? SyncState.Error)?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(it.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                    TextButton(onClick = onRetry) { Text("Retry") }
                }
            }
        }
        val blockedSites = if (remoteContent is RemoteContent.Sites) sites - remoteContent.hosts else sites
        val somethingBlocked = when (remoteContent) {
            RemoteContent.None -> hasRemoteContent
            is RemoteContent.Sites -> blockedSites.isNotEmpty()
            RemoteContent.All -> false
        }
        if (somethingBlocked && remoteContentRules != null && !remoteBarClosed) {
            RemoteContentBar(
                mail = mail,
                blockedSites = blockedSites,
                onShowOnce = { showRemoteOnce = true },
                onChangeRules = onChangeRules,
                onClose = { remoteBarClosed = true },
            )
        }
        HorizontalDivider()

        val bodyModifier = Modifier.weight(1f).fillMaxWidth()
        if (html != null && remoteSites == null) {
            Spacer(bodyModifier)
        } else if (html != null) {
            // The web view scrolls by itself, so it fills the rest of the screen.
            HtmlView(
                html = html,
                remoteContent = remoteContent,
                onLink = { url ->
                    if (url.startsWith("mailto:", ignoreCase = true)) openLink(url)
                    else if (isExternalLink(url)) askOrOpen(url)
                },
                modifier = bodyModifier,
            )
            clickedLink?.let { [url, warning] ->
                LinkBar(url, warning, onOpen = { openLink(url); clickedLink = null }, onCancel = { clickedLink = null })
            }
        } else {
            // The preview stands in, dimmed, until the body is downloaded.
            SelectionContainer(bodyModifier.verticalScroll(rememberScrollState()).padding(horizontal = 25.dp, vertical = 12.dp)) {
                Text(
                    mail.body ?: mail.preview,
                    color = if (mail.body == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

private const val MAX_TEXT_LENGTH = 50_000

/** Sender and date, then the recipients on one line; clicking them shows everyone. */
@Composable
internal fun MailHeader(mail: Mail, modifier: Modifier = Modifier) {
    var showAll by remember(mail.id) { mutableStateOf(false) }
    val email = emailOf(mail.sender).withoutDirectionMarks()
    val name = displayNameOf(mail.sender)
    val small = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SelectionContainer(Modifier.weight(1f)) {
                Text(
                    buildAnnotatedString {
                        append(name)
                        if (name != email) withStyle(small.toSpanStyle()) { append("  $email") }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(dateTimeOf(mail.receivedAtEpochMillis), style = small, modifier = Modifier.padding(start = 8.dp))
        }
        val recipients = listOf("To" to mail.recipients, "Cc" to mail.cc).filter { it.second.isNotEmpty() }
            .joinToString("   ") { (label, addresses) -> "$label: " + addresses.joinToString { displayNameOf(it) } }
        if (recipients.isNotEmpty()) {
            Text(
                recipients,
                style = small,
                maxLines = if (showAll) 6 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { showAll = !showAll },
            )
        }
        if (mail.senderCheckFailed) {
            Text(
                "This mail may not be from $email: it failed the sender check. Be careful with its links and files.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** The AI summary. A long one scrolls, so it never covers the mail. */
@Composable
internal fun Summary(summary: String?, state: SyncState, onSummarize: () -> Unit, onClose: () -> Unit) {
    if (state is SyncState.Error) {
        Text(state.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    if (summary == null) return
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.padding(vertical = 4.dp).fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 12.dp)) {
            SelectionContainer(Modifier.weight(1f).heightIn(max = 160.dp).verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                Text(summary, style = MaterialTheme.typography.bodyMedium)
            }
            IconButton(onClick = onSummarize, enabled = state != SyncState.Syncing) {
                Icon(FeatherIcons.RefreshCw, contentDescription = "Summarize again", modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onClose) {
                Icon(FeatherIcons.X, contentDescription = "Close summary", modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** Clicking asks where to save the file; [onSave] gets the chosen place. */
@Composable
private fun AttachmentRow(attachment: Attachment, state: SaveState?, onSave: (PlatformFile) -> Unit) {
    val saver = rememberFileSaverLauncher(FileKitDialogSettings.createDefault()) { file -> file?.let(onSave) }
    Row(
        modifier = Modifier
            .clickable(enabled = state != SaveState.Saving, onClickLabel = "Save") { saver.launch(attachment.fileName, defaultExtension = null) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(FeatherIcons.Paperclip, contentDescription = null, modifier = Modifier.size(16.dp))
        Text(attachment.fileName, modifier = Modifier.weight(1f, fill = false).padding(start = 8.dp))
        Text(
            when (state) {
                null -> formatSize(attachment.size)
                SaveState.Saving -> "Saving..."
                SaveState.Saved -> "Saved"
                is SaveState.Error -> state.message
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (state is SaveState.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
    if (attachment.isRisky) {
        Text(
            "Files of this type can contain viruses. Open it only if you expected it from this sender.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

internal fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> "${bytes / (1024 * 1024)}.${bytes % (1024 * 1024) * 10 / (1024 * 1024)} MB"
}
