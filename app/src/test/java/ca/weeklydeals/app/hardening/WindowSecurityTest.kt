package ca.weeklydeals.app.hardening

import ca.weeklydeals.app.data.weather.CoverVariant
import ca.weeklydeals.app.ui.cover.WindowSecurity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowSecurityTest {
    @Test fun dealsCoverIsNotSecured() = assertFalse(WindowSecurity.shouldSecure(true, CoverVariant.DEALS))
    @Test fun companionCoverIsSecured() = assertTrue(WindowSecurity.shouldSecure(true, CoverVariant.COMPANION))
    @Test fun hiddenScreensAreAlwaysSecured() {
        CoverVariant.values().forEach { assertTrue(WindowSecurity.shouldSecure(false, it)) }
    }
}
