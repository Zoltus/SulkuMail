package fi.sulku.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.sulkumail.data.markAsDownloaded
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.remote.ai.AiException
import fi.sulku.sulkumail.data.repositories.AiSettingsRepository
import fi.sulku.sulkumail.data.repositories.MailRepository
import fi.sulku.sulkumail.data.repositories.MailSummaryRepository
import fi.sulku.sulkumail.data.repositories.MailSyncRepository
import fi.sulku.sulkumail.data.repositories.UserRepository
import fi.sulku.sulkumail.navigation.Route
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.size
import io.github.vinceglb.filekit.write
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

/** One opened mail. Opening it marks it read and downloads its body, which is cached after that. */
@KoinViewModel
class MailViewModel(
    @InjectedParam private val route: Route.MailRoute,
    private val mailRepo: MailRepository,
    private val userRepo: UserRepository,
    private val mailSync: MailSyncRepository,
    private val summaries: MailSummaryRepository,
    aiSettings: AiSettingsRepository,
) : ViewModel() {

    /** Null until the cache is read, or once the mail is removed. */
    val mail: StateFlow<Mail?> = mailRepo.observeMail(route.userId, route.mailId, route.folder)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val downloadState: StateFlow<SyncState>
        field = MutableStateFlow<SyncState>(SyncState.Idle)

    val isAiEnabled: StateFlow<Boolean> =
        aiSettings.isEnabled.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val summaryState: StateFlow<SyncState>
        field = MutableStateFlow<SyncState>(SyncState.Idle)

    /** Why the last read, star or delete click failed; cleared by the next one. */
    val changeError: StateFlow<String?>
        field = MutableStateFlow<String?>(null)

    val deleting: StateFlow<Boolean>
        field = MutableStateFlow(false)

    /** Attachments saved or being saved since the mail was opened, by their ID. */
    val attachmentSaves: StateFlow<Map<String, SaveState>>
        field = MutableStateFlow<Map<String, SaveState>>(emptyMap())

    private var download: Job? = null
    private var summarizing: Job? = null

    init {
        // When opened, and again if a sync drops the content of an open draft that was edited elsewhere.
        viewModelScope.launch {
            mail.map { it != null && it.body == null }.distinctUntilChanged().filter { it }.collect { downloadContent() }
        }
        markOpened()
    }

    fun setRead(isRead: Boolean) = change { user, mail -> mailSync.setRead(user, mail, isRead) }

    fun setStarred(isStarred: Boolean) = change { user, mail -> mailSync.setStarred(user, mail, isStarred) }

    fun delete() {
        if (deleting.value) return
        deleting.value = true
        change { user, mail ->
            try {
                mailSync.moveToTrash(user, mail)
            } finally {
                deleting.value = false
            }
        }
    }

    /** Downloads the attachment into [file], which the user chose. Finishes even if the mail is closed. */
    fun saveAttachment(attachment: Attachment, file: PlatformFile) {
        if (attachmentSaves.value[attachment.id] == SaveState.Saving) return
        attachmentSaves.update { it + (attachment.id to SaveState.Saving) }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val result = withContext(NonCancellable) {
                try {
                    val user = userRepo.getUser(route.userId) ?: error("The account was removed")
                    file.write(mailSync.downloadAttachment(user, route.mailId, attachment))
                    file.markAsDownloaded()
                    SaveState.Saved
                } catch (e: Exception) {
                    // Android creates the file when it's chosen; don't leave it behind empty.
                    runCatching { if (file.exists() && file.size() == 0L) file.delete() }
                    SaveState.Error(e.message ?: "Saving the attachment failed")
                }
            }
            attachmentSaves.update { it + (attachment.id to result) }
        }
    }

    private fun change(action: suspend (User, List<Mail>) -> Unit) {
        val mail = mail.value ?: return
        viewModelScope.launch {
            val user = userRepo.getUser(route.userId) ?: return@launch
            changeError.value = null
            changeError.value = errorMessageOf("Changing the mail failed") { action(user, listOf(mail)) }
        }
    }

    /** Not something the user asked for, so a failure (offline) just leaves the mail unread. */
    private fun markOpened() {
        viewModelScope.launch {
            val user = userRepo.getUser(route.userId) ?: return@launch
            val mail = mailRepo.getMail(route.userId, route.mailId) ?: return@launch
            errorMessageOf("") { mailSync.setRead(user, listOf(mail), true) }
        }
    }

    /** Downloads the body, unless it's already cached or downloading. */
    fun downloadContent() {
        if (download?.isActive == true) return
        download = viewModelScope.launch {
            val user = userRepo.getUser(route.userId) ?: return@launch
            if (mailRepo.getMail(route.userId, route.mailId)?.body != null) return@launch
            downloadState.value = SyncState.Syncing
            val error = errorMessageOf("Downloading the mail failed") { mailSync.downloadContent(user, route.mailId) }
            downloadState.value = error?.let(SyncState::Error) ?: SyncState.Idle
        }
    }

    /** Asks the AI server for a summary; a new one replaces the old. */
    fun summarize() {
        val mail = mail.value ?: return
        if (summarizing?.isActive == true || mail.body == null) return
        summarizing = viewModelScope.launch {
            summaryState.value = SyncState.Syncing
            summaryState.value = try {
                summaries.summarize(mail)
                SyncState.Idle
            } catch (e: AiException) {
                SyncState.Error(e.message.orEmpty())
            }
        }
    }
}

sealed interface SaveState {
    data object Saving : SaveState
    data object Saved : SaveState
    data class Error(val message: String) : SaveState
}
