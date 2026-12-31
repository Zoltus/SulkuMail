package fi.sulku.sulkumail.auth

import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.request.forms.submitForm
import io.ktor.http.HttpStatusCode
import io.ktor.http.parameters
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Hands out access tokens for signed-in accounts. Each platform registers its own. */
interface AccessTokens {
    /**
     * A valid access token for [user], refreshed silently when possible. Throws with a readable message otherwise.
     * Only one asked for [toSend] can send mail; an account that hasn't allowed that can still be read without it.
     */
    suspend fun get(user: User, toSend: Boolean = false): String

    /** Forgets the account's credentials on this device, e.g. when it's removed. */
    suspend fun forget(user: User)

    /** Forgets every account's credentials. */
    suspend fun forgetAll()
}

/** An OAuth token endpoint response: sign-in (code exchange) and refresh share it. */
@Serializable
class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresIn: Long = 3600,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("id_token") val idToken: String? = null,
)

/** Where and as which client to refresh tokens. [scopes]: all that sign-in asked for; Microsoft wants them again on refresh. */
class TokenEndpoint(
    val tokenUrl: String,
    val clientId: String,
    val clientSecret: String? = null,
    val scopes: List<String> = emptyList(),
)

/**
 * Access tokens for accounts whose refresh token the app keeps itself (desktop, Android browser
 * sign-in). Refresh tokens are encrypted by KSafe, with its key in the OS secret store; access
 * tokens stay in memory until shortly before they expire. Each platform subclasses it with its
 * own KSafe and token endpoints.
 */
abstract class OAuthAccessTokens(
    private val http: HttpClient,
    private val refreshTokens: KSafe,
) {
    /** Changes wait for a running refresh, which could otherwise store its own token after them. */
    private val lock = Mutex()
    private val cache = mutableMapOf<CacheKey, Pair<String, Instant>>()

    private data class CacheKey(val userId: UserId, val toSend: Boolean)

    protected abstract fun endpoint(provider: MailProvider): TokenEndpoint

    suspend fun get(user: User, toSend: Boolean): String =
        getOrNull(user, toSend) ?: error("Sign in to ${user.email} again")

    /** Null when no refresh token is stored for [user], e.g. it was signed in with a platform SDK. */
    suspend fun getOrNull(user: User, toSend: Boolean = false): String? = lock.withLock {
        val needsMore = toSend && user.provider.sendScopes.isNotEmpty()
        val cacheKey = CacheKey(user.id, needsMore)
        cache[cacheKey]?.let { [token, expiresAt] -> if (Clock.System.now() < expiresAt) return token }
        val refreshToken = refreshTokens.get(key(user.id), "").ifBlank { return null }
        val tokens = try {
            val endpoint = endpoint(user.provider)
            // Asking for more than the account has allowed is refused.
            refresh(endpoint, refreshToken, if (needsMore) endpoint.scopes else endpoint.scopes - user.provider.sendScopes)
        } catch (e: ClientRequestException) {
            // Other errors, like too many requests, don't mean the sign-in is lost.
            if (e.response.status != HttpStatusCode.BadRequest && e.response.status != HttpStatusCode.Unauthorized) throw e
            // invalid_grant: the refresh token was revoked or expired, or sending wasn't allowed.
            val message = if (needsMore) "Add ${user.email} again in Manage accounts to allow sending mail" else "Sign in to ${user.email} again"
            throw IllegalStateException(message, e)
        }
        // Microsoft rotates refresh tokens; keep the newest one.
        tokens.refreshToken?.let { refreshTokens.put(key(user.id), it) }
        // A minute early, so a request never starts with an almost-expired token.
        cache[cacheKey] = tokens.accessToken to Clock.System.now() + (tokens.expiresIn - 60).seconds
        tokens.accessToken
    }

    /** Keeps a fresh sign-in's refresh token. The first [get] exchanges it for an access token. */
    suspend fun save(user: User, refreshToken: String?) = lock.withLock {
        uncache(user)
        refreshTokens.put(key(user.id), refreshToken ?: error("Sign-in returned no refresh token. Try again."))
    }

    suspend fun forget(user: User) = lock.withLock {
        uncache(user)
        refreshTokens.delete(key(user.id))
    }

    suspend fun forgetAll() = lock.withLock {
        cache.clear()
        refreshTokens.clearAll()
    }

    private fun uncache(user: User) = cache.keys.removeAll { it.userId == user.id }

    private fun key(id: UserId) = "refresh_token:${id.value}"

    private suspend fun refresh(endpoint: TokenEndpoint, refreshToken: String, scopes: List<String>): TokenResponse =
        http.submitForm(endpoint.tokenUrl, parameters {
            append("client_id", endpoint.clientId)
            endpoint.clientSecret?.let { append("client_secret", it) }
            append("grant_type", "refresh_token")
            append("refresh_token", refreshToken)
            if (scopes.isNotEmpty()) append("scope", scopes.joinToString(" "))
        }).body()
}
