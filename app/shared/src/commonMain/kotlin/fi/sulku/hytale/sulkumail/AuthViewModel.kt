package fi.sulku.hytale.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.hytale.sulkumail.auth.AuthProvider
import fi.sulku.hytale.sulkumail.auth.AuthProviders
import fi.sulku.hytale.sulkumail.auth.MailProvider
import fi.sulku.hytale.sulkumail.data.repositories.UserRepository
import kotlinx.coroutines.ensureActive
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
            uiState.value = try {
                option.signIn()?.let { userRepo.createUser(it) } // null: user cancelled
                AuthUiState.Idle
            } catch (e: Exception) {
                ensureActive() // Cancelled (cancelSignIn): rethrow instead of showing an error.
                AuthUiState.Error(e.message ?: "Sign-in failed")
            }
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
