package fi.sulku.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.sulkumail.data.local.DatabaseKey
import fi.sulku.sulkumail.data.repositories.MailRepository
import fi.sulku.sulkumail.data.repositories.UserRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel
import org.koin.core.annotation.Provided

/** Opens the mail database before the rest of the app uses it, so a failure can be shown. */
@KoinViewModel
class StartViewModel(
    private val userRepo: UserRepository,
    private val mailRepo: MailRepository,
    @Provided private val databaseKey: DatabaseKey,
) : ViewModel() {

    val state: StateFlow<StartState>
        field = MutableStateFlow<StartState>(StartState.Opening)

    init {
        open()
    }

    fun open() = start {}

    /** Accounts and downloaded mail are lost; the mail stays with the provider. */
    fun startOver() = start { databaseKey.forget() }

    private fun start(before: suspend () -> Unit) {
        state.value = StartState.Opening
        viewModelScope.launch {
            val error = errorMessageOf("Unknown error") {
                before()
                userRepo.observeUsers().first()
                mailRepo.clearFound()
            }
            state.value = error?.let(StartState::Failed) ?: StartState.Open
        }
    }
}

sealed interface StartState {
    data object Opening : StartState
    data object Open : StartState
    data class Failed(val message: String) : StartState
}
