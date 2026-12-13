package fi.sulku.sulkumail.auth

import fi.sulku.sulkumail.data.model.User

/**
 * Picks the token source by how the account was signed in: browser Google sign-ins keep a refresh
 * token in [oauth]; accounts on the phone go through Play services, Outlook through MSAL.
 */
internal class AndroidAccessTokens(
    private val oauth: OAuthAccessTokens,
    private val google: AndroidGoogleAuthProvider,
    private val outlook: AndroidOutlookAuthProvider,
) : AccessTokens {

    override suspend fun get(user: User): String = when (user.provider) {
        MailProvider.GOOGLE -> oauth.getOrNull(user) ?: google.accessToken(user)
        MailProvider.OUTLOOK -> outlook.accessToken(user)
    }

    override suspend fun forget(user: User) {
        oauth.forget(user)
        if (user.provider == MailProvider.OUTLOOK) outlook.signOut(user)
    }
}
