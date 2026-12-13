package fi.sulku.hytale.sulkumail.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import fi.sulku.hytale.sulkumail.auth.MailProvider

@Entity(
    tableName = "users",
    primaryKeys = ["id", "provider"],
)
data class User(
    @PrimaryKey val id: String,
    val provider: MailProvider,
    val email: String,
    val name: String,
    val displayName: String? = null,
    val photoUrl: String? = null,
    // todo isDefault
)
