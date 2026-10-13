package ca.weeklydeals.app.data.location

import android.content.Context
import ca.weeklydeals.app.data.local.DealsDatabase

/**
 * Builds the [LocationRepository] for an unlocked [database]. `AppContainer.unlock` calls this,
 * so the location client can change without touching the container.
 */
object LocationModule {
    fun create(context: Context, database: DealsDatabase): LocationRepository = FusedLocationRepository(
        source = FusedLocationSource(context),
        dao = database.lastLocationDao,
        permissions = AndroidLocationPermissions(context),
    )
}
