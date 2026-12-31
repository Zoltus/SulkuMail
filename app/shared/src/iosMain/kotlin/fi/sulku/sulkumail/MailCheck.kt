package fi.sulku.sulkumail

import fi.sulku.sulkumail.data.model.BackgroundSettings
import fi.sulku.sulkumail.data.repositories.BackgroundSettingsRepository
import fi.sulku.sulkumail.data.repositories.BackgroundSync
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGTask
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.UserNotifications.UNUserNotificationCenter

/** Also in Info.plist: iOS only allows the tasks listed there. */
private const val TASK = "fi.sulku.sulkumail.mailcheck"

private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
private val settings get() = KoinPlatform.getKoin().get<BackgroundSettingsRepository>().settings
private val notifications get() = KoinPlatform.getKoin().get<MailNotifications>()

/**
 * Lets iOS wake the app to look for new mail, removes notifications of mail that's read and opens the clicked ones.
 * The Swift app calls this while it starts; later iOS doesn't accept it.
 */
fun startMailCheck() {
    initIosKoin()
    BGTaskScheduler.sharedScheduler.registerForTaskWithIdentifier(TASK, usingQueue = null) { task -> task?.let(::checkMail) }
    UNUserNotificationCenter.currentNotificationCenter().delegate = NotificationClicks
    scope.launch { settings.collect(::schedule) }
    scope.launch { notifications.keepClear() }
}

@OptIn(ExperimentalForeignApi::class)
private fun schedule(settings: BackgroundSettings) {
    if (!settings.notify) return BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(TASK)
    val request = BGAppRefreshTaskRequest(TASK)
    request.earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(settings.notifyMinutes * 60.0)
    BGTaskScheduler.sharedScheduler.submitTaskRequest(request, error = null)
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun checkMail(task: BGTask) {
    val job = scope.async {
        // Not opening the database, for example, would otherwise crash the app. Its window tells about it.
        val error = errorMessageOf("") {
            schedule(settings.first()) // iOS runs a request only once.
            KoinPlatform.getKoin().get<BackgroundSync>().fetchInboxes(notifications::tellAbout)
            notifications.clearOld() // iOS may stop the app after this.
        }
        error == null
    }
    task.expirationHandler = { job.cancel() } // Out of time.
    job.invokeOnCompletion { task.setTaskCompletedWithSuccess(it == null && job.getCompleted()) }
}
