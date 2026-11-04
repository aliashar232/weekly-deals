package ca.weeklydeals.app.ui.nearby

import android.content.Intent
import android.net.Uri
import ca.weeklydeals.app.data.nearby.NearbyPlace
import ca.weeklydeals.app.ui.resources.ResourceLinks
import java.util.Locale

/** Call and Get directions for a nearby place (backlog 48.4). Leaving the app locks it, as usual. */
object NearbyLinks {
    /** Opens the dialer with the number; never places the call (no CALL_PHONE permission). */
    fun call(place: NearbyPlace): Intent? = ResourceLinks.dial(place.phone)

    /**
     * Intents to try in order: Google Maps turn-by-turn (`google.navigation:`), then a `geo:` URI
     * that any maps app can open. Only the destination is passed; the maps app finds the phone
     * itself, so the survivor's position never goes into the intent.
     */
    fun directions(place: NearbyPlace): List<Intent> {
        val point = String.format(Locale.US, "%.6f,%.6f", place.latitude, place.longitude)
        val navigation = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$point"))
            .setPackage(GOOGLE_MAPS_PACKAGE)
        val label = place.name?.replace(Regex("[()]"), " ")?.trim()?.takeIf { it.isNotEmpty() }
        val query = if (label != null) "$point($label)" else point
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$point?q=" + Uri.encode(query)))
        return listOf(navigation, geo)
    }

    const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"
}
