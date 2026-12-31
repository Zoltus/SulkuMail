package fi.sulku.sulkumail

import androidx.compose.runtime.Composable
import fi.sulku.sulkumail.data.model.BackgroundSettings
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.displayNameOf

/** Off on phones, where the user has to allow them first. */
internal expect val notifyByDefault: Boolean

/** How often there can be a notification, in minutes; 0 is always. Empty where they can't be shown. */
internal expect val notifyChoices: List<Int>

/** What Settings tells about fetching mail in the background. */
internal expect val backgroundDescription: String

/** Returns what asks the user to allow notifications, if that's needed. */
@Composable
internal expect fun rememberNotificationPermission(onAnswer: (allowed: Boolean) -> Unit): () -> Unit

/** Settings that only the desktop app has. */
@Composable
internal expect fun DesktopSettings(settings: BackgroundSettings, update: ((BackgroundSettings) -> BackgroundSettings) -> Unit)

internal class NewMailText(val title: String, val message: String)

/** The sender and subject of one mail, or how many there are and from whom. [areRest]: others have their own notifications. */
internal fun newMailText(mails: List<Mail>, areRest: Boolean = false): NewMailText {
    val senders = mails.map { displayNameOf(it.sender) }.distinct().joinToString()
    return mails.singleOrNull()?.let { NewMailText(senders, it.subject.ifBlank { "(no subject)" }) }
        ?: NewMailText("${mails.size} ${if (areRest) "more" else "new"} mails", senders)
}
