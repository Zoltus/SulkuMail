package fi.sulku.sulkumail.components

import fi.sulku.sulkumail.data.model.RemoteContent
import javafx.application.Platform
import java.awt.GraphicsEnvironment
import java.awt.GridLayout
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.swing.JFrame
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Closed mails must not stay in memory. Skipped where there's no screen. */
class MailWebPanelsTest {
    private fun MailWebPanel.open(text: String, onLink: (String) -> Unit = {}) {
        show(mailHtmlDocument("<a id='link' href='https://$text.com/'>$text</a>", RemoteContent.None), onLink)
        repeat(100) { // The first web view takes a while to start.
            if (script("document.body.innerText").trim() == text) return
            Thread.sleep(100)
        }
        error("$text didn't open")
    }

    private fun MailWebPanel.script(code: String): String = onJavaFx { engine.executeScript(code).toString() }

    private fun <T> onJavaFx(action: () -> T): T = CompletableFuture<T>().also { result ->
        Platform.runLater { runCatching(action).onSuccess(result::complete).onFailure(result::completeExceptionally) }
    }.get(20, TimeUnit.SECONDS)

    private fun MailWebPanel.clickLink() =
        script("document.getElementById('link').dispatchEvent(new MouseEvent('click', {bubbles: true, cancelable: true}))")

    /** Its own function, so no local variable keeps the views alive. */
    private fun openAndClose(count: Int): List<WeakReference<MailWebPanel>> {
        val panels = List(count) { MailWebPanels.take() }
        // JavaFX lets go of a view only when it's taken out of a window.
        val frame = JFrame()
        SwingUtilities.invokeAndWait {
            frame.layout = GridLayout()
            frame.focusableWindowState = false
            frame.setBounds(-3000, 0, 800, 400)
            panels.forEach(frame::add)
            frame.isVisible = true
        }
        panels.forEach { it.open("mail") }
        SwingUtilities.invokeAndWait {
            frame.contentPane.removeAll()
            panels.forEach(MailWebPanels::giveBack)
            frame.dispose()
        }
        onJavaFx {} // waits until they're emptied
        return panels.map { WeakReference(it) }
    }

    @Test
    fun closedMailsAreFreed() {
        if (GraphicsEnvironment.isHeadless()) return
        val panels = openAndClose(4)
        var alive = panels.size
        for (attempt in 1..20) {
            System.gc()
            Thread.sleep(100)
            alive = panels.count { it.get() != null }
            if (alive <= 1) break
        }
        assertTrue(alive <= 1, "$alive of ${panels.size} closed mail views are still in memory")
    }

    @Test
    fun aPreparedViewShowsTheNextMail() {
        if (GraphicsEnvironment.isHeadless()) return
        val other = MailWebPanels.take() // so there's none waiting
        MailWebPanels.prepare()
        val prepared = MailWebPanels.take()
        assertNotSame(other, prepared)
        val clicked: MutableList<String> = Collections.synchronizedList(mutableListOf())
        prepared.open("first") { clicked += it }
        prepared.clickLink()
        MailWebPanels.giveBack(prepared)
        assertEquals(listOf("https://first.com/"), clicked)
    }

    @Test
    fun aReusedViewKeepsNothingOfTheLastMail() {
        if (GraphicsEnvironment.isHeadless()) return
        val first: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val second: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val panel = MailWebPanels.take()
        panel.open("first") { first += it }
        panel.clickLink()
        MailWebPanels.giveBack(panel)
        assertFalse(onJavaFx { panel.view.isVisible })

        assertSame(panel, MailWebPanels.take())
        panel.open("second") { second += it }
        assertTrue(onJavaFx { panel.view.isVisible })
        panel.clickLink()
        MailWebPanels.giveBack(panel)
        assertEquals(listOf("https://first.com/"), first)
        assertEquals(listOf("https://second.com/"), second)
    }
}
