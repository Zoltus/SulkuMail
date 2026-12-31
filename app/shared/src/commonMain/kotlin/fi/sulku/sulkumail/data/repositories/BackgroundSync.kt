package fi.sulku.sulkumail.data.repositories

import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.remote.MailChanges
import fi.sulku.sulkumail.errorMessageOf
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.core.annotation.Single
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** Fetches every account's new mail again and again, so it shows up without opening or refreshing a folder. */
@Single
class BackgroundSync(
    private val users: UserRepository,
    private val mails: MailRepository,
    private val mailSync: MailSyncRepository,
) {
    /** Unread mail that just arrived in an account's inbox. */
    val newMail: SharedFlow<List<Mail>>
        field = MutableSharedFlow()

    /** Fetches now and then every [interval], until cancelled. Starts over when an account is added or changed. */
    suspend fun run(interval: Duration = 3.minutes) = users.observeUsers().collectLatest { accounts ->
        while (true) {
            coroutineScope { accounts.forEach { launch { fetchAll(it) } } }
            delay(interval)
        }
    }

    /**
     * Fetches every account's inbox once, for when a phone wakes the closed app. Hands each account's new
     * unread mail to [tell] right away, as the phone may stop this while a slow account is still loading.
     */
    suspend fun fetchInboxes(tell: suspend (List<Mail>) -> Unit) = coroutineScope {
        users.observeUsers().first().forEach { user ->
            launch { fetch(user, Folder.INBOX).let { if (it.isNotEmpty()) tell(it) } }
        }
    }

    /** The inbox, and the folders opened before: the others may have years of mail nobody has asked for. */
    private suspend fun fetchAll(user: User) {
        val downloaded = mutableMapOf<String, MailChanges>()
        for (folder in Folder.real) {
            val arrived = fetch(user, folder, downloaded)
            if (folder == Folder.INBOX && arrived.isNotEmpty()) newMail.emit(arrived)
        }
    }

    private suspend fun fetch(user: User, folder: Folder, downloaded: MutableMap<String, MailChanges> = mutableMapOf()): List<Mail> {
        var arrived = emptyList<Mail>()
        // Nobody is waiting for this, so a failure (offline) is only tried again next time.
        errorMessageOf("") {
            if (folder == Folder.INBOX || mails.getSyncPoint(user.id, folder) != null) arrived = mailSync.sync(user, folder, downloaded)
        }
        return arrived
    }
}
