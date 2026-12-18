package fi.sulku.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.sulkumail.data.model.CustomFolder
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.mergeMailLists
import fi.sulku.sulkumail.data.repositories.CustomFolderRepository
import fi.sulku.sulkumail.data.repositories.MailRepository
import fi.sulku.sulkumail.data.repositories.MailSyncRepository
import fi.sulku.sulkumail.data.repositories.UserRepository
import fi.sulku.sulkumail.navigation.Route
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

/** One account folder in a list, with its account. */
data class ShownFolder(val user: User, val folder: Folder)

/**
 * A mail list: one account's folder, or a custom folder's account folders as one list. Fetches
 * new mail when it's opened and on [refresh].
 */
@OptIn(ExperimentalCoroutinesApi::class)
@KoinViewModel
class MailsViewModel(
    @InjectedParam private val route: Route.MailList,
    mailRepo: MailRepository,
    userRepo: UserRepository,
    customFolders: CustomFolderRepository,
    private val mailSync: MailSyncRepository,
) : ViewModel() {

    /** The custom folder on screen; null for an account's folder, or once the custom folder is deleted. */
    val customFolder: StateFlow<CustomFolder?> = when (route) {
        is Route.MailsRoute -> flowOf(null)
        is Route.CustomFolderRoute -> customFolders.folders.map { folders -> folders.find { it.id == route.id } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The account folders listed. Removed accounts' folders drop out. */
    val shown: StateFlow<List<ShownFolder>> = when (route) {
        is Route.MailsRoute -> userRepo.observeUsers().map { users ->
            listOfNotNull(users.find { it.id == route.userId }?.let { ShownFolder(it, route.folder) })
        }
        is Route.CustomFolderRoute -> combine(userRepo.observeUsers(), customFolder) { users, folder ->
            val byId = users.associateBy { it.id }
            folder?.sourcesIn(users).orEmpty().map { ShownFolder(byId.getValue(it.userId), it.folder) }
        }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val mails: StateFlow<List<Mail>> = shown
        .map { folders -> folders.map { it.user.id to it.folder } }
        .distinctUntilChanged()
        .flatMapLatest { folders ->
            if (folders.isEmpty()) flowOf(emptyList())
            else combine(folders.map { (userId, folder) -> mailRepo.observeMails(userId, folder) }) { mergeMailLists(it.toList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val syncState: StateFlow<SyncState>
        field = MutableStateFlow<SyncState>(SyncState.Idle)

    /** The error of the last failed star click; cleared by the next one. */
    val changeError: StateFlow<String?>
        field = MutableStateFlow<String?>(null)

    private var sync: Job? = null

    init {
        // Fetches when opened, and again when the folders or an account's history setting change:
        // a longer window downloads older mail, a shorter one drops it.
        viewModelScope.launch {
            shown.map { folders -> folders.map { Triple(it.user.id, it.folder, it.user.syncWindow) } }
                .distinctUntilChanged()
                .collect { startSync() }
        }
    }

    /** Fetches new mail, unless a fetch is already running. */
    fun refresh() {
        if (sync?.isActive != true) startSync()
    }

    fun setStarred(mail: Mail, isStarred: Boolean) {
        val user = shown.value.find { it.user.id == mail.userId }?.user ?: return
        viewModelScope.launch {
            changeError.value = null
            try {
                mailSync.setStarred(user, mail.id, isStarred)
            } catch (e: Exception) {
                ensureActive()
                changeError.value = e.message ?: "Starring the mail failed"
            }
        }
    }

    /** Fetches every folder at once. A running fetch is restarted, so a changed setting takes effect right away. */
    private fun startSync() {
        sync?.cancel()
        val folders = shown.value
        if (folders.isEmpty()) { // account or custom folder removed, or nothing chosen
            syncState.value = SyncState.Idle
            return
        }
        sync = viewModelScope.launch {
            syncState.value = SyncState.Syncing
            val errors = folders.map { (user, folder) ->
                async {
                    try {
                        mailSync.sync(user, folder)
                        null
                    } catch (e: Exception) {
                        ensureActive() // Cancelled: rethrow instead of showing an error.
                        val message = e.message ?: "Fetching mail failed"
                        if (folders.size == 1) message else "${user.email}, ${folder.label}: $message"
                    }
                }
            }.awaitAll().filterNotNull()
            syncState.value = if (errors.isEmpty()) SyncState.Idle else SyncState.Error(errors.joinToString("\n"))
        }
    }
}

sealed interface SyncState {
    data object Idle : SyncState
    data object Syncing : SyncState
    data class Error(val message: String) : SyncState
}
