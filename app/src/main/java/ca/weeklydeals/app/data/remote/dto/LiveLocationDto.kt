package ca.weeklydeals.app.data.remote.dto

import com.google.firebase.Timestamp

/**
 * `liveLocations/{survivorUid}` (design doc 3.3.3.d): the latest position and the viewers
 * the survivor chose. Written by the survivor only; deleted when sharing stops (3.3.3.e).
 * Properties are `var` with defaults so Firestore's `toObject` can build and fill it.
 */
data class LiveLocationDto(
    var latitude: Double = 0.0,
    var longitude: Double = 0.0,
    var accuracyMeters: Double = 0.0,
    /** Firebase uids allowed to read this location. */
    var viewers: List<String> = emptyList(),
    var updatedAt: Timestamp = Timestamp(0, 0),
)
