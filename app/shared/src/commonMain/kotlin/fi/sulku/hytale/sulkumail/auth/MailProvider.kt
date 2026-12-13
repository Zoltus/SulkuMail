package fi.sulku.hytale.sulkumail.auth

import fi.sulku.hytale.sulkumail.data.model.User

/** The mail services an account can belong to. Stored in [User.provider] by name. */
enum class MailProvider(
    val label: String,
    /** Mail API access. Sign-in scopes (openid, email, ...) are added by each platform's flow. */
    val scopes: List<String>,
) {
    GOOGLE("Gmail", listOf("https://www.googleapis.com/auth/gmail.modify")),
    OUTLOOK("Outlook", listOf(
        "https://graph.microsoft.com/User.Read",
        "https://graph.microsoft.com/Mail.ReadWrite",
        "https://graph.microsoft.com/Mail.Send",
    )),
}

/** Signs an account in: a browser on desktop, the Google/Microsoft SDKs on Android and iOS. */
interface AuthProvider {
    val provider: MailProvider

    /** Shows the sign-in UI. Returns null if the user cancels; throws with a readable message on failure. */
    suspend fun signIn(): User?
}

/** The [AuthProvider]s this platform supports. Each platform's entry point registers its own. */
class AuthProviders(providers: List<AuthProvider>) {
    private val byProvider = providers.associateBy { it.provider }

    val supported: List<MailProvider> = MailProvider.entries.filter { it in byProvider }

    operator fun get(provider: MailProvider): AuthProvider = byProvider.getValue(provider)
}
