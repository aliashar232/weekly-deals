package ca.weeklydeals.app.ui.dashboard

import ca.weeklydeals.app.data.local.entity.NoteType
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId

class JournalTimelineTest {
    @Test fun groupsAtLocalMidnightAndOrdersTies() {
        fun note(id: String, at: Long) = JournalEntryUiModel(id, NoteType.NOTE, id, "", at, at)
        val groups = timelineGroups(listOf(note("b", 0), note("a", 0), note("c", 86400000)), ZoneId.of("America/Edmonton"))
        assertEquals(listOf("1969-12-31","1970-01-01"), groups.keys.map { it.toString() })
        assertEquals(listOf("a","b","c"), groups.values.flatten().map { it.id })
    }
}
