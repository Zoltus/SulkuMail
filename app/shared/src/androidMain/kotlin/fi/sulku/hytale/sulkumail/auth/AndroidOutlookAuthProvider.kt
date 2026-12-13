package fi.sulku.hytale.sulkumail.auth

import android.content.Context
import com.microsoft.identity.client.AcquireTokenParameters
import com.microsoft.identity.client.AuthenticationCallback
import com.microsoft.identity.client.IAuthenticationResult
import com.microsoft.identity.client.IMultipleAccountPublicClientApplication
import com.microsoft.identity.client.Prompt
import com.microsoft.identity.client.PublicClientApplication
import com.microsoft.identity.client.exception.MsalException
import com.microsoft.identity.client.exception.MsalUserCancelException
import fi.sulku.hytale.sulkumail.BuildConfig
import fi.sulku.hytale.sulkumail.data.model.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Microsoft sign-in with MSAL. Uses the Microsoft Authenticator app when installed, otherwise an
 * in-app WebView, so the browser never opens. MSAL keeps and refreshes the tokens itself.
 */
internal class AndroidOutlookAuthProvider(private val context: Context) : AuthProvider {
    override val provider = MailProvider.OUTLOOK

    /** MSAL wants a single instance. Created on first use; `lazy` makes that thread-safe. */
    private val app: IMultipleAccountPublicClientApplication by lazy {
        PublicClientApplication.createMultipleAccountPublicClientApplication(context, writeConfig())
    }

    override suspend fun signIn(): User? = try {
        // Creating the MSAL app reads and writes files, so it can't run on the main thread.
        val result = acquireInteractive(withContext(Dispatchers.IO) { app })
        val idToken = result.account.idToken ?: error("Microsoft sign-in returned no ID token")
        // Same ID token claims as desktop, so an account gets the same ID on every platform.
        userFromIdToken(provider, idToken)
    } catch (e: SignInCancelled) {
        null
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

    private suspend fun acquireInteractive(app: IMultipleAccountPublicClientApplication): IAuthenticationResult {
        val activity = SignInActivity.require()
        return suspendCancellableCoroutine { cont ->
            app.acquireToken(
                AcquireTokenParameters.Builder()
                    .startAuthorizationFromActivity(activity)
                    .withScopes(provider.scopes)
                    .withPrompt(Prompt.SELECT_ACCOUNT)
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
