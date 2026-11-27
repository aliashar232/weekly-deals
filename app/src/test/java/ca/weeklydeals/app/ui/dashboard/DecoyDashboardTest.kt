package ca.weeklydeals.app.ui.dashboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Story 92: the duress pretend space never shows a safety tile. */
class DecoyDashboardTest {
    private val safety = listOf("SafetyPlan", "TechSafetyCheck", "NextChapter", "CheckIn", "Resources", "WalkingAlone",
        "CallMeOut", "CodeWord", "ShareLocation", "NearbyServices", "AlertReceipts", "FakeCall", "Support", "Wallet")

    @Test fun safetyTilesAreHiddenInTheDecoySpace() = safety.forEach { assertFalse(it, DecoyDashboard.shows(it, decoyMode = true)) }

    @Test fun everydayTilesStayInTheDecoySpace() =
        listOf("Notes", "Documents", "Profile").forEach { assertTrue(it, DecoyDashboard.shows(it, decoyMode = true)) }

    @Test fun theRealSpaceShowsEverything() = (safety + "Notes").forEach { assertTrue(it, DecoyDashboard.shows(it, decoyMode = false)) }
}
