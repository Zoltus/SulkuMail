package fi.sulku.sulkumail.auth

import android.accounts.Account
import android.app.Activity
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import fi.sulku.sulkumail.BuildConfig
import fi.sulku.sulkumail.data.model.User
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import org.koin.core.annotation.Single

/**
 * Native Google sign-in: the "Sign in with Google" dialog picks the account, then Google Play services'
 * consent sheet grants Gmail access. No browser. Play services keeps and refreshes the tokens itself.
 */
@Single
internal class AndroidGoogleAuthProvider(private val context: Context) : AuthProvider {
    override val provider = MailProvider.GOOGLE
    override val description = "Account on this phone"
    private val scopes = provider.scopes.map(::Scope)
    /** Folders are synced at once; the ones that wait find access already granted instead of asking again. */
    private val authorizing = Mutex()

    override suspend fun signIn(): User? = try {
        val activity = SignInActivity.require()
        val user = userFromIdToken(provider, pickAccount(activity).idToken)
        // Asks for Gmail access for this account.
        authorize(user.email)
        user
    } catch (e: SignInCancelled) {
        null
    }

    /** Play services caches and refreshes the token; the consent sheet shows only if access was revoked. */
    suspend fun accessToken(user: User): String = try {
        authorize(user.email)
    } catch (_: SignInCancelled) {
        error("Gmail access for ${user.email} was not granted")
    }

    private suspend fun pickAccount(activity: ComponentActivity): GoogleIdTokenCredential {
        val webClientId = BuildConfig.GOOGLE_WEB_CLIENT_ID
            .ifBlank { error("Set sulkumail.google.webClientId in local.properties") }
        // The "Sign in with Google" dialog: every account on the phone plus "Add another account"
        // (which adds it to the phone), so it also works when the phone has no Google account yet.
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build())
            .build()

        val credential = try {
            CredentialManager.create(activity).getCredential(activity, request).credential
        } catch (e: GetCredentialCancellationException) {
            throw SignInCancelled()
        }
        check(credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            "Unexpected credential type: ${credential.type}"
        }
        return GoogleIdTokenCredential.createFrom(credential.data)
    }

    /** Returns an access token, showing the consent sheet only when Gmail access isn't granted yet. */
    private suspend fun authorize(email: String): String = authorizing.withLock {
        val request = AuthorizationRequest.Builder()
            .setRequestedScopes(scopes)
            .setAccount(Account(email, "com.google"))
            .build()
        val result = Identity.getAuthorizationClient(context).authorize(request).await()
        if (!result.hasResolution()) {
            return@withLock result.accessToken ?: error("Google returned no access token")
        }

        val pendingIntent = result.pendingIntent ?: error("Google's consent screen could not be shown")
        val activityResult = SignInActivity.launch(pendingIntent.intentSender)
        if (activityResult.resultCode != Activity.RESULT_OK) throw SignInCancelled()
        val granted = try {
            Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(activityResult.data)
        } catch (e: ApiException) {
            error("Gmail access was not granted (${e.statusCode})")
        }
        granted.accessToken ?: error("Google returned no access token")
    }
}
