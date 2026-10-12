package ca.weeklydeals.app.data.notifications

import ca.weeklydeals.app.WeeklyDealsApplication
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives data-only pushes (#7 task 7.2, #28). Only the `type` field is read; the app then
 * shows cover wording, and real content is loaded from Firestore after unlock.
 */
class DealsMessagingService : FirebaseMessagingService() {

    private val container get() = (application as WeeklyDealsApplication).container

    override fun onCreate() {
        // A push can start the process; Firebase is set up in code, not by a provider.
        container.connectFirebase()
        super.onCreate()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        CoverNotifier(this).show(message.data[TYPE])
    }

    override fun onNewToken(token: String) {
        container.onNewPushToken(token)
    }

    private companion object {
        const val TYPE = "type"
    }
}
