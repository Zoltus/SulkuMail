package fi.sulku.sulkumail.data

import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.remote.decodeHtmlEntities
import fi.sulku.sulkumail.data.remote.decodeText
import fi.sulku.sulkumail.data.remote.gmail.GmailPart
import fi.sulku.sulkumail.data.remote.gmail.toContent
import fi.sulku.sulkumail.data.remote.htmlToText
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MailContentTest {
    @Test
    fun htmlToTextKeepsLinesAndDropsHiddenParts() {
        val html = """
            <html><head><title>T</title><style>p { color: red }</style></head>
            <body><!-- note --><p>Hello   <b>there</b>,</p>
            <div>line one<br>line two</div><ul><li>first</li><li>second</li></ul>
            <script>alert(1)</script><p>&copy; 2026 &amp; more</p></body></html>
        """
        assertEquals("Hello there,\nline one\nline two\n\n• first\n• second\n© 2026 & more", htmlToText(html))
    }

    @Test
    fun decodesHexAndNonBmpEntities() {
        assertEquals("’ 😀", "&#x2019; &#128512;".decodeHtmlEntities())
        assertEquals("&lt;", "&amp;lt;".decodeHtmlEntities())
    }

    @Test
    fun decodesLegacyCharsets() {
        val bytes = byteArrayOf(0x93.toByte(), 'h'.code.toByte(), 0xE9.toByte(), 0x94.toByte())
        assertEquals("“hé”", decodeText(bytes, "windows-1252"))
        assertEquals("\u0093hé\u0094", decodeText(bytes, "ISO-8859-1"))
        assertEquals("hé", decodeText("hé".encodeToByteArray(), null))
    }

    @Test
    fun gmailContentTakesTextHtmlAndFileAttachments() {
        val content = gmailPart(
            """
            {"mimeType": "multipart/mixed", "parts": [
              {"mimeType": "multipart/alternative", "parts": [
                {"mimeType": "text/plain", "headers": [{"name": "Content-Type", "value": "text/plain; charset=\"UTF-8\""}],
                 "body": {"data": "${base64("Hi ✓")}"}},
                {"mimeType": "text/html", "body": {"data": "${base64("<p>Hi ✓</p>")}"}}
              ]},
              {"mimeType": "image/png", "filename": "logo.png",
               "headers": [{"name": "Content-ID", "value": "<logo>"}, {"name": "Content-Disposition", "value": "inline"}],
               "body": {"attachmentId": "inline-1", "size": 10}},
              {"mimeType": "application/pdf", "filename": "bill.pdf", "body": {"attachmentId": "a-1", "size": 2048}}
            ]}
            """,
        ).toContent()
        assertEquals("Hi ✓", content.text)
        assertEquals("<p>Hi ✓</p>", content.html)
        assertEquals(listOf(Attachment("a-1", "bill.pdf", "application/pdf", 2048)), content.attachments)
    }

    @Test
    fun gmailHtmlOnlyMailGetsTextFromHtml() {
        val content = gmailPart("""{"mimeType": "text/html", "body": {"data": "${base64("<p>One</p><p>Two</p>")}"}}""").toContent()
        assertEquals("One\nTwo", content.text)
        assertEquals("<p>One</p><p>Two</p>", content.html)
    }

    @Test
    fun gmailPlainMailHasNoHtml() {
        val content = gmailPart("""{"mimeType": "text/plain", "body": {"data": "${base64("Just text")}"}}""").toContent()
        assertEquals("Just text", content.text)
        assertNull(content.html)
    }

    private fun gmailPart(json: String) = Json.decodeFromString<GmailPart>(json.trimIndent())

    // Gmail sends base64url; padding is optional.
    private fun base64(text: String) = Base64.UrlSafe.encode(text.encodeToByteArray()).trimEnd('=')

    @Test
    fun attachmentNamesAreSafeFileNames() {
        fun fileName(name: String) = Attachment("id", name, "", 0).fileName
        assertEquals("Lasku 3.12.pdf", fileName("Lasku 3.12.pdf"))
        assertEquals("_.._evil.exe", fileName("..\\..\\evil.exe"))
        assertEquals("report_fdp.exe", fileName("report\u202Efdp.exe"))
        assertEquals("attachment", fileName(" .. "))
    }
}
