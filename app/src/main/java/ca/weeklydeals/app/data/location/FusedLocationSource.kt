package ca.weeklydeals.app.data.location

import android.annotation.SuppressLint
import android.content.Context
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await

/**
 * Reads one fix from Google Play services' Fused Location Provider (backlog 3.2).
 * Cancelling the calling coroutine (e.g. the repository's timeout) cancels the request too.
 */
class FusedLocationSource(
    private val client: FusedLocationProviderClient,
) : LocationSource {

    constructor(context: Context) : this(LocationServices.getFusedLocationProviderClient(context.applicationContext))

    // FusedLocationRepository checks the permission right before calling this; a revoke in
    // between surfaces as a SecurityException, which the repository maps to PermissionMissing.
    @SuppressLint("MissingPermission")
    override suspend fun currentFix(precise: Boolean): LocationFix? {
        val priority = if (precise) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY
        val cancellation = CancellationTokenSource()
        val location = client.getCurrentLocation(priority, cancellation.token).await(cancellation) ?: return null
        return LocationFix(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy.toDouble() else 0.0,
        )
    }

    // Same permission contract as currentFix.
    @SuppressLint("MissingPermission")
    override suspend fun lastKnownFix(): LocationFix? {
        val location = client.lastLocation.await() ?: return null
        return LocationFix(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy.toDouble() else 0.0,
            recordedAt = location.time,
        )
    }
}
