package fi.sulku.hytale.sulkumail.auth

import fi.sulku.hytale.sulkumail.BuildConfig
import fi.sulku.hytale.sulkumail.data.model.User
import io.ktor.client.HttpClient
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import org.koin.dsl.module

/** Desktop sign-in: the same browser flow for every provider, only the [OAuthClient] differs. */
internal class DesktopAuthProvider(
    override val provider: MailProvider,
    private val http: HttpClient,
) : AuthProvider {

    override suspend fun signIn(): User? {
        val tokens = http.browserSignIn(oauthClient(provider)) ?: return null
        // TODO(token step): keep tokens.refreshToken in KSafe, keyed by the user's ID.
        return userFromIdToken(provider, tokens.idToken)
    }
}

private fun oauthClient(provider: MailProvider) = when (provider) {
    MailProvider.GOOGLE -> OAuthClient(
        authorizeUrl = "https://accounts.google.com/o/oauth2/v2/auth",
        tokenUrl = "https://oauth2.googleapis.com/token",
        clientId = config(BuildConfig.GOOGLE_DESKTOP_CLIENT_ID, "sulkumail.google.desktopClientId"),
        clientSecret = config(BuildConfig.GOOGLE_DESKTOP_CLIENT_SECRET, "sulkumail.google.desktopClientSecret"),
        scopes = listOf("openid", "email", "profile") + provider.scopes,
        redirectHost = "127.0.0.1",
        // offline + consent: always return a refresh token. select_account: allow adding more accounts.
        extraParams = mapOf("access_type" to "offline", "prompt" to "consent select_account"),
    )
    MailProvider.OUTLOOK -> OAuthClient(
        authorizeUrl = "https://login.microsoftonline.com/common/oauth2/v2.0/authorize",
        tokenUrl = "https://login.microsoftonline.com/common/oauth2/v2.0/token",
        clientId = config(BuildConfig.MICROSOFT_CLIENT_ID, "sulkumail.microsoft.clientId"),
        // offline_access: Microsoft's way of asking for a refresh token.
        scopes = listOf("openid", "email", "profile", "offline_access") + provider.scopes,
        redirectHost = "localhost",
        extraParams = mapOf("prompt" to "select_account"),
    )
}

private fun config(value: String, key: String) = value.ifBlank { error("Set $key in local.properties") }

internal fun desktopAuthModule() = module {
    single {
        HttpClient {
            expectSuccess = true
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
    }
    single { AuthProviders(MailProvider.entries.map { DesktopAuthProvider(it, get()) }) }
}
