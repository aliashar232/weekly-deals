package ca.weeklydeals.app.ui.dashboard

import ca.weeklydeals.app.data.local.entity.NoteType
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalTimelineTest {
    @Test fun groupsAtLocalMidnightAndOrdersTies() {
        val groups = timelineGroups(listOf(note("c", 86400000), note("b", 0), note("a", 0)),
            ZoneId.of("America/Edmonton"))
        assertEquals(listOf("1969-12-31", "1970-01-01"), groups.keys.map { it.toString() })
        assertEquals(listOf("a", "b", "c"), groups.values.flatten().map { it.id })
    }

    @Test fun `empty input gives no groups and the source list is not reordered`() {
        assertTrue(timelineGroups(emptyList(), ZoneId.of("UTC")).isEmpty())
        val entries = listOf(note("later", 2000), note("earlier", 1000))

        timelineGroups(entries, ZoneId.of("UTC"))

        assertEquals(listOf("later", "earlier"), entries.map { it.id })
    }

    @Test fun `times across a daylight saving gap stay on one local date`() {
        val beforeGap = Instant.parse("2024-03-10T08:30:00Z").toEpochMilli()
        val afterGap = Instant.parse("2024-03-10T09:30:00Z").toEpochMilli()

        val groups = timelineGroups(listOf(note("after", afterGap), note("before", beforeGap)),
            ZoneId.of("America/Edmonton"))

        assertEquals(listOf("2024-03-10"), groups.keys.map { it.toString() })
        assertEquals(listOf("before", "after"), groups.values.single().map { it.id })
    }

    @Test fun `date grouping follows the supplied zone rather than the device default`() {
        val instant = Instant.parse("2024-01-01T02:00:00Z").toEpochMilli()

        val utc = timelineGroups(listOf(note("entry", instant)), ZoneId.of("UTC"))
        val edmonton = timelineGroups(listOf(note("entry", instant)), ZoneId.of("America/Edmonton"))

        assertEquals(listOf("2024-01-01"), utc.keys.map { it.toString() })
        assertEquals(listOf("2023-12-31"), edmonton.keys.map { it.toString() })
    }

    private fun note(id: String, at: Long) = JournalEntryUiModel(id, NoteType.NOTE, id, "", at, at)
}
