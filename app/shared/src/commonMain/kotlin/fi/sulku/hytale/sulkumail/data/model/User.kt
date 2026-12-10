package fi.sulku.hytale.sulkumail.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A local mail account. Use a stable, provider-prefixed ID, such as `google:<subject>`. */
@Entity(tableName = "users")
data class User(
    @PrimaryKey val id: String,
    val provider: String,
    val email: String,
    val name: String,
    val displayName: String? = null,
    val photoUrl: String? = null,
)
