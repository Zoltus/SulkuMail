package fi.sulku.sulkumail.components

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

class LinkWarningTest {
    private fun warning(text: String, url: String = "https://evil.com/") = linkWarning("<p><a class=x href=\"$url\">$text</a>", url)

    @Test
    fun warnsWhenTheTextNamesAnotherSite() {
        for (text in listOf("bank.com", "https://bank.com/login?a=b", "<b>www.bank.com</b>", " BANK.com ", "bank&#8203;.com", "ba<i>nk.co.uk</i>")) {
            assertNotNull(warning(text), text)
        }
        assertEquals("The link's text says bank.com, but it opens evil.com.", warning("bank.com"))
        assertNotNull(warning("bank.com", "https://bank.com.evil.com/"))
        assertNotNull(warning("bank.com", "http://1.2.3.4/"))
        assertNotNull(warning("bank.co.uk", "https://evil.co.uk/"))
    }

    @Test
    fun ordinaryLinksArentSuspicious() {
        for (text in listOf("Read more", "evil.com", "www.evil.com/page", "https://shop.evil.com", "report.pdf", "me@bank.com", "<img src=x>", "")) {
            assertNull(warning(text), text)
        }
    }

    @Test
    fun findsTheClickedLinkHoweverItsWritten() {
        for (href in listOf("https://EVIL.com", "https:evil.com", "https://ev&#10;il.com/", "https://bank.com\\@evil.com", "https://evil.com/' data-x='", "https://evil.com' href='https://bank.com")) {
            assertNotNull(linkWarning("<a\nhref='$href'>bank.com</a>", "https://evil.com/"), href)
        }
        // Only the clicked link's own text counts when there are several to one site.
        val html = "<a href='https://mailer.com/1'>shop.com</a> <a href='https://mailer.com/2'>Read more</a>"
        assertNotNull(linkWarning(html, "https://mailer.com/1"))
        assertNull(linkWarning(html, "https://mailer.com/2"))
    }

    @Test
    fun warnsAboutLookalikeLetters() {
        assertContains(warning("Sign in", "https://xn--bnk-5cd.com/").orEmpty(), "special letters")
        assertContains(warning("Sign in", "https://b\u0430nk.com/").orEmpty(), "special letters")
    }

    /** Anyone can send mail, so none may freeze the app. */
    @Test
    fun hostileMailsDontTakeLong() {
        for (part in listOf("<a ", "<a href=", "<a href='", "<a href=\"https://evil.com/\">", "<a href=https://evil.com>a.a.a.", "href=")) {
            val time = measureTime { linkWarning(part.repeat(20_000), "https://evil.com/") }
            assertTrue(time < 3.seconds, "$part took $time")
        }
    }

    @Test
    fun removesOnlyTrackingFromLinks() {
        assertEquals("https://a.com/x", withoutTracking("https://a.com/x?utm_source=mail&UTM_Medium=b"))
        assertEquals("https://a.com/x?id=1&b#top?utm_id=2", withoutTracking("https://a.com/x?utm_id=3&id=1&fbclid=4&b#top?utm_id=2"))
        for (url in listOf("https://a.com", "https://a.com/?", "https://a.com/?q=utm_source", "https://a.com/#?utm_id=1")) {
            assertEquals(url, withoutTracking(url))
        }
    }
}
