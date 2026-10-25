package ca.weeklydeals.app.data.repository

import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.ConversationKind
import ca.weeklydeals.app.data.local.entity.DeliveryStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MessageRepositoryTest {
    private lateinit var db: DealsDatabase
    private lateinit var repository: MessageRepository
    private var now = 1_000L

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = MessageRepository(db.conversationDao, db.messageDao) { now }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `send trims text and saves it as pending in the local database`() = runTest {
        val conversation = repository.thread(ConversationKind.TRUSTED)

        val message = repository.send(conversation.id, "  Please check in  ")!!

        assertEquals("Please check in", message.body)
        assertEquals(1_000L, message.sentAt)
        assertEquals(DeliveryStatus.PENDING, message.status)
        assertEquals(listOf(message), repository.observeMessages(conversation.id).first())
    }

    @Test
    fun `blank messages are rejected and archived conversations stay read only`() = runTest {
        val conversation = repository.thread(ConversationKind.TRUSTED)

        var blankRejected = false
        try {
            repository.send(conversation.id, "  ")
        } catch (_: IllegalArgumentException) {
            blankRejected = true
        }
        assertTrue(blankRejected)
        repository.archive(conversation.id)

        assertNull(repository.send(conversation.id, "This should not be saved"))
        assertTrue(repository.observeMessages(conversation.id).first().isEmpty())
    }

    @Test
    fun `remote listener replay upserts by stable message id`() = runTest {
        val conversation = repository.thread(ConversationKind.TRUSTED)

        assertTrue(repository.receiveRemote(conversation.id, "firestore-1", "Hello", 2_000, false))
        assertTrue(repository.receiveRemote(conversation.id, "firestore-1", "Hello", 2_000, false))

        val messages = repository.observeMessages(conversation.id).first()
        assertEquals(1, messages.size)
        assertEquals("firestore-1", messages.single().id)
        assertEquals(DeliveryStatus.SENT, messages.single().status)
        assertFalse(messages.single().outgoing)
    }

    @Test
    fun `remote messages are ignored for archived conversations`() = runTest {
        val conversation = repository.thread(ConversationKind.TRUSTED)
        repository.archive(conversation.id)

        assertFalse(repository.receiveRemote(conversation.id, "firestore-2", "Later", now, false))
        assertTrue(repository.observeMessages(conversation.id).first().isEmpty())
    }

    @Test
    fun `a disappearing message keeps its expiry when sent or received`() = runTest {
        val conversation = repository.thread(ConversationKind.TRUSTED)

        val sent = repository.send(conversation.id, "Gone soon", expiresAt = 61_000L)!!
        repository.receiveRemote(conversation.id, "firestore-3", "Also gone", 1_000, false, expiresAt = 62_000L)

        assertEquals(61_000L, db.messageDao.getById(sent.id)!!.expiresAt)
        assertEquals(62_000L, db.messageDao.getById("firestore-3")!!.expiresAt)
        assertNull(repository.send(conversation.id, "Kept")!!.expiresAt)
    }

    @Test
    fun `a remote message that already expired is not stored again`() = runTest {
        val conversation = repository.thread(ConversationKind.TRUSTED)
        now = 10_000L

        assertFalse(repository.receiveRemote(conversation.id, "firestore-4", "Old", 1_000, false, expiresAt = 10_000L))

        assertNull(db.messageDao.getById("firestore-4"))
    }

    @Test
    fun `listener replay cannot restore a remote message after the expiry sweep deletes it`() = runTest {
        val conversation = repository.thread(ConversationKind.TRUSTED)
        assertTrue(repository.receiveRemote(conversation.id, "firestore-replay", "Temporary", now, false, expiresAt = 2_000L))
        now = 2_000L
        db.messageDao.deleteExpired(now)

        assertFalse(repository.receiveRemote(conversation.id, "firestore-replay", "Temporary", 1_000L, false, expiresAt = 2_000L))
        assertNull(db.messageDao.getById("firestore-replay"))
    }

    @Test
    fun `supportThread returns the same open anonymous support thread twice`() = runTest {
        val first = repository.supportThread()
        val second = repository.supportThread()

        assertEquals(ConversationKind.ANONYMOUS_SUPPORT, first.kind)
        assertEquals(first.id, second.id)
        assertNull(first.remoteId)
    }

    @Test
    fun `linkRemote persists the server case id on the local thread`() = runTest {
        val thread = repository.supportThread()

        repository.linkRemote(thread.id, "case-123")

        assertEquals("case-123", db.conversationDao.get(thread.id)!!.remoteId)
        assertEquals("case-123", repository.supportThread().remoteId)
    }
}
