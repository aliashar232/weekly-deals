package ca.weeklydeals.app.data.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseCloudDataEraserTest {

    private class RecordingInvoker(private val failure: Exception? = null) : CallableInvoker {
        val calls = mutableListOf<Pair<String, Map<String, Any?>?>>()

        override suspend fun call(name: String, data: Map<String, Any?>?): Any? {
            calls += name to data
            failure?.let { throw it }
            return mapOf("erased" to true, "accountDeleted" to false)
        }
    }

    @Test
    fun `erase calls the cloud function and keeps the account`() = runTest {
        val invoker = RecordingInvoker()

        assertTrue(FirebaseCloudDataEraser(invoker) { true }.erase())

        val (name, data) = invoker.calls.single()
        assertEquals(CloudFunctions.ERASE_MY_CLOUD_DATA, name)
        assertEquals(mapOf("deleteAccount" to false), data)
    }

    @Test
    fun `erase returns false when offline instead of throwing`() = runTest {
        val invoker = RecordingInvoker(failure = IllegalStateException("offline"))

        assertFalse(FirebaseCloudDataEraser(invoker) { true }.erase())
    }

    @Test
    fun `signed out there is nothing to erase and nothing is called`() = runTest {
        val invoker = RecordingInvoker()

        assertTrue(FirebaseCloudDataEraser(invoker) { false }.erase())

        assertTrue(invoker.calls.isEmpty())
    }

    @Test(expected = CancellationException::class)
    fun `cancellation is not swallowed`() = runTest {
        FirebaseCloudDataEraser(RecordingInvoker(failure = CancellationException())) { true }.erase()
    }
}
