package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.location.LocationReading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseLiveLocationDataSourceTest {

    private class RecordingInvoker(private val failure: Exception? = null) : CallableInvoker {
        val calls = mutableListOf<Pair<String, Map<String, Any?>?>>()

        override suspend fun call(name: String, data: Map<String, Any?>?): Any? {
            calls += name to data
            failure?.let { throw it }
            return emptyMap<String, Any?>()
        }
    }

    private val reading = LocationReading(latitude = 53.5461, longitude = -113.4938, accuracyMeters = 12.0, recordedAt = 1_000L)

    @Test
    fun `publish sends only the coordinates and accuracy, never viewers`() = runTest {
        val invoker = RecordingInvoker()

        assertTrue(FirebaseLiveLocationDataSource(invoker).publish(reading))

        val (name, data) = invoker.calls.single()
        assertEquals(CloudFunctions.UPDATE_LIVE_LOCATION, name)
        assertEquals(mapOf("latitude" to 53.5461, "longitude" to -113.4938, "accuracyMeters" to 12.0), data)
    }

    @Test
    fun `publish returns false when offline instead of throwing`() = runTest {
        val invoker = RecordingInvoker(failure = IllegalStateException("offline"))

        assertFalse(FirebaseLiveLocationDataSource(invoker).publish(reading))
    }

    @Test(expected = CancellationException::class)
    fun `cancellation is not swallowed`() = runTest {
        FirebaseLiveLocationDataSource(RecordingInvoker(failure = CancellationException())).publish(reading)
    }

    @Test
    fun `stopSharing calls the stop function with no arguments`() = runTest {
        val invoker = RecordingInvoker()

        assertTrue(FirebaseLiveLocationDataSource(invoker).stopSharing())

        assertEquals(CloudFunctions.STOP_LIVE_LOCATION, invoker.calls.single().first)
        assertNull(invoker.calls.single().second)
    }

    @Test
    fun `distress alert carries the client id and the fix when there is one`() = runTest {
        val invoker = RecordingInvoker()
        val source = FirebaseLiveLocationDataSource(invoker)

        assertTrue(source.send("client-alert-0001", reading))
        assertTrue(source.send("client-alert-0002", null))

        assertEquals(CloudFunctions.SEND_DISTRESS_ALERT, invoker.calls[0].first)
        assertEquals(
            mapOf("clientAlertId" to "client-alert-0001", "latitude" to 53.5461, "longitude" to -113.4938, "accuracyMeters" to 12.0),
            invoker.calls[0].second,
        )
        assertEquals(mapOf("clientAlertId" to "client-alert-0002"), invoker.calls[1].second)
    }
}
