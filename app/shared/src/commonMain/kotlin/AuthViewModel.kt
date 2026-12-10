package fi.sulku.hytale.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.hytale.sulkumail.auth.GoogleAuthProvider
import fi.sulku.hytale.sulkumail.data.repositories.UserRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AuthViewModel(
    private val userRepo: UserRepository,
    private val googleAuthProvider: GoogleAuthProvider,
) : ViewModel() {

    private val scopes: List<String> = listOf(
        "email",
        "profile",
        "https://www.googleapis.com/auth/gmail.modify"
    )

    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.Idle)
    val uiState = _uiState.asStateFlow()

    fun startGoogleAuth() {
        if (_uiState.value == AuthUiState.Loading) return
        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            try {
                val user = googleAuthProvider.authenticate(scopes)
                userRepo.createUser(user)
                _uiState.value = AuthUiState.Success
            } catch (e: CancellationException) {
                _uiState.value = AuthUiState.Idle
                throw e
            } catch (e: Exception) {
                _uiState.value = AuthUiState.Error(e.message ?: "An unexpected error occurred")
            }
        }
    }

    fun resetState() {
        _uiState.value = AuthUiState.Idle
    }
}

sealed class AuthUiState {
    data object Idle : AuthUiState() // Initial state
    data object Loading : AuthUiState() // Auth in progress
    data object Success : AuthUiState() // Auth succeeded, user created
    data class Error(val message: String) : AuthUiState() // Auth failed
}
