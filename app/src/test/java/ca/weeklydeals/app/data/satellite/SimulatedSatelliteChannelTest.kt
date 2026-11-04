package ca.weeklydeals.app.data.satellite

import ca.weeklydeals.app.data.auth.functionsError
import ca.weeklydeals.app.data.outbox.SendResult
import ca.weeklydeals.app.data.remote.CallableInvoker
import ca.weeklydeals.app.data.remote.CloudFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import java.io.IOException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SimulatedSatelliteChannelTest {

    private val sos = CompactSos("client-alert-1", 53.54612, -113.49385, "SOS")
    private val calls = mutableListOf<Pair<String, Map<String, Any?>?>>()
    private var callError: Exception? = null
    private val invoker = CallableInvoker { name, data ->
        calls += name to data
        callError?.let { throw it }
        null
    }
    private var online = true
    private val network = NetworkCheck {
        NetworkSnapshot(true, false, if (online) listOf(NetworkLink(cellular = false, internet = true)) else emptyList())
    }
    private val channel = SimulatedSatelliteChannel({ invoker }, network)

    @Test
    fun `it is labelled as simulated`() {
        assertTrue(channel.simulated)
    }

    @Test
    fun `with any internet path it relays the compact SOS through relaySatelliteSos`() = runTest {
        assertEquals(SendResult.Ok, channel.send(sos))

        assertEquals(listOf(CloudFunctions.RELAY_SATELLITE_SOS to sos.toCallableData()), calls)
    }

    @Test
    fun `without any path it stays queued and calls nothing`() = runTest {
        online = false

        assertEquals(SendResult.Retry, channel.send(sos))
        assertTrue(calls.isEmpty())
    }

    @Test
    fun `without Firebase it stays queued`() = runTest {
        assertEquals(SendResult.Retry, SimulatedSatelliteChannel({ null }, network).send(sos))
    }

    @Test
    fun `transient failures retry and refusals the server will repeat are rejected`() = runTest {
        callError = IOException("offline")
        assertEquals(SendResult.Retry, channel.send(sos))
        callError = functionsError(FirebaseFunctionsException.Code.UNAVAILABLE)
        assertEquals(SendResult.Retry, channel.send(sos))
        callError = functionsError(FirebaseFunctionsException.Code.INVALID_ARGUMENT)
        assertEquals(SendResult.Rejected, channel.send(sos))
        callError = functionsError(FirebaseFunctionsException.Code.PERMISSION_DENIED)
        assertEquals(SendResult.Rejected, channel.send(sos))
    }

    @Test
    fun `a call that never answers times out as a retry`() = runTest {
        val hanging = SimulatedSatelliteChannel({ CallableInvoker { _, _ -> awaitCancellation() } }, network, timeoutMillis = 100L)

        assertEquals(SendResult.Retry, hanging.send(sos))
    }

    @Test
    fun `a failing network check still tries to send`() = runTest {
        val broken = SimulatedSatelliteChannel({ invoker }, { throw SecurityException("no access") })

        assertEquals(SendResult.Ok, broken.send(sos))
    }
}
