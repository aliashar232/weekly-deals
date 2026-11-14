package ca.weeklydeals.app.data.notifications

/**
 * What a push may say on the lock screen (design doc 3.3.6.a, #28). Pushes are data-only and
 * carry just a [type]; this is the only place that turns one into visible text, and every
 * text belongs to the grocery-deals cover app. Every role sees the same wording.
 */
object CoverNotificationWording {
    /** A trusted person, support staff or admin sent a message. */
    const val NEW_MESSAGE = "new_message"

    /** A trusted person acknowledged an SOS. */
    const val ALERT_ACKNOWLEDGED = "alert_acknowledged"

    /** Sent to trusted contacts when a survivor they support raises an SOS (12.3). */
    const val ALERT_RAISED = "alert_raised"

    /** Sent to trusted contacts when the survivor cancels that SOS as a false alarm (15.2). */
    const val ALERT_CANCELLED = "alert_cancelled"

    /** The cover text for [type], or null to show nothing for a type this version does not know. */
    fun textFor(type: String?): String? = when (type) {
        NEW_MESSAGE -> "New deal found!"
        ALERT_ACKNOWLEDGED -> "Your list was updated"
        ALERT_RAISED -> "Price drop on your list"
        ALERT_CANCELLED -> "That deal has ended"
        else -> null
    }

    /** Shown, with a timer, while a detected sound counts down to an SOS (11.3). */
    const val SOUND_ALERT_COUNTDOWN = "Flash deal ending soon"

    /** The button that cancels that countdown. */
    const val SOUND_ALERT_CANCEL = "Not interested"

    /** The ongoing notice Android requires while sound detection listens in the background (11.4). */
    const val SOUND_LISTENING_TITLE = "Deal finder is on"
    const val SOUND_LISTENING_TEXT = "Listening for in-store flash deals"

    /** The ongoing notice Android requires while live location sharing runs (57.3, design doc 3.3.6.a). */
    const val LOCATION_SHARING_TITLE = "Checking nearby store prices"
}
