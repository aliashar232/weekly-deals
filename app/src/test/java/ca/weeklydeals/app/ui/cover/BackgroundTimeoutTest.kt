package ca.weeklydeals.app.ui.cover

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BackgroundTimeoutTest {
    private val limit = BackgroundTimeout.CHECKOUT_BACKGROUND_LIMIT_MS

    @Test
    fun `two minutes in the background closes checkout`() = runTest {
        var closed = 0
        val timeout = BackgroundTimeout(backgroundScope) { closed++ }

        timeout.onBackground()
        advanceTimeBy(limit - 1)
        runCurrent()
        assertEquals(0, closed)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, closed)
    }

    @Test
    fun `a quick switch, such as reading a sign-in code, keeps checkout open`() = runTest {
        var closed = 0
        val timeout = BackgroundTimeout(backgroundScope) { closed++ }

        timeout.onBackground()
        advanceTimeBy(limit / 2)
        timeout.onForeground()
        advanceTimeBy(limit * 5)
        runCurrent()

        assertEquals(0, closed)
    }

    @Test
    fun `each trip to the background starts a fresh two minutes`() = runTest {
        var closed = 0
        val timeout = BackgroundTimeout(backgroundScope) { closed++ }

        timeout.onBackground()
        advanceTimeBy(limit - 1_000)
        timeout.onForeground()
        timeout.onBackground()
        advanceTimeBy(limit - 1_000)
        runCurrent()
        assertEquals(0, closed)
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, closed)
    }
}
