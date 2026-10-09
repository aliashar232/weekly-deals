package ca.weeklydeals.app.data.remote

import app.cash.turbine.test
import ca.weeklydeals.app.data.notifications.InboxEntry
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.EventListener
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.Runs
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseInboxDataSourceTest {

    private val firestore = mockk<FirebaseFirestore>()
    private val user = mockk<FirebaseUser> { every { uid } returns "survivor-1" }
    private val auth = mockk<FirebaseAuth> { every { currentUser } returns user }
    private val inbox = mockk<CollectionReference>()
    private val query = mockk<Query>()
    private val registration = mockk<ListenerRegistration> { every { remove() } just Runs }
    private val listener = slot<EventListener<QuerySnapshot>>()
    private val source = FirebaseInboxDataSource(firestore, auth)

    private fun givenListener() {
        every { firestore.collection("users/survivor-1/inbox") } returns inbox
        every { inbox.orderBy("createdAt", Query.Direction.DESCENDING) } returns query
        every { query.limit(50) } returns query
        every { query.addSnapshotListener(capture(listener)) } returns registration
    }

    private fun document(id: String, type: String?, read: Boolean? = false): DocumentSnapshot = mockk {
        every { this@mockk.id } returns id
        every { getString("type") } returns type
        every { getString("conversationId") } returns "conv-1"
        every { getTimestamp("createdAt") } returns Timestamp(1_000, 0)
        every { getBoolean("read") } returns read
    }

    private fun snapshot(vararg documents: DocumentSnapshot): QuerySnapshot = mockk {
        every { this@mockk.documents } returns documents.toList()
    }

    @Test
    fun `entries are read from the signed-in account's inbox`() = runTest {
        givenListener()

        source.observe().test {
            listener.captured.onEvent(snapshot(document("e-1", "new_message")), null)

            assertEquals(listOf(InboxEntry("e-1", "new_message", "conv-1", 1_000_000L, read = false)), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        verify { registration.remove() }
    }

    @Test
    fun `entries without a type are skipped and a missing read flag means unread`() = runTest {
        givenListener()

        source.observe().test {
            listener.captured.onEvent(snapshot(document("e-1", null), document("e-2", "new_message", read = null)), null)

            assertEquals(listOf("e-2" to false), awaitItem().map { it.id to it.read })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a listener error ends the flow with that error`() = runTest {
        givenListener()
        val error = mockk<FirebaseFirestoreException>(relaxed = true)

        source.observe().test {
            listener.captured.onEvent(null, error)

            assertEquals(error, awaitError())
        }
    }

    @Test
    fun `observing while signed out fails without touching Firestore`() = runTest {
        every { auth.currentUser } returns null

        source.observe().test {
            assertTrue(awaitError() is IllegalStateException)
        }
        verify(exactly = 0) { firestore.collection(any()) }
    }

    @Test
    fun `marking read sets only the read flag`() = runTest {
        val entry = mockk<DocumentReference>()
        every { firestore.collection("users/survivor-1/inbox") } returns inbox
        every { inbox.document("e-1") } returns entry
        every { entry.update("read", true) } returns Tasks.forResult(null)

        source.markRead("e-1")

        verify { entry.update("read", true) }
    }
}
