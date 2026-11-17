package ca.weeklydeals.app.data.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

/**
 * A raw position from the platform, before the repository stamps and stores it. [recordedAt] is
 * when the platform took it (epoch ms), set only for a cached fix from [LocationSource.lastKnownFix].
 */
data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double,
    val recordedAt: Long? = null,
)

/** Which location permission the user has granted. */
enum class LocationAccess {
    NONE,

    /** Only ACCESS_COARSE_LOCATION ("Approximate" in the system dialog). */
    APPROXIMATE,

    /** ACCESS_FINE_LOCATION ("Precise"). */
    PRECISE,
}

/** Reports the current [LocationAccess]; a seam so the repository is testable without Android. */
fun interface LocationPermissions {
    fun current(): LocationAccess
}

/** Reads the current position once. Implementations may assume permission was checked. */
interface LocationSource {
    /**
     * Returns a fresh fix, or null when location is off or no fix could be obtained.
     * [precise] selects high accuracy (fine permission) vs. a balanced, approximate fix.
     */
    suspend fun currentFix(precise: Boolean): LocationFix?

    /**
     * The platform's most recent cached fix with the time it was taken, without asking for a new
     * one, or null when there is none. Used only when a fresh fix cannot be had in time.
     */
    suspend fun lastKnownFix(): LocationFix? = null
}

/** [LocationPermissions] backed by `ContextCompat.checkSelfPermission`. */
class AndroidLocationPermissions(context: Context) : LocationPermissions {
    private val appContext = context.applicationContext

    override fun current(): LocationAccess = when {
        granted(Manifest.permission.ACCESS_FINE_LOCATION) -> LocationAccess.PRECISE
        granted(Manifest.permission.ACCESS_COARSE_LOCATION) -> LocationAccess.APPROXIMATE
        else -> LocationAccess.NONE
    }

    private fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED
}
