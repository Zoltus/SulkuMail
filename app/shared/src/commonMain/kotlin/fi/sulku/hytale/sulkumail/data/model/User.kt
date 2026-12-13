package fi.sulku.hytale.sulkumail.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import fi.sulku.hytale.sulkumail.auth.MailProvider

/** A local mail account. [id] is <PROVIDER>:<provider account ID>.*/
@Entity(tableName = "users")
data class User(
    @PrimaryKey val id: String,
    val provider: MailProvider,
    val email: String,
    val name: String,
    val photoUrl: String? = null,
    // todo isDefault
)
