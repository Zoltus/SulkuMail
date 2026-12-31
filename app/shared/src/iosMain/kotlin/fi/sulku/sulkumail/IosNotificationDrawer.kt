package fi.sulku.sulkumail

import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.navigation.OpenRequests
import org.koin.core.annotation.Single
import org.koin.mp.KoinPlatform
import platform.Foundation.timeIntervalSince1970
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

private const val MAILS = "mails"

/** iOS groups notifications by their thread, which is the account here. */
@Single
internal class IosNotificationDrawer : NotificationDrawer {
    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    override suspend fun showing(): List<MailNotification> =
        delivered().sortedBy { it.date.timeIntervalSince1970 }.mapNotNull { it.request.content.toMailNotification() }

    override suspend fun show(new: Map<MailNotification, NewMailText>, withSound: Boolean) {
        val last = new.keys.last()
        new.forEach { (about, text) ->
            add(about.key, UNMutableNotificationContent().apply {
                setTitle(text.title)
                setBody(text.message)
                setThreadIdentifier(about.userId.value)
                setUserInfo(mapOf(MAILS to about.mails.map { it.value }))
                if (withSound && about == last) setSound(UNNotificationSound.defaultSound)
            })
        }
    }

    override suspend fun keepOnly(left: List<MailNotification>) {
        val keep = left.map { it.key }.toSet()
        center.removeDeliveredNotificationsWithIdentifiers(delivered().map { it.request.identifier }.filter { it !in keep })
    }

    /** Waits until iOS has it, as the app may be stopped right after. */
    private suspend fun add(key: String, content: UNNotificationContent) = suspendCoroutine { done ->
        center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(key, content, trigger = null)) { done.resume(Unit) }
    }

    private suspend fun delivered(): List<UNNotification> = suspendCoroutine { done ->
        center.getDeliveredNotificationsWithCompletionHandler { done.resume(it.orEmpty().filterIsInstance<UNNotification>()) }
    }
}

/** Opens what a clicked notification is about. */
internal object NotificationClicks : NSObject(), UNUserNotificationCenterDelegateProtocol {
    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        didReceiveNotificationResponse: UNNotificationResponse,
        withCompletionHandler: () -> Unit,
    ) {
        didReceiveNotificationResponse.notification.request.content.toMailNotification()
            ?.let { KoinPlatform.getKoin().get<OpenRequests>().open(it.opens) }
        withCompletionHandler()
    }
}

private fun UNNotificationContent.toMailNotification(): MailNotification? {
    val mails = (userInfo[MAILS] as? List<*>)?.filterIsInstance<String>()?.ifEmpty { null } ?: return null
    return MailNotification(UserId(threadIdentifier), mails.map(::MailId))
}
