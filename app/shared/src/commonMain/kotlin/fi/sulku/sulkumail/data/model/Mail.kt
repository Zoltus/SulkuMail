package fi.sulku.sulkumail.data.model

import androidx.room.Index
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey

/**
 * Cached message metadata and content. IDs are unique within a mail account, but a mail can be in
 * two folders (one you send to yourself is in Gmail's inbox and sent mail), with a row for each.
 */
@Entity(
    tableName = "mails",
    primaryKeys = ["userId", "id", "folder"],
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
        Index(value = ["isRead", "userId", "id", "folder"]), // counts unread mail without reading all of it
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
    /** AI summary of [body], kept so it's made only once. */
    val summary: String? = null,
    /** The mail service found that the sender's address may be faked. Known once [body] is downloaded. */
    @ColumnInfo(defaultValue = "0") val senderCheckFailed: Boolean = false,
) {
    /** It may only look like it's from [sender], so what the user allows that sender doesn't apply. */
    val mayBeFake: Boolean get() = folder == Folder.SPAM || senderCheckFailed
}
