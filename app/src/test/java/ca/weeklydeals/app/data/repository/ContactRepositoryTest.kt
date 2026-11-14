package ca.weeklydeals.app.data.repository

import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContactRepositoryTest {

    private lateinit var db: DealsDatabase
    private lateinit var repository: ContactRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = ContactRepository(db.contactDao)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `add with sosRecipient true is returned by sosRecipients`() = runTest {
        val contact = repository.add(
            name = "Alex",
            phoneE164 = "+17805551234",
            relationship = "Friend",
            sosRecipient = true,
        )

        assertTrue(contact.sosRecipient)
        assertTrue(repository.get(contact.id)!!.sosRecipient)
        assertEquals(listOf(contact.id), repository.sosRecipients().map { it.id })
    }

    @Test
    fun `add defaults sosRecipient to false`() = runTest {
        val contact = repository.add(name = "Sam", phoneE164 = "+17807654321", relationship = "Sister")

        assertFalse(repository.get(contact.id)!!.sosRecipient)
        assertTrue(repository.sosRecipients().isEmpty())
    }

    // ── Backlog #45: contact reordering ───────────────────────────────────────────────────────

    @Test
    fun `reorder assigns 0-based priorities in the given order`() = runTest {
        val a = repository.add(name = "Alice", phoneE164 = "+17805551001", relationship = "Friend")
        val b = repository.add(name = "Bob",   phoneE164 = "+17805551002", relationship = "Friend")
        val c = repository.add(name = "Carol", phoneE164 = "+17805551003", relationship = "Friend")

        repository.reorder(listOf(c.id, a.id, b.id))

        val after = repository.observeAll().first()
        val byId = after.associateBy { it.id }
        assertEquals(0, byId[c.id]!!.priority)
        assertEquals(1, byId[a.id]!!.priority)
        assertEquals(2, byId[b.id]!!.priority)
    }

    @Test
    fun `reorder with a non-permutation throws and leaves the order unchanged`() = runTest {
        val a = repository.add(name = "Alice", phoneE164 = "+17805551001", relationship = "Friend")
        val b = repository.add(name = "Bob",   phoneE164 = "+17805551002", relationship = "Friend")
        val before = repository.observeAll().first().map { it.id }

        try {
            repository.reorder(listOf(a.id))
            assertTrue("Expected IllegalArgumentException", false)
        } catch (_: IllegalArgumentException) { /* expected */ }

        assertEquals(before, repository.observeAll().first().map { it.id })
        @Suppress("UNUSED_VARIABLE") val ignored = b
    }
}
