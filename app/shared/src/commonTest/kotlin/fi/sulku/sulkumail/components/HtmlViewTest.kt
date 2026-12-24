package fi.sulku.sulkumail.components

import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.RemoteContent
import fi.sulku.sulkumail.data.model.RemoteContentRules
import fi.sulku.sulkumail.data.model.UserId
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
        val blocked = mailHtmlDocument("<p>Hi</p>", RemoteContent.None)
        assertTrue("default-src 'none'" in blocked)
        assertFalse("https:" in blocked)
        assertTrue("img-src data: https: http:" in mailHtmlDocument("<p>Hi</p>", RemoteContent.All))
    }

    @Test
    fun listsTheSitesContentComesFrom() {
        val html = """
            <img src="https://A.example.com/x.png"><img src='//b.example.com:8080?x'><td background=http://c.example.com>
            <style>@import "https://d.example.com/a.css"; p { background: url(https://e.example.com/a) }</style>
            <img src="https://bank.com@f.example.com/x"><a href="https://link.example.com">x</a>
            <img src="https://evil.com;script-src*/x"><img src="https://a.example.com/y.png">
        """
        assertEquals(
            setOf("a.example.com", "b.example.com:8080", "c.example.com", "d.example.com", "e.example.com", "f.example.com"),
            remoteSites(html),
        )
    }

    @Test
    fun policyAllowsOnlyTheChosenSites() {
        val page = mailHtmlDocument("<link rel=x>", RemoteContent.Sites(setOf("a.com", "b.com\"; script-src *")))
        assertTrue("img-src data: https://a.com http://a.com;" in page)
        assertTrue("<x-link" in page)
        assertFalse("script-src" in page)
    }

    @Test
    fun rulesDecideWhatAMailMayLoad() {
        val mail = Mail(UserId("u"), MailId("m"), "Shop <News@shop.com>", emptyList(), "", receivedAtEpochMillis = 0)
        val sites = setOf("a.com", "b.com")
        assertEquals(RemoteContent.None, RemoteContentRules().allowedFor(mail, sites))
        assertEquals(RemoteContent.Sites(setOf("a.com")), RemoteContentRules(sites = setOf("a.com", "c.com")).allowedFor(mail, sites))
        val trusted = RemoteContentRules().allowSender(mail)
        assertEquals(setOf("news@shop.com"), trusted.senders)
        assertEquals(RemoteContent.All, trusted.allowedFor(mail, sites))
        assertEquals(RemoteContent.None, trusted.allowedFor(mail.copy(folder = Folder.SPAM), sites))
        val failed = mail.copy(senderCheckFailed = true)
        assertEquals(RemoteContent.None, trusted.copy(sites = sites).allowedFor(failed, sites))
    }

    @Test
    fun pageLevelTagsDoNothing() {
        val html = "<meta http-equiv=refresh><BASE href=x><me<meta >ta ><link rel=dns-prefetch><metal>"
        assertTrue(
            "<x-meta http-equiv=refresh><x-BASE href=x><me<x-meta >ta ><x-link rel=dns-prefetch><metal>" in
                mailHtmlDocument(html, RemoteContent.None)
        )
        assertTrue("<link rel=dns-prefetch>" in mailHtmlDocument(html, RemoteContent.All)) // stylesheets
    }

    @Test
    fun darkColorsAreTurnedOff() {
        val html = "<style>@media (prefers-color-scheme: dark) {} :root { Color-Scheme: dark }</style>"
        assertTrue("(prefers-x-color-scheme: dark) {} :root { x-color-scheme: dark }" in mailHtmlDocument(html, RemoteContent.All))
    }

    @Test
    fun framesCantHideTags() {
        val html = "<iframe srcdoc=\"&lt;meta http-equiv=refresh&gt;\"></iframe><IFRAME/src=x>"
        for (remote in listOf(RemoteContent.None, RemoteContent.All)) {
            val page = mailHtmlDocument(html, remote)
            assertTrue("<x-iframe srcdoc=" in page)
            assertTrue("<x-IFRAME/src=x>" in page)
        }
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
