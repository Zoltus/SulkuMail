package fi.sulku.sulkumail.screens.mails

import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.UserId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MailSelectionTest {
    private fun mail(id: String, user: String = "a") = Mail(UserId(user), MailId(id), "", emptyList(), "", receivedAtEpochMillis = 0)
    private val listed = listOf("1", "2", "3", "4", "5").map { mail(it) }
    private val selection = MailSelection().apply { update(listed) }

    private fun selected() = selection.mails.joinToString("") { it.id.value }

    @Test
    fun aClickSelectsOnlyThatMailAndASecondOneOpens() {
        assertFalse(selection.click("a/1"))
        assertFalse(selection.click("a/2"))
        assertEquals("2", selected())
        assertTrue(selection.click("a/2"))
        assertFalse(selection.click("a/2")) // A third one doesn't open it again.
        selection.toggle("a/3")
        assertFalse(selection.click("a/3"))
    }

    @Test
    fun ctrlAddsAndRemoves() {
        selection.click("a/2")
        selection.toggle("a/5")
        selection.toggle("a/1")
        assertEquals("125", selected())
        selection.toggle("a/2")
        assertEquals("15", selected())
        selection.clear()
        assertEquals("", selected())
    }

    @Test
    fun shiftSelectsFromTheLastMailClickedWithoutIt() {
        selection.click("a/3")
        selection.selectTo("a/5")
        assertEquals("345", selected())
        selection.selectTo("a/1")
        assertEquals("123", selected())
        selection.toggle("a/5")
        selection.selectTo("a/4")
        assertEquals("45", selected())
    }

    @Test
    fun theSelectionFollowsTheMailAndNotItsPlace() {
        selection.click("a/2")
        selection.toggle("a/4")
        selection.update(listOf(mail("new"), mail("2", user = "b")) + listed)
        assertEquals("24", selected())
        assertEquals(setOf("a/2", "a/4"), selection.keys)

        selection.update(listed.filter { it.id.value != "4" })
        assertEquals("2", selected())
        selection.update(listed) // Isn't selected again when it comes back.
        assertEquals("2", selected())

        // The range has nowhere to start from.
        selection.click("a/2")
        selection.update(listed.drop(2))
        selection.selectTo("a/4")
        assertEquals("4", selected())
    }

    /** The row of the last click still has the focus, so Delete would otherwise trash a mail that was just deselected. */
    @Test
    fun onlyAnotherRowThatIsFocusedIsChosen() {
        selection.click("a/1")
        selection.toggle("a/2")
        selection.toggle("a/2")
        selection.chooseFocused("a/2")
        assertEquals("1", selected())
        selection.selectTo("a/4")
        selection.clear()
        selection.chooseFocused("a/4")
        assertEquals("", selected())
        selection.chooseFocused("a/3") // Reached with Tab.
        assertEquals("3", selected())
    }
}
