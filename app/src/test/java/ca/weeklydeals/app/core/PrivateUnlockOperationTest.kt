package ca.weeklydeals.app.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PrivateUnlockOperationTest {
    @Test fun currentRequestKeepsTheOpenedStore() = runTest {
        var locked = false
        assertTrue(runPrivateUnlock({ true }, {}, { locked = true }))
        assertFalse(locked)
    }

    @Test fun requestInvalidatedBeforeOpeningNeverTouchesTheStore() = runTest {
        var touched = false
        assertFalse(runPrivateUnlock({ false }, { touched = true }, { touched = true }))
        assertFalse(touched)
    }

    @Test fun backgroundingDuringOpeningClosesTheStoreEvenAfterReturningToForeground() = runTest {
        var generation = 0
        val request = generation
        var storeOpen = false
        var result: Boolean? = null
        val finishOpening = CompletableDeferred<Unit>()
        val job = launch {
            result = runPrivateUnlock(
                isCurrent = { request == generation },
                unlock = { finishOpening.await(); storeOpen = true },
                lock = { storeOpen = false },
            )
        }
        runCurrent()
        generation++ // Background invalidates this request, even if foreground resumes quickly.
        finishOpening.complete(Unit)
        job.join()
        assertEquals(false, result)
        assertFalse(storeOpen)
    }

    @Test fun cancellingTheCallerStillWaitsForOpeningBeforeClosingTheStore() = runTest {
        var storeOpen = false
        var closeCalls = 0
        val finishOpening = CompletableDeferred<Unit>()
        val job = launch {
            runPrivateUnlock(
                isCurrent = { true },
                unlock = { finishOpening.await(); storeOpen = true },
                lock = { storeOpen = false; closeCalls++ },
            )
        }
        runCurrent()
        job.cancel()
        runCurrent()
        assertEquals(0, closeCalls)
        finishOpening.complete(Unit)
        job.cancelAndJoin()
        assertEquals(1, closeCalls)
        assertFalse(storeOpen)
    }

    @Test fun failedOpeningStillClosesPartiallyOpenedStore() = runTest {
        var storeOpen = false
        try {
            runPrivateUnlock({ true }, { storeOpen = true; error("database failure") }, { storeOpen = false })
            fail("Expected opening failure")
        } catch (_: IllegalStateException) { }
        assertFalse(storeOpen)
    }
}
