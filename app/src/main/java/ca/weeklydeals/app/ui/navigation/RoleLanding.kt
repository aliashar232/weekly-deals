package ca.weeklydeals.app.ui.navigation

import ca.weeklydeals.app.data.auth.Role

/** Where a signed-in account lands (design doc 3.2.4). */
enum class Landing { Cover, TrustedDashboard, SupportInbox }

/**
 * Trusted people and support staff skip the cover and the PIN gate and open their own screens;
 * survivors (and anyone whose role is unknown) stay on the cover app.
 */
fun landingFor(role: Role?): Landing = when (role) {
    Role.TRUSTED -> Landing.TrustedDashboard
    Role.ADMIN -> Landing.SupportInbox
    Role.SURVIVOR, null -> Landing.Cover
}
