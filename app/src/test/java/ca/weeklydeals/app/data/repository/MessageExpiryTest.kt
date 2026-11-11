package ca.weeklydeals.app.data.repository

import android.database.SQLException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MessageExpiryTest {

    /** Expiry times of the stored messages; the flow reports the soonest, as the DAO query does. */
    private val stored = mutableListOf<Long>()
    private val next = MutableStateFlow<Long?>(null)
    private val sweeps = mutableListOf<Long>()
    private var failure: RuntimeException? = null

    private fun store(vararg expiresAt: Long) {
        stored += expiresAt.toList()
        next.value = stored.minOrNull()
    }

    private fun TestScope.expiry() = MessageExpiry(
        nextExpiry = next,
        deleteExpired = { now ->
            sweeps += now
            failure?.let { throw it }
            val gone = stored.filter { it <= now }
            stored -= gone.toSet()
            next.value = stored.minOrNull()
            gone.size
        },
        clock = { testScheduler.currentTime },
    )

    private fun TestScope.advance(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun `sweepNow deletes what expired while the app was locked`() = runTest {
        advance(5_000)
        store(1_000, 4_000, 9_000)

        assertEquals(2, expiry().sweepNow())

        assertEquals(listOf(9_000L), stored)
    }

    @Test
    fun `each message is deleted at its expiry, not before`() = runTest {
        store(10_000, 25_000)
        expiry().start(backgroundScope)

        advance(9_999)
        assertEquals(listOf(10_000L, 25_000L), stored)
        advance(1)
        assertEquals(listOf(25_000L), stored)
        advance(15_000)
        assertEquals(emptyList<Long>(), stored)
    }

    @Test
    fun `a message added while waiting that expires sooner is deleted first`() = runTest {
        store(60_000)
        expiry().start(backgroundScope)

        advance(1_000)
        store(5_000)
        advance(4_000)

        assertEquals(listOf(60_000L), stored)
    }

    @Test
    fun `with nothing to expire it never sweeps`() = runTest {
        expiry().start(backgroundScope)

        advance(24 * 60 * 60_000L)

        assertEquals(emptyList<Long>(), sweeps)
    }

    @Test
    fun `cancelling at lock stops all deletion`() = runTest {
        store(10_000)
        val job = expiry().start(backgroundScope)

        advance(5_000)
        job.cancel()
        advance(60_000)

        assertEquals(listOf(10_000L), stored)
        assertEquals(emptyList<Long>(), sweeps)
    }

    @Test
    fun `a database closed mid-sweep never crashes the app`() = runTest {
        failure = IllegalStateException("attempt to re-open an already-closed object")
        store(1_000)
        expiry().start(backgroundScope)

        advance(1_000)

        assertEquals(listOf(1_000L), sweeps)
    }

    /** Like Room's flow when lock() closes the database while it re-reads the next expiry. */
    private fun closedMidQuery(error: Exception) = flow<Long?> {
        emit(60_000L)
        throw error
    }

    @Test
    fun `a database closed while re-reading the next expiry ends the watcher without crashing`() = runTest {
        val closed = IllegalStateException("Cannot perform this operation because the connection pool has been closed.")
        // Started in the test's own scope: an uncaught error here would fail the test, as it crashed the app.
        val job = MessageExpiry(closedMidQuery(closed), { 0 }, clock = { testScheduler.currentTime }).start(this)

        job.join()

        assertTrue(job.isCompleted)
        assertFalse(job.isCancelled)
    }

    @Test
    fun `an SQLCipher error while re-reading the next expiry also ends the watcher quietly`() = runTest {
        val job = MessageExpiry(closedMidQuery(SQLException("closed")), { 0 }, clock = { testScheduler.currentTime })
            .start(this)

        job.join()

        assertFalse(job.isCancelled)
    }
}
