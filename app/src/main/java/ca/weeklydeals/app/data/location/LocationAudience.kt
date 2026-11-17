package ca.weeklydeals.app.data.location

import kotlinx.coroutines.flow.StateFlow

/**
 * Who the survivor shares their live location with (#57, design doc 2.7.3): specific paired
 * trusted contacts, the support staff (admins), or both. Nobody is chosen by default.
 */
data class LocationAudience(
    val trustedUids: Set<String> = emptySet(),
    val admins: Boolean = false,
) {
    val isEmpty: Boolean get() = trustedUids.isEmpty() && !admins
}

/** A paired trusted person the survivor can choose to share their location with. */
data class LocationViewer(val uid: String, val label: String)

/** The survivor's paired trusted people, for the sharing screen. */
fun interface LocationViewerSource {
    /** Throws when the list cannot be loaded, for example offline. */
    suspend fun viewers(): List<LocationViewer>
}

/**
 * Starts and stops background sharing (57.3) and keeps the chosen [LocationAudience]. The choice
 * is stored encrypted on the phone and can be read while the app is locked, so sharing keeps going
 * after Quick Exit.
 */
interface LocationSharingControl {
    /** True while the background sharing service runs. */
    val sharing: StateFlow<Boolean>

    suspend fun audience(): LocationAudience

    suspend fun saveAudience(audience: LocationAudience)

    /** Call only while the app is on screen: Android lets a location service start only then. */
    fun start()

    fun stop()
}
