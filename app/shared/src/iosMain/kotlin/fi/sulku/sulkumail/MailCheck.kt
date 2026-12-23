package fi.sulku.sulkumail

import fi.sulku.sulkumail.data.model.BackgroundSettings
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.repositories.BackgroundSettingsRepository
import fi.sulku.sulkumail.data.repositories.BackgroundSync
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGTask
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNUserNotificationCenter

/** Also in Info.plist: iOS only allows the tasks listed there. */
private const val TASK = "fi.sulku.sulkumail.mailcheck"

private val scope = CoroutineScope(Dispatchers.Default)
private val settings get() = KoinPlatform.getKoin().get<BackgroundSettingsRepository>().settings

/** Lets iOS wake the app to look for new mail. The Swift app calls this while it starts; later iOS doesn't accept it. */
fun startMailCheck() {
    initIosKoin()
    BGTaskScheduler.sharedScheduler.registerForTaskWithIdentifier(TASK, usingQueue = null) { task -> task?.let(::checkMail) }
    scope.launch { settings.distinctUntilChanged().collect(::schedule) }
}

@OptIn(ExperimentalForeignApi::class)
private fun schedule(settings: BackgroundSettings) {
    if (!settings.notify) return BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(TASK)
    val request = BGAppRefreshTaskRequest(TASK)
    request.earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(settings.notifyMinutes * 60.0)
    BGTaskScheduler.sharedScheduler.submitTaskRequest(request, error = null)
}

private fun checkMail(task: BGTask) {
    val job = scope.launch {
        schedule(settings.first()) // iOS runs a request only once.
        val mails = KoinPlatform.getKoin().get<BackgroundSync>().fetchInboxes()
        if (mails.isNotEmpty()) notifyAbout(mails)
    }
    task.expirationHandler = { job.cancel() } // Out of time.
    job.invokeOnCompletion { task.setTaskCompletedWithSuccess(it == null) }
}

private fun notifyAbout(mails: List<Mail>) {
    val text = newMailText(mails)
    val content = UNMutableNotificationContent().apply {
        setTitle(text.title)
        setBody(text.message)
    }
    UNUserNotificationCenter.currentNotificationCenter().addNotificationRequest(
        UNNotificationRequest.requestWithIdentifier(mails.first().id.value, content, trigger = null),
        withCompletionHandler = null,
    )
}
