package fi.sulku.sulkumail.auth

import android.content.Context
import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.BuildConfig
import fi.sulku.sulkumail.data.model.User
import io.ktor.client.HttpClient
import org.koin.core.annotation.Single

/**
 * Picks the token source by how the account was signed in: browser Google sign-ins keep a refresh
 * token in [browser]; accounts on the phone go through Play services, Outlook through MSAL.
 */
@Single
internal class AndroidAccessTokens(
    private val browser: GoogleBrowserAccessTokens,
    private val google: AndroidGoogleAuthProvider,
    private val outlook: AndroidOutlookAuthProvider,
) : AccessTokens {

    override suspend fun get(user: User, toSend: Boolean): String = when (user.provider) {
        MailProvider.GOOGLE -> browser.getOrNull(user, toSend) ?: google.accessToken(user)
        MailProvider.OUTLOOK -> outlook.accessToken(user, toSend)
    }

    override suspend fun forget(user: User) {
        browser.forget(user)
        if (user.provider == MailProvider.OUTLOOK) outlook.signOut(user)
    }

    override suspend fun forgetAll() {
        browser.forgetAll()
        outlook.signOutAll()
    }
}

/** Refresh tokens of [AndroidGoogleBrowserAuthProvider] sign-ins. Android clients have no secret. */
@Single
internal class GoogleBrowserAccessTokens(http: HttpClient, context: Context) :
    OAuthAccessTokens(http, KSafe(context, fileName = "tokens")) {
    override fun endpoint(provider: MailProvider) = TokenEndpoint(
        tokenUrl = provider.tokenUrl,
        clientId = BuildConfig.GOOGLE_ANDROID_CLIENT_ID,
    )
}

// AuthProviders is an open class, which Koin doesn't bind automatically (only interfaces and abstract classes).
@Single(binds = [AuthProviders::class])
internal class AndroidAuthProviders(
    google: AndroidGoogleAuthProvider,
    googleBrowser: AndroidGoogleBrowserAuthProvider,
    outlook: AndroidOutlookAuthProvider,
) : AuthProviders(listOf(google, googleBrowser, outlook))
