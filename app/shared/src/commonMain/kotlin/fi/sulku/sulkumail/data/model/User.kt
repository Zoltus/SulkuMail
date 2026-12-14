package fi.sulku.sulkumail.data.model

import androidx.room.ColumnInfo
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
    @ColumnInfo(defaultValue = "MONTH") val syncWindow: SyncWindow = SyncWindow.MONTH,
    @ColumnInfo(defaultValue = "0") val addedAtEpochMillis: Long = 0,
    // todo isDefault
)
