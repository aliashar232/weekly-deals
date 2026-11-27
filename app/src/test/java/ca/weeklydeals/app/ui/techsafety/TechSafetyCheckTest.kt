package ca.weeklydeals.app.ui.techsafety

import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TechSafetyCheckTest {

    @Test
    fun `checklist has 8 to 10 unique steps and toggle updates checked set`() {
        val steps = TechSafetyChecklist.steps
        assertTrue("Expected 8-10 steps, got ${steps.size}", steps.size in 8..10)
        assertEquals(steps.size, steps.map { it.id }.distinct().size)

        val firstId = steps.first().id
        val checked = TechSafetyChecklist.toggleStep(emptySet(), firstId)
        assertEquals(setOf(firstId), checked)
        assertEquals(emptySet<String>(), TechSafetyChecklist.toggleStep(checked, firstId))
    }

    @Test
    fun `every settings target has a primary settings intent and ACTION_SETTINGS fallback`() {
        TechSafetySettingsTarget.entries.forEach { target ->
            val chain = TechSafetySettingsIntents.intentChain(target)
            assertTrue("Expected at least 2 intents for $target", chain.size >= 2)
            assertEquals(Settings.ACTION_SETTINGS, chain.last().action)
        }
        assertEquals(
            Settings.ACTION_ACCESSIBILITY_SETTINGS,
            TechSafetySettingsIntents.intentChain(TechSafetySettingsTarget.ACCESSIBILITY).first().action,
        )
        assertEquals(
            Settings.ACTION_SECURITY_SETTINGS,
            TechSafetySettingsIntents.intentChain(TechSafetySettingsTarget.SECURITY).first().action,
        )
        assertEquals(
            Settings.ACTION_LOCATION_SOURCE_SETTINGS,
            TechSafetySettingsIntents.intentChain(TechSafetySettingsTarget.LOCATION).first().action,
        )
        assertEquals(
            Settings.ACTION_APPLICATION_SETTINGS,
            TechSafetySettingsIntents.intentChain(TechSafetySettingsTarget.APPS).first().action,
        )
    }

    @Test
    fun `monitoring app detection merges duplicate packages, excludes self, and sorts by label`() {
        val accessibility = listOf(
            DetectedAppRaw("com.example.tracker", "Tracker App"),
            DetectedAppRaw("ca.weeklydeals.app", "Weekly Deals"),
            DetectedAppRaw("com.example.reader", "  "),
        )
        val admins = listOf(
            DetectedAppRaw("com.example.tracker", "Tracker App"),
            DetectedAppRaw("com.example.mdm", "Alpha Admin"),
            DetectedAppRaw("ca.weeklydeals.app", "Weekly Deals"),
        )

        val detected = MonitoringAppDetector.mapDetectedApps(
            accessibilityApps = accessibility,
            deviceAdminApps = admins,
            ownPackageName = "ca.weeklydeals.app",
        )

        assertEquals(3, detected.size)
        assertEquals("Alpha Admin", detected[0].displayLabel)
        assertEquals(setOf(MonitoringRight.DEVICE_ADMIN), detected[0].rights)

        assertEquals("com.example.reader", detected[1].displayLabel)
        assertEquals(setOf(MonitoringRight.ACCESSIBILITY), detected[1].rights)

        assertEquals("Tracker App", detected[2].displayLabel)
        assertEquals(setOf(MonitoringRight.ACCESSIBILITY, MonitoringRight.DEVICE_ADMIN), detected[2].rights)
    }

    @Test
    fun `tech safety store persists checked ticks and clears cleanly`() {
        val app = RuntimeEnvironment.getApplication()
        val store = TechSafetyStore(app)
        store.clear()
        assertEquals(emptySet<String>(), store.loadChecked())

        val expected = setOf("monitoring_apps", "location_sharing")
        store.saveChecked(expected)
        assertEquals(expected, TechSafetyStore(app).loadChecked())

        store.clear()
        assertEquals(emptySet<String>(), TechSafetyStore(app).loadChecked())
    }
}
