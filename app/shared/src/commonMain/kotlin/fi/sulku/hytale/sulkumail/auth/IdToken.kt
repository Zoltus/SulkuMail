package fi.sulku.hytale.sulkumail.auth

import fi.sulku.hytale.sulkumail.data.model.User
import fi.sulku.hytale.sulkumail.data.model.UserId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64

/** The ID token claims we use. Google and Microsoft share the names. */
@Serializable
private class Claims(
    val sub: String,
    /** Microsoft's stable account ID. */
    val oid: String? = null,
    val email: String? = null,
    /** Microsoft personal accounts often have no `email`, only this. */
    @SerialName("preferred_username") val preferredUsername: String? = null,
    val name: String? = null,
    val picture: String? = null,
)

private val json = Json { ignoreUnknownKeys = true }

/**
 * Builds the account from an ID token that came straight from Google/Microsoft over HTTPS,
 * so its signature isn't checked.
 */
fun userFromIdToken(provider: MailProvider, idToken: String): User {
    val encoded = idToken.split('.').getOrNull(1) ?: error("The sign-in response had a malformed ID token")
    val payload = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(encoded)
    val claims = json.decodeFromString<Claims>(payload.decodeToString())
    val email = claims.email ?: claims.preferredUsername ?: error("The ID token has no email")
    return User(
        id = UserId("${provider.name}:${claims.oid ?: claims.sub}"),
        provider = provider,
        email = email,
        name = claims.name ?: email,
        photoUrl = claims.picture,
    )
}
