package ca.weeklydeals.app.data.nearby

import android.content.Context
import android.content.pm.PackageManager
import ca.weeklydeals.app.BuildConfig
import ca.weeklydeals.app.data.local.DealsDatabase
import java.security.MessageDigest

/**
 * Builds the [NearbyServices] for an unlocked [DealsDatabase]; `AppContainer.unlock` calls this.
 * Google Places is only used when `places.apiKey` is configured (BuildConfig.PLACES_API_KEY,
 * empty by default); OpenStreetMap's Overpass API is always there as the keyless fallback.
 */
object NearbyModule {
    fun create(context: Context, database: DealsDatabase, placesApiKey: String = BuildConfig.PLACES_API_KEY): NearbyServices {
        val transport = UrlConnectionTransport()
        return NearbyServicesRepository(
            sources = sources(placesApiKey, transport) { PlacesRequest.androidHeaders(context.packageName, signingCertSha1(context)) },
            dao = database.nearbyPlaceDao,
        )
    }

    /** Places first when a key is set, then Overpass. */
    fun sources(
        placesApiKey: String,
        transport: HttpTransport,
        androidHeaders: () -> Map<String, String> = { emptyMap() },
    ): List<NearbyPlacesSource> = listOfNotNull(
        placesApiKey.trim().takeIf { it.isNotEmpty() }?.let { PlacesNearbySource(it, transport, androidHeaders()) },
        OverpassNearbySource(transport),
    )

    private fun signingCertSha1(context: Context): ByteArray? = try {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            ?.let { MessageDigest.getInstance("SHA-1").digest(it) }
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }
}
