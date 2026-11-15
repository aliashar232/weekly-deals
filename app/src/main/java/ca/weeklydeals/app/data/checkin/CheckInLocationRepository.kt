package ca.weeklydeals.app.data.checkin

import ca.weeklydeals.app.data.location.LocationRepository
import ca.weeklydeals.app.data.location.LocationResult
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Once a fix is saved, Quick Exit must not cancel copying it into an already-armed timer. */
class CheckInLocationRepository(
    private val delegate: LocationRepository,
    private val coordinator: CheckInCoordinator,
    private val sourceOwner: String?,
) : LocationRepository by delegate {
    override suspend fun refresh(): LocationResult {
        val result = delegate.refresh()
        if (result is LocationResult.Success) withContext(NonCancellable) {
            coordinator.recordLocation(result.reading, sourceOwner)
        }
        return result
    }
}
