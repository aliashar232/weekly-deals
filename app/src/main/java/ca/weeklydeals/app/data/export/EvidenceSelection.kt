package ca.weeklydeals.app.data.export

import ca.weeklydeals.app.data.local.entity.NoteType
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** Dates are calendar days in the selected phone time zone, including the whole last day. */
data class EvidenceSelection(
    val firstDay: LocalDate,
    val lastDay: LocalDate,
    val types: Set<NoteType>,
    val zone: ZoneId = ZoneId.systemDefault(),
) {
    init { require(!lastDay.isBefore(firstDay) && types.isNotEmpty()) }
    val start: Long get() = firstDay.atStartOfDay(zone).toInstant().toEpochMilli()
    val end: Long get() = lastDay.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    companion object {
        fun parse(first: String, last: String, notes: Boolean, events: Boolean, zone: ZoneId = ZoneId.systemDefault()): EvidenceSelection? {
            return try {
                val types = buildSet {
                    if (notes) add(NoteType.NOTE)
                    if (events) add(NoteType.SECURITY_EVENT)
                }
                EvidenceSelection(LocalDate.parse(first, DateTimeFormatter.ISO_LOCAL_DATE), LocalDate.parse(last, DateTimeFormatter.ISO_LOCAL_DATE), types, zone)
            } catch (_: DateTimeParseException) { null }
              catch (_: IllegalArgumentException) { null }
        }
    }
}

class NoEvidenceEntries : Exception()
class EvidenceExportTooLarge : Exception()
