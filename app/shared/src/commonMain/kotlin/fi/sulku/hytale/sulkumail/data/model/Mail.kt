package fi.sulku.hytale.sulkumail.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/** Cached message metadata and content. IDs are unique within a mail account. */
@Entity(
    tableName = "mails",
    primaryKeys = ["userId", "id"],
    foreignKeys = [ForeignKey(
        entity = User::class,
        parentColumns = ["id"],
        childColumns = ["userId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["userId", "receivedAtEpochMillis"])],
)
data class Mail(
    val userId: String,
    val id: String,
    val sender: String,
    val recipients: List<String>,
    val subject: String,
    val body: String,
    val receivedAtEpochMillis: Long,
    val cc: List<String> = emptyList(),
    val bcc: List<String> = emptyList(),
    val labels: List<String> = emptyList(),
    val threadId: String? = null,
    val isRead: Boolean = false,
    val isStarred: Boolean = false,
)
