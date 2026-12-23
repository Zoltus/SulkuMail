package fi.sulku.sulkumail.data.remote

/**
 * Whether Gmail found that the mail doesn't come from the domain in its From address (DMARC failed).
 * Gets the mail's `Authentication-Results` headers, topmost first. The sender can add those too, so
 * only the one Gmail's own server wrote is believed.
 */
internal fun failedGmailSenderCheck(results: List<String>): Boolean =
    results.firstOrNull { it.trim().split(';', ' ').first().equals("mx.google.com", ignoreCase = true) }
        ?.let { dmarcFailed in it } ?: false

/**
 * The same for Outlook, whose header has no server name but is added last, so it's the topmost. Its overall
 * verdict, `compauth`, can clear a mail that failed DMARC only because a trusted service forwarded it.
 */
internal fun failedOutlookSenderCheck(results: List<String>): Boolean {
    val result = results.firstOrNull() ?: return false
    // The last one: text from the sender can come before it.
    val overall = compauth.findAll(result).lastOrNull()?.groupValues?.get(1)
    return dmarcFailed in result && !overall.equals("pass", ignoreCase = true)
}

private val dmarcFailed = Regex("""(?i)(^|[;\s])dmarc\s*=\s*fail\b""")
private val compauth = Regex("""(?i)(?:^|[;\s])compauth\s*=\s*(\w+)""")
