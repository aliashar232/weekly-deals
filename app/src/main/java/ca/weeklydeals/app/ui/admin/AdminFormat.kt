package ca.weeklydeals.app.ui.admin

import ca.weeklydeals.app.data.admin.UserStatus
import ca.weeklydeals.app.data.location.LocationReading
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Text formatting for the admin screens; pure so it can be unit tested. */
object AdminFormat {
    private val DATE_TIME = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US)
    private val TIME_WITH_SECONDS = DateTimeFormatter.ofPattern("MMM d, h:mm:ss a", Locale.US)

    fun statusLabel(status: UserStatus): String = when (status) {
        UserStatus.SAFE -> "Safe"
        UserStatus.IN_DANGER -> "In danger"
        UserStatus.UNKNOWN -> "No status"
    }

    /** "Just now", "5 min ago", "3 h ago", or the date for anything older than a day. */
    fun relative(epochMs: Long?, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        if (epochMs == null || epochMs <= 0L) return "Never"
        val seconds = (now - epochMs) / 1000
        return when {
            seconds < 60 -> "Just now"
            seconds < 3_600 -> "${seconds / 60} min ago"
            seconds < 86_400 -> "${seconds / 3_600} h ago"
            else -> absolute(epochMs, zone)
        }
    }

    fun absolute(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        DATE_TIME.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    /** "5 min ago (Oct 12, 3:04 PM)", or "Never". */
    fun lastSeen(epochMs: Long?, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        if (epochMs == null || epochMs <= 0L) return "Never"
        val relative = relative(epochMs, now, zone)
        val absolute = absolute(epochMs, zone)
        return if (relative == absolute) absolute else "$relative ($absolute)"
    }

    /** With seconds, so successive updates in a demo are visibly different. */
    fun updated(epochMs: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        if (epochMs <= 0L) "Updated: time unknown"
        else "Updated ${relative(epochMs, now, zone)} · ${TIME_WITH_SECONDS.format(Instant.ofEpochMilli(epochMs).atZone(zone))}"

    fun coordinates(reading: LocationReading): String {
        val base = String.format(Locale.US, "%.5f, %.5f", reading.latitude, reading.longitude)
        return if (reading.accuracyMeters > 0) "$base (±${reading.accuracyMeters.toInt()} m)" else base
    }
}
