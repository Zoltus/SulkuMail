package fi.sulku.sulkumail.data

import fi.sulku.sulkumail.data.model.displayNameOf
import fi.sulku.sulkumail.data.model.emailOf
import fi.sulku.sulkumail.data.model.splitAddresses
import fi.sulku.sulkumail.data.remote.decodeHtmlEntities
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
    fun aSenderCantShowSomeoneElsesAddress() {
        val disguised = listOf(
            "Bank <evil@x.com> (<good@bank.com>)",
            "evil@x.com (good@bank.com <good@bank.com>)",
            "\"good@bank.com <good@bank.com>\" <evil@x.com>",
            "\"Bank \\\" <good@bank.com>\" <evil@x.com>",
            "good@bank.com <evil@x.com>",
        )
        disguised.forEach { assertEquals("evil@x.com", emailOf(it), it) }
        assertEquals("Bank", displayNameOf("Bank <evil@x.com> (<good@bank.com>)"))
        assertEquals("evil@x.com", displayNameOf("\"good@bank.com\" <evil@x.com>"))
        // Lone quotes and brackets, in the name and in a comment after the address.
        listOf(
            "\"unclosed <evil@x.com>",
            "good@bank.com \" <evil@x.com>",
            "good@bank.com> ( <evil@x.com>",
            "<good@bank.com>\" <evil@x.com> (\")",
            "\" <evil@x.com> (\"<good@bank.com>)",
            "good@bank.com <evil@x.com> (a (b) \\) <good@bank.com>) (c)",
        ).forEach { assertEquals("evil@x.com", emailOf(it), it) }
        assertEquals("<good@bank.com> x)", emailOf("<good@bank.com> x)"))
        assertEquals("evil@x.com", displayNameOf("good\uFF20bank.com <evil@x.com>"))
        assertEquals("Bank", displayNameOf("Bank\u202E <moc.knab@evil.com>"))
    }

    @Test
    fun decodesGmailSnippetEntities() {
        assertEquals("It's \"5 < 6\" & more", "It&#39;s &quot;5 &lt; 6&quot; &amp; more".decodeHtmlEntities())
        assertEquals("é 😀", "&#233; 😀".decodeHtmlEntities())
        assertEquals("&unknown; &#99999999;", "&unknown; &#99999999;".decodeHtmlEntities())
    }
}
