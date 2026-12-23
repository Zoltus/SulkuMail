package fi.sulku.sulkumail.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import fi.sulku.sulkumail.auth.MailProvider

/** A local mail account. */
@Entity(tableName = "users")
data class User(
    @PrimaryKey val id: UserId,
    val provider: MailProvider,
    val email: String,
    val name: String,
    val photoUrl: String? = null,
    val syncWindow: SyncWindow = SyncWindow.MONTH,
    val addedAtEpochMillis: Long = 0,
    // todo isDefault
)
