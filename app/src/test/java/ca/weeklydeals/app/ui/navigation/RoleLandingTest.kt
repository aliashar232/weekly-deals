package ca.weeklydeals.app.ui.navigation

import ca.weeklydeals.app.data.auth.Role
import org.junit.Assert.assertEquals
import org.junit.Test

class RoleLandingTest {
    @Test
    fun `a trusted person lands on the trusted dashboard`() {
        assertEquals(Landing.TrustedDashboard, landingFor(Role.TRUSTED))
    }

    // The admin dashboard enforces the admin second factor and links to the support inbox
    // (backlog 35.1, 35.5, #34), so support staff land there rather than on the inbox itself.
    @Test
    fun `support staff land on the admin dashboard`() {
        assertEquals(Landing.AdminDashboard, landingFor(Role.ADMIN))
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
