package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A record of a Privacy PIN unlock attempt (design doc 3.3.3.c). */
@Entity(tableName = "unlock_attempts", indices = [Index("at")])
data class UnlockAttemptEntity(
    @PrimaryKey val id: String,
    val at: Long,
    val success: Boolean,
)
