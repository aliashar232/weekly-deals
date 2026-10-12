package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.support.SupportCaseSummary
import ca.weeklydeals.app.data.support.SupportMessage
import ca.weeklydeals.app.data.support.SupportSendResult
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.EventListener
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.HttpsCallableReference
import com.google.firebase.functions.HttpsCallableResult
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FirebaseSupportDataSourceTest {

    private val firestore = mockk<FirebaseFirestore>()
    private val functions = mockk<FirebaseFunctions>()
    private val callable = mockk<HttpsCallableReference>()
    private val payload = slot<Any>()
    private val source = FirebaseSupportDataSource(firestore, functions)

    private val cases = mockk<CollectionReference>()
    private val case = mockk<DocumentReference>()
    private val messages = mockk<CollectionReference>()
    private val messagesQuery = mockk<Query>()
    private val caseRegistration = mockk<ListenerRegistration> { every { remove() } just Runs }
    private val messagesRegistration = mockk<ListenerRegistration> { every { remove() } just Runs }
    private val caseListener = slot<EventListener<DocumentSnapshot>>()
    private val messagesListener = slot<EventListener<QuerySnapshot>>()

    private fun givenCallable(name: String, response: Any?) {
        every { functions.getHttpsCallable(name) } returns callable
        every { callable.call(capture(payload)) } returns Tasks.forResult(callableResult(response))
    }

    // `HttpsCallableResult.data` is a @JvmField, so MockK cannot stub it; its constructor is
    // Kotlin-internal but public in bytecode, so build a real result reflectively.
    private fun callableResult(response: Any?): HttpsCallableResult =
        HttpsCallableResult::class.java.getConstructor(Any::class.java).newInstance(response)

    private fun givenCaseListeners() {
        every { firestore.collection("supportCases") } returns cases
        every { cases.document("case-1") } returns case
        every { case.addSnapshotListener(capture(caseListener)) } returns caseRegistration
        every { case.collection("messages") } returns messages
        every { messages.orderBy("sentAt", Query.Direction.ASCENDING) } returns messagesQuery
        every { messagesQuery.addSnapshotListener(capture(messagesListener)) } returns messagesRegistration
    }

    private fun caseDocument(id: String = "case-1", caseNumber: String? = "CASE-ABC234"): DocumentSnapshot = mockk {
        every { this@mockk.id } returns id
        every { exists() } returns true
        every { getString("caseNumber") } returns caseNumber
        every { getString("status") } returns "open"
        every { getString("displayName") } returns null
        every { getTimestamp("lastMessageAt", any()) } returns Timestamp(2_000, 0)
        every { getTimestamp("createdAt", any()) } returns Timestamp(1_000, 0)
    }

    private fun message(id: String, body: String?, fromStaff: Boolean?, sentAt: Timestamp?): DocumentSnapshot = mockk {
        every { this@mockk.id } returns id
        every { getString("body") } returns body
        every { getBoolean("fromStaff") } returns fromStaff
        every { getTimestamp("sentAt", any()) } returns sentAt
    }

    private fun querySnapshot(vararg documents: DocumentSnapshot): QuerySnapshot = mockk {
        every { this@mockk.documents } returns documents.toList()
    }

    @Test
    fun `an anonymous send omits the display name even when one is typed`() = runTest {
        givenCallable("sendSupportMessage", mapOf("caseId" to "case-1", "caseNumber" to "CASE-ABC234"))

        val result = source.send(null, "msg-1", "Need help", anonymous = true, displayName = "Sam")

        assertEquals(SupportSendResult("case-1", "CASE-ABC234"), result)
        assertEquals(
            mapOf("caseId" to null, "clientMessageId" to "msg-1", "text" to "Need help", "anonymous" to true),
            payload.captured,
        )
    }

    @Test
    fun `a named send carries the trimmed display name and the existing case`() = runTest {
        givenCallable("sendSupportMessage", mapOf("caseId" to "case-1", "caseNumber" to "CASE-ABC234"))

        source.send("case-1", "msg-2", "Hello", anonymous = false, displayName = "  Sam  ")

        assertEquals(
            mapOf(
                "caseId" to "case-1",
                "clientMessageId" to "msg-2",
                "text" to "Hello",
                "anonymous" to false,
                "displayName" to "Sam",
            ),
            payload.captured,
        )
    }

    @Test
    fun `a named send without a name is rejected before calling the server`() = runTest {
        try {
            source.send(null, "msg-3", "Hello", anonymous = false, displayName = "  ")
            fail("A blank name must be rejected")
        } catch (_: IllegalArgumentException) { }
        verify(exactly = 0) { functions.getHttpsCallable(any<String>()) }
    }

    @Test
    fun `a reply sends exactly the case, message id and text`() = runTest {
        givenCallable("replySupportMessage", mapOf("ok" to true))

        source.reply("case-1", "reply-1", "We are here")

        assertEquals(mapOf("caseId" to "case-1", "clientMessageId" to "reply-1", "text" to "We are here"), payload.captured)
    }

    @Test
    fun `listenCase maps messages, skips malformed ones and removes both listeners`() {
        givenCaseListeners()
        val updates = mutableListOf<Pair<SupportCaseSummary?, List<SupportMessage>>>()
        val wrongType = message("bad-type", "Text", true, null).also {
            every { it.getTimestamp("sentAt", any()) } throws RuntimeException("Not a timestamp")
        }

        val handle = source.listenCase("case-1", { summary, list -> updates += summary to list }) {
            fail("Unexpected listener error")
        }
        caseListener.captured.onEvent(caseDocument(), null)
        assertTrue("No update until messages arrive", updates.isEmpty())
        messagesListener.captured.onEvent(
            querySnapshot(
                message("m-1", "Need help", false, Timestamp(1_000, 0)),
                message("no-staff-flag", "Text", null, Timestamp(1_100, 0)),
                message("no-body", null, true, Timestamp(1_200, 0)),
                message("no-time", "Text", true, null),
                wrongType,
                message("m-2", "We are here", true, Timestamp(1_500, 0)),
            ),
            null,
        )

        assertEquals(1, updates.size)
        assertEquals(SupportCaseSummary("case-1", "CASE-ABC234", "open", null, 2_000_000L), updates.single().first)
        assertEquals(
            listOf(
                SupportMessage("m-1", "Need help", fromStaff = false, sentAt = 1_000_000L),
                SupportMessage("m-2", "We are here", fromStaff = true, sentAt = 1_500_000L),
            ),
            updates.single().second,
        )

        handle.remove()
        verify { caseRegistration.remove() }
        verify { messagesRegistration.remove() }
    }

    @Test
    fun `listenCase reports a missing case as null and forwards listener errors`() {
        givenCaseListeners()
        val updates = mutableListOf<SupportCaseSummary?>()
        val errors = mutableListOf<Throwable>()
        val missing = mockk<DocumentSnapshot> { every { exists() } returns false }
        val denied = mockk<FirebaseFirestoreException>()

        source.listenCase("case-1", { summary, _ -> updates += summary }) { errors += it }
        messagesListener.captured.onEvent(querySnapshot(), null)
        caseListener.captured.onEvent(missing, null)
        messagesListener.captured.onEvent(null, denied)

        assertEquals(1, updates.size)
        assertNull(updates.single())
        assertSame(denied, errors.single())
    }

    @Test
    fun `staff case list is newest first, limited and skips malformed cases`() {
        val query = mockk<Query>()
        val listener = slot<EventListener<QuerySnapshot>>()
        val registration = mockk<ListenerRegistration> { every { remove() } just Runs }
        every { firestore.collection("supportCases") } returns cases
        every { cases.orderBy("lastMessageAt", Query.Direction.DESCENDING) } returns query
        every { query.limit(100) } returns query
        every { query.addSnapshotListener(capture(listener)) } returns registration
        val updates = mutableListOf<List<SupportCaseSummary>>()

        val handle = source.listenCases({ updates += it }) { fail("Unexpected listener error") }
        listener.captured.onEvent(querySnapshot(caseDocument(), caseDocument(id = "case-2", caseNumber = null)), null)
        handle.remove()

        assertEquals(listOf("case-1"), updates.single().map { it.caseId })
        assertFalse(updates.single().any { it.caseId == "case-2" })
        verify { registration.remove() }
    }
}
