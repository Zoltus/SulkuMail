package fi.sulku.sulkumail.components

import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals

/** Compose opens links on desktop through [URI], which throws on characters it doesn't allow. */
class StrictUrlTest {
    @Test
    fun linksBrowsersAcceptCanBeOpened() {
        val links = mapOf(
            "https://a.com/?a=b|c" to "https://a.com/?a=b%7Cc",
            "https://a.com/{x}/[1]?q=\"^`" to "https://a.com/%7Bx%7D/%5B1%5D?q=%22%5E%60",
            "https://a.com/100%/x%20y" to "https://a.com/100%25/x%20y",
            "https://a.com/#a#b" to "https://a.com/#a%23b",
            "mailto:a@b.com?subject=1|2" to "mailto:a@b.com?subject=1%7C2",
            "mailto:a@b.com?subject=1|2&body=https://a.com" to "mailto:a@b.com?subject=1%7C2&body=https://a.com",
        )
        for ((link, opened) in links) {
            assertEquals(opened, strictUrl(link))
            URI(strictUrl(link))
        }
    }

    @Test
    fun ordinaryLinksStayAsTheyAre() {
        for (link in listOf("https://a.com", "http://[::1]:8080/a?b=c&d=%C3%A4#e", "https://a.com?x=1", "mailto:a@b.com")) {
            assertEquals(link, strictUrl(link))
            URI(strictUrl(link))
        }
    }
}
