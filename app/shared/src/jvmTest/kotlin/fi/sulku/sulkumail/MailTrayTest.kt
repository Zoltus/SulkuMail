package fi.sulku.sulkumail

import androidx.compose.ui.window.TrayState
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.navigation.OpenRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.awt.Container
import java.awt.event.MouseEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class MailTrayTest {
    private val newMail = MutableSharedFlow<List<Mail>>()
    private val shown = Channel<String>(Channel.UNLIMITED)
    private val read = mutableSetOf<String>()

    private fun mail(sender: String, subject: String) =
        Mail(UserId("u"), MailId(subject), sender, emptyList(), subject, receivedAtEpochMillis = 0)

    private suspend fun arrive(subject: String) = newMail.emit(listOf(mail("Bob <bob@example.com>", subject)))

    private suspend fun nextShown() = withTimeout(5.seconds) { shown.receive() }

    private fun notifying(every: Duration, test: suspend CoroutineScope.() -> Unit) = runBlocking {
        val tray = TrayState()
        val jobs = listOf(
            launch { tray.notificationFlow.collect { shown.send("${it.title}: ${it.message}") } },
            launch { tray.notifyAbout(newMail, every) { it.subject !in read } },
        )
        newMail.subscriptionCount.first { it == 1 }
        test()
        jobs.forEach { it.cancel() }
    }

    @Test
    fun aNotificationTellsWhoWrote() {
        fun textOf(vararg mails: Mail) = newMailText(mails.toList()).let { it.title to it.message }
        val bob = mail("Bob <bob@example.com>", "Lunch?")
        assertEquals("Bob" to "Lunch?", textOf(bob))
        assertEquals("evil@x.com" to "(no subject)", textOf(mail("info@bank.com <evil@x.com>", "")))
        assertEquals("3 new mails" to "Bob, Eve", textOf(bob, mail("Eve <eve@example.com>", "Hi"), mail("Bob <bob@example.com>", "And?")))
    }

    @Test
    fun mailToSeveralAccountsAtOnceIsAllToldAbout() = notifying(every = Duration.ZERO) {
        coroutineScope { listOf("a", "b", "c").forEach { launch { arrive(it) } } }
        // Whether they come as one or as several depends on timing, but none may be lost.
        var told = 0
        while (told < 3) told += nextShown().let { it.substringBefore(" new mails").toIntOrNull() ?: 1 }
        assertEquals(3, told)
    }

    @Test
    fun mailWithinTheChosenTimeIsToldAboutTogether() = notifying(every = 2.seconds) {
        arrive("first")
        assertEquals("Bob: first", nextShown())
        listOf("second", "third", "read on the phone").forEach { arrive(it) }
        read += "read on the phone"
        delay(1000.milliseconds)
        assertTrue(shown.tryReceive().isFailure)
        assertEquals("2 new mails: Bob", nextShown())
        delay(2500.milliseconds)
        assertTrue(shown.tryReceive().isFailure)
    }

    @Test
    fun aClickOnTheNotificationOpensItsMailButOneOnTheIconOnlyTheApp() {
        val bob = mail("Bob <bob@example.com>", "Lunch?")
        val clicks = TrayClicks()
        clicks.told(listOf(bob))
        assertEquals(OpenRequest(bob.userId, bob.id), clicks.clickedNotification())
        assertNull(clicks.clickedNotification())

        clicks.told(listOf(bob))
        clicks.mousePressed(MouseEvent(object : Container() {}, MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0, 2, false))
        assertNull(clicks.clickedNotification())
    }
}
