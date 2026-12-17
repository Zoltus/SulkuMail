package fi.sulku.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.remote.ai.AiException
import fi.sulku.sulkumail.data.repositories.MailRepository
import fi.sulku.sulkumail.data.repositories.MailSummaryRepository
import fi.sulku.sulkumail.data.repositories.MailSyncRepository
import fi.sulku.sulkumail.data.repositories.UserRepository
import fi.sulku.sulkumail.navigation.Route
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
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
) : ViewModel() {

    /** Null until the cache is read, or once the mail is removed. */
    val mail: StateFlow<Mail?> = mailRepo.observeMail(route.userId, route.mailId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val downloadState: StateFlow<SyncState>
        field = MutableStateFlow<SyncState>(SyncState.Idle)

    val summaryState: StateFlow<SyncState>
        field = MutableStateFlow<SyncState>(SyncState.Idle)

    /** Why the last read, star or delete click failed; cleared by the next one. */
    val changeError: StateFlow<String?>
        field = MutableStateFlow<String?>(null)

    val deleting: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private var download: Job? = null
    private var summarizing: Job? = null

    init {
        downloadContent()
        markOpened()
    }

    fun setRead(isRead: Boolean) = change { mailSync.setRead(it, route.mailId, isRead) }

    fun setStarred(isStarred: Boolean) = change { mailSync.setStarred(it, route.mailId, isStarred) }

    fun delete() {
        if (deleting.value) return
        deleting.value = true
        change {
            try {
                mailSync.moveToTrash(it, route.mailId)
            } finally {
                deleting.value = false
            }
        }
    }

    private fun change(action: suspend (User) -> Unit) {
        viewModelScope.launch {
            val user = userRepo.getUser(route.userId) ?: return@launch
            changeError.value = null
            try {
                action(user)
            } catch (e: Exception) {
                ensureActive() // Cancelled: rethrow instead of showing an error.
                changeError.value = e.message ?: "Changing the mail failed"
            }
        }
    }

    /** Not something the user asked for, so a failure (offline) just leaves the mail unread. */
    private fun markOpened() {
        viewModelScope.launch {
            val user = userRepo.getUser(route.userId) ?: return@launch
            if (mailRepo.getMail(route.userId, route.mailId)?.isRead != false) return@launch
            try {
                mailSync.setRead(user, route.mailId, true)
            } catch (_: Exception) {
                ensureActive()
            }
        }
    }

    /** Downloads the body, unless it's already cached or downloading. */
    fun downloadContent() {
        if (download?.isActive == true) return
        download = viewModelScope.launch {
            val user = userRepo.getUser(route.userId) ?: return@launch
            if (mailRepo.getMail(route.userId, route.mailId)?.body != null) return@launch
            downloadState.value = SyncState.Syncing
            downloadState.value = try {
                mailSync.downloadContent(user, route.mailId)
                SyncState.Idle
            } catch (e: Exception) {
                ensureActive() // Cancelled: rethrow instead of showing an error.
                SyncState.Error(e.message ?: "Downloading the mail failed")
            }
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
