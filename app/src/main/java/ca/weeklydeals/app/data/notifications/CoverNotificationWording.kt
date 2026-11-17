package ca.weeklydeals.app.data.notifications

import kotlin.random.Random

/**
 * What a push may say on the lock screen (design doc 3.3.6.a, #28, #61). Pushes are data-only and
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

    /**
     * The cover texts for each type. A single fixed phrase becomes a pattern someone watching the
     * phone could learn ("that one always means a message"), so what the survivor's phone shows
     * rotates through deal-style phrases (#61). The first entry is the design doc wording (3.3.6.a).
     *
     * The trusted person's alert texts stay fixed: they must recognise an SOS at a glance.
     */
    private val variants: Map<String, List<String>> = mapOf(
        NEW_MESSAGE to listOf(
            "New deal found!",
            "Browse this week's deals",
            "Fresh deals near you",
            "Prices dropped on items you like",
            "Your weekly flyer is ready",
        ),
        ALERT_ACKNOWLEDGED to listOf(
            "Your list was updated",
            "Your shopping list changed",
            "Prices refreshed on your list",
            "New prices on your saved items",
            "See what changed on your list",
        ),
        ALERT_RAISED to listOf("Price drop on your list"),
        ALERT_CANCELLED to listOf("That deal has ended"),
    )

    /** Every text [type] can show, or an empty list for a type this version does not know. */
    fun variantsFor(type: String?): List<String> = variants[type].orEmpty()

    /**
     * A cover text for [type], never [previous] when there is another choice, or null to show
     * nothing for a type this version does not know.
     */
    fun textFor(type: String?, previous: String? = null, random: Random = Random.Default): String? {
        val all = variantsFor(type)
        if (all.isEmpty()) return null
        return all.filter { it != previous }.ifEmpty { all }.random(random)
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
