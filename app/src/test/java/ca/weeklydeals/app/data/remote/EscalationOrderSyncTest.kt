package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.local.entity.ContactEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Backlog 45.2: the phone sends its contact ranking so the server can escalate in that order. */
class EscalationOrderSyncTest {

    private class RecordingInvoker(var failure: Exception? = null) : CallableInvoker {
        val orders = mutableListOf<Any?>()

        override suspend fun call(name: String, data: Map<String, Any?>?): Any? {
            assertEquals(CloudFunctions.SET_ESCALATION_ORDER, name)
            orders += data?.get("order")
            failure?.let { throw it }
            return mapOf("saved" to 0)
        }
    }

    private fun contact(id: String, priority: Int, pairedUid: String?, name: String = id) =
        ContactEntity(id = id, name = name, phoneE164 = "+17805550100", relationship = "Friend", priority = priority, pairedUid = pairedUid)

    @Test
    fun `the ranking is the paired contacts' uids in list order, without unpaired or repeated ones`() {
        val contacts = listOf(
            contact("c", priority = 2, pairedUid = "uid-c"),
            contact("a", priority = 0, pairedUid = "uid-a"),
            contact("pending", priority = 1, pairedUid = null),
            contact("blank", priority = 1, pairedUid = " "),
            contact("b2", priority = 3, pairedUid = "uid-c"),
            contact("b", priority = 2, pairedUid = "uid-b", name = "Alpha"),
        )

        assertEquals(listOf("uid-a", "uid-b", "uid-c"), EscalationOrderSync.rankedPairedUids(contacts))
    }

    @Test
    fun `sends once the ranking settles and again only when it changes`() = runTest {
        val invoker = RecordingInvoker()
        val contacts = MutableStateFlow(listOf(contact("a", 0, "uid-a"), contact("b", 1, "uid-b")))
        backgroundScope.launch { EscalationOrderSync(invoker) { true }.syncFrom(contacts) }

        runCurrent()
        assertTrue(invoker.orders.isEmpty())
        advanceTimeBy(EscalationOrderSync.SETTLE_MS + 1)
        assertEquals(listOf(listOf("uid-a", "uid-b")), invoker.orders)

        // A change that keeps the ranking (a renamed contact) sends nothing.
        contacts.value = listOf(contact("a", 0, "uid-a", name = "Renamed"), contact("b", 1, "uid-b"))
        advanceTimeBy(EscalationOrderSync.SETTLE_MS + 1)
        assertEquals(1, invoker.orders.size)

        // Quick changes in a row (a drag to reorder) send only the last ranking.
        contacts.value = listOf(contact("a", 0, "uid-a"))
        advanceTimeBy(100)
        contacts.value = listOf(contact("a", 1, "uid-a"), contact("b", 0, "uid-b"))
        advanceTimeBy(EscalationOrderSync.SETTLE_MS + 1)
        assertEquals(listOf(listOf("uid-a", "uid-b"), listOf("uid-b", "uid-a")), invoker.orders)

    }

    @Test
    fun `sends nothing while signed out and keeps going after a failure`() = runTest {
        val invoker = RecordingInvoker(failure = IllegalStateException("offline"))
        var signedIn = false
        val contacts = MutableStateFlow(listOf(contact("a", 0, "uid-a")))
        backgroundScope.launch { EscalationOrderSync(invoker) { signedIn }.syncFrom(contacts) }

        advanceTimeBy(EscalationOrderSync.SETTLE_MS + 1)
        assertTrue(invoker.orders.isEmpty())

        signedIn = true
        contacts.value = listOf(contact("a", 0, "uid-a"), contact("b", 1, "uid-b"))
        advanceTimeBy(EscalationOrderSync.SETTLE_MS + 1)
        invoker.failure = null
        contacts.value = listOf(contact("b", 0, "uid-b"))
        advanceTimeBy(EscalationOrderSync.SETTLE_MS + 1)

        assertEquals(listOf(listOf("uid-a", "uid-b"), listOf("uid-b")), invoker.orders)
    }
}
