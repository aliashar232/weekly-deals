package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The survivor's last known position (backlog 3.3). A single row ([SINGLE_ROW_ID]) that each
 * successful refresh overwrites, so the device never keeps a location history. It lives only in
 * the SQLCipher database; coordinates must never be logged.
 */
@Entity(tableName = "last_location")
data class LastLocationEntity(
    @PrimaryKey val id: Int = SINGLE_ROW_ID,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double,
    /** When the fix was taken, in epoch milliseconds. */
    val recordedAt: Long,
) {
    companion object {
        const val SINGLE_ROW_ID = 0
    }
}
