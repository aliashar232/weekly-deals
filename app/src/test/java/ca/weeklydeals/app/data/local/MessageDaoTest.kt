package ca.weeklydeals.app.data.local

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import ca.weeklydeals.app.data.local.entity.ConversationKind
import ca.weeklydeals.app.data.local.entity.MessageEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MessageDaoTest {

    private lateinit var db: DealsDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun message(id: String, conversationId: String, sentAt: Long) =
        MessageEntity(id = id, conversationId = conversationId, outgoing = true, body = "body $id", sentAt = sentAt)

    @Test
    fun `insertIfOpen stores messages in an open conversation`() = runTest {
        val conversation = db.conversationDao.getOrCreate(ConversationKind.TRUSTED)

        val first = db.messageDao.insertIfOpen(message("m1", conversation.id, 1_000L))
        val second = db.messageDao.insertIfOpen(message("m2", conversation.id, 2_000L))

        assertNotEquals(0L, first)
        assertNotEquals(0L, second)
        assertEquals(2, db.messageDao.countFor(conversation.id))
    }

    @Test
    fun `insertIfOpen into an archived conversation returns 0 and leaves the count unchanged`() = runTest {
        val conversation = db.conversationDao.getOrCreate(ConversationKind.TRUSTED)
        db.messageDao.insertIfOpen(message("m1", conversation.id, 1_000L))
        db.messageDao.insertIfOpen(message("m2", conversation.id, 2_000L))

        db.conversationDao.setArchived(conversation.id, true)
        val third = db.messageDao.insertIfOpen(message("m3", conversation.id, 3_000L))

        assertEquals(0L, third)
        assertEquals(2, db.messageDao.countFor(conversation.id))
        assertNull(db.messageDao.getById("m3"))
    }

    @Test
    fun `insertIfOpen with an unknown conversation fails the foreign key and stores nothing`() = runTest {
        try {
            db.messageDao.insertIfOpen(message("orphan", "no-such-conversation", 1_000L))
            fail("Expected a foreign key violation for an unknown conversation")
        } catch (expected: SQLiteConstraintException) {
            // The archived guard only blocks known archived threads; the FK rejects orphans.
        }

        assertNull(db.messageDao.getById("orphan"))
        assertEquals(0, db.messageDao.countFor("no-such-conversation"))
    }

    @Test
    fun `deleteFor removes messages of an open conversation`() = runTest {
        val conversation = db.conversationDao.getOrCreate(ConversationKind.TRUSTED)
        db.messageDao.insertIfOpen(message("m1", conversation.id, 1_000L))
        db.messageDao.insertIfOpen(message("m2", conversation.id, 2_000L))

        db.messageDao.deleteFor(conversation.id)

        assertEquals(0, db.messageDao.countFor(conversation.id))
    }

    @Test
    fun `deleteFor keeps archived messages but deleting the conversation cascades them`() = runTest {
        val conversation = db.conversationDao.getOrCreate(ConversationKind.TRUSTED)
        db.messageDao.insertIfOpen(message("m1", conversation.id, 1_000L))
        db.messageDao.insertIfOpen(message("m2", conversation.id, 2_000L))
        db.conversationDao.setArchived(conversation.id, true)

        db.messageDao.deleteFor(conversation.id)

        assertEquals(2, db.messageDao.countFor(conversation.id))

        // ConversationDao has no delete method, so the row is removed with raw SQL.
        db.openHelper.writableDatabase.execSQL("DELETE FROM conversations WHERE id = ?", arrayOf<Any>(conversation.id))

        assertNull(db.conversationDao.get(conversation.id))
        assertEquals(0, db.messageDao.countFor(conversation.id))
        assertTrue(db.messageDao.getById("m1") == null && db.messageDao.getById("m2") == null)
    }

    private fun disappearing(id: String, conversationId: String, expiresAt: Long?) =
        message(id, conversationId, 1_000L).copy(expiresAt = expiresAt)

    @Test
    fun `deleteExpired removes only messages whose time is up`() = runTest {
        val conversation = db.conversationDao.getOrCreate(ConversationKind.TRUSTED)
        db.messageDao.insertIfOpen(disappearing("expired", conversation.id, 5_000L))
        db.messageDao.insertIfOpen(disappearing("exactly-now", conversation.id, 6_000L))
        db.messageDao.insertIfOpen(disappearing("later", conversation.id, 6_001L))
        db.messageDao.insertIfOpen(disappearing("forever", conversation.id, null))

        assertEquals(2, db.messageDao.deleteExpired(now = 6_000L))

        assertNull(db.messageDao.getById("expired"))
        assertNull(db.messageDao.getById("exactly-now"))
        assertNotEquals(null, db.messageDao.getById("later"))
        assertNotEquals(null, db.messageDao.getById("forever"))
    }

    @Test
    fun `archived conversations keep their disappearing messages as evidence`() = runTest {
        val archived = db.conversationDao.getOrCreate(ConversationKind.TRUSTED)
        db.messageDao.insertIfOpen(disappearing("kept", archived.id, 5_000L))
        db.conversationDao.setArchived(archived.id, true)

        assertEquals(0, db.messageDao.deleteExpired(now = 10_000L))
        assertNotEquals(null, db.messageDao.getById("kept"))
        assertNull(db.messageDao.observeNextExpiry().first())
    }

    @Test
    fun `observeNextExpiry reports the soonest expiry and updates after a delete`() = runTest {
        val conversation = db.conversationDao.getOrCreate(ConversationKind.TRUSTED)
        assertNull(db.messageDao.observeNextExpiry().first())

        db.messageDao.insertIfOpen(disappearing("forever", conversation.id, null))
        db.messageDao.insertIfOpen(disappearing("second", conversation.id, 9_000L))
        db.messageDao.insertIfOpen(disappearing("first", conversation.id, 3_000L))
        assertEquals(3_000L, db.messageDao.observeNextExpiry().first())

        db.messageDao.deleteExpired(now = 3_000L)
        assertEquals(9_000L, db.messageDao.observeNextExpiry().first())
    }

    @Test
    fun `secure delete is on, so deleted rows are overwritten`() {
        val secured = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .addCallback(DealsDatabase.SECURE_DELETE)
            .allowMainThreadQueries()
            .build()
        try {
            secured.openHelper.writableDatabase.query("PRAGMA secure_delete").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
        } finally {
            secured.close()
        }
    }
}
