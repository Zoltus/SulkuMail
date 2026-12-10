package fi.sulku.hytale.sulkumail.auth

import fi.sulku.hytale.sulkumail.data.model.User

/**
 * Implement with the platform's Google OAuth flow and profile lookup.
 * Persist credentials in secure storage and return only the account profile.
 * Implementations choose the appropriate dispatcher for UI and network work.
 */
fun interface GoogleAuthProvider {
    suspend fun authenticate(scopes: List<String>): User
}
