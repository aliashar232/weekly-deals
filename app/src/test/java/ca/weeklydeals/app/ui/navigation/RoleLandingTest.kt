package ca.weeklydeals.app.ui.navigation

import ca.weeklydeals.app.data.auth.Role
import org.junit.Assert.assertEquals
import org.junit.Test

class RoleLandingTest {
    @Test
    fun `a trusted person lands on the trusted dashboard`() {
        assertEquals(Landing.TrustedDashboard, landingFor(Role.TRUSTED))
    }

    @Test
    fun `support staff land on the support inbox`() {
        assertEquals(Landing.SupportInbox, landingFor(Role.ADMIN))
    }

    @Test
    fun `a survivor stays on the cover`() {
        assertEquals(Landing.Cover, landingFor(Role.SURVIVOR))
    }

    @Test
    fun `an unknown role stays on the cover`() {
        assertEquals(Landing.Cover, landingFor(null))
    }
}
