package fi.sulku.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.sulkumail.auth.AuthProvider
import fi.sulku.sulkumail.auth.AuthProviders
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.repositories.UserRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel
import org.koin.core.annotation.Provided

@KoinViewModel
class AuthViewModel(
    private val userRepo: UserRepository,
    @Provided private val authProviders: AuthProviders,
) : ViewModel() {

    /** The ways to add an account on this platform. */
    val options: List<AuthProvider> = authProviders.options

    val uiState: StateFlow<AuthUiState>
        field = MutableStateFlow<AuthUiState>(AuthUiState.Idle)

    private var signIn: Job? = null

    fun addAccount(option: AuthProvider) {
        if (uiState.value is AuthUiState.SigningIn) return
        uiState.value = AuthUiState.SigningIn(option.provider)
        signIn = viewModelScope.launch {
            val error = errorMessageOf("Sign-in failed") {
                option.signIn()?.let { userRepo.createUser(it) } // null: user cancelled
            }
            uiState.value = error?.let(AuthUiState::Error) ?: AuthUiState.Idle
        }
    }

    /** Stops waiting for a sign-in, e.g. when the user closed the browser tab on desktop. */
    fun cancelSignIn() {
        signIn?.cancel()
        uiState.value = AuthUiState.Idle
    }

    fun dismissError() {
        if (uiState.value is AuthUiState.Error) uiState.value = AuthUiState.Idle
    }
}

sealed interface AuthUiState {
    data object Idle : AuthUiState
    data class SigningIn(val provider: MailProvider) : AuthUiState
    data class Error(val message: String) : AuthUiState
}
