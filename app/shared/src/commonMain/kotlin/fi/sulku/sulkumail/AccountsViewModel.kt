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

    val selectedUser: StateFlow<User?>
        field = MutableStateFlow(null)

    fun selectUser(user: User) {
        selectedUser.value = user
    }

    fun setSyncWindow(user: User, window: SyncWindow) {
        viewModelScope.launch { userRepo.setSyncWindow(user.id, window) }
    }

    fun removeUser(user: User) {
        if (selectedUser.value?.id == user.id) selectedUser.value = null
        viewModelScope.launch {
            userRepo.removeUser(user.id)
            accessTokens.forget(user)
        }
    }
}
