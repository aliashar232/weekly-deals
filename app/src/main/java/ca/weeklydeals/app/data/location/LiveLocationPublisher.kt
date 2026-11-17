package ca.weeklydeals.app.data.location

/**
 * Shares the survivor's location with the people they chose (backlog 3.4, #57) through the
 * `updateLiveLocation` / `setLocationViewers` / `stopLiveLocation` Cloud Functions. The server
 * keeps only chosen people who are accepted trusted-contact pairings, plus the admins if chosen.
 */
interface LiveLocationPublisher {
    /**
     * Shares [reading] with [audience]. Returns false if the upload failed (e.g. offline); the
     * reading stays in the local cache. An empty audience deletes the shared position instead.
     */
    suspend fun publish(reading: LocationReading, audience: LocationAudience): Boolean

    /** Changes who can see the shared position straight away, without a new fix (57.2). */
    suspend fun setAudience(audience: LocationAudience): Boolean

    /** Deletes `liveLocations/{uid}`, so nobody can read the last shared position. */
    suspend fun stopSharing(): Boolean
}

/**
 * Queues a distress alert in the encrypted outbox (backlog 22.3, design doc 3.3.5). The outbox
 * worker sends it through `sendDistressAlert` as soon as there is a connection, even after Exit;
 * the server ignores a repeat of the same [clientAlertId], so retries never create a second alert.
 */
interface SosQueue {
    /**
     * Saves the alert and starts delivery. Queuing an id again sends it again straight away.
     * Returns false when it cannot be queued, for example while signed out.
     */
    suspend fun queue(clientAlertId: String, reading: LocationReading?): Boolean

    /**
     * As [queue], where [lastKnown] marks [reading] as the platform's cached fix rather than a fresh
     * one, so it is sent with the time it was taken and recipients see its age. Queues that cannot
     * carry that age send it as an ordinary location.
     */
    suspend fun queue(clientAlertId: String, reading: LocationReading?, lastKnown: Boolean): Boolean =
        queue(clientAlertId, reading)

    /** Waits up to [timeoutMillis] for the alert to be delivered or refused. */
    suspend fun awaitOutcome(clientAlertId: String, timeoutMillis: Long): SosOutcome

    /** How many alerts the server refused since the last call; they are then forgotten. */
    suspend fun takeRefused(): Int

    /**
     * True when [clientAlertId] was queued without a cell network, so a compact copy also went to
     * the SIMULATED satellite channel (47.2). Only the hidden app's own screen says so.
     */
    suspend fun viaSatellite(clientAlertId: String): Boolean = false
}

enum class SosOutcome {
    /** The server has the alert. */
    Delivered,

    /** Still in the outbox: offline, or the server has not answered yet. It keeps retrying. */
    Queued,

    /** The server refused it for good, for example an expired session. */
    Refused,
}
