package fi.sulku.sulkumail.auth

import android.content.Intent
import android.content.IntentSender
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.lang.ref.WeakReference
import kotlin.coroutines.CoroutineContext

/** Thrown inside the Android sign-in flows when the user backs out; the providers turn it into `null`. */
internal class SignInCancelled : Exception("Sign-in was cancelled")

/** In the coroutine context of work done while the app is closed: a sign-in screen can't open then, and would be waited for forever. */
internal object WithoutScreens : CoroutineContext.Element, CoroutineContext.Key<WithoutScreens> {
    override val key get() = this
}

/**
 * The activity that sign-in screens open from. MainActivity hands itself over in `onCreate`
 * ([attachSignIn]), which is also where Android wants result launchers registered.
 */
internal object SignInActivity {
    private var activity: WeakReference<ComponentActivity>? = null
    private var senderLauncher: ActivityResultLauncher<IntentSenderRequest>? = null
    private var intentLauncher: ActivityResultLauncher<Intent>? = null
    // Kept outside the activity, so a result still arrives after the screen is recreated (e.g. rotation).
    private var pending: CompletableDeferred<ActivityResult>? = null
    /** One screen at a time: a second one would take over [pending], and the first would wait forever. */
    private val screen = Mutex()

    fun attach(activity: ComponentActivity) {
        this.activity = WeakReference(activity)
        senderLauncher = activity.registerForActivityResult(StartIntentSenderForResult()) { pending?.complete(it) }
        intentLauncher = activity.registerForActivityResult(StartActivityForResult()) { pending?.complete(it) }
    }

    suspend fun require(): ComponentActivity {
        checkCanOpen()
        return activity?.get() ?: error(NOT_OPEN)
    }

    /** Shows a Google screen (e.g. Gmail consent) and waits until the user finishes it. */
    suspend fun launch(intentSender: IntentSender): ActivityResult =
        await { checkNotNull(senderLauncher) { NOT_OPEN }.launch(IntentSenderRequest.Builder(intentSender).build()) }

    /** Opens a screen (e.g. the browser sign-in) and waits until the user finishes it. */
    suspend fun launch(intent: Intent): ActivityResult =
        await { checkNotNull(intentLauncher) { NOT_OPEN }.launch(intent) }

    private suspend fun await(start: () -> Unit): ActivityResult {
        checkCanOpen()
        return screen.withLock {
            val result = CompletableDeferred<ActivityResult>().also { pending = it }
            start()
            result.await()
        }
    }

    private suspend fun checkCanOpen() = check(currentCoroutineContext()[WithoutScreens] == null) { NOT_OPEN }

    private const val NOT_OPEN = "Open the app before signing in"
}

/** Call from MainActivity.onCreate, before setContent. */
fun attachSignIn(activity: ComponentActivity) = SignInActivity.attach(activity)
