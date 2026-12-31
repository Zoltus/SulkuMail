package fi.sulku.sulkumail.data.remote.gmail

import fi.sulku.sulkumail.data.model.OutgoingMail
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.remote.MailApi
import fi.sulku.sulkumail.data.remote.allowSlowSending
import fi.sulku.sulkumail.data.remote.sendOnce
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlin.io.encoding.Base64

/** See [MailApi.send]. */
internal suspend fun HttpClient.sendWithGmail(accessToken: String, user: User, mail: OutgoingMail) =
    if (mail.files.isEmpty()) sendText(accessToken, user, mail) else upload(accessToken, user, mail)

private suspend fun HttpClient.sendText(accessToken: String, user: User, mail: OutgoingMail) = sendOnce {
    post(SEND) {
        bearerAuth(accessToken)
        contentType(ContentType.Application.Json)
        setBody(GmailRawMessage(Base64.UrlSafe.encode(mimeMessage(user, mail).encodeToByteArray())))
        allowSlowSending()
    }
}

/** Sends the mail as it is instead of inside JSON, which allows bigger ones: 35 MB. */
private suspend fun HttpClient.upload(accessToken: String, user: User, mail: OutgoingMail) = sendOnce {
    val message = MimeUpload(user, mail)
    try {
        post(UPLOAD) {
            bearerAuth(accessToken)
            parameter("uploadType", "media")
            setBody(message)
            allowSlowSending(message.contentLength)
        }
    } catch (e: Exception) {
        throw message.fileError ?: e
    }
}

private const val SEND = "https://gmail.googleapis.com/gmail/v1/users/me/messages/send"
private const val UPLOAD = "https://gmail.googleapis.com/upload/gmail/v1/users/me/messages/send"
