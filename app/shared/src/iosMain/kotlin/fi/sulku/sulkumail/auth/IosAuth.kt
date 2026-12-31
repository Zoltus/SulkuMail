package fi.sulku.sulkumail.auth

import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.BuildConfig
import fi.sulku.sulkumail.data.dataDirectory
import io.ktor.client.HttpClient
import io.ktor.http.parseQueryString
import org.koin.core.annotation.Single
import platform.Foundation.NSBundle

private fun oauthClient(provider: MailProvider) = OAuthClient(
    provider,
    clientId = when (provider) {
        MailProvider.GOOGLE -> config(BuildConfig.GOOGLE_IOS_CLIENT_ID, "sulkumail.google.iosClientId")
        MailProvider.OUTLOOK -> config(BuildConfig.MICROSOFT_CLIENT_ID, "sulkumail.microsoft.clientId")
    },
)

/** Where the provider sends its answer: an address of the app's own, which only the sign-in sheet opens. */
private fun redirectUri(client: OAuthClient) = when (client.provider) {
    // Google's iOS clients accept their own ID backwards: com.googleusercontent.apps.<id>.
    MailProvider.GOOGLE -> client.clientId.split('.').asReversed().joinToString(".") + ":/oauth2redirect"
    MailProvider.OUTLOOK -> "msauth.${NSBundle.mainBundle.bundleIdentifier}://auth"
}

private suspend fun HttpClient.sheetSignIn(client: OAuthClient): TokenResponse? {
    val redirectUri = redirectUri(client)
    val signIn = BrowserSignIn(client, redirectUri)
    val query = showSignInSheet(signIn.url, scheme = redirectUri.substringBefore(':')) ?: return null
    return signIn.finish(this, parseQueryString(query))
}

/** Every iOS account keeps its refresh token here. The mail check can read them while the phone is locked. */
@Single
internal class IosAccessTokens(http: HttpClient) :
    OAuthAccessTokens(http, KSafe(fileName = "tokens", directory = dataDirectory)), AccessTokens {
    override fun endpoint(provider: MailProvider) = oauthClient(provider).endpoint
}

// AuthProviders is an open class, which Koin doesn't bind automatically (only interfaces and abstract classes).
@Single(binds = [AuthProviders::class])
internal class IosAuthProviders(http: HttpClient, tokens: IosAccessTokens) :
    AuthProviders(MailProvider.entries.map { BrowserAuthProvider(it, tokens) { http.sheetSignIn(oauthClient(it)) } })
