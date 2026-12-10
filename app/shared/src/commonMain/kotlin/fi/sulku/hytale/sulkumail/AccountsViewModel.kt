package fi.sulku.hytale.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.hytale.sulkumail.data.model.User
import fi.sulku.hytale.sulkumail.data.repositories.UserRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class AccountsViewModel(private val userRepo: UserRepository) : ViewModel() {

    val users: StateFlow<List<User>> = userRepo.observeUsers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val selectedUser: StateFlow<User?>
        field = MutableStateFlow(null)

    fun selectUser(user: User) {
        selectedUser.value = user
    }

    suspend fun removeUser(user: User) {
        userRepo.removeUser(user.id)
        if (selectedUser.value?.id == user.id) selectedUser.value = null
    }
}
