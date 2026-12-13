package fi.sulku.sulkumail.auth

import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.BuildConfig
import fi.sulku.sulkumail.data.model.User
import io.ktor.client.HttpClient
import org.koin.core.annotation.Single

/** Desktop sign-in: the same browser flow for every provider, only the [OAuthClient] differs. */
internal class DesktopAuthProvider(
    override val provider: MailProvider,
    private val http: HttpClient,
    private val tokens: DesktopAccessTokens,
) : AuthProvider {

    override suspend fun signIn(): User? {
        val response = http.browserSignIn(oauthClient(provider)) ?: return null
        val user = userFromIdToken(provider, response.idToken ?: error("Sign-in returned no ID token"))
        tokens.save(user, response.refreshToken)
        return user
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

/** Every desktop account keeps its refresh token here. */
@Single
internal class DesktopAccessTokens(http: HttpClient) : OAuthAccessTokens(http, KSafe(fileName = "tokens")), AccessTokens {
    override fun endpoint(provider: MailProvider) = oauthClient(provider).endpoint
}

// AuthProviders is an open class, which Koin doesn't bind automatically (only interfaces and abstract classes).
@Single(binds = [AuthProviders::class])
internal class DesktopAuthProviders(http: HttpClient, tokens: DesktopAccessTokens) :
    AuthProviders(MailProvider.entries.map { DesktopAuthProvider(it, http, tokens) })
