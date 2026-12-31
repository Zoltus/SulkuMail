package fi.sulku.sulkumail.auth

import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.BuildConfig
import io.ktor.client.HttpClient
import org.koin.core.annotation.Single

private fun oauthClient(provider: MailProvider) = when (provider) {
    MailProvider.GOOGLE -> OAuthClient(
        provider,
        clientId = config(BuildConfig.GOOGLE_DESKTOP_CLIENT_ID, "sulkumail.google.desktopClientId"),
        clientSecret = config(BuildConfig.GOOGLE_DESKTOP_CLIENT_SECRET, "sulkumail.google.desktopClientSecret"),
    )
    MailProvider.OUTLOOK -> OAuthClient(
        provider,
        clientId = config(BuildConfig.MICROSOFT_CLIENT_ID, "sulkumail.microsoft.clientId"),
    )
}

/** Every desktop account keeps its refresh token here. */
@Single
internal class DesktopAccessTokens(http: HttpClient) : OAuthAccessTokens(http, KSafe(fileName = "tokens")), AccessTokens {
    override fun endpoint(provider: MailProvider) = oauthClient(provider).endpoint
}

// AuthProviders is an open class, which Koin doesn't bind automatically (only interfaces and abstract classes).
@Single(binds = [AuthProviders::class])
internal class DesktopAuthProviders(http: HttpClient, tokens: DesktopAccessTokens) :
    AuthProviders(MailProvider.entries.map { BrowserAuthProvider(it, tokens) { http.loopbackSignIn(oauthClient(it)) } })
