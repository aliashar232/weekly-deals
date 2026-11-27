package ca.weeklydeals.app.ui.resources

import ca.weeklydeals.app.data.local.entity.ResourceCategory
import ca.weeklydeals.app.data.local.entity.ResourceEntity
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResourceNeedFilterTest {
    private fun r(id: String, name: String, cat: ResourceCategory, open24h: Boolean = false, hours: String? = null) =
        ResourceEntity(id = id, name = name, category = cat, open24h = open24h, weeklyHours = hours)

    // Monday 2026-11-30 10:00 Edmonton = 17:00 UTC
    private val mondayMorning = Instant.parse("2026-11-30T17:00:00Z")

    @Test fun each_need_matches_its_category() {
        assertTrue(ResourceNeedFilter.matches(r("1", "Some Place", ResourceCategory.SHELTER), Need.SafePlaceTonight))
        assertTrue(ResourceNeedFilter.matches(r("2", "A line", ResourceCategory.HOTLINE), Need.TalkNow))
        assertTrue(ResourceNeedFilter.matches(r("3", "Crisis", ResourceCategory.CRISIS), Need.TalkNow))
        assertTrue(ResourceNeedFilter.matches(r("4", "Legal Aid", ResourceCategory.LEGAL), Need.Legal))
        assertTrue(ResourceNeedFilter.matches(r("5", "Security", ResourceCategory.CAMPUS), Need.Campus))
    }

    @Test fun money_matches_by_name_only() {
        assertTrue(ResourceNeedFilter.matches(r("1", "Alberta Supports", ResourceCategory.HOTLINE), Need.Money))
        assertFalse(ResourceNeedFilter.matches(r("2", "Counselling", ResourceCategory.COUNSELLING), Need.Money))
    }

    @Test fun a_shelter_is_not_a_legal_match() {
        assertFalse(ResourceNeedFilter.matches(r("1", "WIN House", ResourceCategory.SHELTER), Need.Legal))
    }

    @Test fun open_and_24_hour_come_first() {
        val closed = r("a", "Alpha", ResourceCategory.HOTLINE, hours = "1-5 20:00-21:00")
        val open = r("b", "Beta", ResourceCategory.HOTLINE, hours = "1-5 08:00-16:00")
        val always = r("c", "Zulu", ResourceCategory.HOTLINE, open24h = true)
        val unknown = r("d", "Delta", ResourceCategory.HOTLINE)
        val sorted = ResourceNeedFilter.sortOpenFirst(listOf(closed, open, unknown, always), mondayMorning)
        assertEquals(listOf("c", "b", "a", "d"), sorted.map { it.id })
    }
}
