package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A local conversation thread (design doc 3.3.3.c). Archived threads (#24) are read-only evidence. */
@Entity(tableName = "conversations", indices = [Index(value = ["kind", "archived"])])
data class ConversationEntity(
    @PrimaryKey val id: String,
    val kind: ConversationKind,
    val archived: Boolean = false,
    val remoteId: String? = null,
)
