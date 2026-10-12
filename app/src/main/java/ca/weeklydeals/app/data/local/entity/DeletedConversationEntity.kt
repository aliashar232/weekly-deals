package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Opaque IDs only. Keeps locally deleted remote history from being recreated by sync. */
@Entity(tableName = "deleted_conversations")
data class DeletedConversationEntity(@PrimaryKey val id: String)
