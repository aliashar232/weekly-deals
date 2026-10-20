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

    private val source = object : LocationSource {
        override suspend fun currentFix(precise: Boolean): LocationFix? {
            requested += precise
            return fix()
        }
    }

    private fun trigger(sos: SosQueue? = queue) =
        SecretAlertTrigger({ sos }, source, { access }, clock = { 9_000L }, newId = { "alert-1" })

    @Test
    fun `queues one alert with a fresh precise fix`() = runTest {
        assertTrue(trigger().trigger())

        assertEquals(listOf("alert-1" to LocationReading(53.5461, -113.4938, 12.0, 9_000L)), queue.queued)
        assertEquals(listOf(true), requested)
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
        var accept = true
        var failure: Exception? = null

        override suspend fun queue(clientAlertId: String, reading: LocationReading?): Boolean {
            failure?.let { throw it }
            if (accept) queued += clientAlertId to reading
            return accept
        }

        override suspend fun awaitOutcome(clientAlertId: String, timeoutMillis: Long) = SosOutcome.Queued

        override suspend fun takeRefused() = 0
    }
}
