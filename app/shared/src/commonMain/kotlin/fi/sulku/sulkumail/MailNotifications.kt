package fi.sulku.sulkumail

import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.MailKey
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.repositories.MailRepository
import fi.sulku.sulkumail.navigation.OpenRequest
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retry
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Provided
import org.koin.core.annotation.Single
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** One notification on a phone, about one mail of an account or several of them. */
internal data class MailNotification(val userId: UserId, val mails: List<MailId>) {
    /** Tells it apart from all others. */
    val key get() = "${userId.value} ${mails.first().value} ${mails.size}"

    /** What a click opens. */
    val opens get() = OpenRequest(userId, mails.singleOrNull())
}

/** Where the phone shows notifications. It keeps them when the app is closed, so what it shows is asked from it. */
internal interface NotificationDrawer {
    /** The app's notifications, oldest first. */
    suspend fun showing(): List<MailNotification>

    /** Adds [new], which are all of one account, on top. */
    suspend fun show(new: Map<MailNotification, NewMailText>, withSound: Boolean)

    /** Removes the app's other notifications than [left]. */
    suspend fun keepOnly(left: List<MailNotification>)
}

/** The notifications of new mail on phones. Desktop has its own, see MailTray. */
@Single
internal class MailNotifications(private val mails: MailRepository, @Provided private val drawer: NotificationDrawer) {
    private val lock = Mutex()
    private var lastSound = Instant.DISTANT_PAST

    /**
     * Tells about [arrived] mail of one account. Finishes even when the phone stops the check, as this mail isn't
     * new the next time. Accounts are checked at the same time, so only the first one makes a sound.
     */
    suspend fun tellAbout(arrived: List<Mail>) = withContext(NonCancellable) {
        lock.withLock {
            val new = notificationsOf(arrived)
            val showing = drawer.showing()
            if (showing.size + new.size > MAX_SHOWING) drawer.keepOnly(showing.takeLast(MAX_SHOWING - new.size))
            val now = Clock.System.now()
            val withSound = now - lastSound !in 0.seconds..1.minutes
            drawer.show(new, withSound)
            if (withSound) lastSound = now
        }
    }

    /** Removes the notifications of mail that's read or no longer in the inbox, or whose account was removed. */
    suspend fun clearOld() = lock.withLock {
        val showing = drawer.showing()
        val unread = if (showing.isEmpty()) emptySet() else mails.unreadInInbox(showing.flatMap { it.keys })
        val left = showing.filter { notification -> notification.keys.any { it in unread } }
        // Also when there are none: Android may still show the summary of a group whose last notification was opened.
        if (left.isEmpty() || left.size < showing.size) drawer.keepOnly(left)
    }

    /** Clears old notifications whenever the cached mail changes, until cancelled. */
    suspend fun keepClear() = mails.observeChanges()
        .onEach {
            clearOld()
            delay(1.seconds) // A big download changes the mail all the time.
        }
        .retry { // The database may not open; the app's window tells about it.
            delay(1.minutes)
            true
        }
        .collect {}

    private val MailNotification.keys get() = mails.map { MailKey(userId, it) }
}

/** With more, Android starts to leave out new ones. */
private const val MAX_SHOWING = 20
private const val MAX_AT_ONCE = 5

/** The phone has to keep these IDs with the notification, and doesn't take any amount of data. */
private const val MAX_IDS = 50

/** One for each mail, or when there are many, for the newest ones and one about the rest. The newest is last, to be on top. */
private fun notificationsOf(arrived: List<Mail>): Map<MailNotification, NewMailText> {
    val newestFirst = arrived.sortedByDescending { it.receivedAtEpochMillis }
    val rest = if (arrived.size > MAX_AT_ONCE) newestFirst.drop(MAX_AT_ONCE - 1) else emptyList()
    fun about(mails: List<Mail>) = MailNotification(mails.first().userId, mails.take(MAX_IDS).map { it.id })
    return buildMap {
        if (rest.isNotEmpty()) put(about(rest), newMailText(rest, areRest = true))
        newestFirst.dropLast(rest.size).asReversed().forEach { put(about(listOf(it)), newMailText(listOf(it))) }
    }
}
