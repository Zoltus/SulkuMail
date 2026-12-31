package fi.sulku.sulkumail

import android.app.ActivityManager
import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import fi.sulku.sulkumail.auth.WithoutScreens
import fi.sulku.sulkumail.data.model.BackgroundSettings
import fi.sulku.sulkumail.data.repositories.BackgroundSettingsRepository
import fi.sulku.sulkumail.data.repositories.BackgroundSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.mp.KoinPlatform
import java.util.concurrent.TimeUnit

private const val WORK = "mail-check"

/**
 * Keeps the background mail check as chosen in Settings, and removes notifications of mail that's read.
 * Call when the app's process starts, after Koin.
 */
fun startMailCheck(context: Context) {
    CoroutineScope(Dispatchers.Default).launch {
        KoinPlatform.getKoin().get<BackgroundSettingsRepository>().settings.collect { schedule(context, it) }
    }
    CoroutineScope(Dispatchers.Default).launch { KoinPlatform.getKoin().get<MailNotifications>().keepClear() }
}

private fun schedule(context: Context, settings: BackgroundSettings) {
    val work = WorkManager.getInstance(context)
    if (!settings.notify) {
        work.cancelUniqueWork(WORK)
        return
    }
    val request = PeriodicWorkRequestBuilder<MailCheckWorker>(settings.notifyMinutes.toLong(), TimeUnit.MINUTES)
        .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
        .build()
    work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request) // Doesn't start the wait over.
}

/** Fetches new mail and tells about it. Android runs this even when the app is closed. */
internal class MailCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Mail fetched now would never be told about; this way it is once notifications are allowed again.
        if (!NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) return Result.success()
        val notifications = KoinPlatform.getKoin().get<MailNotifications>()
        withContext(WithoutScreens) {
            KoinPlatform.getKoin().get<BackgroundSync>().fetchInboxes { if (!isInFront()) notifications.tellAbout(it) }
        }
        notifications.clearOld() // Android may freeze the app after this.
        return Result.success()
    }

    private fun isInFront(): Boolean {
        val process = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        return process.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }
}
