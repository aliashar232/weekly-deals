package ca.weeklydeals.app.data.location

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretAlertTriggerTest {

    private val queue = RecordingQueue()
    private var access = LocationAccess.PRECISE
    private val requested = mutableListOf<Boolean>()
    private var fix: suspend () -> LocationFix? = { LocationFix(53.5461, -113.4938, 12.0) }
    private var cached: suspend () -> LocationFix? = { null }
    private var cachedReads = 0

    private val source = object : LocationSource {
        override suspend fun currentFix(precise: Boolean): LocationFix? {
            requested += precise
            return fix()
        }

        override suspend fun lastKnownFix(): LocationFix? {
            cachedReads++
            return cached()
        }
    }

    private fun trigger(sos: SosQueue? = queue, clock: Long = 9_000L) =
        SecretAlertTrigger({ sos }, source, { access }, clock = { clock }, newId = { "alert-1" })

    @Test
    fun `queues one alert with a fresh precise fix`() = runTest {
        assertTrue(trigger().trigger())

        assertEquals(listOf("alert-1" to LocationReading(53.5461, -113.4938, 12.0, 9_000L)), queue.queued)
        assertEquals(listOf(true), requested)
        assertEquals(listOf(false), queue.lastKnown)
        assertEquals(0, cachedReads)
    }

    @Test
    fun `without a fresh fix in time it sends the last known fix with the time it was taken`() = runTest {
        fix = { awaitCancellation() }
        cached = { LocationFix(53.5, -113.5, 20.0, recordedAt = NOW - 10 * MINUTE) }

        assertTrue(trigger(clock = NOW).trigger())

        assertEquals(listOf("alert-1" to LocationReading(53.5, -113.5, 20.0, NOW - 10 * MINUTE)), queue.queued)
        assertEquals(listOf(true), queue.lastKnown)
    }

    @Test
    fun `a last known fix older than 30 minutes is not used`() = runTest {
        fix = { null }
        cached = { LocationFix(53.5, -113.5, 20.0, recordedAt = NOW - 30 * MINUTE - 1) }

        assertTrue(trigger(clock = NOW).trigger())

        assertEquals(listOf<LocationReading?>(null), queue.queued.map { it.second })
        assertEquals(listOf(false), queue.lastKnown)
    }

    @Test
    fun `exactly 30 minutes old is still used`() = runTest {
        fix = { null }
        cached = { LocationFix(53.5, -113.5, 20.0, recordedAt = NOW - 30 * MINUTE) }

        trigger(clock = NOW).trigger()

        assertEquals(NOW - 30 * MINUTE, queue.queued.single().second?.recordedAt)
    }

    @Test
    fun `a last known fix from the future is capped at now, or dropped when the clocks disagree a lot`() = runTest {
        fix = { null }
        cached = { LocationFix(53.5, -113.5, 20.0, recordedAt = NOW + MINUTE) }
        trigger(clock = NOW).trigger()

        cached = { LocationFix(53.5, -113.5, 20.0, recordedAt = NOW + 5 * MINUTE) }
        trigger(clock = NOW).trigger()

        assertEquals(listOf(NOW, null), queue.queued.map { it.second?.recordedAt })
        assertEquals(listOf(true, false), queue.lastKnown)
    }

    @Test
    fun `a cached fix without a time, a failing or a slow cache never stops the alert`() = runTest {
        fix = { null }
        cached = { LocationFix(53.5, -113.5, 20.0, recordedAt = null) }
        assertTrue(trigger(clock = NOW).trigger())

        cached = { throw SecurityException("permission revoked") }
        assertTrue(trigger(clock = NOW).trigger())

        cached = { awaitCancellation() }
        assertTrue(trigger(clock = NOW).trigger())

        assertEquals(listOf<LocationReading?>(null, null, null), queue.queued.map { it.second })
    }

    @Test
    fun `with approximate permission it asks for an approximate fix`() = runTest {
        access = LocationAccess.APPROXIMATE

        trigger().trigger()

        assertEquals(listOf(false), requested)
    }

    @Test
    fun `without permission it never asks for location and sends without one`() = runTest {
        access = LocationAccess.NONE

        assertTrue(trigger().trigger())

        assertTrue(requested.isEmpty())
        assertEquals(0, cachedReads)
        assertEquals(listOf("alert-1" to null), queue.queued)
    }

    @Test
    fun `a slow or failing fix never stops the alert`() = runTest {
        fix = { awaitCancellation() }
        assertTrue(trigger().trigger())

        fix = { throw SecurityException("permission revoked") }
        assertTrue(trigger().trigger())

        assertEquals(listOf<LocationReading?>(null, null), queue.queued.map { it.second })
    }

    @Test
    fun `signed out or without Firebase nothing is queued and nothing throws`() = runTest {
        queue.accept = false
        assertFalse(trigger().trigger())

        assertFalse(trigger(sos = null).trigger())

        queue.failure = IllegalStateException("outbox unavailable")
        assertFalse(trigger().trigger())
    }

    private class RecordingQueue : SosQueue {
        val queued = mutableListOf<Pair<String, LocationReading?>>()
        val lastKnown = mutableListOf<Boolean>()
        var accept = true
        var failure: Exception? = null

        override suspend fun queue(clientAlertId: String, reading: LocationReading?): Boolean =
            queue(clientAlertId, reading, lastKnown = false)

        override suspend fun queue(clientAlertId: String, reading: LocationReading?, lastKnown: Boolean): Boolean {
            failure?.let { throw it }
            if (accept) {
                queued += clientAlertId to reading
                this.lastKnown += lastKnown
            }
            return accept
        }

        override suspend fun awaitOutcome(clientAlertId: String, timeoutMillis: Long) = SosOutcome.Queued

        override suspend fun takeRefused() = 0
    }

    private companion object {
        const val MINUTE = 60_000L
        const val NOW = 1_800_000_000_000L
    }
}
