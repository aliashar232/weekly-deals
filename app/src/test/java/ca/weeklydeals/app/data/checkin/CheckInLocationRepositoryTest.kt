package ca.weeklydeals.app.data.checkin

import ca.weeklydeals.app.data.location.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class CheckInLocationRepositoryTest {
    @Test fun `quick exit after a fix is saved still updates the armed timer`() = runTest {
        var plan: CheckInPlan? = null
        val storage = object : CheckInStorage { override fun read() = plan; override fun write(value: CheckInPlan?) { plan = value } }
        val scheduler = object : CheckInScheduler { override fun canSchedule() = true; override fun schedule(plan: CheckInPlan) = Unit; override fun cancel(id: String) = Unit }
        val reminder = object : CheckInReminder { override fun show() = true; override fun hide() = Unit }
        val coordinator = CheckInCoordinator(storage, scheduler, reminder, { "owner" }, { null }, { _, _, _ -> true }, { 1000L })
        coordinator.start(2, "private")
        val fix = LocationReading(53.5, -113.5, 20.0, 2000)
        val source = object : LocationRepository by UnavailableLocationRepository {
            override suspend fun refresh(): LocationResult {
                currentCoroutineContext().cancel() // The private page leaves immediately after saving.
                return LocationResult.Success(fix)
            }
        }
        launch { CheckInLocationRepository(source, coordinator, "owner").refresh() }.join()
        assertEquals(fix, coordinator.state.value!!.location)
    }
}
