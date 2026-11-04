package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import ca.weeklydeals.app.data.nearby.NearbyCategory

/**
 * The last Nearby services search (backlog 48.4), kept so the map still works on a weak
 * connection. Every search replaces all rows, so the phone never keeps a history of where the
 * survivor looked. Lives only in the SQLCipher database; nothing here is logged.
 */
@Entity(tableName = "nearby_places")
data class NearbyPlaceEntity(
    @PrimaryKey val id: String,
    val category: NearbyCategory,
    val name: String?,
    val address: String?,
    val phone: String?,
    val latitude: Double,
    val longitude: Double,
    /** Nearest first, as the search returned them. */
    val position: Int,
    /** When the search ran, in epoch milliseconds; the same for every row. */
    val fetchedAt: Long,
    /** Which source answered, e.g. "OpenStreetMap"; shown as attribution. */
    val source: String,
)
