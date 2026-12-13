package fi.sulku.hytale.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.hytale.sulkumail.auth.AuthProviders
import fi.sulku.hytale.sulkumail.auth.MailProvider
import fi.sulku.hytale.sulkumail.data.repositories.UserRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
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

    /** The providers that can be added on this platform. */
    val providers: List<MailProvider> = authProviders.supported

    val uiState: StateFlow<AuthUiState>
        field = MutableStateFlow<AuthUiState>(AuthUiState.Idle)

    private var signIn: Job? = null

    fun addAccount(provider: MailProvider) {
        if (uiState.value is AuthUiState.SigningIn) return
        uiState.value = AuthUiState.SigningIn(provider)
        signIn = viewModelScope.launch {
            uiState.value = try {
                authProviders[provider].signIn()?.let { userRepo.createUser(it) } // null: user cancelled
                AuthUiState.Idle
            } catch (e: CancellationException) {
                uiState.value = AuthUiState.Idle
                throw e
            } catch (e: Exception) {
                if (e is CancellationException) {
                    ensureActive()
                }
                AuthUiState.Error(e.message ?: "Sign-in failed")
            }
        }
    }

    /** Stops waiting for a sign-in, e.g. when the user closed the browser tab on desktop. */
    fun cancelSignIn() {
        signIn?.cancel()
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
