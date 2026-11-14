package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.location.LocationAudience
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

    private val audience = LocationAudience(trustedUids = setOf("trusted-b", "trusted-a"), admins = true)

    @Test
    fun `publish sends the coordinates, accuracy and the chosen audience, sorted`() = runTest {
        val invoker = RecordingInvoker()

        assertTrue(FirebaseLiveLocationDataSource(invoker).publish(reading, audience))

        val (name, data) = invoker.calls.single()
        assertEquals(CloudFunctions.UPDATE_LIVE_LOCATION, name)
        assertEquals(
            mapOf(
                "latitude" to 53.5461,
                "longitude" to -113.4938,
                "accuracyMeters" to 12.0,
                "trustedUids" to listOf("trusted-a", "trusted-b"),
                "admins" to true,
            ),
            data,
        )
    }

    @Test
    fun `setAudience sends only the audience to setLocationViewers`() = runTest {
        val invoker = RecordingInvoker()

        assertTrue(FirebaseLiveLocationDataSource(invoker).setAudience(LocationAudience(admins = false)))

        assertEquals(CloudFunctions.SET_LOCATION_VIEWERS to mapOf("trustedUids" to emptyList<String>(), "admins" to false), invoker.calls.single())
    }

    @Test
    fun `setAudience returns false when offline`() = runTest {
        assertFalse(FirebaseLiveLocationDataSource(RecordingInvoker(failure = IllegalStateException("offline"))).setAudience(audience))
    }

    @Test
    fun `publish returns false when offline instead of throwing`() = runTest {
        val invoker = RecordingInvoker(failure = IllegalStateException("offline"))

        assertFalse(FirebaseLiveLocationDataSource(invoker).publish(reading, audience))
    }

    @Test(expected = CancellationException::class)
    fun `cancellation is not swallowed`() = runTest {
        FirebaseLiveLocationDataSource(RecordingInvoker(failure = CancellationException())).publish(reading, audience)
    }

    @Test
    fun `stopSharing calls the stop function with no arguments`() = runTest {
        val invoker = RecordingInvoker()

        assertTrue(FirebaseLiveLocationDataSource(invoker).stopSharing())

        assertEquals(CloudFunctions.STOP_LIVE_LOCATION, invoker.calls.single().first)
        assertNull(invoker.calls.single().second)
    }
}
