package fi.sulku.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.sulkumail.data.model.CustomFolder
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.FolderSource
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailFilter
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.mergeMailLists
import fi.sulku.sulkumail.data.repositories.CustomFolderRepository
import fi.sulku.sulkumail.data.repositories.MailRepository
import fi.sulku.sulkumail.data.repositories.MailSyncRepository
import fi.sulku.sulkumail.data.repositories.UserRepository
import fi.sulku.sulkumail.navigation.Route
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

/** One account folder in a list, with its account. */
data class ShownFolder(val user: User, val folder: Folder) {
    val source get() = FolderSource(user.id, folder)
}

/** The account folders that [route] lists. Removed accounts' folders drop out. */
internal fun shownFolders(route: Route.MailList, userRepo: UserRepository, customFolders: CustomFolderRepository): Flow<List<ShownFolder>> =
    combine(userRepo.observeUsers(), customFolders.folders) { users, folders ->
        val sources = when (route) {
            is Route.MailsRoute -> listOf(FolderSource(route.userId, route.folder))
            is Route.CustomFolderRoute -> folders.find { it.id == route.id }?.sourcesIn(users).orEmpty()
        }
        val byId = users.associateBy { it.id }
        sources.mapNotNull { source -> byId[source.userId]?.let { ShownFolder(it, source.folder) } }
    }.distinctUntilChanged()

/** The mails listed, narrowed down to [filter]. */
data class ShownMails(val mails: List<Mail> = emptyList(), val filter: MailFilter = MailFilter())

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

    /** The account folders listed. */
    val shown: StateFlow<List<ShownFolder>> =
        shownFolders(route, userRepo, customFolders).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** How many mails are listed at most; [loadMore] raises it. */
    private val limit = MutableStateFlow(PAGE_SIZE)

    /** The user's choice; [mails] follows once they are loaded. */
    val filter: StateFlow<MailFilter>
        field = MutableStateFlow(MailFilter())

    val mails: StateFlow<ShownMails> = combine(
        shown.map { folders -> folders.map(ShownFolder::source) }.distinctUntilChanged(),
        limit,
        filter,
        ::Triple,
    )
        .flatMapLatest { (folders, limit, filter) ->
            if (folders.isEmpty()) flowOf(ShownMails(filter = filter))
            else combine(folders.map { (userId, folder) -> mailRepo.observeMails(userId, folder, limit, filter) }) {
                // Past the limit, mail from a folder that has more would be missing in between.
                ShownMails(mergeMailLists(it.toList()).take(limit), filter)
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShownMails())

    val syncState: StateFlow<SyncState>
        field = MutableStateFlow<SyncState>(SyncState.Idle)

    /** Why the last change to some mail failed; cleared by the next one. */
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

    /** Lists older mail too, when the end of the list is reached. Does nothing once all of it is listed. */
    fun loadMore() {
        if (mails.value.mails.size >= limit.value) limit.value += PAGE_SIZE
    }

    fun setFilter(value: MailFilter) {
        limit.value = PAGE_SIZE
        filter.value = value
    }

    /** Fetches new mail, unless a fetch is already running. */
    fun refresh() {
        if (sync?.isActive != true) startSync()
    }

    fun setStarred(mails: List<Mail>, isStarred: Boolean) {
        change(mails, "Starring mail failed") { user, mails -> mailSync.setStarred(user, mails, isStarred) }
    }

    fun setRead(mails: List<Mail>, isRead: Boolean) {
        change(mails, "Marking mail failed") { user, mails -> mailSync.setRead(user, mails, isRead) }
    }

    /** Tells whether it worked for all of them. */
    fun moveToTrash(mails: List<Mail>): Deferred<Boolean> = change(mails, "Moving mail to trash failed", mailSync::moveToTrash)

    /** Runs [action] for each account's part of [mails], at once. */
    private fun change(mails: List<Mail>, fallback: String, action: suspend (User, List<Mail>) -> Unit): Deferred<Boolean> = viewModelScope.async {
        changeError.value = null
        val byAccount = mails.groupBy { it.userId }
        val errors = byAccount.map { (userId, mails) ->
            async {
                val user = shown.value.find { it.user.id == userId }?.user ?: return@async "The account was removed"
                errorMessageOf(fallback) { action(user, mails) }?.let { if (byAccount.size == 1) it else "${user.email}: $it" }
            }
        }.awaitAll().filterNotNull()
        // Only errors: this may end after a later change has failed.
        if (errors.isNotEmpty()) changeError.value = errors.joinToString("\n")
        errors.isEmpty()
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
                    errorMessageOf("Fetching mail failed") { mailSync.sync(user, folder) }
                        ?.let { if (folders.size == 1) it else "${user.email}, ${folder.label}: $it" }
                }
            }.awaitAll().filterNotNull()
            syncState.value = if (errors.isEmpty()) SyncState.Idle else SyncState.Error(errors.joinToString("\n"))
        }
    }

    private companion object {
        const val PAGE_SIZE = 200
    }
}

sealed interface SyncState {
    data object Idle : SyncState
    data object Syncing : SyncState
    data class Error(val message: String) : SyncState
}
