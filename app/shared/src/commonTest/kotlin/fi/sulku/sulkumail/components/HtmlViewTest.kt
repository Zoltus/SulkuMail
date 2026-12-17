package fi.sulku.sulkumail.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HtmlViewTest {
    @Test
    fun detectsContentLoadedFromTheInternet() {
        assertTrue(hasRemoteContent("""<img src="https://track.example.com/open.gif">"""))
        assertTrue(hasRemoteContent("""<td background='http://example.com/bg.png'>"""))
        assertTrue(hasRemoteContent("""<div style="background: url( //cdn.example.com/a.png )">"""))
        assertTrue(hasRemoteContent("""<link rel="stylesheet" href="https://example.com/a.css">"""))
    }

    @Test
    fun linksAndEmbeddedImagesAreNotRemoteContent() {
        assertFalse(hasRemoteContent("""<a href="https://example.com">Read more</a>"""))
        assertFalse(hasRemoteContent("""<img src="data:image/png;base64,AAAA"><img src="cid:logo">"""))
    }

    @Test
    fun policyBlocksScriptsAndRemoteContentUntilAllowed() {
        val blocked = mailHtmlDocument("<p>Hi</p>", allowRemoteContent = false)
        assertTrue("default-src 'none'" in blocked)
        assertFalse("https:" in blocked)
        assertTrue("img-src data: https: http:" in mailHtmlDocument("<p>Hi</p>", allowRemoteContent = true))
    }

    @Test
    fun pageLevelTagsDoNothing() {
        val html = "<meta http-equiv=refresh><BASE href=x><me<meta >ta ><link rel=dns-prefetch><metal>"
        assertTrue(
            "<x-meta http-equiv=refresh><x-BASE href=x><me<x-meta >ta ><x-link rel=dns-prefetch><metal>" in
                mailHtmlDocument(html, allowRemoteContent = false)
        )
        assertTrue("<link rel=dns-prefetch>" in mailHtmlDocument(html, allowRemoteContent = true)) // stylesheets
    }

    @Test
    fun plainTextIsntReadAsHtml() {
        assertTrue("a &lt;b&gt; &amp;amp;" in plainTextToHtml("a <b> &amp;"))
    }

    @Test
    fun linksShowTheSiteTheyReallyGoTo() {
        assertEquals("evil.com", linkHost("https://bank.com@evil.com/bank.com"))
        assertEquals("bank.com.evil.com", linkHost("https://bank.com.evil.com/?https://bank.com"))
        assertEquals("evil.com", linkHost("http://evil.com:8080#bank.com"))
    }

    @Test
    fun onlyWebAndMailLinksLeaveTheApp() {
        assertTrue(isExternalLink("https://example.com"))
        assertTrue(isExternalLink("MAILTO:someone@example.com"))
        assertFalse(isExternalLink("javascript:alert(1)"))
        assertFalse(isExternalLink("file:///etc/passwd"))
    }
}
