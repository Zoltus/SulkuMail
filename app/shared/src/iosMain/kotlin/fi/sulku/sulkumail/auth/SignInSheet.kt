package fi.sulku.sulkumail.auth

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.AuthenticationServices.ASPresentationAnchor
import platform.AuthenticationServices.ASWebAuthenticationPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASWebAuthenticationSession
import platform.AuthenticationServices.ASWebAuthenticationSessionCallback
import platform.AuthenticationServices.ASWebAuthenticationSessionErrorCodeCanceledLogin
import platform.AuthenticationServices.ASWebAuthenticationSessionErrorDomain
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.darwin.NSObject

/**
 * Shows [url] in the system's sign-in sheet until it opens an address starting with [scheme], and returns that one's
 * query, still encoded. iOS hands it to this app only. Null if the user closed the sheet.
 */
internal suspend fun showSignInSheet(url: String, scheme: String): String? = withContext(Dispatchers.Main) {
    val answer = CompletableDeferred<String?>()
    val session = ASWebAuthenticationSession(
        uRL = NSURL(string = url),
        callback = ASWebAuthenticationSessionCallback.callbackWithCustomScheme(scheme),
    ) { address, error ->
        when {
            address != null -> answer.complete(address.query.orEmpty())
            error?.domain == ASWebAuthenticationSessionErrorDomain &&
                error?.code == ASWebAuthenticationSessionErrorCodeCanceledLogin -> answer.complete(null)
            else -> answer.completeExceptionally(IllegalStateException(error?.localizedDescription ?: "Sign-in failed"))
        }
    }
    session.presentationContextProvider = SheetAnchor
    try {
        // Does nothing if the session has already told what's wrong.
        if (!session.start()) answer.completeExceptionally(IllegalStateException("The sign-in page could not be shown"))
        answer.await()
    } finally {
        if (!answer.isCompleted) session.cancel() // Closes the sheet when the app stops waiting for it.
    }
}

/** The window the sheet opens on. An object, because the session doesn't keep it alive. */
private object SheetAnchor : NSObject(), ASWebAuthenticationPresentationContextProvidingProtocol {
    override fun presentationAnchorForWebAuthenticationSession(session: ASWebAuthenticationSession): ASPresentationAnchor =
        UIApplication.sharedApplication.connectedScenes.firstNotNullOfOrNull { (it as? UIWindowScene)?.keyWindow } ?: UIWindow()
}
