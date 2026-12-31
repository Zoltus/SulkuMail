package fi.sulku.sulkumail

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import fi.sulku.sulkumail.app.shared.R
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.navigation.OpenRequest
import fi.sulku.sulkumail.navigation.OpenRequests
import org.koin.core.annotation.Single
import org.koin.mp.KoinPlatform
import kotlin.random.Random

private const val CHANNEL = "new-mail"
private const val MAILS = "mails"

// What a click opens.
private const val ACCOUNT = "account"
private const val OPENED_MAIL = "mail"

// Android tells notifications apart by a number and a text. The text is [MailNotification.key], or the account for a summary.
private const val MAIL = 1
private const val SUMMARY = 2

/** Each account's notifications are a group, which needs a summary: it makes the sound, and Android shows the group in it. */
@Single
internal class AndroidNotificationDrawer(private val context: Context) : NotificationDrawer {
    private val manager = NotificationManagerCompat.from(context)

    override suspend fun showing(): List<MailNotification> =
        manager.activeNotifications.sortedBy { it.postTime }.mapNotNull { it.notification.toMailNotification() }

    @SuppressLint("MissingPermission") // Checked before fetching.
    override suspend fun show(new: Map<MailNotification, NewMailText>, withSound: Boolean) {
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT).setName("New mail").build()
        )
        new.forEach { (about, text) ->
            val notification = builder(about.opens)
                .setContentTitle(text.title)
                .setContentText(text.message)
                .addExtras(Bundle().apply { putStringArray(MAILS, about.mails.map { it.value }.toTypedArray()) })
                .build()
            manager.notify(about.key, MAIL, notification)
        }
        val account = new.keys.first().userId
        val summary = builder(OpenRequest(account, mailId = null)).setContentTitle("New mail").setGroupSummary(true).setSilent(!withSound).build()
        manager.notify(account.value, SUMMARY, summary)
    }

    override suspend fun keepOnly(left: List<MailNotification>) {
        val keep = left.flatMap { listOf(it.key to MAIL, it.userId.value to SUMMARY) }.toSet()
        manager.activeNotifications
            .filter { it.tag != null && (it.id == MAIL || it.id == SUMMARY) && (it.tag to it.id) !in keep }
            .forEach { manager.cancel(it.tag, it.id) }
    }

    private fun builder(opens: OpenRequest) = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_new_mail)
        .setContentIntent(intentFor(opens))
        .setAutoCancel(true)
        .setGroup(opens.userId.value)
        .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)

    /**
     * Opens the app as the launcher does, or its later taps would open the app twice. That leaves only the number to tell the
     * notifications' intents apart; a hash of the mail's ID could be the same for two.
     */
    private fun intentFor(opens: OpenRequest): PendingIntent? {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        intent.setPackage(null)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(ACCOUNT, opens.userId.value)
            .putExtra(OPENED_MAIL, opens.mailId?.value)
        return PendingIntent.getActivity(context, Random.nextInt(), intent, PendingIntent.FLAG_IMMUTABLE)
    }
}

/**
 * Opens what the clicked notification that started the activity with [intent] is about. Other apps can start it too,
 * so what the intent says is only looked up among the user's mail.
 */
fun openFromNotification(intent: Intent) {
    // Returning from the list of recent apps repeats the last intent.
    if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
    val request = runCatching { // Broken extras can't be read.
        intent.getStringExtra(ACCOUNT)?.let { OpenRequest(UserId(it), intent.getStringExtra(OPENED_MAIL)?.let(::MailId)) }
    }.getOrNull() ?: return
    KoinPlatform.getKoin().get<OpenRequests>().open(request)
}

/** Null for a summary. */
private fun Notification.toMailNotification(): MailNotification? {
    val mails = extras.getStringArray(MAILS) ?: return null
    return MailNotification(UserId(group), mails.map(::MailId))
}
