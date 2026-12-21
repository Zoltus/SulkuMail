package fi.sulku.sulkumail.auth

import fi.sulku.sulkumail.data.model.User

/** The mail services an account can belong to. Stored in [User.provider] by name. */
enum class MailProvider(
    val label: String,
    val description: String,
    /** Mail API access. */
    val scopes: List<String>,
    /** The OAuth pages for sign-in in a browser, and for refreshing its tokens. */
    val authorizeUrl: String,
    val tokenUrl: String,
) {
    GOOGLE(
        "Gmail", "Google Account",
        scopes = listOf("https://www.googleapis.com/auth/gmail.modify"),
        authorizeUrl = "https://accounts.google.com/o/oauth2/v2/auth",
        tokenUrl = "https://oauth2.googleapis.com/token",
    ),
    OUTLOOK(
        "Outlook", "Outlook, Hotmail, Live, MSN",
        scopes = listOf("https://graph.microsoft.com/User.Read", "https://graph.microsoft.com/Mail.ReadWrite"),
        authorizeUrl = "https://login.microsoftonline.com/common/oauth2/v2.0/authorize",
        tokenUrl = "https://login.microsoftonline.com/common/oauth2/v2.0/token",
    );

    /** What a browser sign-in asks for: who the user is, and [scopes]. */
    val signInScopes: List<String> get() = listOf("openid", "email", "profile") + scopes
}

interface AuthProvider {
    val provider: MailProvider

    val description: String get() = provider.description

    /** Shows the sign-in UI. Returns null if the user cancels; throws with a readable message on failure. */
    suspend fun signIn(): User?
}

/** The sign-in options this platform offers, in the order they're shown. Each platform subclasses it as a `@Single`. */
open class AuthProviders(val options: List<AuthProvider>)
