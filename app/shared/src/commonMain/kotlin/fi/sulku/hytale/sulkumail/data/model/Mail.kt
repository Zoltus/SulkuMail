package fi.sulku.hytale.sulkumail.data.model

import androidx.room.Index
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey

/** Cached message metadata and content. IDs are unique within a mail account. */
@Entity(
    tableName = "mails",
    primaryKeys = ["userId", "id"],
    foreignKeys = [
        ForeignKey(
            entity = User::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["userId", "folder", "receivedAtEpochMillis"]),
        Index(value = ["userId", "threadId"]),
    ],
)
data class Mail(
    val userId: UserId,
    val id: MailId,
    val sender: String,
    val recipients: List<String>,
    val subject: String,
    /** Plain-text body, or null when it hasn't been downloaded yet. */
    val body: String? = null,
    val receivedAtEpochMillis: Long,
    val cc: List<String> = emptyList(),
    val bcc: List<String> = emptyList(),
    val labels: List<String> = emptyList(),
    val threadId: String? = null,
    val isRead: Boolean = false,
    val isStarred: Boolean = false,
    /** Short text from the provider (Gmail snippet, Graph bodyPreview) for the inbox list. */
    @ColumnInfo(defaultValue = "") val preview: String = "",
    @ColumnInfo(defaultValue = "INBOX") val folder: Folder = Folder.INBOX,
    /** HTML version of [body], when the message has one. Downloaded together with [body]. */
    val bodyHtml: String? = null,
    /** Lightweight attachment metadata, known once [body] is downloaded. */
    @ColumnInfo(defaultValue = "[]") val attachments: List<Attachment> = emptyList(),
) {
    fun withContent(content: MailContent?): Mail =
        if (content == null) this else copy(
            body = content.text,
            bodyHtml = content.html,
            attachments = content.attachments,
        )
}
