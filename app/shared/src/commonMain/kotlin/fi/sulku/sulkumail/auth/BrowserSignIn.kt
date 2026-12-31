package fi.sulku.sulkumail.auth

import fi.sulku.sulkumail.data.model.User
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.submitForm
import io.ktor.http.Parameters
import io.ktor.http.URLBuilder
import io.ktor.http.parameters
import kotlin.io.encoding.Base64

/** The app as [provider] knows it on this platform: an OAuth 2.0 public client (authorization code flow with PKCE). */
internal class OAuthClient(
    val provider: MailProvider,
    val clientId: String,
    /** Google desktop clients need it; it isn't confidential for installed apps. */
    val clientSecret: String? = null,
) {
    val scopes: List<String> = when (provider) {
        MailProvider.GOOGLE -> provider.signInScopes
        // offline_access: Microsoft's way of asking for a refresh token.
        MailProvider.OUTLOOK -> provider.signInScopes + "offline_access"
    }

    val extraParams: Map<String, String> = when (provider) {
        // offline + consent: always return a refresh token. select_account: allow adding more accounts.
        MailProvider.GOOGLE -> mapOf("access_type" to "offline", "prompt" to "consent select_account")
        MailProvider.OUTLOOK -> mapOf("prompt" to "select_account")
    }

    /** For refreshing the access token later. */
    val endpoint get() = TokenEndpoint(provider.tokenUrl, clientId, clientSecret, scopes)
}

/** A client ID or secret from the build. */
internal fun config(value: String, key: String) = value.ifBlank { error("Set $key in local.properties") }

/** One sign-in in a browser: the page to open, and what to do with the answer the provider sends to [redirectUri]. */
internal class BrowserSignIn(private val client: OAuthClient, private val redirectUri: String) {
    // PKCE: only this process knows the verifier, so an intercepted code is useless to anyone else.
    private val verifier = randomUrlSafe(64)
    private val state = randomUrlSafe(24)

    val url: String = URLBuilder(client.provider.authorizeUrl).apply {
        parameters.append("client_id", client.clientId)
        parameters.append("redirect_uri", redirectUri)
        parameters.append("response_type", "code")
        parameters.append("scope", client.scopes.joinToString(" "))
        parameters.append("state", state)
        parameters.append("code_challenge", base64Url.encode(sha256(verifier.encodeToByteArray())))
        parameters.append("code_challenge_method", "S256")
        client.extraParams.forEach { (key, value) -> parameters.append(key, value) }
    }.buildString()

    /** Only the provider's answer to this sign-in carries our state. */
    fun isAnswer(query: Parameters) = query["state"] == state

    /** Exchanges the code in the answer for tokens. Null if the user declined. */
    suspend fun finish(http: HttpClient, answer: Parameters): TokenResponse? {
        check(isAnswer(answer)) { "The answer belongs to another sign-in. Try again." }
        answer["error"]?.let { error ->
            if (error == "access_denied") return null
            error(answer["error_description"] ?: error)
        }
        // A failed request throws (expectSuccess), with the provider's error text in the message.
        return http.submitForm(client.provider.tokenUrl, parameters {
            append("client_id", client.clientId)
            client.clientSecret?.let { append("client_secret", it) }
            append("grant_type", "authorization_code")
            append("code", answer["code"] ?: error("Sign-in response had no code"))
            append("redirect_uri", redirectUri)
            append("code_verifier", verifier)
        }).body()
    }
}

/** Sign-in in a browser: the same for every provider. [askTokens] shows it the platform's way; null if cancelled. */
internal class BrowserAuthProvider(
    override val provider: MailProvider,
    private val tokens: OAuthAccessTokens,
    private val askTokens: suspend () -> TokenResponse?,
) : AuthProvider {

    override suspend fun signIn(): User? {
        val response = askTokens() ?: return null
        val user = userFromIdToken(provider, response.idToken ?: error("Sign-in returned no ID token"))
        tokens.save(user, response.refreshToken)
        return user
    }
}

private val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

private fun randomUrlSafe(byteCount: Int): String = base64Url.encode(secureRandomBytes(byteCount))

/** From the system's cryptographic random source. */
internal expect fun secureRandomBytes(count: Int): ByteArray

internal expect fun sha256(bytes: ByteArray): ByteArray
