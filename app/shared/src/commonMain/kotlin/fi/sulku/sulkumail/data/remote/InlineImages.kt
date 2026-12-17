package fi.sulku.sulkumail.data.remote

import fi.sulku.sulkumail.data.model.Attachment
import fi.sulku.sulkumail.data.model.MailContent
import io.ktor.http.decodeURLPart
import kotlin.io.encoding.Base64

/** An attached image that the mail's HTML shows with `<img src="cid:[contentId]">`. */
internal class InlineImage(val contentId: String, val attachment: Attachment, val data: ByteArray)

/** The Content-IDs [html] refers to, and how many times. */
internal fun inlineImageIds(html: String?): Map<String, Int> =
    html?.let { cidLinks.findAll(it).groupingBy(::contentIdOf).eachCount() }.orEmpty()

/**
 * Puts [images] inside the HTML as `data:` links, so they show offline and the mail view needs no
 * access to files or accounts. The ones used are no longer listed as attachments.
 *
 * Every use of an image is a copy of it, so a mail could repeat one until memory runs out. Images
 * that would take the total over [maxBytes] are left as attachments.
 */
internal fun MailContent.withInlineImages(images: List<InlineImage>, maxBytes: Long = 30_000_000): MailContent {
    if (html == null) return this
    val uses = inlineImageIds(html)
    var bytesLeft = maxBytes
    val shown = images.filter { image ->
        val bytes = image.data.size.toLong() * (uses[image.contentId] ?: return@filter false)
        (bytes <= bytesLeft).also { fits -> if (fits) bytesLeft -= bytes }
    }
    val links = shown.associate { it.contentId to "data:${it.attachment.mimeType};base64,${Base64.encode(it.data)}" }
    return copy(
        html = cidLinks.replace(html) { links[contentIdOf(it)] ?: it.value },
        attachments = attachments - shown.map { it.attachment }.toSet(),
    )
}

/**
 * Image types every platform's web view can show; others stay attachments, so they can be saved.
 * The sender chooses the type and it ends up in the HTML, so nothing else may get through.
 */
internal val Attachment.canShowInline: Boolean get() = mimeType.lowercase() in inlineTypes

private val inlineTypes = setOf("image/png", "image/jpeg", "image/jpg", "image/gif", "image/bmp")

private val cidLinks = Regex("""(?i)\bcid:([^"'\s<>)]+)""")

/** IDs may be percent-encoded in links, e.g. `image001%40example.com`. */
private fun contentIdOf(link: MatchResult): String {
    val id = link.groupValues[1]
    return runCatching { id.decodeURLPart() }.getOrDefault(id)
}
