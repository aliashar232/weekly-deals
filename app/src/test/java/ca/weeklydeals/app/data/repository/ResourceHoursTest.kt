package ca.weeklydeals.app.data.repository

import ca.weeklydeals.app.data.local.entity.ResourceCategory
import ca.weeklydeals.app.data.local.entity.ResourceEntity
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class ResourceHoursTest {
    private val service = ResourceEntity("test", "Test service", ResourceCategory.HOTLINE)

    @Test fun edmontonHoursAccountForWinterAndSummerOffsets() {
        val resource = service.copy(weeklyHours = "1-5 08:15-16:15")
        assertEquals(Availability.OPEN, ResourceHours.status(resource, Instant.parse("2026-01-05T15:15:00Z")))
        assertEquals(Availability.CLOSED, ResourceHours.status(resource, Instant.parse("2026-01-05T15:14:59Z")))
        assertEquals(Availability.OPEN, ResourceHours.status(resource, Instant.parse("2026-07-06T14:15:00Z")))
    }

    @Test fun overnightCarriesIntoFollowingDayIncludingSundayToMonday() {
        val resource = service.copy(weeklyHours = "7 22:00-02:00")
        assertEquals(Availability.OPEN, ResourceHours.status(resource, Instant.parse("2026-01-05T08:59:59Z")))
        assertEquals(Availability.CLOSED, ResourceHours.status(resource, Instant.parse("2026-01-05T09:00:00Z")))
    }

    @Test fun unavailableScheduleIsUnknownAndTwentyFourHoursIsOpen() {
        val now = Instant.parse("2026-01-05T09:00:00Z")
        assertEquals(Availability.UNKNOWN, ResourceHours.status(service, now))
        assertEquals(Availability.UNKNOWN, ResourceHours.status(service.copy(weeklyHours = "1 25:00-02:00"), now))
        assertEquals(Availability.OPEN, ResourceHours.status(service.copy(open24h = true), now))
    }
}
