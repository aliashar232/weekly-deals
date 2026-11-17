package ca.weeklydeals.app.data.location

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Backlog 57.3: background sharing goes only to the chosen people and stops by itself when it must. */
@OptIn(ExperimentalCoroutinesApi::class)
class LocationSharingLoopTest {

    private val fix = LocationFix(53.5461, -113.4938, 12.0)
    private val source = FakeSource()
    private val publisher = RecordingPublisher()
    private var access = LocationAccess.PRECISE
    private var audience = LocationAudience(trustedUids = setOf("trusted-a"))

    private fun loop() = LocationSharingLoop(
        source = source,
        permissions = { access },
        publisher = publisher,
        audience = { audience },
        clock = { 1_000L },
        intervalMillis = 60_000L,
        fixTimeoutMillis = 30_000L,
    )

    @Test
    fun `shares one fix a minute with the chosen people`() = runTest {
        val job = async { loop().run() }
        runCurrent()
        assertEquals(1, publisher.published.size)

        advanceTimeBy(60_001L)
        runCurrent()

        assertEquals(2, publisher.published.size)
        assertEquals(LocationReading(53.5461, -113.4938, 12.0, 1_000L), publisher.published.first().first)
        assertTrue(publisher.published.all { it.second == LocationAudience(trustedUids = setOf("trusted-a")) })
        job.cancel()
    }

    @Test
    fun `each update uses the audience saved at that moment`() = runTest {
        val job = async { loop().run() }
        runCurrent()
        audience = LocationAudience(admins = true)

        advanceTimeBy(60_001L)
        runCurrent()

        assertEquals(LocationAudience(admins = true), publisher.published.last().second)
        job.cancel()
    }

    @Test
    fun `stops when nobody is chosen any more`() = runTest {
        val job = async { loop().run() }
        runCurrent()
        audience = LocationAudience()

        advanceTimeBy(60_001L)

        assertEquals(SharingStop.NobodyChosen, job.await())
        assertEquals(1, publisher.published.size)
    }

    @Test
    fun `stops when the permission is taken away`() = runTest {
        access = LocationAccess.NONE

        assertEquals(SharingStop.PermissionMissing, loop().run())
        assertTrue(publisher.published.isEmpty())
    }

    @Test
    fun `a revoke during the fix also stops`() = runTest {
        source.error = SecurityException("revoked")

        assertEquals(SharingStop.PermissionMissing, loop().run())
    }

    @Test
    fun `approximate permission asks for an approximate fix`() = runTest {
        access = LocationAccess.APPROXIMATE
        val job = async { loop().run() }
        runCurrent()

        assertEquals(listOf(false), source.preciseRequests)
        job.cancel()
    }

    @Test
    fun `a missing fix or a failed upload is skipped and tried again next time`() = runTest {
        source.next = null
        publisher.fail = true
        val job = async { loop().run() }
        runCurrent()
        assertTrue(publisher.published.isEmpty())

        source.next = fix
        advanceTimeBy(60_001L)
        runCurrent()

        assertEquals(1, publisher.attempts)
        publisher.fail = false
        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals(1, publisher.published.size)
        job.cancel()
    }

    @Test
    fun `a fix that never comes times out instead of blocking sharing`() = runTest {
        source.hang = true
        val job = async { loop().run() }
        advanceTimeBy(30_001L)
        runCurrent()
        assertTrue(publisher.published.isEmpty())

        source.hang = false
        advanceTimeBy(60_000L)
        runCurrent()

        assertEquals(1, publisher.published.size)
        job.cancel()
    }

    private inner class FakeSource : LocationSource {
        var next: LocationFix? = fix
        var error: Exception? = null
        var hang = false
        val preciseRequests = mutableListOf<Boolean>()

        override suspend fun currentFix(precise: Boolean): LocationFix? {
            preciseRequests += precise
            error?.let { throw it }
            if (hang) awaitCancellation()
            return next
        }
    }

    private class RecordingPublisher : LiveLocationPublisher {
        val published = mutableListOf<Pair<LocationReading, LocationAudience>>()
        var attempts = 0
        var fail = false

        override suspend fun publish(reading: LocationReading, audience: LocationAudience): Boolean {
            attempts++
            if (fail) throw IllegalStateException("offline")
            published += reading to audience
            return true
        }

        override suspend fun setAudience(audience: LocationAudience): Boolean = true

        override suspend fun stopSharing(): Boolean = true
    }
}
