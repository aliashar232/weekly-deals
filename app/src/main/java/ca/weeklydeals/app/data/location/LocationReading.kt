package ca.weeklydeals.app.data.location

/**
 * One position fix (backlog #3). Coordinates are survivor data: they live only in the
 * SQLCipher database and in `liveLocations/{uid}`, and must never be logged.
 */
data class LocationReading(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double,
    /** When the fix was taken, in epoch milliseconds. */
    val recordedAt: Long,
)
