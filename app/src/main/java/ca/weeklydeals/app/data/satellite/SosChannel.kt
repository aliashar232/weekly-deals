package ca.weeklydeals.app.data.satellite

import ca.weeklydeals.app.data.outbox.CloudOutboxSender
import ca.weeklydeals.app.data.outbox.SendResult
import ca.weeklydeals.app.data.remote.CallableInvoker
import ca.weeklydeals.app.data.remote.CloudFunctions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A second way to get an SOS out when there is no cell network (47.2). It carries only the
 * [CompactSos]; the full SOS still goes through `sendDistressAlert` as soon as it can, and both
 * share one clientAlertId, so the server keeps a single alert whichever arrives first.
 */
interface SosChannel {
    /** True for a stand-in that is not a real link. Everyone who sees its result is told so. */
    val simulated: Boolean

    suspend fun send(sos: CompactSos): SendResult
}

/**
 * The SIMULATED satellite channel (47.1 decision). No public Android API can send by satellite
 * (SatelliteManager only reports state, and Pixel Satellite SOS is Google's own flow to emergency
 * services), so this stands in for the satellite link: whenever any internet path exists, such as
 * Wi-Fi during the demo, it hands the compact SOS to the `relaySatelliteSos` callable, which plays
 * the satellite gateway. Without any path it returns [SendResult.Retry], so the outbox keeps it
 * queued. A real implementation would replace this class, not the callers.
 *
 * Errors are classified like the rest of the outbox ([CloudOutboxSender.classify]). Nothing about
 * the SOS is logged.
 */
class SimulatedSatelliteChannel(
    private val invoker: () -> CallableInvoker?,
    private val network: NetworkCheck,
    private val timeoutMillis: Long = CloudOutboxSender.TIMEOUT_MS,
) : SosChannel {

    override val simulated: Boolean = true

    override suspend fun send(sos: CompactSos): SendResult {
        // If the check itself fails, just try: an offline call fails and is retried anyway.
        val online = try {
            network.current().hasAnyInternet
        } catch (e: Exception) {
            true
        }
        if (!online) return SendResult.Retry
        val callable = invoker() ?: return SendResult.Retry
        return try {
            val sent = withTimeoutOrNull(timeoutMillis) {
                callable.call(CloudFunctions.RELAY_SATELLITE_SOS, sos.toCallableData())
                true
            }
            if (sent == null) SendResult.Retry else SendResult.Ok
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CloudOutboxSender.classify(e)
        }
    }
}
