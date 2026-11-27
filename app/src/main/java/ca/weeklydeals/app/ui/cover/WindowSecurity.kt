package ca.weeklydeals.app.ui.cover

import ca.weeklydeals.app.data.weather.CoverVariant

/** Whether the window should be hidden from screenshots and the Recents thumbnail. */
object WindowSecurity {
    /** Only the grocery cover is safe to show in Recents; the companion cover says "Your space". */
    fun shouldSecure(onCover: Boolean, variant: CoverVariant): Boolean =
        !onCover || variant == CoverVariant.COMPANION
}
