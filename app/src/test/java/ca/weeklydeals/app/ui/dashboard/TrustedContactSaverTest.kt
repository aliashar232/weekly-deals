package ca.weeklydeals.app.ui.dashboard

import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.SafeToStay
import ca.weeklydeals.app.data.repository.ContactRepository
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
class TrustedContactSaverTest {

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

    private fun draft(
        name: String = "Alex",
        email: String = "alex@example.com",
        sosRecipient: Boolean = false,
    ) = TrustedContactDraft(
        name = name,
        phoneE164 = "+17805551234",
        relationship = "Friend",
        email = email,
        privateNote = "note",
        safeToStay = SafeToStay.YES,
        sosRecipient = sosRecipient,
    )

    // Regression: the SOS switch on the add form used to be dropped for new contacts.
    @Test
    fun `new contact with SOS switch on is persisted as SOS recipient`() = runTest {
        saveTrustedContact(repository, id = null, draft = draft(sosRecipient = true))

        val saved = repository.observeAll().first().single()
        assertTrue(saved.sosRecipient)
        assertEquals("alex@example.com", saved.email)
        assertEquals(SafeToStay.YES, saved.safeToStay)
        assertEquals("note", saved.privateNote)
        assertEquals(listOf(saved.id), repository.sosRecipients().map { it.id })
    }

    @Test
    fun `new contact with SOS switch off is not an SOS recipient`() = runTest {
        saveTrustedContact(repository, id = null, draft = draft(sosRecipient = false))

        assertFalse(repository.observeAll().first().single().sosRecipient)
        assertTrue(repository.sosRecipients().isEmpty())
    }

    @Test
    fun `update path sets sosRecipient and copies fields`() = runTest {
        val existing = repository.add(name = "Old", phoneE164 = "+17805550000", relationship = "Coworker")

        saveTrustedContact(repository, id = existing.id, draft = draft(name = "New", sosRecipient = true))

        val updated = repository.observeAll().first().single()
        assertEquals(existing.id, updated.id)
        assertEquals("New", updated.name)
        assertEquals("+17805551234", updated.phoneE164)
        assertEquals("Friend", updated.relationship)
        assertEquals("note", updated.privateNote)
        assertEquals(SafeToStay.YES, updated.safeToStay)
        assertTrue(updated.sosRecipient)
    }

    @Test
    fun `blank email is stored as null`() = runTest {
        saveTrustedContact(repository, id = null, draft = draft(email = "   "))

        assertNull(repository.observeAll().first().single().email)
    }

    @Test
    fun `editing a contact that was deleted meanwhile fails and adds nothing`() = runTest {
        val result = runCatching { saveTrustedContact(repository, id = "missing", draft = draft(sosRecipient = true)) }

        assertTrue(result.exceptionOrNull() is IllegalStateException)
        assertTrue(repository.observeAll().first().isEmpty())
    }
}
