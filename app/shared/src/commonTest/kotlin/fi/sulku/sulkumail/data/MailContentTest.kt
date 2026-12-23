package fi.sulku.sulkumail.data

import fi.sulku.sulkumail.components.hasRemoteContent
import fi.sulku.sulkumail.components.remoteSites
import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.MailContent
import fi.sulku.sulkumail.data.model.emailOf
import fi.sulku.sulkumail.data.remote.InlineImage
import fi.sulku.sulkumail.data.remote.canShowInline
import fi.sulku.sulkumail.data.remote.decodeHtmlEntities
import fi.sulku.sulkumail.data.remote.decodeText
import fi.sulku.sulkumail.data.remote.gmail.GmailPart
import fi.sulku.sulkumail.data.remote.gmail.inlineImages
import fi.sulku.sulkumail.data.remote.gmail.toContent
import fi.sulku.sulkumail.data.remote.htmlToText
import fi.sulku.sulkumail.data.remote.inlineImageIds
import fi.sulku.sulkumail.data.remote.withInlineImages
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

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
    fun unclosedHiddenPartsAreKept() {
        assertEquals("a <!-- b", htmlToText("<head><style>x</style >a <!-- b"))
        assertEquals("Header", htmlToText("<header>Header</header>"))
    }

    /** Each of these took minutes with patterns that search the rest of the mail again at every step. */
    @Test
    fun hostileTextDoesntFreezeTheApp() {
        val length = 2_000_000
        val time = measureTime {
            for (part in listOf("<", "<!--", "<style>", "<li ", "<br ", "</p ", "&", "<link ", "src=", "cid:", "\"", "(", ")", "()", "\\)")) {
                val text = part.repeat(length / part.length)
                htmlToText(text)
                hasRemoteContent(text)
                remoteSites(text)
                inlineImageIds(text)
                emailOf(text)
            }
            hasRemoteContent("src=" + " ".repeat(length))
            hasRemoteContent("url(" + " ".repeat(length))
        }
        assertTrue(time < 20.seconds, "took $time")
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
        assertEquals("ä€", decodeText(byteArrayOf(0xE4.toByte(), 0xA4.toByte()), "ISO-8859-15"))
        assertEquals("Привет", decodeText(byteArrayOf(-16, -46, -55, -41, -59, -44), "koi8-r"))
        assertEquals("hé", decodeText("hé".encodeToByteArray(), "no such charset"))
    }

    @Test
    fun gmailContentTakesTextHtmlAndFileAttachments() {
        val payload = gmailPart(
            """
            {"mimeType": "multipart/mixed", "parts": [
              {"mimeType": "multipart/alternative", "parts": [
                {"mimeType": "text/plain", "headers": [{"name": "Content-Type", "value": "text/plain; charset=\"UTF-8\""}],
                 "body": {"data": "${base64("Hi ✓")}"}},
                {"mimeType": "text/html", "body": {"data": "${base64("<p>Hi ✓<img src=cid:logo></p>")}"}}
              ]},
              {"mimeType": "image/png", "filename": "logo.png",
               "headers": [{"name": "Content-ID", "value": "<logo>"}, {"name": "Content-Disposition", "value": "inline"}],
               "body": {"attachmentId": "inline-1", "size": 10}},
              {"mimeType": "application/pdf", "filename": "bill.pdf", "body": {"attachmentId": "a-1", "size": 2048}}
            ]}
            """,
        )
        val content = payload.toContent()
        assertEquals("Hi ✓", content.text)
        assertEquals("<p>Hi ✓<img src=cid:logo></p>", content.html)
        val logo = Attachment("inline-1", "logo.png", "image/png", 10)
        val bill = Attachment("a-1", "bill.pdf", "application/pdf", 2048)
        assertEquals(listOf(logo, bill), content.attachments)
        assertEquals(mapOf("logo" to logo), payload.inlineImages(content.html))
        assertEquals(emptyMap(), payload.inlineImages("<p>No images</p>"))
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
    fun inlineImagesMoveFromAttachmentsIntoTheHtml() {
        val shown = Attachment("1", "a.png", "image/png", 2)
        val unused = Attachment("2", "b.png", "image/png", 2)
        val content = MailContent("", """<img src="CID:a%40x"> cid:missing""", listOf(shown, unused))
            .withInlineImages(listOf(InlineImage("a@x", shown, byteArrayOf(1, 2)), InlineImage("b", unused, byteArrayOf(3))))
        assertEquals("""<img src="data:image/png;base64,AQI="> cid:missing""", content.html)
        assertEquals(listOf(unused), content.attachments)
    }

    @Test
    fun imagesRepeatedPastTheLimitStayAttachments() {
        val big = InlineImage("big", Attachment("1", "big.png", "image/png", 4), ByteArray(4))
        val small = InlineImage("small", Attachment("2", "small.png", "image/png", 1), byteArrayOf(0))
        val html = """<img src="cid:big"><img src="cid:big"><img src="cid:small">"""
        val content = MailContent("", html, listOf(big.attachment, small.attachment)).withInlineImages(listOf(big, small), maxBytes = 7)
        assertEquals("""<img src="cid:big"><img src="cid:big"><img src="data:image/png;base64,AA==">""", content.html)
        assertEquals(listOf(big.attachment), content.attachments)
    }

    @Test
    fun onlyKnownImageTypesAreShownInline() {
        fun type(mimeType: String) = Attachment("id", "", mimeType, 0).canShowInline
        assertEquals(listOf(true, false, false), listOf(type("image/PNG"), type("image/heic"), type("image/png\" onerror=\"x")))
    }

    @Test
    fun filesThatCanRunProgramsAreRisky() {
        fun isRisky(name: String) = Attachment("id", name, "", 0).isRisky
        listOf("invoice.pdf.exe", "photo.SCR", "report.docm", "sign in.html", "run.bat. ", "prices.xll", "notes.one", "office.rdp", "invoice.zip", "old.doc", "a.settingcontent-ms")
            .forEach { assertTrue(isRisky(it), it) }
        listOf("invoice.pdf", "photo.jpg", "report.docx", "exe", "notes").forEach { assertFalse(isRisky(it), it) }
    }

    @Test
    fun attachmentNamesAreSafeFileNames() {
        fun fileName(name: String) = Attachment("id", name, "", 0).fileName
        assertEquals("Lasku 3.12.pdf", fileName("Lasku 3.12.pdf"))
        assertEquals("_.._evil.exe", fileName("..\\..\\evil.exe"))
        assertEquals("report_fdp.exe", fileName("report\u202Efdp.exe"))
        assertEquals("attachment", fileName(" .. "))
        assertEquals("report.pdf .exe", fileName("report.pdf" + " \u00A0".repeat(50) + ".exe"))
        assertEquals("report.pdf .exe", fileName("report.pdf" + "\u3164\u2800".repeat(50) + ".exe"))
        val long = Attachment("id", "x".repeat(1000) + ".exe", "", 0)
        assertTrue(long.fileName.length < 200 && long.isRisky)
    }
}
