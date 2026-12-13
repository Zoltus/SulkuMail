package fi.sulku.hytale.sulkumail.auth

import fi.sulku.hytale.sulkumail.data.model.User

sealed class MailProvider(val id: String) {
    data object Google : MailProvider("google")
    data object Outlook : MailProvider("outlook")
}

interface AuthProvider {
    val provider: MailProvider

    /** Shows the sign-in UI and returns the signed-in account profile. */
    suspend fun authenticate(): User

    /** Returns a valid access token for [user], refreshing it silently when possible. */
    suspend fun accessToken(user: User): String

    /** Forgets the account's credentials on this device. */
    suspend fun signOut(user: User)
}
