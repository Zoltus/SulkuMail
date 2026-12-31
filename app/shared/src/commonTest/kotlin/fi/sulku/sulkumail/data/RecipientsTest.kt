package fi.sulku.sulkumail.data

import fi.sulku.sulkumail.data.model.MailAddress
import fi.sulku.sulkumail.data.model.parseRecipients
import kotlin.test.Test
import kotlin.test.assertEquals

class RecipientsTest {
    @Test
    fun readsNamesAndBareAddressesWithAnySeparator() {
        val recipients = parseRecipients(
            "a@example.com; Bob <bob@example.com>,\r\n\"Doe, \\\"J\\\"\" <j.doe+x@mail.example.co.uk>\n\n<c@example.com> ,; " +
                "A@example.com, d@example.com <d@example.com>, e@example.com (work)",
        )
        assertEquals(emptyList(), recipients.invalid)
        assertEquals(
            listOf(
                MailAddress("a@example.com"),
                MailAddress("bob@example.com", "Bob"),
                MailAddress("j.doe+x@mail.example.co.uk", "Doe, \"J\""),
                MailAddress("c@example.com"),
                MailAddress("d@example.com", "d@example.com"),
                MailAddress("e@example.com"),
            ),
            recipients.addresses,
        )
        assertEquals(emptyList(), parseRecipients(" ,\n").run { addresses + invalid })
    }

    @Test
    fun tellsWhatIsNotAnAddress() {
        for (text in listOf(
            "bob", "bob@example", "@example.com", "bob@", "bob@example.com carl@example.com", "Bob <bob@example.com> x",
            "bob@exämple.com", "<bob@example.com", "\"Bob <bob@example.com>", "bob@example..com",
            // Would be sent to the last one only.
            "bob@example.com <carl@example.com>", "Bob <bob@example.com> Carl <carl@example.com>",
            "\"Bob\" <bob@example.com> \"Carl\" <carl@example.com>",
            "x".repeat(100_000) + "@example.com", "a@b" + ".c".repeat(50_000),
        )) {
            val recipients = parseRecipients("ok@example.com; $text")
            assertEquals(listOf(text), recipients.invalid)
            assertEquals(listOf(MailAddress("ok@example.com")), recipients.addresses)
        }
    }
}
