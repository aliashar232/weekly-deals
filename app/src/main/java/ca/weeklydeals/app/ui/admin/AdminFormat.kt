package ca.weeklydeals.app.ui.admin

import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.admin.UserStatus
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.ui.text.UiText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure formatting models; resource text resolves only in the current screen locale. */
object AdminFormat {
    fun statusLabel(status: UserStatus): UiText = UiText.Resource(when (status) {
        UserStatus.SAFE -> R.string.admin_status_safe
        UserStatus.IN_DANGER -> R.string.admin_status_danger
        UserStatus.UNKNOWN -> R.string.admin_status_unknown
    })

    fun relative(epochMs: Long?, now: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): UiText {
        if (epochMs == null || epochMs <= 0L) return UiText.Resource(R.string.admin_time_never)
        val seconds = (now - epochMs) / 1000
        return when {
            seconds < 60 -> UiText.Resource(R.string.admin_time_now)
            seconds < 3_600 -> UiText.Resource(R.string.admin_time_minutes_ago, listOf(seconds / 60))
            seconds < 86_400 -> UiText.Resource(R.string.admin_time_hours_ago, listOf(seconds / 3_600))
            else -> UiText.Dynamic(absolute(epochMs, zone, locale))
        }
    }

    fun absolute(epochMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofPattern("MMM d, h:mm a", locale).format(Instant.ofEpochMilli(epochMs).atZone(zone))

    fun lastSeen(epochMs: Long?, now: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): UiText {
        if (epochMs == null || epochMs <= 0L) return UiText.Resource(R.string.admin_time_never)
        val relative = relative(epochMs, now, zone, locale)
        return if (relative is UiText.Dynamic) relative else UiText.Resource(R.string.admin_time_with_absolute, listOf(relative, absolute(epochMs, zone, locale)))
    }

    fun updated(epochMs: Long, now: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): UiText =
        if (epochMs <= 0L) UiText.Resource(R.string.admin_updated_unknown)
        else UiText.Resource(R.string.admin_updated, listOf(relative(epochMs, now, zone, locale), DateTimeFormatter.ofPattern("MMM d, h:mm:ss a", locale).format(Instant.ofEpochMilli(epochMs).atZone(zone))))

    fun coordinates(reading: LocationReading): UiText {
        val lat = String.format(Locale.US, "%.5f", reading.latitude)
        val lon = String.format(Locale.US, "%.5f", reading.longitude)
        return if (reading.accuracyMeters > 0) UiText.Resource(R.string.admin_coordinates_accuracy, listOf(lat, lon, reading.accuracyMeters.toInt()))
        else UiText.Resource(R.string.admin_coordinates, listOf(lat, lon))
    }
}
