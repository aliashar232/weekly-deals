package ca.weeklydeals.app.data.notifications

/**
 * This device's push token and where the backend finds it (design doc 3.3.3.d, #7).
 * Implementations never log or report the token.
 */
interface PushTokenRepository {
    /** The current FCM token, creating one if needed. */
    suspend fun currentToken(): String

    /** Stores [token] under the signed-in account [uid] so its messages reach this device. */
    suspend fun save(uid: String, token: String)

    /**
     * Invalidates this device's token, so no account receives pushes here until a new one is
     * saved. Works while signed out; the backend deletes the stale document on its next send.
     */
    suspend fun forget()
}
