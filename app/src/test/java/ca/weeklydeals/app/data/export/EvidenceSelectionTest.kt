package ca.weeklydeals.app.data.export

import ca.weeklydeals.app.data.local.entity.NoteType
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class EvidenceSelectionTest {
    private val utc = ZoneId.of("UTC")
    @Test fun `end date includes the whole day but not next midnight`() {
        val selection = EvidenceSelection.parse("2026-11-01", "2026-11-07", true, true, utc)!!
        assertEquals(Instant.parse("2026-11-01T00:00:00Z").toEpochMilli(), selection.start)
        assertEquals(Instant.parse("2026-11-08T00:00:00Z").toEpochMilli(), selection.end)
        assertEquals(setOf(NoteType.NOTE, NoteType.SECURITY_EVENT), selection.types)
    }
    @Test fun `same day and type filters are supported`() {
        assertEquals(setOf(NoteType.NOTE), EvidenceSelection.parse("2026-11-01", "2026-11-01", true, false, utc)!!.types)
        assertEquals(setOf(NoteType.SECURITY_EVENT), EvidenceSelection.parse("2026-11-01", "2026-11-01", false, true, utc)!!.types)
    }
    @Test fun `empty types reversed dates and invalid calendar dates are rejected`() {
        assertNull(EvidenceSelection.parse("2026-11-02", "2026-11-01", true, true, utc))
        assertNull(EvidenceSelection.parse("2026-11-01", "2026-11-02", false, false, utc))
        assertNull(EvidenceSelection.parse("2026-02-30", "2026-11-02", true, true, utc))
        assertNull(EvidenceSelection.parse("", "2026-11-02", true, true, utc))
    }
    @Test fun `date range uses local calendar midnight across daylight saving`() {
        // Past transitions only: Alberta stays on UTC-6 from Nov 2026 (tzdata 2026c), so future
        // dates change with the JDK's time zone data. 2025 is the same in every tzdata release.
        val zone = ZoneId.of("America/Edmonton")
        val spring = EvidenceSelection.parse("2025-03-09", "2025-03-09", true, true, zone)!!
        val fall = EvidenceSelection.parse("2025-11-02", "2025-11-02", true, true, zone)!!
        assertEquals(23 * 60 * 60_000L, spring.end - spring.start)
        assertEquals(25 * 60 * 60_000L, fall.end - fall.start)
    }
}
