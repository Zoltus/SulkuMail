package fi.sulku.sulkumail.auth

import android.content.Context
import android.net.Uri
import fi.sulku.sulkumail.BuildConfig
import fi.sulku.sulkumail.data.model.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import net.openid.appauth.TokenResponse
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import androidx.core.net.toUri

/**
 * Google sign-in in a browser tab (AppAuth + Custom Tab), so any Google account can be added
 * without adding it to the phone. AppAuth handles PKCE and the redirect back to the app.
 * Unlike [AndroidGoogleAuthProvider], the app owns this account's refresh token.
 */
internal class AndroidGoogleBrowserAuthProvider(
    private val context: Context,
    private val tokens: OAuthAccessTokens,
) : AuthProvider {
    override val provider = MailProvider.GOOGLE
    override val description = "Any Google account"

    override suspend fun signIn(): User? {
        val clientId = BuildConfig.GOOGLE_ANDROID_CLIENT_ID
            .ifBlank { error("Set sulkumail.google.androidClientId in local.properties") }
        val request = AuthorizationRequest.Builder(
            GOOGLE,
            clientId,
            ResponseTypeValues.CODE,
            // Google's Android clients accept "<package>:/<path>" as the redirect.
            "${context.packageName}:/oauth2redirect".toUri(),
        )
            .setScopes(listOf("openid", "email", "profile") + provider.scopes)
            .setPrompt("select_account")
            .build()

        // Finding a browser and preparing the Custom Tab is slow; off the main thread so the UI doesn't freeze.
        val [service, intent] = withContext(Dispatchers.Default) {
            AuthorizationService(context).let { it to it.getAuthorizationRequestIntent(request) }
        }
        try {
            val result = SignInActivity.launch(intent)
            val data = result.data ?: throw SignInCancelled()
            AuthorizationException.fromIntent(data)?.let { e ->
                if (e == AuthorizationException.GeneralErrors.USER_CANCELED_AUTH_FLOW) throw SignInCancelled()
                error("Google sign-in failed: ${e.errorDescription ?: e.error}")
            }
            val response = AuthorizationResponse.fromIntent(data) ?: throw SignInCancelled()
            val granted = service.exchangeCode(response)
            val user = userFromIdToken(provider, granted.idToken ?: error("Google returned no ID token"))
            tokens.save(user, granted.refreshToken)
            return user
        } catch (_: SignInCancelled) {
            return null
        } finally {
            service.dispose()
        }
    }

    private suspend fun AuthorizationService.exchangeCode(response: AuthorizationResponse): TokenResponse =
        suspendCancellableCoroutine { cont ->
            performTokenRequest(response.createTokenExchangeRequest()) { tokens, e ->
                if (tokens != null) cont.resume(tokens)
                else cont.resumeWithException(IllegalStateException("Google sign-in failed: ${e?.errorDescription ?: e?.error}", e))
            }
        }

    companion object {
        /** For refreshing this sign-in's access token; Android clients have no secret. */
        val endpoint = TokenEndpoint(
            tokenUrl = "https://oauth2.googleapis.com/token",
            clientId = BuildConfig.GOOGLE_ANDROID_CLIENT_ID,
        )

        private val GOOGLE = AuthorizationServiceConfiguration(
            "https://accounts.google.com/o/oauth2/v2/auth".toUri(),
            "https://oauth2.googleapis.com/token".toUri(),
        )
    }
}
