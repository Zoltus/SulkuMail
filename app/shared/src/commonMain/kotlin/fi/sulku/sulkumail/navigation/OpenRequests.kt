package fi.sulku.sulkumail.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.repositories.MailRepository
import fi.sulku.sulkumail.data.repositories.UserRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import org.koin.core.annotation.Single

/** What a clicked notification opens: a mail in an account's inbox, or without [mailId] the inbox. */
data class OpenRequest(val userId: UserId, val mailId: MailId?)

/** The mail, or if there are several, the inbox the newest one is in. */
internal fun openRequestOf(mails: List<Mail>): OpenRequest =
    mails.maxBy { it.receivedAtEpochMillis }.let { OpenRequest(it.userId, it.id.takeIf { mails.size == 1 }) }

/** Carries clicks on notifications to the screens. The click may have started the app, so it waits until they're there. */
@Single
class OpenRequests(private val users: UserRepository, private val mails: MailRepository) {
    private val waiting = MutableStateFlow<OpenRequest?>(null)

    fun open(request: OpenRequest) {
        waiting.value = request
    }

    /** Gives the screens to open to [show], once for each request, until cancelled. */
    suspend fun handle(show: (List<Route>) -> Unit): Nothing = waiting.collectLatest { request ->
        if (request == null) return@collectLatest
        show(screensFor(request))
        waiting.compareAndSet(request, null) // Only now, as the screens may be made again while the mail is looked up.
    }

    /** The mail may be gone from the inbox by now, or the whole account. */
    private suspend fun screensFor(request: OpenRequest): List<Route> {
        val user = users.getUser(request.userId) ?: users.observeUsers().first().firstOrNull() ?: return emptyList()
        val inbox = Route.MailsRoute(user.id, Folder.INBOX)
        val mail = request.mailId?.let { mails.observeMail(request.userId, it, Folder.INBOX).first() } ?: return listOf(inbox)
        return listOf(inbox, Route.MailRoute(mail.userId, mail.id, mail.folder))
    }
}

/** Opens [routes] on top of each other. The mails that were open are closed, so going back leads to the list and not to them. */
internal fun NavBackStack<NavKey>.open(routes: List<Route>) {
    if (routes.isEmpty() || takeLast(routes.size) == routes) return
    removeAll { it is Route.MailRoute || it in routes }
    addAll(routes)
}
