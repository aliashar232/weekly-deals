package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One turn of the on-device assistant chat (design doc 3.3.3.c). */
@Entity(tableName = "chat_turns", indices = [Index("at")])
data class ChatTurnEntity(
    @PrimaryKey val id: String,
    val fromUser: Boolean,
    val text: String,
    val at: Long,
)
