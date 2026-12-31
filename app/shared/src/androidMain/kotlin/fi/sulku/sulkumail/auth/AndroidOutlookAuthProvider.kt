package fi.sulku.sulkumail.auth

import android.content.Context
import com.microsoft.identity.client.AcquireTokenParameters
import com.microsoft.identity.client.AcquireTokenSilentParameters
import com.microsoft.identity.client.AuthenticationCallback
import com.microsoft.identity.client.IAccount
import com.microsoft.identity.client.IAuthenticationResult
import com.microsoft.identity.client.IMultipleAccountPublicClientApplication
import com.microsoft.identity.client.IPublicClientApplication
import com.microsoft.identity.client.Prompt
import com.microsoft.identity.client.PublicClientApplication
import com.microsoft.identity.client.SilentAuthenticationCallback
import com.microsoft.identity.client.exception.MsalException
import com.microsoft.identity.client.exception.MsalUiRequiredException
import com.microsoft.identity.client.exception.MsalUserCancelException
import fi.sulku.sulkumail.BuildConfig
import fi.sulku.sulkumail.data.model.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Single
import java.io.File
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Microsoft sign-in with MSAL. Uses the Microsoft Authenticator app when installed, otherwise an
 * in-app WebView, so the browser never opens. MSAL keeps and refreshes the tokens itself.
 */
@Single
internal class AndroidOutlookAuthProvider(private val context: Context) : AuthProvider {
    override val provider = MailProvider.OUTLOOK

    /** MSAL wants a single instance. Created on first use; `lazy` makes that thread-safe. */
    private val msal: IMultipleAccountPublicClientApplication by lazy {
        PublicClientApplication.createMultipleAccountPublicClientApplication(context, writeConfig())
    }

    override suspend fun signIn(): User? = try {
        val result = acquireInteractive(app(), account = null, provider.scopes + provider.sendScopes)
        result.account.toUser() ?: error("Microsoft sign-in returned no ID token")
    } catch (e: SignInCancelled) {
        null
    }

    /** MSAL refreshes silently; its sign-in UI shows only when Microsoft requires it. */
    suspend fun accessToken(user: User, toSend: Boolean): String {
        val app = app()
        val scopes = if (toSend) provider.scopes + provider.sendScopes else provider.scopes
        val account = findAccount(app, user) ?: error("Sign in to ${user.email} again")
        return try {
            acquireSilent(app, account, scopes).accessToken
        } catch (e: MsalUiRequiredException) {
            try {
                acquireInteractive(app, account, scopes).accessToken
            } catch (e: SignInCancelled) {
                error("Sign in to ${user.email} again")
            }
        }
    }

    /** Removes the account from MSAL's cache. */
    suspend fun signOut(user: User) {
        val app = app()
        findAccount(app, user)?.let { remove(app, it) }
    }

    /** Empties MSAL's cache. */
    suspend fun signOutAll() {
        val app = app()
        accounts(app).forEach { remove(app, it) }
    }

    private suspend fun remove(app: IMultipleAccountPublicClientApplication, account: IAccount) =
        suspendCancellableCoroutine { cont ->
            app.removeAccount(account, object : IMultipleAccountPublicClientApplication.RemoveAccountCallback {
                override fun onRemoved() = cont.resume(Unit)
                override fun onError(exception: MsalException) = cont.resumeWithException(
                    IllegalStateException(exception.message ?: "Signing out of Microsoft failed", exception)
                )
            })
        }

    // Creating the MSAL app reads and writes files, so it can't run on the main thread.
    private suspend fun app() = withContext(Dispatchers.IO) { msal }

    // Same ID token claims as desktop, so an account gets the same ID on every platform.
    private fun IAccount.toUser(): User? = idToken?.let { userFromIdToken(provider, it) }

    private suspend fun findAccount(app: IMultipleAccountPublicClientApplication, user: User): IAccount? =
        accounts(app).find { it.toUser()?.id == user.id }

    private suspend fun accounts(app: IMultipleAccountPublicClientApplication): List<IAccount> =
        suspendCancellableCoroutine { cont ->
            app.getAccounts(object : IPublicClientApplication.LoadAccountsCallback {
                override fun onTaskCompleted(result: List<IAccount>?) = cont.resume(result.orEmpty())
                override fun onError(exception: MsalException) = cont.resumeWithException(
                    IllegalStateException(exception.message ?: "Reading the Microsoft accounts failed", exception)
                )
            })
        }

    /** Throws [MsalUiRequiredException] as-is, so the caller can fall back to the sign-in UI. */
    private suspend fun acquireSilent(
        app: IMultipleAccountPublicClientApplication,
        account: IAccount,
        scopes: List<String>,
    ): IAuthenticationResult =
        suspendCancellableCoroutine { cont ->
            app.acquireTokenSilentAsync(
                AcquireTokenSilentParameters.Builder()
                    .forAccount(account)
                    .fromAuthority(account.authority)
                    .withScopes(scopes)
                    .withCallback(object : SilentAuthenticationCallback {
                        override fun onSuccess(result: IAuthenticationResult) = cont.resume(result)
                        override fun onError(exception: MsalException) = cont.resumeWithException(
                            if (exception is MsalUiRequiredException) exception
                            else IllegalStateException(exception.message ?: "Microsoft token refresh failed", exception)
                        )
                    })
                    .build()
            )
        }

    /** Writes MSAL's config file, built from local.properties so client IDs stay out of git. */
    private fun writeConfig(): File {
        val clientId = BuildConfig.MICROSOFT_CLIENT_ID
            .ifBlank { error("Set sulkumail.microsoft.clientId in local.properties") }
        val signatureHash = BuildConfig.MICROSOFT_ANDROID_SIGNATURE_HASH
            .ifBlank { error("Set sulkumail.microsoft.androidSignatureHash in local.properties") }
        val redirectUri = "msauth://${context.packageName}/${URLEncoder.encode(signatureHash, "UTF-8")}"

        val config = """
            {
              "client_id": "$clientId",
              "redirect_uri": "$redirectUri",
              "authorization_user_agent": "WEBVIEW",
              "broker_redirect_uri_registered": true,
              "account_mode": "MULTIPLE",
              "authorities": [
                {
                  "type": "AAD",
                  "audience": { "type": "AzureADandPersonalMicrosoftAccount", "tenant_id": "common" },
                  "default": true
                }
              ]
            }
        """.trimIndent()
        return File(context.noBackupFilesDir, "msal_config.json").apply { writeText(config) }
    }

    /** [account] null: pick an account (sign-in). Otherwise: sign that account in again. */
    private suspend fun acquireInteractive(
        app: IMultipleAccountPublicClientApplication,
        account: IAccount?,
        scopes: List<String>,
    ): IAuthenticationResult {
        val activity = SignInActivity.require()
        return suspendCancellableCoroutine { cont ->
            app.acquireToken(
                AcquireTokenParameters.Builder()
                    .startAuthorizationFromActivity(activity)
                    .withScopes(scopes)
                    .apply { if (account != null) forAccount(account) else withPrompt(Prompt.SELECT_ACCOUNT) }
                    .withCallback(object : AuthenticationCallback {
                        override fun onSuccess(result: IAuthenticationResult) = cont.resume(result)
                        override fun onCancel() = cont.resumeWithException(SignInCancelled())
                        override fun onError(exception: MsalException) = cont.resumeWithException(
                            if (exception is MsalUserCancelException) SignInCancelled()
                            else IllegalStateException(exception.message ?: "Microsoft sign-in failed", exception)
                        )
                    })
                    .build()
            )
        }
    }
}
