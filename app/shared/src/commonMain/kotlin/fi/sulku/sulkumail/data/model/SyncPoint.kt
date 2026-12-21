package fi.sulku.sulkumail.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey

/** How far a folder has been synced. Only changes after [cursor] need downloading. */
@Entity(
    tableName = "sync_points",
    primaryKeys = ["userId", "folder"],
    foreignKeys = [
        ForeignKey(
            entity = User::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SyncPoint(
    val userId: UserId,
    val folder: Folder,
    /** The history setting the folder was downloaded with. */
    val window: SyncWindow,
    /** The provider's own marker: a Gmail history ID or a Graph delta link. */
    val cursor: String,
    /** False while the folder's first download is unfinished: some mail is still missing. */
    @ColumnInfo(defaultValue = "1") val isComplete: Boolean = true,
)
