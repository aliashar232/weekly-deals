package ca.weeklydeals.app.data.satellite

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.telephony.TelephonyManager

/** One network the phone has right now, reduced to what choosing an SOS channel needs. */
data class NetworkLink(val cellular: Boolean, val internet: Boolean)

/**
 * The phone's connectivity when an SOS is queued (47.2).
 *
 * @property hasCellularRadio the device can use a cell network at all; a Wi-Fi-only tablet has
 *   no satellite radio either, so the satellite channel is never used there.
 * @property registeredToOperator the phone is registered with a carrier (it has cell service).
 * @property links every network Android currently reports.
 */
data class NetworkSnapshot(
    val hasCellularRadio: Boolean,
    val registeredToOperator: Boolean,
    val links: List<NetworkLink>,
) {
    /** Some network, cellular or not (Wi-Fi in the demo), can reach the internet. */
    val hasAnyInternet: Boolean get() = links.any { it.internet }

    /**
     * There is a cellular network with internet. Android may tear mobile data down while Wi-Fi
     * is up, so a phone that still has carrier service behind a working Wi-Fi counts as well.
     */
    val hasCellularData: Boolean
        get() = links.any { it.cellular && it.internet } || (registeredToOperator && hasAnyInternet)

    /** No cell network: the SOS also goes over the (simulated) satellite channel. */
    val needsSatellite: Boolean get() = hasCellularRadio && !hasCellularData
}

/** Reads the current [NetworkSnapshot]. Never shows anything and needs no runtime permission. */
fun interface NetworkCheck {
    fun current(): NetworkSnapshot
}

/**
 * [NetworkCheck] from [ConnectivityManager] and [TelephonyManager]. Uses only
 * ACCESS_NETWORK_STATE, a normal permission granted at install, so there is no prompt that could
 * give away the hidden app.
 */
class AndroidNetworkCheck(private val context: Context) : NetworkCheck {

    override fun current(): NetworkSnapshot {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val telephony = context.getSystemService(TelephonyManager::class.java)
        // getAllNetworks is deprecated for callbacks, but it is the only synchronous way to see a
        // cellular network next to an active Wi-Fi one; the answer is needed once, at queue time.
        @Suppress("DEPRECATION")
        val networks = connectivity?.allNetworks.orEmpty()
        val links = networks.mapNotNull { connectivity?.getNetworkCapabilities(it) }.map {
            NetworkLink(
                cellular = it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
                internet = it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            )
        }
        return NetworkSnapshot(
            hasCellularRadio = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY),
            // The registered network's MCC+MNC; empty without service, for example in airplane mode.
            registeredToOperator = !telephony?.networkOperator.isNullOrEmpty(),
            links = links,
        )
    }
}
