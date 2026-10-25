package ca.weeklydeals.app.core

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LocalEraseOperationTest {
    @Test fun completionReportsSuccessfulCleanup() = runTest {
        val results = mutableListOf<Boolean>()
        assertTrue(runLocalErase({ true }, results::add))
        assertEquals(listOf(true), results)
    }

    @Test fun completionStillClosesTheAppAfterFailure() = runTest {
        val results = mutableListOf<Boolean>()
        try { runLocalErase({ error("disk failure") }, results::add); fail("Expected failure") }
        catch (_: IllegalStateException) { }
        assertEquals(listOf(false), results)
    }

    @Test fun leavingThePageCannotSuppressCompletionAfterEraseStarted() = runTest {
        val results = mutableListOf<Boolean>()
        val job = launch { runLocalErase({ awaitCancellation() }, results::add) }
        runCurrent()
        job.cancelAndJoin()
        assertEquals(listOf(false), results)
    }
}
