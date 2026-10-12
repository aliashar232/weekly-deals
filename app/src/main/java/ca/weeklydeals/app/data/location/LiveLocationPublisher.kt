package ca.weeklydeals.app.data.location

/**
 * Shares the survivor's location with their authorised viewers (backlog 3.4) through the
 * `updateLiveLocation` / `stopLiveLocation` Cloud Functions. The server, not the client, decides
 * who the viewers are: the survivor's accepted trusted-contact pairings, plus admins.
 */
interface LiveLocationPublisher {
    /** Returns false if the upload failed (e.g. offline); the reading stays in the local cache. */
    suspend fun publish(reading: LocationReading): Boolean

    /** Deletes `liveLocations/{uid}`, so nobody can read the last shared position. */
    suspend fun stopSharing(): Boolean
}

/**
 * Starts a distress alert (needed by the 35.6 demo; the full SOS flow belongs to its own
 * story). Idempotent per [clientAlertId], so retries never create a second alert.
 */
interface DistressAlertSender {
    suspend fun send(clientAlertId: String, reading: LocationReading?): Boolean
}
