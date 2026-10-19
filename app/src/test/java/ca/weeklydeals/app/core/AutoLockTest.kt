package ca.weeklydeals.app.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutoLockTest {

    private var exits = 0

    private fun TestScope.lock() = AutoLock(backgroundScope)

    private fun TestScope.advance(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun `the timeout is 60 seconds`() {
        assertEquals(60_000L, AutoLock.TIMEOUT_MILLIS)
    }

    @Test
    fun `exits after 60 seconds with no input`() = runTest {
        val lock = lock()
        lock.start { exits++ }

        advance(59_999)
        assertEquals(0, exits)
        advance(1)
        assertEquals(1, exits)
    }

    @Test
    fun `a touch starts the 60 seconds again`() = runTest {
        val lock = lock()
        lock.start { exits++ }

        advance(50_000)
        lock.touch()
        advance(59_999)
        assertEquals(0, exits)
        advance(1)
        assertEquals(1, exits)
    }

    @Test
    fun `steady input keeps the app open`() = runTest {
        val lock = lock()
        lock.start { exits++ }

        repeat(10) {
            advance(30_000)
            lock.touch()
        }
        assertEquals(0, exits)
    }

    @Test
    fun `stop cancels the countdown`() = runTest {
        val lock = lock()
        lock.start { exits++ }

        advance(30_000)
        lock.stop()
        advance(120_000)
        assertEquals(0, exits)
    }

    @Test
    fun `a touch while not armed does nothing`() = runTest {
        val lock = lock()

        lock.touch()
        advance(120_000)
        assertEquals(0, exits)
    }

    @Test
    fun `exits only once until armed again`() = runTest {
        val lock = lock()
        lock.start { exits++ }

        advance(60_000)
        lock.touch()
        advance(120_000)
        assertEquals(1, exits)

        lock.start { exits++ }
        advance(60_000)
        assertEquals(2, exits)
    }

    @Test
    fun `arming again replaces the earlier exit`() = runTest {
        val lock = lock()
        var earlier = 0
        lock.start { earlier++ }
        lock.start { exits++ }

        advance(60_000)
        assertEquals(0, earlier)
        assertEquals(1, exits)
    }
}
