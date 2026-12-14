package fi.sulku.sulkumail.data

import fi.sulku.sulkumail.data.model.displayNameOf
import fi.sulku.sulkumail.data.model.emailOf
import fi.sulku.sulkumail.data.model.splitAddresses
import fi.sulku.sulkumail.data.remote.gmail.decodeHtmlEntities
import kotlin.test.Test
import kotlin.test.assertEquals

class MailParsingTest {
    @Test
    fun splitsAddressesOutsideQuotesAndBrackets() {
        assertEquals(
            listOf("\"Doe, John\" <john@example.com>", "jane@example.com", "<odd,name@example.com>"),
            splitAddresses("\"Doe, John\" <john@example.com>, jane@example.com,<odd,name@example.com>"),
        )
        assertEquals(emptyList(), splitAddresses(null))
        assertEquals(emptyList(), splitAddresses(" "))
    }

    @Test
    fun displayNameFallsBackToEmail() {
        assertEquals("Doe, John", displayNameOf("\"Doe, John\" <john@example.com>"))
        assertEquals("john@example.com", displayNameOf("<john@example.com>"))
        assertEquals("john@example.com", displayNameOf("john@example.com"))
        assertEquals("john@example.com", emailOf("John <john@example.com>"))
    }

    @Test
    fun decodesGmailSnippetEntities() {
        assertEquals("It's \"5 < 6\" & more", "It&#39;s &quot;5 &lt; 6&quot; &amp; more".decodeHtmlEntities())
        assertEquals("é 😀", "&#233; 😀".decodeHtmlEntities())
        assertEquals("&unknown; &#99999999;", "&unknown; &#99999999;".decodeHtmlEntities())
    }
}
