package ca.weeklydeals.app.data.admin

import ca.weeklydeals.app.ui.admin.AdminFormat
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import ca.weeklydeals.app.data.location.LocationReading
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneOffset
import java.util.Locale

class AdminDataTest {

    @Test
    fun `join marks survivors without a status document as unknown and ignores others`() {
        val joined = AdminData.joinUserStatuses(
            listOf("a", "b"),
            mapOf(
                "a" to UserStatusEntry("a", UserStatus.IN_DANGER, 5, "x", "s"),
                "admin" to UserStatusEntry("admin", UserStatus.SAFE, 9, null, null),
            ),
        )

        assertEquals(
            listOf(
                UserStatusEntry("a", UserStatus.IN_DANGER, 5, "x", "s"),
                UserStatusEntry("b", UserStatus.UNKNOWN, null, null, null),
            ),
            joined,
        )
    }

    @Test
    fun `unknown wire values are unknown`() {
        assertEquals(UserStatus.UNKNOWN, UserStatus.fromWire("panic"))
        assertEquals(UserStatus.IN_DANGER, UserStatus.fromWire("in_danger"))
    }

    @Test
    fun `alerts sort newest first`() {
        val alerts = listOf(AlertEntry("old", "u", "active", null, 1), AlertEntry("new", "u", "active", null, 2))
        assertEquals(listOf("new", "old"), AdminData.sortAlerts(alerts).map { it.id })
    }

    @Test
    fun `short label uses the last four characters`() {
        assertEquals("User …a1b2", AdminData.shortUserLabel("xyz-a1b2"))
    }

    @Test
    fun `relative times`() {
        val now = 1_000_000_000_000L
        assertEquals(UiText.Resource(R.string.admin_time_never), AdminFormat.relative(null, now))
        assertEquals(UiText.Resource(R.string.admin_time_now), AdminFormat.relative(now - 10_000, now))
        assertEquals(UiText.Resource(R.string.admin_time_minutes_ago, listOf(5L)), AdminFormat.relative(now - 300_000, now))
        assertEquals(UiText.Resource(R.string.admin_time_hours_ago, listOf(2L)), AdminFormat.relative(now - 7_200_000, now))
        assertEquals(UiText.Dynamic("Sep 7, 1:46 AM"), AdminFormat.relative(now - 2 * 86_400_000L, now, ZoneOffset.UTC, Locale.US))
    }

    @Test
    fun `status labels and coordinates`() {
        assertEquals(UiText.Resource(R.string.admin_status_danger), AdminFormat.statusLabel(UserStatus.IN_DANGER))
        assertEquals(UiText.Resource(R.string.admin_status_safe), AdminFormat.statusLabel(UserStatus.SAFE))
        assertEquals(UiText.Resource(R.string.admin_status_unknown), AdminFormat.statusLabel(UserStatus.UNKNOWN))
        assertEquals(UiText.Resource(R.string.admin_coordinates_accuracy, listOf("51.04500", "-114.07000", 12)), AdminFormat.coordinates(LocationReading(51.045, -114.07, 12.4, 0)))
    }
}
