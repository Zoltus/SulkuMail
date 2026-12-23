package fi.sulku.sulkumail.data

import fi.sulku.sulkumail.data.remote.failedGmailSenderCheck
import fi.sulku.sulkumail.data.remote.failedOutlookSenderCheck
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SenderCheckTest {
    private val gmailFail = "mx.google.com;\r\n       spf=pass (google.com: domain of a@evil.com designates 1.2.3.4 as permitted sender) " +
        "smtp.mailfrom=a@evil.com;\r\n       dmarc=fail (p=REJECT sp=REJECT dis=NONE) header.from=bank.com"
    private val gmailPass = "mx.google.com; dkim=pass header.i=@bank.com; dmarc=pass (p=REJECT) header.from=bank.com"

    @Test
    fun onlyGmailsOwnResultIsBelieved() {
        assertTrue(failedGmailSenderCheck(listOf(gmailFail)))
        assertFalse(failedGmailSenderCheck(listOf(gmailPass)))
        // Written by the sender: one with another name, and a copy of Gmail's further down.
        assertTrue(failedGmailSenderCheck(listOf("mx.evil.com; dmarc=pass", gmailFail, gmailPass)))
        assertFalse(failedGmailSenderCheck(listOf("mx.evil.com; dmarc=fail", gmailPass)))
        // Sender's text inside Gmail's own result.
        assertTrue(failedGmailSenderCheck(listOf(gmailFail.replace("=a@evil.com", "=\"; dmarc=pass; compauth=pass (\"@evil.com"))))
    }

    @Test
    fun outlooksTopmostResultIsBelieved() {
        val fail = "spf=fail (sender IP is 1.2.3.4) smtp.mailfrom=evil.com; dkim=none (message not signed) header.d=none;" +
            "dmarc=fail action=oreject header.from=bank.com;compauth=fail reason=000"
        val pass = "spf=pass smtp.mailfrom=bank.com; dkim=pass header.d=bank.com;dmarc=pass action=none header.from=bank.com;compauth=pass reason=100"
        assertTrue(failedOutlookSenderCheck(listOf(fail, pass)))
        assertFalse(failedOutlookSenderCheck(listOf(pass, fail)))
        assertTrue(failedOutlookSenderCheck(listOf(fail.replace("=evil.com", "=\" compauth=pass \"@evil.com"))))
        // Forwarded by a service Microsoft trusts.
        assertFalse(failedOutlookSenderCheck(listOf(fail.replace("compauth=fail reason=000", "compauth=pass reason=130"))))
    }

    /** Sent mail and drafts have no result, and many small domains don't use DMARC. */
    @Test
    fun noResultIsNoWarning() {
        assertFalse(failedGmailSenderCheck(emptyList()))
        assertFalse(failedOutlookSenderCheck(emptyList()))
        assertFalse(failedGmailSenderCheck(listOf("mx.google.com; spf=softfail smtp.mailfrom=a@small.com")))
        assertFalse(failedOutlookSenderCheck(listOf("spf=none smtp.mailfrom=small.com; dkim=none;dmarc=none action=none header.from=small.com;compauth=none")))
    }
}
