package ca.weeklydeals.app.data.remote

import app.cash.turbine.test
import ca.weeklydeals.app.data.trusted.TrustedLiveLocation
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.EventListener
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SnapshotMetadata
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

@OptIn(ExperimentalCoroutinesApi::class)
class FirebaseTrustedLiveLocationSourceTest {

    private val firestore = mockk<FirebaseFirestore>()
    private val document = mockk<DocumentReference>()
    private val registration = mockk<ListenerRegistration>(relaxed = true)
    private val listener = mutableListOf<EventListener<DocumentSnapshot>>()
    private val logs = mutableListOf<String>()
    private val source = FirebaseTrustedLiveLocationSource(firestore, retryMillis = RETRY, log = { logs += it })

    private fun givenListener() {
        every { firestore.document("liveLocations/survivor-1") } returns document
        every { document.addSnapshotListener(MetadataChanges.INCLUDE, capture(listener)) } returns registration
    }

    private fun snapshot(
        exists: Boolean = true,
        fromCache: Boolean = false,
        latitude: Double? = 53.5461,
    ): DocumentSnapshot {
        val metadata = mockk<SnapshotMetadata> { every { isFromCache } returns fromCache }
        return mockk {
            every { this@mockk.metadata } returns metadata
            every { exists() } returns exists
            every { getDouble("latitude") } returns latitude
            every { getDouble("longitude") } returns -113.4938
            every { getDouble("accuracyMeters") } returns 12.0
            every { getTimestamp("updatedAt") } returns Timestamp(Date(UPDATED))
        }
    }

    private val denied: FirebaseFirestoreException = mockk(relaxed = true) {
        every { code } returns FirebaseFirestoreException.Code.PERMISSION_DENIED
    }

    @Test
    fun `a shared position from the server is shown`() = runTest {
        givenListener()
        source.observe("survivor-1").test {
            listener.last().onEvent(snapshot(), null)
            assertEquals(TrustedLiveLocation(53.5461, -113.4938, 12.0, UPDATED), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        verify { registration.remove() }
    }

    @Test
    fun `a cached snapshot is ignored so a revoked share never comes back from the cache`() = runTest {
        givenListener()
        source.observe("survivor-1").test {
            listener.last().onEvent(snapshot(fromCache = true), null)
            expectNoEvents()
            listener.last().onEvent(snapshot(exists = false), null)
            assertNull(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `permission denied drops the position at once and listens again after the retry delay`() = runTest {
        givenListener()
        source.observe("survivor-1").test {
            listener.last().onEvent(snapshot(), null)
            assertTrue(awaitItem() != null)

            listener.last().onEvent(null, denied)
            assertNull(awaitItem())
            assertEquals(1, listener.size)

            advanceTimeBy(RETRY + 1)
            assertEquals(2, listener.size)
            listener.last().onEvent(snapshot(), null)
            assertTrue(awaitItem() != null)
            cancelAndIgnoreRemainingEvents()
        }
        assertTrue(logs.all { "survivor" !in it && "53." !in it })
    }

    @Test
    fun `a document without a position reads as not shared`() = runTest {
        givenListener()
        source.observe("survivor-1").test {
            listener.last().onEvent(snapshot(latitude = null), null)
            assertNull(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `an unsafe survivor id reads nothing`() = runTest {
        source.observe("a/b").test {
            assertNull(awaitItem())
            awaitComplete()
        }
        source.observe("").test {
            assertNull(awaitItem())
            awaitComplete()
        }
        verify(exactly = 0) { firestore.document(any()) }
    }

    @Test
    fun `retry drops repeated nulls and keeps following after a failure`() = runTest {
        var attempts = 0
        val listen: () -> Flow<TrustedLiveLocation?> = {
            attempts++
            if (attempts < 3) flow { throw IllegalStateException("denied") } else flowOf(LOCATION)
        }
        val seen = mutableListOf<TrustedLiveLocation?>()
        retryingLiveLocation(RETRY, { logs += it }, listen).test {
            seen += awaitItem()
            advanceTimeBy(RETRY + 1)
            runCurrent()
            expectNoEvents()
            advanceTimeBy(RETRY + 1)
            seen += awaitItem()
            seen += awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(listOf(null, LOCATION, null), seen)
        assertEquals(3, attempts)
    }

    @Test
    fun `a collector's own failure is not swallowed by the retry`() = runTest {
        val upstream = MutableSharedFlow<TrustedLiveLocation?>(replay = 1).apply { tryEmit(LOCATION) }
        var thrown: Throwable? = null
        try {
            retryingLiveLocation(RETRY, {}, { upstream }).collect { error("collector failed") }
        } catch (e: IllegalStateException) {
            thrown = e
        }
        assertEquals("collector failed", thrown?.message)
    }

    private companion object {
        const val RETRY = 60_000L
        const val UPDATED = 1_800_000_000_000L
        val LOCATION = TrustedLiveLocation(53.5, -113.5, 10.0, UPDATED)
    }
}
