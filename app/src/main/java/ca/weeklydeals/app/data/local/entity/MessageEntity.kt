package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A message in a conversation (design doc 3.3.3.c). Deleted with its conversation. */
@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId"), Index("sentAt"), Index("expiresAt")],
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val outgoing: Boolean,
    val body: String,
    val sentAt: Long,
    val status: DeliveryStatus = DeliveryStatus.PENDING,
    /** A disappearing message (#18) is deleted from the phone at this time; null never expires. */
    val expiresAt: Long? = null,
)
