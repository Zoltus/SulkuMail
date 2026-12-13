package fi.sulku.hytale.sulkumail.auth

import fi.sulku.hytale.sulkumail.data.model.User

/** The mail services an account can belong to. Stored in [User.provider] by name. */
enum class MailProvider(
    val label: String,
    val description: String,
    /** Mail API access. Sign-in scopes (openid, email, ...) are added by each platform's flow. */
    val scopes: List<String>,
) {
    GOOGLE("Gmail", "Google Account", listOf("https://www.googleapis.com/auth/gmail.modify")),
    OUTLOOK("Outlook", "Outlook, Hotmail, Live, MSN", listOf(
        "https://graph.microsoft.com/User.Read",
        "https://graph.microsoft.com/Mail.ReadWrite",
        "https://graph.microsoft.com/Mail.Send",
    )),
}

interface AuthProvider {
    val provider: MailProvider

    val description: String get() = provider.description

    /** Shows the sign-in UI. Returns null if the user cancels; throws with a readable message on failure. */
    suspend fun signIn(): User?
}

/** The sign-in options this platform offers, in the order they're shown. Each platform's entry point registers its own. */
class AuthProviders(val options: List<AuthProvider>)
