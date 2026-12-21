package fi.sulku.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.sulkumail.auth.AccessTokens
import fi.sulku.sulkumail.data.model.SyncWindow
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.repositories.UserRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel
import org.koin.core.annotation.Provided

@KoinViewModel
class AccountsViewModel(
    private val userRepo: UserRepository,
    @Provided private val accessTokens: AccessTokens,
) : ViewModel() {

    val users: StateFlow<List<User>> = userRepo.observeUsers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Why the last account couldn't be removed; cleared by [dismissRemoveError]. */
    val removeError: StateFlow<String?>
        field = MutableStateFlow<String?>(null)

    init {
        // A new database version starts without accounts, which leaves their tokens behind.
        viewModelScope.launch {
            // If it fails, it's tried again at the next start.
            errorMessageOf("") { if (userRepo.observeUsers().first().isEmpty()) accessTokens.forgetAll() }
        }
    }

    fun setSyncWindow(user: User, window: SyncWindow) {
        viewModelScope.launch { userRepo.setSyncWindow(user.id, window) }
    }

    /** The account goes last: if its tokens can't be forgotten, it stays and removing it can be tried again. */
    fun removeUser(user: User) {
        viewModelScope.launch {
            removeError.value = null
            removeError.value = errorMessageOf("Removing the account failed") {
                accessTokens.forget(user)
                userRepo.removeUser(user.id)
            }
        }
    }

    fun dismissRemoveError() {
        removeError.value = null
    }
}
