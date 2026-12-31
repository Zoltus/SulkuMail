package fi.sulku.sulkumail.data.remote.graph

import fi.sulku.sulkumail.data.model.MailAddress
import fi.sulku.sulkumail.data.model.OutgoingFile
import fi.sulku.sulkumail.data.model.OutgoingMail
import fi.sulku.sulkumail.data.remote.MailApi
import fi.sulku.sulkumail.data.remote.MailApiException
import fi.sulku.sulkumail.data.remote.allowSlowSending
import fi.sulku.sulkumail.data.remote.readPieces
import fi.sulku.sulkumail.data.remote.readWhole
import fi.sulku.sulkumail.data.remote.retryWhenBusy
import fi.sulku.sulkumail.data.remote.sendOnce
import fi.sulku.sulkumail.data.remote.withoutControls
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64

/** See [MailApi.send]. */
internal suspend fun HttpClient.sendWithGraph(accessToken: String, mail: OutgoingMail) {
    if (mail.files.sumOf { it.size } > MAX_INLINE) return sendDraft(accessToken, mail)
    val message = mail.toGraph(mail.files.map { it.toGraph() })
    sendOnce {
        post("$ME/sendMail") {
            bearerAuth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(GraphSendMail(message))
            allowSlowSending(mail.files.sumOf { it.size })
        }
    }
}

/** Big files don't fit in one request, so they're uploaded to a draft one by one. The draft goes if it isn't sent. */
private suspend fun HttpClient.sendDraft(accessToken: String, mail: OutgoingMail) {
    val draft: GraphDraft = post("$ME/messages") {
        bearerAuth(accessToken)
        contentType(ContentType.Application.Json)
        setBody(mail.toGraph(attachments = emptyList()))
        allowSlowSending()
    }.body()
    val url = "$ME/messages/${draft.id}"
    try {
        mail.files.forEach { if (it.size < MIN_UPLOAD) attach(accessToken, url, it) else upload(accessToken, url, it) }
        sendOnce {
            post("$url/send") {
                bearerAuth(accessToken)
                allowSlowSending()
            }
        }
    } catch (e: Exception) {
        // If it was sent after all, this would delete the sent mail.
        if ((e as? MailApiException)?.mayBeSent != true) withContext(NonCancellable) { deleteDraft(accessToken, url) }
        throw e
    }
}

private suspend fun HttpClient.deleteDraft(accessToken: String, url: String) = try {
    delete(url) { bearerAuth(accessToken) }
} catch (_: Exception) {
    null // It stays in the drafts, which is better than hiding why the mail wasn't sent.
}

private suspend fun HttpClient.attach(accessToken: String, draftUrl: String, file: OutgoingFile) {
    val attachment = file.toGraph()
    retryWhenBusy {
        post("$draftUrl/attachments") {
            bearerAuth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(attachment)
            allowSlowSending(file.size)
        }
    }
}

private suspend fun HttpClient.upload(accessToken: String, draftUrl: String, file: OutgoingFile) {
    val session: GraphUploadSession = retryWhenBusy {
        post("$draftUrl/attachments/createUploadSession") {
            bearerAuth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(GraphNewUpload(GraphUploadItem(attachmentType = "file", file.name, file.size, file.mimeType)))
        }
    }.body()
    var start = 0L
    file.readPieces(UPLOAD_PIECE) { piece ->
        retryWhenBusy {
            put(session.uploadUrl) { // The address itself gives access, so there's no token.
                header(HttpHeaders.ContentRange, "bytes $start-${start + piece.size - 1}/${file.size}")
                contentType(ContentType.Application.OctetStream)
                setBody(piece)
                allowSlowSending(piece.size.toLong())
            }
        }
        start += piece.size
    }
}

private suspend fun OutgoingFile.toGraph() =
    GraphNewAttachment(type = "#microsoft.graph.fileAttachment", name, mimeType, contentBytes = Base64.encode(readWhole()))

private fun OutgoingMail.toGraph(attachments: List<GraphNewAttachment>) = GraphNewMessage(
    subject = subject.withoutControls(),
    body = GraphBody(contentType = "text", content = body),
    toRecipients = to.map { it.toGraph() },
    ccRecipients = cc.map { it.toGraph() },
    bccRecipients = bcc.map { it.toGraph() },
    attachments = attachments,
)

private fun MailAddress.toGraph() =
    GraphRecipient(GraphEmailAddress(address = email, name = name.withoutControls().ifBlank { null }))

private const val ME = "https://graph.microsoft.com/v1.0/me"

/** Files up to this together go inside the mail: a request can be 4 MB, and they grow by a third in it. */
private const val MAX_INLINE = 2_500_000

/** Smaller files can't be uploaded in pieces, and bigger ones can't be attached in one request. */
private const val MIN_UPLOAD = 3 * 1024 * 1024

/** A multiple of 320 KiB and under 4 MB, as Microsoft asks. */
private const val UPLOAD_PIECE = 12 * 320 * 1024
