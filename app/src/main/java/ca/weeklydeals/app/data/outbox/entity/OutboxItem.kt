package ca.weeklydeals.app.data.outbox.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One queued upload (design doc 3.3.4). Kept in its own database so a failed
 * sync can never corrupt or block the safety data in `deals.db`.
 *
 * @property clientId client-generated UUID; doubles as the idempotency key on the server.
 * @property payloadJson serialized request body; message bodies inside are already ciphertext.
 * @property attempts how many sends have failed so far.
 * @property nextAttemptAt UTC epoch millis before which the item is not retried.
 */
@Entity(tableName = "outbox_items", indices = [Index("nextAttemptAt")])
data class OutboxItem(
    @PrimaryKey val clientId: String,
    val kind: OutboxKind,
    val payloadJson: String,
    val attempts: Int = 0,
    val nextAttemptAt: Long,
    val status: OutboxStatus = OutboxStatus.PENDING,
)
