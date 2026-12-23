package fi.sulku.sulkumail

import androidx.compose.ui.window.TrayState
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.UserId
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals

class MailTrayTest {
    private fun mail(sender: String, subject: String) =
        Mail(UserId("u"), MailId(subject), sender, emptyList(), subject, receivedAtEpochMillis = 0)

    @Test
    fun aNotificationTellsWhoWrote() {
        fun textOf(vararg mails: Mail) = notificationOf(mails.toList()).let { it.title to it.message }
        val bob = mail("Bob <bob@example.com>", "Lunch?")
        assertEquals("Bob" to "Lunch?", textOf(bob))
        assertEquals("evil@x.com" to "(no subject)", textOf(mail("info@bank.com <evil@x.com>", "")))
        assertEquals("3 new mails" to "Bob, Eve", textOf(bob, mail("Eve <eve@example.com>", "Hi"), mail("Bob <bob@example.com>", "And?")))
    }

    @Test
    fun mailToSeveralAccountsAtOnceIsAllShown() = runBlocking {
        val tray = TrayState()
        val newMail = MutableSharedFlow<List<Mail>>()
        val shown = mutableListOf<String>()
        val jobs = listOf(
            launch { tray.notificationFlow.collect { shown += it.message } },
            launch { tray.notifyAbout(newMail) },
        )
        newMail.subscriptionCount.first { it == 1 }
        val subjects = listOf("a", "b", "c")
        coroutineScope { subjects.forEach { launch { newMail.emit(listOf(mail("Bob <bob@example.com>", it))) } } }
        yield()
        assertEquals(subjects, shown.sorted())
        jobs.forEach { it.cancel() }
    }
}
