package ca.weeklydeals.app.ui.dashboard

/**
 * What the pretend space opened by the duress PIN may show (story 92). Someone forcing the phone open
 * must not see safety features, so only everyday tiles remain: notes, documents and personal details.
 */
object DecoyDashboard {
    val NEUTRAL_DESTINATIONS: Set<String> = setOf("Notes", "Documents", "Profile")

    fun shows(destinationName: String, decoyMode: Boolean): Boolean =
        !decoyMode || destinationName in NEUTRAL_DESTINATIONS
}
