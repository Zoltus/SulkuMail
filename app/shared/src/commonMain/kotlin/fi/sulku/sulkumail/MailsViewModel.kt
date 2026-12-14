package fi.sulku.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.repositories.MailRepository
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

/** One account folder's mail list. Fetches new mail when it's opened and on [refresh]. */
@KoinViewModel
class MailsViewModel(
    @InjectedParam private val route: Route.MailsRoute,
    mailRepo: MailRepository,
    private val userRepo: UserRepository,
    private val mailSync: MailSyncRepository,
) : ViewModel() {

    val mails: StateFlow<List<Mail>> = mailRepo.observeMails(route.userId, route.folder)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val syncState: StateFlow<SyncState>
        field = MutableStateFlow<SyncState>(SyncState.Idle)

    private var sync: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        if (sync?.isActive == true) return
        sync = viewModelScope.launch {
            val user = userRepo.getUser(route.userId) ?: return@launch // account removed
            syncState.value = SyncState.Syncing
            syncState.value = try {
                mailSync.sync(user, route.folder)
                SyncState.Idle
            } catch (e: Exception) {
                ensureActive() // Cancelled: rethrow instead of showing an error.
                SyncState.Error(e.message ?: "Fetching mail failed")
            }
        }
    }
}

sealed interface SyncState {
    data object Idle : SyncState
    data object Syncing : SyncState
    data class Error(val message: String) : SyncState
}
