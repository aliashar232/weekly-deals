package ca.weeklydeals.app.data.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CasePriorityTest {

    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun user(uid: String, status: UserStatus = UserStatus.SAFE, lastSeenAt: Long? = null, activeAlertId: String? = null) =
        UserStatusEntry(uid, status, lastSeenAt, activeAlertId, null)

    private fun alert(id: String, uid: String, createdAt: Long, status: String = "resolved") =
        AlertEntry(id, uid, status, null, createdAt)

    @Test
    fun `an open alert or danger status is active, a resolved alert this week is recent, the rest are quiet`() {
        val users = listOf(
            user("quiet", lastSeenAt = now - day),
            user("recent"),
            user("danger", UserStatus.IN_DANGER, activeAlertId = "a1"),
            user("listed"),
            user("old"),
        )
        val active = listOf(alert("a2", "listed", now - 60_000, status = "active"))
        val recent = listOf(alert("r1", "recent", now - 2 * day), alert("r2", "old", now - 8 * day))

        val priorities = AdminData.priorities(users, active, recent, now)

        assertEquals(CaseTier.ACTIVE_ALERT, priorities.getValue("danger").tier)
        assertEquals(CaseTier.ACTIVE_ALERT, priorities.getValue("listed").tier)
        assertEquals(CaseTier.RECENT_ALERT, priorities.getValue("recent").tier)
        assertEquals(CaseTier.QUIET, priorities.getValue("quiet").tier)
        assertEquals(CaseTier.QUIET, priorities.getValue("old").tier)
    }

    @Test
    fun `the window edge is exactly seven days`() {
        val users = listOf(user("edge"), user("past"))
        val recent = listOf(
            alert("r1", "edge", now - AdminData.RECENT_WINDOW_MS),
            alert("r2", "past", now - AdminData.RECENT_WINDOW_MS - 1),
        )

        val priorities = AdminData.priorities(users, emptyList(), recent, now)

        assertEquals(CaseTier.RECENT_ALERT, priorities.getValue("edge").tier)
        assertEquals(CaseTier.QUIET, priorities.getValue("past").tier)
    }

    @Test
    fun `the last alert time is the newest one in the window`() {
        val users = listOf(user("u1"), user("u2", UserStatus.IN_DANGER))
        val recent = listOf(alert("r1", "u1", now - 3 * day), alert("r2", "u1", now - day))
        val active = listOf(alert("a1", "u2", now - 5_000, status = "active"), alert("a2", "u2", now - 9_000, status = "active"))

        val priorities = AdminData.priorities(users, active, recent, now)

        assertEquals(now - day, priorities.getValue("u1").lastAlertAt)
        assertEquals(now - 5_000, priorities.getValue("u2").lastAlertAt)
    }

    @Test
    fun `a quiet case has no alert time`() {
        val priorities = AdminData.priorities(listOf(user("u1", lastSeenAt = now)), emptyList(), emptyList(), now)

        assertNull(priorities.getValue("u1").lastAlertAt)
    }

    @Test
    fun `sorting puts tiers first, then the newest alert, then the most recently seen`() {
        val users = listOf(
            user("quietOld", lastSeenAt = now - 5 * day),
            user("quietNew", lastSeenAt = now - day),
            user("recentOld"),
            user("recentNew"),
            user("activeOld", UserStatus.IN_DANGER),
            user("activeNew", UserStatus.IN_DANGER),
            user("never"),
        )
        val active = listOf(
            alert("a1", "activeOld", now - 50_000, status = "active"),
            alert("a2", "activeNew", now - 10_000, status = "active"),
        )
        val recent = listOf(alert("r1", "recentOld", now - 4 * day), alert("r2", "recentNew", now - 2 * day))

        val sorted = AdminData.sortByPriority(users, AdminData.priorities(users, active, recent, now))

        assertEquals(
            listOf("activeNew", "activeOld", "recentNew", "recentOld", "quietNew", "quietOld", "never"),
            sorted.map { it.uid },
        )
    }

    @Test
    fun `counts open alerts, users in danger and users active this week`() {
        val users = listOf(
            user("danger", UserStatus.IN_DANGER, lastSeenAt = now - 10 * day, activeAlertId = "a1"),
            user("seen", lastSeenAt = now - day),
            user("recentNeverSeen"),
            user("idle", lastSeenAt = now - 30 * day),
        )
        val active = listOf(
            alert("a1", "danger", now - 1_000, status = "active"),
            alert("a2", "danger", now - 2_000, status = "active"),
        )
        val recent = listOf(alert("r1", "recentNeverSeen", now - 3 * day))
        val priorities = AdminData.priorities(users, active, recent, now)

        val counts = AdminData.counts(users, active, priorities, now)

        assertEquals(CaseCounts(openAlerts = 2, inDanger = 1, activeThisWeek = 3, totalUsers = 4), counts)
    }

    @Test
    fun `empty medical details count as none`() {
        assertEquals(true, AlertMedical().isEmpty)
        assertEquals(true, AlertMedical(allergies = "  ").isEmpty)
        assertEquals(false, AlertMedical(allergies = "Penicillin").isEmpty)
    }
}
