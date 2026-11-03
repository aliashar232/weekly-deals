package ca.weeklydeals.app.data.location

/** One of the survivor's own alerts that is still open (active or acknowledged). */
data class OpenAlert(val id: String, val createdAt: Long)

/**
 * The survivor's open alerts, and cancelling one as a false alarm (backlog 15.2). The server marks
 * it cancelled, puts the survivor back to safe on the admin dashboard and tells the recipients.
 */
interface AlertCanceller {
    /** Newest first. Throws when the alerts can't be read (offline, signed out). */
    suspend fun openAlerts(): List<OpenAlert>

    /** Returns false when the cancellation could not be confirmed by the server. Never throws. */
    suspend fun cancel(alertId: String): Boolean
}
