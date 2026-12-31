package fi.sulku.sulkumail.data

import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.model.MailAddress
import fi.sulku.sulkumail.data.model.OutgoingMail
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.remote.gmail.mimeMessage
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MimeMessageTest {
    private val alice = User(UserId("GOOGLE:alice"), MailProvider.GOOGLE, "alice@example.com", "Alice")

    private fun message(
        to: List<MailAddress> = listOf(MailAddress("bob@example.com")),
        subject: String = "Hi",
        body: String = "",
        user: User = alice,
    ) = mimeMessage(user, OutgoingMail(to, emptyList(), emptyList(), subject, body))

    /** The headers as a mail program reads them: lines joined and encoded pieces decoded. */
    private fun headersOf(message: String): Map<String, String> =
        message.substringBefore("\r\n\r\n").replace("\r\n ", " ").lines().associate { line ->
            val decoded = line.replace("?= =?", "?==?").replace(Regex("""=\?UTF-8\?B\?(.*?)\?=""")) { Base64.decode(it.groupValues[1]).decodeToString() }
            decoded.substringBefore(": ") to decoded.substringAfter(": ")
        }

    @Test
    fun aPlainMailIsReadable() {
        val message = mimeMessage(
            alice,
            OutgoingMail(
                to = listOf(MailAddress("bob@example.com", "Bob \"B\" \\ Smith"), MailAddress("c@example.com")),
                cc = listOf(MailAddress("d@example.com")),
                bcc = listOf(MailAddress("e@example.com")),
                subject = "Lunch?",
                body = "One\nTwo\r\nThree",
            ),
        )
        assertEquals(
            listOf(
                "From: \"Alice\"", " <alice@example.com>",
                """To: "Bob \"B\" \\ Smith"""", " <bob@example.com>,", " c@example.com",
                "Cc: d@example.com", "Bcc: e@example.com", "Subject: Lunch?", "MIME-Version: 1.0",
                "Content-Type: text/plain; charset=UTF-8", "Content-Transfer-Encoding: base64", "",
                Base64.encode("One\r\nTwo\r\nThree".encodeToByteArray()), "",
            ),
            message.split("\r\n"),
        )
    }

    @Test
    fun otherCharactersAreEncodedInWholePieces() {
        val subject = "Hyvää päivää 😀 ".repeat(20).trim()
        val name = "Åäö ".repeat(30).trim()
        val message = message(listOf(MailAddress("bob@example.com", name)), subject, "😀 ".repeat(500))
        assertTrue(message.all { it.code < 128 })
        assertTrue(message.split("\r\n").all { it.length <= 76 })
        val headers = headersOf(message)
        assertEquals(subject, headers["Subject"])
        assertEquals("$name <bob@example.com>", headers["To"])
        Regex("""\?B\?(.*?)\?=""").findAll(message).forEach { val _ = Base64.decode(it.groupValues[1]).decodeToString(throwOnInvalidSequence = true) }
        assertEquals("😀 ".repeat(500), Base64.Mime.decode(message.substringAfter("\r\n\r\n")).decodeToString())
        // Would be read as an encoded piece.
        assertEquals("=?UTF-8?B?${Base64.encode("=?x".encodeToByteArray())}?=", message(subject = "=?x").substringAfter("Subject: ").substringBefore("\r\n"))
    }

    @Test
    fun noFieldCanAddAHeader() {
        val evil = "x\r\nBcc: evil@example.com\n\n\rBcc:\u2028evil\u0000"
        for (text in listOf(evil, evil + "ä")) {
            val headers = headersOf(message(listOf(MailAddress("bob@example.com", text)), text, text, alice.copy(name = text)))
            assertEquals(setOf("From", "To", "Subject", "MIME-Version", "Content-Type", "Content-Transfer-Encoding"), headers.keys)
        }
    }

    @Test
    fun manyRecipientsAndLongTextFitTheLines() {
        val many = List(500) { MailAddress("someone.with.a.long.address$it@example.com", "Someone $it") }
        val message = message(many, "word ".repeat(1000), "word ".repeat(1000))
        assertTrue(message.split("\r\n").all { it.length <= 998 })
        assertEquals(500, headersOf(message).getValue("To").split(", ").size)
    }
}
